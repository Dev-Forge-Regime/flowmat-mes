import { useCallback, useState, type FormEvent } from 'react'
import { api, type Equipment, type Item, type Revision, type RevisionContent, type RevisionStatus, type Routing } from './api'
import { Dialog } from './Dialog'
import { messageOf, usePolled } from './hooks'
import { limitsOf, number, parseMeasured } from './work'

const STATUS: Record<RevisionStatus, string> = { draft: '초안', approved: '승인', retired: '폐기' }

const period = (from: string | null, to: string | null) => (from || to ? `${from ?? '처음'} ~ ${to ?? '계속'}` : '기간 제한 없음')

/** Items, the order in which each is made, and the approval of each revision. */
export function RoutingPage({ projectId }: { projectId: string }) {
  const read = useCallback(async () => ({
    items: await api.items(projectId), routings: await api.routings(projectId), equipment: await api.equipments(projectId),
  }), [projectId])
  const { data, error, reload } = usePolled(read, 60)
  const [revision, setRevision] = useState<Revision | null>(null)
  const [adding, setAdding] = useState(false)
  const [message, setMessage] = useState<{ text: string; bad: boolean } | null>(null)

  async function run(action: () => Promise<string | void>) {
    setMessage(null)
    try {
      const text = await action()
      if (text) setMessage({ text, bad: false })
    } catch (problem) {
      setMessage({ text: messageOf(problem), bad: true })
    }
    await reload()
  }
  const open = (revisionId: string) => run(async () => setRevision(await api.revision(revisionId)))

  if (!data) return error ? <p role="alert" className="error">{error}</p> : <p className="empty">공정 순서를 읽는 중…</p>

  const shown = message && <p role={message.bad ? 'alert' : 'status'} className={message.bad ? 'error' : 'notice'}>{message.text}</p>

  if (revision) {
    return (
      <div className="page">
        <button className="back always" onClick={() => { setRevision(null); setMessage(null); void reload() }}>← 품목 목록</button>
        {shown}
        {revision.status === 'draft'
          ? <DraftEditor key={`${revision.routingRevisionId}.${revision.version}`} revision={revision} items={data.items} equipment={data.equipment}
              onSaved={(saved, text) => { setRevision(saved); setMessage({ text, bad: false }) }}
              onDeleted={() => { setRevision(null); setMessage({ text: '초안을 지웠습니다.', bad: false }); void reload() }} />
          : <RevisionView revision={revision} onRetired={(retired) => { setRevision(retired); setMessage({ text: '폐기했습니다.', bad: false }) }} />}
      </div>
    )
  }

  const byItem = new Map(data.routings.map((one) => [one.itemId, one]))
  return (
    <div className="page">
      <div className="head">
        <h1>공정 순서</h1>
        <div className="row">
          <button onClick={() => void run(async () => {
            const done = await api.copyItems(projectId)
            return `품목 ${done.added}개를 더하고 ${done.changed}개를 고쳤습니다.${done.skipped.length ? ` 가져오지 않은 것: ${done.skipped.join(', ')}` : ''}`
          })}>FlowMat에서 품목 가져오기</button>
          <button onClick={() => setAdding(true)}>품목 더하기</button>
        </div>
      </div>
      {shown}
      {error && <p role="alert" className="error">{error} 마지막으로 읽은 내용입니다.</p>}
      {data.items.length === 0 && <p className="empty">품목이 없습니다. FlowMat에서 가져오거나 직접 더하세요.</p>}
      <ul className="jobs">
        {data.items.filter((item) => item.active || byItem.has(item.itemId)).map((item) => (
          <ItemRow key={item.itemId} item={item} routing={byItem.get(item.itemId)} onOpen={(id) => void open(id)}
            onStart={() => void run(async () => {
              const made = await api.createRouting(projectId, item.itemId)
              setRevision(await api.revision(made.revisions[0]!.routingRevisionId))
            })}
            onNew={(routing) => void run(async () => setRevision(await api.newRevision(routing.routingId, routing.currentRevisionId ?? routing.revisions[0]?.routingRevisionId ?? null)))} />
        ))}
      </ul>
      {adding && <AddItem projectId={projectId} onClose={() => { setAdding(false); void reload() }} />}
    </div>
  )
}

