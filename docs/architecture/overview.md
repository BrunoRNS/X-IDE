# Architecture Overview

## High-Level Diagram

```mermaid
graph TB
    subgraph Classroom_Network["Classroom Network"]
        StudentA["Student A\n(Browser)"]
        StudentB["Student B\n(Browser)"]
        Instructor["Instructor\n(Browser)"]
        SwingClient["Swing Desktop\nClient"]
    end

    subgraph Docker_Host["Docker Host"]
        Nginx["Nginx Reverse Proxy\nTLS 1.3\nPort 8443"]
        
        subgraph App_Container["App Container"]
            Javalin["Javalin HTTP Server\nThymeleaf Templates\nPort 8081"]
            Tyrus["Tyrus WebSocket Server\nRoute Dispatcher\nPort 8082"]
            Classroom["Classroom Static Files\nPorts 8083-8102"]
        end
        
        MySQL[("MySQL 8.4\nPort 3306")]
        Ollama["Ollama\nPort 11434"]
    end

    StudentA -->|HTTPS/WSS| Nginx
    StudentB -->|HTTPS/WSS| Nginx
    Instructor -->|HTTPS/WSS| Nginx
    SwingClient -->|WSS| Nginx
    
    Nginx -->|/ → HTTP| Javalin
    Nginx -->|/ws/ → WS| Tyrus
    Nginx -->|/classroom/ → HTTP| Classroom
    
    Javalin --> MySQL
    Tyrus --> MySQL
    Tyrus -.->|Optional| Ollama
    
    style Nginx fill:#e1f5fe
    style Javalin fill:#f3e5f5
    style Tyrus fill:#f3e5f5
    style MySQL fill:#fff3e0
    style Ollama fill:#e8f5e9
```

## Component Details

### 1. Nginx Reverse Proxy (Port 8443)

Nginx serves as the single entry point for all external traffic:

- **TLS Termination**: Handles TLS 1.3 connections, offloading encryption from the Java application
- **Certificate Management**: Generates self-signed certificate on first start via entrypoint script
- **Request Routing**:
  - `/` and static assets → Javalin (port 8081)
  - `/ws/` → Tyrus WebSocket (port 8082)

Hosted classroom folders are not proxied by Nginx: each room runs its own embedded
HTTPS static file server on a published port (8083-8102 by default) and reuses the
edge certificate, exported as a PKCS#12 keystore for the JVM.

- **Security Headers**: Adds HSTS, X-Frame-Options, CSP headers
- **WebSocket Upgrade**: Properly handles Connection: Upgrade for WebSocket connections

The Nginx configuration is generated at container startup by `infra/nginx/docker-entrypoint.sh`, which:

1. Detects or uses `TLS_HOST` for certificate SAN
2. Generates RSA 2048-bit certificate with OpenSSL
3. Writes Nginx configuration with correct upstream paths
4. Starts Nginx in foreground

### 2. Javalin HTTP Server (Port 8081)

The Javalin server runs on `127.0.0.1:8081` (internal only) and provides:

- **Template Rendering**: Thymeleaf templates in `server/src/main/resources/templates/`
- **Static Assets**: CSS, JS, images from `server/src/main/resources/public/`
- **REST Endpoints**: JSON APIs for web UI interactions
- **Session Management**: In-memory session store for authenticated users
- **File Upload Handling**: Multipart form processing for classroom materials

Key controllers:

- `HomeController` - Home page, dashboard
- `StudentController` - Student listing, registration
- `ClassroomController` - Classroom folder management, port assignment
- `UploadController` - File upload handling

### Isolated Worker

The `submit` module is a separate container on `submit-network` that runs untrusted
student code. It has no listening port: it connects outbound to the main server at
`wss://full-server:8443/ws/submit`. The first exchange is a ping/pong; the main server
pins the worker source IP for the lifetime of its JVM, so changing the accepted address
requires restarting the server JVM and pointing the worker at the new address.

The worker can run every execution feature or only a subset. `SUBMIT_ROLES` selects them
at startup (`all` by default), so one image serves the combined classroom worker and, when
needed, a container that exposes a single role. `/develop/ping` and `/sandbox/status` are
always available; `/test`, `/submit` and `/debug` are registered only when their role is
enabled.

Every execution is synchronous and goes through one bounded FIFO thread: `/test` compiles
once and runs once, `/submit` compiles once and runs every case of every subtask, and
`/debug` streams Debug Adapter Protocol events while reserving the queue. Standard input
is delivered once followed by EOF, output is returned at the end for `/test` and
`/submit`, and `/debug` streams state/output events until a single terminal event.

