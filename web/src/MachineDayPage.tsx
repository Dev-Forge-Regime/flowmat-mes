import { useCallback, useState } from 'react'
import { api, type MachineDays, type MachineFigures } from './api'
import { usePolled } from './hooks'
import { daysOf, lossName, notes, percent } from './machineday'
import { duration, number, today } from './work'

const CHOICES = [['yesterday', '어제'], ['today', '오늘'], ['week', '이번 주'], ['last-week', '지난주'], ['month', '이번 달'], ['last-month', '지난달']] as const
const time = (minutes: number) => duration(Math.round(minutes) * 60)
const date = (day: string) => new Date(`${day}T00:00:00`).toLocaleDateString('ko-KR', { month: 'numeric', day: 'numeric', weekday: 'short' })

/** What cost the machines the most time, then what each did with its planned time and the rates that follow. */
export function MachineDayPage({ projectId }: { projectId: string }) {
  const [choice, setChoice] = useState('yesterday')
  const readFirst = useCallback(async () => {
    const [yesterday, week] = await Promise.all([api.machineDays(projectId, ...daysOf('yesterday', today())), api.machineDays(projectId, ...daysOf('week', today()))])
    return { yesterday, week }
  }, [projectId])
  const read = useCallback(async () => ({ choice, days: await api.machineDays(projectId, ...daysOf(choice, today())) }), [projectId, choice])
  const first = usePolled(readFirst, 60)
  const { data, error } = usePolled(read, 60)
  const problem = first.error ?? error

  if (!first.data) return problem ? <p role="alert" className="error">{problem}</p> : <p className="empty">가동 시간을 읽는 중…</p>
  return (
    <div className="page">
      <h1>설비 가동</h1>
      {problem && <p role="alert" className="error">{problem} 마지막으로 읽은 내용입니다.</p>}
      {first.data.week.machines.length === 0 && first.data.yesterday.machines.length === 0 && <p className="empty">설비가 없습니다. 설비 화면에서 더하고 공정 순서의 단계에서 고르세요.</p>}
      <Losses title="어제 가장 많이 놓친 시간" of={first.data.yesterday} />
      <Losses title="이번 주 가장 많이 놓친 시간" of={first.data.week} />

      <section className="page" aria-label="설비마다">
        <div className="head">
          <h2>설비마다</h2>
          <div className="row">
            <label className="inline">기간
              <select value={CHOICES.some(([id]) => id === choice) ? choice : 'day'} onChange={(event) => setChoice(event.target.value)}>
                {CHOICES.map(([id, label]) => <option key={id} value={id}>{label}</option>)}
                {!CHOICES.some(([id]) => id === choice) && <option value="day">고른 날</option>}
              </select>
            </label>
            <label className="inline">하루<input type="date" max={today()} value={daysOf(choice, today())[1]} onChange={(event) => event.target.value && setChoice(event.target.value)} /></label>
          </div>
        </div>
        {/* Never the figures of other days under the chosen ones. */}
        {data?.choice !== choice ? <p className="muted">읽는 중…</p> : (
          <>
            {data.days.withoutMachine > 0 && <p className="unsent">설비를 정하지 않은 단계에서 한 작업 {data.days.withoutMachine}개는 여기에 없습니다. 공정 순서의 단계에서 설비를 고르세요.</p>}
            {data.days.machines.map((one) => <Machine key={one.equipmentId} machine={one} />)}
          </>
        )}
      </section>

      <details className="panel">
        <summary>어떻게 세나요?</summary>
        <ul className="stack">
          <li>계획 시간은 설비의 교대에서 쉬는 날과 계획된 정비를 뺀 시간입니다. 오늘은 지금까지만 셉니다.</li>
          <li>한 순간은 한 번만 셉니다. 설비 정지가 먼저이고, 다음이 작업, 작업 멈춤 순서입니다. 아무 기록도 없으면 "기록 없음"입니다.</li>
          <li>교대 밖은 누가 단추를 누른 데까지만 작업으로 셉니다. 켜 둔 채 간 시간은 세지 않고 따로 보여 줍니다.</li>
          <li>수량은 적은 날에 셉니다. 수량이나 작업 시간(표준)이 없으면 비워 두고, 짐작해서 채우지 않습니다.</li>
        </ul>
      </details>
    </div>
  )
}

function Losses({ title, of }: { title: string; of: MachineDays }) {
  const top = of.losses.slice(0, 5)
  const planned = of.machines.reduce((sum, one) => sum + (one.total.plannedMinutes ?? 0), 0)
  const unknown = of.machines.filter((one) => one.total.plannedMinutes === null).map((one) => one.equipmentName)
  return (
    <section className="panel stack" aria-label={title}>
      <h2>{title}</h2>
      {top.length > 0 && (
        <ol className="stack">
          {top.map((one, index) => (
            <li key={index}>
              <div className="head"><span><strong>{one.equipmentName}</strong> {lossName(one.kind, one.reason)}</span><strong className="num">{time(one.minutes)}</strong></div>
              <span className="meter" style={{ width: `${(one.minutes / (top[0]?.minutes ?? 1)) * 100}%` }} />
            </li>
          ))}
        </ol>
      )}
      {top.length === 0 && <p className="muted">{planned === 0 ? '계획한 시간이 없어 견줄 것이 없습니다.' : '놓친 시간이 없습니다.'}</p>}
      {planned > 0 && <p className="muted">모든 설비의 계획 시간 {time(planned)} 가운데입니다.</p>}
      {unknown.length > 0 && <p>교대가 없어 여기에 없는 설비: {unknown.join(', ')}</p>}
    </section>
  )
}

