import { useCallback, useState } from 'react'
import { api, type LotHold } from './api'
import { inKorean } from './messages'
import { messageOf, usePolled } from './hooks'
import { useNames } from './names'
import { NcrList } from './NcrList'
import { RaiseNcr } from './RaiseNcr'
import { Defects, Inspections } from './Records'
import { Standards } from './Standards'

const PARTS = [['ncr', '부적합'], ['inspections', '검사'], ['defects', '불량'], ['standards', '검사 기준']] as const

export function QualityPage({ projectId }: { projectId: string }) {
  const { name, members } = useNames(projectId)
  const readHolds = useCallback(() => api.lotHolds(projectId), [projectId])
  const holds = usePolled(readHolds, 15)
  const [part, setPart] = useState<(typeof PARTS)[number][0]>('ncr')
  const [raising, setRaising] = useState(false)
  const [notice, setNotice] = useState<string | null>(null)
  const raised = (ncrNo: string) => { setNotice(`${ncrNo}로 올렸습니다.`); setPart('ncr') }

  return (
    <div className="page">
      <div className="head">
        <h1>품질</h1>
        <button onClick={() => { setNotice(null); setRaising(true) }}>문제 알리기</button>
      </div>
      <Holds holds={holds.data ?? []} reload={holds.reload} name={name} />
      {notice && <p role="status" className="notice">{notice}</p>}
      <div className="chips" role="group" aria-label="품질 기록">
        {PARTS.map(([id, label]) => <button key={id} aria-pressed={part === id} onClick={() => { setPart(id); setNotice(null) }}>{label}</button>)}
      </div>
      {/* A new key after raising one, so that the list has it at once. */}
      {part === 'ncr' && <NcrList key={notice} projectId={projectId} name={name} members={members} />}
      {part === 'inspections' && <Inspections projectId={projectId} name={name} onRecorded={() => void holds.reload()} />}
      {part === 'defects' && <Defects projectId={projectId} name={name} onRaised={raised} />}
      {part === 'standards' && <Standards projectId={projectId} />}
      {raising && <RaiseNcr projectId={projectId} problem={{ title: '', itemId: null, jobId: null, defectLogIds: [] }} onClose={() => setRaising(false)} onDone={raised} />}
    </div>
  )
}

/** LOTs that failed and that may still be in use, until FlowMat holds them. */
function Holds({ holds, reload, name }: { holds: LotHold[]; reload: () => Promise<void>; name: (userId: string) => string }) {
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState<string | null>(null)
  if (holds.length === 0) return null

  async function send(hold: LotHold) {
    setBusy(true)
    setError(null)
    try {
      await api.sendHold(hold.holdId)
    } catch (problem) {
      setError(messageOf(problem))
    }
    await reload()
    setBusy(false)
  }

  return (
    <section className="unsent" role="alert" aria-label="격리되지 않은 LOT">
      <p><strong>검사에서 불합격했지만 아직 격리되지 않은 LOT입니다.</strong> 그동안 쓰이지 않게 하세요.</p>
      {holds.map((one) => (
        <div key={one.holdId} className="row">
          <span>LOT {one.lotNo} · {name(one.requestedBy)} · {one.status === 'waiting' ? 'FlowMat이 받았는지 알 수 없습니다.' : inKorean(one.message ?? '거절했습니다.')}</span>
          <button className="primary" disabled={busy} onClick={() => void send(one)}>LOT {one.lotNo} 다시 보내기</button>
        </div>
      ))}
      {error && <p className="error">{error}</p>}
    </section>
  )
}
