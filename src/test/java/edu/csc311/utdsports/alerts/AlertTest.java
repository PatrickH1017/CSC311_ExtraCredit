package edu.csc311.utdsports.alerts;

import edu.csc311.utdsports.common.KafkaSettings;
import edu.csc311.utdsports.common.PlayEvent;
import edu.csc311.utdsports.common.PlayType;
import edu.csc311.utdsports.common.ResultPublisher;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.consumer.MockConsumer;
import org.apache.kafka.clients.consumer.OffsetAndMetadata;
import org.apache.kafka.clients.producer.MockProducer;
import org.apache.kafka.common.TopicPartition;
import org.apache.kafka.common.serialization.StringSerializer;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AlertTest {

    private static final TopicPartition PARTITION = new TopicPartition(KafkaSettings.TOPIC, 0);

    private final MockConsumer<String, PlayEvent> consumer = new MockConsumer<>("earliest");
    private final MockProducer<String, String> producer =
            new MockProducer<>(true, null, new StringSerializer(), new StringSerializer());
    private final ByteArrayOutputStream output = new ByteArrayOutputStream();

    private static PlayEvent play(PlayType type, int yards) {
        return new PlayEvent("run1", "HAWKS-BEARS", 1, type, "HAWKS", yards, 0, 0, null);
    }

    @Test
    void bigPlaysAlertAndOrdinaryOnesDoNot() {
        assertTrue(AlertRules.alertFor(play(PlayType.TOUCHDOWN, 3)).isPresent());
        assertTrue(AlertRules.alertFor(play(PlayType.INTERCEPTION, 0)).isPresent());
        assertTrue(AlertRules.alertFor(play(PlayType.FUMBLE, 0)).isPresent());
        assertTrue(AlertRules.alertFor(play(PlayType.PASS, 20)).isPresent());
        assertTrue(AlertRules.alertFor(play(PlayType.PASS, 19)).isEmpty());
        assertTrue(AlertRules.alertFor(play(PlayType.INCOMPLETE, 0)).isEmpty());
    }

    @Test
    void theAlertIsPublishedAndThenTheOffsetIsCommitted() {
        AlertService service = serviceHoldingOneTouchdown();

        service.pollOnce(Duration.ZERO);

        assertEquals(KafkaSettings.ALERT_TOPIC, producer.history().get(0).topic());
        OffsetAndMetadata committed = consumer.committed(Set.of(PARTITION)).get(PARTITION);
        assertEquals(1, committed.offset());
        assertTrue(output.toString().contains("TOUCHDOWN HAWKS"));
        assertTrue(output.toString().contains("caught up"));
    }

    @Test
    void ifTheAlertCannotBePublishedTheOffsetIsNotCommitted() {
        AlertService service = serviceHoldingOneTouchdown();
        producer.sendException = new IllegalStateException("broker unavailable");

        assertThrows(IllegalStateException.class, () -> service.pollOnce(Duration.ZERO));

        assertNull(consumer.committed(Set.of(PARTITION)).get(PARTITION));
    }

    private AlertService serviceHoldingOneTouchdown() {
        AlertService service =
                new AlertService(consumer, new ResultPublisher(producer), new PrintStream(output));
        consumer.assign(List.of(PARTITION));
        consumer.updateBeginningOffsets(Map.of(PARTITION, 0L));
        consumer.updateEndOffsets(Map.of(PARTITION, 1L));
        service.onPartitionsAssigned(List.of(PARTITION));
        consumer.addRecord(new ConsumerRecord<>(
                KafkaSettings.TOPIC, 0, 0, "HAWKS-BEARS", play(PlayType.TOUCHDOWN, 40)));
        return service;
    }
}
