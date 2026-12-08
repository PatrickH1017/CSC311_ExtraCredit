package edu.csc311.utdsports.stats;

import edu.csc311.utdsports.common.KafkaSettings;
import edu.csc311.utdsports.common.PlayEvent;
import edu.csc311.utdsports.common.PlayType;
import edu.csc311.utdsports.common.ResultPublisher;
import edu.csc311.utdsports.producer.GameSimulator;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.consumer.MockConsumer;
import org.apache.kafka.clients.consumer.OffsetAndMetadata;
import org.apache.kafka.clients.producer.MockProducer;
import org.apache.kafka.common.TopicPartition;
import org.apache.kafka.common.serialization.StringSerializer;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Crashes the stats service at different moments and checks the totals afterwards. MockConsumer is
 * Kafka's own in-memory stand-in, so no broker is needed.
 */
class StatsRecoveryTest {

    private static final String GAME = "HAWKS-BEARS";
    private static final TopicPartition PARTITION = new TopicPartition(KafkaSettings.TOPIC, 0);

    /** One game of 40 plays plus its GAME_END, at offsets 0 to 40. */
    private final List<PlayEvent> events = GameSimulator.simulate("run1", List.of(GAME), 40, 311);
    private final PlayEvent gameEnd = events.get(events.size() - 1);

    @TempDir
    Path directory;

    private final ByteArrayOutputStream output = new ByteArrayOutputStream();

    /** Stands in for the producer the service uses to publish totals. */
    private final MockProducer<String, String> published =
            new MockProducer<>(true, null, new StringSerializer(), new StringSerializer());

    @Test
    void theFinishedGameIsPublishedAsVerified() {
        start(consumer(), new SnapshotStore(directory), "topic-A", 0, events.size()).pollOnce(Duration.ZERO);

        String last = published.history().get(published.history().size() - 1).value();
        assertTrue(last.contains("\"verified\":true"), last);
    }

    @Test
    void restartingPublishesTheRestoredTotalsAgain() {
        start(consumer(), new SnapshotStore(directory), "topic-A", 0, 20).pollOnce(Duration.ZERO);
        published.clear();

        start(consumer(), new SnapshotStore(directory), "topic-A", 0, events.size());

        assertEquals(1, published.history().size());
        assertEquals(GAME, published.history().get(0).key());
    }

    @Test
    void anUninterruptedRunMatchesTheOfficialScore() {
        StatsService service = start(consumer(), new SnapshotStore(directory), "topic-A", 0, events.size());

        service.pollOnce(Duration.ZERO);

        assertEquals(PlayType.GAME_END, gameEnd.type());
        assertTrue(service.game(GAME).matches(gameEnd.officialScore()));
    }

    @Test
    void restartingResumesWhereItStoppedWithTheOldTotals() {
        start(consumer(), new SnapshotStore(directory), "topic-A", 0, 20).pollOnce(Duration.ZERO);

        // "Crash": the first service is simply thrown away. A new one starts from disk.
        MockConsumer<String, PlayEvent> secondConsumer = consumer();
        StatsService restarted =
                start(secondConsumer, new SnapshotStore(directory), "topic-A", 0, events.size());
        assertEquals(20, secondConsumer.position(PARTITION));
        restarted.pollOnce(Duration.ZERO);

        assertEquals(uninterrupted(), restarted.game(GAME));
    }

    @Test
    void crashingBeforeTheSnapshotDoesNotCountPlaysTwice() {
        start(consumer(), new SnapshotStore(directory), "topic-A", 0, 10).pollOnce(Duration.ZERO);

        SnapshotStore diesWhileSaving = new SnapshotStore(directory) {
            @Override
            public void save(int partition, Snapshot snapshot) {
                throw new IllegalStateException("simulated crash");
            }
        };
        StatsService crashing = start(consumer(), diesWhileSaving, "topic-A", 0, 25);
        assertThrows(IllegalStateException.class, () -> crashing.pollOnce(Duration.ZERO));

        StatsService restarted =
                start(consumer(), new SnapshotStore(directory), "topic-A", 0, events.size());
        restarted.pollOnce(Duration.ZERO);

        assertEquals(uninterrupted(), restarted.game(GAME));
    }

