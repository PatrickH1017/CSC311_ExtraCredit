package edu.csc311.utdsports.accounts;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;

/**
 * The accounts database, which is PostgreSQL. The server runs in Docker (see docker-compose.yml) and
 * this class connects to it with JDBC.
 *
 * <p>Where it connects is set with Java system properties, and the defaults match docker-compose.yml:
 * accounts.db.url, accounts.db.user and accounts.db.password.
 *
 * <p>The tables come from numbered scripts, db/V1.sql, db/V2.sql and so on. The table schema_version
 * remembers the last script that ran, so a later start only runs the scripts that are new.
 */
public final class Database {

    private static final int CONNECT_SECONDS = 60;

    private final String url;
    private final String user;
    private final String password;

    /** Connects (waiting for the server to come up if it is still starting) and creates missing tables. */
    public Database(String url, String user, String password) {
        this.url = url;
        this.user = user;
        this.password = password;
        migrate();
    }

    /** The database the dashboard uses, chosen by system properties. */
    public static Database fromSettings() {
        return new Database(
                System.getProperty("accounts.db.url", "jdbc:postgresql://localhost:5432/utdsports"),
                System.getProperty("accounts.db.user", "utdsports"),
                System.getProperty("accounts.db.password", "utdsports"));
    }

    /** A new connection. The caller closes it, normally with try-with-resources. */
    public Connection connect() {
        try {
            return DriverManager.getConnection(url, user, password);
        } catch (SQLException e) {
            throw new DbException("Cannot open the accounts database at " + url, e);
        }
    }

    /** At start-up Docker may still be booting PostgreSQL, so keep trying for a minute before giving up. */
    private Connection connectWhenReady() {
        long giveUp = System.nanoTime() + CONNECT_SECONDS * 1_000_000_000L;
        boolean told = false;
        while (true) {
            try {
                return DriverManager.getConnection(url, user, password);
            } catch (SQLException e) {
                if (System.nanoTime() > giveUp) {
                    throw new DbException("Cannot reach PostgreSQL at " + url
                            + ". Is it running? Start it with: docker compose up -d", e);
                }
                if (!told) {
                    System.out.println("Waiting for PostgreSQL at " + url + " ...");
                    told = true;
                }
                try {
                    Thread.sleep(1000);
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                    throw new DbException("Interrupted while waiting for PostgreSQL", interrupted);
                }
            }
        }
    }

    private void migrate() {
        try (Connection c = connectWhenReady(); Statement s = c.createStatement()) {
            s.execute("CREATE TABLE IF NOT EXISTS schema_version (version INT NOT NULL)");
            int current = currentVersion(s);
            for (int next = current + 1; ; next++) {
                String script = readScript("/db/V" + next + ".sql");
                if (script == null) {
                    break;
                }
                for (String statement : script.split(";\\s*(\\r?\\n|$)")) {
                    String sql = withoutComments(statement);
                    if (!sql.isBlank()) {
                        s.execute(sql);
                    }
                }
                s.executeUpdate("DELETE FROM schema_version");
                s.executeUpdate("INSERT INTO schema_version (version) VALUES (" + next + ")");
            }
        } catch (SQLException e) {
            throw new DbException("Cannot set up the accounts database", e);
        }
    }

    private static int currentVersion(Statement s) throws SQLException {
        try (ResultSet rs = s.executeQuery("SELECT COALESCE(MAX(version), 0) FROM schema_version")) {
            rs.next();
            return rs.getInt(1);
        }
    }

    private static String readScript(String resource) {
        try (InputStream in = Database.class.getResourceAsStream(resource)) {
            return in == null ? null : new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new DbException("Cannot read " + resource, e);
        }
    }

    private static String withoutComments(String statement) {
        StringBuilder sql = new StringBuilder();
        for (String line : statement.split("\\r?\\n")) {
            if (!line.strip().startsWith("--")) {
                sql.append(line).append('\n');
            }
        }
        return sql.toString().strip();
    }

    /** Any database failure that the program cannot sensibly recover from. */
    public static final class DbException extends RuntimeException {
        public DbException(String message, Throwable cause) {
            super(message, cause);
        }
    }
}
