package com.messaging.protocol;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;

/**
 * Protocol 1: JSON. Used on the WebSocket path /ws.
 *
 * One JSON object per WebSocket frame. Fields that are not set are left out:
 *
 *     {"type":"MESSAGE","id":"a1b2","from":"alice","to":"bob","ts":1733600000000,"payload":"hello"}
 *
 * Good: easy to read and debug, the field order does not matter.
 * Not so good: every frame repeats the field names, so frames are a bit longer.
 */
public class JsonProtocol {

    private final ObjectMapper mapper = new ObjectMapper();

    public String name() {
        return "json";
    }

    // ---------- Message -> JSON text ----------

    public String encode(Message message) {
        return toJson(message).toString();
    }

    private ObjectNode toJson(Message message) {
        ObjectNode json = mapper.createObjectNode();
        json.put("type", message.getType().name());
        putIfSet(json, "id", message.getId());
        putIfSet(json, "from", message.getFrom());
        putIfSet(json, "to", message.getTo());
        if (message.getTs() != null) {
            json.put("ts", message.getTs());
        }
        putIfSet(json, "iv", message.getIv());
        putIfSet(json, "payload", message.getPayload());
        return json;
    }

    private void putIfSet(ObjectNode json, String field, String value) {
        if (value != null) {
            json.put(field, value);
        }
    }
}
