const UNREACHABLE = 'Cannot reach the dashboard server. Check that it is running, then try again.'

/**
 * Calls the Java server and returns its JSON answer. The login cookie is HttpOnly, so the browser sends it by
 * itself and this code never sees it. A failed call throws an Error whose message is safe to show the person.
 */
export async function send(method, path, body) {
  let response
  try {
    response = await fetch(path, {
      method,
      headers: body === undefined ? {} : { 'Content-Type': 'application/json' },
      body: body === undefined ? undefined : JSON.stringify(body),
    })
  } catch {
    // fetch only throws when no answer came back at all, for example when the dashboard program is not running.
    throw new Error(UNREACHABLE)
  }
  const data = await response.json().catch(() => ({}))
  if (!response.ok) {
    throw new Error(data.error || 'Something went wrong. Try again.')
  }
  return data
}

/** A POST to one of the /api/auth routes. */
export const post = (route, body = {}) => send('POST', `/api/auth/${route}`, body)

/** The logged-in user, or null when there is no valid session. */
export async function currentUser() {
  const response = await fetch('/api/auth/me')
  return response.ok ? response.json() : null
}
