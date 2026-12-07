package com.messaging.protocol;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;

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
 * The browser has the same rules in cspEncode() and cspDecode() in client/app.js.
 */
public class CustomProtocol implements Message.Protocol {

    private static final String MAGIC = "CSP1";
    private static final String SEPARATOR = "|";

    @Override
    public String name() {
        return "custom";
    }

    // ---------- Message -> CSP/1 text ----------

    @Override
    public String encode(Message message) {
        String ts = message.getTs() == null ? "" : message.getTs().toString();
        return String.join(SEPARATOR,
                MAGIC,
                message.getType().name(),
                escape(message.getId()),
                escape(message.getFrom()),
                escape(message.getTo()),
                ts,
                escape(message.getIv()),
                escape(message.getPayload()));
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
        throw new UnsupportedOperationException("decoding is added in the next step");
    }
}
