#!/usr/bin/env python3
"""Language self-test for the isolated worker.

The worker only makes outbound connections, so this script plays the main server:
it starts a local WebSocket endpoint, launches ``submit-all.jar`` with that URL and
sends the same frames the real server would. That keeps the check hermetic (no
database, TLS or student account) while exercising the real compile and execute
paths for every supported language.

Roles that are not present in the checkout are skipped. Use it locally or in CI:

  python3 scripts/worker_selftest.py --roles all
  python3 scripts/worker_selftest.py --roles test --skip-timing
  python3 scripts/worker_selftest.py --roles debug --timeout 300

Requirements: the worker toolchains on ``PATH`` and ``pip install websockets``.
nsjail is optional; set ``SUBMIT_REQUIRE_NSJAIL=false`` (the default here) to run
the programs directly when it is not installed.

The self-test binds only loopback and never applies the container firewall, so it
needs no host network, root or ``sudo``. CI runs it with ``--network none`` inside
the worker image, which already carries ``python3-websockets``.

Author: BrunoRNS
"""

from __future__ import annotations

import argparse
import asyncio
import json
import os
import shutil
import sys
import tempfile
import time
import traceback
import uuid
from pathlib import Path

import websockets

import language_cases as cases

ROOT = Path(__file__).resolve().parent.parent
WORKER_JAR = ROOT / "submit/target/submit-all.jar"
TIMEOUT_MESSAGE = "Execution timed out before reaching a breakpoint"


class Failure(Exception):
    """A self-test check failed."""


def check(condition: bool, message: str) -> None:
    if not condition:
        raise Failure(message)


class FakeServer:
    """Minimal main-server endpoint speaking the worker protocol."""

    def __init__(self) -> None:
        self.server = None
        self.websocket = None
        self.connected = asyncio.Event()
        self.pending: dict[str, asyncio.Future] = {}
        self.events: dict[str, asyncio.Queue] = {}
        self.port = 0

    async def start(self) -> None:
        self.server = await websockets.serve(self.handle, "127.0.0.1", 0)
        self.port = self.server.sockets[0].getsockname()[1]

    async def stop(self) -> None:
        if self.websocket is not None:
            await self.websocket.close()
        if self.server is not None:
            self.server.close()
            await self.server.wait_closed()

    async def handle(self, websocket, *_path) -> None:
        self.websocket = websocket
        self.connected.set()
        try:
            async for raw in websocket:
                self.dispatch(json.loads(raw))
        except Exception:
            pass

    def dispatch(self, message: dict) -> None:
        route = message.get("route")
        request_id = message.get("requestId")
        if message.get("response"):
            future = self.pending.pop(request_id, None)
            if future is not None and not future.done():
                future.set_result(message.get("payload") or {})
            return
        if route == "/debug/event":
            payload = message.get("payload") or {}
            queue = self.events.get(payload.get("requestId"))
            if queue is not None:
                queue.put_nowait(payload)
            return
        if route == "/develop/ping":
            asyncio.create_task(self.send({"route": "/develop/ping", "response": True,
                                           "requestId": request_id, "payload": "pong"}))

    async def send(self, message: dict) -> None:
        if self.websocket is not None:
            await self.websocket.send(json.dumps(message))

    async def request(self, route: str, payload: dict, timeout: float = 300) -> dict:
        if self.websocket is None:
            raise Failure("worker is not connected")
        request_id = str(uuid.uuid4())
        future = asyncio.get_running_loop().create_future()
        self.pending[request_id] = future
        await self.send({"route": route, "payload": payload, "requestId": request_id})
        try:
            return await asyncio.wait_for(future, timeout)
        finally:
            self.pending.pop(request_id, None)


async def wait_for_worker(server: FakeServer, process: asyncio.subprocess.Process, timeout: float) -> None:
    deadline = time.monotonic() + timeout
    while time.monotonic() < deadline:
        if server.connected.is_set():
            return
        if process.returncode is not None:
            raise Failure(f"worker exited with code {process.returncode} before connecting")
        await asyncio.sleep(0.2)
    raise Failure("worker did not connect to the self-test server")


