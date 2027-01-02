import { useCallback, useEffect, useState, type FormEvent } from 'react'
import { api, type Job, type JobStep, type Press, type Reason, type Routing } from './api'
import { resultOf } from './Checks'
import { Dialog } from './Dialog'
import { HelpBoard } from './Help'
import { messageOf, usePolled } from './hooks'
import { WrongChecks } from './MachineCheckPage'
import { MachineOrders } from './MachineOrders'
import { RaiseNcr, type Problem } from './RaiseNcr'
import { duration, number, parseQuantity, STATUS_LABEL, today } from './work'

/** The foreman's screen: what runs, what is paused, what is late, and new jobs. */
export function BoardPage({ projectId, userId }: { projectId: string; userId: string }) {
  const [week, setWeek] = useState(false)
  const read = useCallback(() => api.board(projectId, week ? today(7) : undefined), [projectId, week])
  const { data: jobs, error, reload } = usePolled(read, 10)
  const readChecks = useCallback(() => api.machineChecks(projectId), [projectId])
  const checks = usePolled(readChecks, 30)
  const [adding, setAdding] = useState(false)
  const [cancelling, setCancelling] = useState<Job | null>(null)
  const [fixing, setFixing] = useState<{ job: Job; step: JobStep } | null>(null)

  const [raising, setRaising] = useState<Problem | null>(null)
  const [notice, setNotice] = useState<string | null>(null)

  const steps = (jobs ?? []).filter((job) => job.status === 'open').flatMap((job) => job.steps)
  const counts: [string, number][] = [
    ['하는 중', steps.filter((step) => step.status === 'running').length],
    ['멈춤', steps.filter((step) => step.status === 'paused').length],
    ['늦은 작업', (jobs ?? []).filter((job) => job.late).length],
    ['오늘 끝남', (jobs ?? []).filter((job) => job.status === 'done').length],
  ]
  const closed = () => { setAdding(false); setCancelling(null); setFixing(null); void reload() }

  return (
    <div className="page">
      <div className="head">
        <h1>진행 현황</h1>
        <button className="primary" onClick={() => setAdding(true)}>작업 만들기</button>
      </div>
      {notice && <p role="status" className="notice">{notice}</p>}
      <HelpBoard projectId={projectId} userId={userId} />
      <dl className="figures">{counts.map(([label, count]) => <div key={label}><dt>{label}</dt><dd>{count}</dd></div>)}</dl>
      {checks.error && !error && <p role="alert" className="error">설비 점검을 읽지 못했습니다. {checks.error}</p>}
      {checks.data && <WrongChecks projectId={projectId} checks={checks.data} onChanged={() => void checks.reload()} />}
      <label className="check"><input type="checkbox" checked={week} onChange={(event) => setWeek(event.target.checked)} /> 앞으로 7일 것도 보기</label>
      {error && <p role="alert" className="error">{error}{jobs && ' 마지막으로 읽은 내용입니다.'}</p>}
      {!jobs && !error && <p className="empty">작업을 읽는 중…</p>}
      {jobs?.length === 0 && <p className="empty">열린 작업이 없습니다. 작업을 만들면 작업자 화면에 나옵니다.</p>}
      <ul className="jobs">
        {jobs?.map((job) => (
          <li key={job.jobId} className="panel">
            <div className="head">
              <h2>
                {job.jobNo}번 {job.itemName} {job.late && <span className="badge late">늦음</span>}
                {job.status === 'done' && <span className="badge done">끝남</span>}
              </h2>
              {job.status === 'open' && <button className="danger" onClick={() => setCancelling(job)}>작업 취소</button>}
            </div>
            <p className="muted">{job.workDate} · 목표 {number(job.targetQuantity)} {job.unitCode}{job.note && ` · ${job.note}`}</p>
            <div className="scroll" role="region" aria-label={`${job.jobNo}번 단계`} tabIndex={0}>
              <table>
                <thead><tr><th>단계</th><th>상태</th><th className="num">양품</th><th className="num">불량</th><th className="num">일한 시간</th><th className="num">표준</th><th><span className="hidden">고치기</span></th></tr></thead>
                <tbody>
                  {job.steps.map((step) => (
                    <tr key={step.jobStepId}>
                      <th scope="row">{step.stepName} <small className="muted">{step.workCenter ?? step.equipmentName}</small></th>
                      <td><span className={`badge ${step.status}`}>{STATUS_LABEL[step.status]}</span></td>
                      <td className="num">{number(step.goodQuantity)}</td>
                      <td className="num">{number(step.defectQuantity)}</td>
                      <td className="num">{duration(step.workedSeconds)}</td>
                      <td className="num">{number(step.standardMinutes)}분</td>
                      <td>{step.status !== 'ready' && <button onClick={() => setFixing({ job, step })}>고치기</button>}</td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
            {job.steps.some((step) => step.checks.some((one) => one.passed === false)) && (
              <ul className="failed" aria-label={`${job.jobNo}번 이상`}>
                {job.steps.flatMap((step) => step.checks.filter((one) => one.passed === false).map((one) => (
                  <li key={`${step.jobStepId}${one.checkId}`}><span className="badge late">이상</span> {step.stepName} · {one.checkName}{resultOf(one)} · {one.checkedBy}{' '}
                    <button aria-label={`${step.stepName} ${one.checkName} 부적합 올리기`} onClick={() => { setNotice(null); setRaising({ title: `${step.stepName} ${one.checkName}${resultOf(one)}`.slice(0, 200), itemId: job.itemId, jobId: job.jobId, defectLogIds: [] }) }}>부적합 올리기</button>
                  </li>
                )))}
              </ul>
            )}
          </li>
        ))}
      </ul>
      <MachineOrders projectId={projectId} jobs={jobs} />
      {adding && <NewJob projectId={projectId} onClose={closed} />}
      {cancelling && <CancelJob job={cancelling} onClose={closed} />}
      {raising && <RaiseNcr projectId={projectId} problem={raising} onClose={() => setRaising(null)} onDone={(ncrNo) => setNotice(`${ncrNo}로 올렸습니다. 품질 화면에서 이어서 처리합니다.`)} />}
      {fixing && <FixStep {...fixing} projectId={projectId} onClose={closed} />}
    </div>
  )
}

function NewJob({ projectId, onClose }: { projectId: string; onClose: () => void }) {
  const [routings, setRoutings] = useState<Routing[] | null>(null)
  const [error, setError] = useState<string | null>(null)
  const [busy, setBusy] = useState(false)
  // The same number while this form is open: pressing again after a lost answer does not make a second job.
  const [requestId, setRequestId] = useState(() => crypto.randomUUID())

  useEffect(() => {
    api.routings(projectId).then(setRoutings, (problem: unknown) => setError(messageOf(problem)))
  }, [projectId])

  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    const form = new FormData(event.currentTarget)
    const targetQuantity = parseQuantity(String(form.get('quantity')))
    if (!targetQuantity) return setError('목표 수량은 0보다 큰 숫자로 적으세요.')
    setBusy(true)
    setError(null)
    try {
      await api.createJob({ requestId, projectId, itemId: String(form.get('item')), targetQuantity, workDate: String(form.get('day')), note: String(form.get('note')) || null })
      onClose()
    } catch (problem) {
      setError(messageOf(problem))
      setBusy(false)
    }
  }

  const ready = routings?.filter((one) => one.revisions.some((revision) => revision.status === 'approved'))
  return (
    <Dialog title="작업 만들기" onClose={onClose}>
      {/* What is typed after an answer was lost is another job. */}
      <form className="stack" onSubmit={submit} onChange={() => setRequestId(crypto.randomUUID())}>
        {ready?.length === 0 && <p>승인된 공정 순서가 있는 품목이 없습니다. <a href="#/routings">공정 순서</a>에서 먼저 승인하세요.</p>}
        <label>품목<select name="item" required>{ready?.map((one) => <option key={one.itemId} value={one.itemId}>{one.itemCode} {one.itemName} ({one.unitCode})</option>)}</select></label>
        <label>목표 수량<input name="quantity" inputMode="decimal" required /></label>
        <label>작업할 날<input name="day" type="date" defaultValue={today()} required /></label>
        <label>메모<input name="note" maxLength={500} /></label>
        {error && <p role="alert" className="error">{error}</p>}
        <div className="row"><button type="button" onClick={onClose}>닫기</button><button className="primary" disabled={busy || !ready?.length}>만들기</button></div>
      </form>
    </Dialog>
  )
}

function CancelJob({ job, onClose }: { job: Job; onClose: () => void }) {
  const [error, setError] = useState<string | null>(null)
  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    try {
      await api.cancelJob(job.jobId, String(new FormData(event.currentTarget).get('reason')))
      onClose()
    } catch (problem) {
      setError(messageOf(problem))
    }
  }
  return (
    <Dialog title={`${job.jobNo}번 작업 취소`} onClose={onClose}>
      <form className="stack" onSubmit={submit}>
        <p>작업자 화면에서 사라지고 되돌릴 수 없습니다. 적은 수량은 기록에 남습니다.</p>
        <label>취소하는 까닭<input name="reason" maxLength={500} required autoFocus /></label>
        {error && <p role="alert" className="error">{error}</p>}
        <div className="row"><button type="button" onClick={onClose}>닫기</button><button className="danger">작업 취소</button></div>
      </form>
    </Dialog>
  )
}

/** Puts a wrong quantity right by sending the difference, and opens a step that was finished by mistake. */
function FixStep({ projectId, job, step, onClose }: { projectId: string; job: Job; step: JobStep; onClose: () => void }) {
  const [reasons, setReasons] = useState<Reason[]>([])
  const [reasonId, setReasonId] = useState('')
  const [error, setError] = useState<string | null>(null)
  const [requestIds] = useState(() => ({ correct: crypto.randomUUID(), reopen: crypto.randomUUID() }))
  const [good, setGood] = useState(String(step.goodQuantity))
  const [defect, setDefect] = useState(String(step.defectQuantity))

  useEffect(() => {
    api.reasons(projectId).then((all) => setReasons(all.filter((one) => one.kind === 'defect')), (problem: unknown) => setError(messageOf(problem)))
  }, [projectId])

  async function send(press: Omit<Press, 'requestId'>, requestId: string) {
    try {
      await api.press(step.jobStepId, { ...press, requestId })
      onClose()
    } catch (problem) {
      setError(messageOf(problem))
    }
  }
  function submit(event: FormEvent) {
    event.preventDefault()
    const [goodNumber, defectNumber] = [parseQuantity(good), parseQuantity(defect)]
    if (goodNumber === null || defectNumber === null) return setError('수량은 0 이상의 숫자로 적으세요.')
    const difference = (to: number, from: number) => Number((to - from).toFixed(6))
    const defectChange = difference(defectNumber, step.defectQuantity)
    void send({ kind: 'correct', goodQuantity: difference(goodNumber, step.goodQuantity), defectQuantity: defectChange, reasonId: defectChange !== 0 && reasonId ? reasonId : null }, requestIds.correct)
  }
  return (
    <Dialog title={`${job.jobNo}번 ${step.stepName} 고치기`} onClose={onClose}>
      <form className="stack" onSubmit={submit}>
        <p className="muted">맞는 합계를 적으면 차이만큼 고친 기록이 남습니다.</p>
        <label>양품 합계<input inputMode="decimal" value={good} onChange={(event) => setGood(event.target.value)} /></label>
        <label>불량 합계<input inputMode="decimal" value={defect} onChange={(event) => setDefect(event.target.value)} /></label>
        {reasons.length > 0 && parseQuantity(defect) !== step.defectQuantity && (
          <label>어느 사유의 불량을 고치나요?
            <select value={reasonId} onChange={(event) => setReasonId(event.target.value)}>
              <option value="">사유 없음</option>
              {reasons.map((one) => <option key={one.reasonId} value={one.reasonId}>{one.name}</option>)}
            </select>
          </label>
        )}
        {error && <p role="alert" className="error">{error}</p>}
        <div className="row">
          <button type="button" onClick={onClose}>닫기</button>
          {step.status === 'done' && <button type="button" onClick={() => void send({ kind: 'reopen' }, requestIds.reopen)}>다시 열기</button>}
          <button className="primary">수량 고치기</button>
        </div>
      </form>
    </Dialog>
  )
}
