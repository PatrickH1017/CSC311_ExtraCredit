import { useLiveData } from './useLiveData.js'
import Scoreboard from './components/Scoreboard.jsx'
import { Alerts, Plays } from './components/Feeds.jsx'
import { Groups, Partitions } from './components/Cluster.jsx'

export default function App() {
  const { feed, cluster, connected } = useLiveData()
  const healthy = connected && cluster.reachable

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

      <Scoreboard games={feed.games} />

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
