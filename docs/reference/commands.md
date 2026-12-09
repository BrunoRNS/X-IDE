# Command Reference

Complete reference for all Makefile commands.

## Command Categories

### Build Commands

| Command | Description |
| --------- | ------------- |
| `make all` | Alias for `make build-all` |
| `make build-common` | Compiles the shared `common` module |
| `make build-client` | Compiles `client` and its required modules |
| `make build-server` | Compiles `server` and its required modules |
| `make build-integration` | Compiles the client tests and dependencies without running them |
| `make build-all` | Compiles all project modules |
| `make package-server` | Packages the server JAR used by the Docker image |
| `make package-submit` | Packages the submit worker JAR and the SIMPLE-IDE library |
| `make package-all` | Runs the Maven `package` phase for all modules |
| `make package-client` | Packages the fat client JAR and builds native bundles using jpackage |
| `make jpackage` | Alias for the client bundle step (requires `package-client`) |
| `make package-server-bundles` | Builds the six multi-arch Docker release ZIPs (full, site, server, ai, database and the standalone submit worker) |

### Test Commands

| Command | Description |
| --------- | ------------- |
| `make test-common` | Runs the tests for `common` module |
| `make test-client` | Runs the tests for `client` and its dependencies |
| `make test-server` | Runs the tests for `server` and its dependencies |
| `make test-submit` | Runs the worker tests |
| `make verify-worker` | Checks login and the core worker status route |
| `make verify-test` | Verifies all ten `/test` languages, errors, timeouts and user-CPU timing |
| `make verify-submit` | Verifies all ten `/submit` languages and subtask aggregation |
| `make verify-debug` | Verifies breakpoints and timeout for Java, Go, JavaScript and Python |
| `make submit-verify` | Runs every worker verification script |
| `make test-integration` | Runs socket integration tests; the socket service must be available |
| `make test-all` | Runs the tests for all modules |

### Stack Commands

| Command | Description |
| --------- | ------------- |
| `make configure` | Creates `.env` from `.env.example` if `.env` does not exist; does not overwrite existing file |
| `make run-server` | Normal run: configures environment, builds the `full-server` image without cache (resources baked in), starts Compose stack in foreground (Ctrl+C stops it). Template/static edits require a rebuild. Web UI at `https://<server-ip>:8443/` |
| `make run-dev-server` | Dev run: same MySQL/Nginx/ports stack plus `infra/compose.dev.yaml` and the submit worker; builds with cache and bind-mounts `server/src/main/resources` with `XIDE_DEV_RESOURCES` and Thymeleaf cache disabled for hot reload. Also sets `XIDE_SEED_DEMO_DATA=true` and generates `SUBMIT_WORKER_TOKEN` in `.env` when it is missing or still the example placeholder, so server and worker always share one. Java changes still need a rebuild |
| `make run-model` | Starts Ollama in CPU mode and downloads `qwen2.5-coder:3b` (about 2 GB on first run). API at `http://localhost:11434`. Integration with X-IDE is via WebSocket through Tyrus server. |
| `make stop-server` | Stops and removes the Compose stack services |
| `make server-logs` | Follows the Compose services' logs |
| `make stack-status` | Shows the status of the Compose services |
| `make run-submit` | Packages and starts the combined outbound-only worker (`SUBMIT_ROLES=all`) |
| `make run-worker WORKER_ROLE=test` | Starts one isolated worker role (`test`, `debug` or `submit`) |
| `make submit-logs` | Follows the combined worker logs |
| `make submit-status` | Shows the combined worker container and runs its toolchain check |
| `make worker-logs WORKER_ROLE=test` | Follows one isolated worker's logs |
| `make worker-status WORKER_ROLE=test` | Shows one isolated worker and runs its toolchain check |

### Client Commands

| Command | Description |
| --------- | ------------- |
| `make run-client` | Normal client: packages the client (tests run), opens a window to enter the server IP, then sends a message to the route. Defaults to `ping` at `/develop/ping`. Runs in kiosk mode (single-monitor requirement enforced) |
| `make run-dev-client` | Dev client: packages with `-DskipTests` and enables development mode (`-Dxide.dev.mode=$CLIENT_DEV_MODE`), relaxing kiosk restrictions such as the single-monitor requirement. Same window, route and message as `run-client` |
| `make communication-test` | Packages the client and runs the communication test using the Bash script |
| `make communication-test-windows` | Runs the same test using the PowerShell script |
| `make remote-test URL=<address>` | Packages the client and sends a message to the specified WebSocket address. `URL` is required |
| `make run-clients` | Not implemented yet; exits with an error |

### Normal vs. dev commands

`run-dev-server` and `run-dev-client` are development variants of `run-server` and
`run-client`. They use the same ports, routes and credentials; only the build and
reload behavior differs.

| Normal | Dev counterpart | Difference |
| --- | --- | --- |
| `make run-server` | `make run-dev-server` | Normal rebuilds the image without cache and bakes `server/src/main/resources` into it, so template/static edits need a rebuild. Dev builds with cache and bind-mounts that directory with `XIDE_DEV_RESOURCES` and the Thymeleaf cache disabled, so HTML/CSS edits appear on refresh (dev also sets `XIDE_SEED_DEMO_DATA=true`). Java edits still need `make package-server` and an image rebuild in both. |
| `make run-client` | `make run-dev-client` | Normal packages with tests and runs the JAR in kiosk mode (single-monitor rule enforced). Dev packages with `-DskipTests` and sets `-Dxide.dev.mode=true` (`CLIENT_DEV_MODE`), relaxing kiosk restrictions. |

Use the normal commands to reproduce the student/classroom behavior; use the dev
commands while developing.

### Code Style Commands

