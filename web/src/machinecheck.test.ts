import { expect, test } from 'vitest'
import type { MachineCheckAnswer, MachineCheckItem } from './api'
import { counting, EMPTY, mark, replyOf, within } from './machinecheck'

const oil: MachineCheckItem = { itemId: 'o', itemNo: 1, question: '유압', measured: true, unit: 'bar', lowerLimit: 4, upperLimit: null }
const guard: MachineCheckItem = { ...oil, itemId: 'g', question: '덮개', measured: false, unit: null, lowerLimit: null }
const answer: MachineCheckAnswer = {
  answerId: 'a', itemId: 'o', value: 3.5, passed: false, note: null, answeredBy: 'lee', answeredAt: '', replacesId: null, replaceReason: null, replaced: false, fix: null,
}

test('a question without an answer is not taken for a good one', () => {
  expect(replyOf(guard, EMPTY)).toBeNull()
  expect(replyOf(oil, EMPTY)).toBeNull()
  expect(replyOf(oil, { ...EMPTY, value: '많이' })).toBeNull()
  expect(replyOf(oil, { ...EMPTY, value: '-3.5', note: ' ' })).toEqual({ value: -3.5, passed: null, note: null })
  expect(replyOf(guard, { ...EMPTY, passed: false, note: '깨짐' })).toEqual({ value: null, passed: false, note: '깨짐' })
})

test('a limit itself is right', () => {
  expect(within(oil, 4)).toBe(true)
  expect(within(oil, 3.999)).toBe(false)
  expect(within(oil, 400)).toBe(true)
})

test('a corrected answer no longer counts, and the one in its place is starred', () => {
  const next = { ...answer, answerId: 'b', value: 4.5, passed: true, replacesId: 'a' }
  expect(counting({ sheetId: 's', day: '', listId: 'l', checkedBy: '', checkedAt: '', answers: [{ ...answer, replaced: true }, next] }).get('o')).toBe(next)
  expect(mark(next)).toBe('4.5*')
  expect(mark({ ...answer, value: null })).toBe('×')
})
