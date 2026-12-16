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
        } else {
            clients.send(client, Message.authFail("Please log in first"));
        }
    }

    private void routeAfterLogin(Client client, Message message) {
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
    }
}
