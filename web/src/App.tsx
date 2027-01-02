import { useCallback, useEffect, useState, type FormEvent } from 'react'
import { api, whenSignedOut, type Project } from './api'
import { BoardPage } from './BoardPage'
import { EquipmentPage } from './EquipmentPage'
import { HandoverPage } from './HandoverPage'
import { messageOf, useStored } from './hooks'
import { MachineCheckPage } from './MachineCheckPage'
import { MachineDayPage } from './MachineDayPage'
import { OperatorPage } from './OperatorPage'
import { PeoplePage } from './PeoplePage'
import { QualityPage } from './QualityPage'
import { ReasonPage } from './ReasonPage'
import { RoutingPage } from './RoutingPage'
import { session } from './session'

const PAGES = [
  ['work', '작업'],
  ['checks', '점검'],
  ['board', '현황'],
  ['handover', '인계'],
  ['machines', '가동'],
  ['reasons', '사유'],
  ['routings', '공정 순서'],
  ['equipment', '설비'],
  ['quality', '품질'],
  ['people', '근무'],
] as const

type Page = (typeof PAGES)[number][0]

function pageOf(hash: string): Page {
  return PAGES.find(([id]) => `#/${id}` === hash)?.[0] ?? 'work'
}

export function App() {
  const [state, setState] = useState<'starting' | 'out' | 'in' | 'unknown'>('starting')

  const start = useCallback(() => {
    session.renew().then((restored) => setState(restored ? 'in' : 'out'), () => setState('unknown'))
  }, [])
  useEffect(() => {
    whenSignedOut(() => setState('out'))
    start()
  }, [start])

  if (state === 'starting') return <main><p className="empty">여는 중…</p></main>
  if (state === 'unknown') {
    return (
      <main className="empty stack">
        <p role="alert">서버에 닿지 않습니다. 연결을 확인하세요.</p>
        <button className="primary big" onClick={start}>다시 시도</button>
      </main>
    )
  }
  return state === 'out' ? <SignIn onDone={() => setState('in')} /> : <Shell onSignedOut={() => setState('out')} />
}

function SignIn({ onDone }: { onDone: () => void }) {
  const [error, setError] = useState<string | null>(null)
  const [busy, setBusy] = useState(false)

  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    const form = new FormData(event.currentTarget)
    setBusy(true)
    setError(null)
    try {
      await session.signIn(String(form.get('user')), String(form.get('password')))
      onDone()
    } catch (problem) {
      setError(messageOf(problem))
      setBusy(false)
    }
  }

  return (
    <main className="sign-in">
      <form className="panel stack" onSubmit={submit}>
        <h1>FlowMat MES</h1>
        <p className="muted">FlowMat 계정으로 로그인합니다.</p>
        <label>아이디 또는 이메일<input name="user" autoComplete="username" required autoFocus /></label>
        <label>비밀번호<input name="password" type="password" autoComplete="current-password" required /></label>
        {error && <p role="alert" className="error">{error}</p>}
        <button className="primary big" disabled={busy}>로그인</button>
        {/* Under a path of its own, FlowMat's screens are at the root: for a Google or Kakao account, a new one or a lost password. */}
        {import.meta.env.BASE_URL !== '/' && <a href={`/?next=${encodeURIComponent(import.meta.env.BASE_URL)}`}>다른 방법으로 로그인 (FlowMat 화면)</a>}
      </form>
    </main>
  )
}

function Shell({ onSignedOut }: { onSignedOut: () => void }) {
  const [page, setPage] = useState<Page>(() => pageOf(location.hash))
  const [projects, setProjects] = useState<Project[] | null>(null)
  const [userId, setUserId] = useState('')
  const [error, setError] = useState<string | null>(null)
  const [projectId, setProjectId] = useStored('mes.project', '')
  const [theme, setTheme] = useStored('mes.theme', matchMedia('(prefers-color-scheme: dark)').matches ? 'dark' : 'light')

  const load = useCallback(() => {
    Promise.all([api.me(), api.projects()]).then(([me, all]) => { setUserId(me.userId); setProjects(all); setError(null) }, (problem: unknown) => setError(messageOf(problem)))
  }, [])

  useEffect(load, [load])
  useEffect(() => {
    document.documentElement.dataset.theme = theme
  }, [theme])
  useEffect(() => {
    const follow = () => setPage(pageOf(location.hash))
    window.addEventListener('hashchange', follow)
    return () => window.removeEventListener('hashchange', follow)
  }, [])

  const project = projects?.find((one) => one.projectId === projectId) ?? projects?.[0]

  return (
    <>
      <header className="bar">
        <nav aria-label="화면">
          {PAGES.map(([id, label]) => (
            <a key={id} href={`#/${id}`} aria-current={page === id ? 'page' : undefined}>{label}</a>
          ))}
        </nav>
        <div className="bar-end">
          {projects && projects.length > 0 && (
            <select aria-label="프로젝트" value={project?.projectId} onChange={(event) => setProjectId(event.target.value)}>
              {projects.map((one) => <option key={one.projectId} value={one.projectId}>{one.projectName}</option>)}
            </select>
          )}
          <button onClick={() => setTheme(theme === 'dark' ? 'light' : 'dark')}>{theme === 'dark' ? '밝게' : '어둡게'}</button>
          <button onClick={() => session.signOut().then(onSignedOut, (problem: unknown) => setError(`로그아웃하지 못했습니다. ${messageOf(problem)}`))}>로그아웃</button>
        </div>
      </header>
      <main>
        {error && <p role="alert" className="error">{error} <button onClick={load}>다시 읽기</button></p>}
        {projects?.length === 0 && <p className="empty">들어가 있는 프로젝트가 없습니다. FlowMat에서 프로젝트를 만들거나 초대를 받으세요.</p>}
        {project && page === 'work' && <OperatorPage key={project.projectId} projectId={project.projectId} userId={userId} />}
        {project && page === 'board' && <BoardPage key={project.projectId} projectId={project.projectId} userId={userId} />}
        {project && page === 'checks' && <MachineCheckPage key={project.projectId} projectId={project.projectId} />}
        {project && page === 'handover' && <HandoverPage key={project.projectId} projectId={project.projectId} userId={userId} />}
        {project && page === 'machines' && <MachineDayPage key={project.projectId} projectId={project.projectId} />}
        {project && page === 'reasons' && <ReasonPage key={project.projectId} projectId={project.projectId} />}
        {project && page === 'equipment' && <EquipmentPage key={project.projectId} projectId={project.projectId} userId={userId} />}
        {project && userId && page === 'people' && <PeoplePage key={project.projectId} projectId={project.projectId} userId={userId} />}
        {project && page === 'quality' && <QualityPage key={project.projectId} projectId={project.projectId} />}
        {project && page === 'routings' && <RoutingPage key={project.projectId} projectId={project.projectId} />}
      </main>
    </>
  )
}
