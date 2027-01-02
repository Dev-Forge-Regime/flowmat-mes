import { useCallback, useEffect, useState, type FormEvent } from 'react'
import { api, type Equipment, type EquipmentSchedule, type EquipmentStatus, type EquipmentToday, type DowntimeAt } from './api'
import { Dialog } from './Dialog'
import { HelpBar } from './Help'
import { useHelpCalls } from './helpcalls'
import { messageOf, usePolled } from './hooks'
import { useNames } from './names'
import { ShiftEditor, when } from './ShiftEditor'
import { StopBar, StopList, useStops } from './Stops'
import { duration, instantIn, number, parseQuantity } from './work'

const STATUS: Record<EquipmentStatus, string> = { active: '쓰는 중', maintenance: '정비 중', inactive: '안 씀' }
const BADGE: Record<EquipmentStatus, string> = { active: 'done', maintenance: 'paused', inactive: 'retired' }
const DOWNTIME: Record<string, string> = { maintenance: '정비', breakdown: '고장', other: '그 밖' }

/** The project's equipment, when each works, and when it is down. */
export function EquipmentPage({ projectId, userId }: { projectId: string; userId: string }) {
  const read = useCallback(async () => {
    const [list, today] = await Promise.all([api.equipments(projectId), api.equipmentToday(projectId)])
    return { list, today: new Map(today.map((one) => [one.equipmentId, one])) }
  }, [projectId])
  const { data, error, reload } = usePolled(read, 60)
  const stops = useStops(projectId)
  const help = useHelpCalls(projectId)
  const { name } = useNames(projectId)
  const [editing, setEditing] = useState<Equipment | 'new' | null>(null)
  const [chosen, setChosen] = useState<string | null>(null)

  const stopped = (equipmentId: string) => {
    const total = stops.data?.machines.find((one) => one.equipmentId === equipmentId)
    return total && (
      <p>최근 7일 정지 {total.times}번, {duration(total.minutes * 60)}{total.leftOutMinutes >= 1 && ` · 교대 밖 ${duration(total.leftOutMinutes * 60)}은 뺌`}{total.byClock > 0 && ' · 교대가 없어 밤까지 셈'}</p>
    )
  }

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
                <button aria-expanded={chosen === one.equipmentId} onClick={() => setChosen(chosen === one.equipmentId ? null : one.equipmentId)}>시간과 정지</button>
              </div>
            </div>
            <p className="muted">
              {[one.equipmentCode, one.details.location, one.details.capacityPerHour !== null && `시간당 ${number(one.details.capacityPerHour)}`].filter(Boolean).join(' · ') || '자세한 내용 없음'}
            </p>
            {(one.equipmentStatus !== 'inactive' || stops.openOf(one.equipmentId)) && (
              <StopBar equipmentId={one.equipmentId} equipmentName={one.equipmentName} open={stops.openOf(one.equipmentId)} reasons={stops.reasons} name={name}
                onChanged={() => void stops.reload()} />
            )}
            <HelpBar place={one.equipmentName} equipmentId={one.equipmentId} jobStepId={null} help={help} stops={stops} name={name} userId={userId} />
            {stopped(one.equipmentId)}
            {one.equipmentStatus !== 'inactive' && <Today today={data.today.get(one.equipmentId)} />}
            {chosen === one.equipmentId && <StopList stops={stops.data?.stops.filter((stop) => stop.equipmentId === one.equipmentId) ?? []} name={name} onChanged={() => void stops.reload()} />}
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
      {today.now && <p className="unsent"><strong>계획된 정지 중</strong> {say(today.now)}</p>}
      <dl className="figures">
        <div><dt>오늘 쓸 수 있는 시간</dt><dd>{number(today.todayHours)}시간</dd></div>
        <div><dt>일요일까지</dt><dd>{number(today.weekHours)}시간</dd></div>
      </dl>
      {today.next && <p>다음 계획 정지: {say(today.next)}</p>}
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

function Schedule({ equipment, onChanged }: { equipment: Equipment; onChanged: () => void }) {
  const [schedule, setSchedule] = useState<EquipmentSchedule | null>(null)
  const [error, setError] = useState<string | null>(null)
  const [notice, setNotice] = useState<string | null>(null)
  const id = equipment.equipmentId

  useEffect(() => {
    api.schedule(id).then(setSchedule, (problem: unknown) => setError(messageOf(problem)))
  }, [id])

  async function run(action: () => Promise<EquipmentSchedule>, done: string) {
    setError(null)
    setNotice(null)
    try {
      setSchedule(await action())
      setNotice(done)
      onChanged()
    } catch (problem) {
      setError(messageOf(problem))
    }
  }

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
      <ShiftEditor key={JSON.stringify(schedule.calendar?.shifts)} shifts={schedule.calendar?.shifts ?? []}
        onSave={(shifts) => void run(() => (shifts.length ? api.setCalendar(id, shifts) : api.removeCalendar(id)), '교대를 저장했습니다.')} />
      <h3>계획된 정지</h3>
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
