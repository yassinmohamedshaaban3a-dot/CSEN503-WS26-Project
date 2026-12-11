package com.messaging.database.model;

public record User(long id, String username, String passwordHash, long createdAt) {}