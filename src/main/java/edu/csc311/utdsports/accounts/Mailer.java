package edu.csc311.utdsports.accounts;

/**
 * Sends an email. The program only needs this one method, so a real sender (SMTP) can replace the
 * console one later without changing anything else.
 */
public interface Mailer {

    void send(String to, String subject, String body);

    /** For the demo: no mail server, so the "email" is printed in the dashboard's console window. */
    static Mailer console() {
        return (to, subject, body) -> System.out.println(
                "\n=== EMAIL (printed instead of sent) ===\nTo: " + to + "\nSubject: " + subject + "\n\n" + body
                        + "\n=======================================\n");
    }
}
