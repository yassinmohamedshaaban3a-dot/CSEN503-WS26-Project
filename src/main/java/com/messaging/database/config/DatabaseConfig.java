package com.messaging.database.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;

@Component
public class DatabaseConfig {
    private final String dbUrl;

    public DatabaseConfig(@Value("${app.db.path:database/messaging.db}") String path) {
        ensureParentDirectory(path);
        this.dbUrl = "jdbc:sqlite:" + path;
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

    private void ensureParentDirectory(String path) {
        try {
            Path parent = Path.of(path).getParent();
            if (parent != null) {
                Files.createDirectories(parent);
            }
        } catch (IOException e) {
            throw new RuntimeException("Failed to create database directory for: " + path, e);
        }
    }

    private void initializeSchema() {
        String sql = loadSchemaSql();
        try (Connection conn = DriverManager.getConnection(dbUrl);
             Statement stmt = conn.createStatement()) {

            stmt.execute("PRAGMA journal_mode = WAL;");
            stmt.execute("PRAGMA foreign_keys = ON;");
            stmt.execute("PRAGMA busy_timeout = 5000;");

            for (String statement : sql.split(";")) {
                String trimmed = statement.trim();
                if (!trimmed.isEmpty()) {
                    stmt.execute(trimmed);
                }
            }
        } catch (SQLException e) {
            throw new RuntimeException("Failed to initialize SQLite schema", e);
        }
    }

    private String loadSchemaSql() {
        Path localSchema = Path.of("database", "schema.sql");
        try {
            if (Files.exists(localSchema)) {
                return Files.readString(localSchema, StandardCharsets.UTF_8);
            }
            try (InputStream in = getClass().getClassLoader().getResourceAsStream("schema.sql")) {
                if (in != null) {
                    return new String(in.readAllBytes(), StandardCharsets.UTF_8);
                }
            }
            throw new IllegalStateException("schema.sql not found at database/schema.sql");
        } catch (IOException e) {
            throw new RuntimeException("Failed to read schema.sql", e);
        }
    }
}