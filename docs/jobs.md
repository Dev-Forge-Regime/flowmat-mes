# Jobs

A job is one item to make on a day, by the routing revision approved for that day. Operators press buttons on its steps.

| # | Rule | Otherwise |
|---|---|---|
| JB1 | A job is pinned to the revision in force on its day; retiring that revision later does not stop the job | 409 when none is in force |
| JB2 | A step goes `ready → running ⇄ paused → done` | 409 with where it is now |
| JB3 | `start` and `pause` take no quantity. `report` adds good and defective quantity. `finish` adds the last of it and needs some in total | 400 |
| JB4 | `correct` adds or takes away, never below 0. `reopen` puts a finished step back to paused | 400, 409 |
| JB5 | Every press carries a `requestId`; the same press sent again counts once. Creating a job works the same way | 409 when the content differs |
| JB6 | Worked time runs only while a step is running | |
| JB7 | Steps may overlap: a later step can start before an earlier one is done | |
| JB8 | A job is done when all its steps are. An open job is cancelled with a reason, and only while nobody is working on it | 400, 409 |
| JB9 | Members read; editors create, work and cancel | 403 |
| JB10 | `pause` and defective quantities may carry a reason from the project's list; a press without one still counts, as "no reason" | 400 when the reason is of the other kind or not on the list |
| JB11 | Reasons are switched off, never removed. Editors keep the list | 403 |
| JB12 | A pause lasts from its press to the step's next `start` or `finish`, or until the job is cancelled. It counts on the day it began, and only in working hours | |

### Which hours count

Totals of pauses and of [stops](equipment.md#stops) leave out nights, breaks between shifts and holidays:

1. The machine's shifts, when the step or the stop has a machine with shifts.
2. Else, for a pause, the shifts of the person who pressed it, less their days off.
3. Else the clock, and the answer says so.

`leftOut` is what was not counted, in minutes, and `byClock` how many were counted by the clock, in full or for dates before the first shifts. The screens show both, so that nobody takes a total for the time on the clock. A break counts unless the shifts leave it out, such as 09:00–12:00 and 13:00–18:00. Planned downtime is not left out, because a breakdown is often written down both ways.

### Checks

A routing step can list what to check while working on it. They belong to the revision, so an approved one never changes.

| # | Rule | Otherwise |
|---|---|---|
| CK1 | A check is a question (right or not) or a measured value with a unit and limits. A limit itself is still right | 400 |
| CK2 | Required checks without a result block `finish`, and the refusal names them | 409 |
| CK3 | The limits decide; only where there are none does the operator say whether it is right | 400 |
| CK4 | **A result that is wrong is recorded and does not block finishing**, as in FlowMat. It shows on the foreman's board. Blocking would teach people to write a number that fits | |
| CK5 | Checking again adds a result; the last one counts and the earlier ones stay. Until the step is done, also before it starts | 409 |
| CK6 | Every result carries a `requestId` and counts once, as presses do | 409 when the content differs |

Presses are kept in `job_step_event` and never changed. Changes to one job are serialized by a lock on its row.

**A press whose answer is lost** is kept in the browser with the id of the person who pressed, and sent again on request. The service records whoever is signed in when it arrives, at the time it arrives. So if someone else is signed in by then, the screen names the first person and asks before sending, and the record goes under the second.

**No stock moves.** Quantities are production records (FlowMat ADR-079 decision 5).

**Not the same as FlowMat's work orders.** FlowMat's work orders and runs stay the live ones for projects that use them, and nothing is copied between the two. A project uses one or the other until the move is planned.

## API

| Method | Path | Does |
|---|---|---|
| GET | `/api/jobs?projectId=&upTo=` | Open jobs planned up to a day (today by default) and those finished today |
| POST | `/api/jobs` | Create: `requestId`, `projectId`, `itemId`, `targetQuantity`, `workDate`, `note` |
| POST | `/api/jobs/{jobId}/cancel` | Cancel: `reason` |
| POST | `/api/job-steps/{jobStepId}/events` | Press: `requestId`, `kind`, `goodQuantity`, `defectQuantity`, `reasonId` |
| POST | `/api/job-steps/{jobStepId}/checks` | Result of a check: `requestId`, `checkId`, `value` or `passed`, `note` |
| GET, PUT | `/api/reasons` | List (`projectId`); add or switch one: `projectId`, `kind` (`pause`, `defect`, `stop`), `name`, `active` |
| GET | `/api/reasons/totals?projectId=&from=&to=` | Minutes paused and stopped and defective quantity by reason, largest first; the last 7 days by default |

## Not decided

Defects and nonconformities are in [quality](quality.md). Who is working on a shared terminal comes later in the [order of work](benchmark.md#order-of-work).
