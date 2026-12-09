import { useLiveData } from './useLiveData.js'
import { useState } from 'react'
import { useFavorites } from './useFavorites.js'
import Profile from './components/Profile.jsx'
import Scoreboard from './components/Scoreboard.jsx'
import GamePage from './components/GamePage.jsx'
import { Alerts, Plays } from './components/Feeds.jsx'
import { Groups, Partitions } from './components/Cluster.jsx'

export default function Dashboard({ user, onLogout, onUserChange }) {
    const [showProfile, setShowProfile] = useState(false)
    const [selectedGame, setSelectedGame] = useState(null)

    const { feed, cluster, connected } = useLiveData()
    const { favorites, toggle } = useFavorites()

    const healthy = connected && cluster.reachable

    const showScores = () => {
        setShowProfile(false)
        setSelectedGame(null)
    }

    const watch = (gameId) => {
        setSelectedGame(gameId)
        setShowProfile(false)
    }

    let page
    if (showProfile) {
        page = (
            <Profile
                user={user}
                favorites={favorites}
                games={feed.games}
                onUnfavorite={toggle}
                onWatch={watch}
                onUserChange={onUserChange}
                onDeleted={onLogout}
            />
        )
    } else if (selectedGame) {
        page = (
            <GamePage
                key={selectedGame}
                game={feed.games.find((game) => game.gameId === selectedGame)}
                plays={feed.plays.filter((play) => play.gameId === selectedGame)}
                alerts={feed.alerts.filter((alert) => alert.gameId === selectedGame)}
                favorites={favorites}
                onToggle={toggle}
                onBack={showScores}
            />
        )
    } else {
        page = (
            <>
                <Scoreboard
                    games={feed.games}
                    favorites={favorites}
                    onToggle={toggle}
                    onSelectGame={setSelectedGame}
                />

                {/* The Kafka panels come first so they are on screen during the demo. */}
                <div className="columns">
                    <Groups groups={cluster.groups} />
                    <Partitions partitions={cluster.partitions} />
                </div>

                <div className="columns">
                    <Alerts alerts={feed.alerts} />
                    <Plays plays={feed.plays} />
                </div>
            </>
        )
    }

    return (
        <>
            <header className="topbar">
                <h1>
                    <b>UTD</b>Sports
                </h1>
                <span className="tagline">Up To Date Sports</span>

                <nav>
                    <button aria-current={showProfile ? undefined : 'page'} onClick={showScores}>
                        Scores
                    </button>
                    <button aria-current={showProfile ? 'page' : undefined} onClick={() => setShowProfile(true)}>
                        Profile
                    </button>
                </nav>

                <div className="account">
                    <span className={healthy ? 'badge good' : 'badge bad'}>
                        {!connected && 'Dashboard server offline'}
                        {connected && !cluster.reachable && 'Kafka not answering'}
                        {healthy && `Live · ${cluster.brokers} broker${cluster.brokers === 1 ? '' : 's'}`}
                    </span>
                    <span className="avatar" aria-hidden="true">
                        {user.username[0].toUpperCase()}
                    </span>
                    <span className="account-name">{user.username}</span>
                    <button className="btn small" onClick={onLogout}>
                        Log out
                    </button>
                </div>
            </header>

            <main>{page}</main>
        </>
    )
}