function ItemRow({ item, routing, onOpen, onStart, onNew }: {
  item: Item; routing?: Routing; onOpen: (revisionId: string) => void; onStart: () => void; onNew: (routing: Routing) => void
}) {
  return (
    <li className="panel">
      <div className="head">
        <h2>{item.itemName} <span className="muted">{item.itemCode} · {item.unitCode}{!item.active && ' · 안 씀'}</span></h2>
        {!routing && <button onClick={onStart}>공정 순서 만들기</button>}
        {routing && !routing.revisions.some((one) => one.status === 'draft') && <button onClick={() => onNew(routing)}>새 판 만들기</button>}
      </div>
      {routing && (
        <ul className="revisions">
          {routing.revisions.map((one) => (
            <li key={one.routingRevisionId}>
              <button onClick={() => onOpen(one.routingRevisionId)}>
                {one.revisionNo}판 <span className={`badge ${one.status}`}>{STATUS[one.status]}</span>
                {one.routingRevisionId === routing.currentRevisionId && <span className="badge running">오늘 쓰는 판</span>}
                <small className="muted">{period(one.effectiveFrom, one.effectiveTo)}</small>
              </button>
            </li>
          ))}
        </ul>
      )}
    </li>
  )
}

function AddItem({ projectId, onClose }: { projectId: string; onClose: () => void }) {
  const [error, setError] = useState<string | null>(null)
  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    const form = new FormData(event.currentTarget)
    try {
      await api.addItem({ projectId, itemCode: String(form.get('code')), itemName: String(form.get('name')), unitCode: String(form.get('unit')), lotManaged: form.get('lot') !== null })
      onClose()
    } catch (problem) {
      setError(messageOf(problem))
    }
  }
  return (
    <Dialog title="품목 더하기" onClose={onClose}>
      <form className="stack" onSubmit={submit}>
        <label>품목 코드<input name="code" maxLength={50} required autoFocus /></label>
        <label>품목 이름<input name="name" maxLength={200} required /></label>
        <label>단위<input name="unit" maxLength={30} defaultValue="EA" required /></label>
        <label className="check"><input name="lot" type="checkbox" /> LOT로 관리</label>
        {error && <p role="alert" className="error">{error}</p>}
        <div className="row"><button type="button" onClick={onClose}>닫기</button><button className="primary">더하기</button></div>
      </form>
    </Dialog>
  )
}

type DraftStep = {
  key: string; stepName: string; workCenter: string; equipmentId: string | null; equipmentName: string | null
  setupMinutes: string; runMinutes: string; workCondition: string; materials: { key: string; itemId: string; quantity: string }[]
  checks: DraftCheck[]
}

type DraftCheck = { key: string; checkName: string; measured: boolean; unit: string; lowerLimit: string; upperLimit: string; required: boolean }

const newKey = () => crypto.randomUUID()

function draftSteps(revision: Revision): DraftStep[] {
  return revision.steps.map((step) => ({
    key: newKey(), stepName: step.stepName, workCenter: step.workCenter ?? '', equipmentId: step.equipmentId, equipmentName: step.equipmentName,
    setupMinutes: String(step.setupMinutes), runMinutes: String(step.runMinutes), workCondition: step.workCondition ?? '',
    materials: step.materials.map((one) => ({ key: newKey(), itemId: one.itemId, quantity: String(one.quantity) })),
    checks: step.checks.map((one) => ({
      key: newKey(), checkName: one.checkName, measured: one.measured, unit: one.unit ?? '', lowerLimit: String(one.lowerLimit ?? ''),
      upperLimit: String(one.upperLimit ?? ''), required: one.required,
    })),
  }))
}

/** A number as it was typed; what is no number goes as it is, and the server names the field it refuses. */
const typed = (text: string) => (text.trim() === '' ? 0 : Number(text.replaceAll(',', '')))

