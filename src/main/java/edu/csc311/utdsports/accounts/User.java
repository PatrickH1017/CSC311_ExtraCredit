package edu.csc311.utdsports.accounts;

/** One row of app_user. The password hash never leaves the server. */
public record User(long id, String username, String email, String passwordHash, long createdAt) {
}
