import { useCallback, useState } from 'react'
import { api, type ActionType, type Disposition, type Ncr, type Severity } from './api'
import { FormDialog, textOf } from './FormDialog'
import { usePolled } from './hooks'
import { SEVERITY } from './RaiseNcr'
import { number, today } from './work'

const STATUS: Record<Ncr['status'], string> = { open: '열림', closed: '닫힘', cancelled: '취소' }
const DISPOSITION: Record<Disposition, string> = { pending: '정하지 않음', use_as_is: '그대로 사용', rework: '재작업', scrap: '폐기', return_to_supplier: '공급처에 반품' }
const ACTION: Record<ActionType, string> = { correction: '지금 것 고치기', corrective: '원인 없애기', preventive: '다른 곳 예방' }
const DONE = { open: '할 일', done: '끝남', cancelled: '취소' }

type Asking = { kind: 'change' | 'action' | 'close' | 'verify' | 'cancel'; ncr: Ncr } | { kind: 'complete' | 'drop'; ncr: Ncr; actionId: string; label: string }

/** Nonconformities: what went wrong, why, what happens to the product, what is done about it, and whether that worked. */
export function NcrList({ projectId, name, members }: { projectId: string; name: (userId: string) => string; members: string[] }) {
  const [status, setStatus] = useState<Ncr['status']>('open')
  const [q, setQ] = useState('')
  const read = useCallback(() => api.ncrs(projectId, status, q), [projectId, status, q])
  const { data, error, reload } = usePolled(read, 30)
  const [asking, setAsking] = useState<Asking | null>(null)
  const close = () => { setAsking(null); void reload() }

  return (
    <>
      <div className="row">
        <div className="chips" role="group" aria-label="부적합 상태">
          {(Object.keys(STATUS) as Ncr['status'][]).map((one) => <button key={one} aria-pressed={status === one} onClick={() => setStatus(one)}>{STATUS[one]}</button>)}
        </div>
        <input className="grow" type="search" aria-label="부적합 찾기" placeholder="번호, 제목, 품목, LOT" onKeyDown={(event) => { if (event.key === 'Enter') setQ(event.currentTarget.value.trim()) }}
          onBlur={(event) => setQ(event.target.value.trim())} />
      </div>
      {error && <p role="alert" className="error">{error}</p>}
      {data?.items.length === 0 && <p className="empty">{q ? '찾는 것이 없습니다.' : `${STATUS[status]} 상태인 부적합이 없습니다.`}</p>}
      <ul className="jobs">
        {data?.items.map((ncr) => (
          <li key={ncr.nonconformityId} className="panel stack">
            <div className="head">
              <h2>{ncr.ncrNo} {ncr.title} <span className={`badge ${ncr.severity === 'minor' ? 'ready' : 'late'}`}>{SEVERITY[ncr.severity]}</span></h2>
              {ncr.status === 'open' && (
                <div className="row">
                  <button onClick={() => setAsking({ kind: 'change', ncr })}>원인과 처리</button>
                  <button onClick={() => setAsking({ kind: 'action', ncr })}>조치 더하기</button>
                  <button className="primary" onClick={() => setAsking({ kind: 'close', ncr })}>닫기</button>
                  <button className="danger" onClick={() => setAsking({ kind: 'cancel', ncr })}>취소</button>
                </div>
              )}
              {ncr.status === 'closed' && !ncr.verificationResult && <button onClick={() => setAsking({ kind: 'verify', ncr })}>효과 확인</button>}
            </div>
            <p className="muted">
              {[ncr.itemCode, ncr.lotNo && `LOT ${ncr.lotNo}`, ncr.jobNo && `${ncr.jobNo}번 작업`, `${name(ncr.raisedBy)} ${ncr.raisedAt.slice(0, 10)}`].filter(Boolean).join(' · ')}
            </p>
            {ncr.description && <p>{ncr.description}</p>}
            <p>원인: {ncr.rootCause ?? '적지 않음'} · 제품 처리: {DISPOSITION[ncr.disposition]}</p>
            {ncr.defects.length > 0 && <p>불량: {ncr.defects.map((one) => `${one.defectType} ${number(one.quantity)}${one.resolved ? '(처리됨)' : ''}`).join(', ')}</p>}
            {ncr.actions.length > 0 && (
              <ul className="stack" aria-label={`${ncr.ncrNo} 조치`}>
                {ncr.actions.map((one) => (
                  <li key={one.correctiveActionId} className="head">
                    <span>
                      <span className={`badge ${one.status === 'done' ? 'done' : one.overdue ? 'late' : 'ready'}`}>{one.overdue ? '늦음' : DONE[one.status]}</span> {ACTION[one.actionType]}: {one.description}
                      <span className="muted">{one.ownerId && ` · ${name(one.ownerId)}`}{one.dueDate && ` · ${one.dueDate}까지`}{one.resultNote && ` · ${one.resultNote}`}</span>
                    </span>
                    {ncr.status === 'open' && one.status === 'open' && (
                      <span className="row">
                        <button aria-label={`${one.description} 끝냄`} onClick={() => setAsking({ kind: 'complete', ncr, actionId: one.correctiveActionId, label: one.description })}>끝냄</button>
                        <button aria-label={`${one.description} 취소`} onClick={() => setAsking({ kind: 'drop', ncr, actionId: one.correctiveActionId, label: one.description })}>취소</button>
                      </span>
                    )}
                  </li>
                ))}
              </ul>
            )}
            {ncr.closureNote && <p>{ncr.status === 'cancelled' ? '취소한 까닭' : '닫으며'}: {ncr.closureNote}</p>}
            {ncr.verificationResult && <p>{ncr.verificationResult === 'effective' ? '효과가 있었습니다.' : '효과가 없었습니다.'} {ncr.verificationNote}</p>}
            {!ncr.verificationResult && ncr.verificationDueDate && <p>{ncr.verificationOverdue && <span className="badge late">늦음</span>} {ncr.verificationDueDate}까지 효과 확인</p>}
          </li>
        ))}
      </ul>
      {data?.nextCursor && <p className="muted">최근 50건입니다. 나머지는 찾아서 보세요.</p>}
      {asking && <Ask asking={asking} name={name} members={members} onClose={close} />}
    </>
  )
}