async def start_worker(server: FakeServer, roles: str, workspace: Path) -> asyncio.subprocess.Process:
    env = dict(os.environ)
    env.update({
        "SUBMIT_SERVER_URL": f"ws://127.0.0.1:{server.port}/ws/submit",
        "SUBMIT_SERVER_IP": "127.0.0.1",
        "SUBMIT_SERVER_PORT": str(server.port),
        "SUBMIT_WORKER_TOKEN": "self-test",
        "SUBMIT_WORKSPACE": str(workspace),
        "SUBMIT_NSJAIL_PATH": str(workspace / "nsjail-disabled"),
        "SUBMIT_REQUIRE_NSJAIL": "false",
        "SUBMIT_VALIDATE_TOOLCHAINS": "true",
        "SUBMIT_ROLES": roles,
        "SUBMIT_RECONNECT_DELAY_MS": "500",
        "SUBMIT_MAX_TIMEOUT_MS": "120000",
        "SUBMIT_DEBUG_TIMEOUT_MS": "180000",
        "SUBMIT_QUEUE_CAPACITY": "16",
    })
    return await asyncio.create_subprocess_exec(
        "java", "-jar", str(WORKER_JAR),
        stdout=asyncio.subprocess.DEVNULL,
        stderr=asyncio.subprocess.PIPE,
        env=env,
    )


async def run_test_suite(server: FakeServer, timing: bool) -> None:
    for language in cases.LANGUAGES:
        payload, expected = cases.sum_case(language, 3, 4)
        result = await server.request("/test", payload)
        check(result.get("output", "").strip() == expected.strip(), f"/test {language} output: {result}")
        check(result.get("timeout") is False, f"/test {language} timeout flag: {result}")
        check(isinstance(result.get("time"), (int, float)), f"/test {language} time: {result}")
    print(f"ok   /test output for {len(cases.LANGUAGES)} languages")

    for language in cases.LANGUAGES:
        payload, expected = cases.io_case(language)
        result = await server.request("/test", payload)
        check(result.get("output") == expected, f"/test {language} input/print: {result}")
        check(result.get("timeout") is False, f"/test {language} input/print timeout: {result}")
    print(f"ok   /test input/print for {len(cases.LANGUAGES)} languages")

    for language, code in cases.COMPILE_ERRORS.items():
        result = await server.request("/test", cases.test_payload(language, code, "", 30_000))
        check(result.get("compileError") is True, f"/test {language} compile error: {result}")
        check(result.get("time") is None, f"/test {language} compile time must be null: {result}")
    print(f"ok   /test compile errors for {len(cases.COMPILE_ERRORS)} languages")

    result = await server.request("/test", cases.test_payload(
        "python3", "import time\ntime.sleep(10)\n", "", 500))
    check(result.get("timeout") is True, f"/test timeout flag: {result}")
    check(result.get("time") is None, f"/test timeout time must be null: {result}")
    print("ok   /test timeout")

    result = await server.request("/test", cases.test_payload(
        "python3", "import time\ntime.sleep(2)\nprint('awake')\n", "", 5000))
    check(result.get("output") == "awake\n", f"/test sleep output: {result}")
    check(result.get("timeout") is False, f"/test sleep timeout flag: {result}")
    check(float(result.get("time") or 0) < 0.5, f"/test sleep must report CPU time: {result}")
    print(f"ok   /test reports user CPU time for sleep ({result.get('time')}s)")

    if not timing:
        return
    for language in cases.LANGUAGES:
        linear_payload, linear_expected, _ = cases.timing_case(language, quadratic=False)
        quadratic_payload, quadratic_expected, _ = cases.timing_case(language, quadratic=True)
        linear = await server.request("/test", linear_payload)
        quadratic = await server.request("/test", quadratic_payload)
        check(linear.get("output", "").strip() == linear_expected.strip(),
              f"/test {language} linear output: {linear}")
        check(quadratic.get("output", "").strip() == quadratic_expected.strip(),
              f"/test {language} quadratic output: {quadratic}")
        check(linear.get("timeout") is False and quadratic.get("timeout") is False,
              f"/test {language} timing timed out: {linear} / {quadratic}")
        linear_time = float(linear.get("time") or 0)
        quadratic_time = float(quadratic.get("time") or 0)
        check(quadratic_time > linear_time * 3,
              f"/test {language} quadratic is not slower ({linear_time}s vs {quadratic_time}s)")
        print(f"ok   /test {language} O(n)={linear_time:.3f}s O(n^2)={quadratic_time:.3f}s")


