package edu.csc311.utdsports.stats;

import java.util.Map;

/**
 * The saved state of one partition. The totals and the offset live in the SAME file, so they can never
 * disagree: these totals include exactly the messages before nextOffset.
 */
public record Snapshot(String topicId, long nextOffset, Map<String, GameStats> games) {
}
