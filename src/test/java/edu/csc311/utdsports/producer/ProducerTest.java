package edu.csc311.utdsports.producer;

import edu.csc311.utdsports.common.KafkaSettings;
import edu.csc311.utdsports.common.PlayEvent;
import edu.csc311.utdsports.common.PlayEventSerializer;
import edu.csc311.utdsports.common.PlayType;
import org.apache.kafka.clients.producer.MockProducer;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.apache.kafka.common.serialization.StringSerializer;
import org.apache.kafka.common.utils.Utils;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ProducerTest {

    @Test
    void everyMessageIsKeyedByGameAndStaysInOrder() throws InterruptedException {
        MockProducer<String, PlayEvent> producer =
                new MockProducer<>(true, null, new StringSerializer(), new PlayEventSerializer());
        List<PlayEvent> events = GameSimulator.simulate("run1", GameSimulator.GAMES, 20, 311);

        assertEquals(0, PlayByPlayProducer.publish(producer, events, 0));

        assertEquals(events.size(), producer.history().size());
        Map<String, Integer> lastSequence = new HashMap<>();
        for (ProducerRecord<String, PlayEvent> record : producer.history()) {
            assertEquals(record.value().gameId(), record.key());
            int previous = lastSequence.getOrDefault(record.key(), 0);
            assertEquals(previous + 1, record.value().sequence());
            lastSequence.put(record.key(), record.value().sequence());
        }
    }

    @Test
    void theThreeGamesLandOnThreeDifferentPartitions() {
        // The same formula Kafka's default partitioner uses for a keyed message.
        long distinct = GameSimulator.GAMES.stream()
                .map(game -> Utils.toPositive(Utils.murmur2(game.getBytes(StandardCharsets.UTF_8)))
                        % KafkaSettings.PARTITIONS)
                .distinct()
                .count();

        assertEquals(3, distinct);
    }

    @Test
    void officialScoreIsTheSumOfThePointsSent() {
        List<PlayEvent> events = GameSimulator.simulate("run1", GameSimulator.GAMES, 60, 311);

        for (PlayEvent end : events.stream().filter(e -> e.type() == PlayType.GAME_END).toList()) {
            Map<String, Integer> summed = events.stream()
                    .filter(e -> e.gameId().equals(end.gameId()) && e.type() != PlayType.GAME_END)
                    .collect(Collectors.groupingBy(PlayEvent::team, Collectors.summingInt(PlayEvent::points)));
            end.officialScore().forEach(
                    (team, points) -> assertEquals(points, summed.getOrDefault(team, 0)));
        }
    }

    @Test
    void theSameSeedGivesTheSameGame() {
        assertEquals(
                GameSimulator.simulate("run1", GameSimulator.GAMES, 30, 7),
                GameSimulator.simulate("run1", GameSimulator.GAMES, 30, 7));
    }
}
