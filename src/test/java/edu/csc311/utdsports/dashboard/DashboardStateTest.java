package edu.csc311.utdsports.dashboard;

import edu.csc311.utdsports.common.KafkaSettings;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

class DashboardStateTest {

    private final DashboardState state = new DashboardState();

    private void play(String run, int sequence) {
        state.accept(KafkaSettings.TOPIC, 0, sequence, """
                {"runId":"%s","gameId":"A-B","sequence":%d,"type":"RUN"}""".formatted(run, sequence));
    }

    private void stats(String run) {
        state.accept(KafkaSettings.STATS_TOPIC, 0, 0, """
                {"gameId":"A-B","stats":{"runId":"%s","lastSequence":1},"verified":null}""".formatted(run));
    }

    @Test
    void totalsFromAnEarlierRunAreNotShownForTheNewGame() {
        play("old", 1);
        stats("old");
        assertNotNull(state.view().games().get(0).stats());

        play("new", 1);

        assertNull(state.view().games().get(0).stats());
    }

    @Test
    void aRepeatedAlertAppearsOnce() {
        play("r", 4);
        String alert = """
                {"runId":"r","gameId":"A-B","sequence":4,"text":"TOUCHDOWN A","recovered":false}""";
        state.accept(KafkaSettings.ALERT_TOPIC, 0, 0, alert);
        state.accept(KafkaSettings.ALERT_TOPIC, 0, 1, alert);

        assertEquals(1, state.view().alerts().size());
    }

    @Test
    void playsAndAlertsFromAnEarlierRunAreHidden() {
        play("old", 4);
        state.accept(KafkaSettings.ALERT_TOPIC, 0, 0, """
                {"runId":"old","gameId":"A-B","sequence":4,"text":"TOUCHDOWN A","recovered":false}""");

        play("new", 1);

        assertEquals(0, state.view().alerts().size());
        assertEquals(1, state.view().plays().size());
        assertEquals("new", state.view().plays().get(0).path("runId").asText());
    }

    @Test
    void badMessagesAreIgnored() {
        state.accept(KafkaSettings.TOPIC, 0, 0, "not json");
        state.accept(KafkaSettings.TOPIC, 0, 1, "42");

        assertEquals(0, state.view().plays().size());
    }
}
