import { inKorean } from './messages'
import { useCallback, useEffect, useRef, useState } from 'react'

export function messageOf(error: unknown): string {
  return error instanceof Error ? inKorean(error.message) : '알 수 없는 문제가 생겼습니다.'
}

/**
 * Reads now, again every {@code seconds}, and when the page comes back into view. What was read last stays while a read fails, and
 * {@code error} says so. An answer that a later read or change has overtaken is dropped.
 */
export function usePolled<T>(read: () => Promise<T>, seconds: number) {
  const [data, setData] = useState<T | null>(null)
  const [error, setError] = useState<string | null>(null)
  const turn = useRef(0)

  const reload = useCallback(async () => {
    const mine = ++turn.current
    try {
      const next = await read()
      if (mine === turn.current) {
        setData(next)
        setError(null)
      }
    } catch (problem) {
      if (mine === turn.current) setError(messageOf(problem))
    }
  }, [read])

  useEffect(() => {
    const turns = turn
    void Promise.resolve().then(reload)
    const visible = () => {
      if (document.visibilityState === 'visible') void reload()
    }
    const timer = window.setInterval(visible, seconds * 1000)
    document.addEventListener('visibilitychange', visible)
    return () => {
      turns.current++
      window.clearInterval(timer)
      document.removeEventListener('visibilitychange', visible)
    }
  }, [reload, seconds])

  /** Changes what is shown to what a command answered, ahead of the next read. */
  const change = useCallback((next: (now: T | null) => T | null) => {
    turn.current++
    setData(next)
  }, [])

  return { data, error, reload, change }
}

/** A value kept on this device, such as the work center a terminal stands at. */
export function useStored(key: string, initial: string): [string, (value: string) => void] {
  const [value, setValue] = useState(() => localStorage.getItem(key) ?? initial)
  const store = useCallback((next: string) => {
    localStorage.setItem(key, next)
    setValue(next)
  }, [key])
  return [value, store]
}
