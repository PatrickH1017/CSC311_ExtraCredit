import { GameStatus, isBehind, TeamBadge, teamsOf, totals } from './GameParts.jsx'

/** One card per game. The score comes from the stats service, not from the browser. */
export default function Scoreboard({ games, favorites, onToggle, onSelectGame }) {
    if (games.length === 0) {
        return <p className="empty">Waiting for the first play. Start the producer.</p>
    }

    // Games with a team you follow come first.
    const mine = (game) => teamsOf(game).some((team) => favorites.includes(team))
    const ordered = [...games].sort((a, b) => Number(mine(b)) - Number(mine(a)))

    return (
        <section className="games">
            {ordered.map((game) => (
                <GameCard
                    key={game.gameId}
                    game={game}
                    followed={mine(game)}
                    favorites={favorites}
                    onToggle={onToggle}
                    onSelect={() => onSelectGame(game.gameId)}
                />
            ))}
        </section>
    )
}

function GameCard({ game, followed, favorites, onToggle, onSelect }) {
    const teams = teamsOf(game)
    const best = Math.max(...teams.map((team) => totals(game, team).points))

    // The whole card opens the game for a mouse; the "Open game" button does it for a keyboard.
    return (
        <article
            className={['card', followed && 'favorite', isBehind(game) && 'stale'].filter(Boolean).join(' ')}
            onClick={onSelect}
        >
            {teams.map((team) => (
                <div className="team" key={team}>
                    <TeamBadge team={team} />

                    <div className="team-name">
                        <strong>{team}</strong>
                        <Star team={team} on={favorites.includes(team)} onToggle={onToggle} />
                        <small>
                            {totals(game, team).yards} yds · {totals(game, team).turnovers}{' '}
                            {totals(game, team).turnovers === 1 ? 'turnover' : 'turnovers'}
                        </small>
                    </div>

                    <span className={totals(game, team).points < best ? 'points trailing' : 'points'}>
                        {totals(game, team).points}
                    </span>
                </div>
            ))}

            <footer>
                <GameStatus game={game} />
                <button
                    className={followed ? 'btn small primary' : 'btn small'}
                    onClick={(event) => {
                        event.stopPropagation()
                        onSelect()
                    }}
                >
                    Open game ›
                </button>
            </footer>
        </article>
    )
}

/** The star next to a team name: filled when you follow the team. */
function Star({ team, on, onToggle }) {
    return (
        <button
            className={on ? 'star on' : 'star'}
            onClick={(event) => {
                event.stopPropagation()
                onToggle(team)
            }}
            aria-pressed={on}
            aria-label={`${on ? 'Stop following' : 'Follow'} ${team}`}
            title={on ? 'Stop following' : 'Follow this team'}
        >
            {on ? '★' : '☆'}
        </button>
    )
}
