# Configuration Reference

Complete list of environment variables for `.env`.

## Required Variables

| Variable | Description | Example |
| ---------- | ------------- | --------- |
| `DB_NAME` | MySQL database name | `xide` |
| `DB_USER` | MySQL application user | `xide` |
| `DB_PASSWORD` | Application user password | `secure_password_123` |
| `DB_ROOT_PASSWORD` | MySQL root password | `secure_root_password_456` |

Important: Replace the example passwords in `.env.example` before running `make run-server`.

## Network & TLS

| Variable | Description | Default | Notes |
| ---------- | ------------- | --------- | ------- |
| `BIND_ADDRESS` | Host interface for published ports | `0.0.0.0` | Use `127.0.0.1` for local-only |
| `HTTPS_PORT` | Published HTTPS/WSS port | `8443` | Change if port conflicts |
| `DB_PORT` | Host port published for MySQL | `3306` | Change to `3307` (or another free port) when 3306 is busy; the container still listens on 3306 |
| `TLS_HOST` | Fixed certificate host (FQDN or IP) | auto-detect | Leave unset for LAN IP auto-detection |
| `TLS_HOST_AUTO` | Internal flag for auto-detection | `1` | Set by Makefile, do not edit |

### TLS_HOST Behavior

- **Unset (default)**: Makefile detects LAN IP via default route, generates cert for that IP + `localhost` + `127.0.0.1`. Certificate regenerates automatically if LAN IP changes.
- **Set explicitly**: Certificate generated once for the specified host. Changing requires `docker volume rm xide_tls_certs` (or delete the volume in Docker Desktop).

#### How Auto-Detection Works

The Makefile determines the LAN IP by checking the source address of the default route:

```bash
ip -4 route get 1.1.1.1 | sed -n 's/.*src \([0-9.]*\).*/\1/p'
```

On Windows, it uses PowerShell's `Find-NetRoute`. This IP becomes the Subject Alternative Name (SAN) in the generated certificate, along with `localhost` and `127.0.0.1`.

The certificate and key are stored in the `tls_certs` Docker volume, which persists across container restarts. When the LAN IP changes, the entrypoint script detects the mismatch and regenerates the certificate.

### Certificate Generation Details

The entrypoint script (`infra/nginx/docker-entrypoint.sh`) uses OpenSSL to generate a self-signed certificate:

- Algorithm: RSA 2048-bit
- Validity: 365 days
- SANs: TLS_HOST (or auto-detected IP), localhost, 127.0.0.1
- TLS version: 1.3 only (enforced by Nginx configuration)

## Classroom File Server

| Variable | Description | Default |
| ---------- | ------------- | --------- |
| `CLASSROOM_PORT_RANGE` | HTTPS port range for hosted folders | `8083-8102` |

Each classroom folder gets a unique port from this range, and the same port is
published on the host. Only accessible on LAN when `BIND_ADDRESS=0.0.0.0`.

`make run-server` and `make run-dev-server` check the host before starting: when
any port of the configured range is already in use (another service, another
stack), the whole range moves forward to the next free block of the same size and
the server hosts folders there. A busy port therefore never stops the stack. When
starting Compose directly, move `CLASSROOM_PORT_RANGE` yourself when a port is
busy.

### How Classroom Hosting Works

When a user creates a classroom folder through the web UI:

1. The server assigns an available port from the range
2. An embedded static file server listens on that port and reuses the edge certificate
   (exported as `/etc/nginx/certs/server.p12` by the container entrypoint)
3. The folder contents are served over HTTPS
4. Multiple classrooms can run simultaneously on different ports

Because the certificate is self-signed, students see the usual browser warning; on a
trusted classroom LAN that warning can be accepted (Advanced -> Proceed) or the
certificate can be imported into the device trust store. Classroom links use the same
scheme as the app, so no page mixes HTTP and HTTPS.

This is designed for distributing course materials (HTML, PDF, assets) within a trusted classroom network.

## Isolated Submit Worker

The `submit` service runs untrusted code in `nsjail`. It only makes outbound WebSocket
connections to the main server and is never published on a host port. In the Compose stack
it joins the dedicated `submit-network` (`172.20.0.0/24` by default). If that range
overlaps another Docker network or your LAN, change `SUBMIT_NETWORK_SUBNET` and
`SUBMIT_SERVER_IP` together. The separate downloadable bundle connects to any reachable
server instead. The server is the only component that knows the
student: it authenticates the session and forwards execution requests. The worker only
knows the worker token and never receives credentials or student identity.