async def run_submit_suite(server: FakeServer, timing: bool) -> None:
    for language in cases.LANGUAGES:
        payload = cases.submit_payload(language, [
            {"cases": [
                {"input": "3 4\n", "expectedOutput": "7\n"},
                {"input": "10 20\n", "expectedOutput": "30\n"},
            ]},
            {"cases": [
                {"input": "1 2\n", "expectedOutput": "3\n"},
            ]},
            {"cases": [
                {"input": "1 2\n", "expectedOutput": "4\n"},
            ]},
        ])
        result = await server.request("/submit", payload)
        check(result.get("subtasks") == [True, True, False], f"/submit {language} subtasks: {result}")
        check(result.get("passed") is False, f"/submit {language} passed: {result}")
        check("time" not in result, f"/submit {language} must not return time: {result}")
    print(f"ok   /submit expected output for {len(cases.LANGUAGES)} languages")

    for language in cases.LANGUAGES:
        io_payload, expected = cases.io_case(language)
        submission = cases.submit_payload(language, [{
            "cases": [{
                "input": io_payload["input"],
                "expectedOutput": expected,
            }],
        }])
        submission["code"] = io_payload["code"]
        result = await server.request("/submit", submission)
        check(result.get("subtasks") == [True], f"/submit {language} input/print: {result}")
        check(result.get("passed") is True, f"/submit {language} input/print passed: {result}")
        check("time" not in result, f"/submit {language} input/print time: {result}")
    print(f"ok   /submit input/print for {len(cases.LANGUAGES)} languages")

    if not timing:
        return
    for language in cases.LANGUAGES:
        linear_payload, linear_expected, _ = cases.timing_case(language, quadratic=False)
        quadratic_payload, quadratic_expected, _ = cases.timing_case(language, quadratic=True)
        linear = cases.submit_payload(language, [
            {"timeoutMs": 60_000, "cases": [
                {"input": linear_payload["input"], "expectedOutput": linear_expected},
            ]},
        ])
        linear["code"] = linear_payload["code"]
        result = await server.request("/submit", linear)
        check(result.get("subtasks") == [True], f"/submit {language} O(n): {result}")
        quadratic = cases.submit_payload(language, [
            {"timeoutMs": 60_000, "cases": [
                {"input": quadratic_payload["input"], "expectedOutput": quadratic_expected},
            ]},
        ])
        quadratic["code"] = quadratic_payload["code"]
        result = await server.request("/submit", quadratic)
        check(result.get("subtasks") == [True], f"/submit {language} O(n^2): {result}")
        print(f"ok   /submit {language} O(n) and O(n^2) cases")


async def run_debug_suite(server: FakeServer, timeout: float) -> None:
    for language in cases.DEBUGGABLE:
        sample = cases.DEBUG_SAMPLES[language]
        request_id = str(uuid.uuid4())
        queue: asyncio.Queue = asyncio.Queue()
        server.events[request_id] = queue
        try:
            ack = await server.request("/debug", {
                "requestId": request_id,
                "language": language,
                "fileName": sample["file"],
                "code": sample["code"],
                "input": "",
                "breakpoints": [sample["breakpoint"]],
            }, timeout=60)
            check(ack.get("state") == "started", f"/debug {language} ack: {ack}")
            events = await collect_events(server, request_id, queue, timeout)
        finally:
            server.events.pop(request_id, None)
        output = "\n".join(event.get("output", "") for event in events if event.get("state") == "output")
        terminal = [event for event in events if event.get("terminal")]
        check(sample["expected"] in output, f"/debug {language} output: {output!r} ({events})")
        check(len(terminal) == 1 and terminal[0].get("state") == "terminated",
              f"/debug {language} terminal: {terminal}")
        check("time" not in terminal[0], f"/debug {language} must not report total time: {terminal[0]}")
        print(f"ok   /debug {language} output and termination")

    for language in cases.DEBUGGABLE:
        sample = cases.IO_SAMPLES[language]
        request_id = str(uuid.uuid4())
        queue: asyncio.Queue = asyncio.Queue()
        server.events[request_id] = queue
        try:
            ack = await server.request("/debug", {
                "requestId": request_id,
                "language": language,
                "fileName": cases.LANGUAGES[language]["file"],
                "code": sample["code"],
                "input": sample["input"],
                "breakpoints": [sample["breakpoint"]],
            }, timeout=60)
            check(ack.get("state") == "started", f"/debug {language} input/print ack: {ack}")
            events = await collect_events(server, request_id, queue, timeout)
        finally:
            server.events.pop(request_id, None)
        output = "\n".join(event.get("output", "") for event in events if event.get("state") == "output")
        terminal = [event for event in events if event.get("terminal")]
        check(sample["output"].strip() in output,
              f"/debug {language} input/print output: {output!r} ({events})")
        check(len(terminal) == 1 and terminal[0].get("state") == "terminated",
              f"/debug {language} input/print terminal: {terminal}")
        check("time" not in terminal[0],
              f"/debug {language} input/print must not report total time: {terminal[0]}")
        print(f"ok   /debug {language} input/print and termination")

    request_id = str(uuid.uuid4())
    queue = asyncio.Queue()
    server.events[request_id] = queue
    try:
        await server.request("/debug", {
            "requestId": request_id,
            "language": cases.NOT_DEBUGGABLE,
            "fileName": "main.cpp",
            "code": "int main(){return 0;}\n",
            "input": "",
            "breakpoints": [],
            "timeoutMs": 30_000,
        }, timeout=60)
        events = await collect_events(server, request_id, queue, 60)
    finally:
        server.events.pop(request_id, None)
    terminal = [event for event in events if event.get("terminal")]
    check(len(terminal) == 1 and terminal[0].get("state") == "error", f"/debug rejects cpp: {terminal}")
    check("not supported" in (terminal[0].get("message") or "").lower(),
          f"/debug cpp message: {terminal[0]}")
    print("ok   /debug rejects non-debuggable languages")

    request_id = str(uuid.uuid4())
    queue = asyncio.Queue()
    server.events[request_id] = queue
    try:
        await server.request("/debug", {
            "requestId": request_id,
            "language": "python3",
            "fileName": "main.py",
            "code": "while True:\n    pass\n",
            "input": "",
            "breakpoints": [],
            "timeoutMs": 1_500,
        }, timeout=60)
        events = await collect_events(server, request_id, queue, 30)
    finally:
        server.events.pop(request_id, None)
    terminal = [event for event in events if event.get("terminal")]
    check(len(terminal) == 1 and terminal[0].get("state") == "timeout", f"/debug timeout: {terminal}")
    check(terminal[0].get("message") == TIMEOUT_MESSAGE, f"/debug timeout message: {terminal[0]}")
    check("time" not in terminal[0], f"/debug timeout must not report total time: {terminal[0]}")
    print("ok   /debug timeout message")


