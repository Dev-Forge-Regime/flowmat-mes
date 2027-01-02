import { expect, it } from 'vitest'
import { inKorean } from './messages'

it('leaves Korean alone, translates what it knows and keeps the original of the rest', () => {
  expect(inKorean('이미 끝난 단계입니다.')).toBe('이미 끝난 단계입니다.')
  expect(inKorean('Equipment code already exists in this project.')).toBe('같은 설비 코드가 이미 있습니다.')
  expect(inKorean('Something new.')).toContain('Something new.')
})
