import { useCallback, useMemo, useState, type FormEvent } from 'react'
import { api, type Attendance, type AttendanceLine, type ClockIn, type Worker } from './api'
import { useClockIn } from './clockin'
import { Dialog } from './Dialog'
import { messageOf, usePolled } from './hooks'
import { DAYS, ShiftEditor, when } from './ShiftEditor'
import { duration, number } from './work'

/** The caller's own attendance first, then everyone's week. Hourly rates and pay are left out: terminals on the floor are shared. */
export function PeoplePage({ projectId, userId }: { projectId: string; userId: string }) {
  const read = useCallback(() => api.workers(projectId), [projectId])
  const { data, error, reload, change } = usePolled(read, 60)
  const name = useNames(projectId)
  const [chosen, setChosen] = useState<string | null>(null)

  if (!data) return error ? <p role="alert" className="error">{error}</p> : <p className="empty">근무를 읽는 중…</p>
  const owner = data.some((one) => one.userId === userId && one.owner)
  const mine = (one: Worker) => one.userId === userId
  return (
    <div className="page">
      <h1>근무</h1>
      {error && <p role="alert" className="error">{error} 마지막으로 읽은 내용입니다.</p>}
      <AttendancePanel title="내 출퇴근" projectId={projectId} actorId={userId} userId={userId} name={name} />
      <h2>사람</h2>
      <ul className="jobs">
        {[...data].sort((a, b) => Number(mine(b)) - Number(mine(a))).map((one) => (
          <li key={one.userId} className="panel stack">
            <div className="head">
              <h3>{name(one.userId)}{mine(one) && ' (나)'} {one.owner && <span className="badge retired">소유자</span>}</h3>
              <button aria-expanded={chosen === one.userId} aria-label={`${name(one.userId)} 자세히`} onClick={() => setChosen(chosen === one.userId ? null : one.userId)}>자세히</button>
            </div>
            <Week worker={one} />
            {chosen === one.userId && (
              <>
                <Calendar projectId={projectId} worker={one} editable={owner || mine(one)}
                  onChanged={(next) => { change((all) => (all ?? []).map((other) => (other.userId === next.userId ? next : other))); void reload() }} />
                {owner && !mine(one) && <AttendancePanel title={`${name(one.userId)} 출퇴근`} projectId={projectId} actorId={userId} userId={one.userId} name={name} />}
              </>
            )}
          </li>
        ))}
      </ul>
    </div>
  )
}

/** What to call someone: the name FlowMat gives, with the id when two share it, and the id alone without a name. */
function useNames(projectId: string) {
  const read = useCallback(() => api.members(projectId), [projectId])
  const { data } = usePolled(read, 300)
  return useMemo(() => {
    const names = new Map((data ?? []).map((one) => [one.userId, one.userName]))
    return (userId: string) => {
      const name = names.get(userId)
      if (!name) return userId
      return [...names.values()].filter((other) => other === name).length > 1 ? `${name}(${userId})` : name
    }
  }, [data])
}

/** The week in words, such as "월화수목금 09:00–18:00". */
function Week({ worker }: { worker: Worker }) {
  if (!worker.calendarSet) return <p className="muted">교대가 정해지지 않았습니다.</p>
  const later = worker.schedules.find((one) => !one.current && one.effectiveFrom !== null && one.effectiveFrom > (worker.schedules.find((now) => now.current)?.effectiveFrom ?? ''))
  return (
    <>
      <ul>
        {worker.shifts.map((shift) => (
          <li key={shift.shiftId}>
            {worker.rota && `${shift.rotaWeek}주차 `}{shift.workDays.map((day) => DAYS[day - 1]).join('')} {shift.shiftStart}–{shift.shiftEnd}
          </li>
        ))}
      </ul>
      <p className="muted">
        한 주에 {number(worker.weeklyHours ?? 0)}시간{worker.rota && ` · ${worker.rota.weeks}주마다 되풀이, 이번 주는 ${worker.rota.currentWeek}주차`}
        {later && ` · ${later.effectiveFrom}부터 바뀝니다`}
      </p>
    </>
  )
}

