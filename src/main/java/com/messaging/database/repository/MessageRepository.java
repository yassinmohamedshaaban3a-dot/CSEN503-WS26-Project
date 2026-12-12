package com.messaging.database.repository;

import com.messaging.database.config.DatabaseConfig;
import com.messaging.database.model.StoredMessage;
import org.springframework.stereotype.Repository;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

@Repository
public class MessageRepository {
    private static final int SQLITE_CONSTRAINT = 19;
    private final DatabaseConfig db;

    public MessageRepository(DatabaseConfig db) {
        this.db = db;
    }

    public synchronized boolean saveMessage(
            String clientMsgId, long senderId, long recipientId,
            String payload, String iv, String protocolType, long createdAt) {

        String sql = """
            INSERT INTO messages
            (client_msg_id, sender_id, recipient_id, payload, iv, protocol_type, is_delivered, created_at)
            VALUES (?, ?, ?, ?, ?, ?, 0, ?)
        """;

        try (Connection conn = db.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {

            ps.setString(1, clientMsgId);
            ps.setLong(2, senderId);
            ps.setLong(3, recipientId);
            ps.setString(4, payload);
            ps.setString(5, iv);
            ps.setString(6, protocolType);
            ps.setLong(7, createdAt);
            ps.executeUpdate();
            return true;

        } catch (SQLException e) {
            if (e.getErrorCode() == SQLITE_CONSTRAINT) {
                return false; // Duplicate client_msg_id ignored cleanly
            }
            throw new RuntimeException("Failed to save message", e);
        }
    }

    public List<StoredMessage> getHistoryForUser(long userId) {
        String sql = """
            SELECT m.client_msg_id, s.username AS sender, r.username AS recipient,
                   m.payload, m.iv, m.created_at
            FROM messages m
            JOIN users s ON s.id = m.sender_id
            JOIN users r ON r.id = m.recipient_id
            WHERE m.sender_id = ? OR m.recipient_id = ?
            ORDER BY m.created_at ASC
        """;

        List<StoredMessage> list = new ArrayList<>();
        try (Connection conn = db.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {

            ps.setLong(1, userId);
            ps.setLong(2, userId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    list.add(new StoredMessage(
                        rs.getString("client_msg_id"),
                        rs.getString("sender"),
                        rs.getString("recipient"),
                        rs.getString("payload"),
                        rs.getString("iv"),
                        rs.getLong("created_at")
                    ));
                }
            }
        } catch (SQLException e) {
            throw new RuntimeException("Failed to fetch history for user", e);
        }
        return list;
    }
}