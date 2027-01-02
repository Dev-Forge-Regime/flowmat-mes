# Running and testing

Needs Java 21 and a PostgreSQL database used by this service only: Flyway migrates it at start, so never point it at FlowMat's. Settings are shown in [`.env.example`](../.env.example).

```bash
./gradlew bootRun                               # with the variables of .env.example set
./gradlew test jacocoTestCoverageVerification   # needs Docker; at least 45 % of lines, 30 % of branches
```

## Screens

`web/` holds the operator's screen (work), the foreman's (progress and routings) and the sign-in with a FlowMat account.

```bash
cd web && npm ci
npm run dev                                     # http://localhost:5174; MES_API_TARGET and FLOWMAT_API_TARGET point elsewhere
npm run lint && npm test && npm run build
../gradlew -p .. bootJar && E2E_DB_URL=jdbc:postgresql://localhost:5432/... npm run test:e2e   # a throwaway database only
```

The page, this service and FlowMat share one origin: `/mes-api/*` goes to this service's `/api/*`, and `/api/*` to FlowMat, whose sign-in cookie is set for `/api/auth`. A deployment needs the same two routes in its reverse proxy.

### Beside FlowMat's own screens

Both sets of screens want `/`, so build these for a path. It starts and ends with a slash, and is fixed in the built files:

```bash
MES_WEB_BASE=/mes/ npm run build
```

The image does this, and serves the screens itself ([install](install.md)). Without the image, the reverse proxy serves `web/dist` at `/mes/` and sends `/mes` there; FlowMat keeps `/` and `/api`. People signed in to one are signed in to the other. The sign-in form stays, for terminals on the floor, with a link to FlowMat's (`/?next=%2Fmes%2F`) for other ways to sign in; a FlowMat that does not know `next` opens its own home. The browser tests use the same `MES_WEB_BASE` as the build.

Outside `localhost` the screens need **HTTPS**: browsers give the numbers that mark each press (`crypto.randomUUID`) and the lock that lets tabs share FlowMat's sign-in (`navigator.locks`) to secure pages only.
