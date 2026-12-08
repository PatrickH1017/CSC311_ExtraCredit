package edu.csc311.utdsports.accounts;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Locale;
import java.util.Optional;

/** Reads and writes the app_user table. Every query uses ? placeholders, so input cannot inject SQL. */
public final class UserRepository {

    /** SQLSTATE that PostgreSQL reports for a UNIQUE column that already has the value. */
    private static final String DUPLICATE = "23505";

    private static final String COLUMNS = "id, username, email, password_hash, created_at";

    private final Database db;

    public UserRepository(Database db) {
        this.db = db;
    }

    /** Usernames and emails match without regard to capital letters. */
    static String key(String value) {
        return value.strip().toLowerCase(Locale.ROOT);
    }

    /**
     * Adds a user.
     *
     * @throws DuplicateException if the username or the email is already taken
     */
    public User create(String username, String email, String passwordHash, long now) {
        String sql = "INSERT INTO app_user (username, username_key, email, email_key, password_hash, created_at)"
                + " VALUES (?, ?, ?, ?, ?, ?)";
        try (Connection c = db.connect();
             PreparedStatement ps = c.prepareStatement(sql, new String[] {"id"})) {
            ps.setString(1, username.strip());
            ps.setString(2, key(username));
            ps.setString(3, email.strip());
            ps.setString(4, key(email));
            ps.setString(5, passwordHash);
            ps.setLong(6, now);
            ps.executeUpdate();
            try (ResultSet keys = ps.getGeneratedKeys()) {
                keys.next();
                return new User(keys.getLong(1), username.strip(), email.strip(), passwordHash, now);
            }
        } catch (SQLException e) {
            if (DUPLICATE.equals(e.getSQLState())) {
                throw new DuplicateException();
            }
            throw new Database.DbException("Cannot create the user", e);
        }
    }

    public Optional<User> findById(long id) {
        return find("id = ?", id);
    }

    public Optional<User> findByUsername(String username) {
        return find("username_key = ?", key(username));
    }

    public Optional<User> findByEmail(String email) {
        return find("email_key = ?", key(email));
    }

    public void updatePassword(long userId, String passwordHash) {
        try (Connection c = db.connect();
             PreparedStatement ps = c.prepareStatement("UPDATE app_user SET password_hash = ? WHERE id = ?")) {
            ps.setString(1, passwordHash);
            ps.setLong(2, userId);
            ps.executeUpdate();
        } catch (SQLException e) {
            throw new Database.DbException("Cannot change the password", e);
        }
    }

    /**
     * Changes the email address.
     *
     * @throws DuplicateException if another account already uses it
     */
    public void updateEmail(long userId, String email) {
        try (Connection c = db.connect();
             PreparedStatement ps = c.prepareStatement("UPDATE app_user SET email = ?, email_key = ? WHERE id = ?")) {
            ps.setString(1, email.strip());
            ps.setString(2, key(email));
            ps.setLong(3, userId);
            ps.executeUpdate();
        } catch (SQLException e) {
            if (DUPLICATE.equals(e.getSQLState())) {
                throw new DuplicateException();
            }
            throw new Database.DbException("Cannot change the email", e);
        }
    }

    /** Deletes the account. Its sessions, reset tokens and favorite teams go with it. */
    public void delete(long userId) {
        try (Connection c = db.connect();
             PreparedStatement ps = c.prepareStatement("DELETE FROM app_user WHERE id = ?")) {
            ps.setLong(1, userId);
            ps.executeUpdate();
        } catch (SQLException e) {
            throw new Database.DbException("Cannot delete the account", e);
        }
    }

    private Optional<User> find(String where, Object value) {
        try (Connection c = db.connect();
             PreparedStatement ps = c.prepareStatement("SELECT " + COLUMNS + " FROM app_user WHERE " + where)) {
            ps.setObject(1, value);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) {
                    return Optional.empty();
                }
                return Optional.of(new User(rs.getLong("id"), rs.getString("username"), rs.getString("email"),
                        rs.getString("password_hash"), rs.getLong("created_at")));
            }
        } catch (SQLException e) {
            throw new Database.DbException("Cannot read the user", e);
        }
    }

    /** The username or email is already used by another account. */
    public static final class DuplicateException extends RuntimeException {
        public DuplicateException() {
            super("That username or email is already used");
        }
    }
}
