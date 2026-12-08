package edu.csc311.utdsports.accounts;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Runs the account rules against a throw-away real PostgreSQL database. */
class AccountsTest {

    private record Mail(String to, String subject, String body) {
    }

    private final List<Mail> sent = new ArrayList<>();
    private final AtomicLong now = new AtomicLong(1_000_000);
    private UserRepository users;
    private AuthService auth;

    @BeforeEach
    void freshDatabase() {
        Database db = TestDb.fresh();
        users = new UserRepository(db);
        auth = new AuthService(users, new TokenStore(db), (to, subject, body) -> sent.add(new Mail(to, subject, body)),
                "http://localhost:8080", now::get, new LoginAttemptRepository(db));
    }

    private void register() {
        auth.register("Pat_1", "pat@example.com", "hunter22x");
    }

    private String resetTokenFromMail() {
        String body = sent.getLast().body();
        int start = body.indexOf("token=") + "token=".length();
        return body.substring(start).lines().findFirst().orElseThrow().strip();
    }

    // ---- passwords and validation ----

    @Test
    void hashesVerifyAndAreSalted() {
        String a = PasswordHasher.hash("secret123");
        String b = PasswordHasher.hash("secret123");
        assertNotEquals(a, b);
        assertTrue(PasswordHasher.matches("secret123", a));
        assertFalse(PasswordHasher.matches("secret124", a));
        assertFalse(PasswordHasher.matches("secret123", "garbage"));
    }

    @Test
    void validatorsAcceptGoodInputAndRejectBad() {
        assertNull(Validators.username("pat_1"));
        assertNotNull(Validators.username("a"));
        assertNotNull(Validators.username("has space"));
        assertNull(Validators.email("pat@example.com"));
        assertNotNull(Validators.email("pat@example"));
        assertNull(Validators.password("abcdefg1"));
        assertNotNull(Validators.password("short1"));
        assertNotNull(Validators.password("onlyletters"));
        assertNotNull(Validators.password("12345678"));
    }

    // ---- registering ----

    @Test
    void registeredUserIsStoredWithAHashedPassword() {
        register();
        User user = users.findByUsername("pat_1").orElseThrow();
        assertEquals("Pat_1", user.username());
        assertNotEquals("hunter22x", user.passwordHash());
    }

    @Test
    void usernameAndEmailAreUniqueIgnoringCase() {
        register();
        assertThrows(AuthService.AuthException.class, () -> auth.register("PAT_1", "other@example.com", "hunter22x"));
        assertThrows(AuthService.AuthException.class, () -> auth.register("other", "PAT@example.com", "hunter22x"));
    }

    @Test
    void badInputIsRefusedWithAMessage() {
        var e = assertThrows(AuthService.AuthException.class, () -> auth.register("pat", "nope", "hunter22x"));
        assertTrue(e.getMessage().contains("email"));
    }

    // ---- login and sessions ----

    @Test
    void loginGivesASessionThatLogoutEnds() {
        register();
        String token = auth.login("pat_1", "hunter22x");
        assertEquals("Pat_1", auth.userForSession(token).orElseThrow().username());
        auth.logout(token);
        assertTrue(auth.userForSession(token).isEmpty());
    }

    @Test
    void wrongPasswordAndUnknownUserGetTheSameMessage() {
        register();
        var wrongPassword = assertThrows(AuthService.AuthException.class, () -> auth.login("pat_1", "nope"));
        var unknownUser = assertThrows(AuthService.AuthException.class, () -> auth.login("nobody", "hunter22x"));
        assertEquals(wrongPassword.getMessage(), unknownUser.getMessage());
    }

    @Test
    void sessionsExpire() {
        register();
        String token = auth.login("pat_1", "hunter22x");
        now.addAndGet(AuthService.SESSION_MILLIS + 1);
        assertTrue(auth.userForSession(token).isEmpty());
    }

    // ---- forgotten username and password ----

    @Test
    void forgotUsernameEmailsTheNameAndStaysSilentForStrangers() {
        register();
        auth.forgotUsername("PAT@example.com");
        auth.forgotUsername("stranger@example.com");
        assertEquals(1, sent.size());
        assertEquals("pat@example.com", sent.getFirst().to());
        assertTrue(sent.getFirst().body().contains("Pat_1"));
    }

    @Test
    void resetLinkChangesThePasswordOnceAndSignsOutOtherSessions() {
        register();
        String oldSession = auth.login("pat_1", "hunter22x");
        auth.forgotPassword("pat@example.com");
        String token = resetTokenFromMail();

        auth.resetPassword(token, "brandnew99");
        assertThrows(AuthService.AuthException.class, () -> auth.login("pat_1", "hunter22x"));
        assertNotNull(auth.login("pat_1", "brandnew99"));
        assertTrue(auth.userForSession(oldSession).isEmpty());
        assertThrows(AuthService.AuthException.class, () -> auth.resetPassword(token, "another123"));
    }

    @Test
    void resetLinkExpiresAndANewerOneReplacesTheOlder() {
        register();
        auth.forgotPassword("pat@example.com");
        String first = resetTokenFromMail();
        auth.forgotPassword("pat@example.com");
        assertThrows(AuthService.AuthException.class, () -> auth.resetPassword(first, "brandnew99"));

        String second = resetTokenFromMail();
        now.addAndGet(AuthService.RESET_MILLIS + 1);
        assertThrows(AuthService.AuthException.class, () -> auth.resetPassword(second, "brandnew99"));
    }
}
