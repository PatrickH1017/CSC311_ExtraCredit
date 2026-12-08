package edu.csc311.utdsports.dashboard;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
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

/**
 * Application 4: the bridge between Kafka and the browser. A browser cannot speak Kafka's protocol, so
 * this Java program reads Kafka and streams the picture to React using Server-Sent Events.
 * It uses only the web server built into the JDK.
 */
public final class DashboardServer {

    private DashboardServer() {
    }

    public static void main(String[] args) throws IOException {
        int port = Integer.getInteger("dashboard.port", 8080);
        Path webRoot = Path.of(System.getProperty("web.dir", "dashboard/dist")).toAbsolutePath().normalize();
        Topics.ensureTopics();

        LiveFeed feed = new LiveFeed();
        Thread feedThread = new Thread(feed, "kafka-feed");
        feedThread.start();

        ClusterStatus cluster = new ClusterStatus(Admin.create(Topics.adminProperties()));
        ScheduledExecutorService scheduler = Executors.newSingleThreadScheduledExecutor();
        scheduler.scheduleWithFixedDelay(cluster, 0, 1, TimeUnit.SECONDS);

        // Listens on this computer only.
        HttpServer server = HttpServer.create(new InetSocketAddress("localhost", port), 0);
        // One virtual thread per request: each open browser tab can simply block in its own loop.
        server.setExecutor(Executors.newVirtualThreadPerTaskExecutor());
        server.createContext("/events", exchange -> stream(exchange, feed, cluster));
        server.createContext("/", exchange -> serveFile(exchange, webRoot));
        server.start();

        System.out.println("Dashboard: http://localhost:" + port);
        if (!Files.exists(webRoot.resolve("index.html"))) {
            System.out.println("The React app is not built yet. Run: npm install, then npm run build, "
                    + "inside the dashboard folder.");
        }
    }

    /** Server-Sent Events: one response that never ends, with a new "data:" block twice a second. */
    private static void stream(HttpExchange exchange, LiveFeed feed, ClusterStatus cluster) throws IOException {
        exchange.getResponseHeaders().set("Content-Type", "text/event-stream");
        exchange.getResponseHeaders().set("Cache-Control", "no-cache");
        exchange.sendResponseHeaders(200, 0); // 0 means "length unknown"
        try (OutputStream out = exchange.getResponseBody()) {
            while (true) {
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
