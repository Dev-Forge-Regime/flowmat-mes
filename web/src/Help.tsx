import { useEffect, useRef, useState } from 'react'
import { api, type HelpCall, type HelpCalls, type HelpKind, type Reason, type Stop } from './api'
import { FormDialog, textOf } from './FormDialog'
import { fresh, KIND, since, useHelpCalls, waited, type Help } from './helpcalls'
import { messageOf } from './hooks'
import { useNames } from './names'
import { StopDialog } from './Stops'
import { duration, number } from './work'

const KINDS = Object.entries(KIND) as [HelpKind, string][]

/** Says that it is not known who waits, so that an empty list is not taken for nobody waiting. */
function Lost({ help: { lostSince: at, unknown } }: { help: Help }) {
  if (unknown) return <p className="error">아직 누가 부르는지 읽지 못해 모릅니다. 연결을 확인하세요.</p>
  return at === null ? null : <p className="error">연결이 끊겨 지금 누가 부르는지 알 수 없습니다. 마지막으로 읽은 때: {new Date(at).toLocaleTimeString('ko-KR', { hour: '2-digit', minute: '2-digit', hourCycle: 'h23' })}</p>
}

/** At a machine or a job: one press calls for help, and what was called for is shown with who is coming. */
export function HelpBar({ place, equipmentId, jobStepId, help, stops, name, userId }: {
  place: string; equipmentId: string | null; jobStepId: string | null; help: Help
  stops: { openOf: (equipmentId: string) => Stop | null; reasons: Reason[]; reload: () => Promise<void> }; name: (userId: string) => string; userId: string
}) {
  const [note, setNote] = useState('')
  const [said, setSaid] = useState<string | null>(null)
  const [error, setError] = useState<string | null>(null)
  const [busy, setBusy] = useState(false)
  const [stopping, setStopping] = useState(false)
  // The same press after a lost answer has the same number.
  const last = useRef<{ kind: HelpKind; note: string; requestId: string } | null>(null)
  const open = help.calls?.open.filter((one) => (equipmentId ? one.equipmentId === equipmentId : one.equipmentId === null && one.place === place)) ?? []

  async function press(kind: HelpKind) {
    if (last.current?.kind !== kind || last.current.note !== note) last.current = { kind, note, requestId: crypto.randomUUID() }
    setBusy(true)
    setError(null)
    setSaid(null)
    try {
      const { call, made } = await api.callForHelp({ requestId: last.current.requestId, kind, jobStepId, equipmentId: jobStepId ? null : equipmentId, note: note.trim() || null })
      last.current = null
      if (!made) setSaid(`${KIND[kind]}은(는) ${name(call.calledBy)}이(가) 이미 불렀습니다.${note.trim() ? ' 지금 적은 메모는 더해지지 않았습니다.' : ''}`)
      setNote('')
    } catch (problem) {
      setError(messageOf(problem))
    } finally {
      setBusy(false)
      void help.reload()
    }
  }
  async function withdraw(call: HelpCall) {
    setError(null)
    try {
      await api.withdrawHelpCall(call.callId)
    } catch (problem) {
      setError(messageOf(problem))
    }
    void help.reload()
  }

  return (
    <section className="stack" aria-label={`${place} 도움 부르기`}>
      <h3>도움 부르기</h3>
      <Lost help={help} />
      {open.length > 0 && help.calls && (
        <ul className="stack">
          {open.map((one) => (
            <li key={one.callId} className="unsent">
              <span><strong>{KIND[one.kind]} 부름</strong> · {since(one, help.calls!.today)}{one.note && ` · ${one.note}`} · {one.takenBy ? <strong>{name(one.takenBy)} 가는 중</strong> : '아직 아무도 답하지 않음'}</span>
              {one.calledBy === userId && <div className="row"><button aria-label={`${KIND[one.kind]} 부른 것 취소`} onClick={() => void withdraw(one)}>취소</button></div>}
            </li>
          ))}
        </ul>
      )}
      {open.length > 0 && equipmentId && !stops.openOf(equipmentId) && (
        <div className="row"><span>설비가 서 있나요? 부르기만 해서는 정지로 적히지 않습니다.</span><button onClick={() => setStopping(true)}>정지도 적기</button></div>
      )}
      <div className="calls">
        {KINDS.map(([kind, label]) => <button key={kind} disabled={busy} aria-pressed={open.some((one) => one.kind === kind)} onClick={() => void press(kind)}>{label} 부르기</button>)}
      </div>
      <label>부를 때 메모 (안 적어도 됩니다)<input maxLength={200} value={note} onChange={(event) => setNote(event.target.value)} /></label>
      {said && <p className="notice">{said}</p>}
      {error && <p role="alert" className="error">{error}</p>}
      {stopping && equipmentId && <StopDialog equipmentId={equipmentId} equipmentName={place} reasons={stops.reasons} onClose={() => { setStopping(false); void stops.reload() }} />}
    </section>
  )
}