function Calendar({ projectId, worker, editable, onChanged }: { projectId: string; worker: Worker; editable: boolean; onChanged: (next: Worker) => void }) {
  const [error, setError] = useState<string | null>(null)
  const [notice, setNotice] = useState<string | null>(null)

  async function run(action: () => Promise<Worker>, done: string) {
    setError(null)
    setNotice(null)
    try {
      onChanged(await action())
      setNotice(done)
    } catch (problem) {
      setError(messageOf(problem))
    }
  }

  function addDayOff(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    const element = event.currentTarget
    const form = new FormData(element)
    const text = (name: string) => String(form.get(name) ?? '').trim() || null
    void run(async () => {
      const next = await api.addDayOff(projectId, worker.userId, { firstDay: text('first') ?? '', lastDay: text('last'), reason: text('reason') })
      element.reset()
      return next
    }, '쉬는 날을 더했습니다.')
  }

  return (
    <>
      {error && <p role="alert" className="error">{error}</p>}
      {notice && <p role="status" className="notice">{notice}</p>}
      {editable && <h4>교대</h4>}
      {/* Saving one week here would end the rota, so a rota is only shown. */}
      {editable && worker.rota && <p className="muted">주마다 바뀌는 교대는 여기서 고칠 수 없습니다.</p>}
      {editable && !worker.rota && (
        <>
          <p className="muted">고치면 오늘부터 적용됩니다.</p>
          <ShiftEditor key={JSON.stringify(worker.shifts)} shifts={worker.shifts} onSave={(shifts) => void run(() => api.setWorkerShifts(projectId, worker.userId, shifts), '교대를 저장했습니다.')} />
        </>
      )}
      <h4>쉬는 날</h4>
      {worker.daysOff.length === 0 && <p className="muted">없습니다.</p>}
      <ul className="stack">
        {worker.daysOff.map((one) => (
          <li key={one.dayOffId} className="row">
            <span>{one.firstDay}{one.lastDay !== one.firstDay && ` ~ ${one.lastDay}`}{one.reason && ` · ${one.reason}`}</span>
            {editable && <button aria-label={`${one.firstDay} 쉬는 날 지우기`} onClick={() => void run(() => api.removeDayOff(projectId, worker.userId, one.dayOffId), '쉬는 날을 지웠습니다.')}>지우기</button>}
          </li>
        ))}
      </ul>
      {editable && (
        <form className="fields" onSubmit={addDayOff}>
          <label>첫날<input name="first" type="date" required /></label>
          <label>마지막 날<input name="last" type="date" /></label>
          <label>까닭<input name="reason" maxLength={200} /></label>
          <button className="wide">쉬는 날 더하기</button>
        </form>
      )}
    </>
  )
}

