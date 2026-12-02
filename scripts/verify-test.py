#!/usr/bin/env python3
"""Verify the isolated worker's ``/test`` route through the main server.

The stack must be running with a worker whose roles include ``test``. The
script logs in as a student and verifies only ``/test``:

* Python and C++ programs produce their expected output;
* a program that exceeds its time limit reports ``timeout`` with ``time`` null;
* invalid C++ reports ``compileError`` with ``time`` null;
* sandbox isolation blocks external network, writes outside the workspace,
  the process limit and the file size limit.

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


async def verify() -> None:
    async with client.connect() as ws:
        await client.login(ws)
        print("ok   login")

        result = await client.request(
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
        client.check(result.get("output") == "3\n", f"python output: {result}")
        client.check(result.get("timeout") is False, f"python timeout flag: {result}")
        client.check(isinstance(result.get("time"), (int, float)), f"python time: {result}")
        print("ok   /test python")

        result = await client.request(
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
        client.check(result.get("output") == "42\n", f"cpp output: {result}")
        client.check(result.get("timeout") is False, f"cpp timeout flag: {result}")
        print("ok   /test cpp")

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

        result = await client.request(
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
        client.check(result.get("compileError") is True, f"compile error not reported: {result}")
        client.check(result.get("time") is None, f"time must be null on compile error: {result}")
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
