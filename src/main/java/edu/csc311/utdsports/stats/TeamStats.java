package edu.csc311.utdsports.stats;

import edu.csc311.utdsports.common.PlayEvent;
import edu.csc311.utdsports.common.PlayType;

/** Running totals for one team. Immutable: adding a play returns a new object. */
public record TeamStats(int points, int yards, int plays, int turnovers) {

    static final TeamStats EMPTY = new TeamStats(0, 0, 0, 0);

    TeamStats add(PlayEvent event) {
        boolean turnover = event.type() == PlayType.INTERCEPTION || event.type() == PlayType.FUMBLE;
        return new TeamStats(
                points + event.points(),
                yards + event.yards(),
                plays + 1,
                turnovers + (turnover ? 1 : 0));
    }
}
