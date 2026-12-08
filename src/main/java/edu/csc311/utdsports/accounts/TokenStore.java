package edu.csc311.utdsports.accounts;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Optional;

/**
 * Login sessions and password-reset tokens. A token is 32 random bytes. The browser (or the email)
 * gets the token itself, and the database keeps only its SHA-256, so a leaked database is not a leaked login.
 */
public final class TokenStore {

    private static final SecureRandom RANDOM = new SecureRandom();

    private final Database db;

    public TokenStore(Database db) {
        this.db = db;
    }

    public static String newToken() {
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    static String hash(String token) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is missing from this Java", e);
        }
    }

    // ---- sessions ----

    /** Starts a session and returns the token to give the browser. */
    public String createSession(long userId, long expiresAt) {
        String token = newToken();
        insert("session_token", token, userId, expiresAt);
        return token;
    }

    /** The user that owns this session token, if the token exists and has not expired. */
    public Optional<Long> sessionUser(String token, long now) {
        return userOf("session_token", token, now);
    }

    public void deleteSession(String token) {
        update("DELETE FROM session_token WHERE token_hash = ?", hash(token));
    }

    public void deleteSessionsOf(long userId) {
        update("DELETE FROM session_token WHERE user_id = ?", userId);
    }

    // ---- password reset ----

    /** Makes a reset token. Older tokens of the same user stop working, so only the newest email counts. */
    public String createReset(long userId, long expiresAt) {
        update("DELETE FROM reset_token WHERE user_id = ?", userId);
        String token = newToken();
        insert("reset_token", token, userId, expiresAt);
        return token;
    }

    /**
     * Uses up a reset token. It can be used once: the row is deleted in the same step that reads it, so
     * two people cannot both succeed with it.
     */
    public Optional<Long> consumeReset(String token, long now) {
        Optional<Long> user = userOf("reset_token", token, now);
        if (user.isEmpty()) {
            return Optional.empty();
        }
        String sql = "DELETE FROM reset_token WHERE token_hash = ?";
        try (Connection c = db.connect(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, hash(token));
            return ps.executeUpdate() == 1 ? user : Optional.empty();
        } catch (SQLException e) {
            throw new Database.DbException("Cannot use the reset token", e);
        }
    }

    // ---- shared ----

    private void insert(String table, String token, long userId, long expiresAt) {
        String sql = "INSERT INTO " + table + " (token_hash, user_id, expires_at) VALUES (?, ?, ?)";
        try (Connection c = db.connect(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, hash(token));
            ps.setLong(2, userId);
            ps.setLong(3, expiresAt);
            ps.executeUpdate();
        } catch (SQLException e) {
            throw new Database.DbException("Cannot save the token", e);
        }
    }

    private Optional<Long> userOf(String table, String token, long now) {
        String sql = "SELECT user_id FROM " + table + " WHERE token_hash = ? AND expires_at > ?";
        try (Connection c = db.connect(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, hash(token));
            ps.setLong(2, now);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? Optional.of(rs.getLong(1)) : Optional.empty();
            }
        } catch (SQLException e) {
            throw new Database.DbException("Cannot read the token", e);
        }
    }

    private void update(String sql, Object value) {
        try (Connection c = db.connect(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setObject(1, value);
            ps.executeUpdate();
        } catch (SQLException e) {
            throw new Database.DbException("Cannot change the tokens", e);
        }
    }
}
