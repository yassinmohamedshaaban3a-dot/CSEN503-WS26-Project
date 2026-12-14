package com.messaging.messaging;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;

import com.messaging.database.config.DatabaseConfig;
import com.messaging.database.repository.MessageRepository;
import com.messaging.database.repository.UserRepository;
import com.messaging.database.service.AuthenticationService;
import com.messaging.database.service.MessagePersistenceService;
import com.messaging.messaging.ClientManager.Client;
import com.messaging.protocol.JsonProtocol;
import com.messaging.protocol.Message;
import com.messaging.protocol.MessageType;
import com.messaging.statistics.ServerStatistics;

class MessageRouterTest {

    /** A fake phone: it remembers every message the server sends to it. */
    private static class FakePhone {
        final Client client;
        final List<Message> received = new ArrayList<>();

        FakePhone(ClientManager clients, String sessionId) throws Exception {
            WebSocketSession session = mock(WebSocketSession.class);
            when(session.getId()).thenReturn(sessionId);
            when(session.isOpen()).thenReturn(true);
            JsonProtocol protocol = new JsonProtocol();
            doAnswer(call -> {
                TextMessage frame = call.getArgument(0);
                received.add(protocol.decode(frame.getPayload()));
                return null;
            }).when(session).sendMessage(any());
            client = clients.add(session, protocol);
        }

        Message last() { return received.get(received.size() - 1); }
        boolean got(MessageType type) { return received.stream().anyMatch(m -> m.getType() == type); }
    }

    private ServerStatistics statistics;
    private ClientManager clients;
    private MessageRouter router;

    @TempDir
    Path folder;

    @BeforeEach
    void startAnEmptyServer() {
        DatabaseConfig db = new DatabaseConfig(folder.resolve("test.db").toString());
        UserRepository users = new UserRepository(db);

        statistics = new ServerStatistics();
        clients = new ClientManager(statistics);
        DeliveryManager delivery = new DeliveryManager(
                new MessagePersistenceService(new MessageRepository(db), users));
        router = new MessageRouter(clients, delivery, statistics, new AuthenticationService(users));
    }

    private Message of(MessageType type, String from, String to, String id, String payload) {
        Message message = new Message(type);
        message.setFrom(from);
        message.setTo(to);
        message.setId(id);
        message.setPayload(payload);
        return message;
    }

    private FakePhone loggedIn(String user, String sessionId) throws Exception {
        FakePhone phone = new FakePhone(clients, sessionId);
        router.route(phone.client, of(MessageType.REGISTER, user, null, null, "secret"));
        return phone;
    }

    @Test
    void registeringLogsInAndSendsAuthOkThenHistory() throws Exception {
        FakePhone alice = loggedIn("alice", "s1");

        assertEquals(MessageType.AUTH_OK, alice.received.get(0).getType());
        assertEquals(MessageType.HISTORY, alice.received.get(1).getType());
        assertTrue(clients.isOnline("alice"));
    }

    @Test
    void aTakenUsernameIsRefused() throws Exception {
        loggedIn("alice", "s1");
        FakePhone other = new FakePhone(clients, "s2");

        router.route(other.client, of(MessageType.REGISTER, "alice", null, null, "other"));

        assertEquals(MessageType.AUTH_FAIL, other.last().getType());
        assertFalse(other.client.isLoggedIn());
    }

    @Test
    void aWrongPasswordIsRefused() throws Exception {
        loggedIn("alice", "s1");
        FakePhone other = new FakePhone(clients, "s2");

        router.route(other.client, of(MessageType.LOGIN, "alice", null, null, "wrong"));

        assertEquals(MessageType.AUTH_FAIL, other.last().getType());
    }

    @Test
    void chattingBeforeLoginIsRefused() throws Exception {
        FakePhone stranger = new FakePhone(clients, "s1");

        router.route(stranger.client, of(MessageType.MESSAGE, "x", "bob", "1", "hi"));

        assertEquals(MessageType.AUTH_FAIL, stranger.last().getType());
    }

