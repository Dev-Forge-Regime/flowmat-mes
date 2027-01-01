# Equipment

Step M1 of [ADR-002](adr/ADR-002-moving-manufacturing-from-flowmat.md): FlowMat's `equipment` module, built here. **No project has switched.** FlowMat's equipment stays the live one for projects that use its manufacturing, and nothing is copied between the two.

## What is here

Under `/api/equipments`, with the HTTP contract and numbers of FlowMat's `/equipments` (its `docs/domain/equipment.md`, `equipment-schedule.md`, `equipment-changeover.md` and `equipment-setup-cost.md` state the rules):

- equipment with its details, status and status history
- calendars with several shifts and start dates, days of their own, downtime, and the time available in a period
- changeover minutes between items
- `GET /api/equipments/today?projectId=`, new here: each one's hours today and from today through Sunday (past days would count around the clock when a calendar is new), the downtime it is in and the next within seven days
- hourly cost with its history

Items are this service's copies. The project's time zone and holidays are read from FlowMat for each request; when they cannot be read, the request fails (502) instead of counting a holiday as a working day.

### One query set

`/api/equipments/today` reads the whole project at once: equipment, calendars, shifts, days of their own and downtime, five queries however much equipment there is. A test counts them. The hours come from the same code as `GET /api/equipments/{id}/availability`.

## What is not

- **Changeover rules on item attributes, and the changeover preview.** They match on setup attributes, which item copies do not carry yet. Leaving the rules out is safer than answering as if no rule matched.
- Load, readiness and sequence, which belong to work orders (M4).
- On the screen: days of their own, calendar start dates and history, changeovers and hourly cost. The screen has equipment, its status, its hours today and through Sunday, weekly shifts and downtime, and a routing step picks equipment from it.
- Messages in Korean from the service: it answers in FlowMat's English and the screen translates the common ones (`web/src/messages.ts`).

## Access

The services check access inside their transactions, as in FlowMat. `EquipmentAccessInterceptor` asks FlowMat beforehand and the answers are remembered for the request, so no check waits for the network while it holds a connection or a lock.

## Tests

FlowMat's equipment tests were moved with their numbers unchanged, except those that need work orders. Not moved: the migration test. `EquipmentAccessTest` stands in for the access test of calendar versions, which sets up FlowMat's own tables.
