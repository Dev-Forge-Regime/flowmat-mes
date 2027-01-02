#!/usr/bin/env bash
# Brings up deploy/compose.example.yaml with a made-up FlowMat, and tries what docs/install.md says: the site, a back-up, losing the
# database, and restoring it. Under a project name of its own and on a free port, and everything of it is removed at the end.
#   scripts/try-install.sh        the image flowmat-mes:local must be there (docker build -t flowmat-mes:local .)
set -euo pipefail
cd "$(dirname "$0")/.."

work=$(mktemp -d)
project="mes-try-$$"
port=$(node -e "const s=require('net').createServer().listen(0,'127.0.0.1',()=>{console.log(s.address().port);s.close()})")
cat >"$work/env" <<EOF
MES_DB_PASSWORD=$(head -c 24 /dev/urandom | od -An -tx1 | tr -d ' \n')
FLOWMAT_ORIGIN=http://flowmat:8080
SITE=http://localhost
HTTP_PORT=127.0.0.1:$port
HTTPS_PORT=127.0.0.1:0
EOF
export COMPOSE="docker compose -p $project -f deploy/compose.example.yaml -f deploy/test/fake-flowmat.yaml --env-file $work/env"
cleanup() { status=$?; [ $status = 0 ] || $COMPOSE logs --tail 40 mes proxy; $COMPOSE down -v --timeout 5 >/dev/null 2>&1 || true; rm -rf "$work"; exit $status; }
trap cleanup EXIT

site="http://localhost:$port"
fail() { echo "FAILED: $*" >&2; exit 1; }
# check <what> <expected> <actual>
check() { [ "$2" = "$3" ] || fail "$1: expected $2, got $3"; echo "ok: $1"; }
code() { curl -s -o /dev/null -w '%{http_code}' "$@"; }
as_kim() { curl -fs -H 'Authorization: Bearer kim' -H 'Content-Type: application/json' "$@"; }
machines() { as_kim "$site/mes-api/equipments?projectId=p1" | node -p "JSON.parse(require('fs').readFileSync(0)).data.map((one) => one.equipmentName).join(',')"; }
add() { as_kim -d "{\"projectId\":\"p1\",\"equipmentName\":\"$1\",\"equipmentType\":\"machine\"}" "$site/mes-api/equipments" >/dev/null; }

$COMPOSE up -d --wait --no-build
check "the service runs as an ordinary user" mes "$($COMPOSE exec -T mes id -un)"
check "FlowMat is at /" 1 "$(curl -fs "$site/" | grep -c 'made-up FlowMat')"
check "the MES is at /mes/" 1 "$(curl -fs "$site/mes/" | grep -c '<title>FlowMat MES</title>')"
check "/mes goes there too" /mes/ "$(curl -s -o /dev/null -w '%{redirect_url}' "$site/mes" | sed "s#^$site##")"
asset=$(curl -fs "$site/mes/" | grep -o '/mes/assets/[^"]*\.js')
check "a built file is kept by browsers" 1 "$(curl -fsI "$site$asset" | grep -ci 'cache-control:.*immutable')"
check "the page itself is asked for again" 1 "$(curl -fsI "$site/mes/" | grep -ci 'cache-control: no-cache')"
check "a built file that is not there is not the page" 404 "$(code "$site/mes/assets/none.js")"
check "the API wants a sign-in" 401 "$(code "$site/mes-api/jobs?projectId=p1")"
check "the API does not lead to the service's own health" 404 "$(code -H 'Authorization: Bearer kim' "$site/mes-api/actuator/health")"
check "the service's own health is not on the site" 1 "$(curl -s "$site/actuator/health" | grep -c 'made-up FlowMat')"

add before
deploy/backup.sh "$work/mes.dump"
add after
check "both machines are there" after,before "$(machines)"

# The volume is gone, as with a lost disk; the service starts on an empty database, and the back-up brings the machine back.
$COMPOSE rm -sfv mes mes-db >/dev/null
docker volume rm "${project}_mes-data" >/dev/null
$COMPOSE up -d --wait --no-build
check "a new database is empty" "" "$(machines)"
if deploy/restore.sh "$work/mes.dump" 2>/dev/null; then fail "a restore must be confirmed"; fi
# Cut in its data, where its list of contents is still whole.
head -c -20 "$work/mes.dump" >"$work/cut.dump"
$COMPOSE exec -T mes-db pg_restore --list <"$work/cut.dump" >/dev/null || fail "the cut back-up should still list its contents"
add kept
if deploy/restore.sh "$work/cut.dump" --replace-everything 2>/dev/null; then fail "a cut back-up must be refused"; fi
check "a cut back-up changes nothing" kept "$(machines)"
deploy/restore.sh "$work/mes.dump" --replace-everything
check "the machine from before the back-up is back" before "$(machines)"
add again
check "and a new one can be added" again,before "$(machines)"
echo "All good."
