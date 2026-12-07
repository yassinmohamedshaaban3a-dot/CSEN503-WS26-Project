package com.messaging.protocol;

import java.net.URLDecoder;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;

/**
 * Protocol 2 - CSP/1 ("Chat Simple Protocol", our own design), endpoint /ws/custom.
 *
 * One frame = one line of exactly 8 fields separated by '|', always in the same order:
 * <pre>
 *   CSP1|TYPE|id|from|to|ts|iv|payload
 *   CSP1|MESSAGE|9f..|alice|bob|1733600000000||hi%20there
 *   CSP1|SERVER_ACK|9f..|||1733600000000||
 * </pre>
 * Rules:
 *  - "CSP1" is a magic/version word: a frame that does not start with it is rejected.
 *  - Every field is percent-encoded (like encodeURIComponent in JavaScript), so a field can
 *    never contain '|' or a newline. An empty field means "not set".
 *  - HISTORY: payload = the CSP1 frames of each message joined by '\n', then percent-encoded.
 * Pros: fixed field positions, no field names, smaller frames. Cons: not self-describing.
 *
 * Must stay identical to cspEncode / cspDecode in client/app.js.
 */
public class CustomProtocol implements Message.Codec {

    static final String MAGIC = "CSP1";
    static final String SEP = "|";
    static final int FIELD_COUNT = 8;   // MAGIC + 7 message fields

    @Override
    public String name() { return "custom"; }

    @Override
    public String encode(Message m) {
        String payload = m.getPayload();
        if (m.getType() == MessageType.HISTORY) {
            StringBuilder lines = new StringBuilder();
            for (Message x : m.getHistory()) {
                if (lines.length() > 0) lines.append('\n');
                lines.append(encode(x));
            }
            payload = lines.toString();
        }
        return String.join(SEP,
                MAGIC,
                m.getType().name(),
                esc(m.getId()),
                esc(m.getFrom()),
                esc(m.getTo()),
                m.getTs() == null ? "" : m.getTs().toString(),
                esc(m.getIv()),
                esc(payload));
    }

    @Override
    public Message decode(String frame) throws Message.ProtocolException {
        // limit -1 keeps trailing empty fields ("...||" must still give 8 fields)
        String[] f = frame.split("\\|", -1);
        if (f.length != FIELD_COUNT) throw new Message.ProtocolException("expected 8 fields, got " + f.length);
        if (!MAGIC.equals(f[0])) throw new Message.ProtocolException("frame does not start with CSP1");

        Message m = new Message(JsonProtocol.parseType(unesc(f[1])));
        m.setId(unesc(f[2])).setFrom(unesc(f[3])).setTo(unesc(f[4])).setIv(unesc(f[6]));
        String ts = unesc(f[5]);
        if (ts != null) {
            try {
                m.setTs(Long.parseLong(ts));
            } catch (NumberFormatException e) {
                throw new Message.ProtocolException("ts must be a number");
            }
        }
        String payload = unesc(f[7]);
        if (m.getType() == MessageType.HISTORY) {
            if (payload != null)
                for (String line : payload.split("\n")) m.getHistory().add(decode(line));
        } else {
            m.setPayload(payload);
        }
        return m;
    }

    /** Percent-encode like JavaScript's encodeURIComponent (Java's encoder writes ' ' as '+'). */
    static String esc(String s) {
        if (s == null) return "";
        return URLEncoder.encode(s, StandardCharsets.UTF_8).replace("+", "%20");
    }

    /** Reverse of esc(); empty field -> null. */
    static String unesc(String s) throws Message.ProtocolException {
        if (s.isEmpty()) return null;
        try {
            return URLDecoder.decode(s.replace("+", "%2B"), StandardCharsets.UTF_8);
        } catch (IllegalArgumentException e) {
            throw new Message.ProtocolException("bad percent-encoding");
        }
    }
}
