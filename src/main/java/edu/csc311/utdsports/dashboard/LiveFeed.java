package edu.csc311.utdsports.dashboard;

import edu.csc311.utdsports.common.Json;
import edu.csc311.utdsports.common.KafkaSettings;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.apache.kafka.common.TopicPartition;
import org.apache.kafka.common.serialization.StringDeserializer;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;
import java.util.concurrent.atomic.AtomicReference;

/**
 * The dashboard's Kafka reader. It runs on its own thread and publishes an immutable JSON string that any
 * number of web request threads can read safely, with no locks.
 */
final class LiveFeed implements Runnable {

    private final AtomicReference<String> latest =
            new AtomicReference<>("{\"games\":[],\"plays\":[],\"alerts\":[]}");

    String latestJson() {
        return latest.get();
    }

    @Override
    public void run() {
        Properties props = new Properties();
        props.put(ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG, KafkaSettings.bootstrapServers());
        props.put(ConsumerConfig.KEY_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class.getName());
        props.put(ConsumerConfig.VALUE_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class.getName());
        props.put(ConsumerConfig.ENABLE_AUTO_COMMIT_CONFIG, "false");

        DashboardState state = new DashboardState();
        try (KafkaConsumer<String, String> consumer = new KafkaConsumer<>(props)) {
            // assign(), not subscribe(): no consumer group, no rebalancing, no saved offsets. The screen
            // is only a viewer, so every start reads everything again.
            List<TopicPartition> partitions = new ArrayList<>();
            for (String topic : List.of(
                    KafkaSettings.TOPIC, KafkaSettings.STATS_TOPIC, KafkaSettings.ALERT_TOPIC)) {
                consumer.partitionsFor(topic).forEach(
                        info -> partitions.add(new TopicPartition(topic, info.partition())));
            }
            consumer.assign(partitions);
            consumer.seekToBeginning(partitions);

            while (!Thread.currentThread().isInterrupted()) {
                for (ConsumerRecord<String, String> record : consumer.poll(Duration.ofMillis(200))) {
                    state.accept(record.topic(), record.partition(), record.offset(), record.value());
                }
                latest.set(Json.write(state.view()));
            }
        }
    }
}
