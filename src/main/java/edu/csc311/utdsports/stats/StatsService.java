package edu.csc311.utdsports.stats;

import edu.csc311.utdsports.common.Ansi;
import edu.csc311.utdsports.common.CatchUpTracker;
import edu.csc311.utdsports.common.ConsumerSupport;
import edu.csc311.utdsports.common.KafkaSettings;
import edu.csc311.utdsports.common.PlayEvent;
import edu.csc311.utdsports.common.PlayType;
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
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

/**
 * Keeps live statistics and survives restarts. The state is kept per partition, because partitions can
 * move between instances during a rebalance. All methods run on the polling thread.
 */
public class StatsService implements ConsumerRebalanceListener {

    private final Consumer<String, PlayEvent> consumer;
    private final SnapshotStore store;
    private final String topicId;
    private final ResultPublisher results;
    private final PrintStream out;
    private final Map<TopicPartition, Scoreboard> scoreboards = new HashMap<>();
    private final CatchUpTracker catchUp = new CatchUpTracker();

    public StatsService(Consumer<String, PlayEvent> consumer, SnapshotStore store,
                        String topicId, ResultPublisher results, PrintStream out) {
        this.consumer = consumer;
        this.store = store;
        this.topicId = topicId;
        this.results = results;
        this.out = out;
    }

    /** Kafka calls this (from inside poll) when we are given partitions. This is where recovery happens. */
    @Override
    public void onPartitionsAssigned(Collection<TopicPartition> partitions) {
        if (partitions.isEmpty()) {
            return;
        }
        Map<TopicPartition, Long> ends = consumer.endOffsets(partitions);
        for (TopicPartition partition : partitions) {
            Optional<Snapshot> saved = store.load(partition.partition())
                    .filter(snapshot -> snapshot.topicId().equals(topicId));

            long resumeAt;
            Scoreboard scoreboard;
            if (saved.isPresent()) {
                resumeAt = saved.get().nextOffset();
                scoreboard = new Scoreboard(saved.get().games());
            } else {
                // No saved totals, so the committed offset is useless: replay the log from the start.
                resumeAt = consumer.beginningOffsets(List.of(partition)).get(partition);
                scoreboard = new Scoreboard();
            }
            scoreboards.put(partition, scoreboard);
            consumer.seek(partition, resumeAt);
            // Re-announce restored totals, in case we crashed after saving them but before publishing.
            scoreboard.games().forEach(this::publish);

            long end = ends.get(partition);
            catchUp.start(partition, resumeAt, end);
            out.println(Ansi.cyan("Partition %d: %s, resuming at offset %d, %d messages waiting".formatted(
                    partition.partition(),
                    saved.isPresent() ? "totals restored" : "no saved totals",
                    resumeAt, end - resumeAt)));
        }
        results.awaitStored();
    }

    /** The partitions are moving elsewhere. Their totals are already on disk, so just forget them. */
    @Override
    public void onPartitionsRevoked(Collection<TopicPartition> partitions) {
        for (TopicPartition partition : partitions) {
            scoreboards.remove(partition);
            out.println(Ansi.cyan("Partition " + partition.partition() + ": handed to another instance"));
        }
    }

    public void pollOnce(Duration timeout) {
        ConsumerRecords<String, PlayEvent> records = consumer.poll(timeout);
        Map<TopicPartition, OffsetAndMetadata> offsets = new HashMap<>();

        for (TopicPartition partition : records.partitions()) {
            Scoreboard scoreboard = scoreboards.get(partition);
            Set<String> changedGames = new LinkedHashSet<>();
            long nextOffset = 0;
            for (ConsumerRecord<String, PlayEvent> record : records.records(partition)) {
                process(partition, scoreboard, record);
                if (record.value() != null) {
                    changedGames.add(record.value().gameId());
                }
                nextOffset = record.offset() + 1;
            }
            // Order matters: 1) save totals + offset together, 2) publish the results, 3) tell Kafka.
            // The snapshot is what we resume from; the Kafka commit lets monitoring tools see our lag.
            store.save(partition.partition(), new Snapshot(topicId, nextOffset, scoreboard.games()));
            changedGames.forEach(gameId -> publish(gameId, scoreboard.game(gameId)));
            offsets.put(partition, new OffsetAndMetadata(nextOffset));
        }
        results.awaitStored();
        ConsumerSupport.commit(consumer, offsets);
    }

    /** The current totals for a game, or null if this instance does not own it. */
    public GameStats game(String gameId) {
        return scoreboards.values().stream()
                .map(scoreboard -> scoreboard.game(gameId))
                .filter(Objects::nonNull)
                .findFirst()
                .orElse(null);
    }

    private void publish(String gameId, GameStats stats) {
        results.publish(KafkaSettings.STATS_TOPIC, gameId, GameUpdate.of(gameId, stats));
    }

    private void process(TopicPartition partition, Scoreboard scoreboard,
                         ConsumerRecord<String, PlayEvent> record) {
        PlayEvent event = record.value();
        if (event != null) {
            boolean missed = catchUp.isBacklog(partition, record.offset());
            String when = missed
                    ? Ansi.yellow("[catch-up %3ds late]".formatted(
                            (System.currentTimeMillis() - event.createdAtMillis()) / 1000))
                    : "[live]             ";

            if (scoreboard.apply(event) == Scoreboard.Outcome.DUPLICATE) {
                out.println(when + " duplicate ignored: " + event.gameId() + " #" + event.sequence());
            } else if (event.type() == PlayType.GAME_END) {
                printFinal(event, scoreboard.game(event.gameId()));
            } else {
                out.printf("%s P%d @%-4d %-13s #%-3d %-25s | %s%n",
                        when, partition.partition(), record.offset(), event.gameId(), event.sequence(),
                        event.summary(), scoreboard.game(event.gameId()).scoreLine(event.gameId()));
            }
        }
        catchUp.finished(partition, record.offset()).ifPresent(count -> out.println(Ansi.green(
                "Partition %d: caught up (%d messages processed from the backlog)"
                        .formatted(partition.partition(), count))));
    }

    /** The proof: our independently computed score against the producer's official one. */
    private void printFinal(PlayEvent event, GameStats stats) {
        String verdict = stats.matches(event.officialScore())
                ? Ansi.green("MATCH")
                : Ansi.red("MISMATCH");
        out.printf("FINAL %s: computed %s | official %s | events missed: %d | %s%n",
                event.gameId(), stats.scoreLine(event.gameId()), event.officialScore(),
                stats.missing(), verdict);
        stats.teams().forEach((team, totals) -> out.printf("      %-7s %4d yards, %3d plays, %d turnovers%n",
                team, totals.yards(), totals.plays(), totals.turnovers()));
    }
}
