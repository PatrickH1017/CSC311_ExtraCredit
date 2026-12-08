package edu.csc311.utdsports.accounts;

import java.util.regex.Pattern;

/** Checks what a person typed. Each method returns an error message to show, or null when it is fine. */
public final class Validators {

    private static final Pattern USERNAME = Pattern.compile("[A-Za-z0-9_]{3,30}");
    private static final Pattern TEAM = Pattern.compile("[A-Z]{2,20}");
    // Deliberately simple: one "@", something on both sides, a dot in the domain, no spaces.
    private static final Pattern EMAIL = Pattern.compile("[^@\\s]+@[^@\\s]+\\.[^@\\s]+");

    private Validators() {
    }

    public static String username(String value) {
        if (value == null || !USERNAME.matcher(value.strip()).matches()) {
            return "Username must be 3 to 30 letters, numbers or underscores.";
        }
        return null;
    }

    public static String email(String value) {
        if (value == null || value.strip().length() > 254 || !EMAIL.matcher(value.strip()).matches()) {
            return "Enter a valid email address.";
        }
        return null;
    }

    public static String password(String value) {
        if (value == null || value.length() < 8 || value.length() > 100) {
            return "Password must be 8 to 100 characters.";
        }
        boolean letter = value.chars().anyMatch(Character::isLetter);
        boolean digit = value.chars().anyMatch(Character::isDigit);
        if (!letter || !digit) {
            return "Password needs at least one letter and one number.";
        }
        return null;
    }

    /** A team name as the producer writes it: capital letters only, for example HAWKS. */
    public static String team(String value) {
        if (value == null || !TEAM.matcher(value).matches()) {
            return "A team name is 2 to 20 capital letters.";
        }
        return null;
    }
}
