# Benchmark: well-known MES products and FlowMat

Date: 2027-01-01. Every link was seen on 2027-01-01.

This decides what to build here and in what order. One test applies: **does a foreman or an operator in a small Korean factory use it every day?**

## Evidence and limits

- Only public product pages and help were used. No sign-up, no trial, and no screens, wording or code were copied.
- **The pages themselves could not be opened**: the work environment's network blocks the vendors' sites. Facts were checked only against the excerpts a public search shows of those pages. Nothing here says a product lacks something just because an excerpt did not show it.
- Vendor pages are vendors' claims and vary by version and plan. Nothing was tried hands-on.
- No foreman or operator was interviewed. The order is a judgement from this comparison and FlowMat's code, to be corrected by the first pilot.

## Products

| Product | Why |
|---|---|
| Siemens Opcenter Execution Discrete | Large-plant MES; depth of routings and nonconformances |
| Tulip | Built around the shop-floor screen; operator apps and version approval |
| Plex MES (Rockwell) | Workcenter terminal, enforced checks and scrap reasons in one flow |
| Odoo Shop Floor (added) | The other three aim at larger customers; this is a tablet screen small companies use |

### Siemens Opcenter Execution Discrete

- Layered process structures, alternative paths with a preferred one, and an operator landing page ([3.0](https://blogs.sw.siemens.com/opcenter/the-chief-innovations-in-siemens-opcenter-execution-discrete-3-0/)).
- Operators start, pause and complete operations, inspect, and report nonconformances at the terminal ([2301](https://static.sw.cdn.siemens.com/siemens-disw-assets/public/1kkWrI2rAlzfubdVTLAjvh/en-US/Siemens%20SW%20Whats%20New%20Opcenter%20Execution%20Discrete%202301%20Fact%20Sheet.pdf)).
- Affected units are contained until they are reworked or scrapped ([2507](https://blogs.sw.siemens.com/opcenter/whats-new-in-opcenter-execution-discrete-2507/)).
- A network view shows work order dependencies and completion ([2501](https://blogs.sw.siemens.com/opcenter/whats-new-in-opcenter-execution-discrete-2501/)).
- Work orders built on an outdated process plan are found and updated ([2407.0001](https://blogs.sw.siemens.com/opcenter/whats-new-in-opcenter-execution-discrete-2407-0001-version-update/)).
- Not confirmed: approval states of a routing revision, lists of pause reasons.

### Tulip

- An operator picks a work order, follows instructions and logs the completed quantity; the order's status follows. Scrap is kept on the order and defects in the station history ([order execution](https://support.tulip.co/docs/order-execution)).
- A terminal asks for good parts and defects of a chosen order ([performance visibility](https://support.tulip.co/docs/performance-visibility-terminal-1)).
- Any phone, tablet or computer can be a station's screen ([shop floor](https://support.tulip.co/docs/shop-floor-management)).
- One development version of an app, locked while approval is pending; only approved versions run on the floor; a rejection needs a comment ([approvals](https://support.tulip.co/docs/app-approvals), listed as a higher-plan feature).
- Not confirmed: whether routings are master data of their own.

### Plex MES (Rockwell)

- One workcenter screen shows jobs, setups and checksheets ([MES](https://plex.rockwellautomation.com/en-us/products/manufacturing-execution-system.html)).
- A routing is the series of steps to make a part: operation number and name, approved workcenters and suppliers, crew size. Setup times and reasons for delay are recorded ([plex-wp008](https://literature.rockwellautomation.com/idc/groups/literature/documents/wp/plex-wp008_-en-p.pdf), [operational control](https://plex.rockwellautomation.com/en-us/resources/10304-gaining-operational-control-w-p-updated.html); the search merged these, so which page says what is not separated).
- Production cannot be recorded until required checksheets are done, and scrap needs a reason code ([error proofing](https://plex.rockwellautomation.com/en-us/resources/10199-6-ways-error-proofing-protects-your-manufacturing-business.html) and the pages above, same limit).
- Recording production depletes source inventory ([automotive](https://plex.rockwellautomation.com/en-us/resources/plex-mes-automotive.html)).
- Not confirmed: how routing revisions are approved, details of the operator screen.

### Odoo Shop Floor

- Starting a work order runs a timer, pressing again pauses it, and Mark as Done removes the card. Time is kept for each operator and order. Operators sign in with a PIN on a shared terminal ([19.0](https://www.odoo.com/documentation/19.0/applications/inventory_and_mrp/manufacturing/shop_floor/shop_floor_tracking.html)).
- A "My WO" view lists the operator's own orders ([20.0](https://www.odoo.com/documentation/20.0/applications/inventory_and_mrp/manufacturing/shop_floor/shop_floor_tracking.html)).
- Defective components can be scrapped ([19.0 overview](https://www.odoo.com/documentation/19.0/applications/inventory_and_mrp/manufacturing/shop_floor/shop_floor_overview.html)).
- Not confirmed: blocking a work center and its reasons, registering partial quantities.

## Comparison

"FlowMat today" is its `dev` at `bc9e614`: the code, `docs/domain` and `docs/status/CURRENT_CAPABILITIES.md`.

| Area | Products | FlowMat today | Decision |
|---|---|---|---|
| Routing | Opcenter and Plex: an item's operations and allowed work centers | None; production follows a workflow revision | **Take.** Steps, work center, standard time, materials. No alternative paths: a straight line is easier for a foreman to edit |
| Revisions and approval | Tulip: one editable version, approval before use | BOMs have it: owner approval, no overlapping periods | **Take**, with the BOM's rules and the three states of ADR-081 |
| Operator screen | All four | None. Run detail is a desk screen with many panels, and a run has no paused state | **Take.** My work and large buttons only; paused is a state |
| Quantity and defects | Good and defective counts, reason codes | Output and defects are recorded apart; the defect type is not picked from a list | **Take.** Both at once, in several goes, with a picked reason |
| Progress | Station and order status | Work order list, equipment load, plan against finished runs | **Take.** What runs, what is paused, what is late. No dependency graph: orders are few |
| Instructions and checks | Plex: checks before recording | Instruction revisions, step checks, limits, inspection standards, finish blocking | **Move, then attach** to routing steps; required checks block completion |
| Nonconformance | Opcenter: containment | NCR, corrective action, effect check, LOT hold | **Move as is.** Operators need only one "report a problem" button |
| Equipment downtime | Plex: production, setup, maintenance, downtime log | Calendar and downtime periods; no start and stop on the floor | **Take.** Started and ended at the terminal with a reason. No machine connection |
| Setup | Plex: times and delay reasons | Changeover rules and recorded setups | **Move as is** |
| Shared terminal | Odoo: pick a name, enter a PIN | None; everyone signs in | **Take later.** It touches sign-in and needs its own design |
| Stock depletion | Plex: with production | Run inputs move the ledger | **Not here.** The ledger is ERP's; MES records and requests |
| Customers build screens | Tulip's core | None | **No.** Small factories have nobody to build screens |
| SPC | Plex | Inspection records and a summary | **Later** |
| OEE | Plex | None | **Done** once quantities, defects and pauses arrived daily ([machine day](machine-day.md)) |

## Order of work

| # | Build | For | Done when |
|---|---|---|---|
| 1 | **Routing and approval**, with item copies | Foreman | Today's approved revision is found by item and never changes |
| 2 | **Today's work: start, pause, complete**, with good and defective quantity on a pinned revision; a repeated press counts once | Operator | A job is finished on a tablet without typing text |
| 3 | **Progress board**: running, paused, late, quantity against target | Foreman | The office knows without asking the floor |
| 4 | **Pause and defect reasons**: a short list the factory edits, totals by reason | Both | The week's three largest reasons are visible |
| 5 | **Instructions and required checks on steps** | Operator | A step cannot be completed with a check missing |
| 6 | **Equipment downtime**, apart from jobs ([done](equipment.md#stops)) | Both | Stopped time is known for each machine |
| 7 | **Operator check on a shared terminal** ([proposed](adr/ADR-003-operator-on-a-shared-terminal.md)) | Operator | Each record says who did it |
| 8 | **Input and output LOTs, and the ERP link** by events | Foreman | Stock is not entered twice |

5 and 6 overlap quality and equipment features FlowMat already has, so the move is planned first to avoid two live copies.
