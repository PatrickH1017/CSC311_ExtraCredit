package edu.csc311.utdsports.common;

import org.apache.kafka.clients.admin.Admin;
import org.apache.kafka.clients.admin.AdminClientConfig;
import org.apache.kafka.clients.admin.NewTopic;
import org.apache.kafka.common.errors.TopicExistsException;
import org.apache.kafka.common.errors.UnknownTopicOrPartitionException;

import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.concurrent.ExecutionException;

/** Creates our topics if they do not exist yet, so the applications can be started in any order. */
public final class Topics {

    private Topics() {
    }

    public static Properties adminProperties() {
        Properties props = new Properties();
        props.put(AdminClientConfig.BOOTSTRAP_SERVERS_CONFIG, KafkaSettings.bootstrapServers());
        props.put(AdminClientConfig.REQUEST_TIMEOUT_MS_CONFIG, "5000");
        props.put(AdminClientConfig.DEFAULT_API_TIMEOUT_MS_CONFIG, "10000");
        return props;
    }

    /**
     * Makes sure the topics exist and returns the unique id of game-plays. The id changes if the topic is
     * deleted and created again, which is how the stats service knows its saved totals are out of date.
     */
    public static String ensureTopics() {
        try (Admin admin = Admin.create(adminProperties())) {
            int brokers = admin.describeCluster().nodes().get().size();
            short replicas = (short) Math.min(3, brokers);
            String minInSync = replicas > 1 ? "2" : "1";

            create(admin, KafkaSettings.TOPIC, replicas, Map.of("min.insync.replicas", minInSync));
            create(admin, KafkaSettings.STATS_TOPIC, replicas,
                    Map.of("min.insync.replicas", minInSync, "cleanup.policy", "compact"));
            create(admin, KafkaSettings.ALERT_TOPIC, replicas, Map.of("min.insync.replicas", minInSync));

            // A just-created topic can take a moment to become visible to every client.
            topicId(admin, KafkaSettings.STATS_TOPIC);
            topicId(admin, KafkaSettings.ALERT_TOPIC);
            return topicId(admin, KafkaSettings.TOPIC);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted while setting up the topic", e);
        } catch (ExecutionException e) {
            throw new IllegalStateException("Cannot reach Kafka at " + KafkaSettings.bootstrapServers()
                    + ". Is it running? Try: docker compose up -d", e);
        }
    }

    private static void create(Admin admin, String name, short replicas, Map<String, String> configs)
            throws InterruptedException, ExecutionException {
        NewTopic topic = new NewTopic(name, KafkaSettings.PARTITIONS, replicas).configs(configs);
        try {
            admin.createTopics(List.of(topic)).all().get();
        } catch (ExecutionException e) {
            if (!(e.getCause() instanceof TopicExistsException)) {
                throw e;
            }
        }
    }

    /** Retries a few times, because a new topic is not visible instantly. */
    private static String topicId(Admin admin, String name) throws InterruptedException, ExecutionException {
        for (int attempt = 1; ; attempt++) {
            try {
                return admin.describeTopics(List.of(name))
                        .allTopicNames().get()
                        .get(name)
                        .topicId().toString();
            } catch (ExecutionException e) {
                if (!(e.getCause() instanceof UnknownTopicOrPartitionException) || attempt >= 20) {
                    throw e;
                }
                Thread.sleep(250);
            }
        }
    }
}
