import { useCallback, useEffect, useState } from 'react'
import { api, type Defect, type Inspection, type Item, type Job, type Lot, type Severity, type Standard } from './api'
import { FormDialog, textOf } from './FormDialog'
import { messageOf, usePolled } from './hooks'
import { RaiseNcr, SEVERITY } from './RaiseNcr'
import { when } from './ShiftEditor'
import { limitsOf, number, parseMeasured } from './work'

const HOLD = { waiting: 'LOT 격리 못 보냄', held: 'LOT 격리됨', refused: 'LOT 격리 거절됨' }

const about = (one: { itemCode: string | null; itemName: string | null; lotNo: string | null; jobNo: number | null }) =>
  [one.itemCode && `${one.itemCode} ${one.itemName}`, one.lotNo && `LOT ${one.lotNo}`, one.jobNo && `${one.jobNo}번 작업`].filter(Boolean).join(' · ')

export const limits = (one: { inspectionType: string; standardMin: number | null; standardMax: number | null; unit: string | null }) =>
  limitsOf({ checkName: one.inspectionType, measured: true, unit: one.unit, lowerLimit: one.standardMin, upperLimit: one.standardMax, required: false })

export function Inspections({ projectId, name, onRecorded }: { projectId: string; name: (userId: string) => string; onRecorded: () => void }) {
  const read = useCallback(() => api.inspections(projectId), [projectId])
  const { data, error, reload } = usePolled(read, 30)
  const [adding, setAdding] = useState(false)
  return (
    <>
      <div className="row"><button className="primary" onClick={() => setAdding(true)}>검사 적기</button></div>
      {error && <p role="alert" className="error">{error}</p>}
      {data?.items.length === 0 && <p className="empty">적은 검사가 없습니다.</p>}
      <ul className="jobs">{data?.items.map((one) => <InspectionRow key={one.inspectionId} one={one} name={name} />)}</ul>
      {data?.nextCursor && <p className="muted">최근 50건입니다.</p>}
      {adding && <NewInspection projectId={projectId} onClose={() => { setAdding(false); void reload(); onRecorded() }} />}
    </>
  )
}

function InspectionRow({ one, name }: { one: Inspection; name: (userId: string) => string }) {
  const range = limits(one)
  return (
    <li className="panel">
      <span className={`badge ${one.resultStatus === 'pass' ? 'done' : 'late'}`}>{one.resultStatus === 'pass' ? '합격' : '불합격'}</span>{' '}
      <strong>{one.inspectionType}</strong>{one.measuredValue !== null && ` ${number(one.measuredValue)}${one.unit ? ` ${one.unit}` : ''}`}{range && <span className="muted"> (기준 {range})</span>}
      {one.hold && <> <span className={`badge ${one.hold.status === 'held' ? 'done' : 'late'}`}>{HOLD[one.hold.status]}</span></>}
      <p className="muted">{about(one)} · {name(one.inspectedBy)} {when(one.inspectedAt)}{one.note && ` · ${one.note}`}</p>
    </li>
  )
}

