# Workforce

Step M2 of [ADR-002](adr/ADR-002-moving-manufacturing-from-flowmat.md): FlowMat's `workforce` module, built here. **No project has switched.** FlowMat's stays the live one for projects that use its manufacturing. Nobody's shifts, attendance or wages are copied between the two.

## What is here

Under `/api/projects/{projectId}`, with the HTTP contract and numbers of FlowMat's `/projects/{projectId}` (its `docs/domain/worker-calendar.md`, ADR-013, ADR-017, ADR-024 to ADR-026 and ADR-028 state the rules; code comments name the same files):

- `/workers`: weekly shifts with start dates and rotas, dates with shifts of their own, days off, hours in a period, copies to other people, and the history of all of these
- `/workers/{userId}/attendance`: clock in, clock out, cancel with a reason
- `/workers/{userId}/labor-rates`, `/labor-premiums`, `/workers/{userId}/labor-premiums`, `/workers/{userId}/attendance-pay`: hourly rates, premiums and the pay they give

## Screen

**근무** has the caller's own attendance first: one large button for 출근 or 퇴근, the last seven days, cancelling with a reason, and writing down a missed stretch. Below it is everyone's week. People change their own shifts and days off, and the owner anyone's; the owner also sees and records other people's attendance.

A clock-in whose answer is lost is kept on the device with its time, and shown: "08:00 출근을 보내지 못했습니다", to send or to discard. It goes only when someone says so, with the same `requestId` and time, so it counts once. Until then 출근 is off, so a press the next morning can never carry the time of the day before.

## Who may see and change what

The same as in FlowMat, checked by the services and by FlowMat's own tests, with one exception:

| | Owner | The worker | Other editors | Viewers |
|---|---|---|---|---|
| Shifts, days off, their history | see, change | see, change if an editor | see | see |
| Why someone is off or works other hours on a day | see | see | no | no |
| Attendance | see, record | see, record if an editor | no | no |
| Hourly rates, premiums, pay | see, change | no | no | no |

**The exception is on purpose.** FlowMat answers the `reason` of a day off and of a day's own shifts to everyone in the project. People write illness there, and this service is read on shared terminals, so it answers `reason: null` to all but the owner and the worker: in the calendar, in the day history and its search, and in days copied from someone else. The dates stay visible, because planning needs them. Reasons for a change of the weekly shifts are shown to everyone, as in FlowMat.

Someone who left the project loses access at their next request, because FlowMat is asked each time.

## What this service keeps about people

Their FlowMat user id and what is listed above, and nothing else. `/project-members` of FlowMat also answers with names and mail addresses; the screen shows the names, straight from FlowMat, and `FlowMatProjectMembers` reads the id, the role and the status, and drops the rest. That answer lives only as long as the request.

`WorkforceAccessInterceptor` asks FlowMat about the caller, the members, the time zone and the holidays before a request opens a transaction, as for [equipment](equipment.md#access).

## What is not

- On the screen: hourly rates, premiums and pay, because terminals on the floor are shared; rotas, which are shown and not changed there; dates with shifts of their own; copies and history.
- Worked time against attendance, and labor cost of an order. They need production runs (M4).

## Tests

FlowMat's workforce tests were moved with their numbers unchanged, except those that need production runs (`WorkerLaborCost`, `LaborCostPremiumFollowup` and one of `WorkerAttendance`). `FlowMatStandIn`, in the tests only, answers the few FlowMat requests they use to set up a project, its time zone and its holidays.
