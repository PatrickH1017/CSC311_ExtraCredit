import { useEffect, useState } from 'react'

const EMPTY = {
  feed: { games: [], plays: [], alerts: [] },
  cluster: { reachable: false, brokers: 0, partitions: [], groups: [] },
}

/**
 * A custom hook: subscribes to the Java server's event stream and returns the latest picture.
 * EventSource is built into the browser and reconnects by itself if the server restarts.
 */
export function useLiveData() {
  const [data, setData] = useState(EMPTY)
  const [connected, setConnected] = useState(false)

  useEffect(() => {
    const source = new EventSource('/events')
    source.onopen = () => setConnected(true)
    source.onerror = () => setConnected(false)
    source.onmessage = (event) => {
      setConnected(true)
      setData(JSON.parse(event.data))
    }
    // Runs when the component goes away, so connections do not pile up.
    return () => source.close()
  }, [])

  return { ...data, connected }
}
