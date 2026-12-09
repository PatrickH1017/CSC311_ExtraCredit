import { useState } from 'react'
import { AlertList, PlayByPlay } from './Feeds.jsx'
import { GameStatus, TeamBadge, teamsOf, totals } from './GameParts.jsx'

// The four totals the stats service keeps for each team.
const STATS = [
    ['Points', 'points'],
    ['Total yards', 'yards'],
    ['Plays', 'plays'],
    ['Turnovers', 'turnovers'],
]

/** One game: the score, its plays or its big plays in two tabs, and the team totals. */
export default function GamePage({ game, plays, alerts, favorites, onToggle, onBack }) {
    const [tab, setTab] = useState('plays')

    const back = (
        <button className="btn small" onClick={onBack}>
            ‹ All games
        </button>
    )

    if (!game) {
        return (
            <>
                {back}
                <p className="empty">Waiting for game data...</p>
            </>
        )
    }

    const [home, away] = teamsOf(game)
    const best = Math.max(totals(game, home).points, totals(game, away).points)

    const side = (team, extra) => (
        <div className={`side ${extra}`}>
            <TeamBadge team={team} />
            <div className="side-name">
                <h2>{team}</h2>
                <button
                    className={favorites.includes(team) ? 'btn small following' : 'btn small'}
                    aria-pressed={favorites.includes(team)}
                    aria-label={`${favorites.includes(team) ? 'Stop following' : 'Follow'} ${team}`}
                    onClick={() => onToggle(team)}
                >
                    {favorites.includes(team) ? '★ Following' : '☆ Follow'}
                </button>
            </div>
            <span className={totals(game, team).points < best ? 'points trailing' : 'points'}>
                {totals(game, team).points}
            </span>
        </div>
    )

    return (
        <>
            {back}

            <section className="panel hero">
                {side(home, 'home')}
                <GameStatus game={game} />
                {side(away, 'away')}
            </section>

            <div className="game-columns">
                <section className="panel">
                    <div className="tabs" role="tablist">
                        <button role="tab" aria-selected={tab === 'plays'} onClick={() => setTab('plays')}>
                            Play-by-play
                        </button>
                        <button role="tab" aria-selected={tab === 'big'} onClick={() => setTab('big')}>
                            Big plays <em>{alerts.length}</em>
                        </button>
                    </div>

                    <div className="scroll tall">
                        {tab === 'plays' ? (
                            <PlayByPlay plays={plays} />
                        ) : (
                            <AlertList alerts={alerts} label={(alert) => `Play ${alert.sequence}`} />
                        )}
                    </div>
                </section>

                <section className="panel">
                    <h2>Team stats</h2>
                    <table className="stats">
                        <thead>
                            <tr>
                                <th />
                                <th>{home}</th>
                                <th>{away}</th>
                            </tr>
                        </thead>
                        <tbody>
                            {STATS.map(([label, key]) => (
                                <tr key={key}>
                                    <td>{label}</td>
                                    <td>{totals(game, home)[key]}</td>
                                    <td>{totals(game, away)[key]}</td>
                                </tr>
                            ))}
                        </tbody>
                    </table>
                </section>
            </div>
        </>
    )
}
