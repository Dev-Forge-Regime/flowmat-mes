import { useCallback, useState, type FormEvent } from 'react'
import { api, type MachineCheckAnswer, type MachineCheckItem, type MachineChecks, type MachineCheckSheet, type MachineCheckState, type MachineToCheck, type WrongCheck } from './api'
import { Dialog } from './Dialog'
import { FormDialog, textOf } from './FormDialog'
import { messageOf, usePolled } from './hooks'
import { counting, EMPTY, mark, replyOf, within, type Draft } from './machinecheck'
import { useNames } from './names'
import { limitsOf, number, parseMeasured } from './work'

const STATE: Record<MachineCheckState, [string, string]> = {
  done: ['점검함', 'done'], waiting: ['아직 안 함', 'paused'], missed: ['안 함', 'late'], off: ['쉬는 날', 'ready'], none: ['목록 없음', 'ready'], future: ['', 'ready'],
}
const date = (day: string) => new Date(`${day}T00:00:00`).toLocaleDateString('ko-KR', { month: 'numeric', day: 'numeric', weekday: 'short' })
const limits = (item: Pick<MachineCheckItem, 'lowerLimit' | 'upperLimit' | 'unit'>) => limitsOf({ checkName: '', measured: true, required: true, ...item })
const valueOf = (value: number | null, unit: string | null) => (value === null ? '' : ` ${number(value)}${unit ? ` ${unit}` : ''}`)

const said = (one?: MachineCheckAnswer) => (!one ? '' : one.value !== null ? number(one.value) : one.passed ? '괜찮음' : '이상')

/** Each machine's check before work, the list it is asked by, and its month on one page. */
export function MachineCheckPage({ projectId }: { projectId: string }) {
  const read = useCallback(() => api.machineChecks(projectId), [projectId])
  const { data, error, reload } = usePolled(read, 30)
  const { name } = useNames(projectId)
  const [checking, setChecking] = useState<{ machine: MachineToCheck; day: string } | null>(null)
  const [editing, setEditing] = useState<MachineToCheck | null>(null)
  const [month, setMonth] = useState<MachineToCheck | null>(null)

  if (month) return <Month machine={month} name={name} onBack={() => setMonth(null)} />
  if (!data) return error ? <p role="alert" className="error">{error}</p> : <p className="empty">점검을 읽는 중…</p>
  const order: MachineCheckState[] = ['waiting', 'done', 'off', 'none']
  const machines = [...data.machines].sort((a, b) => order.indexOf(a.state) - order.indexOf(b.state))
  const count = (state: MachineCheckState) => data.machines.filter((one) => one.state === state).length
  return (
    <div className="page">
      <h1>설비 점검 <span className="muted">{date(data.day)}</span></h1>
      {error && <p role="alert" className="error">{error} 마지막으로 읽은 내용입니다.</p>}
      {data.machines.length === 0 && <p className="empty">쓰는 설비가 없습니다. 설비 화면에서 먼저 더하세요.</p>}
      {count('waiting') + count('done') > 0 && <p>오늘 {count('waiting') + count('done')}대 가운데 <strong>{count('done')}대</strong>를 점검했습니다.</p>}
      <WrongChecks projectId={projectId} checks={data} onChanged={() => void reload()} />
      <ul className="jobs">
        {machines.map((one) => (
          <li key={one.equipmentId} className="panel stack" aria-label={one.equipmentName}>
            <div className="head">
              <h2>{one.equipmentName} <span className={`badge ${STATE[one.state][1]}`}>{STATE[one.state][0]}</span></h2>
              <div className="row">
                <button onClick={() => setEditing(one)}>점검 목록</button>
                <button onClick={() => setMonth(one)}>한 달 보기</button>
              </div>
            </div>
            {one.missed.length > 0 && <p>지난 7일에 안 한 날: {one.missed.map(date).join(', ')}. 나중에 채울 수 없습니다.</p>}
            {one.latest && one.latest.listId !== one.list?.listId && <p className="muted">고친 목록은 {date(one.latest.effectiveFrom)}부터 씁니다.</p>}
            {!one.list?.items.length && <p className="muted">점검할 것이 없습니다. 점검 목록을 만들면 그날부터 나옵니다.</p>}
            {one.sheet && one.list && <Done sheet={one.sheet} items={one.list.items} name={name} onChanged={() => void reload()} />}
            {!one.sheet && !!one.list?.items.length && (
              <button className={one.state === 'waiting' ? 'primary big' : ''} aria-label={`${one.equipmentName} 점검하기`} onClick={() => setChecking({ machine: one, day: data.day })}>점검하기</button>
            )}
          </li>
        ))}
      </ul>
      {checking && <Check {...checking} onClose={() => { setChecking(null); void reload() }} />}
      {editing && <EditList machine={editing} onClose={() => { setEditing(null); void reload() }} />}
    </div>
  )
}