| Variable | Description | Default |
| ---------- | ------------- | --------- |
| `SUBMIT_ROLES` | Features served by this worker: `all`, or a comma-separated subset of `test`, `debug`, `submit` | `all` |
| `SUBMIT_SERVER_URL` | Main server WebSocket endpoint; this is the actual connection target | `wss://full-server:8443/ws/submit` |
| `SUBMIT_SERVER_IP` | Single allowed server address/hostname (pin) and the fixed full-server address on `submit-network`. Must resolve to the same host as `SUBMIT_SERVER_URL` | `172.20.0.10` |
| `SUBMIT_NETWORK_SUBNET` | Subnet of the isolated `submit-network`; change together with `SUBMIT_SERVER_IP` | `172.20.0.0/24` |
| `SUBMIT_SERVER_PORT` | Main server WSS port allowed by the firewall | `8443` |
| `SUBMIT_WORKER_TOKEN` | **Required** shared secret in the worker handshake. `make run-dev-server` generates it in `.env` when missing or still the example placeholder; other modes refuse to start without it and the server rejects an unregistered worker | `change-this-worker-token` |
| `SUBMIT_ALLOW_UNTOKENED_WORKER` | Local-dev escape hatch; never enables in production | `false` |
| `SUBMIT_TLS_FINGERPRINT` | Pinned SHA-256 certificate fingerprint; required for a standalone worker | empty |
| `SUBMIT_TLS_CERT` | Certificate used to derive the fingerprint when none is configured | `/etc/nginx/certs/server.crt` |
| `SUBMIT_WORKSPACE` | Per-execution workspace root inside the container | `/var/lib/xide/submit` |
| `SUBMIT_NSJAIL_PATH` | Path to the `nsjail` executable | `/usr/sbin/nsjail` |
| `SUBMIT_SANDBOX_UID` / `SUBMIT_SANDBOX_GID` | UID/GID mapped to root inside the sandbox | `65534` |
| `SUBMIT_QUEUE_CAPACITY` | Maximum queued executions | `64` |
| `SUBMIT_MEMORY_MB` | Default memory limit | `256` |
| `SUBMIT_DEFAULT_TIMEOUT_MS` | Base for per-language `/test` and `/submit` defaults | `5000` |
| `SUBMIT_MAX_TIMEOUT_MS` | Maximum accepted timeout | `60000` |
| `SUBMIT_COMPILE_TIMEOUT_MS` | Compilation timeout | `30000` |
| `SUBMIT_DEBUG_TIMEOUT_MS` | Maximum debug session running time | `120000` |
| `SUBMIT_MAX_OUTPUT_BYTES` | Output cap per process | `1048576` |
| `SUBMIT_REQUIRE_NSJAIL` | Fail when nsjail is missing (keep `true` in production) | `true` |
| `SUBMIT_DEBUG_ENABLED` | Accept `/debug` sessions | `true` |
| `SUBMIT_RECONNECT_DELAY_MS` | Delay before reconnecting after a disconnect | `5000` |
| `SUBMIT_VALIDATE_TOOLCHAINS` | Verify toolchains at startup | `true` |
| `SUBMIT_FIREWALL_ENABLED` | Apply the container egress firewall at startup | `true` |
| `SUBMIT_DNS_IP` / `SUBMIT_DNS_PORT` | Docker DNS endpoint allowed through the firewall | `127.0.0.11:53` |

When a request omits `timeoutMs`, `/test` and `/submit` scale
`SUBMIT_DEFAULT_TIMEOUT_MS` by language: C, C++, Go and Rust use 1×; Java, C#, JavaScript
and Python use 2×; Groovy uses 3×; Kotlin uses 4×. An explicit request timeout overrides
that default, and a subtask timeout overrides the request timeout. All values are capped
by `SUBMIT_MAX_TIMEOUT_MS`. Debug requests default to 120 seconds for Java and 60 seconds
for Go, JavaScript and Python; `SUBMIT_DEBUG_TIMEOUT_MS` caps them.

The pin is checked on both sides: the server accepts only the first authenticated address
for the lifetime of its JVM, and the worker refuses to connect unless its configured host
resolves to the same address. A different address requires restarting the worker JAR and
the server JVM. The firewall allows loopback, established connections, Docker DNS and only
`SUBMIT_SERVER_IP:SUBMIT_SERVER_PORT`. The sandbox user (UID/GID 65534) is dropped before
that allow rule, so a debuggee sharing the container network namespace cannot reach the
main server. IPv6 egress is dropped too.

The `submit` Compose service runs the combined worker. The `worker-test`, `worker-debug`
and `worker-submit` services are alternatives selected by profile; the server accepts one
worker connection at a time, so use either the combined worker or one isolated role. The
image build argument `WORKER_ROLE` sets the default `SUBMIT_ROLES` value, so the same
Dockerfile can produce a combined image and role-specific images.

## Optional Features

| Variable | Description | Default |
| ---------- | ------------- | --------- |
| `MODEL_NAME` | Ollama model pulled and served by the AI container | `qwen2.5-coder:3b` |
| `IA_HOST` | Ollama-compatible API endpoint reachable from the server container | `http://server-ai:11434` |
| `IA_MODEL` | Model name sent to the AI API for code review; keep it aligned with `MODEL_NAME` | `qwen2.5-coder:3b` |
| `XIDE_SERVER_ROLE` | Server role: `full`, `site`, `websocket` | `full` |
| `DEV_MODE` | Server development mode: `1` enables it, `0` disables it. Demo data is only seeded when `XIDE_SEED_DEMO_DATA=true` as well | `1` |

