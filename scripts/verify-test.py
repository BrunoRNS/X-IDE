#!/usr/bin/env python3
"""Verify the isolated worker's ``/test`` route through the main server.

The stack must be running with a worker whose roles include ``test``. The
script logs in as a student and checks expected outputs for every supported
language, compile errors, timeouts, user-CPU timing for O(n)/O(n^2) programs,
and core sandbox limits.

Usage:
  python3 scripts/verify-test.py
  SUBMIT_CLIENT_URL=wss://192.168.1.42:8443/ws/socket python3 scripts/verify-test.py

Environment:
  SUBMIT_CLIENT_URL       student WebSocket URL (default wss://localhost:8443/ws/socket)
  SUBMIT_CLIENT_EMAIL     student login (default tester@xide.local)
  SUBMIT_CLIENT_PASSWORD  student password (default test)
  SUBMIT_CLIENT_INSECURE  set to 0 to verify the TLS certificate (default 1)
"""

from __future__ import annotations

import worker_client as client
import language_cases as cases


async def verify() -> None:
    async with client.connect() as ws:
        await client.login(ws)
        print("ok   login")

        for language in cases.LANGUAGES:
            payload, expected = cases.sum_case(language, 20, 22)
            result = await client.request(ws, "/test", payload)
            client.check(result.get("output", "").strip() == expected.strip(),
                         f"{language} output: {result}")
            client.check(result.get("timeout") is False, f"{language} timeout flag: {result}")
            client.check(type(result.get("time")) in (int, float), f"{language} time: {result}")
            print(f"ok   /test {language} expected output")

        for language in cases.LANGUAGES:
            payload, expected = cases.io_case(language)
            result = await client.request(ws, "/test", payload)
            client.check(result.get("output") == expected,
                         f"{language} input/print output: {result}")
            client.check(result.get("timeout") is False,
                         f"{language} input/print timeout: {result}")
            print(f"ok   /test {language} input/print")

        result = await client.request(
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
        client.check(result.get("timeout") is True, f"timeout not reported: {result}")
        client.check(result.get("time") is None, f"time must be null on timeout: {result}")
        print("ok   /test timeout")

        for language, code in cases.COMPILE_ERRORS.items():
            result = await client.request(
                ws, "/test", cases.test_payload(language, code, "", 30_000)
            )
            client.check(result.get("compileError") is True,
                         f"{language} compile error not reported: {result}")
            client.check(result.get("time") is None,
                         f"{language} compile error time must be null: {result}")
            print(f"ok   /test {language} compile error")

        sleep_result = await client.request(
            ws,
            "/test",
            {
                "language": "python3",
                "fileName": "main.py",
                "code": "import time\ntime.sleep(2)\nprint('awake')\n",
                "input": "",
                "timeoutMs": 5000,
                "memoryMb": 128,
            },
        )
        client.check(sleep_result.get("output") == "awake\n", f"sleep output: {sleep_result}")
        client.check(sleep_result.get("timeout") is False, f"sleep timeout flag: {sleep_result}")
        sleep_time = sleep_result.get("time")
        client.check(type(sleep_time) in (int, float), f"sleep CPU time: {sleep_result}")
        client.check(sleep_time < 0.5, f"sleep should report user CPU time: {sleep_result}")
        print(f"ok   /test user CPU time excludes sleep ({sleep_time}s)")

        for language in cases.LANGUAGES:
            linear_payload, linear_expected, _ = cases.timing_case(language, quadratic=False)
            quadratic_payload, quadratic_expected, _ = cases.timing_case(language, quadratic=True)
            linear = await client.request(ws, "/test", linear_payload)
            quadratic = await client.request(ws, "/test", quadratic_payload)
            client.check(linear.get("output", "").strip() == linear_expected.strip(),
                         f"{language} O(n) output: {linear}")
            client.check(quadratic.get("output", "").strip() == quadratic_expected.strip(),
                         f"{language} O(n^2) output: {quadratic}")
            client.check(linear.get("timeout") is False and quadratic.get("timeout") is False,
                         f"{language} timing timeout: {linear} / {quadratic}")
            linear_time, quadratic_time = linear.get("time"), quadratic.get("time")
            client.check(type(linear_time) in (int, float) and type(quadratic_time) in (int, float),
                         f"{language} timing must be numeric: {linear} / {quadratic}")
            client.check(quadratic_time > linear_time * 3,
                         f"{language} O(n^2) should take longer: {linear} / {quadratic}")
            print(f"ok   /test {language} O(n)={linear_time:.3f}s O(n^2)={quadratic_time:.3f}s")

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
            result = await client.request(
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
            client.check(marker in result.get("output", ""), f"{name} not enforced: {result}")
            print(f"ok   sandbox {name}")


if __name__ == "__main__":
    raise SystemExit(client.run(verify))
