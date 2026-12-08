package edu.csc311.utdsports.alerts;

import edu.csc311.utdsports.common.Ansi;
import edu.csc311.utdsports.common.CatchUpTracker;
import edu.csc311.utdsports.common.ConsumerSupport;
import edu.csc311.utdsports.common.KafkaSettings;
import edu.csc311.utdsports.common.PlayEvent;
import edu.csc311.utdsports.common.ResultPublisher;
import org.apache.kafka.clients.consumer.Consumer;
import org.apache.kafka.clients.consumer.ConsumerRebalanceListener;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.consumer.ConsumerRecords;
import org.apache.kafka.clients.consumer.OffsetAndMetadata;
import org.apache.kafka.common.TopicPartition;

import java.io.PrintStream;
import java.time.Duration;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;

/**
 * Sends big-play alerts. It keeps no totals, so Kafka's committed offsets are all it needs to resume.
 */
public class AlertService implements ConsumerRebalanceListener {

    private final Consumer<String, PlayEvent> consumer;
    private final ResultPublisher results;
    private final PrintStream out;
    private final CatchUpTracker catchUp = new CatchUpTracker();

    public AlertService(Consumer<String, PlayEvent> consumer, ResultPublisher results, PrintStream out) {
        this.consumer = consumer;
        this.results = results;
        this.out = out;
    }

    /** Only reports the situation: Kafka itself resumes us from the committed offset. */
    @Override
    public void onPartitionsAssigned(Collection<TopicPartition> partitions) {
        if (partitions.isEmpty()) {
            return;
        }
        Map<TopicPartition, OffsetAndMetadata> committed = consumer.committed(new HashSet<>(partitions));
        Map<TopicPartition, Long> beginnings = consumer.beginningOffsets(partitions);
        Map<TopicPartition, Long> ends = consumer.endOffsets(partitions);

        for (TopicPartition partition : partitions) {
            OffsetAndMetadata saved = committed.get(partition);
            long resumeAt = saved != null ? saved.offset() : beginnings.get(partition);
            long end = ends.get(partition);
            catchUp.start(partition, resumeAt, end);
            out.println(Ansi.cyan("Partition %d: %s offset %d, %d messages waiting".formatted(
                    partition.partition(),
                    saved != null ? "resuming at saved" : "no saved offset, starting at",
                    resumeAt, end - resumeAt)));
        }
    }

    @Override
    public void onPartitionsRevoked(Collection<TopicPartition> partitions) {
        // Nothing to save: offsets are committed after every batch.
    }

    public void pollOnce(Duration timeout) {
        ConsumerRecords<String, PlayEvent> records = consumer.poll(timeout);
        Map<TopicPartition, OffsetAndMetadata> offsets = new HashMap<>();

        for (ConsumerRecord<String, PlayEvent> record : records) {
            TopicPartition partition = new TopicPartition(record.topic(), record.partition());
            PlayEvent event = record.value();
            if (event != null) {
                boolean missed = catchUp.isBacklog(partition, record.offset());
                AlertRules.alertFor(event).ifPresent(alert -> send(event, alert, missed));
            }
            catchUp.finished(partition, record.offset()).ifPresent(count -> out.println(Ansi.green(
                    "Partition %d: caught up (%d messages processed from the backlog)"
                            .formatted(partition.partition(), count))));
            offsets.put(partition, new OffsetAndMetadata(record.offset() + 1));
        }
        // Committed only AFTER the alerts are safely sent. A crash before this line repeats them
        // (at-least-once). Committing first would silently lose them (at-most-once).
        results.awaitStored();
        ConsumerSupport.commit(consumer, offsets);
    }

    private void send(PlayEvent event, String alert, boolean missed) {
        String when = missed
                ? Ansi.yellow("[missed %3ds ago]".formatted(
                        (System.currentTimeMillis() - event.createdAtMillis()) / 1000))
                : "[live]           ";
        out.println(when + " " + Ansi.red("*** " + alert + " ***") + "  " + event.gameId());
        results.publish(KafkaSettings.ALERT_TOPIC, event.gameId(),
                new AlertMessage(event.runId(), event.gameId(), event.sequence(), alert, missed));
    }
}
