package edu.csc311.utdsports.producer;

import edu.csc311.utdsports.common.KafkaSettings;
import edu.csc311.utdsports.common.PlayEvent;
import edu.csc311.utdsports.common.PlayEventSerializer;
import edu.csc311.utdsports.common.PlayType;
import edu.csc311.utdsports.common.Topics;
import org.apache.kafka.clients.producer.KafkaProducer;
import org.apache.kafka.clients.producer.Producer;
import org.apache.kafka.clients.producer.ProducerConfig;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.apache.kafka.common.serialization.StringSerializer;

import java.util.List;
import java.util.Properties;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Application 1: streams the live play-by-play feed.
 * Options: --plays 60  --delay-ms 700  --seed 311
 */
public final class PlayByPlayProducer {

    private PlayByPlayProducer() {
    }

    public static void main(String[] args) throws InterruptedException {
        int plays = option(args, "--plays", 60);
        int delayMs = option(args, "--delay-ms", 700);
        int seed = option(args, "--seed", 311);

        Topics.ensureTopics();
        String runId = UUID.randomUUID().toString().substring(0, 8);
        List<PlayEvent> events = GameSimulator.simulate(runId, GameSimulator.GAMES, plays, seed);

        System.out.println("Streaming " + events.size() + " events (run " + runId + ")");
        // try-with-resources closes the producer, which also sends anything still buffered.
        try (Producer<String, PlayEvent> producer = new KafkaProducer<>(properties())) {
            int failures = publish(producer, events, delayMs);
            System.out.println("Done. Failed sends: " + failures);
        }
        events.stream()
                .filter(event -> event.type() == PlayType.GAME_END)
                .forEach(event -> System.out.println(
                        "Official final " + event.gameId() + " " + event.officialScore()));
    }

    static Properties properties() {
        Properties props = new Properties();
        props.put(ProducerConfig.BOOTSTRAP_SERVERS_CONFIG, KafkaSettings.bootstrapServers());
        props.put(ProducerConfig.CLIENT_ID_CONFIG, "play-by-play-producer");
        props.put(ProducerConfig.KEY_SERIALIZER_CLASS_CONFIG, StringSerializer.class.getName());
        props.put(ProducerConfig.VALUE_SERIALIZER_CLASS_CONFIG, PlayEventSerializer.class.getName());
        // Both are already Kafka's defaults; written out because they are our delivery guarantee.
        // acks=all: a send succeeds only when every in-sync replica has the message.
        props.put(ProducerConfig.ACKS_CONFIG, "all");
        // Idempotence: if the producer retries, the broker will not store the message twice.
        props.put(ProducerConfig.ENABLE_IDEMPOTENCE_CONFIG, "true");
        return props;
    }

    /** Sends the events and returns how many failed. */
    static int publish(Producer<String, PlayEvent> producer, List<PlayEvent> events, long delayMs)
            throws InterruptedException {
        AtomicInteger failures = new AtomicInteger();
        for (PlayEvent template : events) {
            PlayEvent event = template.withCreatedAt(System.currentTimeMillis());
            // The key (game id) decides the partition, so each game stays in order.
            ProducerRecord<String, PlayEvent> record =
                    new ProducerRecord<>(KafkaSettings.TOPIC, event.gameId(), event);

            // send() returns immediately. The callback runs later on the producer's background thread.
            producer.send(record, (metadata, error) -> {
                if (error != null) {
                    failures.incrementAndGet();
                    System.err.println("FAILED " + event.gameId() + " #" + event.sequence() + ": " + error);
                } else {
                    System.out.printf("sent %-14s #%-3d %-25s -> partition %d, offset %d%n",
                            event.gameId(), event.sequence(), event.summary(),
                            metadata.partition(), metadata.offset());
                }
            });
            if (delayMs > 0) {
                Thread.sleep(delayMs);
            }
        }
        producer.flush();
        return failures.get();
    }

    private static int option(String[] args, String name, int fallback) {
        for (int i = 0; i < args.length - 1; i++) {
            if (args[i].equals(name)) {
                return Integer.parseInt(args[i + 1]);
            }
        }
        return fallback;
    }
}
