package com.messaging.protocol;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

/**
 * Protocol 1 - JSON over WebSocket, endpoint /ws.
 *
 * One JSON object per WebSocket text frame. Fields that are null are left out:
 * <pre>
 *   {"type":"MESSAGE","id":"9f..","from":"alice","to":"bob","ts":1733600000000,"payload":"hi"}
 *   {"type":"HISTORY","payload":[ {MESSAGE}, {MESSAGE}, ... ]}
 * </pre>
 * Pros: self-describing, easy to debug, any field order. Cons: field names repeat in every frame.
 */
public class JsonProtocol implements Message.Codec {

    private final ObjectMapper mapper = new ObjectMapper();

    @Override
    public String name() { return "json"; }

    @Override
    public String encode(Message m) {
        try {
            return mapper.writeValueAsString(toNode(m));
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("cannot encode " + m, e);   // cannot happen for our own nodes
        }
    }

    private ObjectNode toNode(Message m) {
        ObjectNode n = mapper.createObjectNode();
        n.put("type", m.getType().name());
        putIfSet(n, "id", m.getId());
        putIfSet(n, "from", m.getFrom());
        putIfSet(n, "to", m.getTo());
        if (m.getTs() != null) n.put("ts", m.getTs());
        putIfSet(n, "iv", m.getIv());
        if (m.getType() == MessageType.HISTORY) {
            ArrayNode list = n.putArray("payload");
            for (Message x : m.getHistory()) list.add(toNode(x));
        } else {
            putIfSet(n, "payload", m.getPayload());
        }
        return n;
    }

    private static void putIfSet(ObjectNode n, String field, String value) {
        if (value != null) n.put(field, value);
    }

    @Override
    public Message decode(String frame) throws Message.ProtocolException {
        JsonNode n;
        try {
            n = mapper.readTree(frame);
        } catch (JsonProcessingException e) {
            throw new Message.ProtocolException("invalid JSON");
        }
        return fromNode(n);
    }

    private Message fromNode(JsonNode n) throws Message.ProtocolException {
        if (n == null || !n.isObject()) throw new Message.ProtocolException("frame is not a JSON object");
        Message m = new Message(parseType(text(n, "type")));
        m.setId(text(n, "id")).setFrom(text(n, "from")).setTo(text(n, "to")).setIv(text(n, "iv"));
        JsonNode ts = n.get("ts");
        if (ts != null && !ts.isNull()) {
            if (!ts.canConvertToLong()) throw new Message.ProtocolException("ts must be a number");
            m.setTs(ts.asLong());
        }
        JsonNode payload = n.get("payload");
        if (m.getType() == MessageType.HISTORY && payload != null && payload.isArray()) {
            for (JsonNode x : payload) m.getHistory().add(fromNode(x));
        } else {
            m.setPayload(text(n, "payload"));
        }
        return m;
    }

    private static String text(JsonNode n, String field) throws Message.ProtocolException {
        JsonNode v = n.get(field);
        if (v == null || v.isNull()) return null;
        if (!v.isValueNode()) throw new Message.ProtocolException("field '" + field + "' must be a value");
        return v.asText();
    }

    static MessageType parseType(String type) throws Message.ProtocolException {
        if (type == null) throw new Message.ProtocolException("missing type");
        try {
            return MessageType.valueOf(type);
        } catch (IllegalArgumentException e) {
            throw new Message.ProtocolException("unknown type " + type);
        }
    }
}
