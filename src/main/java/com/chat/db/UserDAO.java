package com.chat.db;

import java.util.ArrayList;
import java.util.List;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.security.spec.InvalidKeySpecException;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.Base64;

public class UserDAO {
    private static final int ITERATIONS = 65536;
    private static final int KEY_LENGTH = 256;
    private static final SecureRandom RANDOM = new SecureRandom();

    private final DatabaseManager db;

    public record AuthResult(boolean success, long userId, String username, String message) {}
    public record UserSummary(long id, String username) {}

    /**
     * Looks up a user's ID by username. Returns -1 if not found.
     */
    public long getUserIdByUsername(String username) {
        if (username == null || username.isBlank()) return -1;

        String sql = "SELECT id FROM users WHERE username = ?";
        try (Connection conn = db.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {

            ps.setString(1, username.trim());
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? rs.getLong("id") : -1;
            }
        } catch (SQLException e) {
            throw new RuntimeException("Failed to look up user ID", e);
        }
    }

    /**
     * Looks up a username by user ID. Returns null if not found.
     */
    public String getUsernameById(long userId) {
        String sql = "SELECT username FROM users WHERE id = ?";
        try (Connection conn = db.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {

            ps.setLong(1, userId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? rs.getString("username") : null;
            }
        } catch (SQLException e) {
            throw new RuntimeException("Failed to look up username", e);
        }
    }

    /**
     * Returns all registered users (id + username) ordered alphabetically for the client contact list.
     */
    public List<UserSummary> listAllUsers() {
        String sql = "SELECT id, username FROM users ORDER BY username ASC";
        List<UserSummary> users = new ArrayList<>();

        try (Connection conn = db.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {

            while (rs.next()) {
                users.add(new UserSummary(rs.getLong("id"), rs.getString("username")));
            }
        } catch (SQLException e) {
            throw new RuntimeException("Failed to list users", e);
        }
        return users;
    }

    public UserDAO(DatabaseManager db) {
        this.db = db;
    }

    public synchronized AuthResult register(String username, String password) {
        if (username == null || username.isBlank() || password == null || password.length() < 4) {
            return new AuthResult(false, -1, null, "Invalid username or password too short.");
        }

        String hash = hashPassword(password);
        String sql = "INSERT INTO users (username, password_hash, created_at) VALUES (?, ?, ?)";

        try (Connection conn = db.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {

            ps.setString(1, username.trim());
            ps.setString(2, hash);
            ps.setLong(3, System.currentTimeMillis());
            ps.executeUpdate();

            try (ResultSet keys = ps.getGeneratedKeys()) {
                long userId = keys.next() ? keys.getLong(1) : -1;
                return new AuthResult(true, userId, username.trim(), "Registration successful.");
            }
        } catch (SQLException e) {
            if (e.getMessage() != null && e.getMessage().contains("UNIQUE")) {
                return new AuthResult(false, -1, null, "Username already exists.");
            }
            return new AuthResult(false, -1, null, "Database error: " + e.getMessage());
        }
    }

    public AuthResult authenticate(String username, String password) {
        if (username == null || password == null) {
            return new AuthResult(false, -1, null, "Missing credentials.");
        }

        String sql = "SELECT id, username, password_hash FROM users WHERE username = ?";

        try (Connection conn = db.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {

            ps.setString(1, username.trim());
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) {
                    return new AuthResult(false, -1, null, "Invalid username or password.");
                }
                long userId = rs.getLong("id");
                String dbUsername = rs.getString("username");
                String storedHash = rs.getString("password_hash");

                if (verifyPassword(password, storedHash)) {
                    return new AuthResult(true, userId, dbUsername, "Login successful.");
                }
                return new AuthResult(false, -1, null, "Invalid username or password.");
            }
        } catch (SQLException e) {
            return new AuthResult(false, -1, null, "Database error: " + e.getMessage());
        }
    }

    private String hashPassword(String password) {
        byte[] salt = new byte[16];
        RANDOM.nextBytes(salt);
        byte[] hash = pbkdf2(password.toCharArray(), salt);
        return Base64.getEncoder().encodeToString(salt) + ":" + Base64.getEncoder().encodeToString(hash);
    }

    private boolean verifyPassword(String password, String stored) {
        String[] parts = stored.split(":");
        if (parts.length != 2) return false;
        byte[] salt = Base64.getDecoder().decode(parts[0]);
        byte[] expectedHash = Base64.getDecoder().decode(parts[1]);
        byte[] actualHash = pbkdf2(password.toCharArray(), salt);
        return MessageDigest.isEqual(expectedHash, actualHash);
    }

    private byte[] pbkdf2(char[] password, byte[] salt) {
        try {
            PBEKeySpec spec = new PBEKeySpec(password, salt, ITERATIONS, KEY_LENGTH);
            SecretKeyFactory skf = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256");
            return skf.generateSecret(spec).getEncoded();
        } catch (NoSuchAlgorithmException | InvalidKeySpecException e) {
            throw new RuntimeException("Password hashing failed", e);
        }
    }
}