/** What the checks found wrong, until someone writes what was done. Also on the foreman's board. */
export function WrongChecks({ projectId, checks, onChanged }: { projectId: string; checks: MachineChecks; onChanged: () => void }) {
  const { name } = useNames(projectId)
  const [fixing, setFixing] = useState<WrongCheck | null>(null)
  if (checks.wrong.length === 0) return null
  return (
    <section className="panel stack" aria-label="점검에서 나온 이상">
      <h2>점검에서 나온 이상 <span className="badge late">{checks.wrong.length}</span></h2>
      <ul className="stack">
        {checks.wrong.map((one) => (
          <li key={one.answerId} className="head">
            <span>
              <strong>{one.equipmentName}</strong> {one.question}{valueOf(one.value, one.unit)}{limits(one) && <span className="muted"> ({limits(one)})</span>}{one.note && ` · ${one.note}`}
              <span className="muted"> · {date(one.day)} {name(one.answeredBy)}</span>
            </span>
            <button aria-label={`${one.equipmentName} ${one.question} 한 일 적기`} onClick={() => setFixing(one)}>한 일 적기</button>
          </li>
        ))}
      </ul>
      {fixing && (
        <FormDialog title={`${fixing.equipmentName} ${fixing.question}`} action="적기" onClose={() => { setFixing(null); onChanged() }} onSend={(form) => api.fixMachineCheck(fixing.answerId, textOf(form, 'done') ?? '')}>
          <p>적으면 현황에서 사라지고, 점검표에 남습니다.</p>
          <label>무엇을 했나요?<input name="done" maxLength={500} required autoFocus /></label>
        </FormDialog>
      )}
    </section>
  )
}

/** Every question with large buttons. All of it goes at once, and nothing is taken for good before it is answered. */
function Check({ machine, day, onClose }: { machine: MachineToCheck; day: string; onClose: () => void }) {
  const list = machine.list!
  const [drafts, setDrafts] = useState<Record<string, Draft>>({})
  const [requestId, setRequestId] = useState(() => crypto.randomUUID())
  const [error, setError] = useState<string | null>(null)
  const [busy, setBusy] = useState(false)
  const draft = (item: MachineCheckItem) => drafts[item.itemId] ?? EMPTY
  const change = (item: MachineCheckItem, next: Partial<Draft>) => {
    setDrafts((all) => ({ ...all, [item.itemId]: { ...(all[item.itemId] ?? EMPTY), ...next } }))
    // What is changed after an answer was lost is another check.
    setRequestId(crypto.randomUUID())
    setError(null)
  }
  const left = list.items.filter((one) => replyOf(one, draft(one)) === null)

  async function submit(event: FormEvent) {
    event.preventDefault()
    const answers = list.items.flatMap((one) => {
      const reply = replyOf(one, draft(one))
      return reply ? [{ itemId: one.itemId, ...reply }] : []
    })
    if (left.length > 0) return setError(`아직 답하지 않았습니다: ${left.map((one) => one.question).join(', ')}`)
    setBusy(true)
    setError(null)
    try {
      await api.checkMachine(machine.equipmentId, { requestId, day, listId: list.listId, answers })
      onClose()
    } catch (problem) {
      setError(messageOf(problem))
      setBusy(false)
    }
  }

  return (
    <Dialog title={`${machine.equipmentName} 점검`} onClose={onClose}>
      <form className="stack" onSubmit={submit}>
        {list.items.map((one) => {
          const now = draft(one)
          const value = one.measured ? parseMeasured(now.value) : null
          const wrong = one.measured ? value !== null && !within(one, value) : now.passed === false
          return (
            <fieldset key={one.itemId}>
              <legend>{one.itemNo}. {one.question} {limits(one) && <span className="muted">{limits(one)}</span>}</legend>
              {one.measured ? (
                <input aria-label={`${one.question} 값${one.unit ? ` (${one.unit})` : ''}`} inputMode={(one.lowerLimit ?? -1) < 0 ? 'text' : 'decimal'} autoComplete="off" value={now.value} onChange={(event) => change(one, { value: event.target.value })} />
              ) : (
                <div className="answer">
                  <button type="button" aria-label={`${one.question} 괜찮음`} aria-pressed={now.passed === true} onClick={() => change(one, { passed: true })}>괜찮음</button>
                  <button type="button" className="danger" aria-label={`${one.question} 이상`} aria-pressed={now.passed === false} onClick={() => change(one, { passed: false })}>이상</button>
                </div>
              )}
              {wrong && <label>{one.measured ? '한계를 벗어났습니다. 그대로 적으세요. 메모' : '어떤 이상인가요?'}<input aria-label={`${one.question} 메모`} maxLength={500} value={now.note} onChange={(event) => change(one, { note: event.target.value })} /></label>}
            </fieldset>
          )
        })}
        {error && <p role="alert" className="error">{error}</p>}
        <div className="row"><button type="button" className="big" onClick={onClose}>닫기</button><button className="primary big" disabled={busy}>{left.length > 0 ? `남은 것 ${left.length}개` : '점검 적기'}</button></div>
      </form>
    </Dialog>
  )
}