function Machine({ machine }: { machine: MachineDays['machines'][number] }) {
  const of = machine.total
  return (
    <article className="panel stack" aria-label={machine.equipmentName}>
      <h3>{machine.equipmentName}</h3>
      <dl className="figures">
        <Rate name="종합효율(OEE)" rate={of.oee} how="가동률 × 성능 × 품질" />
        <Rate name="가동률" rate={of.availability} how={of.plannedMinutes === null ? '계획 시간 모름' : `돌아간 ${time(of.runMinutes)} ÷ 계획 ${time(of.plannedMinutes)}`} />
        <Rate name="성능" rate={of.performance} how={`기준 ${of.standardMinutes === null ? '모름' : time(of.standardMinutes)} ÷ 작업 ${time(of.workedMinutes)}`} />
        <Rate name="품질" rate={of.quality} how={of.made.map((one) => `양품 ${number(one.good)} · 불량 ${number(one.defect)} ${one.unit}`).join(', ') || '수량 없음'} />
      </dl>
      {notes(of).map((one) => <p key={one} className="unsent">{one}</p>)}
      <Standing of={of} />
      {machine.days.length > 1 && <Days machine={machine} />}
    </article>
  )
}

function Rate({ name, rate, how }: { name: string; rate: number | null; how: string }) {
  return <div><dt>{name}</dt><dd>{percent(rate)}<span className="sum">{how}</span></dd></div>
}

/** Where the time went: what ran and what stood add up to the plan. What is outside it stands apart. */
function Standing({ of }: { of: MachineFigures }) {
  const byClock = of.standing.filter((one) => one.clockMinutes > 0)
  return (
    <>
      {of.plannedMinutes !== null && of.plannedMinutes > 0 && (
        <table>
          <thead><tr><th>계획 시간이 간 곳</th><th className="num">시간</th><th className="num">번</th></tr></thead>
          <tbody>
            <tr><th scope="row">돌아감</th><td className="num">{time(of.runMinutes)}</td><td /></tr>
            {of.standing.filter((one) => one.minutes > 0).map((one) => (
              <tr key={`${one.kind} ${one.reason}`}><th scope="row" className="wrap">{lossName(one.kind, one.reason)}</th><td className="num">{time(one.minutes)}</td><td className="num">{one.times}</td></tr>
            ))}
            <tr><th scope="row">계획</th><td className="num"><strong>{time(of.plannedMinutes)}</strong></td><td /></tr>
          </tbody>
        </table>
      )}
      {(of.clockRunMinutes > 0 || byClock.length > 0) && (
        <p>교대가 없는 날(밤까지 시계로 셈): {[of.clockRunMinutes > 0 && `돌아감 ${time(of.clockRunMinutes)}`, ...byClock.map((one) => `${lossName(one.kind, one.reason)} ${time(one.clockMinutes)}`)].filter(Boolean).join(' · ')}</p>
      )}
      {of.outsideMinutes > 0 && <p>교대 밖에 작업한 시간 {time(of.outsideMinutes)}. 가동률에는 들어가지 않습니다.</p>}
      {of.unconfirmedMinutes > 0 && <p>교대 밖에 켜 둔 채 아무도 누르지 않은 시간 {time(of.unconfirmedMinutes)}. 세지 않았습니다.</p>}
      {of.maintenanceMinutes > 0 && <p>계획된 정비 {time(of.maintenanceMinutes)}은 계획 시간에서 뺐습니다.</p>}
    </>
  )
}

function Days({ machine }: { machine: MachineDays['machines'][number] }) {
  return (
    <div className="scroll" role="region" aria-label={`${machine.equipmentName} 날마다`} tabIndex={0}>
      <table>
        <thead><tr><th>날</th><th className="num">계획</th><th className="num">돌아감</th><th className="num">가동률</th><th className="num">성능</th><th className="num">품질</th><th className="num">OEE</th><th>가장 많이 놓친 것</th></tr></thead>
        <tbody>
          {machine.days.map(({ day, figures: of }) => {
            const most = of.standing.find((one) => one.minutes > 0)
            return (
              <tr key={day}>
                <th scope="row">{date(day)}</th>
                <td className="num">{of.plannedMinutes === null ? '모름' : time(of.plannedMinutes)}</td>
                <td className="num">{time(of.runMinutes + of.clockRunMinutes)}</td>
                {[of.availability, of.performance, of.quality, of.oee].map((rate, index) => <td key={index} className="num">{percent(rate)}</td>)}
                <td>{most ? `${lossName(most.kind, most.reason)} ${time(most.minutes)}` : ''}</td>
              </tr>
            )
          })}
        </tbody>
      </table>
    </div>
  )
}