/** What a record is about: a job, or an item, and a LOT of it. FlowMat keeps the LOTs. */
function useSubject(projectId: string) {
  const [jobs, setJobs] = useState<Job[]>([])
  const [items, setItems] = useState<Item[]>([])
  const [lots, setLots] = useState<Lot[]>([])
  const [jobId, setJobId] = useState('')
  const [itemId, setItemId] = useState('')
  const [lotId, setLotId] = useState('')
  const [problem, setProblem] = useState<string | null>(null)
  const item = items.find((one) => one.itemId === itemId)

  useEffect(() => {
    Promise.all([api.board(projectId), api.items(projectId)]).then(([open, all]) => { setJobs(open); setItems(all) }, (error: unknown) => setProblem(messageOf(error)))
  }, [projectId])
  useEffect(() => {
    let dropped = false
    // Only FlowMat's own items have LOTs there.
    const ask = item?.source === 'flowmat' && item.lotManaged ? api.lots(projectId, item.itemId) : Promise.resolve([])
    ask.then((all) => { if (!dropped) setLots(all.filter((one) => one.lotStatus !== 'closed')) }, (error: unknown) => { if (!dropped) setProblem(messageOf(error)) })
    return () => { dropped = true }
  }, [projectId, item])

  const fields = (
    <>
      {problem && <p role="alert" className="error">{problem}</p>}
      <label>작업
        <select value={jobId} onChange={(event) => { setJobId(event.target.value); setItemId(jobs.find((one) => one.jobId === event.target.value)?.itemId ?? itemId); setLotId('') }}>
          <option value="">작업과 상관없음</option>
          {jobs.map((one) => <option key={one.jobId} value={one.jobId}>{one.jobNo}번 {one.itemName}</option>)}
        </select>
      </label>
      <label>품목
        <select value={itemId} required onChange={(event) => { setItemId(event.target.value); setLotId('') }}>
          <option value="">고르세요</option>
          {items.map((one) => <option key={one.itemId} value={one.itemId}>{one.itemCode} {one.itemName}</option>)}
        </select>
      </label>
      {lots.length > 0 && (
        <label>LOT
          <select aria-label="LOT" value={lotId} onChange={(event) => setLotId(event.target.value)}>
            <option value="">정하지 않음</option>
            {lots.map((one) => <option key={one.lotId} value={one.lotId}>{one.lotNo}{one.lotStatus === 'quarantined' && ' (격리됨)'}</option>)}
          </select>
        </label>
      )}
    </>
  )
  return { fields, jobId: jobId || null, itemId: itemId || null, lotId: lotId || null, unit: item?.unitCode ?? '' }
}

function NewInspection({ projectId, onClose }: { projectId: string; onClose: () => void }) {
  const subject = useSubject(projectId)
  const [standards, setStandards] = useState<Standard[]>([])
  const [standardId, setStandardId] = useState('')
  useEffect(() => {
    api.standards(projectId).then((all) => setStandards(all.filter((one) => one.active)), () => {})
  }, [projectId])
  const fitting = standards.filter((one) => one.itemId === subject.itemId)
  const standard = fitting.find((one) => one.standardId === standardId)
  const range = standard && limits(standard)

  return (
    <FormDialog title="검사 적기" action="적기" onClose={onClose} onSend={async (form, requestId) => {
      const typed = textOf(form, 'value')
      const measuredValue = typed === null ? null : parseMeasured(typed)
      if (typed !== null && measuredValue === null) throw new Error('잰 값을 숫자로 적으세요.')
      if (range && measuredValue === null) throw new Error('이 기준은 값을 재야 합니다.')
      // The limits decide, as the service does.
      const result = range && measuredValue !== null && standard
        ? (measuredValue >= (standard.standardMin ?? -Infinity) && measuredValue <= (standard.standardMax ?? Infinity) ? 'pass' : 'fail')
        : (textOf(form, 'result') as 'pass' | 'fail')
      await api.inspect({
        requestId, projectId, jobId: subject.jobId, lotId: subject.lotId, itemId: subject.itemId, standardId: standard?.standardId ?? null,
        inspectionType: standard?.inspectionType ?? textOf(form, 'type') ?? '', measuredValue, result, note: textOf(form, 'note'),
        quarantineLot: result === 'fail' && subject.lotId !== null && form.get('hold') !== null,
      })
    }}>
      {subject.fields}
      {fitting.length > 0 && (
        <label>검사 기준
          <select value={standard?.standardId ?? ''} onChange={(event) => setStandardId(event.target.value)}>
            <option value="">기준 없이</option>
            {fitting.map((one) => <option key={one.standardId} value={one.standardId}>{one.inspectionType} {limits(one)}</option>)}
          </select>
        </label>
      )}
      {!standard && <label>무엇을 검사했나요?<input name="type" maxLength={50} required /></label>}
      <label>잰 값{standard?.unit && ` (${standard.unit})`}<input name="value" inputMode="text" required={Boolean(range)} /></label>
      {!range && <label>결과<select name="result"><option value="pass">합격</option><option value="fail">불합격</option></select></label>}
      {subject.lotId && <label className="check"><input name="hold" type="checkbox" defaultChecked /> 불합격이면 이 LOT를 쓰지 못하게 격리</label>}
      <label>메모<input name="note" maxLength={2000} /></label>
    </FormDialog>
  )
}

