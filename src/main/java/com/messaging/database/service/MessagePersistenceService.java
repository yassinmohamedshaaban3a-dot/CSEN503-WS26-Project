package com.messaging.database.service;

import com.messaging.database.model.StoredMessage;
import com.messaging.database.repository.MessageRepository;
import com.messaging.database.repository.UserRepository;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
public class MessagePersistenceService {
    private final MessageRepository messages;
    private final UserRepository users;

    public MessagePersistenceService(MessageRepository messages, UserRepository users) {
        this.messages = messages;
        this.users = users;
    }

    public boolean saveMessage(
            String clientMsgId, String fromUsername, String toUsername,
            String payload, String iv, String protocolType, long createdAt) {

        long senderId = users.getUserIdByUsername(fromUsername);
        long recipientId = users.getUserIdByUsername(toUsername);
        if (senderId == -1 || recipientId == -1 || payload == null) {
            throw new IllegalArgumentException(
                "Unknown sender, unknown recipient or empty message");
        }
        return messages.saveMessage(clientMsgId, senderId, recipientId, payload, iv, protocolType, createdAt);
    }

    public List<StoredMessage> getHistoryForUser(String username) {
        return messages.getHistoryForUser(users.getUserIdByUsername(username));
    }
}