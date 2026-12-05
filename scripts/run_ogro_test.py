#!/usr/bin/env python3
"""Start the isolated local Ogro stack and launch its prefilled desktop client.

Author: BrunoRNS
Version: 1.1.0
"""

from __future__ import annotations

import errno
import os
import socket
import ssl
import subprocess
import sys
import time
import urllib.error
import urllib.request
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
COMPOSE = [
    "docker",
    "compose",
    "--env-file",
    str(ROOT / ".env"),
    "-p",
    "xide-ogro",
    "-f",
    str(ROOT / "infra/compose.yaml"),
    "-f",
    str(ROOT / "infra/compose.dev.yaml"),
    "-f",
    str(ROOT / "infra/ogro/compose.yaml"),
]


def read_environment() -> dict[str, str]:
    values: dict[str, str] = {}
    for line in (ROOT / ".env").read_text(encoding="utf-8").splitlines():
        stripped = line.strip()
        if not stripped or stripped.startswith("#") or "=" not in stripped:
            continue
        key, value = stripped.split("=", 1)
        values[key.strip()] = value.strip().strip("\"'")
    values.update(os.environ)
    return values


def wait_for_server(port: str, timeout: int = 300) -> bool:
    context = ssl._create_unverified_context()
    url = f"https://localhost:{port}/"
    deadline = time.monotonic() + timeout
    while time.monotonic() < deadline:
        try:
            with urllib.request.urlopen(url, context=context, timeout=3):
                return True
        except urllib.error.HTTPError as error:
            if error.code < 500:
                return True
        except (OSError, TimeoutError):
            time.sleep(2)
    return False


def wait_for_worker(timeout: int = 300) -> bool:
    deadline = time.monotonic() + timeout
    while time.monotonic() < deadline:
        result = subprocess.run(
            COMPOSE + ["logs", "--no-color", "--tail=100", "full-server"],
            cwd=ROOT,
            capture_output=True,
            text=True,
            check=False,
        )
        if "Submit worker authenticated from" in result.stdout + result.stderr:
            return True
        time.sleep(2)
    return False


def select_database_port(preferred: str) -> str:
    try:
        port = int(preferred)
    except ValueError as error:
        raise ValueError(f"invalid DB_PORT={preferred!r}") from error
    if not 1 <= port <= 65535:
        raise ValueError(f"invalid DB_PORT={preferred!r}")

    with socket.socket(socket.AF_INET, socket.SOCK_STREAM) as probe:
        try:
            probe.bind(("127.0.0.1", port))
            return str(port)
        except OSError as error:
            if error.errno != errno.EADDRINUSE:
                raise
            pass

    with socket.socket(socket.AF_INET, socket.SOCK_STREAM) as probe:
        probe.bind(("127.0.0.1", 0))
        selected = probe.getsockname()[1]
    print(f"run_ogro_test: DB_PORT {port} is occupied; using {selected} for Ogro MySQL.")
    return str(selected)


def select_classroom_port_range(environment: dict[str, str]) -> str:
    result = subprocess.run(
        [
            sys.executable,
            str(ROOT / "scripts/classroom_ports.py"),
            "--env-file",
            str(ROOT / ".env"),
        ],
        cwd=ROOT,
        env=environment,
        capture_output=True,
        text=True,
        check=False,
    )
    if result.returncode != 0:
        raise RuntimeError(result.stderr.strip() or "could not find a free classroom port range")
    if result.stderr:
        print(result.stderr, end="", file=sys.stderr)
    port_range = result.stdout.strip()
    if not port_range:
        raise RuntimeError("classroom port selection returned an empty range")
    return port_range


def main() -> int:
    try:
        values = read_environment()
    except OSError as error:
        print(f"run_ogro_test: cannot read .env: {error}", file=sys.stderr)
        return 1

    compose_environment = os.environ.copy()
    compose_environment["BIND_ADDRESS"] = "127.0.0.1"
    compose_environment["SUBMIT_SERVER_IP"] = values.get("OGRO_SUBMIT_SERVER_IP", "172.21.0.10")
    compose_environment["SUBMIT_NETWORK_SUBNET"] = values.get(
        "OGRO_SUBMIT_NETWORK_SUBNET", "172.21.0.0/24"
    )
    try:
        compose_environment["DB_PORT"] = select_database_port(values.get("DB_PORT", "3306"))
    except ValueError as error:
        print(f"run_ogro_test: {error}", file=sys.stderr)
        return 1
    try:
        compose_environment["CLASSROOM_PORT_RANGE"] = select_classroom_port_range(
            compose_environment
        )
    except RuntimeError as error:
        print(f"run_ogro_test: {error}", file=sys.stderr)
        return 1
    try:
        subprocess.run(
            COMPOSE + ["build", "full-server", "submit"],
            cwd=ROOT,
            env=compose_environment,
            check=True,
        )
        subprocess.run(
            COMPOSE
            + ["up", "-d", "--wait", "--wait-timeout", "1800", "--force-recreate", "full-server", "submit"],
            cwd=ROOT,
            env=compose_environment,
            check=True,
        )
    except subprocess.CalledProcessError as error:
        print(f"run_ogro_test: Docker Compose failed with exit code {error.returncode}.", file=sys.stderr)
        return error.returncode

    https_port = values.get("HTTPS_PORT", "8443")
    if not wait_for_server(https_port):
        print("run_ogro_test: local server did not become ready.", file=sys.stderr)
        return 1
    if not wait_for_worker():
        print("run_ogro_test: submit worker did not authenticate with the server.", file=sys.stderr)
        return 1

    client_environment = os.environ.copy()
    client_environment.update(
        {
            "XIDE_OGRO_TEST_ENABLED": "true",
            "XIDE_OGRO_USER_EMAIL": values.get("XIDE_OGRO_USER_EMAIL", "default@xide.local"),
            "XIDE_OGRO_USER_PASSWORD": values.get("XIDE_OGRO_USER_PASSWORD", "default"),
        }
    )
    endpoint = f"wss://localhost:{https_port}/ws/socket"
    jar = ROOT / "client/target/client-all.jar"
    if not jar.is_file():
        print(f"run_ogro_test: packaged client not found: {jar}", file=sys.stderr)
        return 1
    print("Ogro stack is ready. The login fields are prefilled from .env.")
    print("The exam clock starts after the first successful login; stop with make stop-ogro-test.")
    return subprocess.call(
        [
            "java",
            "-Dxide.dev.mode=true",
            "-jar",
            str(jar),
            "--endpoint",
            endpoint,
            "/develop/ping",
            "--message",
            "ping",
        ],
        cwd=ROOT,
        env=client_environment,
    )


if __name__ == "__main__":
    raise SystemExit(main())