/** Today's answers, each with what it was before when it was corrected. */
function Done({ sheet, items, name, onChanged }: { sheet: MachineCheckSheet; items: MachineCheckItem[]; name: (userId: string) => string; onChanged: () => void }) {
  const [correcting, setCorrecting] = useState<{ item: MachineCheckItem; answer: MachineCheckAnswer } | null>(null)
  const answers = counting(sheet)
  return (
    <details>
      <summary>{name(sheet.checkedBy)} 점검함 · 이상 {[...answers.values()].filter((one) => !one.passed).length}개</summary>
      <ul className="stack">
        {items.map((item) => {
          const answer = answers.get(item.itemId)
          if (!answer) return null
          const before = sheet.answers.find((one) => one.answerId === answer.replacesId)
          return (
            <li key={item.itemId} className="head">
              <span>
                {item.question} <span className={`badge ${answer.passed ? 'done' : 'late'}`}>{answer.passed ? '괜찮음' : '이상'}</span>{valueOf(answer.value, item.unit)}{answer.note && ` · ${answer.note}`}
                {answer.fix && ` · 한 일: ${answer.fix.done} (${name(answer.fix.doneBy)})`}
                {before && <span className="muted"> · {name(answer.answeredBy)} 고침, 전에는 {said(before)} ({answer.replaceReason})</span>}
              </span>
              <button aria-label={`${item.question} 답 고치기`} onClick={() => setCorrecting({ item, answer })}>고치기</button>
            </li>
          )
        })}
      </ul>
      {correcting && (
        <FormDialog title={`${correcting.item.question} 답 고치기`} action="고치기" onClose={() => { setCorrecting(null); onChanged() }} onSend={async (form, requestId) => {
          const value = correcting.item.measured ? parseMeasured(textOf(form, 'value') ?? '') : null
          if (correcting.item.measured && value === null) throw new Error('잰 값을 숫자로 적으세요.')
          await api.correctMachineCheck(correcting.answer.answerId, {
            requestId, value, passed: correcting.item.measured ? null : textOf(form, 'passed') === 'yes', note: textOf(form, 'note'), reason: textOf(form, 'reason') ?? '',
          })
        }}>
          <p>먼저 적은 답도 기록에 남습니다.</p>
          {correcting.item.measured
            ? <label>맞는 값{correcting.item.unit && ` (${correcting.item.unit})`}<input name="value" defaultValue={correcting.answer.value ?? ''} required autoFocus /></label>
            : <label>맞는 답<select name="passed" defaultValue={correcting.answer.passed ? 'yes' : 'no'} autoFocus><option value="yes">괜찮음</option><option value="no">이상</option></select></label>}
          <label>메모<input name="note" maxLength={500} defaultValue={correcting.answer.note ?? ''} /></label>
          <label>고치는 까닭<input name="reason" maxLength={500} required /></label>
        </FormDialog>
      )}
    </details>
  )
}

