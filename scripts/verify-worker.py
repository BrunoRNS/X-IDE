#!/usr/bin/env python3
"""Verify the core worker link and status route.

Checks that a student can log in, that the worker is connected and that the
shared status payload has the queue fields. Feature branches add the
``verify-test.py``, ``verify-debug.py`` and ``verify-submit.py`` checks.

Usage:
  python3 scripts/verify-worker.py
"""

from __future__ import annotations

import worker_client as client


async def verify() -> None:
    async with client.connect() as ws:
        await client.login(ws)
        print("ok   login")

        status = await client.request(ws, "/sandbox/status", {})
        client.check(status.get("connected") is True, f"worker not connected: {status}")
        client.check(isinstance(status.get("waiting"), int), f"bad waiting: {status}")
        client.check(isinstance(status.get("running"), int), f"bad running: {status}")
        client.check(isinstance(status.get("capacity"), int), f"bad capacity: {status}")
        roles = status.get("roles")
        client.check(isinstance(roles, list) and roles, f"bad roles: {status}")
        print(f"ok   status {status}")


if __name__ == "__main__":
    raise SystemExit(client.run(verify))
