# X-IDE server __VERSION__

This bundle runs the pure server: Javalin + Nginx (HTTP + WebSocket) on Java 17.
There is no bundled database or AI; the database is external and configured in
`.env`.

## Requirements

- Docker Engine or Docker Desktop with Compose v2.
- A reachable MySQL 8.4 server with the credentials from `.env`.

## Start

```sh
bash run.sh
```

On Windows, use `run.cmd` or `run.ps1`. The launcher pulls the server image from
the registry, copies `.env.example` to `.env` on first run, and starts the stack.

Edit `.env` before the first start: set `DB_HOST` to the database host and replace
`DB_PASSWORD`. `BIND_ADDRESS=0.0.0.0` allows students on the LAN to connect; use
`127.0.0.1` to keep the stack local.

Open `https://localhost:8443/` (or `https://<LAN-IP>:8443/`). The certificate is
self-signed; verify the SHA-256 fingerprint printed by `docker compose logs server`
before accepting it in a browser.

## Images

- `${XIDE_SERVER_IMAGE:-seuuser/xide:latest}` (Docker Hub)

Override the image with `XIDE_SERVER_IMAGE` in `.env` if you publish under a
different name.

## Stop

```sh
docker compose down
```

## Role

The container runs with `XIDE_SERVER_ROLE=full` by default (HTTP site + WebSocket
server). Set `XIDE_SERVER_ROLE=site` in `.env` to disable the WebSocket server.