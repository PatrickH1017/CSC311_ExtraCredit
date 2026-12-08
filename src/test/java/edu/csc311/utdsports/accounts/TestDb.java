package edu.csc311.utdsports.accounts;

import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;

import java.io.IOException;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.UUID;

/**
 * A real PostgreSQL for the tests. One server is started for the whole test run, and every test gets its own
 * empty schema inside it, so tests cannot see each other's accounts.
 */
final class TestDb {

    private static EmbeddedPostgres server;

    private TestDb() {
    }

    static synchronized Database fresh() {
        try {
            if (server == null) {
                server = EmbeddedPostgres.start();
                Runtime.getRuntime().addShutdownHook(new Thread(() -> {
                    try {
                        server.close();
                    } catch (IOException ignored) {
                        // Nothing useful to do while the test run is ending.
                    }
                }));
            }
            String schema = "t" + UUID.randomUUID().toString().replace("-", "");
            try (Connection c = server.getPostgresDatabase().getConnection(); Statement s = c.createStatement()) {
                s.execute("CREATE SCHEMA " + schema);
            }
            String url = server.getJdbcUrl("postgres", "postgres") + "&currentSchema=" + schema;
            return new Database(url, "postgres", "postgres");
        } catch (IOException | SQLException e) {
            throw new IllegalStateException("Cannot start the test database", e);
        }
    }
}
