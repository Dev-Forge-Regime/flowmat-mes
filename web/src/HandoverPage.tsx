import { useCallback, useState } from 'react'
import { api, type HandoverKind, type HandoverLine, type HandoverShift } from './api'
import { FormDialog, textOf } from './FormDialog'
import { messageOf, usePolled } from './hooks'
import { useNames } from './names'
import { when } from './ShiftEditor'

/** What each kind of line is called, and the screen where it is dealt with. */
const KIND: Record<HandoverKind, [string, string]> = {
  standing: ['서 있는 설비', '#/equipment'], call: ['도움을 기다리는 곳', '#/board'], job: ['시작하고 끝내지 않은 작업', '#/board'],
  check_wrong: ['점검에서 나온 이상', '#/checks'], check_undone: ['점검하지 않은 설비', '#/checks'], left_on: ['켜 둔 채 간 듯한 작업', '#/machines'],
}
const STATE: Record<HandoverShift['state'], string> = { none: '인계 없음', handed: '넘김, 아직 확인 안 함', confirmed: '확인함' }
const clock = (at: string) => new Date(at).toLocaleTimeString('ko-KR', { hour: '2-digit', minute: '2-digit', hourCycle: 'h23' })
const hours = (shift: HandoverShift) =>
  `${new Date(`${shift.day}T00:00:00`).toLocaleDateString('ko-KR', { month: 'numeric', day: 'numeric', weekday: 'short' })} ${shift.wholeDay ? '하루' : `${clock(shift.start)}~${clock(shift.end)}`}`

