package edu.csc311.utdsports.accounts;

import java.util.Optional;
import java.util.function.LongSupplier;

/**
 * The account rules: register, log in and out, and recover a forgotten username or password.
 * It knows nothing about HTTP, so the tests can call it directly.
 */
public final class AuthService {

    public static final long SESSION_MILLIS = 7L * 24 * 60 * 60 * 1000;
    public static final long RESET_MILLIS = 30L * 60 * 1000;

    /** Hashed once at start-up so a login for an unknown name takes as long as a real one. */
    private static final String DUMMY_HASH = PasswordHasher.hash("not-a-real-password-1");

    private final UserRepository users;
    private final TokenStore tokens;
    private final Mailer mailer;
    private final String baseUrl;
    private final LongSupplier clock;

    public AuthService(UserRepository users, TokenStore tokens, Mailer mailer, String baseUrl, LongSupplier clock) {
        this.users = users;
        this.tokens = tokens;
        this.mailer = mailer;
        this.baseUrl = baseUrl;
        this.clock = clock;
    }

    /** A problem the person can fix, with a message that is safe to show them. */
    public static final class AuthException extends RuntimeException {
        public AuthException(String message) {
            super(message);
        }
    }

    public User register(String username, String email, String password) {
        String problem = firstNonNull(Validators.username(username), Validators.email(email),
                Validators.password(password));
        if (problem != null) {
            throw new AuthException(problem);
        }
        try {
            return users.create(username, email, PasswordHasher.hash(password), clock.getAsLong());
        } catch (UserRepository.DuplicateException e) {
            throw new AuthException("That username or email is already used.");
        }
    }

    /** Checks the password and starts a session. Returns the session token for the cookie. */
    public String login(String username, String password) {
        Optional<User> user = username == null || password == null ? Optional.empty()
                : users.findByUsername(username);
        // Same work whether or not the name exists, and the same message for both mistakes.
        boolean ok = PasswordHasher.matches(password == null ? "" : password,
                user.map(User::passwordHash).orElse(DUMMY_HASH));
        if (user.isEmpty() || !ok) {
            throw new AuthException("Wrong username or password.");
        }
        return tokens.createSession(user.get().id(), clock.getAsLong() + SESSION_MILLIS);
    }

    public Optional<User> userForSession(String token) {
        if (token == null || token.isBlank()) {
            return Optional.empty();
        }
        return tokens.sessionUser(token, clock.getAsLong()).flatMap(users::findById);
    }

    public void logout(String token) {
        if (token != null && !token.isBlank()) {
            tokens.deleteSession(token);
        }
    }

    /**
     * Emails the username that belongs to an email address. Nothing is said to the caller about whether
     * the address exists, so this cannot be used to find out who has an account.
     */
    public void forgotUsername(String email) {
        if (email == null) {
            return;
        }
        users.findByEmail(email).ifPresent(user -> mailer.send(user.email(), "Your UTDSports username",
                "Hello,\n\nYour UTDSports username is: " + user.username()
                        + "\n\nIf you did not ask for this, you can ignore this message."));
    }

    /** Emails a link that lets the owner choose a new password. Silent when the address is unknown. */
    public void forgotPassword(String email) {
        if (email == null) {
            return;
        }
        users.findByEmail(email).ifPresent(user -> {
            String token = tokens.createReset(user.id(), clock.getAsLong() + RESET_MILLIS);
            mailer.send(user.email(), "Reset your UTDSports password",
                    "Hello " + user.username() + ",\n\nOpen this link within 30 minutes to choose a new password:\n"
                            + baseUrl + "/#/reset?token=" + token
                            + "\n\nIf you did not ask for this, you can ignore this message.");
        });
    }

    /** Sets a new password from a reset token, and signs the account out everywhere. */
    public void resetPassword(String token, String newPassword) {
        String problem = Validators.password(newPassword);
        if (problem != null) {
            throw new AuthException(problem);
        }
        long userId = token == null ? -1 : tokens.consumeReset(token, clock.getAsLong()).orElse(-1L);
        if (userId < 0) {
            throw new AuthException("This reset link is not valid any more. Ask for a new one.");
        }
        users.updatePassword(userId, PasswordHasher.hash(newPassword));
        tokens.deleteSessionsOf(userId);
    }

    private static String firstNonNull(String... messages) {
        for (String message : messages) {
            if (message != null) {
                return message;
            }
        }
        return null;
    }
}
