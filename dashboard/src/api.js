/**
 * Calls the Java server's account routes. The login cookie is HttpOnly, so the browser sends it by itself
 * and this code never sees it. A failed call throws an Error whose message is safe to show the person.
 */
export async function post(route, body = {}) {
  let response
  try {
    response = await fetch(`/api/auth/${route}`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify(body),
    })
  } catch {
    // fetch only throws when no answer came back at all, for example when the dashboard program is not running.
    throw new Error('Cannot reach the dashboard server. Check that it is running, then try again.')
  }
  const data = await response.json().catch(() => ({}))
  if (!response.ok) {
    throw new Error(data.error || 'Something went wrong. Try again.')
  }
  return data
}

/** The logged-in user, or null when there is no valid session. */
export async function currentUser() {
  const response = await fetch('/api/auth/me')
  return response.ok ? response.json() : null
}
