# Makefile Commands

Run commands from the project root using `make <command>`. Running `make` without
a command displays the help (`help`).

## Windows

The Makefile supports both `cmd.exe`/PowerShell and Git Bash/MSYS2. GNU make on
Windows uses `cmd.exe` by default unless `SHELL` points to a POSIX shell, so the
recipes select `mvnw.cmd` or `./mvnw` and the matching shell syntax
automatically. The LAN IP is detected with `Find-NetRoute` on `cmd.exe` and with
`ip`/`hostname -I` (falling back to PowerShell) on POSIX shells.

`make communication-test` runs the Bash script and therefore needs `bash`
(Git Bash/MSYS2). On a native Windows shell, use
`make communication-test-windows` instead.

## Web interface

After `make run-server`, open the site over HTTPS:

- From the server machine: `https://localhost:8443/`
- From another device on the LAN: `https://<LAN-IP>:8443/` (the LAN IP is printed by
  `make run-server`; `hostname -I` also shows it)
- Pages: `/` (home) and `/students` (registered students)
- WebSocket: `wss://<LAN-IP>:8443/ws/socket`

The certificate is self-signed. Confirm the SHA-256 fingerprint printed by
`make server-logs`, then accept the browser warning (Advanced → Proceed) or import the
certificate into the device trust store. Keep `BIND_ADDRESS=0.0.0.0` for LAN access and
allow port 8443 in the host/router firewall; do not forward it from the internet.

## Build and package

| Command | Description |
| --- | --- |
| `make all` | Alias for `make build-all`. |
| `make build-common` | Compiles the shared `common` module. |
| `make build-client` | Compiles `client` and its required modules. |
| `make build-server` | Compiles `server` and its required modules. |
| `make build-integration` | Compiles the client tests and dependencies without running them. |
| `make build-all` | Compiles all project modules. |
| `make build-submit` | Compiles the `submit` worker and its dependencies. |
| `make package-server` | Packages the server and required modules into the JAR used by the Docker image. |
| `make package-submit` | Packages `submit-all.jar` and the `lib/simpleide-*.jar` dependency for the worker image. |
| `make package-all` | Runs the Maven `package` phase for all modules. |

## Tests

| Command | Description |
| --- | --- |
| `make test-common` | Runs the tests for `common`. |
| `make test-client` | Runs the tests for `client` and its dependencies. |
| `make test-server` | Runs the tests for `server` and its dependencies. |
| `make test-submit` | Runs the worker tests. |
| `make verify-worker` | Checks login and the core worker status route. |
| `make verify-test` | Verifies all ten languages, compile errors, timeouts, CPU timing, and sandbox limits. |
| `make verify-submit` | Verifies all ten languages, subtask aggregation, and O(n)/O(n^2) cases. |
| `make verify-debug` | Verifies breakpoints, errors, and timeout for Java, Go, JavaScript, and Python. |
| `make submit-verify` | Runs every worker verification script against a running stack. |
| `make test-integration` | Runs socket integration tests; the socket service must be available. |
| `make test-all` | Runs the tests for all modules. |

### Waiting in tests

Do not use `Thread.sleep` to wait for asynchronous work (a WebSocket reply, a container
becoming healthy, a connection opening). Use Awaitility so the test continues as soon as
the condition is true and fails with a clear timeout instead:

```java
import static org.awaitility.Awaitility.await;

await().atMost(10, TimeUnit.SECONDS)
    .pollInterval(200, TimeUnit.MILLISECONDS)
    .ignoreExceptions() // connection refused, socket not open yet, ...
    .untilAsserted(() -> {
        SocketMessage response = client.receive("/develop/pong", 1, TimeUnit.SECONDS);
        assertEquals(SocketMessage.textResponse("/develop/pong", SocketMessage.PONG), response);
    });
```

`untilAsserted` retries while the JUnit assertion fails. Exceptions thrown by the polled
call are retried only when `ignoreExceptions()` is present; Awaitility fails fast on them
by default. For a wait that must return a value, use `until(supplier, predicate)`:

```java
WebSocketClient client = await().atMost(60, TimeUnit.SECONDS)
    .pollInterval(1, TimeUnit.SECONDS)
    .ignoreExceptions()
    .until(() -> WebSocketClient.getInstance(uri), connected -> connected != null);
```

Awaitility's version is managed in the root `pom.xml`; declare it with
`<scope>test</scope>` in each module that uses it.

