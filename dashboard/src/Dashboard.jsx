import { useLiveData } from './useLiveData.js'
import { useState } from 'react'
import { useFavorites } from './useFavorites.js'
import Profile from './components/Profile.jsx'
import Scoreboard from './components/Scoreboard.jsx'
import { Alerts, Plays } from './components/Feeds.jsx'
import { Groups, Partitions } from './components/Cluster.jsx'

export default function Dashboard({ user, onLogout, onUserChange }) {
  const [showProfile, setShowProfile] = useState(false)
  const { feed, cluster, connected } = useLiveData()
  const { favorites, toggle } = useFavorites()
  const healthy = connected && cluster.reachable

  if (showProfile) {
    return (
      <Profile
        user={user}
        favorites={favorites}
        onUnfavorite={toggle}
        onBack={() => setShowProfile(false)}
        onUserChange={onUserChange}
        onDeleted={onLogout}
      />
    )
  }

  return (
    <main>
      <header>
        <h1>
          UTDSports <span className="tagline">Up To Date Sports</span>
        </h1>
        <span className="account">
          {user.username}
          <button className="link" onClick={() => setShowProfile(true)}>Profile</button>
          <button className="link" onClick={onLogout}>Log out</button>
        </span>
        <span className={healthy ? 'badge good' : 'badge bad'}>
          {!connected && 'Dashboard server offline'}
          {connected && !cluster.reachable && 'Kafka not answering'}
          {healthy && `Live · ${cluster.brokers} broker${cluster.brokers === 1 ? '' : 's'}`}
        </span>
      </header>

      <Scoreboard games={feed.games} favorites={favorites} onToggle={toggle} />

      <div className="columns">
        <Alerts alerts={feed.alerts} />
        <Plays plays={feed.plays} />
      </div>

      <div className="columns">
        <Groups groups={cluster.groups} />
        <Partitions partitions={cluster.partitions} />
      </div>
    </main>
  )
}
