import { useCallback, useEffect, useState, type FormEvent } from 'react'
import { api, type Equipment, type EquipmentSchedule, type EquipmentStatus, type EquipmentToday, type DowntimeAt, type Shift } from './api'
import { Dialog } from './Dialog'
import { messageOf, usePolled } from './hooks'
import { instantIn, number, parseQuantity } from './work'

const STATUS: Record<EquipmentStatus, string> = { active: '쓰는 중', maintenance: '정비 중', inactive: '안 씀' }
const BADGE: Record<EquipmentStatus, string> = { active: 'done', maintenance: 'paused', inactive: 'retired' }
const DAYS = ['월', '화', '수', '목', '금', '토', '일']
const DOWNTIME: Record<string, string> = { maintenance: '정비', breakdown: '고장', other: '그 밖' }

/** The project's equipment, when each works, and when it is down. */
export function EquipmentPage({ projectId }: { projectId: string }) {
  const read = useCallback(async () => {
    const [list, today] = await Promise.all([api.equipments(projectId), api.equipmentToday(projectId)])
    return { list, today: new Map(today.map((one) => [one.equipmentId, one])) }
  }, [projectId])
  const { data, error, reload } = usePolled(read, 60)
  const [editing, setEditing] = useState<Equipment | 'new' | null>(null)
  const [chosen, setChosen] = useState<string | null>(null)

  if (!data) return error ? <p role="alert" className="error">{error}</p> : <p className="empty">설비를 읽는 중…</p>
  return (
    <div className="page">
      <div className="head">
        <h1>설비</h1>
        <button className="primary" onClick={() => setEditing('new')}>설비 더하기</button>
      </div>
      {error && <p role="alert" className="error">{error} 마지막으로 읽은 내용입니다.</p>}
      {data.list.length === 0 && <p className="empty">설비가 없습니다. 더하면 공정 순서의 단계에서 고를 수 있습니다.</p>}
      <ul className="jobs">
        {data.list.map((one) => (
          <li key={one.equipmentId} className="panel stack">
            <div className="head">
              <h2>{one.equipmentName} <span className={`badge ${BADGE[one.equipmentStatus]}`}>{STATUS[one.equipmentStatus]}</span></h2>
              <div className="row">
                <button onClick={() => setEditing(one)}>고치기</button>
                <button aria-expanded={chosen === one.equipmentId} onClick={() => setChosen(chosen === one.equipmentId ? null : one.equipmentId)}>일하는 시간</button>
              </div>
            </div>
            <p className="muted">
              {[one.equipmentCode, one.details.location, one.details.capacityPerHour !== null && `시간당 ${number(one.details.capacityPerHour)}`].filter(Boolean).join(' · ') || '자세한 내용 없음'}
            </p>
            {one.equipmentStatus !== 'inactive' && <Today today={data.today.get(one.equipmentId)} />}
            {chosen === one.equipmentId && <Schedule equipment={one} onChanged={() => void reload()} />}
          </li>
        ))}
      </ul>
      {editing && <EditEquipment projectId={projectId} equipment={editing === 'new' ? null : editing} onClose={() => { setEditing(null); void reload() }} />}
    </div>
  )
}

function Today({ today }: { today?: EquipmentToday }) {
  if (!today) return null
  const say = (one: DowntimeAt) => `${DOWNTIME[one.downtimeType] ?? one.downtimeType} ${when(one.startsAt)} ~ ${when(one.endsAt)}${one.reason ? ` · ${one.reason}` : ''}`
  return (
    <>
      {today.now && <p className="unsent"><strong>지금 정지</strong> {say(today.now)}</p>}
      <dl className="figures">
        <div><dt>오늘 쓸 수 있는 시간</dt><dd>{number(today.todayHours)}시간</dd></div>
        <div><dt>일요일까지</dt><dd>{number(today.weekHours)}시간</dd></div>
      </dl>
      {today.next && <p>다음 정지: {say(today.next)}</p>}
    </>
  )
}

function EditEquipment({ projectId, equipment, onClose }: { projectId: string; equipment: Equipment | null; onClose: () => void }) {
  const [error, setError] = useState<string | null>(null)
  const [status, setStatus] = useState<EquipmentStatus>(equipment?.equipmentStatus ?? 'active')

  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    const form = new FormData(event.currentTarget)
    const text = (name: string) => String(form.get(name) ?? '').trim() || null
    const capacity = text('capacity')
    const capacityPerHour = capacity === null ? null : parseQuantity(capacity)
    if (capacity !== null && capacityPerHour === null) return setError('시간당 생산량은 숫자로 적으세요.')
    try {
      if (equipment) {
        // The details are replaced whole, so what this form does not show goes back as it was.
        await api.changeEquipment(equipment.equipmentId, {
          equipmentName: text('name') ?? '', equipmentStatus: status, statusNote: text('note'), details: { ...equipment.details, capacityPerHour, location: text('location') },
        })
      } else {
        await api.addEquipment({ projectId, equipmentCode: text('code'), equipmentName: text('name') ?? '', equipmentType: 'machine', details: { capacityPerHour, location: text('location') } })
      }
      onClose()
    } catch (problem) {
      setError(messageOf(problem))
    }
  }

  return (
    <Dialog title={equipment ? '설비 고치기' : '설비 더하기'} onClose={onClose}>
      <form className="stack" onSubmit={submit}>
        <label>설비 이름<input name="name" maxLength={100} defaultValue={equipment?.equipmentName} required autoFocus /></label>
        {!equipment && <label>설비 코드<input name="code" maxLength={50} /></label>}
        <label>위치<input name="location" maxLength={100} defaultValue={equipment?.details.location ?? ''} /></label>
        <label>시간당 생산량<input name="capacity" inputMode="decimal" defaultValue={equipment?.details.capacityPerHour ?? ''} /></label>
        {equipment && (
          <>
            <label>상태
              <select value={status} onChange={(event) => setStatus(event.target.value as EquipmentStatus)}>
                {Object.entries(STATUS).map(([id, label]) => <option key={id} value={id}>{label}</option>)}
              </select>
            </label>
            {status !== equipment.equipmentStatus && <label>바꾸는 까닭<input name="note" maxLength={200} /></label>}
          </>
        )}
        {error && <p role="alert" className="error">{error}</p>}
        <div className="row"><button type="button" onClick={onClose}>닫기</button><button className="primary">저장</button></div>
      </form>
    </Dialog>
  )
}