## Server and communication

| Command | Description |
| --- | --- |
| `make configure` | Creates `.env` from `.env.example` if `.env` does not exist; it does not overwrite an existing file. |
| `make run-server` | Normal run: configures the environment, builds the `full-server` image without cache (resources baked in) and starts the Compose stack in the foreground (Ctrl+C stops it). Template/static edits require a rebuild; use `make run-dev-server` for hot reload. The web UI is available at `https://<server-ip>:8443/`. |
| `make run-dev-server` | Dev run: same MySQL/Nginx/ports stack, but adds `infra/compose.dev.yaml`, builds the image with cache and bind-mounts `server/src/main/resources` with `XIDE_DEV_RESOURCES` and the Thymeleaf cache disabled, so template and static-file edits appear on browser refresh. It also sets `XIDE_SEED_DEMO_DATA=true`. Java changes still require `make package-server` plus an image rebuild. |
| `make run-model` | Starts Ollama in CPU mode and downloads `qwen2.5-coder:3b` (about 2 GB on first run). Its API is available at `http://localhost:11434`. X-IDE integration is via WebSocket through Tyrus. |
| `make stop-server` | Stops and removes the Compose stack services. |
| `make server-logs` | Follows the Compose services' logs. |
| `make stack-status` | Shows the status of the Compose services. |
| `make run-submit` | Packages the worker, builds the combined `submit` image (`SUBMIT_ROLES=all`) and starts it. It connects outbound only and is not published on any port. |
| `make run-worker WORKER_ROLE=test` | Starts one isolated worker role (`test`, `debug` or `submit`) instead of the combined worker. The server accepts one worker connection at a time. |
| `make submit-logs` | Follows the combined `submit` container logs. |
| `make submit-status` | Shows the combined `submit` container and runs `--check-toolchains` inside it. |
| `make worker-logs WORKER_ROLE=test` | Follows the isolated worker logs. |
| `make worker-status WORKER_ROLE=test` | Shows the isolated worker container and runs its toolchain check. |
| `make run-client` | Normal client: packages the client (tests run), opens a window to enter the server IP, then sends a message to the route. Defaults to `ping` at `/develop/ping`. The packaged JAR runs with kiosk rules, so the single-monitor requirement is enforced. |
| `make run-dev-client` | Dev client: same window/route/message as `run-client`, but packages with `-DskipTests` and enables development mode (`CLIENT_DEV_MODE=true`), relaxing kiosk restrictions such as the single-monitor requirement. Set `CLIENT_DEV_MODE=false` to test kiosk behavior. |
| `make communication-test` | Packages the client and runs the communication test using the Bash script. |
| `make communication-test-windows` | Runs the same test using the PowerShell script. |
| `make remote-test URL=<address>` | Packages the client and sends a message to the specified WebSocket address. `URL` is required. |
| `make run-clients` | Not implemented yet; exits with an error. |

### Normal vs. dev commands

Each run command has a dev counterpart. They use the same ports, protocol and
credentials; only the build and reload behavior changes.

| Normal | Dev counterpart | What changes |
| --- | --- | --- |
| `make run-server` | `make run-dev-server` | Normal bakes `server/src/main/resources` into the image and rebuilds without cache; dev builds with cache and bind-mounts that directory, disabling the Thymeleaf cache so HTML/CSS edits show on refresh. Both start MySQL + Java server + Nginx; dev also seeds demo data. Java edits still need a rebuild. |
| `make run-client` | `make run-dev-client` | Normal packages with tests and runs the JAR in kiosk mode (single-monitor rule enforced); dev packages with `-DskipTests` and passes `-Dxide.dev.mode=true`, relaxing kiosk restrictions. Both open the same connection window and send the same route/message. |

Use the normal command to reproduce what students see; use the dev command while
editing templates/static assets or working on a multi-monitor workstation.

## Other commands

| Command | Description |
| --- | --- |
| `make help` | Displays command help. |
| `make exit` or `make quit` | Prints `bye`. |
| `make version V=v1.2.3` | Sets the release version in `VERSION`, every `pom.xml`, and the client's `--version` output. Also accepts `make version v1.2.3` or `make version VERSION=1.2.3`. Without an argument it uses the highest local `vX.Y.Z` tag. `@since` tags are not changed. |
| `make version-check` | Verifies that `VERSION`, the POMs and the client constant agree. |

## Options

Pass options on the same command line:

