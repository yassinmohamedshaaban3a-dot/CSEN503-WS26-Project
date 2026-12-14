package com.messaging.messaging;

import java.io.IOException;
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
 * Keeps track of every open connection (called a "client" here).
 * The server handles many phones at the same time on different threads,
 * so the maps are ConcurrentHashMaps, which are safe to use from several threads.
 * login() and remove() are synchronized: only one thread at a time can run either of them,
 * so a user cannot be deleted while another thread is logging that user in.
 */
@Component
public class ClientManager {

    private static final Logger log = LoggerFactory.getLogger(ClientManager.class);

    // A send that takes longer than this, or a backlog bigger than this, means the phone is too slow.
    private static final int SEND_TIME_LIMIT_MS = 10_000;
    private static final int SEND_BUFFER_LIMIT_BYTES = 512 * 1024;

    /** One open connection to one phone (or browser tab). */
    public static class Client {

        private final WebSocketSession session;       // the connection itself
        private final Message.Protocol protocol;      // how this client writes messages: JSON or CSP/1
        private volatile String user;                 // who is logged in on it, null until login

        public Client(WebSocketSession session, Message.Protocol protocol) {
            // Several threads may send to the same phone at once; the decorator makes that safe.
            this.session = new ConcurrentWebSocketSessionDecorator(session, SEND_TIME_LIMIT_MS, SEND_BUFFER_LIMIT_BYTES);
            this.protocol = protocol;
        }

        public String getId() { return session.getId(); }
        public Message.Protocol getProtocol() { return protocol; }
        public String getUser() { return user; }
        public boolean isLoggedIn() { return user != null; }
    }

    // All open connections, found by the id Spring gives to each WebSocket session.
    private final Map<String, Client> clientsBySessionId = new ConcurrentHashMap<>();

    // The logged-in connections of each user. A user can have more than one at once
    // (for example the same account open on a phone and in a laptop tab).
    private final Map<String, Set<Client>> clientsByUser = new ConcurrentHashMap<>();

    private final ServerStatistics statistics;

    public ClientManager(ServerStatistics statistics) {
        this.statistics = statistics;
    }

    public Client add(WebSocketSession session, Message.Protocol protocol) {
        Client client = new Client(session, protocol);
        clientsBySessionId.put(session.getId(), client);
        return client;
    }

    public Client get(String sessionId) {
        return clientsBySessionId.get(sessionId);
    }

    /** Forgets a connection that was closed. Other connections, even of the same user, are not touched. */
    public synchronized Client remove(String sessionId) {
        Client client = clientsBySessionId.remove(sessionId);
        if (client != null && client.isLoggedIn()) {
            Set<Client> connections = clientsByUser.get(client.getUser());
            connections.remove(client);
            if (connections.isEmpty()) {
                clientsByUser.remove(client.getUser());   // no connection left: the user is offline
            }
        }
        return client;
    }

    /** The user proved who they are: from now on this connection belongs to them. */
    public synchronized void login(Client client, String user) {
        client.user = user;
        if (!clientsByUser.containsKey(user)) {
            clientsByUser.put(user, ConcurrentHashMap.newKeySet());
        }
        clientsByUser.get(user).add(client);
    }

    public boolean isOnline(String user) {
        return clientsByUser.containsKey(user);
    }

    /** Writes the message in the client's own protocol and sends it. Returns false if sending failed. */
    public boolean send(Client client, Message message) {
        try {
            String frame = client.getProtocol().encode(message);
            TextMessage text = new TextMessage(frame);
            client.session.sendMessage(text);
            statistics.frameSent(text.getPayloadLength());   // bytes, the same unit as bytesIn
            return true;
        } catch (IOException | RuntimeException e) {
            log.warn("Could not send {} to client {}: {}", message.getType(), client.getId(), e.getMessage());
            return false;
        }
    }

    /** Sends the message to every open connection of the user. Returns how many received it. */
    public int sendToUser(String user, Message message) {
        Set<Client> connections = clientsByUser.get(user);
        if (connections == null) {
            return 0;
        }
        int delivered = 0;
        for (Client client : connections) {
            if (send(client, message)) {
                delivered++;
            }
        }
        return delivered;
    }
}
