import { expect, test } from 'vitest'
import type { MachineFigures } from './api'
import { daysOf, lossName, notes, percent } from './machineday'

const figures: MachineFigures = {
  plannedMinutes: 480, maintenanceMinutes: 0, runMinutes: 300, outsideMinutes: 0, unconfirmedMinutes: 0, clockRunMinutes: 0, datesWithoutShifts: 0,
  standing: [], made: [], workedMinutes: 300, standardMinutes: null, availability: 0.625, performance: null, quality: null, oee: null, missing: [], leftOn: [],
}

test('weeks begin on Monday, and months and years are crossed', () => {
  // A Friday, a Sunday and a Monday.
  expect(daysOf('week', '2027-01-01')).toEqual(['2026-12-28', '2027-01-01'])
  expect(daysOf('week', '2027-01-03')).toEqual(['2026-12-28', '2027-01-03'])
  expect(daysOf('week', '2027-01-04')).toEqual(['2027-01-04', '2027-01-04'])
  expect(daysOf('last-week', '2027-01-04')).toEqual(['2026-12-28', '2027-01-03'])
  expect(daysOf('yesterday', '2027-01-01')).toEqual(['2026-12-31', '2026-12-31'])
  expect(daysOf('last-month', '2027-03-31')).toEqual(['2027-02-01', '2027-02-28'])
  expect(daysOf('2026-05-04', '2027-01-01')).toEqual(['2026-05-04', '2026-05-04'])
})

test('what is not known is a dash and never a number', () => {
  expect(percent(null)).toBe('—')
  expect(percent(0)).toBe('0%')
  expect(percent(1.5)).toBe('150%')
  expect(lossName('stop', null)).toBe('설비 정지: 사유 없음')
})

test('the notes name what to enter', () => {
  expect(notes(figures)).toEqual([])
  expect(notes({ ...figures, missing: [{ kind: 'no_standard', steps: ['3번 절단'] }] })[0]).toContain('3번 절단. 공정 순서에서')
  const silent = notes({ ...figures, missing: [{ kind: 'nothing_made', steps: [] }, { kind: 'no_quantity', steps: ['1', '2', '3', '4', '5', '6'] }] })
  expect(silent).toHaveLength(1)
  expect(silent[0]).toContain('5 외 1개')
  expect(notes({ ...figures, leftOn: ['4번 조립'] })[0]).toContain('4번 조립')
  expect(notes({ ...figures, performance: 1.2, datesWithoutShifts: 2 })).toHaveLength(2)
})