function Ask({ asking, name, members, onClose }: { asking: Asking; name: (userId: string) => string; members: string[]; onClose: () => void }) {
  const { ncr } = asking
  const id = ncr.nonconformityId
  const no = ncr.ncrNo
  switch (asking.kind) {
    case 'change':
      return (
        <FormDialog title={`${no} 원인과 처리`} action="저장" onClose={onClose} onSend={(form) => api.changeNcr(id, {
          rootCause: textOf(form, 'cause') ?? '', disposition: textOf(form, 'disposition') as Disposition, severity: textOf(form, 'severity') as Severity,
        })}>
          <label>원인<input name="cause" maxLength={2000} defaultValue={ncr.rootCause ?? ''} autoFocus /></label>
          <label>제품 처리<select name="disposition" defaultValue={ncr.disposition}>{Object.entries(DISPOSITION).map(([value, label]) => <option key={value} value={value}>{label}</option>)}</select></label>
          <label>심각도<select name="severity" defaultValue={ncr.severity}>{Object.entries(SEVERITY).map(([value, label]) => <option key={value} value={value}>{label}</option>)}</select></label>
        </FormDialog>
      )
    case 'action':
      return (
        <FormDialog title={`${no} 조치 더하기`} action="더하기" onClose={onClose} onSend={(form) => api.addAction(id, {
          actionType: textOf(form, 'type') as ActionType, description: textOf(form, 'what') ?? '', ownerId: textOf(form, 'owner'), dueDate: textOf(form, 'due'),
        })}>
          <label>무엇을 하나요?<input name="what" maxLength={1000} required autoFocus /></label>
          <label>종류<select name="type">{Object.entries(ACTION).map(([value, label]) => <option key={value} value={value}>{label}</option>)}</select></label>
          <label>맡은 사람<select name="owner"><option value="">정하지 않음</option>{members.map((one) => <option key={one} value={one}>{name(one)}</option>)}</select></label>
          <label>언제까지<input name="due" type="date" /></label>
        </FormDialog>
      )
    case 'close':
      return (
        <FormDialog title={`${no} 닫기`} action="부적합 닫기" onClose={onClose} onSend={(form) => api.closeNcr(id, textOf(form, 'note'), textOf(form, 'due'))}>
          <p>원인과 제품 처리를 적고, 조치를 하나 이상 끝낸 뒤 닫습니다.</p>
          <label>메모<input name="note" maxLength={1000} autoFocus /></label>
          <label>효과를 확인할 날<input name="due" type="date" min={today()} /></label>
        </FormDialog>
      )
    case 'verify':
      return (
        <FormDialog title={`${no} 효과 확인`} action="저장" onClose={onClose} onSend={(form) => api.verifyNcr(id, textOf(form, 'result') as 'effective' | 'not_effective', textOf(form, 'note'))}>
          <p>한 번만 적을 수 있습니다.</p>
          <label>조치가 효과가 있었나요?<select name="result"><option value="effective">효과가 있었음</option><option value="not_effective">효과가 없었음</option></select></label>
          <label>무엇을 확인했나요?<input name="note" maxLength={1000} required autoFocus /></label>
        </FormDialog>
      )
    case 'cancel':
      return (
        <FormDialog title={`${no} 취소`} action="부적합 취소" danger onClose={onClose} onSend={(form) => api.cancelNcr(id, textOf(form, 'note') ?? '')}>
          <p>잘못 올린 것만 취소하세요. 열린 조치도 취소되고, 묶인 불량은 다시 올릴 수 있습니다.</p>
          <label>까닭<input name="note" maxLength={1000} required autoFocus /></label>
        </FormDialog>
      )
    default: {
      const done = asking.kind === 'complete'
      return (
        <FormDialog title={`${asking.label} ${done ? '끝냄' : '취소'}`} action={done ? '조치 끝냄' : '조치 취소'} danger={!done} onClose={onClose}
          onSend={(form) => api.finishAction(id, asking.actionId, done ? 'complete' : 'cancel', textOf(form, 'note') ?? '')}>
          <label>{done ? '무엇을 했나요?' : '까닭'}<input name="note" maxLength={1000} required autoFocus /></label>
        </FormDialog>
      )
    }
  }
}
