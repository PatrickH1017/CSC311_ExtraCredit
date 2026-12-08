package edu.csc311.utdsports.accounts;

import com.sun.net.httpserver.HttpExchange;

import java.io.IOException;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

/**
 * The web routes for favorite teams, for logged-in people only:
 * GET /api/favorites lists them, PUT /api/favorites/HAWKS adds one, DELETE /api/favorites/HAWKS removes one.
 * Every answer is the full list, as {"teams":["HAWKS","LIONS"]}.
 */
public final class FavoritesApi {

    static final int MAX_FAVORITES = 12;
    private static final String ROUTE = "/api/favorites";

    private final AuthApi auth;
    private final FavoriteRepository favorites;

    public FavoritesApi(AuthApi auth, FavoriteRepository favorites) {
        this.auth = auth;
        this.favorites = favorites;
    }

    public void handle(HttpExchange exchange) throws IOException {
        try (exchange) {
            Optional<User> user = auth.currentUser(exchange);
            if (user.isEmpty()) {
                AuthApi.send(exchange, 401, Map.of("error", "Not logged in."));
                return;
            }
            String path = exchange.getRequestURI().getPath();
            String team = path.substring(Math.min(path.length(), ROUTE.length() + 1));
            String method = exchange.getRequestMethod();
            try {
                if (team.isEmpty() && "GET".equals(method)) {
                    reply(exchange, user.get());
                } else if (!team.isEmpty() && "PUT".equals(method)) {
                    add(exchange, user.get(), team.toUpperCase(Locale.ROOT));
                } else if (!team.isEmpty() && "DELETE".equals(method)) {
                    favorites.remove(user.get().id(), team.toUpperCase(Locale.ROOT));
                    reply(exchange, user.get());
                } else {
                    AuthApi.send(exchange, 405, Map.of("error", "Use GET, PUT or DELETE."));
                }
            } catch (RuntimeException e) {
                e.printStackTrace();
                AuthApi.send(exchange, 500, Map.of("error", "Something went wrong on the server."));
            }
        }
    }

    private void add(HttpExchange exchange, User user, String team) throws IOException {
        String problem = Validators.team(team);
        List<String> current = favorites.list(user.id());
        if (problem == null && !current.contains(team) && current.size() >= MAX_FAVORITES) {
            problem = "You can follow at most " + MAX_FAVORITES + " teams.";
        }
        if (problem != null) {
            AuthApi.send(exchange, 400, Map.of("error", problem));
            return;
        }
        favorites.add(user.id(), team);
        reply(exchange, user);
    }

    private void reply(HttpExchange exchange, User user) throws IOException {
        AuthApi.send(exchange, 200, Map.of("teams", favorites.list(user.id())));
    }
}
