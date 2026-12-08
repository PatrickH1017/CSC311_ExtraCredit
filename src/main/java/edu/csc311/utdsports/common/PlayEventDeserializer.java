package edu.csc311.utdsports.common;

import org.apache.kafka.common.serialization.Deserializer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;

/** Consumers use this to turn JSON bytes back into a PlayEvent. */
public class PlayEventDeserializer implements Deserializer<PlayEvent> {

    private static final Logger LOG = LoggerFactory.getLogger(PlayEventDeserializer.class);

    @Override
    public PlayEvent deserialize(String topic, byte[] data) {
        if (data == null) {
            return null;
        }
        try {
            return Json.MAPPER.readValue(data, PlayEvent.class);
        } catch (IOException e) {
            // A "poison pill": if we threw here, the consumer would fail on this same message forever.
            // Returning null lets the consumer skip it and keep going.
            LOG.warn("Skipping a message that is not a valid PlayEvent: {}", e.getMessage());
            return null;
        }
    }
}
