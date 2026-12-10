package com.chat.db;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

public class MessageDAO {
    private final DatabaseManager db;

    public record StoredMessage(
        long id,
        String clientMsgId,
        long senderId,
        long recipientId,
        String payload,
        String protocolType,
        boolean delivered,
        long createdAt
    ) {}

    public MessageDAO(DatabaseManager db) {
        this.db = db;
    }

    /**
     * Saves a message. Returns false if clientMsgId already exists (prevents duplicates).
     */
    public synchronized boolean saveMessage(
            String clientMsgId, long senderId, long recipientId,
            String payload, String protocolType, boolean isDelivered) {

        String sql = """
            INSERT INTO messages
            (client_msg_id, sender_id, recipient_id, payload, protocol_type, is_delivered, created_at)
            VALUES (?, ?, ?, ?, ?, ?, ?)
        """;

        try (Connection conn = db.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {

            ps.setString(1, clientMsgId);
            ps.setLong(2, senderId);
            ps.setLong(3, recipientId);
            ps.setString(4, payload);
            ps.setString(5, protocolType);
            ps.setInt(6, isDelivered ? 1 : 0);
            ps.setLong(7, System.currentTimeMillis());
            ps.executeUpdate();
            return true;

        } catch (SQLException e) {
            if (e.getMessage() != null && e.getMessage().contains("UNIQUE")) {
                return false; // Duplicate message ignored cleanly
            }
            throw new RuntimeException("Failed to save message", e);
        }
    }

    /**
     * Fetches all undelivered messages for a user when they reconnect.
     */
    public List<StoredMessage> getUndeliveredMessages(long recipientId) {
        String sql = """
            SELECT id, client_msg_id, sender_id, recipient_id, payload, protocol_type, is_delivered, created_at
            FROM messages
            WHERE recipient_id = ? AND is_delivered = 0
            ORDER BY created_at ASC
        """;

        List<StoredMessage> list = new ArrayList<>();
        try (Connection conn = db.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {

            ps.setLong(1, recipientId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    list.add(mapRow(rs));
                }
            }
        } catch (SQLException e) {
            throw new RuntimeException("Failed to fetch undelivered messages", e);
        }
        return list;
    }

    /**
     * Marks a batch of messages as delivered after WebSocket push succeeds.
     */
    public synchronized void markDelivered(List<Long> messageIds) {
        if (messageIds == null || messageIds.isEmpty()) return;

        String sql = "UPDATE messages SET is_delivered = 1 WHERE id = ?";
        try (Connection conn = db.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {

            conn.setAutoCommit(false);
            for (Long id : messageIds) {
                ps.setLong(1, id);
                ps.addBatch();
            }
            ps.executeBatch();
            conn.commit();
        } catch (SQLException e) {
            throw new RuntimeException("Failed to mark messages delivered", e);
        }
    }

    /**
     * Retrieves full conversation history between two users (for cross-device sync).
     */
    public List<StoredMessage> getChatHistory(long userA, long userB, int limit) {
        String sql = """
            SELECT id, client_msg_id, sender_id, recipient_id, payload, protocol_type, is_delivered, created_at
            FROM messages
            WHERE (sender_id = ? AND recipient_id = ?)
               OR (sender_id = ? AND recipient_id = ?)
            ORDER BY created_at ASC
            LIMIT ?
        """;

        List<StoredMessage> list = new ArrayList<>();
        try (Connection conn = db.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {

            ps.setLong(1, userA);
            ps.setLong(2, userB);
            ps.setLong(3, userB);
            ps.setLong(4, userA);
            ps.setInt(5, limit);

            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    list.add(mapRow(rs));
                }
            }
        } catch (SQLException e) {
            throw new RuntimeException("Failed to fetch chat history", e);
        }
        return list;
    }

    private StoredMessage mapRow(ResultSet rs) throws SQLException {
        return new StoredMessage(
            rs.getLong("id"),
            rs.getString("client_msg_id"),
            rs.getLong("sender_id"),
            rs.getLong("recipient_id"),
            rs.getString("payload"),
            rs.getString("protocol_type"),
            rs.getInt("is_delivered") == 1,
            rs.getLong("created_at")
        );
    }
}