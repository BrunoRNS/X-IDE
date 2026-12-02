# X-IDE Documentation

Welcome to the X-IDE documentation. This project is a Java 17 Maven multi-module platform for classroom IDE environments.

## Quick Navigation

| Section | Description |
|---------|-------------|
| [Getting Started](getting-started/index.md) | Quick setup and first run |
| [Architecture](architecture/overview.md) | System architecture and design |
| [Worker Branch Split](architecture/worker-split.md) | Core/feature branch layout, roles and merge order |
| [Configuration](reference/configuration.md) | Environment variables and settings |
| [Commands](reference/commands.md) | All Makefile commands |
| [WebSocket Protocol](reference/websocket-protocol.md) | SocketMessage format and routes |
| [Submit Worker](submit/README.md) | Sandboxed execution, JSON examples and Python/Java clients |
| [Development and Contributing](development.md) | Project patterns, local workflow, testing and packaging |
| [Security](guides/security.md) | TLS, authentication, and limitations |

## Project Overview

X-IDE is a classroom IDE platform consisting of:

- **Web UI** — Javalin + Thymeleaf served over HTTPS
- **WebSocket API** — Tyrus WebSocket server for real-time communication
- **Desktop Client** — Standalone Swing JAR with TLS pinning (TOFU)
- **Database** — MySQL 8.4 for persistent storage
- **AI Integration** — Optional Ollama for model-backed features
- **Reverse Proxy** — Nginx with TLS 1.3 termination
- **Submit Worker** — Isolated sandbox that executes submitted code on requests forwarded by the server

The server, database, AI service and worker run in a Docker/Podman Compose stack; the worker
is also available as a standalone bundle that connects to a remote server.

## Quick Links

- [Repository](https://github.com/BrunoRNS/X-IDE)
- [Issue Tracker](https://github.com/BrunoRNS/X-IDE/issues)
- [License](../LICENSE)

## Contributing

See the [Development and Contribution Guide](development.md) for design patterns, local workflow, commit conventions, and pull request guidelines.