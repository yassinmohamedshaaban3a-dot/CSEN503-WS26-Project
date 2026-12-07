package com.messaging.messaging;

import java.util.regex.Pattern;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import com.messaging.messaging.ClientManager.Client;
import com.messaging.protocol.Message;
import com.messaging.protocol.MessageType;
import com.messaging.statistics.ServerStatistics;

/**
 * Decides what to do with each decoded message (application-layer logic).
 *
 * Before login a socket may only send REGISTER, LOGIN or SYNC. After login:
 *  MESSAGE -> store (DeliveryManager), SERVER_ACK to the sender, forward to the receiver's sockets
 *  ACK     -> forward to the original sender (used for the delivered mark and latency)
 * The `from` field is always checked against the logged-in user, so nobody can send as someone else.
 */
@Component
public class MessageRouter {

    private static final Logger log = LoggerFactory.getLogger(MessageRouter.class);

    /** Allowed usernames: also used as the PeerJS id and must not contain the CSP/1 separator. */
    private static final Pattern USERNAME = Pattern.compile("[A-Za-z0-9_.-]{1,32}");

    private final ClientManager clients;
    private final DeliveryManager delivery;
    private final ServerStatistics stats;

    public MessageRouter(ClientManager clients, DeliveryManager delivery, ServerStatistics stats) {
        this.clients = clients;
        this.delivery = delivery;
        this.stats = stats;
    }

    public void route(Client c, Message m) {
        MessageType type = m.getType();
        if (!c.isAuthenticated()) {
            switch (type) {
                case REGISTER -> register(c, m);
                case LOGIN -> login(c, m);
                case SYNC -> sync(c, m);
                // e.g. outbox resend racing a SYNC that failed: ignore, the client will resend later
                default -> log.debug("ignored {} from unauthenticated socket {}", type, c.id());
            }
            return;
        }
        if (m.getFrom() != null && !m.getFrom().equals(c.user())) {
            log.warn("socket of {} tried to send as {}", c.user(), m.getFrom());
            stats.protocolError();
            return;
        }
        switch (type) {
            case MESSAGE -> message(c, m);
            case ACK -> ack(c, m);
            case SYNC -> sync(c, m);                       // also allowed when already logged in
            case REGISTER, LOGIN -> clients.send(c, Message.authFail("Already logged in"));
            default -> {                                   // server-only types sent by a client
                log.warn("unexpected {} from {}", type, c.user());
                stats.protocolError();
            }
        }
    }

    // ---------- authentication ----------

    private void register(Client c, Message m) {
        String user = m.getFrom(), password = m.getPayload();
        if (user == null || !USERNAME.matcher(user).matches()) {
            clients.send(c, Message.authFail("Username: 1-32 letters, digits, _ . -"));
        } else if (password == null || password.isEmpty()) {
            clients.send(c, Message.authFail("Enter a password"));
        } else if (!clients.register(user, password)) {
            clients.send(c, Message.authFail("Username already taken"));
        } else {
            log.info("registered {}", user);
            loggedIn(c, user);
        }
    }

    private void login(Client c, Message m) {
        if (m.getFrom() == null || m.getPayload() == null || !clients.checkPassword(m.getFrom(), m.getPayload())) {
            clients.send(c, Message.authFail("Wrong username or password"));
            return;
        }
        loggedIn(c, m.getFrom());
    }

    /** AUTH_OK with a session token, then the user's full history. */
    private void loggedIn(Client c, String user) {
        String token = clients.login(c, user);
        log.info("{} logged in from {} ({})", user, c.remoteAddress(), c.codec().name());
        clients.send(c, Message.authOk(token));
        clients.send(c, Message.history(delivery.historyFor(user)));
    }

    /** Reconnect: check the token, then send only what the client may have missed. */
    private void sync(Client c, Message m) {
        if (!clients.resume(c, m.getFrom(), m.getPayload())) {
            clients.send(c, Message.authFail("Session expired, please log in again"));
            return;
        }
        long since = m.getTs() == null ? 0 : m.getTs();
        log.info("{} resumed from {} ({}), syncing since {}", c.user(), c.remoteAddress(), c.codec().name(), since);
        clients.send(c, Message.history(delivery.since(c.user(), since)));
    }

    // ---------- chat ----------

    private void message(Client c, Message m) {
        if (m.getId() == null || m.getTo() == null || m.getPayload() == null) {
            log.warn("MESSAGE from {} without id/to/payload", c.user());
            stats.protocolError();
            return;
        }
        m.setFrom(c.user());                               // trust the socket, not the frame

        DeliveryManager.Accepted result = delivery.accept(m);
        Message stored = result.message();
        clients.send(c, Message.serverAck(stored.getId(), stored.getTs()));   // "it is safe now"

        if (result.duplicate()) {                          // a resend: already stored and forwarded
            stats.duplicateDropped();
            return;
        }
        stats.messageStored();
        if (clients.sendToUser(stored.getTo(), stored) > 0) stats.messageDelivered();
        // the sender's other devices also show the message they sent
        clients.sendToUserExcept(c.user(), c, stored);
        // receiver offline: nothing else to do, it is in HISTORY when they log in / SYNC
    }

    private void ack(Client c, Message m) {
        if (m.getId() == null || m.getTo() == null) return;
        // m.from was already checked against the socket's user
        clients.sendToUser(m.getTo(), new Message(MessageType.ACK).setId(m.getId()).setFrom(c.user()).setTo(m.getTo()));
    }
}
