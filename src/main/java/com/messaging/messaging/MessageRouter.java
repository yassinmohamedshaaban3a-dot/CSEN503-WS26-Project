package com.messaging.messaging;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import org.springframework.stereotype.Component;

import com.messaging.database.service.AuthenticationService;
import com.messaging.database.service.AuthenticationService.AuthResult;
import com.messaging.messaging.ClientManager.Client;
import com.messaging.protocol.Message;
import com.messaging.protocol.MessageType;
import com.messaging.statistics.ServerStatistics;

/**
 * Decides what to do with each message a client sends.
 * Before login a client may only REGISTER or LOGIN. After login it may chat.
 */
@Component
public class MessageRouter {

    private final ClientManager clients;
    private final DeliveryManager delivery;
    private final ServerStatistics statistics;
    private final AuthenticationService accounts;   // Person 3's class: accounts in the database

    // The secret token each logged-in user got in AUTH_OK.
    private final Map<String, String> tokenByUser = new ConcurrentHashMap<>();

    public MessageRouter(ClientManager clients, DeliveryManager delivery, ServerStatistics statistics,
                         AuthenticationService accounts) {
        this.clients = clients;
        this.delivery = delivery;
        this.statistics = statistics;
        this.accounts = accounts;
    }

    public void route(Client client, Message message) {
        if (client.isLoggedIn()) {
            routeAfterLogin(client, message);
        } else {
            routeBeforeLogin(client, message);
        }
    }

    private void routeBeforeLogin(Client client, Message message) {
        if (message.getType() == MessageType.REGISTER) {
            register(client, message);
        } else if (message.getType() == MessageType.LOGIN) {
            login(client, message);
        } else if (message.getType() == MessageType.SYNC) {
            syncAfterReconnect(client, message);
        } else {
            clients.send(client, Message.authFail("Please log in first"));
        }
    }

    private void routeAfterLogin(Client client, Message message) {
        if (message.getType() == MessageType.MESSAGE) {
            chat(client, message);
        } else if (message.getType() == MessageType.ACK) {
            forwardAck(client, message);
        } else if (message.getType() == MessageType.SYNC) {
            sendHistory(client);
        }
    }

    /**
     * Save first, then confirm to the sender, then pass the message to the receiver.
     * A message saved before is confirmed again but not passed on again.
     */
    private void chat(Client client, Message message) {
        if (isBlank(message.getId()) || isBlank(message.getTo()) || message.getPayload() == null) {
            return;   // an incomplete message
        }
        // Never believe the "from" the client wrote: use who is logged in on this connection.
        message.setFrom(client.getUser());

        boolean isNew;
        try {
            isNew = delivery.store(message, client.getProtocol().name());
        } catch (IllegalArgumentException e) {
            // The receiver is not registered: tell the sender.
            clients.send(client, Message.sendFail(message.getId(), "No user called " + message.getTo()));
            return;
        }

        clients.send(client, Message.serverAck(message.getId()));
        if (isNew) {
            statistics.messageStored();
            clients.sendToUser(message.getTo(), message);
        } else {
            statistics.duplicateIgnored();
        }
    }

    /** The receiver got a message: tell the person who sent it. */
    private void forwardAck(Client client, Message ack) {
        if (isBlank(ack.getId()) || isBlank(ack.getTo())) {
            return;
        }
        ack.setFrom(client.getUser());
        clients.sendToUser(ack.getTo(), ack);
    }

    private boolean isBlank(String text) {
        return text == null || text.isBlank();
    }

    private void register(Client client, Message message) {
        String user = message.getFrom();
        String password = message.getPayload();

        // A username is 1 to 32 letters, digits, _ . or -
        if (user == null || !user.matches("[A-Za-z0-9_.-]{1,32}")) {
            clients.send(client, Message.authFail("Username must be 1-32 letters, digits, _ . or -"));
        } else if (password == null || password.isEmpty()) {
            clients.send(client, Message.authFail("Password is required"));
        } else {
            AuthResult result = accounts.register(user, password);
            finishLogin(client, result);
        }
    }

    private void login(Client client, Message message) {
        AuthResult result = accounts.login(message.getFrom(), message.getPayload());
        finishLogin(client, result);
    }

    /** The database says whether the username and password were accepted. */
    private void finishLogin(Client client, AuthResult result) {
        if (!result.success()) {
            clients.send(client, Message.authFail(result.message()));
            return;
        }
        String user = result.username();
        clients.login(client, user);

        // One token per user, so logging in on a second device does not sign out the first.
        tokenByUser.putIfAbsent(user, UUID.randomUUID().toString());
        clients.send(client, Message.authOk(tokenByUser.get(user)));
        sendHistory(client);
    }

    /**
     * After a dropped connection the browser sends SYNC with its token instead of a password.
     * Without the right token, anyone could ask for another user's messages.
     */
    private void syncAfterReconnect(Client client, Message message) {
        String user = message.getFrom();
        String token = message.getPayload();
        if (user == null || token == null || !token.equals(tokenByUser.get(user))) {
            clients.send(client, Message.authFail("Please log in first"));
            return;
        }
        clients.login(client, user);
        sendHistory(client);
    }

    /** Sends all the user's messages. The client skips the ones it already has. */
    private void sendHistory(Client client) {
        clients.send(client, Message.history(delivery.historyFor(client.getUser())));
    }
}