`nsjail` gives each run user, mount, PID, IPC, UTS and network namespaces. The execute
profile has an empty network namespace (loopback only) and a read-only host root; only the
per-execution workspace, the compiler artifact directory and `/tmp` are writable. The
debug adapter keeps the container network for the loopback DAP port, and the container
firewall blocks every non-loopback destination for the sandbox user. Resource limits bound
CPU, memory, processes and file size, and the worker caps captured output.

### 3. Tyrus WebSocket Server (Port 8082)

The Tyrus server runs on `127.0.0.1:8082` (internal only) and handles:

- **Connection Lifecycle**: Open, message, close, error events
- **Route-Based Dispatch**: Annotations map routes to handler methods
- **Session Registry**: In-memory map of connected clients by session ID
- **Message Broadcasting**: Push messages to all or specific clients
- **Authentication Integration**: Validates sessions on connect

WebSocket endpoints are defined in `server/src/main/java/org/xide/sockets/endpoints/` using the `@WebSocketEndpoint` and `@WebSocketRoute` annotations from the common module.

### 4. MySQL Database (Port 3306)

MySQL 8.4 runs in a separate container, accessible only within the Compose network:

- **Schema Management**: Tables auto-created on startup via JPA/Hibernate
- **Connection Pool**: HikariCP with 10 connections
- **Character Set**: utf8mb4 with utf8mb4_unicode_ci collation
- **Timezone**: UTC (configured in Compose)

Core tables:

- `users` - Student/instructor accounts
- `problems` - Programming problems
- `restrictions` - Problem constraints
- `problem_times` - Time limits
- `solutions` - Submitted solutions
- `code` - Source code submissions
- `submissions` - Submission records with status

### 5. Ollama (Port 11434, Optional)

Ollama runs in a separate container, published only on localhost:

- **CPU Mode**: No GPU required, runs on any architecture
- **Model Management**: Pulls model on first start (`qwen2.5-coder:3b` by default)
- **API Compatibility**: OpenAI-compatible `/v1/chat/completions` endpoint
- **Resource Usage**: ~2-4 GB RAM depending on model
- **Integration**: Communicates via WebSocket through Tyrus server (not direct HTTP). WebSocket handlers in the server module proxy requests to Ollama's local API endpoint.

Started separately with `make run-model`. Not required for core functionality.

### 6. Swing Desktop Client

Standalone shaded JAR (`client/target/client-all.jar`):

- **Connection**: WSS to `/ws/socket` endpoint
- **Certificate Pinning**: TOFU (Trust On First Use) model
- **Pin Storage**: `~/.xide/trusted-certificates.properties`
- **Automation Support**: `XIDE_TLS_FINGERPRINT` environment variable
- **Message Format**: Uses `SocketMessage` protocol from common module
- **Workspace**: Temporary `My Workspace` with file types limited to languages allowed by the active competition
- **Editor and LSP**: Embeds SIMPLE-IDE; supported language servers are installed and launched locally by its LSP manager, with local syntax support as fallback
- **Editor tab**: `XEditor` composes the SIMPLE-IDE file tree and source editor with the whole-program console and the Test, Debug and Submit controls
- **Program input**: The console input is a free multiline block; Enter inserts a line break, partial input is never submitted, and Test and Debug send the complete text once
- **Remote execution**: `ExecutionController` sends Test and Submit, while `DebugSessionController` owns the remote debug lifecycle; both depend on the `EditorTransport` seam, implemented over the client WebSocket
- **Appearance**: SIMPLE-IDE theme and UI/editor font preferences apply to the exam window and embedded code examples

The editor UI is split by responsibility under `org.xide.editor`: `service/` holds source
snapshots and request payloads, `service/transport/` isolates the WebSocket dependency,
and `ui/` contains the `XEditor` composition root plus the `actions`, `execution`,
`debug`, `debug/remote` and `debug/view` collaborators.

## Module Structure