```sh
make build-all MVN_ARGS='-DskipTests'
make run-server COMPOSE_ARGS='--remove-orphans'
make run-client CLIENT_ROUTE=/develop/ping CLIENT_MESSAGE=ping
make run-dev-client CLIENT_DEV_MODE=false
make remote-test URL=wss://host:8443/ws/socket
make run-model MODEL_NAME=qwen2.5-coder:3b
```

| Variable | Usage | Default |
| --- | --- | --- |
| `MVN_ARGS` | Additional arguments passed to Maven. | empty |
| `COMPOSE_ARGS` | Additional arguments passed to Docker Compose by stack commands. | empty |
| `CLIENT_ENDPOINT` | WebSocket endpoint used by communication tests. | `wss://localhost:8443/ws/socket` |
| `CLIENT_ROUTE` | Route sent by the client. | `/develop/ping` |
| `CLIENT_MESSAGE` | Message sent by the client. | `ping` |
| `CLIENT_DEV_MODE` | Enables client development mode on `run-dev-client`; disables the single-monitor requirement. Set to `false` to test the kiosk behavior. `run-client` always runs in normal mode. | `true` |
| `MODEL_NAME` | Ollama model pulled by `run-model`; use `qwen2.5-coder:1.5b` for faster inference with less memory. | `qwen2.5-coder:3b` |
| `URL` | WebSocket destination for `remote-test`. | required for this command |

When running the client JAR directly, omit `--endpoint` to enter the server IP in the
window. To connect without the window, pass the endpoint using `--endpoint`; the route
is the first positional argument:

```sh
java -jar client/target/client-all.jar \
  --endpoint wss://localhost:8443/ws/socket /develop/ping --message ping
```

`TLS_HOST` is auto-detected: when the shell and `.env` do not define it, `make run-server`
uses the source IP of the machine's default route and generates the certificate for it.
The server prints the student URL and the certificate fingerprint on startup. Set
`TLS_HOST` in `.env` only to pin a fixed address, and set `BIND_ADDRESS` to that
interface's IP or `0.0.0.0` so the published port 8443 accepts LAN connections. The
generated certificate covers that address as well as `localhost` and `127.0.0.1`, so
students connect to `wss://<server-ip>:8443/ws/socket`. With auto-detection, a changed LAN
IP regenerates the persistent certificate automatically; if `TLS_HOST` is set explicitly,
changing it requires replacing only the persistent
`tls_certs` volume. Verify the new fingerprint either way; do not remove the database volumes. The MySQL service
is private to the Compose network; Ollama is published only on localhost. On first
connection, TOFU stores the server certificate pin in
`~/.xide/trusted-certificates.properties`; for non-interactive clients, configure
`XIDE_TLS_FINGERPRINT` with the fingerprint obtained from the server through a trusted
channel.

### TLS certificate pin mismatch

If `make run-dev-client` or `make run-client` reports
`Could not connect to the server: SSL handshake has failed`, the underlying error is
usually `The pinned certificate for <host>:<port> changed`. The desktop client pins the
first certificate it sees per `host:port`, so the connection is refused when that
endpoint starts presenting a different certificate. This happens when the auto-detected
LAN IP changes, when the `tls_certs` volume is removed or recreated (`docker compose
down -v`, `docker volume rm`, another Compose project publishing 8443), or when the
certificate is regenerated by hand. Running `make run-server` or `make run-dev-server`
again does not trigger it while the same certificate remains in the persistent
`tls_certs` volume.

To recover:

1. Read the new fingerprint printed by the server at startup, or fetch it with
   `openssl s_client -connect <host>:8443 </dev/null 2>/dev/null | openssl x509 -noout -fingerprint -sha256`.
2. Remove only the affected `host:port` entry from
   `~/.xide/trusted-certificates.properties` (or delete the file to re-pin every host).
3. Reconnect so the client stores the new pin. `XIDE_TLS_FINGERPRINT` does not override
   an existing pin; it only applies when that endpoint has no stored pin yet.

The Ogro runner avoids this by using a disposable home for its certificate pins, so
manual `run-ogro-test` runs never collide with pins from earlier runs.

Do not forward port 8443 from the internet router. Put student devices on a guest VLAN
or use router/host firewall rules to allow only the class network. Docker-published
ports may bypass UFW rules, so verify filtering at the router or Docker firewall layer.
The application still needs authentication and authorization before untrusted students
can safely access its routes; WSS alone only encrypts transport.
