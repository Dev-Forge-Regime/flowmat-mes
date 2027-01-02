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
- **`requestId`** may come with a new inspection, defect or nonconformity. Sent again it counts once. With anything else in it, or from someone else, it is refused (409), so nobody is told that something was saved which was not.

## Holding a LOT

A failed inspection of a LOT with `quarantineLot: true` asks FlowMat to hold it, through FlowMat's own `POST /inventory-transactions` (`quarantine`) with the signed-in person's token.

1. The inspection and the wish to hold are saved together. A failed inspection is never lost because FlowMat did not answer.
2. Then, outside any transaction, FlowMat is asked. **One request on one of the LOT's stock records holds the whole LOT**: that is how FlowMat does it, and a second request for another record would be refused.
3. The answer's `hold.status` is one of:
   - `held`.
   - `waiting`: it is not known whether the request arrived.
   - `refused`, with FlowMat's reason, such as a LOT without stock. FlowMat's own inspection is refused as a whole then; here the inspection stays.

`GET /api/lot-holds?projectId=` lists what is not held, oldest first. `POST /api/lot-holds/{holdId}/send` sends one again, as does sending the inspection again with its `requestId`. The request carries the same id and the same stock record each time, so it counts once. If someone in FlowMat released the LOT in the meantime, sending again does not hold it a second time.

**Nothing sends by itself.** This service has no sign-in of its own at FlowMat, so a waiting hold goes when someone with write access sends it, and FlowMat records that person.

## Screens

- **문제 알리기**, on an operator's task, asks for one line and raises a nonconformity about the job. The same form opens from a wrong check result on the foreman's board, already filled in.
- **품질** has nonconformities with their cause, disposition, actions and check of effect; inspections; open defects, which can be gathered on one nonconformity; and standards.
- LOTs that failed and are not held stand at the top of 품질, whichever part is open, until FlowMat holds them.
- A form sent again after a lost answer carries the same `requestId` until something in it is changed.
- LOTs to choose from are read from FlowMat by the browser, for items copied from FlowMat.

## What is not

- Writing defective stock off when a defect is resolved, and releasing a LOT after its receipt checks. They move stock, so they stay in FlowMat, and so does ending a hold.
- Telling someone that an action is theirs. This service sends no notifications.
- On the screen: older inspections than the last 50, the summary and a job's checklist.

## Tests

FlowMat's quality tests were moved with their numbers unchanged, without the parts that move stock or need production runs: writing off, holding, releasing, and the step instruction's own inspections. Warehouse tasks left the paging test, which is not about them.