function AttendancePanel({ title, projectId, actorId, userId, name }: { title: string; projectId: string; actorId: string; userId: string; name: (userId: string) => string }) {
  const { waiting: unsent, send, discard, settle } = useClockIn(projectId, actorId, userId)
  const read = useCallback(async () => {
    const next = await api.attendance(projectId, userId)
    settle(next)
    return next
  }, [projectId, userId, settle])
  const { data, error: unread, reload, change } = usePolled(read, 60)
  const [error, setError] = useState<string | null>(null)
  const [busy, setBusy] = useState(false)
  const [cancelling, setCancelling] = useState<AttendanceLine | null>(null)
  const [adding, setAdding] = useState(false)

  async function run(action: () => Promise<Attendance>) {
    setBusy(true)
    setError(null)
    try {
      const next = await action()
      change(() => next)
      return true
    } catch (problem) {
      setError(messageOf(problem))
      // It may have been carried out all the same.
      void reload()
      return false
    } finally {
      setBusy(false)
    }
  }

  const clockIn = () => run(() => send({ requestId: crypto.randomUUID(), clockIn: new Date().toISOString(), clockOut: null, note: null }))

  const open = data?.open
  const minutes = data?.days.reduce((sum, day) => sum + day.attendedMinutes, 0) ?? 0
  return (
    <section className="panel stack" aria-label={title}>
      <h2>{title}</h2>
      {(error ?? unread) && <p role="alert" className="error">{error ?? unread}</p>}
      {unsent && !busy && (
        <div className="unsent" role="alert">
          <p><strong>{when(unsent.clockIn)} 출근을 보내지 못했습니다.</strong> 보내면 그 시각으로 적힙니다. 버리면 적히지 않습니다.</p>
          <div className="row">
            <button onClick={() => { discard(); void reload() }}>버리기</button>
            <button className="primary big" onClick={() => void run(() => send(unsent))}>{when(unsent.clockIn)} 출근 보내기</button>
          </div>
        </div>
      )}
      {!data && !unread && <p className="muted">읽는 중…</p>}
      {data && (
        <>
          <p>{open ? <><span className="badge running">근무 중</span> {when(open.clockIn)}부터</> : <span className="badge ready">근무 중이 아님</span>}</p>
          <div className="actions">
            {open
              ? <button className="huge primary" disabled={busy} onClick={() => void run(() => api.clockOut(projectId, userId, open.attendanceId))}>퇴근</button>
              : <button className="huge primary" disabled={busy || unsent !== null} onClick={() => void clockIn()}>출근</button>}
          </div>
          <details>
            <summary>최근 7일 · {duration(minutes * 60)}</summary>
            <ul className="stack">
              {[...data.lines].reverse().map((line) => (
                <li key={line.attendanceId} className="row">
                  <span className={line.cancelled ? 'muted' : undefined}>
                    {when(line.clockIn)} ~ {line.clockOut ? when(line.clockOut) : '근무 중'}{line.minutes !== null && ` · ${duration(line.minutes * 60)}`}
                    {line.note && ` · ${line.note}`}{line.recordedBy !== userId && ` · ${name(line.recordedBy)} 적음`}
                    {line.cancelled && ` · 취소됨(${name(line.cancelledBy ?? '')}: ${line.cancelReason})`}
                  </span>
                  {!line.cancelled && <button aria-label={`${when(line.clockIn)} 출퇴근 취소`} onClick={() => setCancelling(line)}>취소</button>}
                </li>
              ))}
            </ul>
            <button onClick={() => setAdding(true)}>빠진 출퇴근 적기</button>
          </details>
        </>
      )}
      {cancelling && (
        <CancelAttendance line={cancelling} onClose={() => setCancelling(null)}
          onCancel={async (reason) => { change(await api.cancelAttendance(projectId, userId, cancelling.attendanceId, reason).then((next) => () => next)) }} />
      )}
      {adding && <AddAttendance onClose={() => setAdding(false)} onAdd={async (body) => { change(await api.clockIn(projectId, userId, body).then((next) => () => next)) }} />}
    </section>
  )
}

function CancelAttendance({ line, onClose, onCancel }: { line: AttendanceLine; onClose: () => void; onCancel: (reason: string) => Promise<void> }) {
  const [error, setError] = useState<string | null>(null)
  function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    onCancel(String(new FormData(event.currentTarget).get('reason')).trim()).then(onClose, (problem: unknown) => setError(messageOf(problem)))
  }
  return (
    <Dialog title="출퇴근 취소" onClose={onClose}>
      <form className="stack" onSubmit={submit}>
        <p>{when(line.clockIn)} ~ {line.clockOut ? when(line.clockOut) : '근무 중'}. 기록은 남고 시간에는 들어가지 않습니다.</p>
        <label>까닭<input name="reason" maxLength={200} required autoFocus /></label>
        {error && <p role="alert" className="error">{error}</p>}
        <div className="row"><button type="button" onClick={onClose}>닫기</button><button className="danger">출퇴근 취소</button></div>
      </form>
    </Dialog>
  )
}

function AddAttendance({ onClose, onAdd }: { onClose: () => void; onAdd: (body: ClockIn) => Promise<void> }) {
  const [error, setError] = useState<string | null>(null)
  const [requestId] = useState(() => crypto.randomUUID())
  function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    const form = new FormData(event.currentTarget)
    // Typed and shown on the clock of this terminal.
    const instant = (name: string) => new Date(String(form.get(name))).toISOString()
    onAdd({ requestId, clockIn: instant('in'), clockOut: instant('out'), note: String(form.get('note')).trim() || null })
      .then(onClose, (problem: unknown) => setError(messageOf(problem)))
  }
  return (
    <Dialog title="빠진 출퇴근 적기" onClose={onClose}>
      <form className="stack" onSubmit={submit}>
        <label>출근<input name="in" type="datetime-local" required autoFocus /></label>
        <label>퇴근<input name="out" type="datetime-local" required /></label>
        <label>메모<input name="note" maxLength={200} /></label>
        {error && <p role="alert" className="error">{error}</p>}
        <div className="row"><button type="button" onClick={onClose}>닫기</button><button className="primary">적기</button></div>
      </form>
    </Dialog>
  )
}