/** As the clock of the zone shows it: the project's where it is known, the browser's otherwise. */
const when = (instant: string, timeZone?: string) => new Date(instant).toLocaleString('ko-KR', { timeZone, month: 'numeric', day: 'numeric', hour: '2-digit', minute: '2-digit', hourCycle: 'h23' })

function Schedule({ equipment, onChanged }: { equipment: Equipment; onChanged: () => void }) {
  const [schedule, setSchedule] = useState<EquipmentSchedule | null>(null)
  const [shifts, setShifts] = useState<(Shift & { key: string })[]>([])
  const [error, setError] = useState<string | null>(null)
  const [notice, setNotice] = useState<string | null>(null)
  const id = equipment.equipmentId

  const show = useCallback((next: EquipmentSchedule) => {
    setSchedule(next)
    setShifts((next.calendar?.shifts ?? []).map(({ shiftStart, shiftEnd, workDays }) => ({ key: crypto.randomUUID(), shiftStart, shiftEnd, workDays })))
  }, [])
  useEffect(() => {
    api.schedule(id).then(show, (problem: unknown) => setError(messageOf(problem)))
  }, [id, show])

  async function run(action: () => Promise<EquipmentSchedule>, done: string) {
    setError(null)
    setNotice(null)
    try {
      show(await action())
      setNotice(done)
      onChanged()
    } catch (problem) {
      setError(messageOf(problem))
    }
  }
  const change = (key: string, next: Partial<Shift>) => setShifts((all) => all.map((one) => (one.key === key ? { ...one, ...next } : one)))

  function addDowntime(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    const element = event.currentTarget
    const form = new FormData(element)
    const zone = schedule?.timeZone ?? 'Asia/Seoul'
    void run(async () => {
      const next = await api.addDowntime(id, {
        downtimeType: String(form.get('type')), startsAt: instantIn(zone, String(form.get('from'))), endsAt: instantIn(zone, String(form.get('to'))),
        reason: String(form.get('reason')) || null,
      })
      element.reset()
      return next
    }, '정지를 더했습니다.')
  }

  if (!schedule) return error ? <p role="alert" className="error">{error}</p> : <p className="muted">읽는 중…</p>
  return (
    <div className="stack">
      {error && <p role="alert" className="error">{error}</p>}
      {notice && <p role="status" className="notice">{notice}</p>}
      <h3>교대</h3>
      <p className="muted">{schedule.calendar ? `한 주에 ${number(schedule.calendar.weeklyHours)}시간입니다.` : '교대가 없어 하루 종일 쓰는 것으로 봅니다.'} 고치면 오늘부터 적용됩니다.</p>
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
        <button onClick={() => setShifts((all) => [...all, { key: crypto.randomUUID(), shiftStart: '09:00', shiftEnd: '18:00', workDays: [1, 2, 3, 4, 5] }])}>교대 더하기</button>
        <button className="primary" onClick={() => void run(() => (shifts.length ? api.setCalendar(id, shifts.map(({ shiftStart, shiftEnd, workDays }) => ({ shiftStart, shiftEnd, workDays }))) : api.removeCalendar(id)), '교대를 저장했습니다.')}>교대 저장</button>
      </div>
      <h3>정지</h3>
      <ul className="stack">
        {schedule.downtimes.map((one) => (
          <li key={one.downtimeId} className="row">
            <span>{DOWNTIME[one.downtimeType] ?? one.downtimeType} · {when(one.startsAt, schedule.timeZone)} ~ {when(one.endsAt, schedule.timeZone)}{one.reason && ` · ${one.reason}`}</span>
            <button aria-label={`${when(one.startsAt, schedule.timeZone)} 정지 지우기`} onClick={() => void run(() => api.removeDowntime(id, one.downtimeId), '정지를 지웠습니다.')}>지우기</button>
          </li>
        ))}
      </ul>
      <form className="fields" onSubmit={addDowntime}>
        <label>종류<select name="type">{Object.entries(DOWNTIME).map(([value, label]) => <option key={value} value={value}>{label}</option>)}</select></label>
        <label>시작<input name="from" type="datetime-local" required /></label>
        <label>끝<input name="to" type="datetime-local" required /></label>
        <label>까닭<input name="reason" maxLength={500} /></label>
        <button className="wide">정지 더하기</button>
      </form>
    </div>
  )
}
