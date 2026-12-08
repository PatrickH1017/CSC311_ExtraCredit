package edu.csc311.utdsports.stats;

import edu.csc311.utdsports.common.PlayEvent;

import java.util.Map;
import java.util.TreeMap;

/** The games found in ONE partition. Pure logic with no Kafka calls, so it is easy to test. */
public final class Scoreboard {

    public enum Outcome { APPLIED, DUPLICATE }

    private final Map<String, GameStats> games;

    public Scoreboard() {
        this(Map.of());
    }

    public Scoreboard(Map<String, GameStats> savedGames) {
        this.games = new TreeMap<>(savedGames);
    }

    public Outcome apply(PlayEvent event) {
        GameStats current = games.get(event.gameId());
        if (current == null || !current.runId().equals(event.runId())) {
            current = GameStats.start(event.runId());
        }
        // Kafka may deliver a message again after a failure. Counting it twice would corrupt totals.
        if (event.sequence() <= current.lastSequence()) {
            return Outcome.DUPLICATE;
        }
        games.put(event.gameId(), current.apply(event));
        return Outcome.APPLIED;
    }

    public GameStats game(String gameId) {
        return games.get(gameId);
    }

    /** A copy, safe to hand to the snapshot store. */
    public Map<String, GameStats> games() {
        return new TreeMap<>(games);
    }
}
