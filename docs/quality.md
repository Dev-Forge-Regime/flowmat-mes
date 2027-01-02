# Quality

Step M3 of [ADR-002](adr/ADR-002-moving-manufacturing-from-flowmat.md): FlowMat's `quality` module, built here. **No project has switched.** FlowMat's stays the live one for projects that use its manufacturing, and nothing is copied between the two. What operators check while working on a step is in [jobs](jobs.md#checks).

## What is here

With the contract and numbers of FlowMat (its `docs/domain/quality-inspection.md`, `inspection-standard.md` and `nonconformity.md` state the rules; code comments name the same files):

| Path | Holds |
|---|---|
| `/api/inspection-standards` | The checks an item gets, with limits, and whether a job must have them |
| `/api/quality-inspections` | Inspections of a LOT, a job or an item. Never edited; a new one follows a wrong one |
| `/api/jobs/{jobId}/quality-checklist` | The item's standards, each with the job's latest result |
| `/api/defects` | Defects, resolved once with what was done |
| `/api/nonconformities` | What went wrong, its cause, what happens to the product, corrective actions, and whether they worked |
| `/api/quality/summary` | Counts for a period |

Members read and editors write, as in FlowMat.

## What differs from FlowMat

- **A job stands where FlowMat has a production run:** `jobId` and `jobNo`. What is inspected on a job must be the item it makes or one its routing uses. Jobs do not record LOTs yet, so a LOT is checked by its item.
- **LOTs stay in FlowMat.** One named in a request is asked of FlowMat as the caller, before the transaction. Its id and its number at the time are stored; its status now is not answered.
- **`requestId`** may come with a new inspection, defect or nonconformity. Sent again it counts once; with other contents it is refused (409).

## What is not

- Holding a LOT after a failed inspection. Next.
- Writing defective stock off when a defect is resolved, and releasing a LOT after its receipt checks. They move stock, so they stay in FlowMat.
- Telling someone that an action is theirs. This service sends no notifications.
- A screen.

## Tests

FlowMat's quality tests were moved with their numbers unchanged, without the parts that move stock or need production runs: writing off, holding, releasing, and the step instruction's own inspections. Warehouse tasks left the paging test, which is not about them.
