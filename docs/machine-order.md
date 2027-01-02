# The order of work on a machine

A foreman puts what each machine has to do in order by hand, on the progress board (현황). Operators see it on the work screen: the tasks that wait come in that order and the one to start next is marked 다음. Nothing is planned or calculated.

| # | Rule | Otherwise |
|---|---|---|
| MO1 | An order covers the steps whose routing names the machine, of open jobs planned up to today, that are not done. Steps with a work center only are in none | 400 for another machine's |
| MO2 | **No job is lost.** What is in no order, such as a job made later, follows the ones that are, by day and number. Done and cancelled ones drop out by themselves | |
| MO3 | **Nobody undoes another's order unseen.** A new order names the version it was made from, and is refused when someone saved another meanwhile | 409 |
| MO4 | The order as it is, sent again, changes nothing, so a lost answer does no harm | |
| MO5 | **It advises only.** Any step can be started. The operator is told which one was meant to be next, and the foreman's list marks one that runs while an earlier one still waits | |
| MO6 | Every saved order stays on record with who made it and when; the newest counts | |
| MO7 | Members read; editors put in order, as with jobs | 401, 403 |

`GET /api/machine-orders?projectId=` gives each machine with something to do. `PUT /api/machine-orders/{equipmentId}` takes `expectedVersion` (0 for the first) and `jobStepIds`. Tables are in V12.

Whether a step was taken before its turn is read from the order as it is now, not kept: once the earlier one has started, or the order is changed, the mark is gone.

FlowMat's own sequence, which plans with changeovers and load, moves here with work orders ([ADR-002](adr/ADR-002-moving-manufacturing-from-flowmat.md), M4) and would build on this.
