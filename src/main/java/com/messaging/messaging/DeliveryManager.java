package com.messaging.messaging;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Component;

import com.messaging.protocol.Message;

/**
 * Reliable delivery: no message loss, no duplication, sync after reconnect.
 *
 * How the three requirements are met:
 *  - No loss: every MESSAGE is stored here BEFORE the server answers SERVER_ACK. The client
 *    keeps resending until it gets SERVER_ACK, and receivers that were offline get the
 *    message from HISTORY when they log in or SYNC.
 *  - No duplication: messages are keyed by the sender's id. A resent message is recognised,
 *    not stored again and not forwarded again (it still gets SERVER_ACK so the client stops).
 *  - Sync: the server stamps every message with its own clock ({@link #nextTs()}), strictly
 *    increasing, so "everything with ts >= X" is exact no matter how wrong the phone clocks are.
 *
 * TEMPORARY: messages are kept in memory. Person 3's MessagePersistenceService (SQLite) will
 * replace the map below; the public methods stay the same.
 */
@Component
public class DeliveryManager {

    /** Result of {@link #accept}: the stored message and whether it was a resend. */
    public record Accepted(Message message, boolean duplicate) { }

    private final Map<String, Message> byId = new LinkedHashMap<>();   // insertion order = ts order
    private long lastTs = 0;

    /**
     * Store a new message (stamping server time) or recognise a duplicate.
     * synchronized: two threads must never stamp the same ts or store the same id twice.
     */
    public synchronized Accepted accept(Message m) {
        Message existing = byId.get(m.getId());
        if (existing != null) return new Accepted(existing.copy(), true);

        Message stored = m.copy().setTs(nextTs());
        byId.put(stored.getId(), stored);
        return new Accepted(stored.copy(), false);
    }

    /** Server time in ms, but always at least 1 more than the previous stamp (unique + ordered). */
    private long nextTs() {
        lastTs = Math.max(System.currentTimeMillis(), lastTs + 1);
        return lastTs;
    }

    /** Every message the user sent or received, oldest first (sent after login). */
    public List<Message> historyFor(String user) {
        return since(user, 0);
    }

    /** Messages of the user with ts >= since (sent after SYNC). ">=" so nothing on the edge is lost;
     *  the client drops anything it already has by id. */
    public synchronized List<Message> since(String user, long since) {
        List<Message> out = new ArrayList<>();
        for (Message m : byId.values())
            if (m.getTs() >= since && (user.equals(m.getFrom()) || user.equals(m.getTo())))
                out.add(m.copy());
        return out;
    }

    public synchronized int size() {
        return byId.size();
    }
}
