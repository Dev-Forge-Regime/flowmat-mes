import { ApiError, send, session } from './session'

/** Calls to this service (/mes-api) and to FlowMat (/api), which knows the projects. */

let onSignedOut: () => void = () => {}

export function whenSignedOut(listener: () => void) {
  onSignedOut = listener
  session.whenEnded(listener)
}

/** Whose screens these are, once FlowMat has said so. */
let caller: string | null = null

async function me(): Promise<{ userId: string }> {
  const answer = await call<{ userId: string }>('GET', '/api/users/me')
  caller = answer.userId
  return answer
}

function sendAsCaller(method: string, url: string, body?: unknown) {
  const token = session.accessToken()
  return send(method, url, body, token ? { Authorization: `Bearer ${token}` } : {})
}

async function call<T>(method: string, url: string, body?: unknown): Promise<T> {
  // Signed out while something was still at work: it must not go on as the next person.
  if (session.accessToken() === null) throw new ApiError(401, '로그아웃했습니다. 다시 로그인하세요.')
  const mine = caller
  try {
    return (await sendAsCaller(method, url, body)) as T
  } catch (error) {
    if (!(error instanceof ApiError) || error.status !== 401) throw error
    // When the new token cannot be fetched for lack of an answer, this throws that and the person stays signed in.
    if (!(await session.renew())) {
      onSignedOut()
      throw error
    }
    // The browser's sign-in may be someone else's by now, and nothing of the last person goes under that name.
    if (mine !== null && url !== '/api/users/me' && ((await sendAsCaller('GET', '/api/users/me')) as { userId: string }).userId !== mine) {
      session.forget()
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
  equipmentId: string | null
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

export type Severity = 'minor' | 'major' | 'critical'

export type LotHold = { holdId: string; lotId: string; lotNo: string | null; status: 'waiting' | 'held' | 'refused'; message: string | null; requestedBy: string; requestedAt: string }

/** FlowMat's LOT, read from FlowMat itself. */
export type Lot = { lotId: string; itemId: string; lotNo: string; lotStatus: string }

export type Standard = {
  standardId: string; itemId: string; itemCode: string | null; itemName: string | null; inspectionType: string; stage: 'receipt' | 'production' | 'any'
  standardMin: number | null; standardMax: number | null; unit: string | null; required: boolean; active: boolean; note: string | null
}

export type StandardContent = Pick<Standard, 'inspectionType' | 'stage' | 'standardMin' | 'standardMax' | 'unit' | 'required' | 'active' | 'note'>

export type Inspection = {
  inspectionId: string; jobNo: number | null; itemCode: string | null; itemName: string | null; lotNo: string | null; inspectionType: string
  resultStatus: 'pass' | 'fail'; measuredValue: number | null; standardMin: number | null; standardMax: number | null; unit: string | null; note: string | null
  inspectedBy: string; inspectedAt: string; hold: LotHold | null
}

export type NewInspection = {
  requestId: string; projectId: string; jobId: string | null; lotId: string | null; itemId: string | null; inspectionType: string
  result: 'pass' | 'fail' | null; measuredValue: number | null; note: string | null; quarantineLot: boolean; standardId: string | null
}

export type Defect = {
  defectLogId: string; jobNo: number | null; itemCode: string | null; itemName: string | null; lotNo: string | null; defectType: string; quantity: number
  unit: string | null; severity: Severity; reason: string | null; resolved: boolean; actionTaken: string | null; loggedBy: string; loggedAt: string
}

export type NewDefect = {
  requestId: string; projectId: string; jobId: string | null; lotId: string | null; itemId: string | null; defectType: string; quantity: number
  severity: Severity; reason: string | null
}

export type Disposition = 'pending' | 'use_as_is' | 'rework' | 'scrap' | 'return_to_supplier'

export type ActionType = 'correction' | 'corrective' | 'preventive'

export type Ncr = {
  nonconformityId: string; ncrNo: string; title: string; description: string | null; severity: Severity; status: 'open' | 'closed' | 'cancelled'
  itemCode: string | null; lotNo: string | null; jobNo: number | null; rootCause: string | null; disposition: Disposition; raisedBy: string; raisedAt: string
  closedBy: string | null; closureNote: string | null; verificationResult: 'effective' | 'not_effective' | null; verificationNote: string | null
  verificationDueDate: string | null; verificationOverdue: boolean
  defects: { defectLogId: string; defectType: string; quantity: number; lotNo: string | null; resolved: boolean }[]
  actions: { correctiveActionId: string; actionNo: number; actionType: ActionType; description: string; ownerId: string | null; dueDate: string | null; status: 'open' | 'done' | 'cancelled'; resultNote: string | null; overdue: boolean }[]
  openActions: number; overdueActions: number
}

export type NewNcr = { requestId: string; projectId: string; title: string; description: string | null; severity: Severity | null; itemId: string | null; jobId: string | null; defectLogIds: string[] }

/** A machine that stood still. {@code minutes} counts shifts only, {@code leftOutMinutes} is the rest. */
export type Stop = {
  stopId: string; equipmentId: string; equipmentName: string; reasonName: string | null; note: string | null; startedAt: string; startedBy: string
  endedAt: string | null; endedBy: string | null; endRecordedAt: string | null; minutes: number; leftOutMinutes: number; byClock: boolean
  cancelledBy: string | null; cancelReason: string | null
}

export type MachineStops = { equipmentId: string; equipmentName: string; times: number; minutes: number; leftOutMinutes: number; byClock: number }

export type ReasonKind = 'pause' | 'defect' | 'stop'

export type Reason = { reasonId: string; kind: ReasonKind; name: string; active: boolean }

/**
 * Minutes for pauses and stops, pieces for defects. A null name is what was recorded without a reason. {@code leftOut}: minutes outside
 * shifts, not in the amount. {@code byClock}: how many were counted by the clock for want of shifts.
 */
export type ReasonTotal = { reasonId: string | null; name: string | null; times: number; amount: number; leftOut: number; byClock: number }

/** Something to look at on a machine before work ({@code measured}: a number, and the limits say whether it is right). */
export type MachineCheckItem = { itemId: string; itemNo: number; question: string; measured: boolean; unit: string | null; lowerLimit: number | null; upperLimit: number | null }

export type MachineCheckList = { listId: string; versionNo: number; effectiveFrom: string; createdBy: string; items: MachineCheckItem[] }

/** {@code replaced}: corrected by another one, and no longer counts. */
export type MachineCheckAnswer = {
  answerId: string; itemId: string; value: number | null; passed: boolean; note: string | null; answeredBy: string; answeredAt: string
  replacesId: string | null; replaceReason: string | null; replaced: boolean; fix: { done: string; doneBy: string; doneAt: string } | null
}

export type MachineCheckSheet = { sheetId: string; day: string; listId: string; checkedBy: string; checkedAt: string; answers: MachineCheckAnswer[] }

export type MachineCheckState = 'done' | 'waiting' | 'missed' | 'off' | 'none' | 'future'

export type MachineToCheck = {
  equipmentId: string; equipmentName: string; state: MachineCheckState; list: MachineCheckList | null; latest: MachineCheckList | null
  sheet: MachineCheckSheet | null; missed: string[]
}

/** Something wrong that nobody has dealt with yet. */
export type WrongCheck = {
  answerId: string; equipmentName: string; day: string; question: string; value: number | null; unit: string | null
  lowerLimit: number | null; upperLimit: number | null; note: string | null; answeredBy: string
}

export type MachineChecks = { day: string; machines: MachineToCheck[]; wrong: WrongCheck[] }

export type MachineCheckMonth = {
  equipmentName: string; month: string; lists: MachineCheckList[]; days: { day: string; state: MachineCheckState; sheet: MachineCheckSheet | null }[]
}

export type MachineCheckReply = { value: number | null; passed: boolean | null; note: string | null }

/** {@code ordered}: a foreman gave it this place. {@code skips}: it runs while one put before it still waits. */
export type OrderedStep = {
  jobStepId: string; jobNo: number; itemName: string; stepName: string; status: StepStatus; workDate: string; targetQuantity: number; unitCode: string
  ordered: boolean; skips: boolean
}

/** What is still to do on one machine, in order. {@code version} 0: nobody has put it in order. */
export type MachineOrder = { equipmentId: string; equipmentName: string; version: number; changedBy: string | null; changedAt: string | null; steps: OrderedStep[] }

export type HelpKind = 'material' | 'maintenance' | 'quality'

/** A call for help at a machine, or at the work center of a step without one. {@code day}: the project's day on which it was made. */
export type HelpCall = {
  callId: string; kind: HelpKind; state: 'waiting' | 'taken' | 'closed' | 'withdrawn'; equipmentId: string | null; place: string
  jobNo: number | null; itemName: string | null; stepName: string | null; note: string | null; calledBy: string; calledAt: string; day: string; takenBy: string | null
}

/** {@code open}: the longest wait first. {@code averageMinutes}: null while too few were answered to say. */
export type HelpCalls = {
  readAt: string; today: string; open: HelpCall[]; week: { kind: HelpKind; place: string; calls: number; answered: number; averageMinutes: number | null }[]
}

export type HandoverKind = 'standing' | 'call' | 'job' | 'check_wrong' | 'check_undone' | 'left_on'

/** One thing the next shift should know. {@code goes}: who is on the way to a call. */
export type HandoverLine = { key: string; kind: HandoverKind; title: string; detail: string; since: string | null; by: string | null; goes: string | null }

/** {@code wholeDay}: no shifts are known for the day. */
export type HandoverShift = { day: string; start: string; end: string; wholeDay: boolean; state: 'none' | 'handed' | 'confirmed'; handedBy: string | null }

/** {@code lines} and {@code note} are as they were at {@code handedAt}; {@code notes} were added later. */
export type Handover = {
  handoverId: string; handedBy: string; handedAt: string; note: string | null; lines: HandoverLine[]
  notes: { noteId: string; note: string; addedBy: string; addedAt: string }[]; confirmedBy: string | null; confirmedAt: string | null
}

/** {@code shifts}: newest first. {@code live}: what the page would say now. {@code open}: it can still be handed over. */
export type HandoverPageData = {
  shifts: HandoverShift[]; shift: HandoverShift; live: HandoverLine[]; handover: Handover | null; open: boolean
  changes: { gone: HandoverLine[]; added: HandoverLine[]; changed: { before: HandoverLine; now: HandoverLine }[] } | null
}

export type LossKind = 'stop' | 'breakdown' | 'pause' | 'none' | 'slow' | 'defect'

/** Why a machine did not run. {@code clockMinutes}: on dates without shifts, by the clock. */
export type MachineLoss = { kind: LossKind; reason: string | null; times: number; minutes: number; clockMinutes: number }

/** What keeps a figure from being known, and the steps it is about. */
export type MissingFigure = {
  kind: 'no_shifts' | 'day_off' | 'not_yet' | 'not_run' | 'nothing_made' | 'mixed_units' | 'no_standard' | 'no_quantity' | 'no_work'; steps: string[]
}

/** Minutes, and rates of 1. Null is not known, never 0 (docs/machine-day.md). */
export type MachineFigures = {
  plannedMinutes: number | null; maintenanceMinutes: number; runMinutes: number; outsideMinutes: number; unconfirmedMinutes: number
  clockRunMinutes: number; datesWithoutShifts: number; standing: MachineLoss[]; made: { unit: string; good: number; defect: number }[]
  workedMinutes: number; standardMinutes: number | null
  availability: number | null; performance: number | null; quality: number | null; oee: number | null; missing: MissingFigure[]
  /** Begun outside the shifts and on for hours without a press: counted, but perhaps never paused. */
  leftOn: string[]
}

export type MachineDays = {
  losses: { equipmentId: string; equipmentName: string; kind: LossKind; reason: string | null; times: number; minutes: number }[]
  machines: { equipmentId: string; equipmentName: string; total: MachineFigures; days: { day: string; figures: MachineFigures }[] }[]
  withoutMachine: number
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
  me,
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

  lots: (projectId: string, itemId: string) => call<Lot[]>('GET', `/api/lots?${query({ projectId, itemId })}`),
  lotHolds: (projectId: string) => call<LotHold[]>('GET', `/mes-api/lot-holds?${query({ projectId })}`),
  sendHold: (holdId: string) => call<LotHold>('POST', `/mes-api/lot-holds/${holdId}/send`),

  standards: (projectId: string) => call<Standard[]>('GET', `/mes-api/inspection-standards?${query({ projectId })}`),
  addStandard: (body: StandardContent & { projectId: string; itemId: string }) => call<Standard>('POST', '/mes-api/inspection-standards', body),
  changeStandard: (standardId: string, body: StandardContent) => call<Standard>('PUT', `/mes-api/inspection-standards/${standardId}`, body),
  removeStandard: (standardId: string) => call<null>('DELETE', `/mes-api/inspection-standards/${standardId}`),

  inspections: (projectId: string) => call<{ items: Inspection[]; nextCursor: string | null }>('GET', `/mes-api/quality-inspections/search?${query({ projectId, limit: '50' })}`),
  inspect: (body: NewInspection) => call<Inspection>('POST', '/mes-api/quality-inspections', body),
  openDefects: (projectId: string) => call<Defect[]>('GET', `/mes-api/defects?${query({ projectId, openOnly: 'true' })}`),
  addDefect: (body: NewDefect) => call<Defect>('POST', '/mes-api/defects', body),
  resolveDefect: (defectLogId: string, actionTaken: string) => call<Defect>('POST', `/mes-api/defects/${defectLogId}/resolve`, { actionTaken }),
  defectLinks: (projectId: string) => call<{ defectLogId: string; ncrNo: string }[]>('GET', `/mes-api/nonconformities/defect-links?${query({ projectId })}`),

  ncrs: (projectId: string, status: Ncr['status'], q: string) =>
    call<{ items: Ncr[]; nextCursor: string | null }>('GET', `/mes-api/nonconformities/search?${query({ projectId, status, limit: '50', ...(q ? { q } : {}) })}`),
  raiseNcr: (body: NewNcr) => call<Ncr>('POST', '/mes-api/nonconformities', body),
  changeNcr: (id: string, body: { rootCause: string; disposition: Disposition; severity: Severity }) => call<Ncr>('PUT', `/mes-api/nonconformities/${id}`, body),
  addAction: (id: string, body: { actionType: ActionType; description: string; ownerId: string | null; dueDate: string | null }) =>
    call<Ncr>('POST', `/mes-api/nonconformities/${id}/actions`, body),
  finishAction: (id: string, actionId: string, how: 'complete' | 'cancel', note: string) =>
    call<Ncr>('POST', `/mes-api/nonconformities/${id}/actions/${actionId}/${how}`, { note }),
  closeNcr: (id: string, note: string | null, verificationDueDate: string | null) => call<Ncr>('POST', `/mes-api/nonconformities/${id}/close`, { note, verificationDueDate }),
  verifyNcr: (id: string, result: 'effective' | 'not_effective', note: string | null) => call<Ncr>('POST', `/mes-api/nonconformities/${id}/verify`, { result, note }),
  cancelNcr: (id: string, note: string) => call<Ncr>('POST', `/mes-api/nonconformities/${id}/cancel`, { note }),

  stops: (projectId: string, from: string, to: string) =>
    call<{ machines: MachineStops[]; stops: Stop[] }>('GET', `/mes-api/equipment-stops?${query({ projectId, from, to })}`),
  startStop: (body: { requestId: string; equipmentId: string; reasonId: string | null; note: string | null; startedAt: string | null; endedAt: string | null }) =>
    call<Stop>('POST', '/mes-api/equipment-stops', body),
  endStop: (stopId: string, endedAt: string | null) => call<Stop>('POST', `/mes-api/equipment-stops/${stopId}/end`, { endedAt }),
  cancelStop: (stopId: string, reason: string) => call<Stop>('POST', `/mes-api/equipment-stops/${stopId}/cancel`, { reason }),

  machineChecks: (projectId: string) => call<MachineChecks>('GET', `/mes-api/machine-checks?${query({ projectId })}`),
  machineCheckMonth: (equipmentId: string, month: string) => call<MachineCheckMonth>('GET', `/mes-api/machine-checks/${equipmentId}/month?${query({ month })}`),
  saveMachineCheckList: (equipmentId: string, expectedVersion: number, items: Omit<MachineCheckItem, 'itemId' | 'itemNo'>[]) =>
    call<MachineCheckList>('PUT', `/mes-api/machine-checks/${equipmentId}/list`, { expectedVersion, items }),
  checkMachine: (equipmentId: string, body: { requestId: string; day: string; listId: string; answers: (MachineCheckReply & { itemId: string })[] }) =>
    call<MachineCheckSheet>('POST', `/mes-api/machine-checks/${equipmentId}/sheets`, body),
  correctMachineCheck: (answerId: string, body: MachineCheckReply & { requestId: string; reason: string }) =>
    call<MachineCheckSheet>('POST', `/mes-api/machine-check-answers/${answerId}/corrections`, body),
  fixMachineCheck: (answerId: string, done: string) => call<MachineCheckSheet>('POST', `/mes-api/machine-check-answers/${answerId}/fix`, { done }),

  handover: (projectId: string, start: string | null) => call<HandoverPageData>('GET', `/mes-api/handovers?${query({ projectId, ...(start ? { start } : {}) })}`),
  handOver: (body: { projectId: string; requestId: string; start: string; note: string | null }) => call<Handover>('POST', '/mes-api/handovers', body),
  confirmHandover: (handoverId: string) => call<Handover>('POST', `/mes-api/handovers/${handoverId}/confirm`),
  addHandoverNote: (handoverId: string, body: { requestId: string; note: string }) => call<Handover>('POST', `/mes-api/handovers/${handoverId}/notes`, body),

  helpCalls: (projectId: string) => call<HelpCalls>('GET', `/mes-api/help-calls?${query({ projectId })}`),
  callForHelp: (body: { requestId: string; kind: HelpKind; jobStepId: string | null; equipmentId: string | null; note: string | null }) =>
    call<{ call: HelpCall; made: boolean }>('POST', '/mes-api/help-calls', body),
  takeHelpCall: (callId: string) => call<HelpCall>('POST', `/mes-api/help-calls/${callId}/take`),
  closeHelpCall: (callId: string, done: string) => call<HelpCall>('POST', `/mes-api/help-calls/${callId}/close`, { done }),
  withdrawHelpCall: (callId: string) => call<HelpCall>('POST', `/mes-api/help-calls/${callId}/withdraw`),

  machineOrders: (projectId: string) => call<MachineOrder[]>('GET', `/mes-api/machine-orders?${query({ projectId })}`),
  saveMachineOrder: (equipmentId: string, expectedVersion: number, jobStepIds: string[]) =>
    call<MachineOrder>('PUT', `/mes-api/machine-orders/${equipmentId}`, { expectedVersion, jobStepIds }),

  machineDays: (projectId: string, from: string, to: string) => call<MachineDays>('GET', `/mes-api/machine-days?${query({ projectId, from, to })}`),

  reasons: (projectId: string) => call<Reason[]>('GET', `/mes-api/reasons?${query({ projectId })}`),
  putReason: (body: { projectId: string; kind: ReasonKind; name: string; active: boolean }) => call<Reason>('PUT', '/mes-api/reasons', body),
  reasonTotals: (projectId: string, from: string, to: string) =>
    call<{ pauses: ReasonTotal[]; defects: ReasonTotal[]; stops: ReasonTotal[] }>('GET', `/mes-api/reasons/totals?${query({ projectId, from, to })}`),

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
