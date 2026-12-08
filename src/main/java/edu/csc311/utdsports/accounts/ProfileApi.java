package edu.csc311.utdsports.accounts;

import com.fasterxml.jackson.databind.JsonNode;
import com.sun.net.httpserver.HttpExchange;

import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

/**
 * The routes for changing your own account, under /api/account, for logged-in people only. Each one needs the
 * current password again in its JSON body: change-password, change-email and delete.
 */
public final class ProfileApi {

    private final AuthApi auth;
    private final AuthService service;

    public ProfileApi(AuthApi auth, AuthService service) {
        this.auth = auth;
        this.service = service;
    }

    public void handle(HttpExchange exchange) throws IOException {
        try (exchange) {
            Optional<User> user = auth.currentUser(exchange);
            if (user.isEmpty()) {
                AuthApi.send(exchange, 401, Map.of("error", "Not logged in."));
                return;
            }
            String path = exchange.getRequestURI().getPath();
            String route = path.startsWith("/api/account/") ? path.substring("/api/account/".length()) : "";
            String method = exchange.getRequestMethod();
            try {
                if ("history".equals(route) && "GET".equals(method)) {
                    AuthApi.send(exchange, 200, Map.of("attempts", service.history(user.get())));
                    return;
                }
                if (!"POST".equals(method)) {
                    AuthApi.send(exchange, 405, Map.of("error", "Use POST."));
                    return;
                }
                switch (route) {
                    case "change-password" -> changePassword(exchange, user.get());
                    case "change-email" -> changeEmail(exchange, user.get());
                    case "delete" -> delete(exchange, user.get());
                    default -> AuthApi.send(exchange, 404, Map.of("error", "Not found."));
                }
            } catch (AuthService.AuthException e) {
                AuthApi.send(exchange, 400, Map.of("error", e.getMessage()));
            } catch (AuthApi.BadRequest e) {
                AuthApi.send(exchange, 400, Map.of("error", "Bad request."));
            } catch (RuntimeException e) {
                e.printStackTrace();
                AuthApi.send(exchange, 500, Map.of("error", "Something went wrong on the server."));
            }
        }
    }

    private void changePassword(HttpExchange exchange, User user) throws IOException {
        JsonNode body = AuthApi.body(exchange);
        String token = service.changePassword(user.id(), AuthApi.text(body, "current"), AuthApi.text(body, "password"));
        auth.startSession(exchange, token); // the old session ended, so the browser gets a new one
        AuthApi.send(exchange, 200, Map.of("message", "Password changed."));
    }

    private void changeEmail(HttpExchange exchange, User user) throws IOException {
        JsonNode body = AuthApi.body(exchange);
        User changed = service.changeEmail(user.id(), AuthApi.text(body, "password"), AuthApi.text(body, "email"));
        Map<String, Object> reply = new LinkedHashMap<>();
        reply.put("message", "Email changed.");
        reply.put("username", changed.username());
        reply.put("email", changed.email());
        AuthApi.send(exchange, 200, reply);
    }

    private void delete(HttpExchange exchange, User user) throws IOException {
        service.deleteAccount(user.id(), AuthApi.text(AuthApi.body(exchange), "password"));
        exchange.getResponseHeaders().add("Set-Cookie", AuthApi.COOKIE + "=; HttpOnly; SameSite=Strict; Path=/; Max-Age=0");
        AuthApi.send(exchange, 200, Map.of("message", "Account deleted."));
    }
}
