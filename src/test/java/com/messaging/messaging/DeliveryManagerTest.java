package com.messaging.messaging;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.messaging.protocol.Message;
import com.messaging.protocol.MessageType;

class DeliveryManagerTest {

    private DeliveryManager delivery;

    @BeforeEach
    void startWithNothingStored() {
        delivery = new DeliveryManager();
    }

    private Message chat(String id, String from, String to) {
        Message message = new Message(MessageType.MESSAGE);
        message.setId(id);
        message.setFrom(from);
        message.setTo(to);
        message.setPayload("hello");
        return message;
    }

    @Test
    void aNewMessageIsStoredAndGetsTheServerTime() {
        Message message = chat("1", "alice", "bob");

        assertTrue(delivery.store(message));
        assertNotNull(message.getTs());
    }

    @Test
    void theSameIdIsStoredOnlyOnce() {
        delivery.store(chat("1", "alice", "bob"));

        assertFalse(delivery.store(chat("1", "alice", "bob")));
        assertEquals(1, delivery.historyFor("alice").size());
    }

    @Test
    void historyHoldsMessagesSentAndReceivedInOrder() {
        delivery.store(chat("1", "alice", "bob"));
        delivery.store(chat("2", "bob", "alice"));

        List<Message> history = delivery.historyFor("alice");

        assertEquals(2, history.size());
        assertEquals("1", history.get(0).getId());
        assertEquals("2", history.get(1).getId());
    }

    @Test
    void historyLeavesOutMessagesOfOtherPeople() {
        delivery.store(chat("1", "alice", "bob"));
        delivery.store(chat("2", "carol", "dave"));

        assertEquals(1, delivery.historyFor("bob").size());
        assertTrue(delivery.historyFor("erin").isEmpty());
    }
}