function CheckFields({ label, check, onChange, onRemove }: { label: string; check: DraftCheck; onChange: (next: Partial<DraftCheck>) => void; onRemove: () => void }) {
  return (
    <div className="row" role="group" aria-label={label}>
      <input aria-label={`${label} 이름`} className="grow" placeholder="확인할 것" maxLength={200} required value={check.checkName} onChange={(event) => onChange({ checkName: event.target.value })} />
      <label className="check"><input type="checkbox" checked={check.required} onChange={(event) => onChange({ required: event.target.checked })} /> 꼭 확인</label>
      <label className="check"><input type="checkbox" checked={check.measured} onChange={(event) => onChange({ measured: event.target.checked })} /> 값을 잼</label>
      {check.measured && (
        <>
          <input aria-label={`${label} 단위`} className="short" placeholder="단위" maxLength={30} value={check.unit} onChange={(event) => onChange({ unit: event.target.value })} />
          <input aria-label={`${label} 아래 한계`} className="short" placeholder="아래 한계" value={check.lowerLimit} onChange={(event) => onChange({ lowerLimit: event.target.value })} />
          <input aria-label={`${label} 위 한계`} className="short" placeholder="위 한계" value={check.upperLimit} onChange={(event) => onChange({ upperLimit: event.target.value })} />
        </>
      )}
      <button type="button" aria-label={`${label} 빼기`} onClick={onRemove}>빼기</button>
    </div>
  )
}

