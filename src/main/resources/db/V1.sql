-- Version 1 of the accounts database. Each statement ends with a semicolon at the end of a line.
-- "app_user" and not "user" because USER is a reserved word in SQL.

CREATE TABLE app_user (
    id            BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    username      VARCHAR(30)  NOT NULL,
    username_key  VARCHAR(30)  NOT NULL UNIQUE,
    email         VARCHAR(254) NOT NULL,
    email_key     VARCHAR(254) NOT NULL UNIQUE,
    password_hash VARCHAR(200) NOT NULL,
    created_at    BIGINT       NOT NULL
);

-- Only the SHA-256 of a token is stored, so a copy of the database cannot be used to log in.
CREATE TABLE session_token (
    token_hash CHAR(64) PRIMARY KEY,
    user_id    BIGINT NOT NULL REFERENCES app_user(id) ON DELETE CASCADE,
    expires_at BIGINT NOT NULL
);

CREATE TABLE reset_token (
    token_hash CHAR(64) PRIMARY KEY,
    user_id    BIGINT NOT NULL REFERENCES app_user(id) ON DELETE CASCADE,
    expires_at BIGINT NOT NULL
);
