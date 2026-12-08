package edu.csc311.utdsports.accounts;

import java.util.List;
import java.util.Optional;
import java.util.function.LongSupplier;

/**
 * The account rules: register, log in and out, and recover a forgotten username or password.
 * It knows nothing about HTTP, so the tests can call it directly.
 */
public final class AuthService {

    public static final long SESSION_MILLIS = 7L * 24 * 60 * 60 * 1000;
    public static final long RESET_MILLIS = 30L * 60 * 1000;
    /** This many wrong passwords within LOCK_MILLIS lock the account until the oldest of them is that old. */
    public static final int MAX_FAILURES = 5;
    public static final long LOCK_MILLIS = Long.getLong("accounts.lockout.minutes", 15L) * 60 * 1000;

    /** Hashed once at start-up so a login for an unknown name takes as long as a real one. */
    private static final String DUMMY_HASH = PasswordHasher.hash("not-a-real-password-1");

    private final UserRepository users;
    private final TokenStore tokens;
    private final Mailer mailer;
    private final String baseUrl;
    private final LongSupplier clock;
    private final LoginAttemptRepository attempts;

    public AuthService(UserRepository users, TokenStore tokens, Mailer mailer, String baseUrl, LongSupplier clock,
                       LoginAttemptRepository attempts) {
        this.users = users;
        this.tokens = tokens;
        this.mailer = mailer;
        this.baseUrl = baseUrl;
        this.clock = clock;
        this.attempts = attempts;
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

    /**
     * Checks the password and starts a session. Returns the session token for the cookie. Five wrong passwords
     * for one name lock it for a while, whether or not the name exists, so the lock reveals nothing.
     */
    public String login(String username, String password) {
        String key = username == null ? null : LoginAttemptRepository.key(username);
        if (key != null) {
            requireNotLocked(key);
        }
        Optional<User> user = username == null || password == null ? Optional.empty()
                : users.findByUsername(username);
        // Same work whether or not the name exists, and the same message for both mistakes.
        boolean ok = PasswordHasher.matches(password == null ? "" : password,
                user.map(User::passwordHash).orElse(DUMMY_HASH));
        if (user.isEmpty() || !ok) {
            if (key != null) {
                attempts.record(key, LoginAttemptRepository.Outcome.FAILURE, clock.getAsLong());
            }
            throw new AuthException("Wrong username or password.");
        }
        attempts.record(key, LoginAttemptRepository.Outcome.SUCCESS, clock.getAsLong());
        return tokens.createSession(user.get().id(), clock.getAsLong() + SESSION_MILLIS);
    }

    /** The latest sign-in attempts for this account, newest first. */
    public List<LoginAttemptRepository.LoginAttempt> history(User user) {
        return attempts.recent(LoginAttemptRepository.key(user.username()), 10);
    }

    private void requireNotLocked(String key) {
        long now = clock.getAsLong();
        List<Long> failures = attempts.failureTimes(key, now - LOCK_MILLIS);
        if (failures.size() >= MAX_FAILURES) {
            // The lock ends when the failure that tipped it over the limit is LOCK_MILLIS old.
            long unlockAt = failures.get(failures.size() - MAX_FAILURES) + LOCK_MILLIS;
            long minutes = Math.max(1, (unlockAt - now + 59_999) / 60_000);
            throw new AuthException("Too many wrong passwords. Try again in " + minutes
                    + (minutes == 1 ? " minute." : " minutes."));
        }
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
        // Reading the emailed link proves it is the owner, so a lock from someone else's guesses ends too.
        users.findById(userId).ifPresent(user -> attempts.record(LoginAttemptRepository.key(user.username()),
                LoginAttemptRepository.Outcome.RESET, clock.getAsLong()));
    }

    /**
     * Changes the password of a logged-in person who knows the current one. Every session is ended, including
     * the one that asked, so the new session token that comes back replaces it.
     */
    public String changePassword(long userId, String currentPassword, String newPassword) {
        requirePassword(userId, currentPassword);
        String problem = Validators.password(newPassword);
        if (problem != null) {
            throw new AuthException(problem);
        }
        users.updatePassword(userId, PasswordHasher.hash(newPassword));
        tokens.deleteSessionsOf(userId);
        return tokens.createSession(userId, clock.getAsLong() + SESSION_MILLIS);
    }

    /** Changes the email address of a logged-in person who knows their password. */
    public User changeEmail(long userId, String password, String newEmail) {
        requirePassword(userId, password);
        String problem = Validators.email(newEmail);
        if (problem != null) {
            throw new AuthException(problem);
        }
        try {
            users.updateEmail(userId, newEmail);
        } catch (UserRepository.DuplicateException e) {
            throw new AuthException("That email is already used.");
        }
        return users.findById(userId).orElseThrow();
    }

    /** Deletes the account of a logged-in person who knows their password. */
    public void deleteAccount(long userId, String password) {
        requirePassword(userId, password);
        String key = users.findById(userId).map(user -> LoginAttemptRepository.key(user.username())).orElse(null);
        users.delete(userId);
        if (key != null) {
            attempts.deleteFor(key); // the next person to take this name starts with a clean history and no lock
        }
    }

    /** Changes to an account ask for the password again, so a borrowed, logged-in browser cannot do them. */
    private void requirePassword(long userId, String password) {
        User user = users.findById(userId).orElseThrow(() -> new AuthException("Not logged in."));
        String key = LoginAttemptRepository.key(user.username());
        requireNotLocked(key);
        if (password == null || !PasswordHasher.matches(password, user.passwordHash())) {
            attempts.record(key, LoginAttemptRepository.Outcome.FAILURE, clock.getAsLong()); // guessing here counts too
            throw new AuthException("That password is wrong.");
        }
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
