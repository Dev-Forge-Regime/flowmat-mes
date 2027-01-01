import { useCallback, useState } from 'react'
import { api, type Attendance, type ClockIn } from './api'
import { decided } from './unsent'

function stored(key: string): ClockIn | null {
  try {
    const one = JSON.parse(localStorage.getItem(key) ?? 'null') as ClockIn | null
    return one && typeof one.requestId === 'string' && typeof one.clockIn === 'string' ? one : null
  } catch {
    return null
  }
}

/**
 * A clock-in without an answer, kept on this device for the person who pressed and the one it is for. It goes again, with the same
 * number and time, only when someone says so: a later press must never take the time of an earlier one, since pay follows it.
 */
export function useClockIn(projectId: string, actorId: string, userId: string) {
  const key = `mes.clockIn.${projectId}.${actorId}.${userId}`
  const [waiting, setWaiting] = useState(() => stored(key))

  const discard = useCallback(() => {
    localStorage.removeItem(key)
    setWaiting(null)
  }, [key])

  const send = useCallback(async (one: ClockIn): Promise<Attendance> => {
    localStorage.setItem(key, JSON.stringify(one))
    try {
      const next = await api.clockIn(projectId, userId, one)
      discard()
      return next
    } catch (error) {
      if (decided(error)) discard()
      else setWaiting(one)
      throw error
    }
  }, [projectId, userId, key, discard])

  /** Forgets it once it is seen in what was read: it had arrived, and only the answer was lost. */
  const settle = useCallback((attendance: Attendance) => {
    const one = stored(key)
    if (one && arrived(one, attendance)) discard()
  }, [key, discard])

  return { waiting, send, discard, settle }
}

function arrived(one: ClockIn, attendance: Attendance): boolean {
  return [attendance.open, ...attendance.lines].some((line) => line !== null && Date.parse(line.clockIn) === Date.parse(one.clockIn))
}
