import { useEffect, useState } from 'react'
import { api, message } from '../services/api'

export default function useData(path, interval = 0, allowMissing = false) {
  const [result, setResult] = useState({})
  const [version, setVersion] = useState(0)
  useEffect(() => {
    if (!path) return
    const controller = new AbortController()
    const { signal } = controller
    let timer
    async function load() {
      try {
        const data = await api(path, { signal, allowMissing })
        if (!signal.aborted) setResult({ path, data })
      } catch (error) {
        if (!signal.aborted) setResult({ path, error: message(error) })
      }
      if (interval && !signal.aborted) timer = setTimeout(load, interval)
    }
    load()
    return () => {
      controller.abort()
      clearTimeout(timer)
    }
  }, [path, interval, allowMissing, version])
  return { ...(result.path === path ? result : {}), refresh: () => setVersion((v) => v + 1) }
}
