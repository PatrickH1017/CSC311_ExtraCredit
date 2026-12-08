/** Which instances belong to each consumer group, and which partitions each one owns. */
export function Groups({ groups }) {
  return (
    <section className="panel">
      <h2>Consumer groups</h2>
      {groups.map((group) => (
        <div className="group" key={group.id}>
          <div className="group-title">
            <strong>{group.id}</strong>
            <span className={group.members.length ? 'badge good' : 'badge bad'}>
              {group.members.length
                ? `${group.members.length} running · ${group.state}`
                : 'No instances running'}
            </span>
          </div>
          {group.members.map((member, index) => (
            <div className="member" key={member.id}>
              Instance {index + 1}:{' '}
              {member.partitions.length ? `partitions ${member.partitions.join(', ')}` : 'idle'}
            </div>
          ))}
        </div>
      ))}
    </section>
  )
}

export function Partitions({ partitions }) {
  return (
    <section className="panel">
      <h2>Partitions and lag</h2>
      <table>
        <thead>
          <tr>
            <th>Partition</th>
            <th>Leader</th>
            <th>In sync</th>
            <th>Written</th>
            <th>Stats lag</th>
            <th>Alert lag</th>
          </tr>
        </thead>
        <tbody>
          {partitions.map((p) => (
            <tr key={p.partition}>
              <td>{p.partition}</td>
              <td>{p.leader === null ? 'none' : `broker ${p.leader}`}</td>
              <td className={p.inSync.length < p.replicas.length ? 'warn-text' : ''}>
                {p.inSync.length} of {p.replicas.length}
              </td>
              <td>{p.written}</td>
              <Lag value={p.statsLag} />
              <Lag value={p.alertLag} />
            </tr>
          ))}
        </tbody>
      </table>
    </section>
  )
}

function Lag({ value }) {
  if (value === null) {
    return <td>–</td>
  }
  return (
    <td className={value > 3 ? 'warn-text' : ''}>
      {value}
      {value > 0 && <span className="bar" style={{ width: Math.min(value, 60) }} />}
    </td>
  )
}