function DraftEditor({ revision, items, equipment, onSaved, onDeleted }: {
  revision: Revision; items: Item[]; equipment: Equipment[]; onSaved: (saved: Revision, message: string) => void; onDeleted: () => void
}) {
  const [base, setBase] = useState(String(revision.baseQuantity))
  const [from, setFrom] = useState(revision.effectiveFrom ?? '')
  const [to, setTo] = useState(revision.effectiveTo ?? '')
  const [note, setNote] = useState(revision.note ?? '')
  const [steps, setSteps] = useState(() => draftSteps(revision))
  const [endEarlier, setEndEarlier] = useState(false)
  const [deleting, setDeleting] = useState(false)
  const [error, setError] = useState<string | null>(null)
  const [busy, setBusy] = useState(false)
  const materials = items.filter((item) => item.itemId !== revision.itemId && item.active)

  const change = (key: string, next: Partial<DraftStep>) => setSteps((all) => all.map((one) => (one.key === key ? { ...one, ...next } : one)))
  const move = (index: number, by: number) => setSteps((all) => {
    const next = [...all]
    next.splice(index + by, 0, ...next.splice(index, 1))
    return next
  })

  async function run(action: () => Promise<void>) {
    setBusy(true)
    setError(null)
    try {
      await action()
    } catch (problem) {
      setError(messageOf(problem))
      setBusy(false)
    }
  }

  function content(): RevisionContent {
    const numbers = [base, ...steps.flatMap((one) => [one.setupMinutes, one.runMinutes, ...one.materials.map((line) => line.quantity)])]
    if (numbers.some((text) => Number.isNaN(typed(text)))) throw new Error('시간과 수량은 숫자로 적으세요.')
    const limit = (text: string) => {
      const value = text.trim() === '' ? null : parseMeasured(text)
      if (text.trim() !== '' && value === null) throw new Error('확인의 한계는 숫자로 적으세요.')
      return value
    }
    return {
      expectedVersion: revision.version, baseQuantity: typed(base), effectiveFrom: from || null, effectiveTo: to || null, note: note || null,
      steps: steps.map((one) => ({
        stepName: one.stepName, workCenter: one.workCenter || null, equipmentId: one.equipmentId,
        setupMinutes: typed(one.setupMinutes), runMinutes: typed(one.runMinutes), workCondition: one.workCondition || null,
        materials: one.materials.map((line) => ({ itemId: line.itemId, quantity: typed(line.quantity) })),
        checks: one.checks.map((check) => ({
          checkName: check.checkName, measured: check.measured, required: check.required, unit: (check.measured && check.unit) || null,
          lowerLimit: check.measured ? limit(check.lowerLimit) : null, upperLimit: check.measured ? limit(check.upperLimit) : null,
        })),
      })),
    }
  }

  const save = () => api.saveRevision(revision.routingRevisionId, content())

  return (
    <form className="stack" onSubmit={(event) => { event.preventDefault(); void run(async () => onSaved(await save(), '저장했습니다.')) }}>
      <h1>{revision.itemName} {revision.revisionNo}판 <span className="badge draft">초안</span></h1>
      <div className="fields">
        <label>기준 수량({revision.unitCode})<input value={base} inputMode="decimal" onChange={(event) => setBase(event.target.value)} /></label>
        <label>시작하는 날<input type="date" value={from} onChange={(event) => setFrom(event.target.value)} /></label>
        <label>끝나는 날<input type="date" value={to} onChange={(event) => setTo(event.target.value)} /></label>
        <label>메모<input value={note} maxLength={1000} onChange={(event) => setNote(event.target.value)} /></label>
      </div>
      <p className="muted">작업 시간과 자재는 기준 수량 {base || 0} {revision.unitCode}을 만드는 만큼 적습니다. 준비 시간은 작업마다 한 번입니다.</p>
      <ol className="steps">
        {steps.map((step, index) => (
          <li key={step.key} className="panel stack">
            <fieldset>
              <legend>{index + 1}단계</legend>
              <div className="fields">
                <label>단계 이름<input value={step.stepName} maxLength={100} required onChange={(event) => change(step.key, { stepName: event.target.value })} /></label>
                <label>작업장<input value={step.workCenter} maxLength={100} onChange={(event) => change(step.key, { workCenter: event.target.value })} /></label>
                <label>설비
                  <select value={step.equipmentId ?? ''} onChange={(event) => change(step.key, { equipmentId: event.target.value || null })}>
                    <option value="">정하지 않음</option>
                    {equipment.filter((one) => one.equipmentStatus !== 'inactive' || one.equipmentId === step.equipmentId).map((one) => <option key={one.equipmentId} value={one.equipmentId}>{one.equipmentName}</option>)}
                    {step.equipmentId && !equipment.some((one) => one.equipmentId === step.equipmentId) && <option value={step.equipmentId}>{step.equipmentName} (지워짐)</option>}
                  </select>
                </label>
                <label>준비 시간(분)<input value={step.setupMinutes} inputMode="decimal" onChange={(event) => change(step.key, { setupMinutes: event.target.value })} /></label>
                <label>작업 시간(분)<input value={step.runMinutes} inputMode="decimal" onChange={(event) => change(step.key, { runMinutes: event.target.value })} /></label>
                <label className="wide">작업 조건<input value={step.workCondition} maxLength={1000} onChange={(event) => change(step.key, { workCondition: event.target.value })} /></label>
              </div>
              {step.materials.map((line, lineIndex) => (
                <div key={line.key} className="row">
                  <select aria-label={`${index + 1}단계 자재 ${lineIndex + 1}`} value={line.itemId}
                    onChange={(event) => change(step.key, { materials: step.materials.map((one) => (one.key === line.key ? { ...one, itemId: event.target.value } : one)) })}>
                    {items.filter((item) => materials.includes(item) || item.itemId === line.itemId).map((item) => <option key={item.itemId} value={item.itemId}>{item.itemCode} {item.itemName} ({item.unitCode})</option>)}
                  </select>
                  <input aria-label={`${index + 1}단계 자재 ${lineIndex + 1} 수량`} className="short" inputMode="decimal" value={line.quantity}
                    onChange={(event) => change(step.key, { materials: step.materials.map((one) => (one.key === line.key ? { ...one, quantity: event.target.value } : one)) })} />
                  <button type="button" aria-label={`${index + 1}단계 자재 ${lineIndex + 1} 빼기`} onClick={() => change(step.key, { materials: step.materials.filter((one) => one.key !== line.key) })}>빼기</button>
                </div>
              ))}
              {step.checks.map((check, checkIndex) => (
                <CheckFields key={check.key} label={`${index + 1}단계 확인 ${checkIndex + 1}`} check={check}
                  onChange={(next) => change(step.key, { checks: step.checks.map((one) => (one.key === check.key ? { ...one, ...next } : one)) })}
                  onRemove={() => change(step.key, { checks: step.checks.filter((one) => one.key !== check.key) })} />
              ))}
              <div className="row">
                <button type="button" onClick={() => change(step.key, { checks: [...step.checks, { key: newKey(), checkName: '', measured: false, unit: '', lowerLimit: '', upperLimit: '', required: true }] })}>확인 더하기</button>
                <button type="button" disabled={materials.length === 0} onClick={() => change(step.key, { materials: [...step.materials, { key: newKey(), itemId: materials[0]!.itemId, quantity: '1' }] })}>자재 더하기</button>
                <button type="button" disabled={index === 0} aria-label={`${index + 1}단계 위로`} onClick={() => move(index, -1)}>위로</button>
                <button type="button" disabled={index === steps.length - 1} aria-label={`${index + 1}단계 아래로`} onClick={() => move(index, 1)}>아래로</button>
                <button type="button" className="danger" aria-label={`${index + 1}단계 지우기`} onClick={() => setSteps((all) => all.filter((one) => one.key !== step.key))}>지우기</button>
              </div>
            </fieldset>
          </li>
        ))}
      </ol>
      <button type="button" onClick={() => setSteps((all) => [...all, { key: newKey(), stepName: '', workCenter: all.at(-1)?.workCenter ?? '', equipmentId: null, equipmentName: null, setupMinutes: '0', runMinutes: '0', workCondition: '', materials: [], checks: [] }])}>단계 더하기</button>
      <label className="check"><input type="checkbox" checked={endEarlier} onChange={(event) => setEndEarlier(event.target.checked)} /> 승인할 때 겹치는 앞 판을 이 판이 시작하기 전날에 끝냄</label>
      {error && <p role="alert" className="error">{error}</p>}
      <div className="row">
        <button className="primary" disabled={busy}>저장</button>
        <button type="button" disabled={busy} onClick={() => void run(async () => {
          const saved = await save()
          try {
            onSaved(await api.approve(saved.routingRevisionId, saved.version, endEarlier), '승인했습니다.')
          } catch (problem) {
            onSaved(saved, `저장했지만 승인하지 못했습니다. ${messageOf(problem)}`)
          }
        })}>저장하고 승인</button>
        <button type="button" className="danger" disabled={busy} onClick={() => setDeleting(true)}>초안 지우기</button>
      </div>
      {deleting && (
        <Dialog title="초안 지우기" onClose={() => setDeleting(false)}>
          <p>{revision.revisionNo}판 초안을 지웁니다. 되돌릴 수 없습니다.</p>
          <div className="row">
            <button type="button" autoFocus onClick={() => setDeleting(false)}>닫기</button>
            <button type="button" className="danger" onClick={() => { setDeleting(false); void run(async () => { await api.deleteRevision(revision.routingRevisionId, revision.version); onDeleted() }) }}>지우기</button>
          </div>
        </Dialog>
      )}
    </form>
  )
}

