/** Small pieces shared by the scoreboard, the game page and the profile. */

const NO_STATS = { points: 0, yards: 0, plays: 0, turnovers: 0 }

/** The two team names in a game id such as "HAWKS-BEARS". */
export const teamsOf = (game) => game.gameId.split('-')

/** The stats service's totals for one team; zeros until it has reported. */
export const totals = (game, team) => game.stats?.teams?.[team] ?? NO_STATS

/** How many plays the scoreboard is behind the live feed. */
const behind = (game) => game.feedSequence - (game.stats?.lastSequence ?? 0)

export const isBehind = (game) => behind(game) > 3

/** Where one game stands: live, behind or finished. */
export function GameStatus({ game }) {
  if (game.verified === true) {
    return <span className="badge good">Final · verified</span>
  }
  if (game.verified === false) {
    return <span className="badge bad">Final · mismatch</span>
  }
  if (isBehind(game)) {
    return <span className="badge warn">Scoreboard {behind(game)} plays behind</span>
  }
  return <span className="badge live">Play {game.feedSequence}</span>
}

/** A team's initials on its own colour. */
export function TeamBadge({ team }) {
  return (
    <span className={`team-badge team-${team}`} aria-hidden="true">
      {team.slice(0, 2)}
    </span>
  )
}
