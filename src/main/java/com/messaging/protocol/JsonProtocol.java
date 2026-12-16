package com.messaging.protocol;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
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
public class JsonProtocol implements Message.Protocol {

    private final ObjectMapper mapper = new ObjectMapper();

    @Override
    public String name() {
        return "json";
    }

    // ---------- Message -> JSON text ----------

    @Override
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
        if (message.getType() == MessageType.HISTORY) {
            // the browser expects the old messages as a JSON array in "payload"
            ArrayNode list = json.putArray("payload");
            for (Message oldMessage : message.getHistory()) {
                list.add(toJson(oldMessage));
            }
        } else {
            putIfSet(json, "payload", message.getPayload());
        }
        return json;
    }

    private void putIfSet(ObjectNode json, String field, String value) {
        if (value != null) {
            json.put(field, value);
        }
    }

    // ---------- JSON text -> Message ----------

    @Override
    public Message decode(String text) throws Message.BadFrameException {
        return fromJson(parse(text));
    }

    private JsonNode parse(String text) throws Message.BadFrameException {
        try {
            return mapper.readTree(text);
        } catch (JsonProcessingException e) {
            throw new Message.BadFrameException("not valid JSON");
        }
    }

    private Message fromJson(JsonNode json) throws Message.BadFrameException {
        if (!json.isObject()) {
            throw new Message.BadFrameException("a JSON object was expected");
        }
        Message message = new Message(readType(json));
        message.setId(readText(json, "id"));
        message.setFrom(readText(json, "from"));
        message.setTo(readText(json, "to"));
        message.setTs(readTimestamp(json));
        message.setIv(readText(json, "iv"));
        if (message.getType() == MessageType.HISTORY) {
            JsonNode list = json.get("payload");
            if (list != null && list.isArray()) {
                for (JsonNode item : list) {
                    message.getHistory().add(fromJson(item));
                }
            }
        } else {
            message.setPayload(readText(json, "payload"));
        }
        return message;
    }

    /** The "ts" field as a number, or null when the field is missing. */
    private Long readTimestamp(JsonNode json) throws Message.BadFrameException {
        JsonNode value = json.get("ts");
        if (value == null || value.isNull()) {
            return null;
        }
        if (!value.isNumber()) {
            throw new Message.BadFrameException("ts must be a number");
        }
        return value.asLong();
    }

    private MessageType readType(JsonNode json) throws Message.BadFrameException {
        String name = readText(json, "type");
        if (name == null) {
            throw new Message.BadFrameException("missing type");
        }
        try {
            return MessageType.valueOf(name);
        } catch (IllegalArgumentException e) {
            throw new Message.BadFrameException("unknown type " + name);
        }
    }

    /** The text of a field, or null when the field is missing. */
    private String readText(JsonNode json, String field) {
        JsonNode value = json.get(field);
        if (value == null || value.isNull()) {
            return null;
        }
        return value.asText();
    }
}
