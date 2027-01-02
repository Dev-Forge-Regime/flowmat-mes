import { expect, test } from 'vitest'
import type { HelpCall } from './api'
import { fresh, since, waited } from './helpcalls'

const call = (callId: string, state: HelpCall['state'] = 'waiting', day = '2027-01-04'): HelpCall => ({
  callId, kind: 'material', state, equipmentId: 'm', place: 'Press', jobNo: null, itemName: null, stepName: null, note: null, calledBy: 'lee',
  calledAt: `${day}T01:05:00Z`, day, takenBy: null,
})

test('a call from another day says so', () => {
  expect(since(call('a'), '2027-01-04')).toMatch(/^\d\d:\d\d부터$/)
  expect(since(call('a', 'waiting', '2026-12-31'), '2027-01-01')).toMatch(/^어제 /)
  expect(since(call('a', 'waiting', '2026-12-31'), '2027-01-04')).toMatch(/^12월 31일 /)
})

test('the wait follows the clock of the service, not of the screen', () => {
  expect(waited(call('a'), '2027-01-04T01:15:59Z')).toBe(10)
  expect(waited(call('a'), '2027-01-04T01:00:00Z')).toBe(0)
})

test('only a call nobody has seen or taken is new', () => {
  expect(fresh([call('a'), call('b'), call('c', 'taken')], new Set(['a'])).map((one) => one.callId)).toEqual(['b'])
})
