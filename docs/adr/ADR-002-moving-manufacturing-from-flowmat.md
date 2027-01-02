# ADR-002: The order of moving manufacturing from FlowMat

Date: 2027-01-01. Status: **Proposed.** Building the modules here needs no approval beyond review. Switching any project, touching a shared or production database, and dropping a foreign key each need a person's approval (FlowMat ADR-081 decision 6).

## Background

FlowMat still runs the live manufacturing features. Counted on its `dev` at `d4c109c` with the equipment split applied:

| Module | Tables | Java files | Endpoints | Built on | Used by |
|---|---|---|---|---|---|
| `equipment` | 11 | 75 | 32 | catalog | production (15 files) |
| `workforce` | 10 | 63 | 30 | project only | production (11 files) |
| `quality` | 6 | 65 | 28 | catalog, inventory, purchasing | production (3 files) |
| `production` | 21 | 241 | 94 | 11 business modules | answers questions that inventory, workflow, quality and sales ask through their own interfaces |

`production` reads equipment and shifts inside its planning loops. If equipment alone lived here, each plan in FlowMat would make many network calls and stop when this service does.

## Decisions

1. **Build module by module, switch project by project.** A module is built here without FlowMat using it. A project then moves all four modules at once. Until its switch FlowMat is the only live copy for it, and after it this service is, so no project ever has two.
2. **Order of building:** equipment → workforce → quality → production. Each needs only what comes before it, item copies and routings.

   | Step | Build here | Also needed | Done when |
   |---|---|---|---|
   | M1 equipment | Equipment, calendars, downtime, changeovers, hourly cost | Item copies (done). Routing steps then name equipment kept here | FlowMat's equipment tests pass here with the same numbers |
   | M2 workforce | Shifts, days off, attendance, labor rates | Project holidays and time zone read from FlowMat | The same for shifts and pay |
   | M3 quality | Inspections, standards, defects, NCR, corrective action | LOT kept as an id and a number. Holding a LOT becomes a request to ERP | A failed inspection's hold reaches ERP once, also after a lost answer |
   | M4 production | Work orders, runs, instructions, corrections, readiness, sequence and load | Jobs here grow into work orders. Stock moves and allocations become ERP commands (ADR-081 C2e) | The FlowMat journey from a sales order to finished goods passes across both services |

3. **Jobs are where work orders go.** M4 extends `job` instead of bringing a second kind of work order.
4. **Switching a project:** stop its manufacturing writes in FlowMat → copy with a repeatable tool → compare counts and sums for each table → a person confirms → turn on this service for it. FlowMat's rows stay, read-only. Going back is turning FlowMat on again, and is safe only until the first write here, so the comparison comes first. `flowmat-crm`'s rehearsal (`CrmDataMigration`) is the model for the tool.
5. **Cost figures stay with ERP.** Hourly cost and labor rates are kept here, and ERP reads them for costing (ADR-081 decision 1).

## What blocks each step

- M1 and M2: nothing. New projects can use them as soon as they are built.
- M3: nothing. Corrected on 2027-01-02: this said that FlowMat has no HTTP command to hold a LOT. It has one, `POST /inventory-transactions` with the type `quarantine`, which counts a `requestId` once ([quality](../quality.md#holding-a-lot)).
- M4: the stock ledger plan (C2e), which is not written yet, and FlowMat's item copies and routing column (C2c, C2d).
- Any switch: sign-in without FlowMat is **not** needed, since FlowMat still answers who the caller is.

## Alternatives

- **Module by module for all projects.** Rejected: planning in FlowMat would depend on this service for every slot and changeover, and two halves of one transaction would sit in two databases.
- **Everything at once.** Rejected: 48 tables and 184 endpoints in one step cannot be compared or undone in parts.

## Not decided

- How FlowMat marks a project as switched: a new edition value or a setting of its own. That change is FlowMat's.
- Whether history older than some date is copied or left readable in FlowMat.
- Dates.
