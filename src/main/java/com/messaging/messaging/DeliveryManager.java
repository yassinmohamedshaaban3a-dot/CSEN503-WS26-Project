package com.messaging.messaging;

import java.util.LinkedHashMap;
import java.util.Map;

import org.springframework.stereotype.Component;

import com.messaging.protocol.Message;

/**
 * Remembers every chat message the server has accepted.
 * A message is stored before the sender gets its SERVER_ACK, so an accepted message is never lost
 * while the server runs, even if the receiver is offline.
 * (Person 3's database will replace this in-memory list later.)
 */
@Component
public class DeliveryManager {

    // Messages in the order they arrived, found by their id.
    private final Map<String, Message> messagesById = new LinkedHashMap<>();

    /**
     * Stores a new message and gives it the server's time.
     * Returns false, and changes nothing, if a message with the same id was already stored.
     * That happens when a phone resends because it never saw the SERVER_ACK.
     */
    public synchronized boolean store(Message message) {
        if (messagesById.containsKey(message.getId())) {
            return false;
        }
        message.setTs(System.currentTimeMillis());
        messagesById.put(message.getId(), message);
        return true;
    }
}
