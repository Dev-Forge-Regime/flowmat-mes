# The call for help

An operator calls for material, maintenance or quality with one press, at the task or at the machine. The progress board (현황) shows who waits, the longest first; the equipment screen shows a machine's own calls.

**Calls are shown on the screens of this service only. Nothing is sent outside**: no message, mail or push. Whether and where to send them is still the owner's to decide and can be added later. Until then a call is seen only where somebody looks at a screen or hears it.

| # | Rule | Otherwise |
|---|---|---|
| HC1 | A call says what for and where: the machine, or the work center of a step that names none. A note is optional | 400 |
| HC2 | **One open call for the same thing at the same place.** A second press, from the job, the machine or another person, gets the one that is open, and the screen says who made it; a note typed with it is not added | |
| HC3 | A press carries a `requestId` and counts once, also when it is sent again after the call is over | 409 when the content differs |
| HC4 | One person is on the way ("가는 중"). Of two at once one wins and the other is told who | 409 |
| HC5 | It is closed with what was done, by anyone who may record work, also if nobody said they were coming. Of two at once one wins and the other reads what was done | 400, 409 |
| HC6 | The one who called can withdraw it while it is open. Withdrawn calls are in no count | 403, 409 |
| HC7 | **A call never stops or starts a machine or a job.** Where no stop is recorded, the screen offers to record one in the usual way ([stops](equipment.md#stops)), as a second press | |
| HC8 | Open calls do not end with the day. They stay and say from when they are, such as "어제 16:20부터" | |
| HC9 | Members read; editors call, answer and close, as with jobs | 401, 403 |

## On the screen

- Calls are read every ten seconds. When the last answer is older than half a minute, or a read fails, the screen says that it does not know who waits, and since when, and shows no old calls. It says so too when nothing could be read from the start.
- A new call can make a short sound on the board. It is off until someone presses for it there, because browsers allow sound only after a press, and is off again after a reload.
- How long a call has waited follows the service's clock.

## How long answers took

For the calls since Monday, by what for and where: how many, and the average time until someone took or closed it. **Nobody is named or ranked.** With fewer than five answers there is a count and no average. Time is by the clock, so a call left overnight counts the night.

## API

| Method | Path | Does |
|---|---|---|
| GET | `/api/help-calls?projectId=` | Open calls, and this week's counts |
| POST | `/api/help-calls` | Call: `requestId`, `kind` (`material`, `maintenance`, `quality`), `jobStepId` or `equipmentId`, `note`. `made` is false when the same was open already |
| POST | `/api/help-calls/{callId}/take`, `/close` (`done`), `/withdraw` | |

The table is in V13. Who calls or comes is whoever is signed in, until [ADR-003](adr/ADR-003-operator-on-a-shared-terminal.md) is decided. Someone who said they were coming cannot take it back; anyone else can still close the call.