/** On the foreman's board: who waits, the longest first, who goes there and what was done. */
export function HelpBoard({ projectId, userId }: { projectId: string; userId: string }) {
  const help = useHelpCalls(projectId)
  const { name } = useNames(projectId)
  const [error, setError] = useState<string | null>(null)
  const [closing, setClosing] = useState<HelpCall | null>(null)
  const sound = useSound(help.calls)
  const calls = help.calls

  async function act(work: () => Promise<unknown>) {
    setError(null)
    try {
      await work()
    } catch (problem) {
      setError(messageOf(problem))
    }
    void help.reload()
  }

  return (
    <section className="panel stack" aria-label="도움을 기다리는 곳">
      <div className="head">
        <h2>도움을 기다리는 곳 {!!calls?.open.length && <span className="badge late">{calls.open.length}</span>}</h2>
        <button aria-pressed={sound.on} onClick={sound.toggle}>{sound.on ? '소리 끄기' : '새로 부르면 소리 내기'}</button>
      </div>
      <Lost help={help} />
      {calls?.open.length === 0 && <p className="muted">지금 부르는 곳이 없습니다.</p>}
      <p className="hidden" aria-live="polite">{calls && calls.open.length > 0 ? `${calls.open.length}곳이 도움을 기다립니다.` : ''}</p>
      {calls && calls.open.length > 0 && (
        <ul className="stack">
          {calls.open.map((one) => (
            <li key={one.callId} className="head">
              <span>
                <span className={`badge ${one.takenBy ? 'running' : 'late'}`}>{KIND[one.kind]}</span> <strong>{one.place}</strong> {duration(waited(one, calls.readAt) * 60)}째{one.note && ` · ${one.note}`}
                <span className="muted"> · {since(one, calls.today)} {name(one.calledBy)}{one.jobNo !== null && ` · ${one.jobNo}번 ${one.itemName} ${one.stepName}`}</span>
                {one.takenBy && <> · <strong>{name(one.takenBy)} 가는 중</strong></>}
              </span>
              <span className="row">
                {!one.takenBy && <button className="primary" aria-label={`${one.place} ${KIND[one.kind]} 가는 중`} onClick={() => void act(() => api.takeHelpCall(one.callId))}>가는 중</button>}
                <button aria-label={`${one.place} ${KIND[one.kind]} 끝냄`} onClick={() => setClosing(one)}>끝냄</button>
                {one.calledBy === userId && <button aria-label={`${one.place} ${KIND[one.kind]} 부른 것 취소`} onClick={() => void act(() => api.withdrawHelpCall(one.callId))}>취소</button>}
              </span>
            </li>
          ))}
        </ul>
      )}
      {error && <p role="alert" className="error">{error}</p>}
      {calls && calls.week.length > 0 && (
        <details>
          <summary>이번 주에 답하는 데 걸린 시간</summary>
          <div className="scroll" role="region" aria-label="이번 주 부른 것" tabIndex={0}>
            <table>
              <thead><tr><th>무엇</th><th>어디</th><th className="num">부름</th><th className="num">답할 때까지 평균</th></tr></thead>
              <tbody>
                {calls.week.map((one, index) => (
                  <tr key={index}><td>{KIND[one.kind]}</td><th scope="row">{one.place}</th><td className="num">{one.calls}번</td>
                    <td className="num">{one.averageMinutes === null ? '—' : `${number(Math.round(one.averageMinutes))}분`}</td></tr>
                ))}
              </tbody>
            </table>
          </div>
          <p className="muted">부른 때부터 누가 간다고 하거나 끝낼 때까지를 시계로 잽니다. 밤도 들어갑니다. 답한 것이 다섯 번이 안 되면 평균을 내지 않습니다.</p>
        </details>
      )}
      {closing && (
        <FormDialog title={`${closing.place} ${KIND[closing.kind]}`} action="끝냄" onClose={() => { setClosing(null); void help.reload() }} onSend={(form) => api.closeHelpCall(closing.callId, textOf(form, 'done') ?? '')}>
          <label>무엇을 했나요?<input name="done" maxLength={500} required autoFocus /></label>
        </FormDialog>
      )}
    </section>
  )
}

/** A short sound for a call that is new. Browsers allow it only after a press on this screen, so it is off until then. */
function useSound(calls: HelpCalls | null) {
  const [audio, setAudio] = useState<AudioContext | null>(null)
  const known = useRef(new Set<string>())

  useEffect(() => {
    if (!calls) return
    const news = fresh(calls.open, known.current)
    known.current = new Set(calls.open.map((one) => one.callId))
    if (audio && news.length > 0) beep(audio)
  }, [calls, audio])
  useEffect(() => () => void audio?.close(), [audio])

  return {
    on: audio !== null,
    toggle: () => {
      if (audio) return setAudio(null)
      const next = new AudioContext()
      // Heard at once, so that one knows the speaker works.
      beep(next)
      setAudio(next)
    },
  }
}

function beep(audio: AudioContext) {
  for (const [at, pitch] of [[0, 880], [0.25, 660]] as const) {
    const tone = audio.createOscillator()
    const volume = audio.createGain()
    tone.frequency.value = pitch
    volume.gain.value = 0.3
    tone.connect(volume).connect(audio.destination)
    tone.start(audio.currentTime + at)
    tone.stop(audio.currentTime + at + 0.2)
  }
}
