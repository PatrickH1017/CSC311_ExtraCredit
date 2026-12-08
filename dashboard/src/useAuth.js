import { useCallback, useEffect, useState } from 'react'
import { currentUser, post } from './api.js'

/**
 * A custom hook for the login state. user is undefined while the first check runs, null when nobody is
 * logged in, and { username, email } when someone is.
 */
export function useAuth() {
  const [user, setUser] = useState(undefined)

  useEffect(() => {
    currentUser().then(setUser).catch(() => setUser(null))
  }, [])

  const login = useCallback(async (username, password) => setUser(await post('login', { username, password })), [])
  const register = useCallback(
    async (username, email, password) => setUser(await post('register', { username, email, password })),
    [],
  )
  const logout = useCallback(async () => {
    await post('logout').catch(() => {})
    setUser(null)
  }, [])

  return { user, setUser, login, register, logout }
}
