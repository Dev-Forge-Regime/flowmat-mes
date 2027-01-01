import { ApiError, send, session } from './session'

/** Calls to this service (/mes-api) and to FlowMat (/api), which knows the projects. */

let onSignedOut: () => void = () => {}

export function whenSignedOut(listener: () => void) {
  onSignedOut = listener
}

function sendAsCaller(method: string, url: string, body?: unknown) {
  const token = session.accessToken()
  return send(method, url, body, token ? { Authorization: `Bearer ${token}` } : {})
}

async function call<T>(method: string, url: string, body?: unknown): Promise<T> {
  try {
    return (await sendAsCaller(method, url, body)) as T
  } catch (error) {
    if (!(error instanceof ApiError) || error.status !== 401) throw error
    // When the new token cannot be fetched for lack of an answer, this throws that and the person stays signed in.
    if (!(await session.renew())) {
      onSignedOut()
      throw error
    }
    return (await sendAsCaller(method, url, body)) as T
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
  reasonId?: string | null
}

export type ReasonKind = 'pause' | 'defect'

export type Reason = { reasonId: string; kind: ReasonKind; name: string; active: boolean }

/** Minutes for pauses, pieces for defects. A null name is what was recorded without a reason. */
export type ReasonTotal = { reasonId: string | null; name: string | null; times: number; amount: number }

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
  me: () => call<{ userId: string }>('GET', '/api/users/me'),
  projects: () => call<Project[]>('GET', '/api/projects'),

  board: (projectId: string, upTo?: string) => call<Job[]>('GET', `/mes-api/jobs?${query({ projectId, ...(upTo ? { upTo } : {}) })}`),
  createJob: (body: { requestId: string; projectId: string; itemId: string; targetQuantity: number; workDate: string; note: string | null }) =>
    call<Job>('POST', '/mes-api/jobs', body),
  cancelJob: (jobId: string, reason: string) => call<Job>('POST', `/mes-api/jobs/${jobId}/cancel`, { reason }),
  press: (jobStepId: string, press: Press) => call<Job>('POST', `/mes-api/job-steps/${jobStepId}/events`, press),

  reasons: (projectId: string) => call<Reason[]>('GET', `/mes-api/reasons?${query({ projectId })}`),
  putReason: (body: { projectId: string; kind: ReasonKind; name: string; active: boolean }) => call<Reason>('PUT', '/mes-api/reasons', body),
  reasonTotals: (projectId: string, from: string, to: string) =>
    call<{ pauses: ReasonTotal[]; defects: ReasonTotal[] }>('GET', `/mes-api/reasons/totals?${query({ projectId, from, to })}`),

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
