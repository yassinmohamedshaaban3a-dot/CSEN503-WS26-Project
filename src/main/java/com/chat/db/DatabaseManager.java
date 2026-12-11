package com.chat.db;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;

public class DatabaseManager {
    private final String dbUrl;

    public DatabaseManager(String dbFilePath) {
        this.dbUrl = "jdbc:sqlite:" + dbFilePath;
        initializeSchema();
    }

    public Connection getConnection() throws SQLException {
        Connection conn = DriverManager.getConnection(dbUrl);
        try (Statement stmt = conn.createStatement()) {
            stmt.execute("PRAGMA foreign_keys = ON;");
            stmt.execute("PRAGMA busy_timeout = 5000;");
        }
        return conn;
    }

    private void initializeSchema() {
        try (Connection conn = DriverManager.getConnection(dbUrl);
             Statement stmt = conn.createStatement()) {

            stmt.execute("PRAGMA journal_mode = WAL;");
            stmt.execute("PRAGMA foreign_keys = ON;");
            stmt.execute("PRAGMA busy_timeout = 5000;");

            stmt.execute("""
                CREATE TABLE IF NOT EXISTS users (
                    id            INTEGER PRIMARY KEY AUTOINCREMENT,
                    username      TEXT    NOT NULL UNIQUE,
                    password_hash TEXT    NOT NULL,
                    created_at    INTEGER NOT NULL
                );
            """);

            stmt.execute("""
                CREATE TABLE IF NOT EXISTS messages (
                    id            INTEGER PRIMARY KEY AUTOINCREMENT,
                    client_msg_id TEXT    NOT NULL UNIQUE,
                    sender_id     INTEGER NOT NULL,
                    recipient_id  INTEGER NOT NULL,
                    payload       TEXT    NOT NULL,
                    protocol_type TEXT    NOT NULL,
                    is_delivered  INTEGER NOT NULL DEFAULT 0,
                    created_at    INTEGER NOT NULL,
                    FOREIGN KEY (sender_id)    REFERENCES users(id),
                    FOREIGN KEY (recipient_id) REFERENCES users(id)
                );
            """);

            stmt.execute("""
                CREATE INDEX IF NOT EXISTS idx_undelivered
                ON messages (recipient_id, is_delivered, created_at);
            """);

        } catch (SQLException e) {
            throw new RuntimeException("Failed to initialize SQLite schema", e);
        }
    }
}