| Command | Description |
| --------- | ------------- |
| `make format` | Normalizes every text file to LF, rewrites Java sources and sorts imports |
| `make lint` | Fails on CR line endings, bad formatting or out-of-order imports |
| `make line-endings-check` | Fails if any text file contains CR |
| `make line-endings-apply` | Rewrites text files with LF line endings |
| `make imports-check` | Checks import order only |
| `make imports-apply` | Rewrites import order only |

### Utility Commands

| Command | Description |
| --------- | ------------- |
| `make help` | Displays command help |
| `make exit` / `make quit` | Prints `bye` |

### Versioning Commands

The version lives in the root `VERSION` file. `make version` updates that file, all five `pom.xml` files, and the constant printed by `java -jar client/target/client-all.jar --version`. The SIMPLE-IDE dependency is a separate version property in the root POM and is not changed by `make version`. Javadoc `@since` tags are documentation history and are never changed. Jar filenames are version-independent (`client-all.jar` via the shade plugin's `outputFile`, and `server.jar` via `<finalName>`).

| Command | Description |
| --------- | ------------- |
| `make version V=v1.2.3` | Sets the version from the `V` variable |
| `make version v1.2.3` | Same, using the version as a make goal |
| `make version VERSION=1.2.3` | Same, using the `VERSION` variable |
| `make version` | Uses the highest local `vX.Y.Z` tag; fails if none exists |
| `make version-check` | Fails if `VERSION`, the POMs and the client constant disagree |

## Options

Pass options on the same command line:

```bash
make build-all MVN_ARGS='-DskipTests'
make run-server COMPOSE_ARGS='--remove-orphans'
make run-client CLIENT_ROUTE=/develop/ping CLIENT_MESSAGE=ping
make run-dev-client CLIENT_DEV_MODE=false
make remote-test URL=wss://host:8443/ws/socket
make run-model MODEL_NAME=qwen2.5-coder:1.5b
```

### Variable Reference

| Variable | Usage | Default |
| ---------- | ------- | --------- |
| `MVN_ARGS` | Additional arguments passed to Maven | empty |
| `COMPOSE_ARGS` | Additional arguments passed to Docker Compose by stack commands | empty |
| `CLIENT_ENDPOINT` | WebSocket endpoint used by communication tests | `wss://localhost:8443/ws/socket` |
| `CLIENT_ROUTE` | Route sent by the client | `/develop/ping` |
| `CLIENT_MESSAGE` | Message sent by the client | `ping` |
| `CLIENT_DEV_MODE` | Enables client development mode on `run-dev-client`; disables the single-monitor requirement. Set to `false` to test the kiosk behavior. `run-client` always runs in normal mode | `true` |
| `MODEL_NAME` | Ollama model pulled by `run-model`; use `qwen2.5-coder:1.5b` for faster inference with less memory | `qwen2.5-coder:3b` |
| `URL` | WebSocket destination for `remote-test` | required for this command |
| `RUN_SERVER_BUILD` | Set to `0` to skip Docker image rebuild | `1` |

## Direct JAR Execution

When running the client JAR directly, omit `--endpoint` to enter the server IP in the window. To connect without the window, pass the endpoint using `--endpoint`; the route is the first positional argument:

```bash
java -jar client/target/client-all.jar \
  --endpoint wss://localhost:8443/ws/socket /develop/ping --message ping
```

## TLS_HOST Auto-Detection

When the shell and `.env` do not define `TLS_HOST`, `make run-server` uses the source IP of the machine's default route and generates the certificate for it. The server prints the student URL and the certificate fingerprint on startup.

Set `TLS_HOST` in `.env` only to pin a fixed address, and set `BIND_ADDRESS` to that interface's IP or `0.0.0.0` so the published port 8443 accepts LAN connections. The generated certificate covers that address as well as `localhost` and `127.0.0.1`, so students connect to `wss://<server-ip>:8443/ws/socket`.

With auto-detection, a changed LAN IP regenerates the persistent certificate automatically. If `TLS_HOST` is set explicitly, changing it requires replacing only the persistent `tls_certs` volume.

Verify the new fingerprint either way. Do not remove the database volumes.

The MySQL service is private to the Compose network. Ollama is published only on localhost.

On first connection, TOFU stores the server certificate pin in `~/.xide/trusted-certificates.properties`. For non-interactive clients, configure `XIDE_TLS_FINGERPRINT` with the fingerprint obtained from the server through a trusted channel. The variable does not override an existing pin; it only applies when the endpoint has no stored pin yet.

## TLS Certificate Pin Mismatch

`make run-client` and `make run-dev-client` report `Could not connect to the server: SSL handshake has failed` when the certificate on a pinned `host:port` changes. The full cause is usually `The pinned certificate for <host>:<port> changed`. The client pins the first certificate it sees per endpoint and refuses a different one.

Repeated `make run-server` / `make run-dev-server` runs keep working while the certificate stays in the persistent `tls_certs` volume. The mismatch appears when that certificate is regenerated: the auto-detected LAN IP changed, the `tls_certs` volume was removed or recreated, or another Compose project published the same port with a different certificate.

To recover, verify the new fingerprint printed by the server (or with `openssl s_client -connect <host>:8443`), remove only the affected `host:port` entry from `~/.xide/trusted-certificates.properties`, and reconnect so the client pins the new certificate. The Ogro runner isolates its pins automatically and is not affected.

## Security Notice

Do not forward port 8443 from the internet router. Put student devices on a guest VLAN or use router/host firewall rules to allow only the class network. Docker-published ports may bypass UFW rules, so verify filtering at the router or Docker firewall layer.

The application still needs authentication and authorization before untrusted students can safely access its routes. WSS alone only encrypts transport.
