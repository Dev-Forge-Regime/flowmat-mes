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

const worker = (projectId: string, userId: string) => `/mes-api/projects/${encodeURIComponent(projectId)}/workers/${encodeURIComponent(userId)}`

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
  checks: StepCheck[]
}

/** What the routing asks to look at ({@code measured}: a number is written down). */
export type Check = { checkName: string; measured: boolean; unit: string | null; lowerLimit: number | null; upperLimit: number | null; required: boolean }

/** A check of a step at work with its last result; {@code passed} is null while there is none. */
export type StepCheck = Check & { checkId: string; passed: boolean | null; value: number | null; note: string | null; checkedBy: string | null; checkedAt: string | null }

/** {@code passed} is for checks without limits: the limits decide the others. */
export type CheckResult = { requestId: string; checkId: string; value: number | null; passed: boolean | null; note: string | null }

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

export type EquipmentStatus = 'active' | 'maintenance' | 'inactive'

export type EquipmentDetails = {
  manufacturer: string | null; modelName: string | null; serialNo: string | null; capacityPerHour: number | null; powerKwh: number | null
  waterLiter: number | null; location: string | null; efficiencyPercent: number | null; concurrentWorkOrders: boolean | null; concurrentLimit: number | null
}

export type Equipment = {
  equipmentId: string; equipmentCode: string | null; equipmentName: string; equipmentType: string; equipmentStatus: EquipmentStatus; details: EquipmentDetails
}

export type DowntimeAt = { downtimeType: string; startsAt: string; endsAt: string; reason: string | null }

export type EquipmentToday = { equipmentId: string; todayHours: number; weekHours: number; now: DowntimeAt | null; next: DowntimeAt | null }

export type Shift = { shiftStart: string; shiftEnd: string; workDays: number[] }

export type EquipmentSchedule = {
  timeZone: string
  calendar: { shifts: Shift[]; weeklyHours: number } | null
  downtimes: { downtimeId: string; downtimeType: string; startsAt: string; endsAt: string; hours: number; reason: string | null }[]
}

/** A person's week. {@code rota} says that the shifts change from week to week; each shift then has its {@code rotaWeek}. */
export type Worker = {
  userId: string
  owner: boolean
  calendarSet: boolean
  weeklyHours: number | null
  shifts: (Shift & { shiftId: string; rotaWeek: number })[]
  daysOff: { dayOffId: string; firstDay: string; lastDay: string; reason: string | null }[]
  rota: { weeks: number; startsOn: string; currentWeek: number } | null
  schedules: { scheduleId: string; effectiveFrom: string | null; current: boolean }[]
}

export type AttendanceLine = {
  attendanceId: string; workDate: string; clockIn: string; clockOut: string | null; minutes: number | null; note: string | null
  recordedBy: string; cancelled: boolean; cancelledBy: string | null; cancelReason: string | null
}

export type Attendance = { from: string; to: string; today: string; open: AttendanceLine | null; days: { date: string; attendedMinutes: number }[]; lines: AttendanceLine[] }

export type ClockIn = { requestId: string; clockIn: string; clockOut: string | null; note: string | null }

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
    checks: Check[]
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
    setupMinutes: number
    runMinutes: number
    workCondition: string | null
    materials: { itemId: string; quantity: number }[]
    checks: Check[]
  }[]
}

export const api = {
  me: () => call<{ userId: string }>('GET', '/api/users/me'),
  projects: () => call<Project[]>('GET', '/api/projects'),

  /** Names come from FlowMat straight to the screen; this service keeps ids only. */
  members: (projectId: string) => call<{ userId: string; userName: string | null }[]>('GET', `/api/project-members?${query({ projectId })}`),

  board: (projectId: string, upTo?: string) => call<Job[]>('GET', `/mes-api/jobs?${query({ projectId, ...(upTo ? { upTo } : {}) })}`),
  createJob: (body: { requestId: string; projectId: string; itemId: string; targetQuantity: number; workDate: string; note: string | null }) =>
    call<Job>('POST', '/mes-api/jobs', body),
  cancelJob: (jobId: string, reason: string) => call<Job>('POST', `/mes-api/jobs/${jobId}/cancel`, { reason }),
  press: (jobStepId: string, press: Press) => call<Job>('POST', `/mes-api/job-steps/${jobStepId}/events`, press),
  check: (jobStepId: string, result: CheckResult) => call<Job>('POST', `/mes-api/job-steps/${jobStepId}/checks`, result),

  equipments: (projectId: string) => call<Equipment[]>('GET', `/mes-api/equipments?${query({ projectId })}`),
  equipmentToday: (projectId: string) => call<EquipmentToday[]>('GET', `/mes-api/equipments/today?${query({ projectId })}`),
  addEquipment: (body: { projectId: string; equipmentCode: string | null; equipmentName: string; equipmentType: string; details: Partial<EquipmentDetails> }) =>
    call<Equipment>('POST', '/mes-api/equipments', body),
  changeEquipment: (equipmentId: string, body: { equipmentName: string; equipmentStatus: EquipmentStatus; statusNote: string | null; details: EquipmentDetails }) =>
    call<Equipment>('PUT', `/mes-api/equipments/${equipmentId}`, body),
  schedule: (equipmentId: string) => call<EquipmentSchedule>('GET', `/mes-api/equipments/${equipmentId}/schedule`),
  setCalendar: (equipmentId: string, shifts: Shift[]) => call<EquipmentSchedule>('PUT', `/mes-api/equipments/${equipmentId}/calendar`, { shifts }),
  removeCalendar: (equipmentId: string) => call<EquipmentSchedule>('DELETE', `/mes-api/equipments/${equipmentId}/calendar`),
  addDowntime: (equipmentId: string, body: { downtimeType: string; startsAt: string; endsAt: string; reason: string | null }) =>
    call<EquipmentSchedule>('POST', `/mes-api/equipments/${equipmentId}/downtimes`, body),
  removeDowntime: (equipmentId: string, downtimeId: string) => call<EquipmentSchedule>('DELETE', `/mes-api/equipments/${equipmentId}/downtimes/${downtimeId}`),

  workers: (projectId: string) => call<Worker[]>('GET', `/mes-api/projects/${encodeURIComponent(projectId)}/workers`),
  setWorkerShifts: (projectId: string, userId: string, shifts: Shift[]) => call<Worker>('PUT', `${worker(projectId, userId)}/shifts`, { shifts }),
  addDayOff: (projectId: string, userId: string, body: { firstDay: string; lastDay: string | null; reason: string | null }) =>
    call<Worker>('POST', `${worker(projectId, userId)}/days-off`, body),
  removeDayOff: (projectId: string, userId: string, dayOffId: string) => call<Worker>('DELETE', `${worker(projectId, userId)}/days-off/${dayOffId}`),
  attendance: (projectId: string, userId: string) => call<Attendance>('GET', `${worker(projectId, userId)}/attendance`),
  clockIn: (projectId: string, userId: string, body: ClockIn) => call<Attendance>('POST', `${worker(projectId, userId)}/attendance`, body),
  clockOut: (projectId: string, userId: string, attendanceId: string) =>
    call<Attendance>('POST', `${worker(projectId, userId)}/attendance/${attendanceId}/clock-out`, {}),
  cancelAttendance: (projectId: string, userId: string, attendanceId: string, reason: string) =>
    call<Attendance>('POST', `${worker(projectId, userId)}/attendance/${attendanceId}/cancel`, { reason }),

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
