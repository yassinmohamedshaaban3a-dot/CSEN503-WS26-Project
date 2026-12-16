package com.messaging.database;

import com.messaging.database.config.DatabaseConfig;
import com.messaging.database.repository.UserRepository;
import com.messaging.database.service.AuthenticationService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class AuthenticationServiceTest {

    @TempDir
    Path tempDir;

    private AuthenticationService authService;

    @BeforeEach
    void setUp() {
        DatabaseConfig db = new DatabaseConfig(tempDir.resolve("test.db").toString());
        authService = new AuthenticationService(new UserRepository(db));
    }

    @Test
    void registerAndLoginSucceed() {
        var reg = authService.register("alice", "secret123");
        assertTrue(reg.success());
        assertTrue(reg.userId() > 0);

        var login = authService.login("alice", "secret123");
        assertTrue(login.success());
        assertEquals(reg.userId(), login.userId());
        assertEquals("alice", login.username());
    }

    @Test
    void wrongPasswordFails() {
        authService.register("bob", "correctPass");
        var login = authService.login("bob", "wrongPass");
        assertFalse(login.success());
        assertEquals(-1, login.userId());
    }

    @Test
    void shortPasswordRejected() {
        var reg = authService.register("charlie", "123");
        assertFalse(reg.success());
        assertEquals(-1, reg.userId());
    }
}