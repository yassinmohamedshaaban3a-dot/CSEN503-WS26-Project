package com.messaging.database;

import com.messaging.database.config.DatabaseConfig;
import com.messaging.database.model.User;
import com.messaging.database.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;

class UserRepositoryTest {

    @TempDir
    Path tempDir;

    private UserRepository userRepository;

    @BeforeEach
    void setUp() {
        DatabaseConfig db = new DatabaseConfig(tempDir.resolve("test.db").toString());
        userRepository = new UserRepository(db);
    }

    @Test
    void insertAndFindByUsernameAndId() {
        Optional<User> inserted = userRepository.insertUser("alice", "hash123", 1000L);
        assertTrue(inserted.isPresent());
        long id = inserted.get().id();

        Optional<User> byName = userRepository.findByUsername("alice");
        assertTrue(byName.isPresent());
        assertEquals(id, byName.get().id());
        assertEquals("hash123", byName.get().passwordHash());

        Optional<User> byId = userRepository.findById(id);
        assertTrue(byId.isPresent());
        assertEquals("alice", byId.get().username());
    }

    @Test
    void duplicateUsernameIsRejected() {
        assertTrue(userRepository.insertUser("bob", "hash1", 1000L).isPresent());
        Optional<User> duplicate = userRepository.insertUser("bob", "hash2", 2000L);
        assertTrue(duplicate.isEmpty());
    }
}