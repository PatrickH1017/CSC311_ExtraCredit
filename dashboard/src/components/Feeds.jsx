export function Alerts({ alerts }) {
  return (
    <section className="panel">
      <h2>Big plays</h2>
      <ul className="scroll">
        {alerts.map((alert) => (
          <li key={alert.id} className={alert.recovered ? 'recovered' : ''}>
            <span>{alert.text}</span>
            <small>
              {alert.recovered && 'recovered · '}
              {alert.gameId}
            </small>
          </li>
        ))}
      </ul>
    </section>
  )
}

export function Plays({ plays }) {
  return (
    <section className="panel">
      <h2>Raw feed (game-plays topic)</h2>
      <table className="scroll">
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
    </section>
  )
}
