package edu.csc311.utdsports.alerts;

/**
 * What the alert service publishes to the big-play-alerts topic. runId + gameId + sequence identify the
 * play, so a reader can ignore a repeated alert.
 *
 * @param recovered true if this alert was produced while catching up after downtime
 */
public record AlertMessage(String runId, String gameId, int sequence, String text, boolean recovered) {
}
