<h1 align="center" style="font-size:48px;">X-IDE</h1>

<p align="center">
  <img src="server/src/main/resources/public/logo.png" alt="X-IDE Logo" width="160">
</p>

<p align="center">
  <strong><em>A classroom IDE platform with web UI, WebSocket API, and desktop client</em></strong>
</p>

<p align="center">
  <a href="https://github.com/BrunoRNS/X-IDE/actions/workflows/ci.yml"><img src="https://github.com/BrunoRNS/X-IDE/actions/workflows/ci.yml/badge.svg" alt="CI"></a>
  <a href="https://github.com/BrunoRNS/X-IDE/actions/workflows/develop-ci.yml"><img src="https://github.com/BrunoRNS/X-IDE/actions/workflows/develop-ci.yml/badge.svg" alt="Develop CI"></a>
  <a href="https://github.com/BrunoRNS/X-IDE/actions/workflows/cd.yml"><img src="https://github.com/BrunoRNS/X-IDE/actions/workflows/cd.yml/badge.svg" alt="CD"></a>
  <a href="https://github.com/BrunoRNS/X-IDE/blob/main/LICENSE"><img src="https://img.shields.io/badge/license-BSD--3--Clause-blue.svg" alt="License"></a>
  <a href="https://www.java.com/"><img src="https://img.shields.io/badge/java-17+-orange.svg" alt="Java 17+"></a>
  <a href="https://maven.apache.org/"><img src="https://img.shields.io/badge/maven-3.9+-red.svg" alt="Maven 3.9+"></a>
  <a href="https://docker.com/"><img src="https://img.shields.io/badge/docker-20.10+-blue.svg" alt="Docker 20.10+"></a>
</p>

---

## Overview

X-IDE is a **Java 17 Maven multi-module platform** designed for classroom programming environments. It provides:

- **Web Interface** — Javalin + Thymeleaf served over HTTPS
- **Real-time API** — Tyrus WebSocket server for live collaboration
- **Desktop Client** — Standalone Swing JAR with certificate pinning (TOFU)
- **Database** — MySQL 8.4 with auto-migration
- **AI Ready** — Optional Ollama integration for model-backed features
- **Single-Stack Deploy** — Docker Compose with Nginx TLS termination

All components run in one reproducible Docker/Podman Compose stack.

## Quick Start

```bash
# 1. Clone and enter
git clone https://github.com/BrunoRNS/X-IDE.git && cd X-IDE

# 2. Configure (creates .env from template)
make configure

# 3. Edit .env — REPLACE the example passwords
# DB_PASSWORD=your_password
# DB_ROOT_PASSWORD=your_root_password

# 4. Start the stack
make run-server
```

Open `https://localhost:8443/` (or `https://<LAN-IP>:8443/` from another device).  
The certificate is self-signed — verify the SHA-256 fingerprint printed at startup before accepting.

### Run the desktop client in Docker (Linux/X11)

Build the image from the repository root:

```bash
docker build -f infra/client/Dockerfile -t xide-client .
```

Allow the container to connect to your X11 session, then start the client. Replace
the sample address with the address of your X-IDE server:

```bash
xhost +SI:localuser:root
docker run --rm \
  -e DISPLAY \
  -v /tmp/.X11-unix:/tmp/.X11-unix \
  -v xide-client-data:/root/.xide \
  xide-client --endpoint wss://192.168.1.10:8443/ws/socket
xhost -SI:localuser:root
```

The CD workflow publishes the client as `ghcr.io/brunorns/xide-client` and
`<DOCKERHUB_USERNAME>/xide-client`. Docker Hub publishing requires the
`DOCKERHUB_USERNAME` and `DOCKERHUB_TOKEN` repository secrets.

## Architecture

X-IDE is organized as a Maven multi-module system with three code modules and an isolated execution worker:

- **`common/`** — shared contracts used by both sides of the platform: `SocketMessage` (route + JSON payload), the message codec, and the WebSocket annotation/router/scanner infrastructure (`@WebSocketController`, `@WebSocketRoute`, etc.).
- **`server/`** — the main application. It serves the web UI (Javalin + Thymeleaf), hosts the WebSocket API (Tyrus), manages persistence (MySQL/JPA repositories), and coordinates classroom features such as uploads, rooms, and student/problem management.
- **`client/`** — a Swing desktop client packaged as a shaded JAR. It connects to the server over WSS, pins the server certificate on first use (TOFU), and provides the exam/editor experience (workspace, editor/LSP integration, test/debug/submit actions).
- **`submit/` (worker)** — a separate execution component that runs untrusted student code. It has no public port; it connects outbound to the main server, receives execution requests, and runs them inside `nsjail` with resource limits.

