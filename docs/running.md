# Running and testing

Needs Java 21 and a PostgreSQL database used by this service only: Flyway migrates it at start, so never point it at FlowMat's. Settings are shown in [`.env.example`](../.env.example).

```bash
./gradlew bootRun                               # with the variables of .env.example set
./gradlew test jacocoTestCoverageVerification   # needs Docker; at least 45 % of lines, 30 % of branches
```
