import { useCallback, useState } from 'react'
import { api, type CheckResult, type Job, type Press } from './api'
import { ApiError } from './session'

/** A press with no answer yet, who pressed, and what it was, in words, for the person who sends it again. */
export type Unsent = { stepId: string; press: Press | CheckResult; label: string; userId: string }

const key = (projectId: string) => `mes.unsent.${projectId}`

function stored(projectId: string): Unsent[] {
  try {
    const all: unknown = JSON.parse(localStorage.getItem(key(projectId)) ?? '[]')
    return Array.isArray(all) ? (all as Unsent[]) : []
  } catch {
    return []
  }
}

/** Whether the service decided: it carried the press out or refused it. Anything else leaves the press to be sent again. */
export function decided(error: unknown): boolean {
  return error instanceof ApiError && error.status >= 400 && error.status < 500 && ![401, 408, 429].includes(error.status)
}

/**
 * Sends presses and keeps each on this device from before it is sent until the service has decided, so a reload, a closed browser or
 * a sign-out does not lose it. Sent again it has the same number, and counts once.
 */
export function useUnsent(projectId: string) {
  const [waiting, setWaiting] = useState(() => stored(projectId))

  const send = useCallback(async (one: Unsent): Promise<Job> => {
    const without = (all: Unsent[]) => all.filter((other) => other.press.requestId !== one.press.requestId)
    // Read again each time: another tab may have changed it.
    const keep = (all: Unsent[]) => localStorage.setItem(key(projectId), JSON.stringify(all))
    if (!stored(projectId).some((other) => other.press.requestId === one.press.requestId)) keep([...stored(projectId), one])
    try {
      const job = await ('checkId' in one.press ? api.check(one.stepId, one.press) : api.press(one.stepId, one.press))
      keep(without(stored(projectId)))
      return job
    } catch (error) {
      if (decided(error)) keep(without(stored(projectId)))
      throw error
    } finally {
      setWaiting(stored(projectId))
    }
  }, [projectId])

  return { waiting, send }
}