/** One shift on a page: what the next one should know, made from what is recorded, and who handed it over and who read it. */
export function HandoverPage({ projectId, userId }: { projectId: string; userId: string }) {
  const [start, setStart] = useState<string | null>(null)
  const read = useCallback(() => api.handover(projectId, start), [projectId, start])
  const { data, error, reload } = usePolled(read, 30)
  const { name } = useNames(projectId)
  const [asking, setAsking] = useState<'hand' | 'add' | null>(null)
  const [refusal, setRefusal] = useState<string | null>(null)

  if (!data) return error ? <p role="alert" className="error">{error}</p> : <p className="empty">인계를 읽는 중…</p>
  const { shift, handover, changes } = data
  const before = data.shifts[data.shifts.findIndex((one) => one.start === shift.start) + 1]
  const close = () => { setAsking(null); void reload() }
  // From then on this page stays on this shift.
  const stay = () => setStart(shift.start)

  async function confirm(handoverId: string) {
    setRefusal(null)
    try {
      await api.confirmHandover(handoverId)
      stay()
    } catch (problem) {
      setRefusal(messageOf(problem))
    }
    void reload()
  }

  return (
    <div className="page handover">
      <div className="head">
        <h1>교대 인계 <span className="muted">{hours(shift)}</span></h1>
        <div className="row no-print">
          <label className="inline">교대
            <select value={shift.start} onChange={(event) => setStart(event.target.value)}>
              {data.shifts.map((one) => <option key={one.start} value={one.start}>{hours(one)} · {STATE[one.state]}</option>)}
            </select>
          </label>
          <button onClick={() => window.print()}>인쇄</button>
        </div>
      </div>
      {error && <p role="alert" className="error">{error} 마지막으로 읽은 내용입니다.</p>}
      {refusal && <p role="alert" className="error">{refusal}</p>}
      {before?.state === 'none' && <p className="muted no-print">앞 교대({hours(before)})는 인계 없음입니다.</p>}

      {!handover && (
        <section className="panel stack" aria-label="지금의 모습">
          <h2>인계 없음 <span className="muted">지금의 모습입니다</span></h2>
          <Lines lines={data.live} name={name} />
          {data.open && <div className="row no-print"><button className="primary big" onClick={() => setAsking('hand')}>이대로 넘기기</button></div>}
        </section>
      )}

      {handover && (
        <>
          <section className="panel stack" aria-label="넘긴 내용">
            <h2>{name(handover.handedBy)} 넘김 <span className="muted">{when(handover.handedAt)}의 모습 그대로입니다</span></h2>
            {handover.note && <p className="unsent said">{handover.note}</p>}
            <Lines lines={handover.lines} name={name} />
            {handover.notes.length > 0 && (
              <>
                <h3>나중에 덧붙인 말</h3>
                <ul className="stack">{handover.notes.map((one) => <li key={one.noteId}><span className="said">{one.note}</span> <span className="muted">· {name(one.addedBy)} {when(one.addedAt)}</span></li>)}</ul>
              </>
            )}
            {handover.confirmedBy && handover.confirmedAt && (
              <p><span className="badge done">확인함</span> {name(handover.confirmedBy)} {when(handover.confirmedAt)}{handover.confirmedBy === handover.handedBy && ' · 넘긴 사람이 스스로 확인했습니다.'}</p>
            )}
            {!handover.confirmedBy && <p>{handover.handedBy === userId ? '다음 반장이 읽고 확인합니다. 반장이 한 명이면 스스로 확인해도 됩니다.' : '다 읽었으면 확인을 누르세요.'}</p>}
            <div className="row no-print">
              {!handover.confirmedBy && <button className={handover.handedBy === userId ? '' : 'primary big'} onClick={() => void confirm(handover.handoverId)}>{handover.handedBy === userId ? '스스로 확인' : '읽고 확인함'}</button>}
              <button onClick={() => setAsking('add')}>덧붙이기</button>
            </div>
          </section>
          {changes && (
            <section className="panel stack no-print" aria-label="넘긴 뒤에 달라진 것">
              <h2>넘긴 뒤에 달라진 것</h2>
              {changes.gone.length + changes.added.length + changes.changed.length === 0 && <p className="muted">없습니다.</p>}
              {changes.gone.length > 0 && <><h3>이제 없음</h3><ul className="stack">{changes.gone.map((one) => <li key={one.key}>{KIND[one.kind][0]}: <strong>{one.title}</strong> {one.detail}</li>)}</ul></>}
              {changes.added.length > 0 && <><h3>새로 생김</h3><Lines lines={changes.added} name={name} /></>}
              {changes.changed.length > 0 && <><h3>바뀜</h3><ul className="stack">{changes.changed.map(({ before: then, now }) => <li key={now.key}><strong>{now.title}</strong> {then.detail !== now.detail && `${then.detail} → ${now.detail}`}{now.goes && now.goes !== then.goes && ` ${name(now.goes)} 가는 중`}</li>)}</ul></>}
            </section>
          )}
        </>
      )}

      {asking === 'hand' && (
        <FormDialog title="교대 넘기기" action="넘기기" onClose={close} onSend={async (form, requestId) => { await api.handOver({ projectId, requestId, start: shift.start, note: textOf(form, 'note') }); stay() }}>
          <p>누르는 때의 모습이 그대로 남고, 나중에 고칠 수 없습니다. 더할 말은 덧붙일 수 있습니다.</p>
          <label>남길 말 (안 적어도 됩니다)<textarea name="note" maxLength={1000} rows={4} autoFocus /></label>
        </FormDialog>
      )}
      {asking === 'add' && handover && (
        <FormDialog title="덧붙이기" action="덧붙이기" onClose={close} onSend={async (form, requestId) => { await api.addHandoverNote(handover.handoverId, { requestId, note: textOf(form, 'note') ?? '' }); stay() }}>
          <p>넘긴 내용은 그대로 두고, 이름과 때를 붙여 아래에 더합니다.</p>
          <label>덧붙일 말<textarea name="note" maxLength={1000} rows={4} required autoFocus /></label>
        </FormDialog>
      )}
    </div>
  )
}

function Lines({ lines, name }: { lines: HandoverLine[]; name: (userId: string) => string }) {
  if (lines.length === 0) return <p>서 있는 설비, 하던 작업, 이상, 부르는 곳이 없습니다.</p>
  return (Object.entries(KIND) as [HandoverKind, [string, string]][]).map(([kind, [label, place]]) => {
    const some = lines.filter((one) => one.kind === kind)
    return some.length > 0 && (
      <div key={kind}>
        <h3>{label} <span className="muted">{some.length}</span></h3>
        <ul>
          {some.map((one) => (
            <li key={one.key}>
              <a href={place}>{one.title}</a> {one.detail}
              <span className="muted">{one.since && ` · ${when(one.since)}부터`}{one.by && ` · ${name(one.by)}`}</span>{one.goes && <strong> · {name(one.goes)} 가는 중</strong>}
            </li>
          ))}
        </ul>
      </div>
    )
  })
}
