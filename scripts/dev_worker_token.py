#!/usr/bin/env python3
"""Ensure the dev stack has a generated submit worker token.

`make run-dev-server` starts a full server in dev mode, including the submit
worker. Both containers read SUBMIT_WORKER_TOKEN from .env, so the token is
generated once, persisted, and shared by both sides: no manual step and no
mismatch between server and worker.

A token that is already set (and is not the example placeholder) is kept, so
restarts do not invalidate the running stack. Production stacks are not covered:
without dev mode the token must be set explicitly, and Compose refuses to start
when it is missing.

Usage:
  python3 scripts/dev_worker_token.py [--env-file .env]
"""

from __future__ import annotations

import argparse
import secrets
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent

KEY = "SUBMIT_WORKER_TOKEN"

PLACEHOLDER = "change-this-worker-token"


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--env-file", default=str(ROOT / ".env"))
    args = parser.parse_args()

    env_file = Path(args.env_file)
    try:
        lines = env_file.read_text(encoding="utf-8").splitlines()
    except OSError as error:
        print(f"dev_worker_token: cannot read {env_file}: {error}", file=sys.stderr)
        return 1

    for index, line in enumerate(lines):
        if not line.strip().startswith(f"{KEY}="):
            continue
        value = line.split("=", 1)[1].strip().strip('"').strip("'")
        if value and value != PLACEHOLDER:
            print(f"dev_worker_token: keeping the token already set in {env_file.name}")
            return 0
        lines[index] = f"{KEY}={secrets.token_hex(32)}"
        break
    else:
        lines.append(f"{KEY}={secrets.token_hex(32)}")

    env_file.write_text("\n".join(lines) + "\n", encoding="utf-8")
    print(f"dev_worker_token: generated a new {KEY} in {env_file.name}")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
