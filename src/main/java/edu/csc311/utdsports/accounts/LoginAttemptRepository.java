package edu.csc311.utdsports.accounts;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

/** Reads and writes the login_attempt table: who tried to log in, when, and whether it worked. */
public final class LoginAttemptRepository {

    /** What happened. RESET is a password reset, which ends a lock without pretending anyone signed in. */
    public enum Outcome { SUCCESS, FAILURE, RESET }

    /** One row of history, as the profile page shows it. */
    public record LoginAttempt(Outcome outcome, long at) {
    }

    private final Database db;

    public LoginAttemptRepository(Database db) {
        this.db = db;
    }

    /** The name as stored: lower case and cut to the column width, so any typed text can be recorded safely. */
    static String key(String username) {
        String key = UserRepository.key(username);
        return key.length() > 30 ? key.substring(0, 30) : key;
    }

    public void record(String usernameKey, Outcome outcome, long at) {
        String sql = "INSERT INTO login_attempt (username_key, outcome, attempted_at) VALUES (?, ?, ?)";
        try (Connection c = db.connect(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, usernameKey);
            ps.setString(2, outcome.name());
            ps.setLong(3, at);
            ps.executeUpdate();
        } catch (SQLException e) {
            throw new Database.DbException("Cannot record the login attempt", e);
        }
    }

    /**
     * The times of the wrong passwords since {@code since}, oldest first. A correct login or a password reset
     * ends the run, so only the wrong passwords after the latest of those are counted.
     */
    public List<Long> failureTimes(String usernameKey, long since) {
        String sql = "SELECT attempted_at FROM login_attempt WHERE username_key = ? AND outcome = 'FAILURE'"
                + " AND attempted_at > ? AND id > COALESCE((SELECT MAX(id) FROM login_attempt"
                + " WHERE username_key = ? AND outcome <> 'FAILURE'), 0) ORDER BY id";
        try (Connection c = db.connect(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, usernameKey);
            ps.setLong(2, since);
            ps.setString(3, usernameKey);
            try (ResultSet rs = ps.executeQuery()) {
                List<Long> times = new ArrayList<>();
                while (rs.next()) {
                    times.add(rs.getLong(1));
                }
                return times;
            }
        } catch (SQLException e) {
            throw new Database.DbException("Cannot read the login attempts", e);
        }
    }

    /** The latest attempts for a name, newest first. */
    public List<LoginAttempt> recent(String usernameKey, int limit) {
        String sql = "SELECT outcome, attempted_at FROM login_attempt WHERE username_key = ? ORDER BY id DESC LIMIT ?";
        try (Connection c = db.connect(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, usernameKey);
            ps.setInt(2, limit);
            try (ResultSet rs = ps.executeQuery()) {
                List<LoginAttempt> attempts = new ArrayList<>();
                while (rs.next()) {
                    attempts.add(new LoginAttempt(Outcome.valueOf(rs.getString(1)), rs.getLong(2)));
                }
                return attempts;
            }
        } catch (SQLException e) {
            throw new Database.DbException("Cannot read the login history", e);
        }
    }

    /** Forgets everything recorded for a name, so a deleted account leaves no history or lock for the next owner. */
    public void deleteFor(String usernameKey) {
        try (Connection c = db.connect(); PreparedStatement ps = c.prepareStatement(
                "DELETE FROM login_attempt WHERE username_key = ?")) {
            ps.setString(1, usernameKey);
            ps.executeUpdate();
        } catch (SQLException e) {
            throw new Database.DbException("Cannot delete the login history", e);
        }
    }
}
