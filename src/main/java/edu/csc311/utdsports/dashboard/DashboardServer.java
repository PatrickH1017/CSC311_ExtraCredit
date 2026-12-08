package edu.csc311.utdsports.dashboard;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import edu.csc311.utdsports.accounts.AuthApi;
import edu.csc311.utdsports.accounts.AuthService;
import edu.csc311.utdsports.accounts.Database;
import edu.csc311.utdsports.accounts.FavoriteRepository;
import edu.csc311.utdsports.accounts.FavoritesApi;
import edu.csc311.utdsports.accounts.LoginAttemptRepository;
import edu.csc311.utdsports.accounts.Mailer;
import edu.csc311.utdsports.accounts.ProfileApi;
import edu.csc311.utdsports.accounts.TokenStore;
import edu.csc311.utdsports.accounts.UserRepository;
import edu.csc311.utdsports.common.Topics;
import org.apache.kafka.clients.admin.Admin;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;

/**
 * Application 4: the bridge between Kafka and the browser. A browser cannot speak Kafka's protocol, so
 * this Java program reads Kafka and streams the picture to React using Server-Sent Events.
 * It uses only the web server built into the JDK.
 */
public final class DashboardServer {

    /** The stream sends twice a second, so 10 ticks is a login check every 5 seconds. */
    private static final int LOGIN_CHECK_EVERY = 10;

    private DashboardServer() {
    }

    public static void main(String[] args) throws IOException {
        int port = Integer.getInteger("dashboard.port", 8080);
        Path webRoot = Path.of(System.getProperty("web.dir", "dashboard/dist")).toAbsolutePath().normalize();
        Topics.ensureTopics();

        // Everything that can fail at start-up (the database, the port) comes first. The Kafka threads below
        // are not daemon threads, so if they were already running when something failed, the program would
        // stay alive with no web server.
        Database accountsDb = Database.fromSettings();
        String baseUrl = "http://localhost:" + port;
        AuthService authService = new AuthService(new UserRepository(accountsDb), new TokenStore(accountsDb),
                Mailer.console(), baseUrl, System::currentTimeMillis, new LoginAttemptRepository(accountsDb));
        seedAccount(authService);
        AuthApi authApi = new AuthApi(authService);
        ProfileApi profileApi = new ProfileApi(authApi, authService);
        FavoritesApi favoritesApi = new FavoritesApi(authApi, new FavoriteRepository(accountsDb));

        // Listens on this computer only. Creating the server takes the port, so a clash fails right here.
        HttpServer server = HttpServer.create(new InetSocketAddress("localhost", port), 0);
        // One virtual thread per request: each open browser tab can simply block in its own loop.
        server.setExecutor(Executors.newVirtualThreadPerTaskExecutor());

        LiveFeed feed = new LiveFeed();
        Thread feedThread = new Thread(feed, "kafka-feed");
        feedThread.start();

        ClusterStatus cluster = new ClusterStatus(Admin.create(Topics.adminProperties()));
        ScheduledExecutorService scheduler = Executors.newSingleThreadScheduledExecutor();
        scheduler.scheduleWithFixedDelay(cluster, 0, 1, TimeUnit.SECONDS);

        server.createContext("/api/auth/", authApi::handle);
        server.createContext("/api/favorites", favoritesApi::handle);
        server.createContext("/api/account/", profileApi::handle);
        server.createContext("/events", exchange -> {
            // The live feed is for logged-in people only.
            if (authApi.currentUser(exchange).isEmpty()) {
                exchange.sendResponseHeaders(401, -1);
                exchange.close();
                return;
            }
            stream(exchange, feed, cluster, () -> authApi.currentUser(exchange).isPresent());
        });
        server.createContext("/", exchange -> serveFile(exchange, webRoot));
        server.start();

        System.out.println("Dashboard: http://localhost:" + port);
        if (!Files.exists(webRoot.resolve("index.html"))) {
            System.out.println("The React app is not built yet. Run: npm install, then npm run build, "
                    + "inside the dashboard folder.");
        }
    }

    /**
     * For demos: if accounts.seed.username, .email and .password are all given, makes sure that account
     * exists, so nobody has to sign up in front of the class. Nothing happens when they are not given.
     */
    private static void seedAccount(AuthService auth) {
        String username = System.getProperty("accounts.seed.username");
        String email = System.getProperty("accounts.seed.email");
        String password = System.getProperty("accounts.seed.password");
        if (username == null || email == null || password == null) {
            return;
        }
        try {
            auth.register(username, email, password);
            System.out.println("Created the demo account '" + username + "'.");
        } catch (AuthService.AuthException alreadyThereOrInvalid) {
            System.out.println("Demo account '" + username + "': " + alreadyThereOrInvalid.getMessage());
        }
    }

    /**
     * Server-Sent Events: one response that never ends, with a new "data:" block twice a second.
     * Every few seconds it checks that the viewer is still logged in and ends the stream if not, so logging
     * out (or a password reset, which signs the account out everywhere) also stops a tab that is already open.
     */
    private static void stream(HttpExchange exchange, LiveFeed feed, ClusterStatus cluster,
                               BooleanSupplier stillLoggedIn) throws IOException {
        exchange.getResponseHeaders().set("Content-Type", "text/event-stream");
        exchange.getResponseHeaders().set("Cache-Control", "no-cache");
        exchange.sendResponseHeaders(200, 0); // 0 means "length unknown"
        try (OutputStream out = exchange.getResponseBody()) {
            for (int tick = 1; ; tick++) {
                if (tick % LOGIN_CHECK_EVERY == 0 && !stillLoggedIn.getAsBoolean()) {
                    return;
                }
                String data = "data: {\"feed\":" + feed.latestJson()
                        + ",\"cluster\":" + cluster.latestJson() + "}\n\n";
                out.write(data.getBytes(StandardCharsets.UTF_8));
                out.flush();
                Thread.sleep(500);
            }
        } catch (IOException browserClosed) {
            // Normal: the tab was closed or refreshed.
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    /** Serves the built React files, and nothing outside their folder. */
    private static void serveFile(HttpExchange exchange, Path webRoot) throws IOException {
        try (exchange) {
            String path = exchange.getRequestURI().getPath();
            Path file;
            try {
                file = webRoot.resolve(path.equals("/") ? "index.html" : path.substring(1)).normalize();
            } catch (InvalidPathException e) {
                exchange.sendResponseHeaders(404, -1);
                return;
            }
            // Blocks "../" tricks that would read other files on the computer.
            if (!file.startsWith(webRoot) || !Files.isRegularFile(file)) {
                exchange.sendResponseHeaders(404, -1);
                return;
            }
            byte[] body = Files.readAllBytes(file);
            exchange.getResponseHeaders().set("Content-Type", contentType(file.toString()));
            exchange.sendResponseHeaders(200, body.length);
            exchange.getResponseBody().write(body);
        }
    }

    private static String contentType(String name) {
        if (name.endsWith(".html")) {
            return "text/html; charset=utf-8";
        }
        if (name.endsWith(".js")) {
            return "text/javascript; charset=utf-8";
        }
        if (name.endsWith(".css")) {
            return "text/css; charset=utf-8";
        }
        return "application/octet-stream";
    }
}
