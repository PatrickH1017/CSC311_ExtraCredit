/** One card per game. The score comes from the stats service, not from the browser. */
export default function Scoreboard({ games, onSelectGame }) {
  if (games.length === 0) {
    return <p className="empty">Waiting for the first play. Start the producer.</p>
  }

  return (
      <section className="games">
        {games.map((game) => (
            <GameCard
                key={game.gameId}
                game={game}
                onSelect={() => onSelectGame(game.gameId)}
            />
        ))}
      </section>
  )
}

function GameCard({ game, onSelect }) {
  const teams = game.gameId.split('-')
  const totals = (team) => game.stats?.teams?.[team] ?? { points: 0, yards: 0, turnovers: 0 }

  // How many plays the scoreboard is behind the live feed.
  const behind = game.feedSequence - (game.stats?.lastSequence ?? 0)

  return (
      <article
          className={behind > 3 ? 'card stale' : 'card'}
          onClick={onSelect}
          role="button"
          tabIndex={0}
          onKeyDown={(event) => {
            if (event.key === 'Enter' || event.key === ' ') {
              event.preventDefault()
              onSelect()
            }
          }}
      >
        {teams.map((team) => (
            <div className="team" key={team}>
              <div>
                <strong>{team}</strong>
                <small>
                  {totals(team).yards} yds · {totals(team).turnovers} turnovers
                </small>
              </div>
              <span className="points">{totals(team).points}</span>
            </div>
        ))}

        <footer>
          {game.verified === true && <span className="badge good">Final · verified</span>}
          {game.verified === false && <span className="badge bad">Final · mismatch</span>}
          {game.verified === null && behind <= 3 && <span className="badge">Play {game.feedSequence}</span>}
          {game.verified === null && behind > 3 && (
              <span className="badge warn">Scoreboard {behind} plays behind</span>
          )}
        </footer>
      </article>
  )
}