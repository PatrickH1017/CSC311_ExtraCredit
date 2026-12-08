package edu.csc311.utdsports.stats;

import edu.csc311.utdsports.common.ConsumerSupport;
import edu.csc311.utdsports.common.KafkaSettings;
import edu.csc311.utdsports.common.PlayEvent;
import edu.csc311.utdsports.common.ResultPublisher;
import edu.csc311.utdsports.common.Topics;
import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.apache.kafka.clients.producer.KafkaProducer;

import java.time.Duration;
import java.util.List;

/** Application 2: live statistics. */
public final class StatsConsumer {

    private StatsConsumer() {
    }

    public static void main(String[] args) {
        String topicId = Topics.ensureTopics();
        try (KafkaProducer<String, String> producer =
                     new KafkaProducer<>(KafkaSettings.resultProducerProperties("stats-publisher"))) {
            KafkaConsumer<String, PlayEvent> consumer =
                    new KafkaConsumer<>(KafkaSettings.consumerProperties(KafkaSettings.STATS_GROUP));
            StatsService service = new StatsService(
                    consumer, new SnapshotStore(SnapshotStore.defaultDirectory()), topicId,
                    new ResultPublisher(producer), System.out);

            System.out.println("Stats service running. Process id " + ProcessHandle.current().pid());
            consumer.subscribe(List.of(KafkaSettings.TOPIC), service);
            ConsumerSupport.runUntilStopped(consumer, () -> service.pollOnce(Duration.ofMillis(300)));
        }
    }
}
