package edu.csc311.utdsports.common;

import java.util.Map;

/**
 * One message on the Kafka topic. It is a record, so it is immutable once created.
 *
 * @param runId           identifies one run of the producer, so a new game is not mistaken for old data
 * @param gameId          for example "HAWKS-BEARS"; also used as the Kafka message key
 * @param sequence        1, 2, 3, ... within one game; lets consumers spot duplicates and gaps
 * @param type            what happened
 * @param team            the team with the ball
 * @param yards           yards gained (may be negative)
 * @param points          points scored on this play
 * @param createdAtMillis when the producer created the event
 * @param officialScore   only set on GAME_END: team name to final points
 */
public record PlayEvent(
        String runId,
        String gameId,
        int sequence,
        PlayType type,
        String team,
        int yards,
        int points,
        long createdAtMillis,
        Map<String, Integer> officialScore) {

    /** Records cannot be changed, so this returns a copy with a new timestamp. */
    public PlayEvent withCreatedAt(long millis) {
        return new PlayEvent(runId, gameId, sequence, type, team, yards, points, millis, officialScore);
    }

    /** A short human-readable line such as "PASS HAWKS 12 yds". */
    public String summary() {
        if (type == PlayType.GAME_END) {
            return "GAME_END";
        }
        return "%-12s %-6s %3d yds".formatted(type, team, yards);
    }
}
