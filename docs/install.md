# Installing and looking after the MES

One image holds the service and its screens. [`deploy/compose.example.yaml`](../deploy/compose.example.yaml) runs it with a Postgres of its own and a proxy that puts FlowMat at `/` and the MES at `/mes/`. It is an example to copy; this repository deploys nothing. No project's data is moved from FlowMat by installing ([ADR-002](adr/ADR-002-moving-manufacturing-from-flowmat.md)).

## Install

Needs Docker with Compose, and a running FlowMat the containers can reach. FlowMat answers who is signed in and which projects they have, so **while FlowMat is down nobody can record work here**.

```bash
docker build -t flowmat-mes:local .
cp deploy/env.example deploy/.env && chmod 600 deploy/.env     # then fill it in; git ignores it
docker compose -f deploy/compose.example.yaml --env-file deploy/.env up -d --wait
```

People use `SITE` for both: FlowMat at `/`, the MES at `/mes/`. One sign-in is good for both, and terminals on the floor can sign in at `/mes/` itself.

- **Use `https://` for anything but a trial on the same machine.** Browsers give the numbers that mark each press, and the lock that lets tabs share a sign-in, to secure pages only.
- Keep a copy of `deploy/.env` where you keep other secrets. Postgres takes `MES_DB_PASSWORD` only when its volume is new; changing the file later does not change the database.
- Give each version a tag of its own (`flowmat-mes:2027-01-05`) and name it in `MES_IMAGE`, so the one before is still there.
- If another proxy is there already, such as the CRM's, copy the two MES routes from [`deploy/Caddyfile`](../deploy/Caddyfile) and leave `proxy` out. The proxy must share a network with `mes`.

## Back up

```bash
deploy/backup.sh /safe/place/mes-$(date +%F).dump
```

The service keeps running. **The file holds people's attendance, hourly rates and reasons for days off**: only its owner can read it; keep it on another machine and delete old ones. It has the MES's records only. FlowMat's projects, members, LOTs and stock are in FlowMat's own back-up; the MES keeps only their ids, so take the two close together.

## Restore

Everything written since the back-up is lost, so if the database still answers, back it up first.

```bash
deploy/restore.sh /safe/place/mes-2027-01-05.dump --replace-everything
```

It reads the whole file first and refuses one that is cut short, before anything stops. Then it stops the service, replaces the database in one transaction, and starts the service. If the restore itself fails, the database is as it was and the service stays stopped.

Afterwards:

- Work that was going on may show as running or paused from the time of the back-up. The foreman puts quantities right on the board.
- LOTs that failed inspections after the back-up stay held in FlowMat, though the inspections are gone here. Look at FlowMat's quarantined stock.
- Terminals may still keep presses that were never answered, and offer to send them. That is safe: each counts once.

## Upgrade

Flyway changes the database as the new version starts, and there is no script that changes it back. So:

1. `deploy/backup.sh <file>`
2. Build or pull the new image, and name it in `MES_IMAGE`.
3. `docker compose -f deploy/compose.example.yaml --env-file deploy/.env up -d --wait`
4. Open `/mes/` and the board. Screens that were open before need a reload.

To go back: name the old image in `MES_IMAGE` and restore the back-up of step 1. The old image alone is not enough.

Postgres 16 to 17 is not an upgrade of this kind: the new one does not read the old volume. Back up, start with an empty volume, restore.

## When it is down

Start with `docker compose -f deploy/compose.example.yaml --env-file deploy/.env ps`, then `logs --tail 100 mes`.

| What you see | Look at |
|---|---|
| Nothing opens, FlowMat neither | `proxy`: its log, ports 80 and 443, the certificate |
| FlowMat opens, `/mes/` answers 502 | `mes` is not running; its log says why |
| `mes` restarts again and again | The end of its log. `password authentication failed`: `.env` and the volume differ. `Migration … failed` or `Validate failed`: go back as above |
| `mes` runs but is `unhealthy` | `mes-db`, and the disk: `df -h` |
| The screens say the server cannot be reached, and FlowMat is slow or down | FlowMat, or `FLOWMAT_ORIGIN`. The MES stays healthy then, because a restart would not help |
| A project is refused with "MES를 쓰지 않습니다" | Its owner turns manufacturing on in FlowMat's project settings |
| Buttons do nothing on a terminal | The address is `http://` and not `localhost`; see Install |

Health: `docker compose … exec mes wget -qO- http://127.0.0.1:8082/actuator/health`. It is not on the public site.

## What was tried

`scripts/try-install.sh` does the above on throwaway containers with a made-up FlowMat, and CI runs it on every pull request with the image built from the `Dockerfile`. On 2027-01-02 it started the example, checked the routes, the caching and the sign-in, added a machine, backed up, added another, deleted the database's volume, started on an empty one, saw a cut back-up refused, and restored: the first machine was back, the second was not, and a new one could be added.

Not tried: an upgrade from an older image, a certificate for a real name, a back-up of a large database, and the CRM and the MES behind one proxy.
