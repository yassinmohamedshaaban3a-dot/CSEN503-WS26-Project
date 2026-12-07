package com.messaging.protocol;

import java.util.ArrayList;
import java.util.List;

/**
 * One application-layer message, independent of how it is written on the wire.
 *
 * Both protocols (JSON and CSP/1) carry exactly these 7 fields:
 *   type, id, from, to, ts, iv, payload
 * A field that does not apply to a type is null. HISTORY is the only type whose payload is a
 * list of messages; it is kept in {@link #history} instead of {@link #payload}.
 */
public class Message {

    private MessageType type;
    private String id;          // unique message id chosen by the sender (used for de-duplication)
    private String from;        // sender username
    private String to;          // receiver username
    private Long ts;            // server time in ms (set by the server when it stores a MESSAGE)
    private String iv;          // AES-GCM IV when the payload is encrypted, otherwise null
    private String payload;     // text, ciphertext, password, token or reason (depends on type)
    private List<Message> history = new ArrayList<>();   // only for HISTORY

    /**
     * A wire format for {@link Message}. Implemented by {@link JsonProtocol} and {@link CustomProtocol}.
     * The server picks the codec from the WebSocket path the client connected to.
     */
    public interface Codec {
        /** Short name used in logs and statistics, e.g. "json". */
        String name();

        /** Message -> text frame. */
        String encode(Message m);

        /** Text frame -> Message. Throws {@link ProtocolException} for a malformed frame. */
        Message decode(String frame) throws ProtocolException;
    }

    /** Thrown when a frame does not follow the protocol (bad syntax, unknown type, ...). */
    public static class ProtocolException extends Exception {
        public ProtocolException(String reason) { super(reason); }
    }

    public Message() { }

    public Message(MessageType type) { this.type = type; }

    // ---------- small factories for the replies the server sends ----------

    public static Message authOk(String token) {
        return new Message(MessageType.AUTH_OK).setPayload(token);
    }

    public static Message authFail(String reason) {
        return new Message(MessageType.AUTH_FAIL).setPayload(reason);
    }

    public static Message serverAck(String id, long ts) {
        return new Message(MessageType.SERVER_ACK).setId(id).setTs(ts);
    }

    public static Message history(List<Message> messages) {
        Message m = new Message(MessageType.HISTORY);
        m.history = new ArrayList<>(messages);
        return m;
    }

    /** Copy of this message (used so stored messages are never changed by later code). */
    public Message copy() {
        Message c = new Message(type).setId(id).setFrom(from).setTo(to).setTs(ts).setIv(iv).setPayload(payload);
        c.history = new ArrayList<>(history);
        return c;
    }

    // ---------- getters / fluent setters ----------

    public MessageType getType() { return type; }
    public Message setType(MessageType type) { this.type = type; return this; }

    public String getId() { return id; }
    public Message setId(String id) { this.id = id; return this; }

    public String getFrom() { return from; }
    public Message setFrom(String from) { this.from = from; return this; }

    public String getTo() { return to; }
    public Message setTo(String to) { this.to = to; return this; }

    public Long getTs() { return ts; }
    public Message setTs(Long ts) { this.ts = ts; return this; }

    public String getIv() { return iv; }
    public Message setIv(String iv) { this.iv = iv; return this; }

    public String getPayload() { return payload; }
    public Message setPayload(String payload) { this.payload = payload; return this; }

    public List<Message> getHistory() { return history; }
    public Message setHistory(List<Message> history) { this.history = new ArrayList<>(history); return this; }

    @Override
    public String toString() {
        // never prints the payload: it may be a password or private text
        return type + "{id=" + id + ", from=" + from + ", to=" + to + ", ts=" + ts + "}";
    }
}
