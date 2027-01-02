# The shift handover

One page for a shift of a day (인계), made from what is recorded, so that nobody writes down again what the service knows. The leaving foreman hands it over with a note if there is something to say, and the next one confirms having read it.

On the page: machines standing now, calls for help that are open, jobs begun and not finished with how much is done, what the daily checks found wrong, machines not checked on the shift's day, and jobs that seem to have been left running ([machine day](machine-day.md), MD4). Each line leads to the screen where it is dealt with. The lines come from the same code as those screens.

| # | Rule | Otherwise |
|---|---|---|
| HO1 | **What is handed over is kept as it was at that moment and never changed**, the note too. What is said later is a note of its own with name and time | |
| HO2 | What has changed since, such as a machine that runs again, is shown apart from it | |
| HO3 | A shift is handed over once. Of two people at once one does and the other is told who | 409 |
| HO4 | One person confirms, and who and when is kept. It may be the one who handed over, where a factory has one foreman; the page says so | 409 |
| HO5 | A press carries a `requestId` and counts once, and confirming again changes nothing | 409 when the content differs |
| HO6 | **Not handing over is no fault and blocks nothing.** The page then says 인계 없음 and shows how things are now | |
| HO7 | A shift can be handed over from its start until twelve hours after its end. Later the page would show another shift's state | 409 |
| HO8 | Members read; editors hand over, confirm and add notes, as with jobs. Nobody is counted or ranked | 401, 403 |

## Which shifts there are

They are made from people's shifts ([workforce](workforce.md)), since those are the only ones the service knows:

- A break of up to two hours does not end a person's shift.
- People whose hours share more than half of the shorter one's are on the same shift, from the first start to the last end.
- A shift belongs to the day on which it begins, so a night shift is one page although it crosses midnight.
- While nobody has shifts, each day is one page. Where there are shifts, a day without any is listed only while it is today.
- A shift that was handed over keeps its hours when people's shifts are changed later.

The page opens with the newest handover nobody has confirmed, else the shift that began last. The last three days and today can be chosen; older ones stay on record.

## API

| Method | Path | Does |
|---|---|---|
| GET | `/api/handovers?projectId=&start=` | The page of a shift, the other shifts, what was handed over and what has changed since |
| POST | `/api/handovers` | Hand over: `projectId`, `requestId`, `start`, `note` |
| POST | `/api/handovers/{handoverId}/confirm` | Read |
| POST | `/api/handovers/{handoverId}/notes` | Add: `requestId`, `note` |

Tables are in V14. The page prints on one sheet with up to about forty lines; what has changed since is not printed. Who hands over is whoever is signed in, until [ADR-003](adr/ADR-003-operator-on-a-shared-terminal.md) is decided.
