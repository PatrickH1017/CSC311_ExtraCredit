import { useEffect, useState } from 'react'
import { send } from '../api.js'

/** Change your email or password, or delete the account. Each change asks for the password again. */
export default function Profile({ user, favorites, onUnfavorite, onBack, onUserChange, onDeleted }) {
  return (
    <main className="auth profile">
      <header>
        <h1>Your profile</h1>
        <button className="link" onClick={onBack}>Back to the dashboard</button>
      </header>
      <p className="empty">
        {user.username} &middot; {user.email}
      </p>

      <section className="favorites-box">
        <h2>Favorite teams</h2>
        {favorites.length === 0 ? (
          <p className="empty">No favorites yet. Click a star on the scoreboard to follow a team.</p>
        ) : (
          <ul>
            {favorites.map((team) => (
              <li key={team}>
                {team}
                <button className="link" title="Remove" onClick={() => onUnfavorite(team)}>&times;</button>
              </li>
            ))}
          </ul>
        )}
      </section>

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

      <History />

      <ProfileForm
        title="Delete account"
        button="Delete my account"
        fields={[{ name: 'password', label: 'Your password', type: 'password', auto: 'current-password' }]}
        action={async (v) => {
          if (!window.confirm('Delete your account for good? This cannot be undone.')) {
            throw new Error('Not deleted.')
          }
          return send('POST', '/api/account/delete', v)
        }}
        onDone={onDeleted}
      />
    </main>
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
    <section className="panel">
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
function ProfileForm({ title, fields, button, action, onDone }) {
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
      <button className="primary" disabled={busy}>
        {button}
      </button>
    </form>
  )
}
