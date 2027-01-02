# The machine day

For each machine and day, week or month: the time it was to work, the time it ran, why it stood, what it made, and the rates that follow. It only reads what jobs, [stops](equipment.md#stops) and calendars hold already; there is no table of its own.

`GET /api/machine-days?projectId=&from=&to=` (members; both days included, up to 92) gives the largest losses over all machines, and for each machine the figures of the whole time and of each day. On the screens it is **가동**: first what cost the most time yesterday and this week, then each machine.

## Definitions

| Figure | Here |
|---|---|
| Planned time | The machine's shifts, less holidays, days off and planned maintenance, up to now |
| Run time | The part of it in which at least one job ran and the machine was not stopped |
| Availability | Run time ÷ planned time |
| Performance | Standard time of everything made, good and defective ÷ time worked on those jobs |
| Standard time | The routing's run minutes for the quantity, and its setup minutes on the day the step began |
| Quality | Good ÷ good and defective |
| OEE | Availability × performance × quality |

Every rate is shown with the figures it comes from. Setup counts as standard work, because operators have no button for it and it lies inside the time worked.

## How time is counted

Each moment of a machine counts once. What comes first in this order has it: a stop, a running job, a breakdown written as planned downtime, a pause, and last "nothing recorded".

| # | Case | Counted |
|---|---|---|
| MD1 | Jobs that overlap | The machine ran once. For performance each job's own time is added up, so two jobs at once do not look twice as fast; a machine that truly makes both at once therefore looks slower than it is |
| MD2 | A stop inside a pause, or while a job runs on | As the stop |
| MD3 | One job paused while another runs | As running. Of several pauses at once the last one begun says why |
| MD4 | Work outside the planned time | Apart, and never in availability. **Only as far as a press in that same stretch shows somebody was there**: overtime ended at 20:00 counts, a job left running over lunch or through the night does not, and that time is shown as not counted. A job begun after the shift and never paused does count until the next shift; when nobody pressed anything for over four hours, the machine's card names it |
| MD5 | A running job, a lasting stop or pause | Up to now, as the plan is |
| MD6 | Days off and holidays | No planned time, so no availability; work on them is outside |
| MD7 | Midnight | Time is split there, also a night shift's. The day is the project's |
| MD8 | Quantities | On the day they were written down; a correction on the day of what it corrects. The totals on the reasons page put both a correction and a whole pause on the day of the press, so the two can differ |
| MD9 | Planned downtime | Maintenance and "other" are taken out of the plan. A breakdown is not: writing it down does not make it planned |
| MD10 | Dates without shifts | Nobody can say what was planned. Time is counted by the clock, shown apart, and kept out of availability and the largest losses |

## What is not known

It is null in the answer and a dash on the screen, with what to enter. Nothing is filled in.

| Case | Not known |
|---|---|
| No shifts, a day off, a shift not begun yet | Availability, OEE |
| A step without run minutes | Performance, OEE; the steps are named |
| A step worked on with no quantity written in the time, or the other way round | Performance, OEE; the steps are named. A longer period that holds both has them |
| Nothing made | Performance, quality, OEE |
| Items in different units on one machine | Quality, OEE |

Performance above 100 % is shown as it is, with a hint to check the standard time. Steps whose routing names no machine are in no figure; the page says how many were worked on.

A period with some dates without shifts has the availability of the other dates, and says how many were left out. A deleted machine is not shown, and one out of use only when something was recorded on it. Changes of a machine's status do not count as stops.

## Largest losses

Time it stood, by reason, and two more where performance and quality are known: *slower than the standard* (run time × (1 − performance)) and *time spent on defective pieces* (run time × performance × (1 − quality)). With them, what is left of the planned time is the OEE. "Nothing recorded" is listed like any reason: it is often the largest, and means that no job was started or nobody pressed.

## What others do

Seen on 2027-01-02. **No vendor page could be opened**, because the work environment's network blocks them: everything here was read only in search excerpts, which shorten and may misstate a page. Nothing was tried, and no text, screen or code was taken.

| Product | In the excerpts | Here |
|---|---|---|
| Odoo | OEE is the share of a work center's active time that is fully productive. The rest is lost to reduced speed (an order over its expected duration), missing material or equipment failure. A bar chart for all, a pie for one work center, and a target ([OEE, 19.0](https://www.odoo.com/documentation/19.0/applications/inventory_and_mrp/manufacturing/reporting/oee.html)) | Losses as time by reason, slowness among them. No target: a number nobody has measured yet invites pressing for it |
| Tulip | Availability: run time ÷ run, down and setup time. Performance: pieces × standard time ÷ shift less breaks. Quality: good ÷ all ([calculator](https://support.tulip.co/docs/oee-calculator)). Another app compares pieces with a target and leaves out time switched off ([dashboard](https://support.tulip.co/docs/simple-oee-dashboard)) | Availability is against the plan, so time nobody recorded is not hidden. Performance is against time worked; against the whole shift, a stop would count twice |
| Plex (Rockwell) | Availability: run time ÷ planned production time, where stops include breakdowns and changeovers. Performance: ideal cycle time × count ÷ run time. Quality: good ÷ all, rework counted as bad ([blog](https://plex.rockwellautomation.com/en-us/blog/understanding-impact-overall-equipment-effectiveness-calculation.html)) | The same three, with the routing's standard time for the ideal cycle. Rework is not recorded apart |

Not found in the excerpts: how any of them counts overlapping jobs, work outside the calendar or a missing standard time. Those rules are our own.
