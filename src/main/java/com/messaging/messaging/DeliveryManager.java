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
}
