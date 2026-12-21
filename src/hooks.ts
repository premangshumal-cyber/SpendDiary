import { useState, useEffect } from 'react'
import { localDate } from './ledger'

export function useToday() {
  const [today, setToday] = useState(() => localDate())
  useEffect(() => {
    let timer: number
    function refresh() {
      clearTimeout(timer)
      const now = new Date()
      setToday(localDate(now))
      const midnight = new Date(now)
      midnight.setHours(24, 0, 0, 0)
      timer = window.setTimeout(refresh, Math.min(60000, midnight.getTime() - now.getTime() + 20))
    }
    refresh()
    document.addEventListener('visibilitychange', refresh)
    window.addEventListener('pageshow', refresh)
    return () => {
      clearTimeout(timer)
      document.removeEventListener('visibilitychange', refresh)
      window.removeEventListener('pageshow', refresh)
    }
  }, [])
  return today
}
