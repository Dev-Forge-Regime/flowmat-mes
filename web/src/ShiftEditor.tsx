import { useState } from 'react'
import type { Shift } from './api'

export const DAYS = ['월', '화', '수', '목', '금', '토', '일']

/** As the clock of the zone shows it: the project's where it is known, the browser's otherwise. */
export const when = (instant: string, timeZone?: string) => new Date(instant).toLocaleString('ko-KR', { timeZone, month: 'numeric', day: 'numeric', hour: '2-digit', minute: '2-digit', hourCycle: 'h23' })

/** Weekly shifts, changed here and saved together. Give it a new key to drop what was typed. */
export function ShiftEditor({ shifts: saved, onSave }: { shifts: Shift[]; onSave: (shifts: Shift[]) => void }) {
  const [shifts, setShifts] = useState(() => saved.map(({ shiftStart, shiftEnd, workDays }) => ({ key: crypto.randomUUID(), shiftStart, shiftEnd, workDays })))
  const change = (key: string, next: Partial<Shift>) => setShifts((all) => all.map((one) => (one.key === key ? { ...one, ...next } : one)))

  return (
    <>
      {shifts.map((shift, index) => (
        <fieldset key={shift.key} className="row">
          <legend className="hidden">교대 {index + 1}</legend>
          <label className="inline">시작<input type="time" value={shift.shiftStart} required onChange={(event) => change(shift.key, { shiftStart: event.target.value })} /></label>
          <label className="inline">끝<input type="time" value={shift.shiftEnd} required onChange={(event) => change(shift.key, { shiftEnd: event.target.value })} /></label>
          <div className="chips days" role="group" aria-label="일하는 요일">
            {DAYS.map((day, number0) => {
              const on = shift.workDays.includes(number0 + 1)
              return <button key={day} type="button" aria-pressed={on} onClick={() => change(shift.key, { workDays: on ? shift.workDays.filter((one) => one !== number0 + 1) : [...shift.workDays, number0 + 1].sort() })}>{day}</button>
            })}
          </div>
          <button type="button" aria-label={`교대 ${index + 1} 빼기`} onClick={() => setShifts((all) => all.filter((one) => one.key !== shift.key))}>빼기</button>
        </fieldset>
      ))}
      <div className="row">
        <button type="button" onClick={() => setShifts((all) => [...all, { key: crypto.randomUUID(), shiftStart: '09:00', shiftEnd: '18:00', workDays: [1, 2, 3, 4, 5] }])}>교대 더하기</button>
        <button type="button" className="primary" onClick={() => onSave(shifts.map(({ shiftStart, shiftEnd, workDays }) => ({ shiftStart, shiftEnd, workDays })))}>교대 저장</button>
      </div>
    </>
  )
}
