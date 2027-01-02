import { useCallback, useEffect, useState, type FormEvent } from 'react'
import { api, type CheckResult, type Job, type JobStep, type Press, type Reason, type StepCheck } from './api'
import { Checks } from './Checks'
import { Dialog } from './Dialog'
import { messageOf, usePolled, useStored } from './hooks'
import { HelpBar } from './Help'
import { useHelpCalls } from './helpcalls'
import { RaiseNcr } from './RaiseNcr'
import { useNames } from './names'
import { StopBar, useStops } from './Stops'
import { decided, useUnsent, type Unsent } from './unsent'
import { duration, nextOf, number, parseQuantity, placesOf, remaining, STATUS_LABEL, tasksOf, typeKey, workCentersOf, type Task } from './work'

const PRESS_LABEL: Record<Press['kind'], string> = { start: '시작', pause: '멈춤', report: '수량', finish: '완료', correct: '고침', reopen: '다시 열기' }

const KEYS = ['7', '8', '9', '4', '5', '6', '1', '2', '3', '.', '0', '지움']

/** The operator's screen: today's work at this terminal's work center, and large buttons for the one chosen. */
export function OperatorPage({ projectId, userId }: { projectId: string; userId: string }) {
  const read = useCallback(() => api.board(projectId), [projectId])
  const readReasons = useCallback(() => api.reasons(projectId), [projectId])
  // Without the list a press still goes, only with no reason.
  const reasons = (usePolled(readReasons, 300).data ?? []).filter((one) => one.active)
  const { data: jobs, error, reload, change } = usePolled(read, 15)
  const [workCenter, setWorkCenter] = useStored(`mes.workCenter.${projectId}`, '')
  const [chosen, setChosen] = useState<string | null>(null)
  const [asking, setAsking] = useState<'pause' | 'report' | 'finish' | null>(null)
  const [refusal, setRefusal] = useState<string | null>(null)
  const stops = useStops(projectId)
  const help = useHelpCalls(projectId)
  const readChecks = useCallback(() => api.machineChecks(projectId), [projectId])
  const readOrders = useCallback(() => api.machineOrders(projectId), [projectId])
  const orders = usePolled(readOrders, 15).data ?? []
  const nexts = nextOf(orders)
  const isNext = (step: JobStep) => step.equipmentId !== null && nexts.get(step.equipmentId)?.jobStepId === step.jobStepId
  const unchecked = (usePolled(readChecks, 60).data?.machines ?? []).filter((one) => one.state === 'waiting').map((one) => one.equipmentName)
  const { name } = useNames(projectId)
  const [reporting, setReporting] = useState(false)
  const [notice, setNotice] = useState<string | null>(null)
  const [busy, setBusy] = useState(false)
  const { waiting, send: sendKept } = useUnsent(projectId)
  // On a shared terminal the next person may find a press of the one before.
  const [confirming, setConfirming] = useState<Unsent | null>(null)

  async function send(one: Unsent) {
    setBusy(true)
    setRefusal(null)
    try {
      const job = await sendKept(one)
      change((now) => now && now.map((other) => (other.jobId === job.jobId ? job : other)))
    } catch (problem) {
      if (decided(problem)) {
        setRefusal(`${one.label}: ${messageOf(problem)}`)
        void reload()
      }
    } finally {
      setAsking(null)
      setBusy(false)
    }
  }

  const unsent = waiting.length > 0 && !busy && (
    <section className="unsent" role="alert" aria-label="보내지 못한 기록">
      <p><strong>서버가 받았는지 알 수 없는 기록입니다.</strong> 연결을 확인하고 다시 보내세요. 두 번 기록되지 않습니다.</p>
      {waiting.map((one) => (
        <div key={one.press.requestId} className="row">
          <span>{one.label}{one.userId !== userId && <strong> · {one.userId}의 기록</strong>}</span>
          <button className="primary big" onClick={() => (one.userId === userId ? void send(one) : setConfirming(one))}>다시 보내기</button>
        </div>
      ))}
      {confirming && (
        <Dialog title={`${confirming.userId}의 기록입니다`} onClose={() => setConfirming(null)}>
          <div className="stack">
            <p>{confirming.label}</p>
            <p>지금 보내면 {userId}의 이름으로 남습니다. {confirming.userId}의 이름으로 남기려면 그 사람이 로그인해 보내야 합니다.</p>
            <div className="row">
              <button className="big" autoFocus onClick={() => setConfirming(null)}>닫기</button>
              <button className="primary big" onClick={() => { setConfirming(null); void send(confirming) }}>{userId}의 이름으로 보내기</button>
            </div>
          </div>
        </Dialog>
      )}
    </section>
  )

  if (!jobs) return <div className="page">{unsent}{error ? <p role="alert" className="error">{error}</p> : <p className="empty">작업을 읽는 중…</p>}</div>

  const centers = workCentersOf(jobs)
  // A work center with nothing to do today keeps its place on this terminal.
  const shownCenters = workCenter && !centers.includes(workCenter) ? [...centers, workCenter] : centers
  const tasks = tasksOf(jobs, workCenter || null, placesOf(orders))
  const task = tasksOf(jobs, null).find((one) => one.step.jobStepId === chosen) ?? null
  const press = (kind: Press['kind'], goodQuantity?: number, defectQuantity?: number, reason?: Reason | null) => {
    if (!task) return
    const quantity = goodQuantity === undefined ? '' : ` 양품 ${number(goodQuantity)}, 불량 ${number(defectQuantity ?? 0)}`
    const because = reason ? ` (${reason.name})` : ''
    const label = `${task.job.jobNo}번 ${task.job.itemName} · ${task.step.stepName} ${PRESS_LABEL[kind]}${quantity}${because}`
    void send({ userId, stepId: task.step.jobStepId, press: { requestId: crypto.randomUUID(), kind, goodQuantity, defectQuantity, reasonId: reason?.reasonId ?? null }, label })
  }
  const check = (one: StepCheck, result: Omit<CheckResult, 'requestId' | 'checkId'>) => {
    if (!task) return
    const found = result.value !== null ? `${number(result.value)}${one.unit ? ` ${one.unit}` : ''}` : result.passed ? '맞음' : '이상 있음'
    void send({
      userId, stepId: task.step.jobStepId, press: { requestId: crypto.randomUUID(), checkId: one.checkId, ...result },
      label: `${task.job.jobNo}번 ${task.job.itemName} · ${task.step.stepName} 확인 ${one.checkName} ${found}`,
    })
  }
  const before = task?.step.status === 'ready' && task.step.equipmentId && !isNext(task.step) ? nexts.get(task.step.equipmentId) : undefined
  const missing = task?.step.checks.filter((one) => one.required && one.passed === null).length ?? 0
  // The next press of this step waits for the one before it: a finish must not overtake a start.
  const held = busy || waiting.some((one) => one.stepId === task?.step.jobStepId)

  return (
    <div className={task ? 'operator has-task' : 'operator'}>
      <h1>오늘의 작업</h1>
      {unchecked.length > 0 && !task && <p className="across unsent">오늘 점검하지 않은 설비: {unchecked.join(', ')} <a href="#/checks">점검하기</a></p>}
      {(unsent || refusal) && <div className="across stack">{unsent}{refusal && <p role="alert" className="error">{refusal}</p>}</div>}
      <section className="task-list" aria-label="오늘의 작업">
        <div className="chips" role="group" aria-label="작업장">
          {['', ...shownCenters].map((name) => (
            <button key={name} aria-pressed={workCenter === name} onClick={() => setWorkCenter(name)}>{name || '모두'}</button>
          ))}
        </div>
        {error && <p role="alert" className="error">{error} 마지막으로 읽은 내용입니다.</p>}
        {tasks.length === 0 && <p className="empty">오늘 할 작업이 없습니다. 작업은 반장이 현황 화면에서 만듭니다.</p>}
        <ul>
          {tasks.map((one) => (
            <li key={one.step.jobStepId}>
              <button className={`task ${one.step.status}`} aria-current={one.step.jobStepId === chosen ? 'true' : undefined}
                onClick={() => { setChosen(one.step.jobStepId); setRefusal(null); setNotice(null) }}>
                <span className={`badge ${one.step.status}`}>{STATUS_LABEL[one.step.status]}</span>
                {isNext(one.step) && <span className="badge next">다음</span>}
                {one.job.late && <span className="badge late">늦음</span>}
                <strong>{one.step.stepName}</strong>
                <span>{one.job.itemName}</span>
                <span className="muted">{one.job.jobNo}번 · {number(one.step.goodQuantity)} / {number(one.job.targetQuantity)} {one.job.unitCode}</span>
              </button>
            </li>
          ))}
        </ul>
      </section>

      {task && (
        <section className="task-detail panel" aria-label="고른 작업">
          <button className="back" onClick={() => setChosen(null)}>← 목록</button>
          <TaskDetail task={task} />
          {task.step.equipmentId && task.step.equipmentName && (
            <StopBar key={task.step.equipmentId} equipmentId={task.step.equipmentId} equipmentName={task.step.equipmentName} open={stops.openOf(task.step.equipmentId)}
              reasons={stops.reasons} name={name} onChanged={() => void stops.reload()} />
          )}
            {before && <p>반장이 정한 다음 작업은 {before.jobNo}번 {before.itemName} {before.stepName}입니다. 이 작업을 먼저 해도 됩니다.</p>}
            <div className="actions">
              {(task.step.status === 'ready' || task.step.status === 'paused') && (
                <button className="primary huge" disabled={held} onClick={() => press('start')}>{task.step.status === 'ready' ? '시작' : '다시 시작'}</button>
              )}
              {task.step.status === 'running' && <button className="huge" disabled={held} onClick={() => (reasons.some((one) => one.kind === 'pause') ? setAsking('pause') : press('pause'))}>멈춤</button>}
              {(task.step.status === 'running' || task.step.status === 'paused') && (
                <>
                  <button className="huge" disabled={held} onClick={() => setAsking('report')}>수량 적기</button>
                  <button className={task.step.status === 'running' ? 'primary huge' : 'huge'} disabled={held || missing > 0} onClick={() => setAsking('finish')}>완료</button>
                </>
              )}
              {task.step.status === 'done' && <p>끝난 작업입니다. 잘못 끝냈으면 반장이 현황 화면에서 다시 엽니다.</p>}
            </div>
          {missing > 0 && task.step.status !== 'ready' && <p>꼭 확인할 것이 {missing}개 남아 완료할 수 없습니다.</p>}
          {task.step.checks.length > 0 && <Checks key={task.step.jobStepId} checks={task.step.checks} open={task.step.status !== 'done'} held={held} onResult={check} />}
          <HelpBar key={`help ${task.step.jobStepId}`} place={task.step.equipmentName ?? task.step.workCenter ?? ''} equipmentId={task.step.equipmentId} jobStepId={task.step.jobStepId}
            help={help} stops={stops} name={name} userId={userId} />
          <div className="row"><button onClick={() => { setNotice(null); setReporting(true) }}>문제 알리기</button></div>
          {notice && <p role="status" className="notice">{notice}</p>}
          {reporting && (
            <RaiseNcr projectId={projectId} problem={{ title: '', description: `${task.job.jobNo}번 작업 · ${task.step.stepName}`, itemId: task.job.itemId, jobId: task.job.jobId, defectLogIds: [] }}
              onClose={() => setReporting(false)} onDone={(ncrNo) => setNotice(`${ncrNo}로 알렸습니다. 반장이 품질 화면에서 이어서 처리합니다.`)} />
          )}
          {asking === 'pause' && (
            <Dialog title="왜 멈추나요?" onClose={() => setAsking(null)}>
              <div className="stack">
                {reasons.filter((one) => one.kind === 'pause').map((one) => (
                  <button key={one.reasonId} className="big" disabled={busy} onClick={() => press('pause', undefined, undefined, one)}>{one.name}</button>
                ))}
                <div className="row">
                  <button onClick={() => setAsking(null)}>닫기</button>
                  <button disabled={busy} onClick={() => press('pause')}>사유 없이 멈춤</button>
                </div>
              </div>
            </Dialog>
          )}
          {(asking === 'report' || asking === 'finish') && (
            <QuantityDialog task={task} reasons={reasons.filter((one) => one.kind === 'defect')} finishing={asking === 'finish'} busy={busy} onClose={() => setAsking(null)}
              onSend={(good, defect, reason) => press(asking, good, defect, reason)} />
          )}
        </section>
      )}
    </div>
  )
}

