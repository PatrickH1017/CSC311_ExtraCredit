package edu.csc311.utdsports.alerts;

import edu.csc311.utdsports.common.ConsumerSupport;
import edu.csc311.utdsports.common.KafkaSettings;
import edu.csc311.utdsports.common.PlayEvent;
import edu.csc311.utdsports.common.ResultPublisher;
import edu.csc311.utdsports.common.Topics;
import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.apache.kafka.clients.producer.KafkaProducer;

import java.time.Duration;
import java.util.List;

/** Application 3: big-play alerts. A different group id from the stats app, so it gets every message. */
public final class AlertConsumer {

    private AlertConsumer() {
    }

    public static void main(String[] args) {
        Topics.ensureTopics();
        try (KafkaProducer<String, String> producer =
                     new KafkaProducer<>(KafkaSettings.resultProducerProperties("alert-publisher"))) {
            KafkaConsumer<String, PlayEvent> consumer =
                    new KafkaConsumer<>(KafkaSettings.consumerProperties(KafkaSettings.ALERT_GROUP));
            AlertService service = new AlertService(consumer, new ResultPublisher(producer), System.out);

            System.out.println("Alert service running. Process id " + ProcessHandle.current().pid());
            consumer.subscribe(List.of(KafkaSettings.TOPIC), service);
            ConsumerSupport.runUntilStopped(consumer, () -> service.pollOnce(Duration.ofMillis(300)));
        }
    }
}
