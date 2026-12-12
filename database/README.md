# Database & Authentication Layer

SQLite persistence and user authentication for the CSEN 503 Real-Time Messaging System.

## Configuration
- **Database file:** `database/messaging.db` (auto-created at startup, configurable via `app.db.path` in `src/main/resources/application.properties`).
- **Schema file:** `src/main/resources/schema.sql` (executed automatically by `DatabaseConfig` on startup).
- **Concurrency:** Configured with `PRAGMA journal_mode = WAL`, `PRAGMA foreign_keys = ON`, and `PRAGMA busy_timeout = 5000` to support concurrent WebSocket threads.

## Tables
- `users`: Stores `id`, unique `username`, salted `PBKDF2WithHmacSHA256` `password_hash`, and `created_at`.
- `messages`: Stores `id`, unique `client_msg_id` (deduplication), `sender_id`, `recipient_id`, encrypted `payload`, `iv`, `protocol_type`, `is_delivered`, and server `created_at` timestamp, indexed on `(recipient_id, is_delivered, created_at)`.

## Service API (for Server Integration)
- `AuthenticationService.register(username, password)` / `login(username, password)`
- `MessagePersistenceService.saveMessage(clientMsgId, fromUsername, toUsername, payload, iv, protocolType, createdAt)`
- `MessagePersistenceService.getHistoryForUser(username)`