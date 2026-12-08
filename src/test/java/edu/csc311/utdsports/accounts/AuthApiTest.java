package edu.csc311.utdsports.accounts;

import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.CookieManager;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Starts the real routes on a free port and calls them the way the browser does, cookies included. */
class AuthApiTest {

    private HttpServer server;
    private HttpClient client;
    private String base;
    private final List<String> mails = new ArrayList<>();

    @BeforeEach
    void start() throws IOException {
        Database db = TestDb.fresh();
        AuthApi api = new AuthApi(new AuthService(new UserRepository(db), new TokenStore(db),
                (to, subject, body) -> mails.add(body), "http://localhost", System::currentTimeMillis, new LoginAttemptRepository(db)));
        server = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
        server.createContext("/api/auth/", api::handle);
        server.createContext("/guarded", exchange -> {
            exchange.sendResponseHeaders(api.currentUser(exchange).isPresent() ? 200 : 401, -1);
            exchange.close();
        });
        server.start();
        base = "http://localhost:" + server.getAddress().getPort();
        client = HttpClient.newBuilder().cookieHandler(new CookieManager()).build();
    }

    @AfterEach
    void stop() {
        server.stop(0);
    }

    private HttpResponse<String> post(String route, String json) throws Exception {
        return client.send(HttpRequest.newBuilder(URI.create(base + "/api/auth/" + route))
                .POST(HttpRequest.BodyPublishers.ofString(json)).build(), HttpResponse.BodyHandlers.ofString());
    }

    private int get(String path) throws Exception {
        return client.send(HttpRequest.newBuilder(URI.create(base + path)).build(),
                HttpResponse.BodyHandlers.ofString()).statusCode();
    }

    @Test
    void registerLogoutLoginAndTheGuardFollowTheCookie() throws Exception {
        assertEquals(401, get("/api/auth/me"));
        assertEquals(401, get("/guarded"));

        HttpResponse<String> registered = post("register",
                "{\"username\":\"pat\",\"email\":\"pat@example.com\",\"password\":\"hunter22x\"}");
        assertEquals(201, registered.statusCode());
        assertTrue(registered.headers().firstValue("Set-Cookie").orElseThrow().contains("HttpOnly"));
        assertTrue(registered.headers().firstValue("Set-Cookie").orElseThrow().contains("SameSite=Strict"));
        assertTrue(!registered.body().contains("password"));
        assertEquals(200, get("/api/auth/me"));
        assertEquals(200, get("/guarded"));

        assertEquals(200, post("logout", "{}").statusCode());
        assertEquals(401, get("/guarded"));

        assertEquals(400, post("login", "{\"username\":\"pat\",\"password\":\"wrong\"}").statusCode());
        assertEquals(200, post("login", "{\"username\":\"pat\",\"password\":\"hunter22x\"}").statusCode());
        assertEquals(200, get("/guarded"));
    }

    @Test
    void badRequestsGetCleanErrors() throws Exception {
        assertEquals(400, post("register", "{\"username\":\"x\"}").statusCode());
        assertEquals(400, post("login", "not json").statusCode());
        assertEquals(405, get("/api/auth/login"));
        assertEquals(404, post("nothing", "{}").statusCode());
    }

    @Test
    void forgotPasswordFlowWorksThroughTheRoutes() throws Exception {
        post("register", "{\"username\":\"pat\",\"email\":\"pat@example.com\",\"password\":\"hunter22x\"}");
        assertEquals(200, post("forgot-password", "{\"email\":\"pat@example.com\"}").statusCode());
        assertEquals(200, post("forgot-password", "{\"email\":\"nobody@example.com\"}").statusCode());
        assertEquals(1, mails.size());

        String body = mails.getFirst();
        String token = body.substring(body.indexOf("token=") + 6).lines().findFirst().orElseThrow().strip();
        assertEquals(200, post("reset-password", "{\"token\":\"" + token + "\",\"password\":\"brandnew99\"}")
                .statusCode());
        assertEquals(200, post("login", "{\"username\":\"pat\",\"password\":\"brandnew99\"}").statusCode());
    }
}