```sh
xide/
├── common/                 # Shared protocol
│   └── src/main/java/org/xide/
│       ├── protocol/       # SocketMessage, codec
│       └── sockets/        # Annotations, router, scanner
├── client/                 # Swing desktop client
│   └── src/main/java/org/xide/
│       ├── actions/        # UI actions (login)
│       ├── client/         # Main, socket client
│       ├── config/         # Client configuration
│       ├── controller/     # UI controllers
│       ├── editor/         # Exam editor tab (service + ui collaborators)
│       ├── frame/          # Swing frames/holders
│       ├── problem/        # Problem selection and details
│       ├── ui/             # Shared UI components, menu
│       └── utils/          # Client utilities
├── server/                 # Web + WebSocket server
│   └── src/main/java/org/xide/
│       ├── http/           # Javalin controllers, DTOs, services
│       ├── models/         # JPA entities, enums
│       ├── repository/     # MySQL repositories
│       ├── sockets/        # WebSocket controllers, endpoints
│       ├── states/         # Session/application state
│       └── utils/          # Utilities
├── infra/                  # Infrastructure
│   ├── compose.yaml        # Main Compose stack
│   ├── compose.dev.yaml    # Dev overlay (bind mounts)
│   ├── Dockerfile          # Server Docker image
│   ├── Dockerfile.ai       # Ollama Docker image
│   ├── nginx/              # Nginx config, entrypoint
│   └── release/            # Release bundle templates
├── scripts/                # Build/release helpers
│   ├── JavaImportFormatter.java
│   ├── package-client.py
│   ├── package-server.py
│   └── package-release.sh
├── docs/                   # Documentation
└── Makefile                # Command surface
```

### Module Dependencies

```mermaid
graph LR
    Common[common]
    Client[client]
    Server[server]
    
    Client --> Common
    Server --> Common
    
    style Common fill:#e8f5e9
    style Client fill:#e3f2fd
    style Server fill:#fce4ec
```

- **common**: No dependencies. Contains `SocketMessage`, codec, WebSocket annotations, router, scanner.
- **client**: Depends on common. Builds shaded JAR with all dependencies.
- **server**: Depends on common. Builds shaded JAR for Docker image.

## Data Flow

### HTTP Request (Web UI)

```mermaid
sequenceDiagram
    participant Browser
    participant Nginx
    participant Javalin
    participant MySQL
    
    Browser->>Nginx: HTTPS GET /
    Nginx->>Javalin: HTTP GET /
    Javalin->>MySQL: SELECT (if needed)
    MySQL-->>Javalin: Result
    Javalin->>Nginx: HTML Response
    Nginx-->>Browser: HTTPS Response
```

### WebSocket Message

```mermaid
sequenceDiagram
    participant Client
    participant Nginx
    participant Tyrus
    participant Handler
    participant MySQL
    
    Client->>Nginx: WSS Upgrade /ws/socket
    Nginx->>Tyrus: WS Upgrade
    Tyrus-->>Client: Connected
    
    Client->>Nginx: WS Message (SocketMessage)
    Nginx->>Tyrus: WS Message
    Tyrus->>Handler: Route to handler
    Handler->>MySQL: Query (if needed)
    MySQL-->>Handler: Result
    Handler-->>Tyrus: Response
    Tyrus->>Nginx: WS Message
    Nginx-->>Client: WS Message
```

### Classroom File Access

```mermaid
sequenceDiagram
    participant Browser
    participant ClassroomServer as Classroom server (:8083)
    participant Disk
    
    Browser->>ClassroomServer: HTTPS GET /file.pdf
    ClassroomServer->>Disk: read file
    Disk-->>ClassroomServer: file content
    ClassroomServer-->>Browser: file content
```

## Security Boundaries

| Boundary | Protection |
| ---------- | ------------ |
| External → Nginx | TLS 1.3, self-signed certificate |
| Nginx → App | Internal Docker network, no TLS |
| App → MySQL | Internal Docker network, password authentication |
| App → Ollama | Via Tyrus WebSocket (localhost only, no authentication) |
| Client → Server | WSS + TOFU pinning |

### TLS Configuration

Nginx enforces TLS 1.3 only:

```nginx
ssl_protocols TLSv1.3;
ssl_ciphers HIGH:!aNULL:!MD5;
ssl_prefer_server_ciphers on;
```

Certificate details:

- Self-signed RSA 2048-bit
- SAN: TLS_HOST (or auto-detected LAN IP), localhost, 127.0.0.1
- Validity: 365 days
- Regenerated automatically on IP change (when TLS_HOST unset)

### TOFU Pinning (Desktop Client)

The Swing client implements Trust On First Use:

1. First connection: Server certificate fingerprint (SHA-256) displayed to user
2. User verifies fingerprint matches server output
3. Fingerprint stored in `~/.xide/trusted-certificates.properties`
4. Subsequent connections: Certificate must match stored fingerprint
5. Mismatch: Connection refused, user must manually remove pin

For automation, set `XIDE_TLS_FINGERPRINT` to the expected SHA-256 fingerprint.

## Deployment Modes

The `run-*` targets come in normal/dev pairs. Normal reproduces the classroom
setup; dev trades kiosk/bake-in behavior for a faster edit loop.