    @Test
    void aMessageIsConfirmedToTheSenderAndForwardedToTheReceiver() throws Exception {
        FakePhone alice = loggedIn("alice", "s1");
        FakePhone bob = loggedIn("bob", "s2");

        router.route(alice.client, of(MessageType.MESSAGE, "mallory", "bob", "m1", "hi bob"));

        assertEquals(MessageType.SERVER_ACK, alice.last().getType());
        assertEquals("m1", alice.last().getId());
        assertEquals(MessageType.MESSAGE, bob.last().getType());
        assertEquals("alice", bob.last().getFrom());   // the made-up sender "mallory" was replaced
        assertEquals("hi bob", bob.last().getPayload());
    }

    @Test
    void aResentMessageIsConfirmedAgainButForwardedOnlyOnce() throws Exception {
        FakePhone alice = loggedIn("alice", "s1");
        FakePhone bob = loggedIn("bob", "s2");

        router.route(alice.client, of(MessageType.MESSAGE, "alice", "bob", "m1", "hi"));
        router.route(alice.client, of(MessageType.MESSAGE, "alice", "bob", "m1", "hi"));

        long serverAcks = alice.received.stream().filter(m -> m.getType() == MessageType.SERVER_ACK).count();
        long forwarded = bob.received.stream().filter(m -> m.getType() == MessageType.MESSAGE).count();
        assertEquals(2, serverAcks);
        assertEquals(1, forwarded);
        assertEquals(1L, statistics.stats().get("messagesStored"));
        assertEquals(1L, statistics.stats().get("duplicatesIgnored"));
    }

    @Test
    void messagesSentWhileOfflineArriveInTheHistoryAtLogin() throws Exception {
        FakePhone alice = loggedIn("alice", "s1");
        loggedIn("bob", "s0");          // bob has an account ...
        clients.remove("s0");           // ... but goes offline
        router.route(alice.client, of(MessageType.MESSAGE, "alice", "bob", "m1", "are you there?"));

        FakePhone bob = new FakePhone(clients, "s2");
        router.route(bob.client, of(MessageType.LOGIN, "bob", null, null, "secret"));

        Message history = bob.received.get(1);
        assertEquals(MessageType.HISTORY, history.getType());
        assertEquals(1, history.getHistory().size());
        assertEquals("are you there?", history.getHistory().get(0).getPayload());
    }

    @Test
    void syncWithTheTokenFromLoginRestoresTheSession() throws Exception {
        FakePhone alice = loggedIn("alice", "s1");
        String token = alice.received.get(0).getPayload();
        FakePhone reconnected = new FakePhone(clients, "s2");

        router.route(reconnected.client, of(MessageType.SYNC, "alice", null, null, token));

        assertEquals(MessageType.HISTORY, reconnected.last().getType());
        assertTrue(reconnected.client.isLoggedIn());
    }

    @Test
    void syncWithoutTheTokenIsRefused() throws Exception {
        loggedIn("alice", "s1");
        FakePhone stranger = new FakePhone(clients, "s2");

        router.route(stranger.client, of(MessageType.SYNC, "alice", null, null, null));

        assertEquals(MessageType.AUTH_FAIL, stranger.last().getType());
        assertFalse(stranger.client.isLoggedIn());
    }

    @Test
    void aMessageToAnUnknownUserIsReportedAsFailed() throws Exception {
        FakePhone alice = loggedIn("alice", "s1");

        router.route(alice.client, of(MessageType.MESSAGE, "alice", "nobody", "m1", "hi"));

        assertEquals(MessageType.SEND_FAIL, alice.last().getType());
        assertEquals("m1", alice.last().getId());
        assertFalse(alice.got(MessageType.SERVER_ACK));
    }

    @Test
    void anAckReachesTheOriginalSender() throws Exception {
        FakePhone alice = loggedIn("alice", "s1");
        FakePhone bob = loggedIn("bob", "s2");

        router.route(bob.client, of(MessageType.ACK, null, "alice", "m1", null));

        assertEquals(MessageType.ACK, alice.last().getType());
        assertEquals("bob", alice.last().getFrom());
        assertFalse(bob.got(MessageType.ACK));
    }
}
