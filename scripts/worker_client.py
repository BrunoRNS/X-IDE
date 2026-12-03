#!/usr/bin/env python3
"""Shared student WebSocket client used by the worker verification scripts.

The scripts are split by feature so a branch can verify exactly the role it
implements. Every script imports this module for login, correlated requests and
debug event handling, which keeps the protocol handling in one place.

Environment:
  SUBMIT_CLIENT_URL       student WebSocket URL (default wss://localhost:8443/ws/socket)
  SUBMIT_CLIENT_EMAIL     student login (default tester@xide.local)
  SUBMIT_CLIENT_PASSWORD  student password (default test)
  SUBMIT_CLIENT_INSECURE  set to 0 to verify the TLS certificate (default 1)
"""

from __future__ import annotations

import asyncio
import json
import os
import ssl
import sys
import time

try:
    import websockets
except ImportError:  # pragma: no cover - dependency check
    sys.exit("websockets is required: python3 -m pip install websockets")

URL = os.environ.get("SUBMIT_CLIENT_URL", "wss://localhost:8443/ws/socket")
EMAIL = os.environ.get("SUBMIT_CLIENT_EMAIL", "tester@xide.local")
PASSWORD = os.environ.get("SUBMIT_CLIENT_PASSWORD", "test")
INSECURE = os.environ.get("SUBMIT_CLIENT_INSECURE", "1") != "0"

TEST_TIMEOUT_S = 120
DEBUG_TIMEOUT_S = 150


class Failure(Exception):
    """A verification check failed."""


def tls_context() -> ssl.SSLContext:
    context = ssl.create_default_context()
    if INSECURE:
        context.check_hostname = False
        context.verify_mode = ssl.CERT_NONE
    return context


def connect():
    """Opens the student WebSocket; use it as an async context manager."""

    return websockets.connect(URL, ssl=tls_context(), max_size=4 * 1024 * 1024, ping_interval=None)


async def receive(ws, deadline: float):
    remaining = deadline - time.monotonic()
    if remaining <= 0:
        raise Failure("timed out waiting for a WebSocket message")
    raw = await asyncio.wait_for(ws.recv(), timeout=remaining)
    return json.loads(raw)


async def request(ws, route: str, payload: dict, timeout: float = TEST_TIMEOUT_S) -> dict:
    deadline = time.monotonic() + timeout
    await ws.send(json.dumps({"route": route, "payload": payload}))
    while True:
        message = await receive(ws, deadline)
        current = message.get("route")
        if current == "/error":
            raise Failure(f"{route} rejected: {message.get('payload')}")
        if current == route and message.get("response"):
            return message.get("payload") or {}


async def login(ws) -> dict:
    result = await request(ws, "/auth/login", {"email": EMAIL, "password": PASSWORD})
    if result.get("status") != "sucess":
        raise Failure(
            f"login failed: {result}. Create the student user first or set "
            "SUBMIT_CLIENT_EMAIL/SUBMIT_CLIENT_PASSWORD (a demo user is seeded when "
            "XIDE_SEED_DEMO_DATA=true in dev mode)."
        )
    return result


async def debug_session(ws, payload: dict, timeout: float = DEBUG_TIMEOUT_S) -> list[dict]:
    """Runs a debug session and returns its events after resuming every stop."""

    deadline = time.monotonic() + timeout
    request_id = None
    await ws.send(json.dumps({"route": "/debug", "payload": payload}))
    events: list[dict] = []
    while True:
        message = await receive(ws, deadline)
        route = message.get("route")
        if route == "/error":
            raise Failure(f"/debug rejected: {message.get('payload')}")
        if route == "/debug" and message.get("response"):
            ack = message.get("payload") or {}
            request_id = ack.get("requestId")
            if ack.get("state") != "started" or not isinstance(request_id, str) or not request_id:
                raise Failure(f"unexpected /debug ack: {ack}")
            continue
        if route != "/debug/event":
            continue
        event = message.get("payload") or {}
        if request_id is None or event.get("requestId") != request_id:
            continue
        events.append(event)
        if event.get("terminal"):
            # Drain for a short grace period to make sure no duplicate terminal
            # event is emitted (regression check for a failed launch).
            terminal_deadline = min(deadline, time.monotonic() + 2.0)
            try:
                while True:
                    extra = await receive(ws, terminal_deadline)
                    if extra.get("route") == "/debug/event":
                        extra_event = extra.get("payload") or {}
                        if extra_event.get("requestId") == request_id:
                            raise Failure(
                                "expected exactly one terminal event, got another: " + str(extra_event)
                            )
            except Failure:
                raise
            except Exception:
                pass
            return events
        if event.get("state") == "stopped":
            # Give the adapter time to finish stopping before it receives resume.
            await asyncio.sleep(0.5)
            await ws.send(
                json.dumps(
                    {
                        "route": "/debug/control",
                        "payload": {"requestId": request_id, "action": "resume"},
                    }
                )
            )


def check(condition: bool, message: str) -> None:
    if not condition:
        raise Failure(message)


def run(main) -> int:
    """Runs a verification coroutine and maps failures to the process exit code."""

    try:
        asyncio.run(main())
    except Failure as error:
        print(f"FAIL {error}", file=sys.stderr)
        return 1
    except Exception as error:  # websockets raises its own connection exceptions
        print(f"FAIL connection problem: {type(error).__name__}: {error}", file=sys.stderr)
        return 1
    print("PASS")
    return 0
