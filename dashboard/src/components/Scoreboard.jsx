/** One card per game. The score comes from the stats service, not from the browser. */
export default function Scoreboard({ games, favorites = [], onToggle, onSelectGame }) {
    if (games.length === 0) {
        return <p className="empty">Waiting for the first play. Start the producer.</p>
    }

    // Games with a team you follow come first.
    const mine = (game) => game.gameId.split('-').some((team) => favorites.includes(team))
    const ordered = [...games].sort((a, b) => Number(mine(b)) - Number(mine(a)))

    return (
        <section className="games">
            {ordered.map((game) => (
                <GameCard
                    key={game.gameId}
                    game={game}
                    favorites={favorites}
                    onToggle={onToggle}
                    onSelect={() => onSelectGame?.(game.gameId)}
                />
            ))}
        </section>
    )
}

function GameCard({ game, favorites, onToggle, onSelect }) {
    const teams = game.gameId.split('-')
    const totals = (team) =>
        game.stats?.teams?.[team] ?? { points: 0, yards: 0, turnovers: 0 }

    // How many plays the scoreboard is behind the live feed.
    const behind = game.feedSequence - (game.stats?.lastSequence ?? 0)

    return (
        <article
            className={[
                'card',
                behind > 3 && 'stale',
                teams.some((team) => favorites.includes(team)) && 'favorite',
            ]
                .filter(Boolean)
                .join(' ')}
            onClick={onSelect}
            role="button"
            tabIndex={0}
            onKeyDown={(event) => {
                if (event.key === 'Enter' || event.key === ' ') {
                    event.preventDefault()
                    onSelect?.()
                }
            }}
        >
            {teams.map((team) => (
                <div className="team" key={team}>
                    <div>
                        <strong>{team}</strong>

                        {onToggle && (
                            <Star
                                team={team}
                                on={favorites.includes(team)}
                                onToggle={onToggle}
                            />
                        )}

                        <small>
                            {totals(team).yards} yds · {totals(team).turnovers} turnovers
                        </small>
                    </div>

                    <span className="points">{totals(team).points}</span>
                </div>
            ))}

            <footer>
                {game.verified === true && (
                    <span className="badge good">Final · verified</span>
                )}
                {game.verified === false && (
                    <span className="badge bad">Final · mismatch</span>
                )}
                {game.verified === null && behind <= 3 && (
                    <span className="badge">Play {game.feedSequence}</span>
                )}
                {game.verified === null && behind > 3 && (
                    <span className="badge warn">
            Scoreboard {behind} plays behind
          </span>
                )}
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