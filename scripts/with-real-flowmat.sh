#!/usr/bin/env bash
# Runs the browser journey in web/e2e-real against a real FlowMat (docs/real-flowmat.md).
#   scripts/with-real-flowmat.sh <FlowMat checkout>
# FlowMat's own screens are at / and the MES's at /mes/, on one origin.
# Everything is thrown away at the end: two Postgres containers and a Redis of its own on free ports, FlowMat's demo data, secrets made
# up for the run. It reads no .env and never touches another database. Needs Docker, Java 21, Node 22, `npm ci` in web/ and a built
# FlowMat: (cd flowmat_backend && ./gradlew bootJar) && (cd flowmat_frontend && npm ci && npm run build)
set -euo pipefail

flowmat=$(cd "${1:?FlowMat checkout}" && pwd)
mes=$(cd "$(dirname "$0")/.." && pwd)
flowmat_jar=$(find "$flowmat/flowmat_backend/build/libs" -name '*-SNAPSHOT.jar' | head -1)
[ -n "$flowmat_jar" ] || { echo "Build FlowMat first (see the top of this script)." >&2; exit 2; }
[ -f "$flowmat/flowmat_frontend/dist/index.html" ] || { echo "Build FlowMat's screens first (see the top of this script)." >&2; exit 2; }

logs=$(mktemp -d)
containers=()
pids=()
cleanup() {
  for pid in "${pids[@]}"; do kill -CONT "$pid" 2>/dev/null || true; kill "$pid" 2>/dev/null || true; done
  for id in "${containers[@]}"; do docker rm -fv "$id" >/dev/null || true; done
  echo "logs: $logs"
}
trap cleanup EXIT

secret() { head -c 24 /dev/urandom | od -An -tx1 | tr -d ' \n'; }
free_port() { node -e "const s=require('net').createServer().listen(0,'127.0.0.1',()=>{console.log(s.address().port);s.close()})"; }
# Starts a container on a port Docker picks, and leaves its id in $started.
start() { started=$(docker run -d "$@"); containers+=("$started"); }
port_of() { docker port "$1" "$2" | head -1 | sed 's/.*://'; }
wait_for() { for _ in $(seq 1 90); do if "${@:2}" >/dev/null 2>&1; then return; fi; sleep 1; done; echo "$1 did not start; see $logs" >&2; exit 1; }

password=$(secret); jwt_secret=$(secret)
start -e POSTGRES_USER=flowmat -e POSTGRES_PASSWORD="$password" -e POSTGRES_DB=flowmat -p 127.0.0.1::5432 postgres:16-alpine; flowmat_db=$started
start -e POSTGRES_USER=mes -e POSTGRES_PASSWORD="$password" -e POSTGRES_DB=mes -p 127.0.0.1::5432 postgres:16-alpine; mes_db=$started
start -p 127.0.0.1::6379 redis:7-alpine; redis=$started
wait_for "FlowMat's Postgres" docker exec "$flowmat_db" pg_isready -h 127.0.0.1 -U flowmat
wait_for "The MES's Postgres" docker exec "$mes_db" pg_isready -h 127.0.0.1 -U mes

flowmat_port=$(free_port); mes_port=$(free_port); web_port=$(free_port)
origin="http://127.0.0.1:$web_port"
(cd "$logs" && exec env DB_URL="jdbc:postgresql://127.0.0.1:$(port_of "$flowmat_db" 5432)/flowmat" DB_USERNAME=flowmat DB_PASSWORD="$password" \
  REDIS_HOST=127.0.0.1 REDIS_PORT="$(port_of "$redis" 6379)" JWT_SECRET="$jwt_secret" MAIL_HOST=127.0.0.1 MAIL_PORT=9 MAIL_USERNAME=none MAIL_PASSWORD=none \
  AUTH_LOGIN_ACCOUNT_LIMIT=100 AUTH_LOGIN_IP_LIMIT=200 FRONTEND_URL="$origin" APP_OAUTH2_REDIRECT_URI="$origin/oauth2/success" APP_CORS_ALLOWED_ORIGINS="$origin" \
  java -jar "$flowmat_jar" --spring.profiles.active=dev --server.port="$flowmat_port" --server.address=127.0.0.1) >"$logs/flowmat.log" 2>&1 &
flowmat_pid=$!; pids+=("$flowmat_pid")
(cd "$mes" && ./gradlew -q bootJar) >"$logs/build.log" 2>&1
(cd "$mes/web" && MES_WEB_BASE=/mes/ npm run build) >>"$logs/build.log" 2>&1
MES_DB_URL="jdbc:postgresql://127.0.0.1:$(port_of "$mes_db" 5432)/mes" MES_DB_USERNAME=mes MES_DB_PASSWORD="$password" MES_PORT="$mes_port" \
  FLOWMAT_API_BASE_URL="http://127.0.0.1:$flowmat_port/api" java -jar "$mes/build/libs/flowmat-mes-0.0.1-SNAPSHOT.jar" >"$logs/mes.log" 2>&1 &
pids+=("$!")
node "$mes/web/e2e-real/one-origin.mjs" "$web_port" "$flowmat/flowmat_frontend/dist" "$mes/web/dist" "$flowmat_port" "$mes_port" >"$logs/web.log" 2>&1 &
pids+=("$!")
wait_for FlowMat curl -fs "http://127.0.0.1:$flowmat_port/api/actuator/health/readiness"
wait_for "The MES" curl -fs "http://127.0.0.1:$mes_port/actuator/health"

cd "$mes/web"
REAL_ORIGIN=$origin JWT_SECRET=$jwt_secret FLOWMAT_PID=$flowmat_pid FLOWMAT_DB=$flowmat_db npx playwright test --config playwright.real.config.ts "${@:2}"
