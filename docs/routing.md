# Routings

Each item has at most one routing. A revision lists the steps that make its base quantity, in order.

| # | Rule | Otherwise |
|---|---|---|
| RT1 | Status goes `draft → approved → retired` only | 409 |
| RT2 | Only a draft is edited or deleted; saving replaces all its content | 409 |
| RT3 | A routing has one draft at a time; a deleted draft's number is not reused | 409 |
| RT4 | Effective days are inclusive; a missing end is open | 400 if the end is before the start |
| RT5 | Approved revisions never overlap, so at most one is in force on a day | 409 |
| RT6 | Approving with `endEarlier` ends overlapped revisions the day before the new one starts, if they started earlier and do not outlast it | 409 |
| RT7 | Approval needs a step, a work center or equipment and a standard time on each step, and active items; all problems are reported at once | 400 |
| RT8 | The owner approves and retires, editors write, members read | 403 |
| RT9 | Retiring needs a reason | 400 |
| RT10 | A step lists a material once and never the item being made | 400 |
| RT11 | A change names the `version` it was based on | 409 |

Changes to one routing are serialized by a lock on its row. "Today" is a day in `mes.zone` (default `Asia/Seoul`).

## API

Every request needs `Authorization: Bearer <FlowMat token>`. Answers are `{success, data, message}`.

| Method | Path | Does |
|---|---|---|
| GET, POST | `/api/items` | List (`projectId`), add |
| PUT | `/api/items/{itemId}` | Change a local item |
| POST | `/api/items/copy?projectId=` | Copy from FlowMat; safe to repeat |
| GET, POST | `/api/routings` | List (`projectId`), create with a first draft |
| GET | `/api/routings/effective?projectId=&itemId=&on=` | Approved revision for a day, today by default |
| GET | `/api/routings/{routingId}` | Its revisions |
| POST | `/api/routings/{routingId}/revisions` | New draft, copied with `copyFromRevisionId` |
| GET, PUT, DELETE | `/api/routing-revisions/{revisionId}` | Read, save or delete a draft |
| POST | `/api/routing-revisions/{revisionId}/approve`, `/retire` | Approve, retire |
