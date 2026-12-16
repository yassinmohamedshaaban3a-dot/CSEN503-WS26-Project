package com.messaging.database.model;

public record StoredMessage(
    String clientMsgId,
    String sender,
    String recipient,
    String payload,
    String iv,
    long createdAt
) {}