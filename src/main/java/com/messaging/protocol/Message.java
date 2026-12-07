package com.messaging.protocol;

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

    public Message() { }

    public Message(MessageType type) {
        this.type = type;
    }

    public MessageType getType() { return type; }
    public void setType(MessageType type) { this.type = type; }

    public String getId() { return id; }
    public void setId(String id) { this.id = id; }

    public String getFrom() { return from; }
    public void setFrom(String from) { this.from = from; }

    public String getTo() { return to; }
    public void setTo(String to) { this.to = to; }
}