export function Defects({ projectId, name, onRaised }: { projectId: string; name: (userId: string) => string; onRaised: (ncrNo: string) => void }) {
  const read = useCallback(async () => {
    const [defects, links] = await Promise.all([api.openDefects(projectId), api.defectLinks(projectId)])
    return { defects, on: new Map(links.map((one) => [one.defectLogId, one.ncrNo])) }
  }, [projectId])
  const { data, error, reload } = usePolled(read, 30)
  const [adding, setAdding] = useState(false)
  const [resolving, setResolving] = useState<Defect | null>(null)
  const [picked, setPicked] = useState<string[]>([])
  const [raising, setRaising] = useState(false)
  const chosen = data?.defects.filter((one) => picked.includes(one.defectLogId) && !data.on.has(one.defectLogId)) ?? []

  return (
    <>
      <div className="row">
        <button className="primary" onClick={() => setAdding(true)}>불량 적기</button>
        <button disabled={chosen.length === 0} onClick={() => setRaising(true)}>고른 {chosen.length}건으로 부적합 올리기</button>
      </div>
      {error && <p role="alert" className="error">{error}</p>}
      {data?.defects.length === 0 && <p className="empty">처리하지 않은 불량이 없습니다.</p>}
      <ul className="jobs">
        {data?.defects.map((one) => (
          <li key={one.defectLogId} className="panel head">
            <div>
              <strong>{one.defectType}</strong> {number(one.quantity)} {one.unit} <span className={`badge ${one.severity === 'minor' ? 'ready' : 'late'}`}>{SEVERITY[one.severity]}</span>
              <p className="muted">{about(one)} · {name(one.loggedBy)} {when(one.loggedAt)}{one.reason && ` · ${one.reason}`}</p>
            </div>
            <div className="row">
              {data.on.has(one.defectLogId) ? <span>{data.on.get(one.defectLogId)}</span> : (
                <label className="check"><input type="checkbox" checked={picked.includes(one.defectLogId)} aria-label={`${one.defectType} 고르기`}
                  onChange={(event) => setPicked((all) => (event.target.checked ? [...all, one.defectLogId] : all.filter((id) => id !== one.defectLogId)))} /> 고르기</label>
              )}
              <button aria-label={`${one.defectType} 처리`} onClick={() => setResolving(one)}>처리</button>
            </div>
          </li>
        ))}
      </ul>
      {adding && <NewDefect projectId={projectId} onClose={() => { setAdding(false); void reload() }} />}
      {resolving && (
        <FormDialog title={`${resolving.defectType} 처리`} action="처리함" onClose={() => { setResolving(null); void reload() }} onSend={(form) => api.resolveDefect(resolving.defectLogId, textOf(form, 'done') ?? '')}>
          <p>기록만 남깁니다. 재고를 폐기하려면 FlowMat에서 하세요.</p>
          <label>무엇을 했나요?<input name="done" maxLength={2000} required autoFocus /></label>
        </FormDialog>
      )}
      {raising && (
        <RaiseNcr projectId={projectId} problem={{ title: chosen.map((one) => one.defectType).join(', ').slice(0, 200), itemId: null, jobId: null, defectLogIds: chosen.map((one) => one.defectLogId) }}
          onClose={() => { setRaising(false); void reload() }} onDone={(ncrNo) => { setPicked([]); onRaised(ncrNo) }} />
      )}
    </>
  )
}

function NewDefect({ projectId, onClose }: { projectId: string; onClose: () => void }) {
  const subject = useSubject(projectId)
  return (
    <FormDialog title="불량 적기" action="적기" onClose={onClose} onSend={async (form, requestId) => {
      const quantity = parseMeasured(textOf(form, 'quantity') ?? '')
      if (quantity === null || quantity <= 0) throw new Error('불량 수량은 0보다 큰 숫자로 적으세요.')
      await api.addDefect({
        requestId, projectId, jobId: subject.jobId, lotId: subject.lotId, itemId: subject.itemId, defectType: textOf(form, 'type') ?? '', quantity,
        severity: textOf(form, 'severity') as Severity, reason: textOf(form, 'reason'),
      })
    }}>
      {subject.fields}
      <label>어떤 불량인가요?<input name="type" maxLength={50} required /></label>
      <label>수량{subject.unit && ` (${subject.unit})`}<input name="quantity" inputMode="decimal" required /></label>
      <label>심각도<select name="severity">{Object.entries(SEVERITY).map(([id, label]) => <option key={id} value={id}>{label}</option>)}</select></label>
      <label>까닭<input name="reason" maxLength={2000} /></label>
    </FormDialog>
  )
}
