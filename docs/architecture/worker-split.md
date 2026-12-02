# Worker Branch Split

The execution worker used to be a single branch that mixed three independent features:
`/test`, `/submit` and `/debug`. The same code path also contained the shared compile and
sandbox layer, so a change to one feature forced reviewers and CI to build the other two.

The worker is now split into four local branches. The Maven module stays a single
`submit` module; the branches differ only by the source set and infrastructure they carry.

## Branch Layout

| Branch | Adds | Depends on |
| --- | --- | --- |
| `feature-serverproblems-core` | protocol `requestId`, worker runtime and queue, process runner, nsjail, language registry, toolchains, outbound WebSocket client, worker config, server worker registry/endpoint, core health routes, core status route, role selection, worker image, role-aware Compose/CI | `develop` |
| `feature-serverproblems-test` | `/test` DTOs, runner, sandbox, worker port, server controller, verification script | core |
| `feature-serverproblems-submit` | `/submit` subtasks, cases, result, runner, sandbox, comparator, worker port, server controller, verification script | core |
| `feature-serverproblems-debug` | `/debug` and `/debug/control` DTOs, runner, sandbox, session registry, worker port, server controllers and event routing, verification script | core |

Merge order:

1. Merge `feature-serverproblems-core` into `develop`.
2. Update each feature branch from `develop`, then open its PR.
3. Merge the feature branches in any order. They touch disjoint worker and server files.

## Core API

Features only call these core types:

- `org.xide.WorkerService` - process-wide FIFO queue, event sink, status merge and close.
- `org.xide.WorkerFeature` - `role()`, optional `status()` and `close()`. A controller that
  implements it is registered only when its role is enabled.
- `org.xide.config.SubmitConfig` - environment configuration, including `SUBMIT_ROLES`.
- `org.xide.language.Language` and `ValidateToolchains` - language and toolchain contract.
- `org.xide.sandbox.SandboxedProgram`, `ProcessRunner`, `ProcessOutcome`,
  `SandboxPermissions` - compile and execute under nsjail.
- `org.xide.sandbox.nsjail.NSJailProfile` - per-execution sandbox profile.
- `org.xide.sandbox.time.ExecutionQueue`, `TimeLimit` - FIFO and timeout rules.
- `org.xide.websocket.client.WorkerClient` and `WorkerEndpoint` - outbound link, response
  correlation and certificate pinning.
- `org.xide.websocket.PingController` - `/develop/ping` and `/sandbox/status`.
- `org.xide.sockets.SubmitWorkers` and `SubmitWorkerEndpoint` - server-side worker
  registry, address pin and `requestId` correlation.
- `org.xide.sockets.SandboxRequests` - payload validation and bounded wait helpers.
- `org.xide.sockets.controllers.sandbox.SandboxStatusController` - student status route.

A feature may import core. Core never imports a feature. A feature never imports another
feature.

## Roles and Combined Runtime

`SUBMIT_ROLES` selects the features registered by the worker:

```env
SUBMIT_ROLES=all          # combined worker (default)
SUBMIT_ROLES=test         # only /test
SUBMIT_ROLES=debug        # only /debug and /debug/control
SUBMIT_ROLES=submit       # only /submit
SUBMIT_ROLES=test,debug   # any subset
```

The core health routes (`/develop/ping` and `/sandbox/status`) are always registered. A
feature port that is filtered out does not add its route, so the server returns an error
instead of silently accepting work it cannot run.

The server accepts one worker connection at a time and pins its address. Use either the
combined worker or one isolated worker role. The combined worker is the normal classroom
deployment; isolated roles are for development, CI and fault isolation.

## Docker

The same image serves every mode. The build argument is baked into `SUBMIT_ROLES`:

```bash
docker build --build-arg WORKER_ROLE=all   -f infra/Dockerfile.submit -t xide-worker:all .
docker build --build-arg WORKER_ROLE=test  -f infra/Dockerfile.submit -t xide-worker:test .
docker build --build-arg WORKER_ROLE=debug -f infra/Dockerfile.submit -t xide-worker:debug .
docker build --build-arg WORKER_ROLE=submit -f infra/Dockerfile.submit -t xide-worker:submit .
```

Compose exposes the combined service as `submit` and the isolated alternatives as
`worker-test`, `worker-debug` and `worker-submit`. The isolated services use profiles so a
normal `docker compose up` starts only the combined worker:

```bash
make run-submit                    # combined worker (all roles)
make run-worker WORKER_ROLE=test   # only the test worker
make worker-logs WORKER_ROLE=debug # logs of one isolated worker
```

The standalone release bundle accepts the same `SUBMIT_ROLES` value.

## CI

`submit-ci.yml` runs formatting, unit tests and packaging for the whole `submit` module.
`scripts/worker-roles.py` detects the roles present in the checkout, and CI builds one
image per detected role plus the combined image. A core-only checkout therefore builds
`xide-worker:core`; a feature branch builds its role; `develop` builds all roles.

`package-server.yml` and `cd.yml` keep publishing the combined image, which is what the
release bundles pull by default.
