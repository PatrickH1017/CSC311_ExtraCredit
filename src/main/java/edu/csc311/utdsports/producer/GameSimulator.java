package edu.csc311.utdsports.producer;

import edu.csc311.utdsports.common.PlayEvent;
import edu.csc311.utdsports.common.PlayType;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

/**
 * Invents football games. It knows nothing about Kafka. The same seed always produces the same plays,
 * so rehearsals and the recorded demo behave identically.
 */
public final class GameSimulator {

    /** Each name is "HOME-AWAY". These three happen to hash to three different partitions. */
    public static final List<String> GAMES = List.of("HAWKS-BEARS", "LIONS-WOLVES", "SHARKS-EAGLES");

    private GameSimulator() {
    }

    /** Returns every event of every game, in the order the producer will send them. */
    public static List<PlayEvent> simulate(String runId, List<String> gameIds, int playsPerGame, long seed) {
        Random random = new Random(seed);
        List<Game> games = gameIds.stream().map(Game::new).toList();
        List<PlayEvent> events = new ArrayList<>();
        for (int sequence = 1; sequence <= playsPerGame; sequence++) {
            for (Game game : games) {
                events.add(game.nextPlay(runId, sequence, random));
            }
        }
        for (Game game : games) {
            events.add(game.end(runId, playsPerGame + 1));
        }
        return events;
    }

    private static final class Game {
        private final String id;
        private final String[] teams;
        private final Map<String, Integer> score = new LinkedHashMap<>();
        private int possession;

        private Game(String id) {
            this.id = id;
            this.teams = id.split("-");
            score.put(teams[0], 0);
            score.put(teams[1], 0);
        }

        private PlayEvent nextPlay(String runId, int sequence, Random random) {
            String team = teams[possession];
            PlayType type;
            int yards = 0;
            int points = 0;

            int roll = random.nextInt(100);
            if (roll < 36) {
                type = PlayType.RUN;
                yards = random.nextInt(100) < 6 ? 20 + random.nextInt(30) : random.nextInt(14) - 3;
            } else if (roll < 66) {
                type = PlayType.PASS;
                yards = 3 + random.nextInt(random.nextInt(100) < 20 ? 40 : 14);
            } else if (roll < 82) {
                type = PlayType.INCOMPLETE;
            } else if (roll < 89) {
                type = PlayType.TOUCHDOWN;
                yards = 1 + random.nextInt(45);
                points = 7;
            } else if (roll < 93) {
                type = PlayType.FIELD_GOAL;
                points = 3;
            } else if (roll < 97) {
                type = PlayType.INTERCEPTION;
            } else {
                type = PlayType.FUMBLE;
            }

            score.merge(team, points, Integer::sum);
            boolean ballChangesHands = switch (type) {
                case TOUCHDOWN, FIELD_GOAL, INTERCEPTION, FUMBLE -> true;
                case INCOMPLETE -> random.nextBoolean();
                default -> false;
            };
            if (ballChangesHands) {
                possession = 1 - possession;
            }
            return new PlayEvent(runId, id, sequence, type, team, yards, points, 0, null);
        }

        private PlayEvent end(String runId, int sequence) {
            return new PlayEvent(runId, id, sequence, PlayType.GAME_END, "", 0, 0, 0,
                    new LinkedHashMap<>(score));
        }
    }
}
