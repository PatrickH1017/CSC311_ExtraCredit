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
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Changing the email or password and deleting the account, through the service and through the routes. */
class ProfileTest {

    private final List<String> mails = new ArrayList<>();
    private UserRepository users;
    private FavoriteRepository favorites;
    private AuthService auth;
    private HttpServer server;
    private HttpClient client;
    private String base;

    @BeforeEach
    void start() throws Exception {
        Database db = TestDb.fresh();
        users = new UserRepository(db);
        favorites = new FavoriteRepository(db);
        auth = new AuthService(users, new TokenStore(db), (to, subject, body) -> mails.add(to + ": " + body),
                "http://localhost", System::currentTimeMillis, new LoginAttemptRepository(db));
        AuthApi api = new AuthApi(auth);
        server = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
        server.createContext("/api/auth/", api::handle);
        server.createContext("/api/account/", new ProfileApi(api, auth)::handle);
        server.start();
        base = "http://localhost:" + server.getAddress().getPort();
        client = HttpClient.newBuilder().cookieHandler(new CookieManager()).build();
    }

    @AfterEach
    void stop() {
        server.stop(0);
    }

    private HttpResponse<String> post(String path, String json) throws Exception {
        return client.send(HttpRequest.newBuilder(URI.create(base + path))
                .POST(HttpRequest.BodyPublishers.ofString(json)).build(), HttpResponse.BodyHandlers.ofString());
    }

    private int get(String path) throws Exception {
        return client.send(HttpRequest.newBuilder(URI.create(base + path)).build(),
                HttpResponse.BodyHandlers.ofString()).statusCode();
    }

    private void register() throws Exception {
        post("/api/auth/register", "{\"username\":\"pat\",\"email\":\"pat@example.com\",\"password\":\"hunter22x\"}");
    }

    // ---- the service ----

    @Test
    void changingThePasswordNeedsTheCurrentOneAndEndsOldSessions() {
        long id = auth.register("pat", "pat@example.com", "hunter22x").id();
        String oldSession = auth.login("pat", "hunter22x");

        assertThrows(AuthService.AuthException.class, () -> auth.changePassword(id, "wrong", "brandnew99"));
        assertThrows(AuthService.AuthException.class, () -> auth.changePassword(id, "hunter22x", "short"));

        String newSession = auth.changePassword(id, "hunter22x", "brandnew99");
        assertTrue(auth.userForSession(oldSession).isEmpty());
        assertEquals("pat", auth.userForSession(newSession).orElseThrow().username());
        assertThrows(AuthService.AuthException.class, () -> auth.login("pat", "hunter22x"));
        assertTrue(!auth.login("pat", "brandnew99").isEmpty());
    }

    @Test
    void changingTheEmailChecksPasswordFormatAndDuplicates() {
        long id = auth.register("pat", "pat@example.com", "hunter22x").id();
        auth.register("sam", "sam@example.com", "hunter22x");

        assertThrows(AuthService.AuthException.class, () -> auth.changeEmail(id, "wrong", "new@example.com"));
        assertThrows(AuthService.AuthException.class, () -> auth.changeEmail(id, "hunter22x", "nope"));
        assertThrows(AuthService.AuthException.class, () -> auth.changeEmail(id, "hunter22x", "SAM@example.com"));

        assertEquals("new@example.com", auth.changeEmail(id, "hunter22x", "new@example.com").email());
        auth.forgotUsername("new@example.com");
        auth.forgotUsername("pat@example.com");
        assertEquals(1, mails.size());
        assertTrue(mails.getFirst().startsWith("new@example.com"));
    }

    @Test
    void deletingTheAccountNeedsThePasswordAndRemovesEverything() {
        long id = auth.register("pat", "pat@example.com", "hunter22x").id();
        String session = auth.login("pat", "hunter22x");
        favorites.add(id, "HAWKS");

        assertThrows(AuthService.AuthException.class, () -> auth.deleteAccount(id, "wrong"));
        auth.deleteAccount(id, "hunter22x");

        assertTrue(users.findById(id).isEmpty());
        assertTrue(auth.userForSession(session).isEmpty());
        assertTrue(favorites.list(id).isEmpty());
        assertThrows(AuthService.AuthException.class, () -> auth.login("pat", "hunter22x"));
    }

    // ---- the routes ----

    @Test
    void routesNeedALoginAndPost() throws Exception {
        assertEquals(401, post("/api/account/change-email", "{}").statusCode());
        register();
        assertEquals(405, get("/api/account/delete"));
        assertEquals(404, post("/api/account/nothing", "{}").statusCode());
        assertEquals(400, post("/api/account/delete", "not json").statusCode());
    }

    @Test
    void passwordChangeKeepsTheBrowserLoggedInWithANewCookie() throws Exception {
        register();
        assertEquals(400, post("/api/account/change-password", "{\"current\":\"wrong\",\"password\":\"brandnew99\"}")
                .statusCode());
        assertEquals(200, post("/api/account/change-password", "{\"current\":\"hunter22x\",\"password\":\"brandnew99\"}")
                .statusCode());
        assertEquals(200, get("/api/auth/me"));
        assertEquals(400, post("/api/auth/login", "{\"username\":\"pat\",\"password\":\"hunter22x\"}").statusCode());
    }

    @Test
    void emailChangeAnswersWithTheNewAddress() throws Exception {
        register();
        HttpResponse<String> changed = post("/api/account/change-email",
                "{\"email\":\"new@example.com\",\"password\":\"hunter22x\"}");
        assertEquals(200, changed.statusCode());
        assertTrue(changed.body().contains("new@example.com"));
        assertTrue(!changed.body().contains("passwordHash"));
    }

    @Test
    void deletingThroughTheRouteLogsTheBrowserOut() throws Exception {
        register();
        assertEquals(400, post("/api/account/delete", "{\"password\":\"wrong\"}").statusCode());
        assertEquals(200, post("/api/account/delete", "{\"password\":\"hunter22x\"}").statusCode());
        assertEquals(401, get("/api/auth/me"));
        assertEquals(400, post("/api/auth/login", "{\"username\":\"pat\",\"password\":\"hunter22x\"}").statusCode());
    }
}
