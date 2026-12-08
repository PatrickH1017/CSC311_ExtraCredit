package edu.csc311.utdsports.common;

import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class SerializationTest {

    private final PlayEventSerializer serializer = new PlayEventSerializer();
    private final PlayEventDeserializer deserializer = new PlayEventDeserializer();

    @Test
    void anEventSurvivesTheRoundTripThroughBytes() {
        PlayEvent event = new PlayEvent("run1", "HAWKS-BEARS", 61, PlayType.GAME_END, "", 0, 0,
                1234L, Map.of("HAWKS", 21, "BEARS", 17));

        byte[] bytes = serializer.serialize("t", event);

        assertEquals(event, deserializer.deserialize("t", bytes));
    }

    @Test
    void garbageIsSkippedInsteadOfCrashingTheConsumer() {
        assertNull(deserializer.deserialize("t", "not json".getBytes(StandardCharsets.UTF_8)));
    }

    @Test
    void unknownFieldsFromANewerProducerAreIgnored() {
        String newer = """
                {"runId":"r","gameId":"A-B","sequence":1,"type":"RUN","team":"A","yards":4,
                 "points":0,"createdAtMillis":0,"officialScore":null,"weather":"rain"}""";

        PlayEvent event = deserializer.deserialize("t", newer.getBytes(StandardCharsets.UTF_8));

        assertEquals(4, event.yards());
    }
}
