-- Version 3: every login attempt, kept by the name that was typed. The outcome is SUCCESS, FAILURE (a wrong
-- password) or RESET (a password reset, which also ends a lock). The lockout counts the FAILUREs after the latest
-- SUCCESS or RESET, and the profile page lists the latest attempts. A name that does not exist is recorded too,
-- so a locked account and a made-up name look the same from outside.

CREATE TABLE login_attempt (
    id           BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    username_key VARCHAR(30) NOT NULL,
    outcome      VARCHAR(10) NOT NULL,
    attempted_at BIGINT      NOT NULL
);

CREATE INDEX login_attempt_by_name ON login_attempt (username_key, id);
