package edu.csc311.utdsports.dashboard;

import edu.csc311.utdsports.common.Json;
import edu.csc311.utdsports.common.KafkaSettings;
import org.apache.kafka.clients.admin.Admin;
import org.apache.kafka.clients.admin.ConsumerGroupDescription;
import org.apache.kafka.clients.admin.ListOffsetsResult.ListOffsetsResultInfo;
import org.apache.kafka.clients.admin.OffsetSpec;
import org.apache.kafka.clients.admin.TopicDescription;
import org.apache.kafka.clients.consumer.OffsetAndMetadata;
import org.apache.kafka.common.Node;
import org.apache.kafka.common.TopicPartition;
import org.apache.kafka.common.TopicPartitionInfo;
import org.apache.kafka.common.errors.GroupIdNotFoundException;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.Collectors;

/**
 * Asks the cluster about itself: which broker leads each partition, which copies are in sync, who is in
 * each consumer group, and how far behind each group is (its "lag"). Read-only.
 */
final class ClusterStatus implements Runnable {

    record Partition(int partition, Integer leader, List<Integer> replicas, List<Integer> inSync,
                     long written, Long statsLag, Long alertLag) {
    }

    record Member(String id, List<Integer> partitions) {
    }

    record Group(String id, String state, List<Member> members) {
    }

    record View(boolean reachable, int brokers, List<Partition> partitions, List<Group> groups) {
    }

    private static final View UNREACHABLE = new View(false, 0, List.of(), List.of());

    private final Admin admin;
    private final AtomicReference<String> latest = new AtomicReference<>(Json.write(UNREACHABLE));

    ClusterStatus(Admin admin) {
        this.admin = admin;
    }

    String latestJson() {
        return latest.get();
    }

    @Override
    public void run() {
        try {
            latest.set(Json.write(query()));
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (ExecutionException | RuntimeException e) {
            latest.set(Json.write(UNREACHABLE));
        }
    }

    private View query() throws InterruptedException, ExecutionException {
        int brokers = admin.describeCluster().nodes().get().size();
        TopicDescription topic = admin.describeTopics(List.of(KafkaSettings.TOPIC))
                .allTopicNames().get().get(KafkaSettings.TOPIC);

        Map<TopicPartition, OffsetSpec> request = topic.partitions().stream().collect(Collectors.toMap(
                info -> new TopicPartition(KafkaSettings.TOPIC, info.partition()),
                info -> OffsetSpec.latest()));
        Map<TopicPartition, ListOffsetsResultInfo> ends = admin.listOffsets(request).all().get();
        Map<TopicPartition, OffsetAndMetadata> stats = committed(KafkaSettings.STATS_GROUP);
        Map<TopicPartition, OffsetAndMetadata> alerts = committed(KafkaSettings.ALERT_GROUP);

        List<Partition> partitions = new ArrayList<>();
        for (TopicPartitionInfo info : topic.partitions()) {
            TopicPartition partition = new TopicPartition(KafkaSettings.TOPIC, info.partition());
            long end = ends.get(partition).offset();
            partitions.add(new Partition(
                    info.partition(),
                    info.leader() == null || info.leader().isEmpty() ? null : info.leader().id(),
                    ids(info.replicas()),
                    ids(info.isr()),
                    end,
                    lag(end, stats.get(partition)),
                    lag(end, alerts.get(partition))));
        }
        return new View(true, brokers, partitions,
                List.of(group(KafkaSettings.STATS_GROUP), group(KafkaSettings.ALERT_GROUP)));
    }

    private Map<TopicPartition, OffsetAndMetadata> committed(String group)
            throws InterruptedException, ExecutionException {
        return admin.listConsumerGroupOffsets(group).partitionsToOffsetAndMetadata().get();
    }

    private Group group(String id) throws InterruptedException, ExecutionException {
        try {
            ConsumerGroupDescription description =
                    admin.describeConsumerGroups(List.of(id)).describedGroups().get(id).get();
            List<Member> members = description.members().stream()
                    .map(member -> new Member(member.consumerId(), member.assignment().topicPartitions()
                            .stream().map(TopicPartition::partition).sorted().toList()))
                    .toList();
            return new Group(id, description.groupState().toString(), members);
        } catch (ExecutionException e) {
            if (e.getCause() instanceof GroupIdNotFoundException) {
                return new Group(id, "NotStarted", List.of());
            }
            throw e;
        }
    }

    private static List<Integer> ids(List<Node> nodes) {
        return nodes.stream().map(Node::id).sorted().toList();
    }

    /** Lag is messages written minus messages the group has committed. */
    private static Long lag(long end, OffsetAndMetadata committed) {
        return committed == null ? null : end - committed.offset();
    }
}
