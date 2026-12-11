CREATE TABLE IF NOT EXISTS users (
    id            INTEGER PRIMARY KEY AUTOINCREMENT,
    username      TEXT    NOT NULL UNIQUE,
    password_hash TEXT    NOT NULL,
    created_at    INTEGER NOT NULL
);

CREATE TABLE IF NOT EXISTS messages (
    id            INTEGER PRIMARY KEY AUTOINCREMENT,
    client_msg_id TEXT    NOT NULL UNIQUE,
    sender_id     INTEGER NOT NULL,
    recipient_id  INTEGER NOT NULL,
    payload       TEXT    NOT NULL,
    iv            TEXT,
    protocol_type TEXT    NOT NULL,
    is_delivered  INTEGER NOT NULL DEFAULT 0,
    created_at    INTEGER NOT NULL,
    FOREIGN KEY (sender_id)    REFERENCES users(id),
    FOREIGN KEY (recipient_id) REFERENCES users(id)
);

CREATE INDEX IF NOT EXISTS idx_undelivered
    ON messages (recipient_id, is_delivered, created_at);