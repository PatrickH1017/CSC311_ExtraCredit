import { useEffect, useState } from 'react'
import { send } from '../api.js'
import { GameStatus, TeamBadge, teamsOf, totals } from './GameParts.jsx'

/** Your teams and how they are doing, then the account. Each account change asks for the password again. */
export default function Profile({ user, favorites, games, onUnfavorite, onWatch, onUserChange, onDeleted }) {
  return (
    <div className="profile">
      <div className="who">
        <span className="avatar large" aria-hidden="true">
          {user.username[0].toUpperCase()}
        </span>
        <div>
          <h1>{user.username}</h1>
          <span className="muted">{user.email}</span>
        </div>
      </div>

      <h2>My teams</h2>
      {favorites.length === 0 ? (
        <p className="empty">No favorites yet. Click a star on the scoreboard to follow a team.</p>
      ) : (
        <div className="team-cards">
          {favorites.map((team) => (
            <FavoriteTeam
              key={team}
              team={team}
              game={games.find((game) => teamsOf(game).includes(team))}
              onWatch={onWatch}
              onUnfavorite={onUnfavorite}
            />
          ))}
        </div>
      )}

      <h2>Account</h2>
      <div className="forms">
        <ProfileForm
          title="Change email"
          button="Change email"
          fields={[
            { name: 'email', label: 'New email', type: 'email', auto: 'email' },
            { name: 'password', label: 'Your password', type: 'password', auto: 'current-password' },
          ]}
          action={(v) => send('POST', '/api/account/change-email', v)}
          onDone={(result) => onUserChange({ username: result.username, email: result.email })}
        />

        <ProfileForm
          title="Change password"
          button="Change password"
          fields={[
            { name: 'current', label: 'Current password', type: 'password', auto: 'current-password' },
            { name: 'password', label: 'New password', type: 'password', auto: 'new-password' },
          ]}
          action={(v) => send('POST', '/api/account/change-password', v)}
        />

        <ProfileForm
          title="Delete account"
          button="Delete my account"
          danger
          fields={[{ name: 'password', label: 'Your password', type: 'password', auto: 'current-password' }]}
          action={async (v) => {
            if (!window.confirm('Delete your account for good? This cannot be undone.')) {
              throw new Error('Not deleted.')
            }
            return send('POST', '/api/account/delete', v)
          }}
          onDone={onDeleted}
        />
      </div>

      <History />
    </div>
  )
}

/** One team you follow, with its game if it is in one. */
function FavoriteTeam({ team, game, onWatch, onUnfavorite }) {
  return (
    <article className="panel favorite-team">
      <div className="favorite-title">
        <TeamBadge team={team} />
        <h2>{team}</h2>
        <span className="star on" aria-hidden="true">
          ★
        </span>
      </div>

      {game ? (
        <div className="matchup">
          <strong>
            {teamsOf(game)
              .map((side, index) =>
                index === 0 ? `${side} ${totals(game, side).points}` : `${totals(game, side).points} ${side}`,
              )
              .join(' – ')}
          </strong>
          <GameStatus game={game} />
        </div>
      ) : (
        <p className="muted matchup">No game right now.</p>
      )}

      <div className="actions">
        {game && (
          <button className="btn small primary" onClick={() => onWatch(game.gameId)}>
            Watch game ›
          </button>
        )}
        <button className="btn small" onClick={() => onUnfavorite(team)}>
          Unfollow
        </button>
      </div>
    </article>
  )
}

const LABELS = { SUCCESS: 'Signed in', FAILURE: 'Wrong password', RESET: 'Password reset' }

/** The latest sign-in attempts on this account, so a stranger's wrong guesses are easy to spot. */
function History() {
  const [attempts, setAttempts] = useState(null)

  useEffect(() => {
    send('GET', '/api/account/history')
      .then((data) => setAttempts(data.attempts))
      .catch(() => setAttempts([]))
  }, [])

  return (
    <section className="panel history">
      <h2>Recent sign-ins</h2>
      {attempts === null && <p className="empty">Loading...</p>}
      {attempts?.length === 0 && <p className="empty">Nothing yet.</p>}
      <ul>
        {attempts?.map((attempt, index) => (
          <li key={index} className={attempt.outcome === 'FAILURE' ? 'failed' : ''}>
            {LABELS[attempt.outcome] ?? attempt.outcome}
            <small>{new Date(attempt.at).toLocaleString()}</small>
          </li>
        ))}
      </ul>
    </section>
  )
}

/** One small form: its fields, one button, and the server's answer or error under it. */
function ProfileForm({ title, fields, button, danger, action, onDone }) {
  const [values, setValues] = useState({})
  const [error, setError] = useState('')
  const [notice, setNotice] = useState('')
  const [busy, setBusy] = useState(false)

  async function submit(event) {
    event.preventDefault()
    setError('')
    setNotice('')
    setBusy(true)
    try {
      const result = await action(values)
      setValues({})
      setNotice(result.message ?? 'Saved.')
      onDone?.(result)
    } catch (e) {
      setError(e.message)
    } finally {
      setBusy(false)
    }
  }

  return (
    <form className="panel" onSubmit={submit}>
      <h2>{title}</h2>
      {fields.map((field) => (
        <label key={field.name}>
          {field.label}
          <input
            type={field.type}
            value={values[field.name] ?? ''}
            onChange={(event) => setValues({ ...values, [field.name]: event.target.value })}
            autoComplete={field.auto}
            required
          />
        </label>
      ))}
      {error && <p className="error">{error}</p>}
      {notice && <p className="notice">{notice}</p>}
      <button className={danger ? 'btn danger' : 'btn primary'} disabled={busy}>
        {button}
      </button>
    </form>
  )
}
