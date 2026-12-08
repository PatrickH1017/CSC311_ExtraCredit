package edu.csc311.utdsports.stats;

/**
 * What the stats service publishes to the game-stats topic. It carries the whole current state, not a
 * change, so receiving it twice does no harm.
 *
 * @param verified null while the game is being played; afterwards, whether our totals match the official score
 */
public record GameUpdate(String gameId, GameStats stats, Boolean verified) {

    static GameUpdate of(String gameId, GameStats stats) {
        Boolean verified = stats.officialScore() == null ? null : stats.matches(stats.officialScore());
        return new GameUpdate(gameId, stats, verified);
    }
}
