package edu.csc311.utdsports.common;

import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.consumer.CooperativeStickyAssignor;
import org.apache.kafka.clients.producer.ProducerConfig;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.apache.kafka.common.serialization.StringSerializer;

import java.util.Properties;

/** Settings every application shares, kept in one place. */
public final class KafkaSettings {

    /** Raw play-by-play, written by the producer. */
    public static final String TOPIC = "game-plays";
    /** Current totals per game, written by the stats service. Compacted: only the newest per game matters. */
    public static final String STATS_TOPIC = "game-stats";
    /** Big plays, written by the alert service. */
    public static final String ALERT_TOPIC = "big-play-alerts";
    public static final int PARTITIONS = 3;

    public static final String STATS_GROUP = "stats-service";
    public static final String ALERT_GROUP = "alert-service";

    private KafkaSettings() {
    }

    /**
     * Addresses used for the first connection only; the client then learns the whole cluster.
     * All three ports are listed so the same code works with one broker or three.
     */
    public static String bootstrapServers() {
        return System.getProperty("kafka.bootstrap",
                "localhost:9092,localhost:9094,localhost:9096");
    }

    /** Settings for the producers inside the two services, which publish their results as text (JSON). */
    public static Properties resultProducerProperties(String clientId) {
        Properties props = new Properties();
        props.put(ProducerConfig.BOOTSTRAP_SERVERS_CONFIG, bootstrapServers());
        props.put(ProducerConfig.CLIENT_ID_CONFIG, clientId);
        props.put(ProducerConfig.KEY_SERIALIZER_CLASS_CONFIG, StringSerializer.class.getName());
        props.put(ProducerConfig.VALUE_SERIALIZER_CLASS_CONFIG, StringSerializer.class.getName());
        props.put(ProducerConfig.ACKS_CONFIG, "all");
        return props;
    }

    /** Settings shared by both consumer applications. Only the group id differs. */
    public static Properties consumerProperties(String groupId) {
        Properties props = new Properties();
        props.put(ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG, bootstrapServers());
        props.put(ConsumerConfig.GROUP_ID_CONFIG, groupId);
        props.put(ConsumerConfig.KEY_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class.getName());
        props.put(ConsumerConfig.VALUE_DESERIALIZER_CLASS_CONFIG, PlayEventDeserializer.class.getName());

        // We commit offsets ourselves, only AFTER the work is done (at-least-once delivery).
        props.put(ConsumerConfig.ENABLE_AUTO_COMMIT_CONFIG, "false");
        // A brand-new group starts from the oldest message instead of skipping history.
        props.put(ConsumerConfig.AUTO_OFFSET_RESET_CONFIG, "earliest");

        // "classic" is the default group protocol; stated because the two timeouts below depend on it.
        props.put(ConsumerConfig.GROUP_PROTOCOL_CONFIG, "classic");
        // After a hard crash Kafka waits this long before giving the partitions to someone else.
        // The default is 45 s; 10 s keeps the live demo moving.
        props.put(ConsumerConfig.SESSION_TIMEOUT_MS_CONFIG, "10000");
        props.put(ConsumerConfig.HEARTBEAT_INTERVAL_MS_CONFIG, "3000");
        // During a rebalance, only the partitions that move are paused.
        props.put(ConsumerConfig.PARTITION_ASSIGNMENT_STRATEGY_CONFIG,
                CooperativeStickyAssignor.class.getName());
        return props;
    }
}
