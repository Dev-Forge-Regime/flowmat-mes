import type { MachineCheckAnswer, MachineCheckItem, MachineCheckReply, MachineCheckSheet } from './api'
import { number, parseMeasured } from './work'

/** What is filled in for one question, before it is sent. */
export type Draft = { passed: boolean | null; value: string; note: string }

export const EMPTY: Draft = { passed: null, value: '', note: '' }

/** Whether a measured value is within the limits; a limit itself is. */
export function within({ lowerLimit, upperLimit }: Pick<MachineCheckItem, 'lowerLimit' | 'upperLimit'>, value: number): boolean {
  return (lowerLimit === null || value >= lowerLimit) && (upperLimit === null || value <= upperLimit)
}

/** What the draft says, or null while it says nothing yet. */
export function replyOf(item: MachineCheckItem, draft: Draft): MachineCheckReply | null {
  const note = draft.note.trim() || null
  if (!item.measured) return draft.passed === null ? null : { value: null, passed: draft.passed, note }
  const value = parseMeasured(draft.value)
  return value === null ? null : { value, passed: null, note }
}

/** The answers that count: those nobody corrected, by question. */
export function counting(sheet: MachineCheckSheet): Map<string, MachineCheckAnswer> {
  return new Map(sheet.answers.filter((one) => !one.replaced).map((one) => [one.itemId, one]))
}

/** An answer in a cell of the month: a number or a mark, with a star when it was corrected. */
export function mark(answer: MachineCheckAnswer): string {
  return `${answer.value !== null ? number(answer.value) : answer.passed ? '○' : '×'}${answer.replacesId ? '*' : ''}`
}
