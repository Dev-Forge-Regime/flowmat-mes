import { useCallback, useState } from 'react'
import { api, type Reason, type Stop } from './api'
import { FormDialog, textOf } from './FormDialog'
import { usePolled } from './hooks'
import { when } from './ShiftEditor'
import { duration, today } from './work'

/** Typed and shown on the clock of this terminal; null when left empty. */
const instantOf = (form: FormData, name: string) => {
  const local = textOf(form, name)
  return local === null ? null : new Date(local).toISOString()
}

/** The stops of the last seven days and those that last, and the reasons to pick from. */
export function useStops(projectId: string) {
  const read = useCallback(() => api.stops(projectId, today(-6), today()), [projectId])
  const readReasons = useCallback(() => api.reasons(projectId), [projectId])
  const { data, error, reload } = usePolled(read, 15)
  const reasons = (usePolled(readReasons, 300).data ?? []).filter((one) => one.kind === 'stop' && one.active)
  const openOf = (equipmentId: string) => data?.stops.find((one) => one.equipmentId === equipmentId && one.endedAt === null && one.cancelledBy === null) ?? null
  return { data, error, reload, reasons, openOf }
}

/** Writes down that a machine stands still, since now or since a time. */
export function StopDialog({ equipmentId, equipmentName, reasons, onClose }: { equipmentId: string; equipmentName: string; reasons: Reason[]; onClose: () => void }) {
  return (
    <FormDialog title={`${equipmentName} 정지`} action="정지 적기" onClose={onClose} onSend={(form, requestId) => api.startStop({
      requestId, equipmentId, reasonId: textOf(form, 'reason'), note: textOf(form, 'note'), startedAt: instantOf(form, 'from'), endedAt: instantOf(form, 'to'),
    })}>
      {reasons.length > 0 && (
        <label>왜 멈췄나요?<select name="reason" autoFocus><option value="">사유 없음</option>{reasons.map((one) => <option key={one.reasonId} value={one.reasonId}>{one.name}</option>)}</select></label>
      )}
      <label>메모<input name="note" maxLength={500} /></label>
      <details>
        <summary>지금이 아니면 시각 적기</summary>
        <div className="stack">
          <label>멈춘 때<input name="from" type="datetime-local" /></label>
          <label>다시 돌아간 때(이미 끝났으면)<input name="to" type="datetime-local" /></label>
        </div>
      </details>
    </FormDialog>
  )
}

/** Whether the machine stands still, and the button that says it does or runs again. */
export function StopBar({ equipmentId, equipmentName, open, reasons, name, onChanged }: {
  equipmentId: string; equipmentName: string; open: Stop | null; reasons: Reason[]; name: (userId: string) => string; onChanged: () => void
}) {
  const [asking, setAsking] = useState<'start' | 'end' | null>(null)
  const close = () => { setAsking(null); onChanged() }
  return (
    <div className={open ? 'unsent' : 'row'}>
      {open && (
        <p>
          <strong>{equipmentName} 정지 중</strong> {when(open.startedAt)}부터{open.reasonName && ` · ${open.reasonName}`}{open.note && ` · ${open.note}`} · {name(open.startedBy)}
          {/* Nobody leaves a machine half a day without a word: more often the end was not pressed. */}
          {open.minutes > 12 * 60 && <> · 오래됐습니다. 이미 끝났으면 끝난 때를 적어 끝내세요.</>}
        </p>
      )}
      <div className="row">
        {open ? <button className="primary big" onClick={() => setAsking('end')}>{equipmentName} 다시 돌아감</button> : <button onClick={() => setAsking('start')}>{equipmentName} 정지</button>}
      </div>
      {asking === 'start' && <StopDialog equipmentId={equipmentId} equipmentName={equipmentName} reasons={reasons} onClose={close} />}
      {asking === 'end' && open && (
        <FormDialog title={`${equipmentName} 다시 돌아감`} action="정지 끝내기" onClose={close} onSend={(form) => api.endStop(open.stopId, instantOf(form, 'to'))}>
          <p>{when(open.startedAt)}부터 정지였습니다. 지금 끝났으면 그대로 누르세요.</p>
          <label>다른 때 끝났으면 그 시각<input name="to" type="datetime-local" /></label>
        </FormDialog>
      )}
    </div>
  )
}

/** A machine's stops of the last seven days: who said what and when, and the time each counts for. */
export function StopList({ stops, name, onChanged }: { stops: Stop[]; name: (userId: string) => string; onChanged: () => void }) {
  const [cancelling, setCancelling] = useState<Stop | null>(null)
  return (
    <>
      <h3>정지 기록 (최근 7일)</h3>
      {stops.length === 0 && <p className="muted">없습니다.</p>}
      <ul className="stack">
        {stops.map((one) => (
          <li key={one.stopId} className="head">
            <span className={one.cancelledBy ? 'muted' : undefined}>
              {when(one.startedAt)} ~ {one.endedAt ? when(one.endedAt) : '정지 중'} · {one.reasonName ?? '사유 없음'}{one.note && ` · ${one.note}`}
              {!one.cancelledBy && ` · ${duration(one.minutes * 60)}`}{!one.cancelledBy && one.leftOutMinutes >= 1 && ` (교대 밖 ${duration(one.leftOutMinutes * 60)} 뺌)`}
              <span className="muted">
                {' '}· {name(one.startedBy)} 적음{one.endedBy && one.endRecordedAt && `, ${name(one.endedBy)} ${when(one.endRecordedAt)}에 끝냄`}
                {one.cancelledBy && ` · 취소됨(${name(one.cancelledBy)}: ${one.cancelReason})`}
              </span>
            </span>
            {!one.cancelledBy && <button aria-label={`${when(one.startedAt)} 정지 취소`} onClick={() => setCancelling(one)}>취소</button>}
          </li>
        ))}
      </ul>
      {cancelling && (
        <FormDialog title="정지 취소" action="정지 취소" danger onClose={() => { setCancelling(null); onChanged() }} onSend={(form) => api.cancelStop(cancelling.stopId, textOf(form, 'why') ?? '')}>
          <p>{when(cancelling.startedAt)} ~ {cancelling.endedAt ? when(cancelling.endedAt) : '정지 중'}. 기록은 남고 시간에는 들어가지 않습니다. 시각이 틀렸으면 취소하고 다시 적으세요.</p>
          <label>까닭<input name="why" maxLength={500} required autoFocus /></label>
        </FormDialog>
      )}
    </>
  )
}