### Runtime components and data flow

| Component | Responsibility | Port / exposure |
| ----------- | -------------- | --------------- |
| Nginx reverse proxy | TLS 1.3 termination, certificate generation, routes `/` to web and `/ws/` to WebSocket | `8443` published |
| Javalin web server | HTML pages, REST endpoints, static assets, session-backed web flows | `8081` internal |
| Tyrus WebSocket server | Real-time route dispatch for client/server messages (`SocketMessage`) | `8082` internal |
| MySQL 8.4 | Persistent storage for users, problems, submissions, code, and classroom data | `3306` internal |
| Classroom file server | Serves hosted classroom folders on dedicated ports (reuses the edge certificate; separate from Nginx proxy) | `8083-8102` published |
| Ollama (optional) | Local model API used by server-side AI features | `11434` localhost only |
| Submit worker | Isolated compile/run/debug worker for `/test`, `/submit`, `/debug` requests | no inbound port |

**Main flows:**

1. **Browser/Desktop client → Nginx (`8443`)**: external HTTPS/WSS traffic enters through Nginx.
2. **Nginx → Javalin (`/`)**: web page and REST requests are forwarded to the HTTP server.
3. **Nginx → Tyrus (`/ws/`)**: WebSocket connections are upgraded and routed to the WS server.
4. **Server → MySQL**: web and socket handlers read/write application data through repositories.
5. **Server → Submit worker (`wss://full-server:8443/ws/submit`)**: when a student tests/submits/debugs code, the server authenticates the user and forwards the execution payload to the worker over an outbound worker connection. The worker executes the job in `nsjail` and returns output/events.
6. **Server → Ollama (optional)**: AI-backed features call the local Ollama API when enabled.

This split keeps the public entrypoint simple (one HTTPS port), keeps stateful services on private networks, and isolates untrusted code execution from the main server process.

## Project Structure

```txt
xide/
├── common/          # Shared protocol (SocketMessage, codec, router)
├── client/          # Swing desktop client (shaded JAR)
├── server/          # Web + WebSocket server (Javalin, Tyrus, MySQL)
├── infra/           # Docker, Compose, Nginx, release templates
├── scripts/         # Build helpers, release packaging
├── docs/            # Documentation
└── Makefile         # Command surface (build, test, run, package)
```

## Key Commands

| Category | Commands |
| ---------- | ---------- |
| **Build** | `build-all`, `package-server`, `package-client`, `package-server-bundles` |
| **Test** | `test-all`, `test-common`, `test-client`, `test-server`, `test-submit`, `test-integration`, `verify-worker`, `verify-test`, `verify-submit`, `verify-debug`, `submit-verify` |
| **Stack** | `run-server`, `run-dev-server`, `run-submit`, `run-worker`, `stop-server`, `server-logs`, `submit-logs`, `worker-logs`, `stack-status`, `submit-status`, `worker-status` |
| **Client** | `run-client`, `communication-test`, `remote-test URL=...` |
| **AI** | `run-model` (Ollama, default `qwen2.5-coder:3b`) |
| **Style** | `format` (rewrite), `lint` (validate), `imports-check` |

Run `make help` for the full command list with descriptions.

## Configuration

`make configure` creates `.env` from `.env.example`. Required variables:

| Variable | Description | Default |
| ---------- | ------------- | --------- |
| `DB_PASSWORD` | Application database password | **required** |
| `DB_ROOT_PASSWORD` | MySQL root password | **required** |
| `BIND_ADDRESS` | Interface for HTTPS port | `0.0.0.0` |
| `HTTPS_PORT` | Published HTTPS/WSS port | `8443` |
| `TLS_HOST` | Fixed certificate host (unset = auto-detect LAN IP) | auto |
| `CLASSROOM_PORT_RANGE` | Plain HTTP ports for hosted folders | `8083-8102` |

## Development Workflow

```bash
# Normal stack: resources baked into the image (rebuild for any edit)
make run-server

# Dev stack: same services/ports, resources bind-mounted with hot reload
make run-dev-server

# Edit server/src/main/resources/templates/*.html or public/*
# Changes appear on browser refresh (no rebuild)

# Rebuild Java changes
make package-server
docker compose --env-file .env -f infra/compose.yaml -f infra/compose.dev.yaml build full-server

# Client: normal (kiosk) vs. dev (kiosk restrictions relaxed, tests skipped)
make run-client
make run-dev-client
```

