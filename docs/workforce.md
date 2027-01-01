# Workforce

Step M2 of [ADR-002](adr/ADR-002-moving-manufacturing-from-flowmat.md): FlowMat's `workforce` module, built here. **No project has switched.** FlowMat's stays the live one for projects that use its manufacturing. Nobody's shifts, attendance or wages are copied between the two.

## What is here

Under `/api/projects/{projectId}`, with the HTTP contract and numbers of FlowMat's `/projects/{projectId}` (its `docs/domain/worker-calendar.md`, ADR-013, ADR-017, ADR-024 to ADR-026 and ADR-028 state the rules; code comments name the same files):

- `/workers`: weekly shifts with start dates and rotas, dates with shifts of their own, days off, hours in a period, copies to other people, and the history of all of these
- `/workers/{userId}/attendance`: clock in, clock out, cancel with a reason
- `/workers/{userId}/labor-rates`, `/labor-premiums`, `/workers/{userId}/labor-premiums`, `/workers/{userId}/attendance-pay`: hourly rates, premiums and the pay they give

## Who may see and change what

The same as in FlowMat, checked by the services and by FlowMat's own tests:

| | Owner | The worker | Other editors | Viewers |
|---|---|---|---|---|
| Shifts, days off, their history | see, change | see, change if an editor | see | see |
| Attendance | see, record | see, record if an editor | no | no |
| Hourly rates, premiums, pay | see, change | no | no | no |

Someone who left the project loses access at their next request, because FlowMat is asked each time.

## What this service keeps about people

Their FlowMat user id and what is listed above, and nothing else. `/project-members` of FlowMat also answers with names and mail addresses; `FlowMatProjectMembers` reads the id, the role and the status, and drops the rest. That answer lives only as long as the request.

`WorkforceAccessInterceptor` asks FlowMat about the caller, the members, the time zone and the holidays before a request opens a transaction, as for [equipment](equipment.md#access).

## What is not

- A screen. It comes next: a person's own shifts and attendance, and the owner's view of the week.
- Worked time against attendance, and labor cost of an order. They need production runs (M4).

## Tests

FlowMat's workforce tests were moved with their numbers unchanged, except those that need production runs (`WorkerLaborCost`, `LaborCostPremiumFollowup` and one of `WorkerAttendance`). `FlowMatStandIn`, in the tests only, answers the few FlowMat requests they use to set up a project, its time zone and its holidays.