type Line = { key: number; question: string; measured: boolean; unit: string; lowerLimit: string; upperLimit: string }

/** The newest version of the list. Saving makes the next one, and days that are over keep theirs. */
function EditList({ machine, onClose }: { machine: MachineToCheck; onClose: () => void }) {
  const [lines, setLines] = useState<Line[]>(() => (machine.latest?.items ?? []).map((one) => ({
    key: one.itemNo, question: one.question, measured: one.measured, unit: one.unit ?? '', lowerLimit: String(one.lowerLimit ?? ''), upperLimit: String(one.upperLimit ?? ''),
  })))
  const [error, setError] = useState<string | null>(null)
  const change = (key: number, next: Partial<Line>) => setLines((all) => all.map((one) => (one.key === key ? { ...one, ...next } : one)))
  const limit = (text: string) => {
    const value = text.trim() === '' ? null : parseMeasured(text)
    if (text.trim() !== '' && value === null) throw new Error('한계는 숫자로 적으세요.')
    return value
  }

  async function submit(event: FormEvent) {
    event.preventDefault()
    setError(null)
    try {
      await api.saveMachineCheckList(machine.equipmentId, machine.latest?.versionNo ?? 0, lines.map((one) => ({
        question: one.question, measured: one.measured, unit: (one.measured && one.unit.trim()) || null,
        lowerLimit: one.measured ? limit(one.lowerLimit) : null, upperLimit: one.measured ? limit(one.upperLimit) : null,
      })))
      onClose()
    } catch (problem) {
      setError(messageOf(problem))
    }
  }

  return (
    <Dialog title={`${machine.equipmentName} 점검 목록`} onClose={onClose}>
      <form className="stack" onSubmit={submit}>
        <p className="muted">오늘 점검을 아직 안 했으면 오늘부터, 했으면 내일부터 씁니다. 지난 날의 점검표는 그대로입니다.</p>
        {lines.map((one, index) => (
          <fieldset key={one.key}>
            <legend className="hidden">{index + 1}번째 점검</legend>
            <label>{index + 1}. 무엇을 보나요?<input aria-label={`${index + 1}번째 점검`} maxLength={200} required value={one.question} onChange={(event) => change(one.key, { question: event.target.value })} /></label>
            <div className="head">
              <label className="check"><input type="checkbox" aria-label={`${index + 1}번째 값을 잼`} checked={one.measured} onChange={(event) => change(one.key, { measured: event.target.checked })} /> 값을 잼</label>
              <button type="button" aria-label={`${index + 1}번째 점검 빼기`} onClick={() => setLines((all) => all.filter((other) => other.key !== one.key))}>빼기</button>
            </div>
            {one.measured && (
              <div className="row">
                <input className="short" aria-label={`${index + 1}번째 아래 한계`} placeholder="부터" value={one.lowerLimit} onChange={(event) => change(one.key, { lowerLimit: event.target.value })} />
                <input className="short" aria-label={`${index + 1}번째 위 한계`} placeholder="까지" value={one.upperLimit} onChange={(event) => change(one.key, { upperLimit: event.target.value })} />
                <input className="short" aria-label={`${index + 1}번째 단위`} placeholder="단위" maxLength={20} value={one.unit} onChange={(event) => change(one.key, { unit: event.target.value })} />
              </div>
            )}
          </fieldset>
        ))}
        <button type="button" disabled={lines.length >= 20} onClick={() => setLines((all) => [...all, { key: Math.max(0, ...all.map((one) => one.key)) + 1, question: '', measured: false, unit: '', lowerLimit: '', upperLimit: '' }])}>점검 더하기</button>
        {error && <p role="alert" className="error">{error}</p>}
        <div className="row"><button type="button" onClick={onClose}>닫기</button><button className="primary">저장</button></div>
      </form>
    </Dialog>
  )
}

