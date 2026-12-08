package edu.csc311.utdsports.accounts;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

/** Reads and writes the favorite_team table: which teams each user follows. */
public final class FavoriteRepository {

    private final Database db;

    public FavoriteRepository(Database db) {
        this.db = db;
    }

    /** The user's teams in alphabetical order. */
    public List<String> list(long userId) {
        String sql = "SELECT team FROM favorite_team WHERE user_id = ? ORDER BY team";
        try (Connection c = db.connect(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setLong(1, userId);
            try (ResultSet rs = ps.executeQuery()) {
                List<String> teams = new ArrayList<>();
                while (rs.next()) {
                    teams.add(rs.getString(1));
                }
                return teams;
            }
        } catch (SQLException e) {
            throw new Database.DbException("Cannot read the favorite teams", e);
        }
    }

    /** Adds a team. Adding one that is already there does nothing. */
    public void add(long userId, String team) {
        run("INSERT INTO favorite_team (user_id, team) VALUES (?, ?) ON CONFLICT DO NOTHING", userId, team);
    }

    /** Removes a team. Removing one that is not there does nothing. */
    public void remove(long userId, String team) {
        run("DELETE FROM favorite_team WHERE user_id = ? AND team = ?", userId, team);
    }

    private void run(String sql, long userId, String team) {
        try (Connection c = db.connect(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setLong(1, userId);
            ps.setString(2, team);
            ps.executeUpdate();
        } catch (SQLException e) {
            throw new Database.DbException("Cannot change the favorite teams", e);
        }
    }
}
