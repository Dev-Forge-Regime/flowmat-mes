import { describe, expect, it, test } from 'vitest'
import type { Job, JobStep, StepStatus } from './api'
import { duration, instantIn, limitsOf, moved, nextOf, parseMeasured, parseQuantity, placesOf, remaining, tasksOf, typeKey, workCentersOf } from './work'

const step = (stepNo: number, status: StepStatus, workCenter: string | null, goodQuantity = 0): JobStep => ({
  jobStepId: `s${stepNo}`, stepNo, stepName: `단계 ${stepNo}`, workCenter, equipmentId: null, equipmentName: null, workCondition: null, status,
  goodQuantity, defectQuantity: 0, workedSeconds: 0, standardMinutes: 1, lastUserId: null, checks: [],
})

const job = (jobNo: number, steps: JobStep[], targetQuantity = 10): Job => ({
  jobId: `j${jobNo}`, jobNo, itemId: 'i', itemCode: 'A', itemName: '가', unitCode: 'EA', targetQuantity, workDate: '2027-01-01',
  note: null, status: 'open', late: false, steps,
})

describe('tasks', () => {
  const jobs = [job(1, [step(1, 'done', '2라인'), step(2, 'ready', '1라인')]), job(2, [step(1, 'running', '1라인'), step(2, 'paused', null)])]

  it('puts what runs first and keeps the order of the jobs', () => {
    expect(tasksOf(jobs, null).map((one) => `${one.job.jobNo}-${one.step.stepNo}`)).toEqual(['2-1', '2-2', '1-2', '1-1'])
  })

  it('knows the step before', () => {
    expect(tasksOf(jobs, null).map((one) => one.previous?.stepNo ?? null)).toEqual([null, 1, 1, null])
  })

  it('keeps one work center', () => {
    expect(tasksOf(jobs, '1라인')).toHaveLength(2)
    expect(workCentersOf(jobs)).toEqual(['1라인', '2라인'])
  })

  it('counts what is left without float noise and never below 0', () => {
    const left = (good: number, target: number) => remaining(tasksOf([job(1, [step(1, 'running', null, good)], target)], null)[0]!)
    expect(left(0.1, 0.3)).toBe(0.2)
    expect(left(12, 10)).toBe(0)
  })
})

describe('checks', () => {
  const check = (lowerLimit: number | null, upperLimit: number | null, unit: string | null = 'bar') => limitsOf({ checkName: '압력', measured: true, unit, lowerLimit, upperLimit, required: true })

  it('says the limits', () => {
    expect([check(-0.5, 6), check(0, null), check(null, 6, null), check(null, null)]).toEqual(['-0.5 ~ 6 bar', '0 bar 이상', '6 이하', ''])
  })

  it('reads measured values of either sign', () => {
    expect(['-1.5', '1,200', '', '-', '1e3'].map(parseMeasured)).toEqual([-1.5, 1200, null, null, null])
  })
})

describe('typed quantities', () => {
  it('reads plain numbers only', () => {
    expect(['', '1,200', '2.5', '-1', '1e3', 'a', '1.1234567'].map(parseQuantity)).toEqual([0, 1200, 2.5, null, null, null, null])
  })

  it('follows the number pad', () => {
    expect(['1', '0', '.', '.', '5', '지움'].reduce(typeKey, '')).toBe('10.')
    expect(typeKey('0', '7')).toBe('7')
    expect(typeKey('', '.')).toBe('0.')
    expect(typeKey('1.123456', '7')).toBe('1.123456')
  })
})

it('reads a typed time by the clock of the project, whatever zone the browser is in', () => {
  expect(instantIn('Asia/Seoul', '2027-02-01T09:00')).toBe('2027-02-01T00:00:00.000Z')
  expect(instantIn('America/New_York', '2027-07-01T09:00')).toBe('2027-07-01T13:00:00.000Z')
  expect(instantIn('America/New_York', '2027-03-14T09:00')).toBe('2027-03-14T13:00:00.000Z')
})

it('shows time in minutes and hours', () => {
  expect([59, 60, 3661].map(duration)).toEqual(['0분', '1분', '1시간 1분'])
})

test('the order of a machine puts what waits in its place, and names the next one', () => {
  const step = (jobStepId: string, status: 'ready' | 'running', ordered = true) =>
    ({ jobStepId, jobNo: 1, itemName: '', stepName: '', status, workDate: '', targetQuantity: 1, unitCode: '', ordered, skips: false })
  const order = (equipmentId: string, ...steps: ReturnType<typeof step>[]) => ({ equipmentId, equipmentName: '', version: 1, changedBy: null, changedAt: null, steps })
  const orders = [order('m', step('c', 'running'), step('b', 'ready'), step('a', 'ready'), step('d', 'ready', false)), order('n', step('e', 'ready', false))]
  expect([...placesOf(orders)]).toEqual([['c', 1], ['b', 2], ['a', 3]])
  expect(nextOf(orders).get('m')?.jobStepId).toBe('b')
  expect(nextOf(orders).has('n')).toBe(false)
  expect(moved(['a', 'b', 'c'], 2, 0)).toEqual(['c', 'a', 'b'])
  expect(moved(['a', 'b', 'c'], 0, 1)).toEqual(['b', 'a', 'c'])
})
