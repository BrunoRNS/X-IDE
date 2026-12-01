#!/usr/bin/env python3
"""Exercise the submit worker through the main server WebSocket.

The stack must be running (``make run-server`` and ``make run-submit``). The
script logs in as a student, then verifies:

* ``/sandbox/status`` reports a connected worker;
* ``/test`` success, timeout and compilation failure;
* ``/submit`` with one passing and one failing subtask;
* sandbox isolation: no external network, no writes outside the workspace,
  bounded process count and file size;
* ``/debug`` on valid Java and Python code, including resume and termination;
* ``/debug`` on invalid code in every debuggable language. The adapter must
  always send exactly one terminal event instead of leaving the session
  blocked; this is the regression check for a failed launch.

Usage:
  python3 scripts/verify-submit.py
  SUBMIT_CLIENT_URL=wss://192.168.1.42:8443/ws/socket python3 scripts/verify-submit.py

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
import uuid

try:
    import websockets
except ImportError:  # pragma: no cover - dependency check
    sys.exit("websockets is required: python3 -m pip install websockets")

URL = os.environ.get("SUBMIT_CLIENT_URL", "wss://localhost:8443/ws/socket")
EMAIL = os.environ.get("SUBMIT_CLIENT_EMAIL", "tester@xide.local")
PASSWORD = os.environ.get("SUBMIT_CLIENT_PASSWORD", "test")
INSECURE = os.environ.get("SUBMIT_CLIENT_INSECURE", "1") != "0"

DEBUG_LANGUAGES = ("python3", "javascript", "go", "java")

INVALID_PROGRAMS = {
    "python3": ("main.py", "def broken(:\n    pass\n", [2]),
    "javascript": ("main.js", "function broken( {\n  return 1;\n}\n", [2]),
    "go": ("main.go", "package main\n\nfunc main() {\n\tthis is not go\n}\n", [4]),
    "java": (
        "Main.java",
        "public class Main {\n  public static void main(String[] args) {\n    broken syntax here\n  }\n}\n",
        [3],
    ),
}

VALID_PROGRAMS = {
    "python3": ("main.py", "print(input())\n", "hi\n", [1]),
    "java": (
        "Main.java",
        'public class Main {\n  public static void main(String[] args) {\n    System.out.println("hi");\n  }\n}\n',
        "",
        [3],
    ),
}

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


async def debug_session(ws, payload: dict, timeout: float = DEBUG_TIMEOUT_S) -> list[dict]:
    """Runs a debug session and returns its events after resuming every stop."""

    deadline = time.monotonic() + timeout
    request_id = payload["requestId"]
    await ws.send(json.dumps({"route": "/debug", "payload": payload}))
    events: list[dict] = []
    while True:
        message = await receive(ws, deadline)
        route = message.get("route")
        if route == "/error":
            raise Failure(f"/debug rejected: {message.get('payload')}")
        if route == "/debug" and message.get("response"):
            ack = message.get("payload") or {}
            if ack.get("state") != "started" or ack.get("requestId") != request_id:
                raise Failure(f"unexpected /debug ack: {ack}")
            continue
        if route != "/debug/event":
            continue
        event = message.get("payload") or {}
        if event.get("requestId") != request_id:
            continue
        events.append(event)
        if event.get("terminal"):
            # Drain for a short grace period to make sure no duplicate terminal
            # event is emitted (regression check for a failed launch).
            terminal_deadline = min(deadline, time.monotonic() + 2.0)
            try:
                while True:
                    extra = await receive(ws, terminal_deadline)
                    extra_route = extra.get("route")
                    if extra_route == "/debug/event":
                        extra_event = extra.get("payload") or {}
                        if extra_event.get("requestId") == request_id:
                            raise Failure(
                                "expected exactly one terminal event, got another: " + extra_event
                            )
            except Failure:
                raise
            except Exception:
                pass
            return events
        if event.get("state") == "stopped":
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


async def verify() -> None:
    async with websockets.connect(URL, ssl=tls_context(), max_size=4 * 1024 * 1024) as ws:
        login = await request(ws, "/auth/login", {"email": EMAIL, "password": PASSWORD})
        check(
            login.get("status") == "sucess",
            f"login failed: {login}. Create the student user first or set "
            "SUBMIT_CLIENT_EMAIL/SUBMIT_CLIENT_PASSWORD (a demo user is seeded when "
            "XIDE_SEED_DEMO_DATA=true in dev mode).",
        )
        print("ok   login")

        status = await request(ws, "/sandbox/status", {})
        check(status.get("connected") is True, f"worker not connected: {status}")
        check(isinstance(status.get("waiting"), int), f"bad waiting: {status}")
        check(isinstance(status.get("running"), int), f"bad running: {status}")
        check(isinstance(status.get("capacity"), int), f"bad capacity: {status}")
        check(isinstance(status.get("debugEnabled"), bool), f"bad debugEnabled: {status}")
        print(f"ok   status {status}")

        result = await request(
            ws,
            "/test",
            {
                "language": "python3",
                "fileName": "main.py",
                "code": "a, b = map(int, input().split())\nprint(a + b)\n",
                "input": "1 2\n",
                "timeoutMs": 2000,
                "memoryMb": 128,
            },
        )
        check(result.get("output") == "3\n", f"python output: {result}")
        check(result.get("timeout") is False, f"python timeout flag: {result}")
        print("ok   /test python")

        result = await request(
            ws,
            "/test",
            {
                "language": "cpp",
                "fileName": "main.cpp",
                "code": "#include <iostream>\nint main(){long long a,b;std::cin>>a>>b;std::cout<<a+b<<'\\n';}\n",
                "input": "20 22\n",
                "timeoutMs": 2000,
                "memoryMb": 512,
            },
        )
        check(result.get("output") == "42\n", f"cpp output: {result}")
        print("ok   /test cpp")

        result = await request(
            ws,
            "/test",
            {
                "language": "python3",
                "fileName": "main.py",
                "code": "import time\ntime.sleep(10)\n",
                "input": "",
                "timeoutMs": 500,
                "memoryMb": 128,
            },
        )
        check(result.get("timeout") is True, f"timeout not reported: {result}")
        check(result.get("time") is None, f"time must be null on timeout: {result}")
        print("ok   /test timeout")

        result = await request(
            ws,
            "/test",
            {
                "language": "cpp",
                "fileName": "main.cpp",
                "code": "int main() { this is not cpp }\n",
                "input": "",
                "timeoutMs": 2000,
                "memoryMb": 512,
            },
        )
        check(result.get("compileError") is True, f"compile error not reported: {result}")
        check(result.get("time") is None, f"time must be null on compile error: {result}")
        print("ok   /test compile error")

        security_cases = {
            "network": (
                "import socket\ntry:\n"
                "    socket.create_connection((\"1.1.1.1\", 80), timeout=1)\n"
                "    print(\"NETWORK_REACHABLE\")\nexcept OSError:\n"
                "    print(\"NETWORK_BLOCKED\")\n",
                "NETWORK_BLOCKED",
            ),
            "write outside workspace": (
                "try:\n"
                "    open(\"/opt/xide-write-test\", \"w\").write(\"x\")\n"
                "    print(\"WRITE_ALLOWED\")\nexcept OSError:\n"
                "    print(\"WRITE_BLOCKED\")\n",
                "WRITE_BLOCKED",
            ),
            "fork limit": (
                "import os\ntry:\n"
                "    for _ in range(400):\n"
                "        if os.fork() == 0:\n"
                "            os._exit(0)\n"
                "    print(\"FORK_ALLOWED\")\nexcept OSError:\n"
                "    print(\"FORK_LIMITED\")\n",
                "FORK_LIMITED",
            ),
            "file size limit": (
                "try:\n"
                "    with open(\"big.bin\", \"wb\") as handle:\n"
                "        for _ in range(100):\n"
                "            handle.write(b\"x\" * 1048576)\n"
                "            handle.flush()\n"
                "    print(\"DISK_ALLOWED\")\nexcept OSError:\n"
                "    print(\"DISK_LIMITED\")\n",
                "DISK_LIMITED",
            ),
        }
        for name, (program, marker) in security_cases.items():
            result = await request(
                ws,
                "/test",
                {
                    "language": "python3",
                    "fileName": "main.py",
                    "code": program,
                    "input": "",
                    "timeoutMs": 5000,
                    "memoryMb": 128,
                },
            )
            check(marker in result.get("output", ""), f"{name} not enforced: {result}")
            print(f"ok   sandbox {name}")

        submission = await request(
            ws,
            "/submit",
            {
                "language": "python3",
                "fileName": "main.py",
                "code": "print(sum(map(int, input().split())))\n",
                "timeoutMs": 2000,
                "memoryMb": 128,
                "subtasks": [
                    {"cases": [{"input": "1 2\n", "expectedOutput": "3\n"}]},
                    {"cases": [{"input": "1 2\n", "expectedOutput": "4\n"}]},
                ],
            },
        )
        check(submission.get("subtasks") == [True, False], f"subtasks: {submission}")
        check(submission.get("passed") is False, f"passed flag: {submission}")
        print("ok   /submit")

        for language in ("python3", "java"):
            file_name, code, stdin, breakpoints = VALID_PROGRAMS[language]
            request_id = str(uuid.uuid4())
            events = await debug_session(
                ws,
                {
                    "requestId": request_id,
                    "language": language,
                    "fileName": file_name,
                    "code": code,
                    "input": stdin,
                    "breakpoints": breakpoints,
                    "timeoutMs": 90000,
                },
            )
            states = [event.get("state") for event in events]
            check("stopped" in states, f"{language} debug never stopped: {states}")
            check(events[-1].get("terminal") is True, f"{language} debug has no terminal event")
            check(
                events[-1].get("state") == "terminated",
                f"{language} debug ended with {events[-1].get('state')}: {events[-1].get('message')}",
            )
            print(f"ok   /debug {language} {states}")

        for language in DEBUG_LANGUAGES:
            file_name, code, breakpoints = INVALID_PROGRAMS[language]
            started = time.monotonic()
            events = await debug_session(
                ws,
                {
                    "requestId": str(uuid.uuid4()),
                    "language": language,
                    "fileName": file_name,
                    "code": code,
                    "input": "",
                    "breakpoints": breakpoints,
                    "timeoutMs": 90000,
                },
            )
            terminal = events[-1]
            check(terminal.get("terminal") is True, f"{language} invalid code has no terminal event")
            check(
                terminal.get("state") in ("terminated", "error"),
                f"{language} invalid code ended with {terminal.get('state')}",
            )
            elapsed = time.monotonic() - started
            print(f"ok   /debug {language} invalid -> {terminal.get('state')} in {elapsed:.2f}s")


def main() -> int:
    try:
        asyncio.run(verify())
    except Failure as error:
        print(f"FAIL {error}", file=sys.stderr)
        return 1
    except Exception as error:  # websockets raises its own connection exceptions
        print(f"FAIL connection problem: {type(error).__name__}: {error}", file=sys.stderr)
        return 1
    print("PASS all submit checks")
    return 0


if __name__ == "__main__":
    sys.exit(main())
