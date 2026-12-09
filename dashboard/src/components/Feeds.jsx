import { TeamBadge } from './GameParts.jsx'

// The alert service writes plain text; its first word says what kind of play it was.
const ALERT_TAGS = {
  TOUCHDOWN: ['td', 'TD'],
  INTERCEPTION: ['turnover', 'INT'],
  FUMBLE: ['turnover', 'FUMBLE'],
  BIG: ['gain', 'BIG GAIN'],
}

const PLAY_TAGS = {
  RUN: ['', 'RUN'],
  PASS: ['', 'PASS'],
  INCOMPLETE: ['', 'INCOMPLETE'],
  TOUCHDOWN: ['td', 'TD'],
  FIELD_GOAL: ['fg', 'FIELD GOAL'],
  INTERCEPTION: ['turnover', 'INT'],
  FUMBLE: ['turnover', 'FUMBLE'],
  GAME_END: ['', 'FINAL'],
}

const plural = (count) => (count === 1 ? 'yard' : 'yards')

function gain(yards) {
  if (yards === 0) {
    return 'no gain'
  }
  return yards < 0 ? `a loss of ${-yards} ${plural(-yards)}` : `${yards} ${plural(yards)}`
}

function describe(play) {
  switch (play.type) {
    case 'RUN':
      return `Run for ${gain(play.yards)}`
    case 'PASS':
      return `Pass for ${gain(play.yards)}`
    case 'INCOMPLETE':
      return 'Incomplete pass'
    case 'TOUCHDOWN':
      return `Touchdown, ${play.yards} ${plural(play.yards)}`
    case 'FIELD_GOAL':
      return 'Field goal'
    case 'INTERCEPTION':
      return 'Interception'
    case 'FUMBLE':
      return 'Fumble lost'
    case 'GAME_END':
      return 'End of game'
    default:
      return play.type
  }
}

/** The alerts as a list. "label" says what to print under each one. */
export function AlertList({ alerts, label }) {
  if (alerts.length === 0) {
    return <p className="empty">No big plays yet.</p>
  }
  return (
    <ul className="plays">
      {alerts.map((alert) => {
        const [style, tag] = ALERT_TAGS[alert.text.split(' ')[0]] ?? ['', 'PLAY']
        return (
          <li key={alert.id} className={alert.recovered ? 'recovered' : ''}>
            <span className={`tag ${style}`}>{tag}</span>
            <div className="what">
              <strong>{alert.text}</strong>
              <small>
                {alert.recovered && 'recovered · '}
                {label(alert)}
              </small>
            </div>
          </li>
        )
      })}
    </ul>
  )
}

/** One game's recent plays, newest first, with where Kafka stored each one. */
export function PlayByPlay({ plays }) {
  if (plays.length === 0) {
    return <p className="empty">No recent plays for this game.</p>
  }
  return (
    <ul className="plays">
      {plays.map((play) => {
        const [style, tag] = PLAY_TAGS[play.type] ?? ['', play.type]
        return (
          <li key={`${play.partition}-${play.offset}`}>
            <span className="sequence">{play.sequence}</span>
            {play.team ? <TeamBadge team={play.team} /> : <span className="team-badge" />}
            <span className={`tag ${style}`}>{tag}</span>
            <div className="what">
              <strong>{describe(play)}</strong>
              {play.points > 0 && <small>+{play.points} points</small>}
            </div>
            <span className="origin">
              partition {play.partition} · offset {play.offset}
            </span>
          </li>
        )
      })}
    </ul>
  )
}

export function Alerts({ alerts }) {
  return (
    <section className="panel">
      <h2>Big plays</h2>
      <div className="scroll">
        <AlertList alerts={alerts} label={(alert) => alert.gameId} />
      </div>
    </section>
  )
}

export function Plays({ plays }) {
  return (
    <section className="panel">
      <h2>Raw feed (game-plays topic)</h2>
      <div className="scroll">
        <table>
          <thead>
            <tr>
              <th>Partition</th>
              <th>Offset</th>
              <th>Game</th>
              <th>Play</th>
              <th>Yards</th>
            </tr>
          </thead>
          <tbody>
            {plays.map((play) => (
              <tr key={`${play.partition}-${play.offset}`}>
                <td>{play.partition}</td>
                <td>{play.offset}</td>
                <td>{play.gameId}</td>
                <td>
                  {play.type} {play.team}
                </td>
                <td>{play.yards}</td>
              </tr>
            ))}
          </tbody>
        </table>
      </div>
    </section>
  )
}