async def collect_events(server: FakeServer, request_id: str, queue: asyncio.Queue, timeout: float) -> list[dict]:
    events: list[dict] = []
    deadline = time.monotonic() + timeout
    while time.monotonic() < deadline:
        event = await asyncio.wait_for(queue.get(), timeout=deadline - time.monotonic())
        events.append(event)
        if event.get("terminal"):
            return events
        if event.get("state") == "stopped":
            # Give the adapter time to finish stopping before it receives resume.
            await asyncio.sleep(0.5)
            await server.request("/debug/control", {"requestId": request_id, "action": "resume"}, timeout=30)
    raise Failure(f"/debug {request_id} did not terminate")


async def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--roles", default=os.environ.get("SUBMIT_ROLES", "all"),
                        help="all, or a comma-separated subset of test,debug,submit")
    parser.add_argument("--skip-timing", action="store_true", help="skip the O(n)/O(n^2) runs")
    parser.add_argument("--timeout", type=float, default=180, help="per debug session timeout in seconds")
    args = parser.parse_args()

    roles = {role.strip() for role in args.roles.split(",") if role.strip()}
    if "all" in roles:
        roles = {"test", "submit", "debug"}
    if not WORKER_JAR.is_file():
        print(f"FAIL missing {WORKER_JAR}; run 'make package-submit' first", file=sys.stderr)
        return 2

    server = FakeServer()
    await server.start()
    workspace = Path(tempfile.mkdtemp(prefix="xide-selftest-"))
    process = await start_worker(server, args.roles, workspace)
    try:
        await wait_for_worker(server, process, 120)
        print(f"ok   worker connected ({', '.join(sorted(roles)) or 'core'})")
        if "test" in roles:
            await run_test_suite(server, not args.skip_timing)
        if "submit" in roles:
            await run_submit_suite(server, not args.skip_timing)
        if "debug" in roles:
            await run_debug_suite(server, args.timeout)
    except Exception as error:
        print(f"FAIL {error}", file=sys.stderr)
        traceback.print_exc()
        if process.stderr is not None:
            try:
                tail = await asyncio.wait_for(process.stderr.read(), 2)
                if tail:
                    print("--- worker log tail ---", file=sys.stderr)
                    print(tail.decode(errors="replace")[-4000:], file=sys.stderr)
            except Exception:
                pass
        return 1
    finally:
        if process.returncode is None:
            process.terminate()
            try:
                await asyncio.wait_for(process.wait(), 10)
            except asyncio.TimeoutError:
                process.kill()
        await server.stop()
        shutil.rmtree(workspace, ignore_errors=True)
    print("PASS")
    return 0


if __name__ == "__main__":
    raise SystemExit(asyncio.run(main()))
