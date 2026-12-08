package edu.csc311.utdsports.accounts;

import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.net.CookieManager;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.sql.Connection;
import java.sql.Statement;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The favorite_team table and the /api/favorites routes, on a real PostgreSQL. */
class FavoritesTest {

    private Database db;
    private FavoriteRepository favorites;
    private UserRepository users;
    private HttpServer server;
    private HttpClient client;
    private String base;

    @BeforeEach
    void start() throws Exception {
        db = TestDb.fresh();
        users = new UserRepository(db);
        favorites = new FavoriteRepository(db);
        AuthApi auth = new AuthApi(new AuthService(users, new TokenStore(db), Mailer.console(),
                "http://localhost", System::currentTimeMillis, new LoginAttemptRepository(db)));
        server = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
        server.createContext("/api/auth/", auth::handle);
        server.createContext("/api/favorites", new FavoritesApi(auth, favorites)::handle);
        server.start();
        base = "http://localhost:" + server.getAddress().getPort();
        client = HttpClient.newBuilder().cookieHandler(new CookieManager()).build();
    }

    @AfterEach
    void stop() {
        server.stop(0);
    }

    private long user(String name) {
        return users.create(name, name + "@example.com", "x", 1L).id();
    }

    // ---- the table ----

    @Test
    void teamsAreListedAlphabeticallyAndAddingTwiceIsHarmless() {
        long id = user("pat");
        favorites.add(id, "LIONS");
        favorites.add(id, "HAWKS");
        favorites.add(id, "HAWKS");
        assertEquals(List.of("HAWKS", "LIONS"), favorites.list(id));
    }

    @Test
    void removingATeamLeavesTheOthers() {
        long id = user("pat");
        favorites.add(id, "LIONS");
        favorites.add(id, "HAWKS");
        favorites.remove(id, "LIONS");
        favorites.remove(id, "SHARKS");
        assertEquals(List.of("HAWKS"), favorites.list(id));
    }

    @Test
    void eachUserHasTheirOwnList() {
        long pat = user("pat");
        long sam = user("sam");
        favorites.add(pat, "HAWKS");
        assertTrue(favorites.list(sam).isEmpty());
    }

    @Test
    void deletingAUserDeletesTheirFavorites() throws Exception {
        long id = user("pat");
        favorites.add(id, "HAWKS");
        try (Connection c = db.connect(); Statement s = c.createStatement()) {
            s.executeUpdate("DELETE FROM app_user WHERE id = " + id);
        }
        assertTrue(favorites.list(id).isEmpty());
    }

    // ---- the routes ----

    private HttpResponse<String> call(String method, String path, String json) throws Exception {
        HttpRequest.BodyPublisher body = json == null ? HttpRequest.BodyPublishers.noBody()
                : HttpRequest.BodyPublishers.ofString(json);
        return client.send(HttpRequest.newBuilder(URI.create(base + path)).method(method, body).build(),
                HttpResponse.BodyHandlers.ofString());
    }

    private void logIn() throws Exception {
        call("POST", "/api/auth/register",
                "{\"username\":\"pat\",\"email\":\"pat@example.com\",\"password\":\"hunter22x\"}");
    }

    @Test
    void routesNeedALogin() throws Exception {
        assertEquals(401, call("GET", "/api/favorites", null).statusCode());
        assertEquals(401, call("PUT", "/api/favorites/HAWKS", null).statusCode());
    }

    @Test
    void followAndUnfollowThroughTheRoutes() throws Exception {
        logIn();
        assertEquals("{\"teams\":[]}", call("GET", "/api/favorites", null).body());
        assertEquals("{\"teams\":[\"HAWKS\"]}", call("PUT", "/api/favorites/hawks", null).body());
        assertEquals("{\"teams\":[\"HAWKS\",\"LIONS\"]}", call("PUT", "/api/favorites/LIONS", null).body());
        assertEquals("{\"teams\":[\"LIONS\"]}", call("DELETE", "/api/favorites/HAWKS", null).body());
        assertEquals(405, call("POST", "/api/favorites/LIONS", "{}").statusCode());
    }

    @Test
    void badTeamNamesAndTooManyTeamsAreRefused() throws Exception {
        logIn();
        assertEquals(400, call("PUT", "/api/favorites/X", null).statusCode());
        assertEquals(400, call("PUT", "/api/favorites/NOT%20A%20TEAM", null).statusCode());
        for (int i = 0; i < FavoritesApi.MAX_FAVORITES; i++) {
            assertEquals(200, call("PUT", "/api/favorites/TEAM" + "ABCDEFGHIJKL".charAt(i), null).statusCode());
        }
        assertEquals(400, call("PUT", "/api/favorites/TEAMZ", null).statusCode());
        assertEquals(200, call("PUT", "/api/favorites/TEAMA", null).statusCode());
    }
}
