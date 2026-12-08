package edu.csc311.utdsports.common;

import org.apache.kafka.clients.consumer.Consumer;
import org.apache.kafka.clients.consumer.CommitFailedException;
import org.apache.kafka.clients.consumer.OffsetAndMetadata;
import org.apache.kafka.common.TopicPartition;
import org.apache.kafka.common.errors.RebalanceInProgressException;
import org.apache.kafka.common.errors.WakeupException;

import java.util.Map;

/** The poll loop, shutdown handling and offset commits that both consumers need. */
public final class ConsumerSupport {

    private ConsumerSupport() {
    }

    /**
     * Calls pollOnce until the program is stopped with Ctrl+C or the IDE stop button, then closes the
     * consumer. Closing tells Kafka "I am leaving", so a restart does not wait for the session timeout.
     * A hard kill skips all of this, which is exactly what a crash looks like.
     */
    public static void runUntilStopped(Consumer<?, ?> consumer, Runnable pollOnce) {
        Thread pollingThread = Thread.currentThread();
        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            // KafkaConsumer is not thread-safe. wakeup() is the one method another thread may call.
            consumer.wakeup();
            try {
                pollingThread.join();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }));

        try {
            while (true) {
                pollOnce.run();
            }
        } catch (WakeupException expected) {
            // This is how wakeup() breaks us out of poll().
        } finally {
            consumer.close();
        }
    }

    /** Commits offsets, tolerating a rebalance that happens at the same moment. */
    public static void commit(Consumer<?, ?> consumer, Map<TopicPartition, OffsetAndMetadata> offsets) {
        if (offsets.isEmpty()) {
            return;
        }
        try {
            consumer.commitSync(offsets);
        } catch (RebalanceInProgressException e) {
            // Expected while partitions are being moved: unaffected partitions keep being processed,
            // and a later batch commits again.
        } catch (CommitFailedException e) {
            // The group no longer counts us as a member. The worst outcome is that some messages are
            // delivered again, which we can handle.
            System.out.println("Offset commit rejected: this instance was removed from the group");
        }
    }
}
