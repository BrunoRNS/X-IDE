#!/usr/bin/env python3
"""Pick a free block of classroom ports on the host.

Each hosted classroom gets its own plain-HTTP port, and Docker publishes the same
port number on the host. A single port already taken on the host (a local
service, another container, ...) makes the whole stack fail to start, so this
script reads the preferred range (CLASSROOM_PORT_RANGE from the environment or
the .env file), walks forward until it finds a contiguous block of the same size
whose ports are all free, and prints the chosen range as ``start-end``.

Usage:
  python3 scripts/classroom_ports.py [--env-file .env] [--range 8083-8102]
"""

from __future__ import annotations

import argparse
import os
import socket
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent

DEFAULT_RANGE = "8083-8102"

KEY = "CLASSROOM_PORT_RANGE"


def preferred_range(env_file: Path, explicit: str | None) -> str:
    if explicit:
        return explicit.strip()
    from_environment = os.environ.get(KEY, "").strip()
    if from_environment:
        return from_environment
    try:
        for line in env_file.read_text(encoding="utf-8").splitlines():
            line = line.strip()
            if line.startswith(f"{KEY}="):
                return line.split("=", 1)[1].strip().strip('"').strip("'")
    except OSError:
        pass
    return DEFAULT_RANGE


def parse_range(text: str) -> tuple[int, int] | None:
    parts = text.replace(":", "-").split("-", 1)
    try:
        first = int(parts[0])
        last = int(parts[1]) if len(parts) > 1 and parts[1] else first
    except ValueError:
        return None
    if not 1 <= first <= last <= 65535:
        return None
    return first, last


def is_free(port: int) -> bool:
    with socket.socket(socket.AF_INET, socket.SOCK_STREAM) as probe:
        if os.name == "nt":
            if hasattr(socket, "SO_EXCLUSIVEADDRUSE"):
                probe.setsockopt(socket.SOL_SOCKET, socket.SO_EXCLUSIVEADDRUSE, 1)
        else:
            probe.setsockopt(socket.SOL_SOCKET, socket.SO_REUSEADDR, 1)
        try:
            probe.bind(("0.0.0.0", port))
        except OSError:
            return False
        return True


def first_free_block(first: int, last: int) -> tuple[int, int] | None:
    size = last - first + 1
    for candidate in range(first, 65535 - size + 2):
        block = range(candidate, candidate + size)
        if all(is_free(port) for port in block):
            return candidate, candidate + size - 1
    return None


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--env-file", default=str(ROOT / ".env"))
    parser.add_argument("--range", dest="explicit_range")
    args = parser.parse_args()

    preferred = preferred_range(Path(args.env_file), args.explicit_range)
    parsed = parse_range(preferred)
    if parsed is None:
        print(f"classroom_ports: invalid {KEY}={preferred}", file=sys.stderr)
        print(DEFAULT_RANGE)
        return 1

    chosen = first_free_block(*parsed)
    if chosen is None:
        print(f"classroom_ports: no free block of {KEY}={preferred}", file=sys.stderr)
        print(preferred)
        return 1

    first, last = chosen
    if (first, last) != parsed:
        print(
            f"classroom_ports: {preferred} is busy; using {first}-{last} instead",
            file=sys.stderr,
        )
    print(f"{first}-{last}")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
