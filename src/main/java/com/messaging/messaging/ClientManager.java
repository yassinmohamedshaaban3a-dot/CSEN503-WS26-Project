package com.messaging.messaging;

import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

import org.springframework.stereotype.Component;
import org.springframework.web.socket.WebSocketSession;

import com.messaging.protocol.Message;

/**
 * Keeps track of every open connection (called a "client" here).
 * The server handles many phones at the same time on different threads,
 * so the maps are ConcurrentHashMaps, which are safe to use from several threads.
 */
@Component
public class ClientManager {

    /** One open connection to one phone (or browser tab). */
    public static class Client {

        private final WebSocketSession session;       // the connection itself
        private final Message.Protocol protocol;      // how this client writes messages: JSON or CSP/1
        private volatile String user;                 // who is logged in on it, null until login

        public Client(WebSocketSession session, Message.Protocol protocol) {
            this.session = session;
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

    public Client add(WebSocketSession session, Message.Protocol protocol) {
        Client client = new Client(session, protocol);
        clientsBySessionId.put(session.getId(), client);
        return client;
    }

    public Client get(String sessionId) {
        return clientsBySessionId.get(sessionId);
    }

    /** Forgets a connection that was closed. Other connections, even of the same user, are not touched. */
    public Client remove(String sessionId) {
        Client client = clientsBySessionId.remove(sessionId);
        if (client != null && client.isLoggedIn()) {
            Set<Client> sameUser = clientsByUser.get(client.getUser());
            if (sameUser != null) {
                sameUser.remove(client);
                if (sameUser.isEmpty()) {
                    clientsByUser.remove(client.getUser());
                }
            }
        }
        return client;
    }

    /** The user proved who they are: from now on this connection belongs to them. */
    public void login(Client client, String user) {
        client.user = user;
        clientsByUser.computeIfAbsent(user, name -> ConcurrentHashMap.newKeySet()).add(client);
    }

    public boolean isOnline(String user) {
        return clientsByUser.containsKey(user);
    }
}