    @Test
    void crashingBetweenTheSnapshotAndTheKafkaCommitDoesNotCountPlaysTwice() {
        MockConsumer<String, PlayEvent> diesWhileCommitting = new MockConsumer<>("earliest") {
            @Override
            public synchronized void commitSync(Map<TopicPartition, OffsetAndMetadata> offsets) {
                throw new IllegalStateException("simulated crash");
            }
        };
        StatsService crashing =
                start(diesWhileCommitting, new SnapshotStore(directory), "topic-A", 0, 20);
        assertThrows(IllegalStateException.class, () -> crashing.pollOnce(Duration.ZERO));

        MockConsumer<String, PlayEvent> secondConsumer = consumer();
        StatsService restarted =
                start(secondConsumer, new SnapshotStore(directory), "topic-A", 0, events.size());
        assertEquals(20, secondConsumer.position(PARTITION), "resumes from the snapshot, not Kafka");
        restarted.pollOnce(Duration.ZERO);

        assertEquals(uninterrupted(), restarted.game(GAME));
    }

    @Test
    void aSnapshotFromADeletedTopicIsIgnored() {
        start(consumer(), new SnapshotStore(directory), "topic-A", 0, 20).pollOnce(Duration.ZERO);

        MockConsumer<String, PlayEvent> secondConsumer = consumer();
        start(secondConsumer, new SnapshotStore(directory), "topic-B", 0, events.size());

        assertEquals(0, secondConsumer.position(PARTITION));
    }

    @Test
    void redeliveredMessagesAreIgnored() {
        Scoreboard scoreboard = new Scoreboard();
        events.forEach(scoreboard::apply);
        GameStats before = scoreboard.game(GAME);

        for (PlayEvent event : events) {
            assertEquals(Scoreboard.Outcome.DUPLICATE, scoreboard.apply(event));
        }
        assertEquals(before, scoreboard.game(GAME));
    }

    @Test
    void aLostMessageIsDetected() {
        Scoreboard scoreboard = new Scoreboard();
        events.stream().filter(event -> event.sequence() != 5).forEach(scoreboard::apply);

        assertEquals(1, scoreboard.game(GAME).missing());
        assertEquals(false, scoreboard.game(GAME).matches(gameEnd.officialScore()));
    }

    @Test
    void aNewProducerRunStartsTheGameOver() {
        Scoreboard scoreboard = new Scoreboard();
        events.forEach(scoreboard::apply);

        PlayEvent firstOfNextRun = GameSimulator.simulate("run2", List.of(GAME), 1, 311).get(0);

        assertEquals(Scoreboard.Outcome.APPLIED, scoreboard.apply(firstOfNextRun));
        assertEquals(1, scoreboard.game(GAME).lastSequence());
    }

    private GameStats uninterrupted() {
        Scoreboard scoreboard = new Scoreboard();
        events.forEach(scoreboard::apply);
        return scoreboard.game(GAME);
    }

    private static MockConsumer<String, PlayEvent> consumer() {
        return new MockConsumer<>("earliest");
    }

    /** Gives the service the partition, as if the log held offsets [0, end). */
    private StatsService start(MockConsumer<String, PlayEvent> consumer, SnapshotStore store,
                               String topicId, int begin, int end) {
        StatsService service = new StatsService(
                consumer, store, topicId, new ResultPublisher(published), new PrintStream(output));
        consumer.assign(List.of(PARTITION));
        consumer.updateBeginningOffsets(Map.of(PARTITION, (long) begin));
        consumer.updateEndOffsets(Map.of(PARTITION, (long) end));
        service.onPartitionsAssigned(List.of(PARTITION));
        for (int offset = begin; offset < end; offset++) {
            PlayEvent event = events.get(offset);
            consumer.addRecord(new ConsumerRecord<>(
                    KafkaSettings.TOPIC, 0, offset, event.gameId(), event));
        }
        return service;
    }
}