### Development server (`run-dev-server`)

```bash
make run-dev-server
```

- Same MySQL + Java server + Nginx stack and ports as `run-server`
- Uses `infra/compose.yaml` plus the `infra/compose.dev.yaml` overlay
- Bind-mounts `server/src/main/resources` into the container and sets
  `XIDE_DEV_RESOURCES`, so templates/static assets are read from the working tree
- Thymeleaf cache disabled for those files; changes visible on browser refresh
- Also sets `XIDE_SEED_DEMO_DATA=true`; the demo user is only created when
  `DEV_MODE=1` (default in `.env.example`). Set `DEV_MODE=0` in `.env` to keep the
  seed flag but skip the demo user entirely
- Builds the image with cache
- Java source changes require a rebuild: `make package-server`, then rebuild the
  `full-server` image and restart

### Normal server (`run-server`)

```bash
make run-server
```

- Uses only `infra/compose.yaml`
- Resources are baked into the image; template/static edits need a rebuild
- Builds the image without cache (`RUN_SERVER_BUILD=0` skips the build)
- Persistent TLS certificate in `tls_certs` volume
- Database in `mysql_data` volume
- Uploads in `uploads_data` volume

### Development client (`run-dev-client`)

```bash
make run-dev-client
```

- Packages the client with `-DskipTests`
- Sets `-Dxide.dev.mode=true` (overridable with `CLIENT_DEV_MODE=false`)
- Relaxes kiosk restrictions, including the single-monitor requirement

### Normal client (`run-client`)

```bash
make run-client
```

- Packages the client with tests
- Runs the packaged JAR without dev mode, so kiosk rules such as the
  single-monitor requirement are enforced
- Same connection window, route and message as `run-dev-client`

### Release Bundles (`package-server-bundles`)

```bash
make package-server-bundles
```

Four ZIPs: `full` (server + AI + database), `site` (server only, external DB),
`ai` (Ollama) and `database` (MySQL). Each contains:

- Pre-built Docker images as `.tar` archives (Java 17 JRE + Nginx)
- Compose files without `build:` sections
- Generic launchers (`run.sh`, `run.cmd`, `run.ps1`)
- Works on Linux, macOS, Windows with Docker Desktop

The `full` and `site` bundles share one server image, built once per platform.

## Network Ports

| Port | Service | Protocol | Exposure |
| ------ | --------- | ---------- | ---------- |
| 8443 | Nginx HTTPS/WSS | TCP | Published (LAN) |
| 8081 | Javalin HTTP | TCP | Internal only |
| 8082 | Tyrus WebSocket | TCP | Internal only |
| 3306 | MySQL | TCP | Internal only |
| 11434 | Ollama | TCP | Localhost only |
| 8083-8102 | Classroom files | TCP | Published (LAN) |

## Persistence

| Volume | Purpose | Survives `down -v` |
| -------- | --------- | ------------------- |
| `mysql_data` | Database | No - deleted |
| `uploads_data` | User uploads | No - deleted |
| `tls_certs` | TLS certificates | No - deleted |
| `ollama_data` | AI models | No - deleted |

### Volume Management

```bash
# List volumes
docker volume ls | grep xide

# Inspect volume
docker volume inspect xide_mysql_data

# Backup volume
docker run --rm -v xide_mysql_data:/data -v $(pwd):/backup alpine tar czf /backup/mysql.tar.gz -C /data .

# Restore volume
docker run --rm -v xide_mysql_data:/data -v $(pwd):/backup alpine tar xzf /backup/mysql.tar.gz -C /data
```

## Startup Sequence

```mermaid
sequenceDiagram
    participant Make
    participant Docker
    participant Entrypoint
    participant Nginx
    participant JavaApp
    participant MySQL
    
    Make->>Docker: docker compose up
    Docker->>MySQL: Start container
    Docker->>Entrypoint: Start app container
    Entrypoint->>Entrypoint: Generate TLS cert
    Entrypoint->>Nginx: Start Nginx
    Entrypoint->>JavaApp: Start Javalin + Tyrus
    JavaApp->>MySQL: Wait for health check
    JavaApp->>JavaApp: Create schema if needed
    JavaApp-->>Make: Ready
```

1. `make run-server` validates `.env` and runs `docker compose up`
2. MySQL container starts, runs health check
3. App container starts, runs entrypoint script:
   - Generates/loads TLS certificate
   - Starts Nginx
   - Starts Java application (Javalin + Tyrus)
4. Java application waits for MySQL to be healthy
5. Schema auto-created if missing
6. Server ready to accept connections