function TaskDetail({ task }: { task: Task }) {
  const { job, step, previous } = task
  const worked = useWorked(job, step.jobStepId)
  return (
    <>
      <h2>{step.stepName} <span className={`badge ${step.status}`}>{STATUS_LABEL[step.status]}</span></h2>
      <p className="item">{job.itemName} <span className="muted">{job.itemCode} · {job.jobNo}번</span></p>
      <dl className="figures">
        <div><dt>목표</dt><dd>{number(job.targetQuantity)} {job.unitCode}</dd></div>
        <div><dt>양품</dt><dd>{number(step.goodQuantity)}</dd></div>
        <div><dt>불량</dt><dd>{number(step.defectQuantity)}</dd></div>
        <div><dt>일한 시간</dt><dd>{duration(worked)} <small className="muted">표준 {number(step.standardMinutes)}분</small></dd></div>
      </dl>
      <ul className="notes">
        {previous && <li>앞 단계 {previous.stepName}에서 양품 {number(previous.goodQuantity)} {job.unitCode}</li>}
        {(step.workCenter || step.equipmentName) && <li>{[step.workCenter, step.equipmentName].filter(Boolean).join(' · ')}</li>}
        {step.workCondition && <li>작업 조건: {step.workCondition}</li>}
        {job.note && <li>메모: {job.note}</li>}
      </ul>
    </>
  )
}

