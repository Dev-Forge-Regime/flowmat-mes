# ADR-001: A standalone MES service with routings

Date: 2027-01-01. Status: Accepted. Implements decisions 2 and 3 of FlowMat ADR-081 (approved 2026-12-22).

## Decisions

1. **One service with its own database.** Java 21, Spring Boot, PostgreSQL, Flyway. No stock ledger, costs or accounting. Users and projects are kept by id only.
2. **No accounts of its own.** `SignIn` says who the caller is, `ProjectAccess` what they may do in a project. They are apart because an OIDC token answers only the first. Today `FlowMatIdentity` implements both by passing the caller's token to FlowMat's public API. OIDC is added as another implementation, chosen by `mes.identity.provider`. Until then, **this service is unusable while FlowMat is down** (502).
3. **Items are minimal copies:** code, name, unit, LOT flag, active flag. A copy keeps FlowMat's item id, is read-only here, and is switched off, never removed, when FlowMat no longer lists it. If a local item has the same code, the copy is skipped and reported, because a person decides whether they are the same thing. Copying is manual for now.
4. **One routing for each item; its content is in revisions.** The rules follow FlowMat's BOM ([details](../routing.md)), except that there are three states (no pending approval) and a material's quantity is in its own unit only.
5. **Routings are new data,** so no second live copy appears. No FlowMat code is moved by this decision.
6. **Steps are a straight line.** No branches, merges or alternative paths.

## Not decided

- Publishing a draft from a FlowMat workflow. Only the column `source_workflow_revision_id` exists.
- Where equipment is read from. A step names a work center, or keeps an equipment id with its name at that time.
- The production BOM snapshot, which comes with work orders.