/** A month of one machine: a row for each question and a column for each day, and below it what was wrong and what was corrected. */
function Month({ machine, name, onBack }: { machine: MachineToCheck; name: (userId: string) => string; onBack: () => void }) {
  const [month, setMonth] = useState(() => new Date().toLocaleDateString('sv-SE').slice(0, 7))
  const read = useCallback(() => api.machineCheckMonth(machine.equipmentId, month), [machine.equipmentId, month])
  const { data, error } = usePolled(read, 300)
  const sheets = data?.days.flatMap((one) => (one.sheet ? [one.sheet] : [])) ?? []
  // Who checked which day, in one mark for each.
  const people = [...new Set(sheets.map((one) => one.checkedBy))]
  const sign = (userId: string) => (people.indexOf(userId) < 20 ? String.fromCodePoint(0x2460 + people.indexOf(userId)) : name(userId))
  const items = new Map(data?.lists.flatMap((list) => list.items.map((one) => [one.itemId, one])))
  const remarks = sheets.flatMap((sheet) => sheet.answers.filter((one) => !one.replaced && (!one.passed || one.replacesId)).map((answer) => ({ sheet, answer, item: items.get(answer.itemId) })))
  const count = (state: MachineCheckState) => data?.days.filter((one) => one.state === state).length ?? 0
  return (
    <div className="page">
      <div className="head no-print">
        <button onClick={onBack}>← 점검</button>
        <div className="row">
          <label className="inline">달<input type="month" value={month} onChange={(event) => event.target.value && setMonth(event.target.value)} /></label>
          <button className="primary" disabled={data?.month !== month} onClick={() => window.print()}>인쇄</button>
        </div>
      </div>
      {error && <p role="alert" className="error">{error}</p>}
      {data?.month === month && (
        <section className="panel stack" aria-label="점검표">
          <h1>{data.equipmentName} 일상점검표 {data.month.replace('-', '년 ')}월</h1>
          <p>점검함 {count('done')}일 · 안 함 {count('missed')}일 · 쉬는 날 {count('off')}일</p>
          {data.lists.length === 0 && <p className="muted">이 달에는 점검 목록이 없었습니다.</p>}
          {data.lists.map((list) => (
            <div key={list.listId} className="scroll" role="region" aria-label={`목록 ${list.versionNo}판`} tabIndex={0}>
              <table className="month">
                <thead><tr><th>{data.lists.length > 1 ? `목록 ${list.versionNo}판` : '점검'}</th>{data.days.map((one) => <th key={one.day}>{Number(one.day.slice(8))}</th>)}</tr></thead>
                <tbody>
                  {list.items.map((item) => (
                    <tr key={item.itemId}>
                      <th scope="row">{item.question} <span className="muted">{limits(item)}</span></th>
                      {data.days.map((one) => {
                        const answer = one.sheet && counting(one.sheet).get(item.itemId)
                        return <td key={one.day} className={answer && !answer.passed ? 'bad' : undefined}>{answer ? `${mark(answer)}${!answer.passed && answer.value !== null ? '×' : ''}` : ''}</td>
                      })}
                    </tr>
                  ))}
                  <tr>
                    <th scope="row">점검</th>
                    {data.days.map((one) => <td key={one.day}>{one.state === 'missed' ? '안 함' : one.state === 'off' ? '휴' : one.sheet?.listId === list.listId ? sign(one.sheet.checkedBy) : ''}</td>)}
                  </tr>
                </tbody>
              </table>
            </div>
          ))}
          <p className="muted">○ 괜찮음 · × 이상 · * 고친 답 · 휴 쉬는 날. 점검한 사람: {people.map((one) => `${sign(one)} ${name(one)}`).join(', ') || '없음'}</p>
          {remarks.length > 0 && (
            <ul className="remarks" aria-label="이상과 고친 답">
              {remarks.map(({ sheet, answer, item }) => (
                <li key={answer.answerId}>
                  {date(sheet.day)} {item?.question}{valueOf(answer.value, item?.unit ?? null)} {answer.passed ? '괜찮음' : '이상'}{answer.note && ` (${answer.note})`}
                  {answer.replacesId && ` · ${name(answer.answeredBy)} 고침, 전에는 ${said(sheet.answers.find((one) => one.answerId === answer.replacesId))} (${answer.replaceReason})`}
                  {!answer.passed && (answer.fix ? ` · 한 일: ${answer.fix.done} (${name(answer.fix.doneBy)}, ${date(new Date(answer.fix.doneAt).toLocaleDateString('sv-SE'))})` : ' · 아직 한 일이 없음')}
                </li>
              ))}
            </ul>
          )}
        </section>
      )}
    </div>
  )
}
