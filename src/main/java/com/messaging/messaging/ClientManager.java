package com.messaging.messaging;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.Collection;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.handler.ConcurrentWebSocketSessionDecorator;

import com.messaging.protocol.Message;
import com.messaging.statistics.ServerStatistics;

/**
 * Keeps track of every open WebSocket connection and which user it belongs to.
 *
 * - One {@link Client} per socket. A user may have several sockets (two devices / tabs).
 * - Session tokens let a reconnecting client prove who it is without the password (SYNC).
 * - {@link #send} encodes with the protocol of THAT socket, so JSON and CSP/1 clients can
 *   talk to each other: the server always works with {@link Message} objects in between.
 * - Sending to one broken socket never affects the others (errors are caught per socket).
 */
@Component
public class ClientManager {

    private static final Logger log = LoggerFactory.getLogger(ClientManager.class);
    private static final int SEND_TIME_LIMIT_MS = 5_000;      // a stuck socket is dropped after 5 s
    private static final int SEND_BUFFER_LIMIT = 512 * 1024;  // max bytes queued for one slow socket

    /** One connected socket. */
    public static class Client {
        private final WebSocketSession session;   // thread-safe wrapper around the real socket
        private final Message.Codec codec;        // protocol chosen by the endpoint (/ws or /ws/custom)
        private volatile String user;             // null until LOGIN / REGISTER / SYNC succeeds

        Client(WebSocketSession session, Message.Codec codec) {
            this.session = session;
            this.codec = codec;
        }

        public String id()               { return session.getId(); }
        public Message.Codec codec()     { return codec; }
        public String user()             { return user; }
        public boolean isAuthenticated() { return user != null; }

        public String remoteAddress() {
            return session.getRemoteAddress() == null ? "?" : session.getRemoteAddress().toString();
        }
    }

    private final ServerStatistics stats;

    private final Map<String, Client> clients = new ConcurrentHashMap<>();             // socket id -> client
    private final Map<String, Set<Client>> online = new ConcurrentHashMap<>();         // user -> sockets
    private final Map<String, String> tokens = new ConcurrentHashMap<>();              // token -> user
    private final SecureRandom random = new SecureRandom();

    // TEMPORARY account store (username -> SHA-256 of password) so the server works today.
    // To be replaced by Person 3's AuthenticationService + UserRepository (SQLite).
    private final Map<String, String> accounts = new ConcurrentHashMap<>();

    public ClientManager(ServerStatistics stats) {
        this.stats = stats;
    }

    // ---------- connections ----------

    public Client add(WebSocketSession raw, Message.Codec codec) {
        // The decorator queues sends so two threads can never write to the socket at once.
        WebSocketSession safe = new ConcurrentWebSocketSessionDecorator(raw, SEND_TIME_LIMIT_MS, SEND_BUFFER_LIMIT);
        Client c = new Client(safe, codec);
        clients.put(raw.getId(), c);
        return c;
    }

    public Client get(String socketId) {
        return clients.get(socketId);
    }

    /** Socket closed: forget it. Other sockets (even of the same user) are untouched. */
    public Client remove(String socketId) {
        Client c = clients.remove(socketId);
        if (c != null && c.user != null) {
            online.computeIfPresent(c.user, (u, set) -> {
                set.remove(c);
                return set.isEmpty() ? null : set;    // returning null removes the user
            });
        }
        return c;
    }

    // ---------- sessions ----------

    /** Bind the socket to a user and return a new session token for SYNC after reconnect. */
    public String login(Client c, String user) {
        bind(c, user);
        byte[] bytes = new byte[24];
        random.nextBytes(bytes);
        String token = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        tokens.put(token, user);
        return token;
    }

    /** SYNC: accept the socket as `user` if the token was issued to that user. */
    public boolean resume(Client c, String user, String token) {
        if (user == null || token == null || !user.equals(tokens.get(token))) return false;
        bind(c, user);
        return true;
    }

    private void bind(Client c, String user) {
        c.user = user;
        online.computeIfAbsent(user, u -> ConcurrentHashMap.newKeySet()).add(c);
    }

    public boolean isOnline(String user) {
        return online.containsKey(user);
    }

    public Collection<String> onlineUsers() {
        return List.copyOf(online.keySet());
    }

    // ---------- temporary accounts (until Person 3's database is ready) ----------

    /** @return false if the username is already taken. */
    public boolean register(String user, String password) {
        return accounts.putIfAbsent(user, hash(user, password)) == null;
    }

    public boolean checkPassword(String user, String password) {
        String stored = accounts.get(user);
        return stored != null && MessageDigest.isEqual(
                stored.getBytes(StandardCharsets.UTF_8), hash(user, password).getBytes(StandardCharsets.UTF_8));
    }

    private static String hash(String user, String password) {
        try {
            MessageDigest sha = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(sha.digest((user + ":" + password).getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);       // SHA-256 is always available in Java
        }
    }

    // ---------- sending ----------

    /** Encode with this socket's protocol and send. Returns false if the socket is gone. */
    public boolean send(Client c, Message m) {
        if (!c.session.isOpen()) return false;
        String frame = c.codec.encode(m);
        try {
            c.session.sendMessage(new TextMessage(frame));
            stats.frameOut(c.codec.name(), frame.getBytes(StandardCharsets.UTF_8).length);
            return true;
        } catch (IOException | IllegalStateException e) {
            // Only this socket is affected; afterConnectionClosed() will clean it up.
            log.warn("send to {} ({}) failed: {}", c.user, c.id(), e.getMessage());
            return false;
        }
    }

    /** Send to every open socket of a user. Returns how many sockets got it. */
    public int sendToUser(String user, Message m) {
        int sent = 0;
        for (Client c : online.getOrDefault(user, Set.of()))
            if (send(c, m)) sent++;
        return sent;
    }

    /** Send to every socket of a user except one (e.g. the sender's other devices). */
    public void sendToUserExcept(String user, Client except, Message m) {
        for (Client c : online.getOrDefault(user, Set.of()))
            if (c != except) send(c, m);
    }
}
