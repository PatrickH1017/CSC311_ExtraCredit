package edu.csc311.utdsports.stats;

import edu.csc311.utdsports.common.PlayEvent;
import edu.csc311.utdsports.common.PlayType;

import java.util.Map;
import java.util.TreeMap;

/**
 * Everything we know about one game.
 *
 * @param runId         which producer run this game belongs to
 * @param lastSequence  the last event applied; anything at or below it is a duplicate
 * @param missing       how many sequence numbers were skipped (should always be 0)
 * @param teams         totals per team
 * @param officialScore the producer's final score; null until the game has ended
 */
public record GameStats(String runId, int lastSequence, int missing, Map<String, TeamStats> teams,
                        Map<String, Integer> officialScore) {

    static GameStats start(String runId) {
        return new GameStats(runId, 0, 0, Map.of(), null);
    }

    GameStats apply(PlayEvent event) {
        Map<String, TeamStats> updated = new TreeMap<>(teams);
        if (event.type() != PlayType.GAME_END) {
            updated.put(event.team(), team(event.team()).add(event));
        }
        int skipped = event.sequence() - lastSequence - 1;
        Map<String, Integer> official =
                event.type() == PlayType.GAME_END ? event.officialScore() : officialScore;
        return new GameStats(runId, event.sequence(), missing + skipped, updated, official);
    }

    public TeamStats team(String name) {
        return teams.getOrDefault(name, TeamStats.EMPTY);
    }

    /** True when our totals agree with the producer's official final score and nothing was lost. */
    public boolean matches(Map<String, Integer> official) {
        return missing == 0 && official.entrySet().stream()
                .allMatch(entry -> team(entry.getKey()).points() == entry.getValue());
    }

    /** For example "HAWKS 14 - BEARS 10", in the order the game id lists the teams. */
    public String scoreLine(String gameId) {
        String[] names = gameId.split("-");
        return "%s %d - %s %d".formatted(
                names[0], team(names[0]).points(),
                names[1], team(names[1]).points());
    }
}
