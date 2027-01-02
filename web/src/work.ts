import type { Check, Job, JobStep, MachineOrder, StepStatus } from './api'

export type Task = { job: Job; step: JobStep; previous: JobStep | null }

export const STATUS_LABEL: Record<StepStatus, string> = { ready: '대기', running: '하는 중', paused: '멈춤', done: '끝남' }

const ORDER: Record<StepStatus, number> = { running: 0, paused: 1, ready: 2, done: 3 }

/** The place a foreman gave each step on its machine, from 1. */
export function placesOf(orders: MachineOrder[]): Map<string, number> {
  return new Map(orders.flatMap((one) => one.steps.filter((step) => step.ordered).map((step, index) => [step.jobStepId, index + 1] as const)))
}

/** The step to start next on each machine that was put in order, by machine. */
export function nextOf(orders: MachineOrder[]): Map<string, MachineOrder['steps'][number]> {
  return new Map(orders.flatMap((one) => {
    const next = one.steps.find((step) => step.ordered && step.status === 'ready')
    return next ? [[one.equipmentId, next] as const] : []
  }))
}

/** The list with the one at {@code from} put at {@code to}. */
export function moved<T>(all: T[], from: number, to: number): T[] {
  const next = [...all]
  next.splice(to, 0, ...next.splice(from, 1))
  return next
}

/**
 * Every step of the jobs as one list: what runs first, then what is paused, then what waits, each by its place on its machine and then in
 * the order of the jobs.
 */
export function tasksOf(jobs: Job[], workCenter: string | null, places = new Map<string, number>()): Task[] {
  const place = (task: Task) => places.get(task.step.jobStepId) ?? Number.MAX_SAFE_INTEGER
  return jobs
    .flatMap((job) => job.steps.map((step, index): Task => ({ job, step, previous: job.steps[index - 1] ?? null })))
    .filter((task) => workCenter === null || task.step.workCenter === workCenter)
    .sort((a, b) => ORDER[a.step.status] - ORDER[b.step.status] || place(a) - place(b))
}

export function workCentersOf(jobs: Job[]): string[] {
  const names = jobs.flatMap((job) => job.steps.map((step) => step.workCenter)).filter((name) => name !== null)
  return [...new Set(names)].sort((a, b) => a.localeCompare(b, 'ko'))
}

/** What is still to make of the target, counting good ones only. */
export function remaining(task: Task): number {
  return Math.max(0, round(task.job.targetQuantity - task.step.goodQuantity))
}

/** 0.1 + 0.2 is 0.3 on the shop floor. Quantities have at most 6 decimals. */
export function round(value: number): number {
  return Math.round(value * 1e6) / 1e6
}

export function number(value: number): string {
  return value.toLocaleString('ko-KR', { maximumFractionDigits: 6 })
}

export function duration(seconds: number): string {
  const minutes = Math.floor(seconds / 60)
  return minutes < 60 ? `${minutes}분` : `${Math.floor(minutes / 60)}시간 ${minutes % 60}분`
}

/** A typed quantity: empty is 0, and anything that is not a plain number of 0 or more is null. */
export function parseQuantity(text: string): number | null {
  const plain = text.replaceAll(',', '').trim()
  if (plain === '') return 0
  return /^\d{1,12}(\.\d{0,6})?$/.test(plain) ? Number(plain) : null
}

/** A measured value: of either sign, or null when it is no plain number. */
export function parseMeasured(text: string): number | null {
  const plain = text.replaceAll(',', '').trim()
  return /^-?\d{1,12}(\.\d{0,6})?$/.test(plain) ? Number(plain) : null
}

/** The limits in words, such as "0.5 ~ 6 bar", or nothing when there are none. */
export function limitsOf({ lowerLimit: lower, upperLimit: upper, unit }: Check): string {
  const after = unit ? ` ${unit}` : ''
  if (lower !== null && upper !== null) return `${number(lower)} ~ ${number(upper)}${after}`
  if (lower !== null) return `${number(lower)}${after} 이상`
  return upper !== null ? `${number(upper)}${after} 이하` : ''
}

/** A key of the number pad added to what is typed. */
export function typeKey(text: string, key: string): string {
  if (key === '지움') return text.slice(0, -1)
  if (key === '.' && (text === '' || text.includes('.'))) return text === '' ? '0.' : text
  const next = text === '0' && key !== '.' ? key : text + key
  return parseQuantity(next) === null ? text : next
}

/** The instant at which clocks in the zone show the local time of a {@code datetime-local} field. */
export function instantIn(timeZone: string, local: string): string {
  const asUtc = Date.parse(`${local}:00Z`)
  const shown = (at: number) => Date.parse(`${new Date(at).toLocaleString('sv-SE', { timeZone }).replace(' ', 'T')}Z`)
  // The second step settles a time close to a clock change.
  const first = asUtc - (shown(asUtc) - asUtc)
  return new Date(asUtc - (shown(first) - first)).toISOString()
}

/** Today in the browser's own zone, as yyyy-mm-dd. */
export function today(offset = 0): string {
  const day = new Date()
  day.setDate(day.getDate() + offset)
  const two = (value: number) => String(value).padStart(2, '0')
  return `${day.getFullYear()}-${two(day.getMonth() + 1)}-${two(day.getDate())}`
}
