import { useCallback, useState, type FormEvent } from 'react'
import { api, type Reason, type ReasonKind, type ReasonTotal } from './api'
import { messageOf, usePolled } from './hooks'
import { duration, number, today } from './work'

const KINDS: [ReasonKind, string, string[]][] = [
  ['pause', '멈춤', ['자재 없음', '설비 고장', '품목 바꿈', '품질 확인', '휴식']],
  ['defect', '불량', ['긁힘', '치수 벗어남', '조립 잘못', '자재 불량']],
]

/** What the week's pauses and defects add up to by reason, and the lists the operators pick from. */
export function ReasonPage({ projectId }: { projectId: string }) {
  const [days, setDays] = useState(7)
  const read = useCallback(async () => ({ list: await api.reasons(projectId), totals: await api.reasonTotals(projectId, today(1 - days), today()) }), [projectId, days])
  const { data, error, reload } = usePolled(read, 60)
  const [refusal, setRefusal] = useState<string | null>(null)

  async function put(kind: ReasonKind, entries: { name: string; active: boolean }[]) {
    setRefusal(null)
    try {
      for (const one of entries) await api.putReason({ projectId, kind, ...one })
    } catch (problem) {
      setRefusal(messageOf(problem))
    }
    await reload()
  }

  if (!data) return error ? <p role="alert" className="error">{error}</p> : <p className="empty">사유를 읽는 중…</p>
  return (
    <div className="page">
      <div className="head">
        <h1>멈춤과 불량의 사유</h1>
        <label className="inline">기간
          <select value={days} onChange={(event) => setDays(Number(event.target.value))}>
            <option value={1}>오늘</option><option value={7}>7일</option><option value={30}>30일</option>
          </select>
        </label>
      </div>
      {error && <p role="alert" className="error">{error} 마지막으로 읽은 내용입니다.</p>}
      {refusal && <p role="alert" className="error">{refusal}</p>}
      {KINDS.map(([kind, label, suggested]) => (
        <section key={kind} className="panel stack" aria-label={label}>
          <h2>{label}</h2>
          <Totals kind={kind} rows={kind === 'pause' ? data.totals.pauses : data.totals.defects} />
          <ReasonList kind={label} list={data.list.filter((one) => one.kind === kind)} suggested={suggested} onPut={(entries) => void put(kind, entries)} />
        </section>
      ))}
      <p className="muted">멈춘 시간은 멈춤을 누른 때부터 다시 시작하거나 끝낼 때까지입니다. 밤과 쉬는 시간도 들어갑니다.</p>
    </div>
  )
}

function Totals({ kind, rows }: { kind: ReasonKind; rows: ReasonTotal[] }) {
  if (rows.length === 0) return <p className="muted">이 기간에 기록이 없습니다.</p>
  const most = Math.max(...rows.map((one) => one.amount), 1)
  return (
    <table>
      <thead><tr><th>사유</th><th className="num">{kind === 'pause' ? '멈춘 시간' : '불량 수량'}</th><th className="num">번</th></tr></thead>
      <tbody>
        {rows.map((one) => (
          <tr key={one.reasonId ?? ''}>
            <th scope="row">{one.name ?? '사유 없음'}<span className="meter" style={{ width: `${Math.max(0, (one.amount / most) * 100)}%` }} /></th>
            <td className="num">{kind === 'pause' ? duration(one.amount * 60) : number(one.amount)}</td>
            <td className="num">{one.times}</td>
          </tr>
        ))}
      </tbody>
    </table>
  )
}

function ReasonList({ kind, list, suggested, onPut }: {
  kind: string; list: Reason[]; suggested: string[]; onPut: (entries: { name: string; active: boolean }[]) => void
}) {
  function add(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    const form = event.currentTarget
    onPut([{ name: String(new FormData(form).get('name')), active: true }])
    form.reset()
  }
  return (
    <details open={list.length === 0}>
      <summary>작업자가 고르는 목록 ({list.filter((one) => one.active).length}개)</summary>
      <div className="stack">
        <ul className="chips">
          {list.map((one) => (
            <li key={one.reasonId}>
              <button aria-pressed={one.active} onClick={() => onPut([{ name: one.name, active: !one.active }])}>{one.name}{one.active ? '' : ' (안 씀)'}</button>
            </li>
          ))}
        </ul>
        {list.length === 0 && <button onClick={() => onPut(suggested.map((name) => ({ name, active: true })))}>흔한 사유로 채우기: {suggested.join(', ')}</button>}
        <form className="row" onSubmit={add}>
          <input name="name" aria-label={`${kind} 사유 이름`} placeholder="새 사유" maxLength={50} required className="grow" />
          <button>더하기</button>
        </form>
      </div>
    </details>
  )
}
