import { useCallback, useEffect, useState } from 'react'
import { api, type HelpCall, type HelpCalls, type HelpKind } from './api'
import { usePolled } from './hooks'

export const KIND: Record<HelpKind, string> = { material: '자재', maintenance: '정비', quality: '품질' }

/** Older than this, what was read no longer says who waits now. */
export const STALE_MS = 30_000

export type Help = {
  /** Null while it is not known who waits: before the first answer, and when the last one is too old or the next one did not come. */
  calls: HelpCalls | null
  /** When it was last known, on this screen's clock, once that is over. */
  lostSince: number | null
  /** Nothing was ever read, and the last try failed. */
  unknown: boolean
  reload: () => Promise<void>
}

/** Who waits for help, read every ten seconds. Without a connection old calls are not given out as current ones. */
export function useHelpCalls(projectId: string): Help {
  const read = useCallback(async () => {
    const calls = await api.helpCalls(projectId)
    return { calls, at: Date.now() }
  }, [projectId])
  const { data, error, reload } = usePolled(read, 10)
  const [now, setNow] = useState(() => Date.now())
  useEffect(() => {
    // A request that hangs gives no error, so the age is looked at as well.
    const look = () => setNow(Date.now())
    const timer = window.setInterval(look, 5_000)
    document.addEventListener('visibilitychange', look)
    return () => {
      window.clearInterval(timer)
      document.removeEventListener('visibilitychange', look)
    }
  }, [])
  const lost = data !== null && (error !== null || now - data.at > STALE_MS)
  return { calls: lost ? null : data?.calls ?? null, lostSince: lost ? data.at : null, unknown: data === null && error !== null, reload }
}

/** How long it has waited by the service's clock, in minutes. */
export function waited(call: Pick<HelpCall, 'calledAt'>, readAt: string): number {
  return Math.max(0, Math.floor((Date.parse(readAt) - Date.parse(call.calledAt)) / 60_000))
}

/** Since when, naming the day when it is not today's. */
export function since(call: Pick<HelpCall, 'calledAt' | 'day'>, today: string): string {
  const time = new Date(call.calledAt).toLocaleTimeString('ko-KR', { hour: '2-digit', minute: '2-digit', hourCycle: 'h23' })
  const days = Math.round((Date.parse(today) - Date.parse(call.day)) / 86_400_000)
  if (days <= 0) return `${time}부터`
  return days === 1 ? `어제 ${time}부터` : `${Number(call.day.slice(5, 7))}월 ${Number(call.day.slice(8))}일 ${time}부터`
}

/** The calls that were not there before, nobody having taken them yet. */
export function fresh(open: HelpCall[], known: ReadonlySet<string>): HelpCall[] {
  return open.filter((one) => one.state === 'waiting' && !known.has(one.callId))
}
