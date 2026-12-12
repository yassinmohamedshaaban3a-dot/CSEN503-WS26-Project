package com.messaging.database;

import com.messaging.database.config.DatabaseConfig;
import com.messaging.database.model.StoredMessage;
import com.messaging.database.repository.MessageRepository;
import com.messaging.database.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class MessageRepositoryTest {

    @TempDir
    Path tempDir;

    private UserRepository userRepository;
    private MessageRepository messageRepository;
    private long aliceId;
    private long bobId;

    @BeforeEach
    void setUp() {
        DatabaseConfig db = new DatabaseConfig(tempDir.resolve("test.db").toString());
        userRepository = new UserRepository(db);
        messageRepository = new MessageRepository(db);

        aliceId = userRepository.insertUser("alice", "h1", 1000L).orElseThrow().id();
        bobId = userRepository.insertUser("bob", "h2", 1000L).orElseThrow().id();
    }

    @Test
    void saveMessageAndBlockDuplicateClientMsgId() {
        boolean first = messageRepository.saveMessage("msg-1", aliceId, bobId, "cipher1", "iv1", "JSON", 2000L);
        boolean duplicate = messageRepository.saveMessage("msg-1", aliceId, bobId, "cipher1", "iv1", "JSON", 2000L);

        assertTrue(first);
        assertFalse(duplicate);
    }

    @Test
    void getHistoryForUserReturnsMessagesInChronologicalOrder() {
        messageRepository.saveMessage("msg-2", bobId, aliceId, "reply", "iv2", "JSON", 3000L);
        messageRepository.saveMessage("msg-1", aliceId, bobId, "hello", "iv1", "JSON", 2000L);

        List<StoredMessage> history = messageRepository.getHistoryForUser(aliceId);
        assertEquals(2, history.size());

        assertEquals("msg-1", history.get(0).clientMsgId());
        assertEquals("alice", history.get(0).sender());
        assertEquals("bob", history.get(0).recipient());
        assertEquals("iv1", history.get(0).iv());

        assertEquals("msg-2", history.get(1).clientMsgId());
        assertEquals("bob", history.get(1).sender());
        assertEquals("alice", history.get(1).recipient());
    }
}