### DEV_MODE

`DEV_MODE` is read once at server startup, so changing it requires recreating the
`full-server` container. It defaults to `1` when unset.

| Value | Effect |
| ------- | -------- |
| `1` | Development mode enabled. The demo user (`tester@xide.local` / `test`) is created **only** when `XIDE_SEED_DEMO_DATA=true` as well (`make run-dev-server` sets that flag) |
| `0` | Development mode disabled. No demo user is created, even with `XIDE_SEED_DEMO_DATA=true` |

To run without the demo user, set `DEV_MODE=0` in `.env` and restart the server:

```bash
# .env
DEV_MODE=0
```

```bash
make stop-server && make run-server   # or make run-dev-server
```

The `XIDE_SEED_DEMO_DATA` flag is never enabled by the normal `run-server` stack, so
production installs never create the demo user regardless of `DEV_MODE`.

### Server Roles

The `XIDE_SERVER_ROLE` variable controls which services start in the app container:

- **full** (default): Both HTTP site (Javalin) and WebSocket (Tyrus)
- **site**: Only HTTP site, no WebSocket
- **websocket**: Only WebSocket endpoint, no HTTP site

This allows deploying specialized instances for different purposes.

## Development Overrides

These can be passed as `make` arguments:

| Variable | Command | Default |
| ---------- | --------- | --------- |
| `MVN_ARGS` | Extra Maven arguments | empty |
| `COMPOSE_ARGS` | Extra Docker Compose arguments | empty |
| `CLIENT_ENDPOINT` | WebSocket endpoint for tests | `wss://localhost:8443/ws/socket` |
| `CLIENT_ROUTE` | Route for `run-client` | `/develop/ping` |
| `CLIENT_MESSAGE` | Message for `run-client` | `ping` |
| `CLIENT_DEV_MODE` | Client dev mode for `make run-dev-client`; disables the single-monitor check | `true` |
| `RUN_SERVER_BUILD` | Set to `0` to skip image rebuild | `1` |

### Using Override Variables

```bash
# Skip tests during build
make build-all MVN_ARGS='-DskipTests'

# Remove orphan containers on startup
make run-server COMPOSE_ARGS='--remove-orphans'

# Custom client test parameters
make run-client CLIENT_ROUTE=/develop/ping CLIENT_MESSAGE=hello

# Test against remote server
make remote-test URL=wss://192.168.1.42:8443/ws/socket

# Use smaller Ollama model
make run-model MODEL_NAME=qwen2.5-coder:1.5b

# Skip Docker image rebuild (use existing image)
make run-server RUN_SERVER_BUILD=0
```

## Example `.env`

```bash
# Database (REQUIRED - replace before first run)
DB_NAME=xide
DB_USER=xide
DB_PASSWORD=your_secure_password_here
DB_ROOT_PASSWORD=your_secure_root_password_here

# Network
BIND_ADDRESS=0.0.0.0
HTTPS_PORT=8443
# TLS_HOST=192.168.1.42   # Uncomment to pin a fixed IP

# Classroom
CLASSROOM_PORT_RANGE=8083-8102

# Optional AI
MODEL_NAME=qwen2.5-coder:3b
IA_HOST=http://server-ai:11434
IA_MODEL=qwen2.5-coder:3b
```

## Volume Persistence

| Volume | Content | Survives `down -v` |
| -------- | --------- | ------------------- |
| `mysql_data` | Database files | No - deleted |
| `uploads_data` | User uploads | No - deleted |
| `tls_certs` | TLS certificates | No - deleted |
| `ollama_data` | AI models | No - deleted |
| `submit_workspace` | Submit worker execution workspaces | No - deleted |

To preserve data across restarts, use `make stop-server` (not `down -v`).

### Volume Details

- **mysql_data**: Contains MySQL data directory (`/var/lib/mysql`). Includes all databases, tables, and indexes.
- **uploads_data**: Stores files uploaded through the web UI (classroom materials, user avatars, etc.) at `/opt/xide/uploads`.
- **tls_certs**: Holds the generated TLS certificate (`server.crt`) and private key (`server.key`) at `/etc/nginx/certs`.
- **ollama_data**: Stores downloaded Ollama models at `/root/.ollama`.

### Backup Strategy

For production classroom use, consider backing up volumes:

```bash
# Backup database
docker run --rm -v xide_mysql_data:/data -v $(pwd):/backup alpine tar czf /backup/mysql_backup.tar.gz -C /data .

# Backup uploads
docker run --rm -v xide_uploads_data:/data -v $(pwd):/backup alpine tar czf /backup/uploads_backup.tar.gz -C /data .

# Backup TLS certificates
docker run --rm -v xide_tls_certs:/data -v $(pwd):/backup alpine tar czf /backup/tls_backup.tar.gz -C /data .
```
