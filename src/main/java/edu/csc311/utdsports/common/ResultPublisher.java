package edu.csc311.utdsports.common;

import org.apache.kafka.clients.producer.Producer;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.apache.kafka.clients.producer.RecordMetadata;
import org.apache.kafka.common.KafkaException;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Future;

/**
 * Lets a consumer publish what it computed. The rule for using it: call awaitStored() BEFORE committing
 * the input offset, so we never say "done" while the result could still be lost.
 */
public final class ResultPublisher {

    private final Producer<String, String> producer;
    private final List<Future<RecordMetadata>> pending = new ArrayList<>();

    public ResultPublisher(Producer<String, String> producer) {
        this.producer = producer;
    }

    public void publish(String topic, String key, Object value) {
        pending.add(producer.send(new ProducerRecord<>(topic, key, Json.write(value))));
    }

    /** Blocks until Kafka has stored everything published so far; throws if any send failed. */
    public void awaitStored() {
        if (pending.isEmpty()) {
            return;
        }
        producer.flush();
        try {
            for (Future<RecordMetadata> send : pending) {
                send.get();
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new KafkaException("Interrupted while publishing results", e);
        } catch (ExecutionException e) {
            throw new KafkaException("Could not publish a result", e.getCause());
        } finally {
            pending.clear();
        }
    }
}
