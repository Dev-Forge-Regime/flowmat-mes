# Trying the MES against a real FlowMat

The CI tests make FlowMat up (`web/e2e/fake-flowmat.mjs`, `FakeFlowMat`). This runs the built screens and service against a real one.

```bash
(cd <FlowMat checkout>/flowmat_backend && ./gradlew bootJar)      # once
(cd web && npm ci) && scripts/with-real-flowmat.sh <FlowMat checkout>
```

It takes about a minute and needs Docker, Java 21 and Node 22. It starts two Postgres containers and a Redis on free ports, FlowMat with its demo data, this service and its screens on one origin, and removes them at the end. It reads no `.env` and uses no other database. It is not in CI, because it builds FlowMat. Set `CHROMIUM_PATH` to use a browser that is already installed.

- `web/e2e-real/flowmat.spec.ts`: sign-in and a reload on the one-use refresh cookie, equipment hours and people's hours without FlowMat's holiday, a clock-in, a viewer kept from attendance and wages, items copied, a routing approved, a job started, paused with a reason and finished with defects, a viewer refused, FlowMat hanging while a press is sent, sign-out.
- `web/e2e-real/contract.spec.ts`: every field the service reads of FlowMat's answers, and FlowMat's refusals.

## First run: 2027-01-01, FlowMat `dev` at `d81556b`

Both pass, and nothing in the service had to change. `.env.example` had been wrong about FlowMat's `/api` path until the screens were built; this run would have found it.

With FlowMat hanging, a press is given up after about 5 s, the service's own limit, and is kept on the device; sent again when FlowMat is back, it counts once. **While FlowMat is down nobody can record work**, only keep one press for each step, because every request asks FlowMat who is calling (ADR-001 decision 2).

`/project-members` had no `userName` at that commit. Since FlowMat #565 it has, and the 근무 screen shows it.

Not tried: FlowMat's own screens on the same origin (both want `/`), an access token running out while in use, a real tablet, other browsers than Chromium.
