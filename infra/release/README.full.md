# X-IDE full server __VERSION__

This bundle runs the complete X-IDE stack with Docker:

- `full-server`: Javalin HTTP site + Tyrus WebSocket server behind Nginx (TLS 1.3),
  running on Java 17
- `mysql`: application database
- `server-ai`: Ollama with `MODEL_NAME` pulled at startup
- `submit`: isolated worker for untrusted code execution (test, debug, submit)

## Requirements

- Docker Engine or Docker Desktop with Compose v2.
- Network access on first run to download the configured Ollama model.
- About 4 GB of RAM (Ollama model, MySQL, the server, and the submit worker).
- The submit worker requires `NET_ADMIN` and `SYS_ADMIN` capabilities, and
  `seccomp=unconfined` / `apparmor=unconfined` security options (configured in
  `compose.full.yaml`). No `sudo` is needed on the host: the capabilities are
  granted to the container by Docker.

## Start

```sh
bash run.sh
```

On Windows, use `run.cmd` or `run.ps1`. The launcher pulls the images from the
registry, copies `.env.example` to `.env` on first run, and starts the stack.

Edit `.env` before the first start to replace `DB_PASSWORD` and
`DB_ROOT_PASSWORD`. `BIND_ADDRESS=0.0.0.0` allows students on the LAN to connect;
use `127.0.0.1` to keep the stack local. The submit worker requires
`SUBMIT_WORKER_TOKEN` to match the server (already configured in `.env.example`).

The submit worker runs with no published ports and connects outbound to the
main server at `wss://full-server:8443/ws/submit`. It executes student code in
`nsjail` sandboxes with resource limits and a strict egress firewall.

Open `https://localhost:8443/` (or `https://<LAN-IP>:8443/`). The certificate is
self-signed; verify the SHA-256 fingerprint printed by
`docker compose logs full-server` before accepting it in a browser.

## Images

The launcher pulls these images from the registry on first run:

- `${XIDE_SERVER_IMAGE:-luisotavio13/xide:latest}`
- `${XIDE_SUBMIT_IMAGE:-luisotavio13/xide-submit:latest}`
- `${XIDE_AI_IMAGE:-ollama/ollama:latest}`
- `${XIDE_DB_IMAGE:-mysql:8.4}`

Override them in `.env` to use your own registry.

## Stop

```sh
docker compose down
```

Add `-v` only when you also want to delete the database, uploads, TLS certificate
and model volumes.

## Roles

The full server runs with `XIDE_SERVER_ROLE=full` (HTTP site and WebSocket).
`site` starts only the HTTP site and `websocket` starts only the WebSocket endpoint.
