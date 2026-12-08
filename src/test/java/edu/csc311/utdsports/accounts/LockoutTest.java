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
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The lockout after wrong passwords, and the login history, with a clock the test moves by hand. */
class LockoutTest {

    private final AtomicLong now = new AtomicLong(1_000_000);
    private final List<String> mails = new ArrayList<>();
    private AuthService auth;
    private AuthApi api;
    private long patId;

    @BeforeEach
    void start() {
        Database db = TestDb.fresh();
        auth = new AuthService(new UserRepository(db), new TokenStore(db), (to, subject, body) -> mails.add(body),
                "http://localhost", now::get, new LoginAttemptRepository(db));
        api = new AuthApi(auth);
        patId = auth.register("pat", "pat@example.com", "hunter22x").id();
    }

    /** One login try, one second after the last. Returns the error message, or null when it worked. */
    private String attempt(String name, String password) {
        now.addAndGet(1000);
        try {
            auth.login(name, password);
            return null;
        } catch (AuthService.AuthException e) {
            return e.getMessage();
        }
    }

    private void failTimes(String name, int count) {
        for (int i = 0; i < count; i++) {
            assertEquals("Wrong username or password.", attempt(name, "wrong"));
        }
    }

    @Test
    void fiveWrongPasswordsLockEvenTheRightOne() {
        failTimes("pat", 4);
        assertEquals(null, attempt("pat", "hunter22x")); // 4 is still fine, and a good login resets the run
        failTimes("pat", 5);
        String locked = attempt("pat", "hunter22x");
        assertTrue(locked.startsWith("Too many wrong passwords. Try again in "), locked);
    }

    @Test
    void anUnknownNameLocksTheSameWay() {
        failTimes("nobody", 5);
        assertTrue(attempt("nobody", "wrong").startsWith("Too many wrong passwords."));
        assertTrue(attempt("someone-else", "wrong").startsWith("Wrong username"));
    }

    @Test
    void theLockEndsAfterTheWindowAndShowsTheWait() {
        failTimes("pat", 5);
        assertTrue(attempt("pat", "hunter22x").endsWith("minutes."));
        now.addAndGet(AuthService.LOCK_MILLIS);
        assertEquals(null, attempt("pat", "hunter22x"));
    }

    @Test
    void wrongPasswordsInTheProfileCountToo() {
        failTimes("pat", 3);
        for (int i = 0; i < 2; i++) {
            assertThrows(AuthService.AuthException.class, () -> auth.deleteAccount(patId, "wrong"));
        }
        assertTrue(attempt("pat", "hunter22x").startsWith("Too many wrong passwords."));
    }

    @Test
    void aPasswordResetUnlocksTheAccount() {
        failTimes("pat", 5);
        auth.forgotPassword("pat@example.com");
        String body = mails.getLast();
        String token = body.substring(body.indexOf("token=") + 6).lines().findFirst().orElseThrow().strip();
        auth.resetPassword(token, "brandnew99");
        assertEquals(null, attempt("pat", "brandnew99"));
        // The wrong guesses stay in the history, and the reset is listed as itself.
        long failures = auth.history(auth.userForSession(auth.login("pat", "brandnew99")).orElseThrow()).stream()
                .filter(a -> a.outcome() == LoginAttemptRepository.Outcome.FAILURE).count();
        assertEquals(5, failures);
    }

    @Test
    void historyListsTheLatestAttemptsNewestFirstAndOnlyThisAccounts() {
        auth.register("sam", "sam@example.com", "hunter22x");
        attempt("sam", "wrong");
        attempt("pat", "wrong");
        attempt("pat", "hunter22x");

        List<LoginAttemptRepository.LoginAttempt> history = auth.history(auth.userForSession(auth.login("pat", "hunter22x"))
                .orElseThrow());
        assertEquals(3, history.size());
        assertEquals(LoginAttemptRepository.Outcome.SUCCESS, history.get(0).outcome());
        assertEquals(LoginAttemptRepository.Outcome.SUCCESS, history.get(1).outcome());
        assertEquals(LoginAttemptRepository.Outcome.FAILURE, history.get(2).outcome());

        for (int i = 0; i < 12; i++) {
            attempt("pat", "hunter22x");
        }
        assertEquals(10, auth.history(auth.userForSession(auth.login("pat", "hunter22x")).orElseThrow()).size());
    }

    @Test
    void deletedAccountLeavesNoHistoryOrLockForTheNextOwner() {
        failTimes("pat", 2);
        assertEquals(null, attempt("pat", "hunter22x"));
        failTimes("pat", 4); // one wrong password short of a lock
        auth.deleteAccount(patId, "hunter22x");
        User newPat = auth.register("pat", "other@example.com", "hunter22x");
        assertEquals(0, auth.history(newPat).size());
        failTimes("pat", 4); // the old four did not carry over: four more is still not a lock
        assertEquals(null, attempt("pat", "hunter22x"));
    }

    @Test
    void historyRouteNeedsALoginAndAnswersWithJson() throws Exception {
        HttpServer server = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
        server.createContext("/api/auth/", api::handle);
        server.createContext("/api/account/", new ProfileApi(api, auth)::handle);
        server.start();
        try {
            HttpClient client = HttpClient.newBuilder().cookieHandler(new CookieManager()).build();
            String base = "http://localhost:" + server.getAddress().getPort();
            HttpResponse<String> anonymous = client.send(HttpRequest.newBuilder(URI.create(base + "/api/account/history"))
                    .build(), HttpResponse.BodyHandlers.ofString());
            assertEquals(401, anonymous.statusCode());

            client.send(HttpRequest.newBuilder(URI.create(base + "/api/auth/login")).POST(HttpRequest.BodyPublishers
                    .ofString("{\"username\":\"pat\",\"password\":\"hunter22x\"}")).build(), HttpResponse.BodyHandlers.ofString());
            HttpResponse<String> history = client.send(HttpRequest.newBuilder(URI.create(base + "/api/account/history"))
                    .build(), HttpResponse.BodyHandlers.ofString());
            assertEquals(200, history.statusCode());
            assertTrue(history.body().contains("\"outcome\":\"SUCCESS\""), history.body());
        } finally {
            server.stop(0);
        }
    }
}
