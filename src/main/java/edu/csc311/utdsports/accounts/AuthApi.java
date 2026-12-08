package edu.csc311.utdsports.accounts;

import com.fasterxml.jackson.databind.JsonNode;
import com.sun.net.httpserver.HttpExchange;
import edu.csc311.utdsports.common.Json;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

/**
 * The JSON web routes for accounts, all under /api/auth. React calls these with fetch().
 * The session token lives in an HttpOnly cookie, so page scripts cannot read it, and SameSite=Strict
 * keeps other websites from making the browser send it.
 */
public final class AuthApi {

    public static final String COOKIE = "session";
    private static final int MAX_BODY = 10_000;

    private final AuthService auth;

    public AuthApi(AuthService auth) {
        this.auth = auth;
    }

    /** Handles one request to /api/auth/... */
    public void handle(HttpExchange exchange) throws IOException {
        try (exchange) {
            String path = exchange.getRequestURI().getPath();
            String route = path.startsWith("/api/auth/") ? path.substring("/api/auth/".length()) : "";
            boolean post = "POST".equals(exchange.getRequestMethod());
            try {
                switch (route) {
                    case "me" -> me(exchange);
                    case "register" -> requirePost(post, () -> register(exchange));
                    case "login" -> requirePost(post, () -> login(exchange));
                    case "logout" -> requirePost(post, () -> logout(exchange));
                    case "forgot-username" -> requirePost(post, () -> forgotUsername(exchange));
                    case "forgot-password" -> requirePost(post, () -> forgotPassword(exchange));
                    case "reset-password" -> requirePost(post, () -> resetPassword(exchange));
                    default -> send(exchange, 404, Map.of("error", "Not found."));
                }
            } catch (AuthService.AuthException e) {
                send(exchange, 400, Map.of("error", e.getMessage()));
            } catch (BadRequest e) {
                send(exchange, 400, Map.of("error", "Bad request."));
            } catch (MethodNotAllowed e) {
                send(exchange, 405, Map.of("error", "Use POST."));
            } catch (RuntimeException e) {
                e.printStackTrace();
                send(exchange, 500, Map.of("error", "Something went wrong on the server."));
            }
        }
    }

    /** The logged-in user for this request, read from its cookie. Also used to guard /events. */
    public Optional<User> currentUser(HttpExchange exchange) {
        return auth.userForSession(cookie(exchange, COOKIE));
    }

    // ---- routes ----

    private void me(HttpExchange exchange) throws IOException {
        Optional<User> user = currentUser(exchange);
        if (user.isEmpty()) {
            send(exchange, 401, Map.of("error", "Not logged in."));
        } else {
            send(exchange, 200, publicView(user.get()));
        }
    }

    private void register(HttpExchange exchange) throws IOException {
        JsonNode body = body(exchange);
        User user = auth.register(text(body, "username"), text(body, "email"), text(body, "password"));
        // Registering also logs the person in.
        startSession(exchange, auth.login(user.username(), text(body, "password")));
        send(exchange, 201, publicView(user));
    }

    private void login(HttpExchange exchange) throws IOException {
        JsonNode body = body(exchange);
        String token = auth.login(text(body, "username"), text(body, "password"));
        startSession(exchange, token);
        send(exchange, 200, publicView(auth.userForSession(token).orElseThrow()));
    }

    private void logout(HttpExchange exchange) throws IOException {
        auth.logout(cookie(exchange, COOKIE));
        exchange.getResponseHeaders().add("Set-Cookie", COOKIE + "=; HttpOnly; SameSite=Strict; Path=/; Max-Age=0");
        send(exchange, 200, Map.of("ok", true));
    }

    private void forgotUsername(HttpExchange exchange) throws IOException {
        auth.forgotUsername(text(body(exchange), "email"));
        send(exchange, 200, Map.of("message", "If that email has an account, the username was sent to it."));
    }

    private void forgotPassword(HttpExchange exchange) throws IOException {
        auth.forgotPassword(text(body(exchange), "email"));
        send(exchange, 200, Map.of("message", "If that email has an account, a reset link was sent to it."));
    }

    private void resetPassword(HttpExchange exchange) throws IOException {
        JsonNode body = body(exchange);
        auth.resetPassword(text(body, "token"), text(body, "password"));
        send(exchange, 200, Map.of("message", "Password changed. You can log in now."));
    }

    // ---- helpers ----

    private static Map<String, Object> publicView(User user) {
        Map<String, Object> view = new LinkedHashMap<>();
        view.put("username", user.username());
        view.put("email", user.email());
        return view;
    }

    private void startSession(HttpExchange exchange, String token) {
        exchange.getResponseHeaders().add("Set-Cookie", COOKIE + "=" + token
                + "; HttpOnly; SameSite=Strict; Path=/; Max-Age=" + AuthService.SESSION_MILLIS / 1000);
    }

    private static String cookie(HttpExchange exchange, String name) {
        for (String header : exchange.getRequestHeaders().getOrDefault("Cookie", java.util.List.of())) {
            for (String pair : header.split(";")) {
                String[] parts = pair.strip().split("=", 2);
                if (parts.length == 2 && parts[0].equals(name)) {
                    // Some clients wrap the value in quotes; the token itself never contains any.
                    return parts[1].replace("\"", "");
                }
            }
        }
        return null;
    }

    private static JsonNode body(HttpExchange exchange) throws IOException {
        byte[] bytes = exchange.getRequestBody().readNBytes(MAX_BODY + 1);
        if (bytes.length > MAX_BODY) {
            throw new BadRequest();
        }
        try {
            JsonNode node = Json.MAPPER.readTree(bytes);
            if (node == null || !node.isObject()) {
                throw new BadRequest();
            }
            return node;
        } catch (IOException e) {
            throw new BadRequest();
        }
    }

    private static String text(JsonNode body, String field) {
        JsonNode value = body.get(field);
        return value != null && value.isTextual() ? value.asText() : null;
    }

    private static void requirePost(boolean post, IoRunnable action) throws IOException {
        if (!post) {
            throw new MethodNotAllowed();
        }
        action.run();
    }

    /** Writes a JSON answer. Shared with the other account routes in this package. */
    static void send(HttpExchange exchange, int status, Object payload) throws IOException {
        byte[] bytes = Json.write(payload).getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "application/json; charset=utf-8");
        exchange.getResponseHeaders().set("Cache-Control", "no-store");
        exchange.sendResponseHeaders(status, bytes.length);
        exchange.getResponseBody().write(bytes);
    }

    private interface IoRunnable {
        void run() throws IOException;
    }

    private static final class BadRequest extends RuntimeException {
    }

    private static final class MethodNotAllowed extends RuntimeException {
    }
}