function RevisionView({ revision, onRetired }: { revision: Revision; onRetired: (retired: Revision) => void }) {
  const [retiring, setRetiring] = useState(false)
  const [error, setError] = useState<string | null>(null)
  async function retire(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    try {
      onRetired(await api.retire(revision.routingRevisionId, revision.version, String(new FormData(event.currentTarget).get('reason'))))
      setRetiring(false)
    } catch (problem) {
      setError(messageOf(problem))
    }
  }
  return (
    <>
      <div className="head">
        <h1>{revision.itemName} {revision.revisionNo}판 <span className={`badge ${revision.status}`}>{STATUS[revision.status]}</span></h1>
        {revision.status === 'approved' && <button className="danger" onClick={() => setRetiring(true)}>폐기</button>}
      </div>
      <p className="muted">
        {period(revision.effectiveFrom, revision.effectiveTo)} · 기준 수량 {number(revision.baseQuantity)} {revision.unitCode} · 승인 {revision.approvedBy}
        {revision.retireReason && ` · 폐기한 까닭: ${revision.retireReason}`}
      </p>
      <ol className="steps">
        {revision.steps.map((step, index) => (
          <li key={index} className="panel">
            <h2>{index + 1}. {step.stepName}</h2>
            <p>{[step.workCenter, step.equipmentName].filter(Boolean).join(' · ')} · 준비 {number(step.setupMinutes)}분 · 작업 {number(step.runMinutes)}분</p>
            {step.workCondition && <p>작업 조건: {step.workCondition}</p>}
            {step.checks.length > 0 && <p>확인: {step.checks.map((one) => [one.checkName, limitsOf(one), !one.required && '(선택)'].filter(Boolean).join(' ')).join(', ')}</p>}
            {step.materials.length > 0 && <p>자재: {step.materials.map((one) => `${one.itemName} ${number(one.quantity)} ${one.unitCode}`).join(', ')}</p>}
          </li>
        ))}
      </ol>
      {retiring && (
        <Dialog title={`${revision.revisionNo}판 폐기`} onClose={() => setRetiring(false)}>
          <form className="stack" onSubmit={retire}>
            <p>새 작업에 쓰지 못합니다. 이미 만든 작업은 이 판을 그대로 따릅니다.</p>
            <label>폐기하는 까닭<input name="reason" maxLength={500} required autoFocus /></label>
            {error && <p role="alert" className="error">{error}</p>}
            <div className="row"><button type="button" onClick={() => setRetiring(false)}>닫기</button><button className="danger">폐기</button></div>
          </form>
        </Dialog>
      )}
    </>
  )
}
