package com.messaging.database.service;

import com.messaging.database.model.User;
import com.messaging.database.repository.UserRepository;
import org.springframework.stereotype.Service;

import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.security.spec.InvalidKeySpecException;
import java.util.Base64;
import java.util.Optional;

@Service
public class AuthenticationService {
    private static final int ITERATIONS = 65536;
    private static final int KEY_LENGTH = 256;
    private static final SecureRandom RANDOM = new SecureRandom();

    private final UserRepository users;

    public record AuthResult(boolean success, long userId, String username, String message) {}

    public AuthenticationService(UserRepository users) {
        this.users = users;
    }

    public AuthResult register(String username, String password) {
        if (username == null || username.isBlank() || password == null || password.length() < 4) {
            return new AuthResult(false, -1, null, "Invalid username or password too short.");
        }

        String trimmed = username.trim();
        String hash = hashPassword(password);
        Optional<User> created = users.insertUser(trimmed, hash, System.currentTimeMillis());

        return created
            .map(u -> new AuthResult(true, u.id(), u.username(), "Registration successful."))
            .orElseGet(() -> new AuthResult(false, -1, null, "Username already exists."));
    }

    public AuthResult login(String username, String password) {
        if (username == null || password == null) {
            return new AuthResult(false, -1, null, "Missing credentials.");
        }

        Optional<User> found = users.findByUsername(username.trim());
        if (found.isEmpty()) {
            return new AuthResult(false, -1, null, "Invalid username or password.");
        }

        User user = found.get();
        if (verifyPassword(password, user.passwordHash())) {
            return new AuthResult(true, user.id(), user.username(), "Login successful.");
        }
        return new AuthResult(false, -1, null, "Invalid username or password.");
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