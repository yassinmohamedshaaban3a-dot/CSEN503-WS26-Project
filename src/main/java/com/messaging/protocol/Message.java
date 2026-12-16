package com.messaging.protocol;

import java.util.ArrayList;
import java.util.List;

/**
 * One chat or control message. The same object is used whichever protocol
 * (JSON or CSP/1) carries it over the network.
 * A field that does not apply to a message type is null.
 */
public class Message {

    private MessageType type;   // what kind of message this is
    private String id;          // unique id made by the sender, used to spot duplicates
    private String from;        // username of the sender
    private String to;          // username of the receiver
    private Long ts;            // time in milliseconds, set by the server when it stores the message
    private String iv;          // encryption IV, only set when the payload is encrypted
    private String payload;     // the text (or ciphertext, password, reason ... depending on the type)

    // Only used by HISTORY messages: the old messages being sent to the client.
    private List<Message> history = new ArrayList<>();

    public Message() { }

    public Message(MessageType type) {
        this.type = type;
    }

    // ----- shortcuts for the replies the server sends -----

    public static Message authOk() {
        return new Message(MessageType.AUTH_OK);
    }

    /** The token is the secret the client sends back in SYNC after a reconnect. */
    public static Message authOk(String token) {
        Message message = authOk();
        message.setPayload(token);
        return message;
    }

    public static Message authFail(String reason) {
        Message message = new Message(MessageType.AUTH_FAIL);
        message.setPayload(reason);
        return message;
    }

    public static Message serverAck(String id) {
        Message message = new Message(MessageType.SERVER_ACK);
        message.setId(id);
        return message;
    }

    public static Message sendFail(String id, String reason) {
        Message message = new Message(MessageType.SEND_FAIL);
        message.setId(id);
        message.setPayload(reason);
        return message;
    }

    public static Message history(List<Message> oldMessages) {
        Message message = new Message(MessageType.HISTORY);
        message.setHistory(oldMessages);
        return message;
    }

    public MessageType getType() { return type; }
    public void setType(MessageType type) { this.type = type; }

    public String getId() { return id; }
    public void setId(String id) { this.id = id; }

    public String getFrom() { return from; }
    public void setFrom(String from) { this.from = from; }

    public String getTo() { return to; }
    public void setTo(String to) { this.to = to; }

    public Long getTs() { return ts; }
    public void setTs(Long ts) { this.ts = ts; }

    public String getIv() { return iv; }
    public void setIv(String iv) { this.iv = iv; }

    public String getPayload() { return payload; }
    public void setPayload(String payload) { this.payload = payload; }

    public List<Message> getHistory() { return history; }
    public void setHistory(List<Message> history) { this.history = history; }

    /** Short text for the server log. The payload is left out on purpose: it may be a password. */
    @Override
    public String toString() {
        return type + " id=" + id + " from=" + from + " to=" + to;
    }

    /**
     * A way of writing a Message as text and reading it back.
     * JsonProtocol and CustomProtocol both implement it, so the rest of the server
     * does not need to know which one a client uses.
     */
    public interface Protocol {

        /** Short name used in the logs and statistics: "json" or "custom". */
        String name();

        /** Message -> the text that is sent over the WebSocket. */
        String encode(Message message);

        /** Text received from the WebSocket -> Message. */
        Message decode(String text) throws BadFrameException;
    }

    /** Thrown when received text does not follow the protocol (for example it is not valid JSON). */
    public static class BadFrameException extends Exception {
        public BadFrameException(String reason) {
            super(reason);
        }
    }
}
