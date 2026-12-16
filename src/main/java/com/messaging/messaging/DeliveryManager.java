package com.messaging.messaging;

import org.springframework.stereotype.Component;

import com.messaging.database.service.MessagePersistenceService;
import com.messaging.protocol.Message;

/**
 * Saves the chat messages in the database (Person 3's classes).
 * A message is saved before the sender gets SERVER_ACK, so it is not lost
 * if the receiver is offline or the server restarts.
 */
@Component
public class DeliveryManager {

    private final MessagePersistenceService database;

    public DeliveryManager(MessagePersistenceService database) {
        this.database = database;
    }

    /**
     * Saves a new message and gives it the server's time.
     * Returns false if a message with this id was saved before.
     * Throws IllegalArgumentException if the sender or receiver is not registered.
     */
    public boolean store(Message message, String protocolName) {
        long now = System.currentTimeMillis();
        boolean isNew = database.saveMessage(message.getId(), message.getFrom(), message.getTo(),
                message.getPayload(), message.getIv(), protocolName, now);
        if (isNew) {
            message.setTs(now);
        }
        return isNew;
    }
}
