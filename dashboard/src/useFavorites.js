import { useCallback, useEffect, useState } from 'react'
import { send } from './api.js'

/** The teams this person follows, kept on the server so they follow the account to any browser. */
export function useFavorites() {
  const [favorites, setFavorites] = useState([])

  useEffect(() => {
    send('GET', '/api/favorites')
      .then((data) => setFavorites(data.teams))
      .catch(() => {}) // the dashboard still works without stars
  }, [])

  const toggle = useCallback(
    async (team) => {
      const following = favorites.includes(team)
      // Show the change at once, then let the server's list replace it. If the call fails, put things back.
      setFavorites(following ? favorites.filter((t) => t !== team) : [...favorites, team].sort())
      try {
        const data = await send(following ? 'DELETE' : 'PUT', `/api/favorites/${team}`)
        setFavorites(data.teams)
      } catch {
        setFavorites(favorites)
      }
    },
    [favorites],
  )

  return { favorites, toggle }
}
