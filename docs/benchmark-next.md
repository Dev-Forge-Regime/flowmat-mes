# The next five for the floor

Date: 2027-01-02. It follows the [first benchmark](benchmark.md), whose items 1–6 and machine day are made or in review. Items 7 (PIN at a shared terminal) and 8 (the ERP's ledger) wait for the owner and are not repeated here. **Chosen on 2027-01-02: 1, 2, then 3.** 3 shows calls on this service's screens only: sending them anywhere is still the owner's to decide and can be added later. 4 comes next, and 5 waits for where files are kept.

| # | State |
|---|---|
| 1 Daily machine check | [Done](machine-check.md) |
| 2 Order of work for each machine | [Done](machine-order.md) |
| 3 Call for help | [Done](help-call.md), on the screens only |
| 4 Shift handover | Next |
| 5 Drawing or photo on a step | Waiting |

The test is the same: does a foreman or an operator of a small Korean factory use it every day?

## Evidence and limits

- Only public help and product pages. **None could be opened**, because the work environment's network blocks them; facts come from search excerpts seen on 2027-01-02. Nothing was tried or copied.
- Not seeing something in an excerpt does not mean that a product lacks it.
- No foreman or operator was asked. The order, and how often each is used, are a judgement to be corrected by the first pilot.

| Need | In the excerpts | Here today |
|---|---|---|
| Daily check of a machine | MaintainX: a failed check can raise a work order or an alert ([inspections](https://www.getmaintainx.com/inspections), a vendor's claim) | Checks belonged to a job's step; a machine had none |
| Order of work | Odoo: work orders planned by work center ([18.0](https://www.odoo.com/documentation/18.0/applications/inventory_and_mrp/manufacturing/advanced_configuration/using_work_centers.html)). Plex: finite scheduling ([MES](https://plex.rockwellautomation.com/en-us/products/manufacturing-execution-system.html)) | Jobs come by day and number; the foreman could not change that |
| Calling for help | Tulip: a call from the station, given to someone and closed; some calls stop the station and some do not ([terminal](https://support.tulip.co/docs/andon-terminal), [management](https://support.tulip.co/docs/andon-management)) | A stop says why a machine stands, but asks nobody to come |
| Drawing at the step | Odoo: instructions open at the step, with an attached worksheet ([checks](https://www.odoo.com/documentation/19.0/applications/inventory_and_mrp/quality/quality_check_types/instructions_check.html), [control points](https://www.odoo.com/documentation/20.0/applications/inventory_and_mrp/quality/quality_management/quality_control_points.html)) | One line of text on a step |
| Shift handover | Not found in any excerpt; proposed from what the floor already records | Nothing in one place |

## Proposed order

| # | Make | Who needs it | How often | Done when | It must not |
|---|---|---|---|---|---|
| 1 | **Daily machine check**: a short list for each machine, answered on a tablet before work | Operator; foreman for what was wrong | Every machine, every day | A day's sheet is filled in under a minute, and the foreman sees what is wrong and what was not checked. A month prints on one page for an audit | Fill in a day that was missed, or stop a machine by itself |
| 2 | **Order of work for each machine**: the foreman moves jobs up and down, operators see what is next | Foreman, operator | Every morning and at each change | Operators start the next job without asking | Plan by itself, or refuse a job taken out of order; it only shows that it was |
| 3 | **Call for help**: material, maintenance or quality, with one press | Operator; whoever comes | Several times a day | The board shows who waits and since when, and how long answers took this week | Rank people by how fast they answer, or send messages outside without the owner's word |
| 4 | **Shift handover**: machines standing, jobs unfinished, checks that were wrong and open calls on one page, with a note | Foremen of two shifts; the morning after for one | Every shift | The next foreman confirms having read it, and nobody writes down again what is recorded | Ask for typing what the service knows, or change a page once it was confirmed |
| 5 | **Drawing or photo on a step** | Operator | Every job, most with a new item or person | The approved revision's drawing opens at the task in one press, also on a phone | Show a drawing of another revision, or become a second store for FlowMat's documents |

Why this order: 1 replaces paper many factories keep anyway and needs nothing else. 2 and 3 cut the two commonest questions on the floor, "what next" and "who comes". 4 is worth more once 1 and 3 are recorded. 5 helps the most at each use, but needs somewhere to keep files and a decision about FlowMat's instructions.

## To settle before building

- 2: FlowMat's sequence and load move here with work orders ([ADR-002](adr/ADR-002-moving-manufacturing-from-flowmat.md), M4). This is a plain order set by hand, and M4 would extend it.
- 3: without messages it works only where somebody looks at a screen.
- 5: where files are kept, how large they may be and how they are backed up. FlowMat's instruction revisions are to move in M4.
- 1, 3 and 4 name people. At a shared terminal that is whoever is signed in, until item 7 is decided.

## Not proposed now

Maintenance by running hours or strokes (needs counts from machines or steady records first), SPC (needs many measured values), messages to phones, and connections to machines.
