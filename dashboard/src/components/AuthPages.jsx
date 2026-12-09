import { useEffect, useState } from 'react'
import { post } from '../api.js'

// The reset email links to /#/reset?token=..., so the token is read from the address bar.
function tokenFromAddress() {
  const match = window.location.hash.match(/^#\/reset\?token=(.+)$/)
  return match ? match[1] : null
}

const TITLES = {
  login: 'Log in',
  register: 'Create an account',
  forgotUsername: 'Forgot your username?',
  forgotPassword: 'Forgot your password?',
  reset: 'Choose a new password',
}

/** One small form that switches between login, sign-up and the two recovery flows. */
export default function AuthPages({ login, register }) {
  const [page, setPage] = useState(tokenFromAddress() ? 'reset' : 'login')
  const [fields, setFields] = useState({ username: '', email: '', password: '' })
  const [error, setError] = useState('')
  const [notice, setNotice] = useState('')
  const [busy, setBusy] = useState(false)

  // A reset link opened while this page is already showing only changes the part after "#", which does
  // not reload the page, so listen for that change.
  useEffect(() => {
    const onHashChange = () => {
      if (tokenFromAddress()) {
        setPage('reset')
        setError('')
        setNotice('')
      }
    }
    window.addEventListener('hashchange', onHashChange)
    return () => window.removeEventListener('hashchange', onHashChange)
  }, [])

  const go = (next) => {
    setPage(next)
    setError('')
    setNotice('')
  }
  const set = (name) => (event) => setFields({ ...fields, [name]: event.target.value })

  async function submit(event) {
    event.preventDefault()
    setError('')
    setNotice('')
    setBusy(true)
    try {
      if (page === 'login') {
        await login(fields.username, fields.password)
      } else if (page === 'register') {
        await register(fields.username, fields.email, fields.password)
      } else if (page === 'forgotUsername') {
        setNotice((await post('forgot-username', { email: fields.email })).message)
      } else if (page === 'forgotPassword') {
        setNotice((await post('forgot-password', { email: fields.email })).message)
      } else {
        const result = await post('reset-password', { token: tokenFromAddress(), password: fields.password })
        window.history.replaceState(null, '', window.location.pathname)
        setPage('login')
        setNotice(result.message)
        setFields({ ...fields, password: '' })
      }
    } catch (e) {
      setError(e.message)
    } finally {
      setBusy(false)
    }
  }

  const needs = {
    username: page === 'login' || page === 'register',
    email: page === 'register' || page === 'forgotUsername' || page === 'forgotPassword',
    password: page === 'login' || page === 'register' || page === 'reset',
  }

  return (
    <main className="auth">
      <h1>
        <b>UTD</b>Sports <span className="tagline">Up To Date Sports</span>
      </h1>
      <div className="panel">
        <h2>{TITLES[page]}</h2>
        <form onSubmit={submit}>
          {needs.username && (
            <label>
              Username
              <input value={fields.username} onChange={set('username')} autoComplete="username" required />
            </label>
          )}
          {needs.email && (
            <label>
              Email
              <input type="email" value={fields.email} onChange={set('email')} autoComplete="email" required />
            </label>
          )}
          {needs.password && (
            <label>
              {page === 'reset' ? 'New password' : 'Password'}
              <input
                type="password"
                value={fields.password}
                onChange={set('password')}
                autoComplete={page === 'login' ? 'current-password' : 'new-password'}
                required
              />
            </label>
          )}
          {error && <p className="error">{error}</p>}
          {notice && <p className="notice">{notice}</p>}
          <button className="primary" disabled={busy}>
            {page === 'login' && 'Log in'}
            {page === 'register' && 'Sign up'}
            {(page === 'forgotUsername' || page === 'forgotPassword') && 'Send email'}
            {page === 'reset' && 'Change password'}
          </button>
        </form>
        <div className="links">
          {page !== 'login' && <button className="link" onClick={() => go('login')}>Back to log in</button>}
          {page === 'login' && <button className="link" onClick={() => go('register')}>Create an account</button>}
          {page === 'login' && <button className="link" onClick={() => go('forgotPassword')}>Forgot password</button>}
          {page === 'login' && <button className="link" onClick={() => go('forgotUsername')}>Forgot username</button>}
        </div>
      </div>
    </main>
  )
}
