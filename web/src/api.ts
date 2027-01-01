/** Calls to this service (/mes-api) and to FlowMat (/api), which signs people in and knows the projects. */

export class ApiError extends Error {
  /** 0 when no answer came: it is not known whether the request was carried out. */
  readonly status: number
  constructor(status: number, message: string) {
    super(message)
    this.status = status
  }
}

export const NO_ANSWER = '서버에 닿지 않습니다. 연결을 확인하세요.'

// In memory only, like FlowMat's own screens. After a reload the refresh cookie brings a new one.
let accessToken: string | null = null
let onSignedOut: () => void = () => {}

export function whenSignedOut(listener: () => void) {
  onSignedOut = listener
}

async function send(method: string, url: string, body?: unknown, headers: Record<string, string> = {}) {
  let response: Response
  try {
    response = await fetch(url, {
      method,
      credentials: 'same-origin',
      headers: {
        ...(body === undefined ? {} : { 'Content-Type': 'application/json' }),
        ...(accessToken ? { Authorization: `Bearer ${accessToken}` } : {}),
        ...headers,
      },
      body: body === undefined ? undefined : JSON.stringify(body),
    })
  } catch {
    throw new ApiError(0, NO_ANSWER)
  }
  const envelope = (await response.json().catch(() => null)) as { success: boolean; data: unknown; message: string | null } | null
  if (!response.ok || !envelope?.success) {
    // A gateway's own page is no answer from the service either.
    const status = envelope ? response.status : 0
    throw new ApiError(status, envelope?.message || (status === 0 ? NO_ANSWER : `요청이 거절됐습니다(${response.status}).`))
  }
  return envelope.data
}

let refreshing: Promise<boolean> | null = null

/** A new access token from FlowMat's refresh cookie; false when there is no session to go on with. */
export function refresh(): Promise<boolean> {
  refreshing ??= (async () => {
    try {
      const csrf = (await send('GET', '/api/auth/csrf')) as string
      accessToken = null
      const tokens = (await send('POST', '/api/auth/refresh', undefined, { 'X-XSRF-TOKEN': csrf })) as { accessToken: string }
      accessToken = tokens.accessToken
      return true
    } catch {
      return false
    }
  })().finally(() => {
    refreshing = null
  })
  return refreshing
}

export async function signIn(userIdOrEmail: string, password: string) {
  const tokens = (await send('POST', '/api/auth/login', { userIdOrEmail, password })) as { accessToken: string }
  accessToken = tokens.accessToken
}

export async function signOut() {
  try {
    const csrf = (await send('GET', '/api/auth/csrf')) as string
    await send('POST', '/api/auth/logout', undefined, { 'X-XSRF-TOKEN': csrf })
  } finally {
    accessToken = null
    onSignedOut()
  }
}

async function call<T>(method: string, url: string, body?: unknown): Promise<T> {
  try {
    return (await send(method, url, body)) as T
  } catch (error) {
    if (!(error instanceof ApiError) || error.status !== 401) throw error
    if (!(await refresh())) {
      onSignedOut()
      throw error
    }
    return (await send(method, url, body)) as T
  }
}

const query = (values: Record<string, string>) => new URLSearchParams(values).toString()

export type Project = { projectId: string; projectName: string }

export type StepStatus = 'ready' | 'running' | 'paused' | 'done'

export type JobStep = {
  jobStepId: string
  stepNo: number
  stepName: string
  workCenter: string | null
  equipmentName: string | null
  workCondition: string | null
  status: StepStatus
  goodQuantity: number
  defectQuantity: number
  workedSeconds: number
  standardMinutes: number
  lastUserId: string | null
}

export type Job = {
  jobId: string
  jobNo: number
  itemId: string
  itemCode: string
  itemName: string
  unitCode: string
  targetQuantity: number
  workDate: string
  note: string | null
  status: 'open' | 'done' | 'cancelled'
  late: boolean
  steps: JobStep[]
}

export type Press = {
  requestId: string
  kind: 'start' | 'pause' | 'report' | 'finish' | 'correct' | 'reopen'
  goodQuantity?: number
  defectQuantity?: number
}

