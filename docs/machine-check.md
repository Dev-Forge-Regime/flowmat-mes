# The daily machine check

A short list for each machine, answered on a tablet before work (점검). What was wrong stays on the progress board until someone writes what was done about it, and a month prints on one page.

| # | Rule | Otherwise |
|---|---|---|
| MC1 | A list has up to 20 questions: one to answer with right or wrong, or a number with at least one limit. A limit itself is right, and the limits alone decide | 400 |
| MC2 | **A list is never changed.** Saving makes the next version, in force from today, or from tomorrow when today's check was done. Days that are over keep the questions they were asked. A version without questions ends the checks | 409 when someone else saved first |
| MC3 | A check answers every question at once. Nothing is taken for right before it is answered, and there is no button for "all right" | 400 |
| MC4 | One check for each machine and day, **written on that day only**. A missed day stays missed: it cannot be filled in later, nor under another date | 409 |
| MC5 | A wrong answer is corrected with a reason. The first one stays on record and no longer counts. It may be corrected later, also on a day that is over | 409 when someone corrected it first |
| MC6 | Something wrong stays on the board, whatever day it was found, until someone writes what was done, once, or the answer is corrected to a right one | 409 |
| MC7 | **A check never stops a machine or a job.** A stop is pressed by a person ([stops](equipment.md#stops)) | |
| MC8 | A check carries a `requestId` and counts once, also when its answer was lost and midnight has passed since. Corrections do too | 409 when the content differs |
| MC9 | Members read; editors write lists, check, correct and write what was done, as with equipment and jobs | 401, 403 |

## Which days need one

A day needs a check when a list with questions was in force, the machine was in use at the end of the day, and a shift begins on it. Holidays, days off and days wholly under planned downtime need none. The morning of a night shift belongs to the day before. **Without shifts nobody can say what is a day off**, so every day needs one: give the machine its shifts. A day off can be checked all the same.

The day is the project's, from midnight to midnight. A night shift checks when it begins; after midnight it would count for the next day.

## API

| Method | Path | Does |
|---|---|---|
| GET | `/api/machine-checks?projectId=` | Today for each machine in use, its days missed of the last seven, and everything wrong that waits |
| GET | `/api/machine-checks/{equipmentId}/month?month=2027-01` | Every day of the month with its answers, and the lists they were asked by |
| PUT | `/api/machine-checks/{equipmentId}/list` | The next version: `expectedVersion` (0 for the first), `items` |
| POST | `/api/machine-checks/{equipmentId}/sheets` | Today's check: `requestId`, `day`, `listId`, `answers` |
| POST | `/api/machine-check-answers/{answerId}/corrections` | `requestId`, `value` or `passed`, `note`, `reason` |
| POST | `/api/machine-check-answers/{answerId}/fix` | What was done: `done` |

Tables are in V11. Rows are only added, never changed or removed.

## Limits

- Who checked is whoever is signed in. At a shared terminal that is one person for all, until [ADR-003](adr/ADR-003-operator-on-a-shared-terminal.md) is decided.
- The month is on one page with one list of 20 questions and a remark on every day. A month with several versions of a long list, or more remarks, can take a second.
- A check that is half filled in is lost when the page is closed.
