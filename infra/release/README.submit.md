# X-IDE Submit Worker __VERSION__ — standalone bundle

This bundle deploys only the isolated submit worker. It does **not** include the server,
database or desktop client. It connects outbound to an existing X-IDE server and never
publishes a port. All student authentication and student identity stay on the server: the
worker receives only execution payloads.

## Requirements

- Docker with Compose v2, on a host that can reach the server's WSS port.
- No `sudo`/root on the host and no privileged container: the bundled Compose file
grants only `NET_ADMIN` and `SYS_ADMIN` plus unconfined seccomp/AppArmor so the
worker can create namespaces and apply its firewall. The only requirement is that
your user can reach the Docker daemon (for example, is in the `docker` group). The
worker process is root inside its own container by design; nothing runs as root on
the host.
- The server must accept worker connections on `/ws/submit` (any `full` server role).
- `SUBMIT_WORKER_TOKEN` must match the server's token. The server rejects an unauthenticated
  worker unless `SUBMIT_ALLOW_UNTOKENED_WORKER=true` is set explicitly there (dev only).
- Because there is no shared certificate volume, `SUBMIT_TLS_FINGERPRINT` is required. The
  server prints its SHA-256 fingerprint at startup.

## Configure and run

Unzip the bundle, then edit `.env`:

```env
SUBMIT_SERVER_URL=wss://192.168.1.42:8443/ws/submit
SUBMIT_SERVER_IP=192.168.1.42
SUBMIT_SERVER_PORT=8443
SUBMIT_WORKER_TOKEN=the-same-token-as-the-server
SUBMIT_TLS_FINGERPRINT=AA:BB:CC:...
SUBMIT_ROLES=all
```

`SUBMIT_ROLES=all` runs the combined worker. Set it to `test`, `debug` or `submit` (or a
comma-separated subset) to expose only those features. The image must contain the matching
feature classes; the release image does.

`SUBMIT_SERVER_URL` is the real target; `SUBMIT_SERVER_IP` is the single allowed address
checked by the worker and by its firewall. Both must resolve to the same host — changing
only one makes the worker refuse to connect. To move the worker, change both and restart
the container; on the server side, restart the server JVM as well so its address pin resets.

Start and inspect:

```bash
docker compose up -d
docker compose logs -f submit
docker compose exec -T submit java -jar /opt/xide/submit-all.jar --check-toolchains
```

The launchers (`run.sh`, `run.cmd`, `run.ps1`) do the same using the bundled `compose.yaml`.

## What the worker does

The server validates the student session and forwards `/test`, `/submit`, `/debug`,
`/debug/control` and `/sandbox/status` over the authenticated WebSocket. The worker runs each
program in `nsjail` (or fails to start when `SUBMIT_REQUIRE_NSJAIL=true` and nsjail is
missing), caps output, bounds CPU/memory/processes, and clears the process environment so
the token is never visible to submitted code. Debug adapters use loopback DAP; the container
firewall blocks every other destination for the sandbox user.

Only one worker address is accepted by the server at a time. A second worker, or a worker
from another address, is rejected until the server JVM is restarted.

See the [full submit guide](https://github.com/BrunoRNS/X-IDE/blob/main/docs/submit/README.md)
for request/response JSON and the end-to-end verification script.
