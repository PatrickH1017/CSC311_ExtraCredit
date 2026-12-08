package edu.csc311.utdsports.alerts;

import edu.csc311.utdsports.common.PlayEvent;

import java.util.Optional;

/** Decides which plays are "big". Pure logic with no Kafka calls. */
public final class AlertRules {

    public static final int BIG_GAIN_YARDS = 20;

    private AlertRules() {
    }

    public static Optional<String> alertFor(PlayEvent event) {
        // A switch over an enum with no default: the compiler complains if a new play type is forgotten.
        return switch (event.type()) {
            case TOUCHDOWN -> Optional.of("TOUCHDOWN %s (%d yards)".formatted(event.team(), event.yards()));
            case INTERCEPTION -> Optional.of("INTERCEPTION thrown by " + event.team());
            case FUMBLE -> Optional.of("FUMBLE lost by " + event.team());
            case RUN, PASS -> event.yards() >= BIG_GAIN_YARDS
                    ? Optional.of("BIG %s %s +%d yards".formatted(event.type(), event.team(), event.yards()))
                    : Optional.empty();
            case INCOMPLETE, FIELD_GOAL, GAME_END -> Optional.empty();
        };
    }
}
