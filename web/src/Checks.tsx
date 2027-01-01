import { useState, type FormEvent } from 'react'
import type { CheckResult, StepCheck } from './api'
import { Dialog } from './Dialog'
import { limitsOf, number, parseMeasured } from './work'

/** The value and the note of a result, to follow the check's name. */
export function resultOf(check: StepCheck): string {
  return `${check.value !== null ? ` ${number(check.value)}${check.unit ? ` ${check.unit}` : ''}` : ''}${check.note ? ` (${check.note})` : ''}`
}

/** What to look at on a step. Looking again replaces what was found before; all of it stays on record. */
export function Checks({ checks, open, held, onResult }: {
  checks: StepCheck[]; open: boolean; held: boolean; onResult: (check: StepCheck, result: Omit<CheckResult, 'requestId' | 'checkId'>) => void
}) {
  const [asking, setAsking] = useState<StepCheck | null>(null)

  return (
    <section className="stack" aria-label="확인할 것">
      <h3>확인할 것</h3>
      <ul className="stack">
        {checks.map((one) => (
          <li key={one.checkId} className="head">
            <span>
              <strong>{one.checkName}</strong> {limitsOf(one) && <span className="muted">{limitsOf(one)}</span>} {!one.required && <span className="muted">(선택)</span>}
              {one.passed !== null && <> <span className={`badge ${one.passed ? 'done' : 'late'}`}>{one.passed ? '맞음' : '이상'}</span>{resultOf(one)}</>}
            </span>
            {open && (
              <span className="row">
                {!one.measured && <button aria-label={`${one.checkName} 맞음`} disabled={held} onClick={() => onResult(one, { value: null, passed: true, note: null })}>맞음</button>}
                <button aria-label={`${one.checkName} ${one.measured ? '값 적기' : '이상 있음'}`} disabled={held} onClick={() => setAsking(one)}>{one.measured ? '값 적기' : '이상 있음'}</button>
              </span>
            )}
          </li>
        ))}
      </ul>
      {asking && <ResultDialog check={asking} onClose={() => setAsking(null)} onResult={(result) => { setAsking(null); onResult(asking, result) }} />}
    </section>
  )
}

function ResultDialog({ check, onClose, onResult }: { check: StepCheck; onClose: () => void; onResult: (result: Omit<CheckResult, 'requestId' | 'checkId'>) => void }) {
  const [error, setError] = useState<string | null>(null)
  const [wrong, setWrong] = useState(!check.measured)
  const limits = limitsOf(check)

  function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    const form = new FormData(event.currentTarget)
    const value = check.measured ? parseMeasured(String(form.get('value'))) : null
    if (check.measured && value === null) return setError('잰 값을 숫자로 적으세요.')
    onResult({ value, passed: limits ? null : !wrong, note: String(form.get('note')).trim() || null })
  }

  return (
    <Dialog title={check.checkName} onClose={onClose}>
      <form className="stack" onSubmit={submit}>
        {limits && <p>한계 {limits}. 벗어난 값도 그대로 적으세요. 반장 화면에 나옵니다.</p>}
        {check.measured && <label>잰 값{check.unit && ` (${check.unit})`}<input name="value" inputMode={(check.lowerLimit ?? -1) < 0 ? 'text' : 'decimal'} required autoFocus /></label>}
        {check.measured && !limits && <label className="check"><input type="checkbox" checked={wrong} onChange={(event) => setWrong(event.target.checked)} /> 이상 있음</label>}
        <label>메모<input name="note" maxLength={500} autoFocus={!check.measured} /></label>
        {error && <p role="alert" className="error">{error}</p>}
        <div className="row"><button type="button" className="big" onClick={onClose}>닫기</button><button className="primary big">적기</button></div>
      </form>
    </Dialog>
  )
}
