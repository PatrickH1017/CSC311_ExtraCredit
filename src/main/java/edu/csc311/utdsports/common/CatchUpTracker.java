package edu.csc311.utdsports.common;

import org.apache.kafka.common.TopicPartition;

import java.util.HashMap;
import java.util.Map;
import java.util.OptionalLong;

/**
 * Remembers how far behind a consumer was when it received a partition, so it can label the messages
 * it missed while it was down. Used only from the polling thread.
 */
public final class CatchUpTracker {

    private record Backlog(long from, long to) {
    }

    private final Map<TopicPartition, Backlog> backlogs = new HashMap<>();

    /** Records that offsets from resumeOffset up to (not including) endOffset are already waiting. */
    public void start(TopicPartition partition, long resumeOffset, long endOffset) {
        if (endOffset > resumeOffset) {
            backlogs.put(partition, new Backlog(resumeOffset, endOffset));
        } else {
            backlogs.remove(partition);
        }
    }

    public boolean isBacklog(TopicPartition partition, long offset) {
        Backlog backlog = backlogs.get(partition);
        return backlog != null && offset < backlog.to();
    }

    /** When offset is the last waiting message, returns how many were recovered. */
    public OptionalLong finished(TopicPartition partition, long offset) {
        Backlog backlog = backlogs.get(partition);
        if (backlog == null || offset < backlog.to() - 1) {
            return OptionalLong.empty();
        }
        backlogs.remove(partition);
        return OptionalLong.of(backlog.to() - backlog.from());
    }
}