`run-dev-server` and `run-dev-client` are the development counterparts of
`run-server` and `run-client`; the former pair keeps the student/kiosk behavior,
the latter pair speeds up the local edit loop.

## Submit Worker

Untrusted code runs in a separate `submit` container with no published ports. It connects
outbound to `wss://full-server:8443/ws/submit`, pins the server certificate, and executes
each request in `nsjail`. Start it after the main stack:

```bash
make run-submit                    # combined worker (all roles)
make run-worker WORKER_ROLE=test   # one isolated role: test, debug or submit
make submit-logs                   # follow combined worker logs
make worker-logs WORKER_ROLE=debug # follow one isolated worker
make submit-status                 # combined worker + toolchain check
make test-submit                   # run the worker unit tests
make verify-worker                 # core login and status checks
make verify-test                   # /test checks
make verify-submit                 # /submit checks
make verify-debug                  # /debug checks
make submit-verify                 # every verification check
```

`SUBMIT_ROLES` controls which execution routes the worker registers; the default `all`
serves `/test`, `/submit` and `/debug` together.

Only the server authenticates students; it forwards execution payloads to the worker, which
never receives credentials. The worker accepts a single main-server address and requires
`SUBMIT_WORKER_TOKEN`. To move it, change **both** `SUBMIT_SERVER_URL` and
`SUBMIT_SERVER_IP`, then restart the worker JAR and the server JVM. The full release bundle
includes the worker; `xide-server-submit-vX.Y.Z.zip` deploys it standalone against a remote
server. See [Configuration](docs/reference/configuration.md),
[Submit Worker](docs/submit/README.md) and
[WebSocket Protocol](docs/reference/websocket-protocol.md) for details.

## Security Model

- **TLS 1.3** terminated by Nginx (self-signed certificate, auto-generated)
- **TOFU pinning** in desktop client (`~/.xide/trusted-certificates.properties`)
- **Database** isolated in private Compose network
- **Ollama** bound to localhost only

> **Limitations**: Passwords stored as plain text. No rate limiting, auditing, or database TLS. Designed for trusted classroom LANs only. Do not expose port 8443 to the internet.

## Documentation

| Guide | Description |
| ------- | ------------- |
| [Getting Started](docs/getting-started/index.md) | Step-by-step setup |
| [Architecture](docs/architecture/overview.md) | System design and data flow |
| [Configuration](docs/reference/configuration.md) | All environment variables |
| [Commands](docs/reference/commands.md) | Complete Makefile reference |
| [WebSocket Protocol](docs/reference/websocket-protocol.md) | SocketMessage format and routes |
| [Security](docs/guides/security.md) | TLS, authentication, limitations |
| [Code of Conduct](docs/code_of_conduct.md) | Our Standards and Our Pledge |
| [Development Guideline](docs/development.md) | How to contribute, Project Patterns |

## Releases

Pre-built bundles for offline deployment:

```bash
# Native client executables (all platforms via jpackage)
make package-client

# Server ZIP bundles (Java 17 Docker images, multi-arch archives)
make package-server-bundles
```

A tagged release publishes, for `vX.Y.Z`:

| Asset | Contents |
| ------- | ---------- |
| `xide-client-<platform>-vX.Y.Z.zip` | 8 native client executables (jpackage) |
| `xide-client-all-vX.Y.Z.jar` | standalone fat client JAR |
| `xide-server-full-vX.Y.Z.zip` | Java server + Ollama + MySQL + submit worker |
| `xide-server-site-vX.Y.Z.zip` | Java HTTP site (database external) |
| `xide-server-ai-vX.Y.Z.zip` | Ollama API |
| `xide-server-database-vX.Y.Z.zip` | standalone MySQL 8.4 |
| `xide-server-submit-vX.Y.Z.zip` | standalone submit worker (connects to a remote server) |

Every server ZIP includes `run.sh`, `run.cmd`, `run.ps1`, `compose.yaml`, `.env.example`
and a README. No standalone server JAR is published — the server runs inside Docker
on a standard Java 17 runtime (JRE + Nginx).

GitHub Actions builds on every push:

- **CI** — Lint, test and bundle checks on feature branches
- **Develop CI** — Full matrix on `develop` branch
- **CD** — Docker Hub publish + GitHub Release on tags

## License

**BSD 3-Clause** — see [LICENSE](LICENSE) for details.
