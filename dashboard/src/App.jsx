import { useState } from 'react'
import { useLiveData } from './useLiveData.js'
import Scoreboard from './components/Scoreboard.jsx'
import { Alerts, Plays } from './components/Feeds.jsx'
import { Groups, Partitions } from './components/Cluster.jsx'

export default function App() {
    const { feed, cluster, connected } = useLiveData()
    const [selectedGame, setSelectedGame] = useState(null)

    const healthy = connected && cluster.reachable

    const selectedGameData = feed.games.find(
        (game) => game.gameId === selectedGame
    )

    const gamePlays = feed.plays.filter(
        (play) => play.gameId === selectedGame
    )

    const gameAlerts = feed.alerts.filter(
        (alert) => alert.gameId === selectedGame
    )

    return (
        <main>
            <header>
                <h1>
                    UTDSports <span className="tagline">Up To Date Sports</span>
                </h1>

                <span className={healthy ? 'badge good' : 'badge bad'}>
          {!connected && 'Dashboard server offline'}
                    {connected && !cluster.reachable && 'Kafka not answering'}
                    {healthy && `Live · ${cluster.brokers} broker${cluster.brokers === 1 ? '' : 's'}`}
        </span>
            </header>

            {selectedGame === null ? (
                <>
                    <Scoreboard
                        games={feed.games}
                        onSelectGame={setSelectedGame}
                    />

                    <div className="columns">
                        <Alerts alerts={feed.alerts} />
                        <Plays plays={feed.plays} />
                    </div>

                    <div className="columns">
                        <Groups groups={cluster.groups} />
                        <Partitions partitions={cluster.partitions} />
                    </div>
                </>
            ) : (
                <>
                    <section className="panel">
                        <button onClick={() => setSelectedGame(null)}>
                            ← Back to Dashboard
                        </button>

                        <h2>{selectedGame}</h2>

                        {selectedGameData ? (
                            <>
                                <Scoreboard
                                    games={[selectedGameData]}
                                    onSelectGame={() => {}}
                                />
                                <p>Latest play: {selectedGameData.feedSequence}</p>
                            </>
                        ) : (
                            <p>Waiting for game data...</p>
                        )}
                    </section>

                    <div className="columns">
                        <Alerts alerts={gameAlerts} />
                        <Plays plays={gamePlays} />
                    </div>
                </>
            )}
        </main>
    )
}