export type Item = {
  itemId: string
  itemCode: string
  itemName: string
  unitCode: string
  lotManaged: boolean
  active: boolean
  source: 'local' | 'flowmat'
  version: number
}

export type RevisionStatus = 'draft' | 'approved' | 'retired'

export type Routing = {
  routingId: string
  itemId: string
  itemCode: string
  itemName: string
  unitCode: string
  currentRevisionId: string | null
  revisions: {
    routingRevisionId: string
    revisionNo: number
    status: RevisionStatus
    effectiveFrom: string | null
    effectiveTo: string | null
    version: number
  }[]
}

export type Revision = {
  routingRevisionId: string
  routingId: string
  itemId: string
  itemCode: string
  itemName: string
  unitCode: string
  revisionNo: number
  status: RevisionStatus
  baseQuantity: number
  effectiveFrom: string | null
  effectiveTo: string | null
  note: string | null
  approvedBy: string | null
  retireReason: string | null
  version: number
  steps: {
    stepName: string
    workCenter: string | null
    equipmentId: string | null
    equipmentName: string | null
    setupMinutes: number
    runMinutes: number
    workCondition: string | null
    materials: { itemId: string; itemCode: string; itemName: string; unitCode: string; quantity: number }[]
  }[]
}

export type RevisionContent = {
  expectedVersion: number
  baseQuantity: number
  effectiveFrom: string | null
  effectiveTo: string | null
  note: string | null
  steps: {
    stepName: string
    workCenter: string | null
    equipmentId: string | null
    equipmentName: string | null
    setupMinutes: number
    runMinutes: number
    workCondition: string | null
    materials: { itemId: string; quantity: number }[]
  }[]
}

export const api = {
  projects: () => call<Project[]>('GET', '/api/projects'),

  board: (projectId: string, upTo?: string) => call<Job[]>('GET', `/mes-api/jobs?${query({ projectId, ...(upTo ? { upTo } : {}) })}`),
  createJob: (body: { requestId: string; projectId: string; itemId: string; targetQuantity: number; workDate: string; note: string | null }) =>
    call<Job>('POST', '/mes-api/jobs', body),
  cancelJob: (jobId: string, reason: string) => call<Job>('POST', `/mes-api/jobs/${jobId}/cancel`, { reason }),
  press: (jobStepId: string, press: Press) => call<Job>('POST', `/mes-api/job-steps/${jobStepId}/events`, press),

  items: (projectId: string) => call<Item[]>('GET', `/mes-api/items?${query({ projectId })}`),
  addItem: (body: { projectId: string; itemCode: string; itemName: string; unitCode: string; lotManaged: boolean }) =>
    call<Item>('POST', '/mes-api/items', body),
  copyItems: (projectId: string) =>
    call<{ added: number; changed: number; unchanged: number; skipped: string[] }>('POST', `/mes-api/items/copy?${query({ projectId })}`),

  routings: (projectId: string) => call<Routing[]>('GET', `/mes-api/routings?${query({ projectId })}`),
  createRouting: (projectId: string, itemId: string) => call<Routing>('POST', '/mes-api/routings', { projectId, itemId }),
  newRevision: (routingId: string, copyFromRevisionId: string | null) =>
    call<Revision>('POST', `/mes-api/routings/${routingId}/revisions`, { copyFromRevisionId }),
  revision: (revisionId: string) => call<Revision>('GET', `/mes-api/routing-revisions/${revisionId}`),
  saveRevision: (revisionId: string, content: RevisionContent) => call<Revision>('PUT', `/mes-api/routing-revisions/${revisionId}`, content),
  deleteRevision: (revisionId: string, expectedVersion: number) =>
    call<null>('DELETE', `/mes-api/routing-revisions/${revisionId}?${query({ expectedVersion: String(expectedVersion) })}`),
  approve: (revisionId: string, expectedVersion: number, endEarlier: boolean) =>
    call<Revision>('POST', `/mes-api/routing-revisions/${revisionId}/approve`, { expectedVersion, endEarlier }),
  retire: (revisionId: string, expectedVersion: number, reason: string) =>
    call<Revision>('POST', `/mes-api/routing-revisions/${revisionId}/retire`, { expectedVersion, reason }),
}
