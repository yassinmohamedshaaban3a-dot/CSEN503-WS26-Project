package com.chat.db;

import java.util.List;
import java.util.UUID;

public class DatabaseSmokeTest {
    public static void main(String[] args) {
        DatabaseManager db = new DatabaseManager("chat_test.db");
        UserDAO userDAO = new UserDAO(db);
        MessageDAO messageDAO = new MessageDAO(db);

        var alice = userDAO.register("alice", "pass1234");
        if (!alice.success()) alice = userDAO.authenticate("alice", "pass1234");
        var bob = userDAO.register("bob", "pass5678");
        if (!bob.success()) bob = userDAO.authenticate("bob", "pass5678");
        System.out.println("Alice register: " + alice);
        System.out.println("Bob login: " + userDAO.authenticate("bob", "pass5678"));
        System.out.println("Bob bad login: " + userDAO.authenticate("bob", "wrong"));

        String msgId = UUID.randomUUID().toString();
        boolean savedFirst = messageDAO.saveMessage(msgId, alice.userId(), bob.userId(), "encrypted_hello", "JSON", false);
        boolean savedDup = messageDAO.saveMessage(msgId, alice.userId(), bob.userId(), "encrypted_hello", "JSON", false);
        System.out.println("Saved first: " + savedFirst + ", Duplicate blocked: " + !savedDup);

        List<MessageDAO.StoredMessage> pending = messageDAO.getUndeliveredMessages(bob.userId());
        System.out.println("Bob undelivered count: " + pending.size());

        messageDAO.markDelivered(pending.stream().map(MessageDAO.StoredMessage::id).toList());
        System.out.println("Bob undelivered after sync: " + messageDAO.getUndeliveredMessages(bob.userId()).size());
    }
}