/** The worked time, counted on here between reads while the step runs. */
function useWorked(job: Job, stepId: string) {
  const step = job.steps.find((one) => one.jobStepId === stepId)!
  const [passed, setPassed] = useState(0)
  useEffect(() => {
    const since = Date.now()
    const count = () => setPassed(Math.floor((Date.now() - since) / 1000))
    const timer = window.setInterval(count, 1000)
    return () => {
      window.clearInterval(timer)
      setPassed(0)
    }
  }, [job, stepId])
  return step.workedSeconds + (step.status === 'running' ? passed : 0)
}

function QuantityDialog({ task, reasons, finishing, busy, onClose, onSend }: {
  task: Task; reasons: Reason[]; finishing: boolean; busy: boolean; onClose: () => void
  onSend: (good: number, defect: number, reason: Reason | null) => void
}) {
  const [good, setGood] = useState('')
  const [defect, setDefect] = useState('')
  const [field, setField] = useState<'good' | 'defect'>('good')
  const [error, setError] = useState<string | null>(null)
  const [reason, setReason] = useState<Reason | null>(null)
  const left = remaining(task)
  const set = field === 'good' ? setGood : setDefect

  function submit(event: FormEvent) {
    event.preventDefault()
    const [goodNumber, defectNumber] = [parseQuantity(good), parseQuantity(defect)]
    if (goodNumber === null || defectNumber === null) return setError('수량은 0 이상의 숫자로 적으세요.')
    const before = finishing ? task.step.goodQuantity + task.step.defectQuantity : 0
    if (goodNumber + defectNumber + before === 0) return setError('만든 수량을 적으세요.')
    onSend(goodNumber, defectNumber, defectNumber > 0 ? reason : null)
  }

  return (
    <Dialog title={finishing ? '작업 완료' : '수량 적기'} onClose={onClose}>
      <form className="stack" onSubmit={submit}>
        <p className="muted">
          이번에 만든 것만 적습니다. 지금까지 양품 {number(task.step.goodQuantity)}, 불량 {number(task.step.defectQuantity)} {task.job.unitCode}
        </p>
        <div className="quantity-fields">
          <label className={field === 'good' ? 'on' : ''}>양품
            <input inputMode="none" autoFocus value={good} placeholder="0" onFocus={() => setField('good')} onChange={(event) => setGood(event.target.value)} />
          </label>
          <label className={field === 'defect' ? 'on' : ''}>불량
            <input inputMode="none" value={defect} placeholder="0" onFocus={() => setField('defect')} onChange={(event) => setDefect(event.target.value)} />
          </label>
        </div>
        {left > 0 && <button type="button" onClick={() => setGood(String(left))}>양품에 남은 {number(left)} 모두</button>}
        <div className="pad" role="group" aria-label={`${field === 'good' ? '양품' : '불량'} 숫자판`}>
          {KEYS.map((key) => <button key={key} type="button" onClick={() => set((text) => typeKey(text, key))}>{key}</button>)}
        </div>
        {reasons.length > 0 && (parseQuantity(defect) ?? 0) > 0 && (
          <div className="chips" role="group" aria-label="불량 사유">
            {reasons.map((one) => (
              <button key={one.reasonId} type="button" aria-pressed={reason?.reasonId === one.reasonId}
                onClick={() => setReason(reason?.reasonId === one.reasonId ? null : one)}>{one.name}</button>
            ))}
          </div>
        )}
        {error && <p role="alert" className="error">{error}</p>}
        <div className="row">
          <button type="button" className="big" onClick={onClose}>닫기</button>
          <button className="primary big" disabled={busy}>{finishing ? '완료' : '적기'}</button>
        </div>
      </form>
    </Dialog>
  )
}
