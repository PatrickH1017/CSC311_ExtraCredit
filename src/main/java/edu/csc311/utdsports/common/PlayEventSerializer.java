package edu.csc311.utdsports.common;

import com.fasterxml.jackson.core.JsonProcessingException;
import org.apache.kafka.common.errors.SerializationException;
import org.apache.kafka.common.serialization.Serializer;

/** Kafka only stores bytes. The producer uses this to turn a PlayEvent into JSON bytes. */
public class PlayEventSerializer implements Serializer<PlayEvent> {

    @Override
    public byte[] serialize(String topic, PlayEvent event) {
        if (event == null) {
            return null;
        }
        try {
            return Json.MAPPER.writeValueAsBytes(event);
        } catch (JsonProcessingException e) {
            throw new SerializationException("Could not serialize " + event, e);
        }
    }
}
