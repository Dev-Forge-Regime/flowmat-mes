import { useCallback, useEffect, useState } from 'react'
import { api, type Job, type MachineOrder, type OrderedStep } from './api'
import { Dialog } from './Dialog'
import { messageOf, usePolled } from './hooks'
import { useNames } from './names'
import { when } from './ShiftEditor'
import { moved, number, STATUS_LABEL } from './work'

const nameOf = (one: OrderedStep) => `${one.jobNo}번 ${one.itemName} ${one.stepName}`

/** What each machine has to do, in the order a foreman gives it by hand. Read again whenever the board's jobs are. */
export function MachineOrders({ projectId, jobs }: { projectId: string; jobs: Job[] | null }) {
  const read = useCallback(() => api.machineOrders(projectId), [projectId])
  const { data, error, reload } = usePolled(read, 60)
  useEffect(() => {
    void Promise.resolve().then(reload)
  }, [jobs, reload])
  const { name } = useNames(projectId)
  const [editing, setEditing] = useState<MachineOrder | null>(null)

  if (!data?.length) return null
  return (
    <section className="page" aria-label="설비마다 할 순서">
      <h2>설비마다 할 순서</h2>
      {error && <p className="muted">순서를 새로 읽지 못했습니다. 마지막으로 읽은 내용입니다.</p>}
      <ul className="jobs">
        {data.map((one) => (
          <li key={one.equipmentId} className="panel stack" aria-label={`${one.equipmentName} 순서`}>
            <div className="head">
              <h3>{one.equipmentName}</h3>
              {one.steps.length > 1 && <button aria-label={`${one.equipmentName} 순서 바꾸기`} onClick={() => setEditing(one)}>순서 바꾸기</button>}
            </div>
            <p className="muted">{one.version > 0 && one.changedAt ? `${name(one.changedBy ?? '')} ${when(one.changedAt)}에 정함` : '아직 정하지 않아 날짜와 번호 순서입니다.'}</p>
            <ol className="stack">
              {one.steps.map((step, index) => (
                <li key={step.jobStepId}>
                  {index + 1}. <strong>{nameOf(step)}</strong> <span className={`badge ${step.status}`}>{STATUS_LABEL[step.status]}</span> <span className="muted">{number(step.targetQuantity)} {step.unitCode} · {step.workDate}</span>
                  {step.skips && <> <span className="badge late">앞의 것보다 먼저 하는 중</span></>}
                  {one.version > 0 && !step.ordered && <span className="muted"> · 순서를 정한 뒤에 옴</span>}
                </li>
              ))}
            </ol>
          </li>
        ))}
      </ul>
      {editing && <EditOrder order={editing} onClose={() => { setEditing(null); void reload() }} />}
    </section>
  )
}

/** Moves the steps up and down here, and sends the order once. What someone else did meanwhile is never written over. */
function EditOrder({ order, onClose }: { order: MachineOrder; onClose: () => void }) {
  const [steps, setSteps] = useState(order.steps)
  const [error, setError] = useState<string | null>(null)
  const [busy, setBusy] = useState(false)
  const [said, setSaid] = useState('')

  function move(from: number, to: number) {
    setSteps(moved(steps, from, to))
    setSaid(`${nameOf(steps[from]!)}, ${to + 1}번째`)
  }
  async function save() {
    setBusy(true)
    setError(null)
    try {
      await api.saveMachineOrder(order.equipmentId, order.version, steps.map((one) => one.jobStepId))
      onClose()
    } catch (problem) {
      setError(messageOf(problem))
      setBusy(false)
    }
  }

  return (
    <Dialog title={`${order.equipmentName} 순서`} onClose={onClose}>
      <div className="stack">
        <p className="muted">작업자에게 다음 할 일로 보입니다. 다른 작업을 먼저 하는 것을 막지는 않습니다.</p>
        <ol className="stack">
          {steps.map((one, index) => (
            <li key={one.jobStepId} className="stack">
              <span>{index + 1}. <strong>{nameOf(one)}</strong> <span className={`badge ${one.status}`}>{STATUS_LABEL[one.status]}</span> <span className="muted">{one.workDate}</span></span>
              <div className="row">
                <button disabled={index === 0} aria-label={`${nameOf(one)} 맨 위로`} onClick={() => move(index, 0)}>맨 위로</button>
                <button disabled={index === 0} aria-label={`${nameOf(one)} 위로`} onClick={() => move(index, index - 1)}>위로</button>
                <button disabled={index === steps.length - 1} aria-label={`${nameOf(one)} 아래로`} onClick={() => move(index, index + 1)}>아래로</button>
              </div>
            </li>
          ))}
        </ol>
        <p className="hidden" role="status">{said}</p>
        {error && <p role="alert" className="error">{error}</p>}
        <div className="row"><button onClick={onClose}>닫기</button><button className="primary" disabled={busy} onClick={() => void save()}>이 순서로 저장</button></div>
      </div>
    </Dialog>
  )
}
