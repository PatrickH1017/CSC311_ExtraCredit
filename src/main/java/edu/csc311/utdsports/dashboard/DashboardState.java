package edu.csc311.utdsports.dashboard;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import edu.csc311.utdsports.common.Json;
import edu.csc311.utdsports.common.KafkaSettings;

import java.io.IOException;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Collects messages from the three topics into what the screen shows. It only reads JSON, so it does not
 * depend on the classes inside the other services. Used only by the feed thread.
 */
final class DashboardState {

    /** Enough to keep every event of a demo run (3 games of 60 plays plus their endings is 183). */
    private static final int RECENT_PLAYS = 200;
    /** Enough to keep every big play of a game (39 in a demo run), so one game can be shown on its own. */
    private static final int RECENT_ALERTS = 200;

    /** One scoreboard card. "stats" is null until the stats service has reported on this run. */
    record Game(String gameId, int feedSequence, JsonNode stats, Boolean verified) {
    }

    record View(List<Game> games, List<JsonNode> plays, List<JsonNode> alerts) {
    }

    /** Where the raw feed is for one game. */
    private record Feed(String runId, int sequence) {
    }

    private final Map<String, Feed> feeds = new TreeMap<>();
    private final Map<String, JsonNode> updates = new TreeMap<>();
    private final Deque<JsonNode> plays = new ArrayDeque<>();
    private final Map<String, JsonNode> alerts = new LinkedHashMap<>();

    void accept(String topic, int partition, long offset, String value) {
        JsonNode json;
        try {
            json = Json.MAPPER.readTree(value);
        } catch (IOException e) {
            return;
        }
        if (!(json instanceof ObjectNode message) || !message.hasNonNull("gameId")) {
            return;
        }
        String gameId = message.get("gameId").asText();

        switch (topic) {
            case KafkaSettings.TOPIC -> {
                feeds.put(gameId, new Feed(message.path("runId").asText(), message.path("sequence").asInt()));
                plays.addFirst(message.put("partition", partition).put("offset", offset));
                if (plays.size() > RECENT_PLAYS) {
                    plays.removeLast();
                }
            }
            case KafkaSettings.STATS_TOPIC -> updates.put(gameId, message);
            case KafkaSettings.ALERT_TOPIC -> {
                // The same play can be alerted twice after a crash; the map keeps only one.
                String id = message.path("runId").asText() + "|" + gameId + "|" + message.path("sequence");
                alerts.putIfAbsent(id, message.put("id", id));
                if (alerts.size() > RECENT_ALERTS) {
                    alerts.remove(alerts.keySet().iterator().next());
                }
            }
            default -> {
            }
        }
    }

    /** Plays and alerts left over from an earlier producer run are not shown for the new game. */
    private boolean fromCurrentRun(JsonNode message) {
        Feed feed = feeds.get(message.path("gameId").asText());
        return feed != null && feed.runId().equals(message.path("runId").asText());
    }

    View view() {
        List<Game> games = new ArrayList<>();
        feeds.forEach((gameId, feed) -> {
            JsonNode update = updates.get(gameId);
            // Totals left over from an earlier producer run are not shown for the new game.
            boolean current = update != null && update.path("stats").path("runId").asText().equals(feed.runId());
            games.add(new Game(
                    gameId,
                    feed.sequence(),
                    current ? update.get("stats") : null,
                    current && update.hasNonNull("verified") ? update.get("verified").asBoolean() : null));
        });
        List<JsonNode> newestAlertsFirst = alerts.values().stream()
                .filter(this::fromCurrentRun)
                .toList()
                .reversed();
        return new View(games, plays.stream().filter(this::fromCurrentRun).toList(), newestAlertsFirst);
    }
}
