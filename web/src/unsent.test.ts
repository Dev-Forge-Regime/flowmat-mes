import { expect, it } from 'vitest'
import { ApiError } from './session'
import { decided } from './unsent'

it('keeps a press unless the service decided', () => {
  expect([400, 403, 404, 409].map((status) => decided(new ApiError(status, '')))).toEqual([true, true, true, true])
  expect([0, 401, 408, 429, 500, 502].map((status) => decided(new ApiError(status, '')))).toEqual([false, false, false, false, false, false])
  expect(decided(new TypeError())).toBe(false)
})
