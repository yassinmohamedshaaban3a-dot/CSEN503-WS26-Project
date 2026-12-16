package com.messaging.protocol;

import java.net.URLDecoder;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * Protocol 2: CSP/1 ("Chat Simple Protocol"), a text format we designed ourselves.
 * Used on the WebSocket path /ws/custom.
 *
 * One frame is one line with 8 fields separated by '|', always in the same order:
 *
 *     CSP1|TYPE|id|from|to|ts|iv|payload
 *
 * Example (a message from alice to bob):
 *
 *     CSP1|MESSAGE|a1b2|alice|bob|1733600000000||hello%20bob
 *
 * Rules:
 *  - The first field is always "CSP1". It names the protocol and its version.
 *  - A field that is not set is empty (see "iv" above).
 *  - Every field is percent-encoded, so a '|' or a line break typed by a user
 *    can never be confused with the separators ("hello bob" becomes "hello%20bob").
 *
 * Good: short frames, fixed positions, nothing to look up by name.
 * Not so good: harder to read by eye, and the field order must never change.
 *
 * The browser has the same rules in encode() and decode() in client/app.js.
 */
public class CustomProtocol implements Message.Protocol {

    private static final String MAGIC = "CSP1";
    private static final String SEPARATOR = "|";
    private static final int FIELD_COUNT = 8;   // "CSP1" + the 7 fields of a Message

    @Override
    public String name() {
        return "custom";
    }

    // ---------- Message -> CSP/1 text ----------

    @Override
    public String encode(Message message) {
        String ts = "";
        if (message.getTs() != null) {
            ts = message.getTs().toString();
        }
        String payload = message.getPayload();
        if (message.getType() == MessageType.HISTORY) {
            payload = encodeHistory(message);
        }
        return String.join(SEPARATOR,
                MAGIC,
                message.getType().name(),
                escape(message.getId()),
                escape(message.getFrom()),
                escape(message.getTo()),
                ts,
                escape(message.getIv()),
                escape(payload));
    }

    /**
     * A HISTORY message has no text payload. Its old messages are written as CSP/1 frames,
     * one per line, and that block of lines becomes the payload field.
     */
    private String encodeHistory(Message history) {
        List<String> frames = new ArrayList<>();
        for (Message oldMessage : history.getHistory()) {
            frames.add(encode(oldMessage));
        }
        return String.join("\n", frames);
    }

    /** Makes a field safe to put between separators. A field that is not set becomes empty. */
    private String escape(String field) {
        if (field == null) {
            return "";
        }
        // Java writes a space as '+', the browser writes it as %20, so use %20 on both sides.
        return URLEncoder.encode(field, StandardCharsets.UTF_8).replace("+", "%20");
    }

    // ---------- CSP/1 text -> Message ----------

    @Override
    public Message decode(String text) throws Message.BadFrameException {
        // The -1 keeps empty fields at the end ("a||" must still give 3 fields).
        String[] fields = text.split("\\|", -1);

        if (fields.length != FIELD_COUNT) {
            throw new Message.BadFrameException("expected " + FIELD_COUNT + " fields but got " + fields.length);
        }
        if (!fields[0].equals(MAGIC)) {
            throw new Message.BadFrameException("a CSP/1 frame must start with " + MAGIC);
        }

        Message message = new Message(readType(fields[1]));
        message.setId(unescape(fields[2]));
        message.setFrom(unescape(fields[3]));
        message.setTo(unescape(fields[4]));
        message.setTs(readTimestamp(fields[5]));
        message.setIv(unescape(fields[6]));

        String payload = unescape(fields[7]);
        if (message.getType() == MessageType.HISTORY) {
            decodeHistory(message, payload);
        } else {
            message.setPayload(payload);
        }
        return message;
    }

    /** Reads the frames (one per line) that encodeHistory() wrote into the payload. */
    private void decodeHistory(Message history, String payload) throws Message.BadFrameException {
        if (payload == null) {
            return;   // an empty history
        }
        for (String frame : payload.split("\n")) {
            history.getHistory().add(decode(frame));
        }
    }

    private MessageType readType(String name) throws Message.BadFrameException {
        try {
            return MessageType.valueOf(name);
        } catch (IllegalArgumentException e) {
            throw new Message.BadFrameException("unknown type " + name);
        }
    }

    private Long readTimestamp(String field) throws Message.BadFrameException {
        if (field.isEmpty()) {
            return null;
        }
        try {
            return Long.parseLong(field);
        } catch (NumberFormatException e) {
            throw new Message.BadFrameException("ts must be a number");
        }
    }

    /** Undoes escape(). An empty field means "not set", so it becomes null. */
    private String unescape(String field) throws Message.BadFrameException {
        if (field.isEmpty()) {
            return null;
        }
        try {
            // A '+' in the text is a real plus sign here (the browser sends it as %2B), not a space.
            return URLDecoder.decode(field.replace("+", "%2B"), StandardCharsets.UTF_8);
        } catch (IllegalArgumentException e) {
            throw new Message.BadFrameException("bad percent-code in a field");
        }
    }
}
