package edu.csc311.utdsports.common;

/** The kinds of plays our simulated football games produce. */
public enum PlayType {
    RUN,
    PASS,
    INCOMPLETE,
    TOUCHDOWN,
    FIELD_GOAL,
    INTERCEPTION,
    FUMBLE,
    /** Last event of a game. Carries the official final score so consumers can check their math. */
    GAME_END
}
