#!/usr/bin/env python3
"""Verify the isolated submit execution role through the main server.

The stack must be running with the ``submit`` role enabled. The script logs in
as a student and sends one ``/submit`` request with two subtasks: the first
matches the program output and passes, the second expects a different value and
must fail. It only checks ``/submit``; the other roles have their own scripts.

Usage:
  python3 scripts/verify-submit.py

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

        submission = await client.request(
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
        client.check(submission.get("subtasks") == [True, False], f"subtasks: {submission}")
        client.check(submission.get("passed") is False, f"passed flag: {submission}")
        print(f"ok   /submit {submission}")


if __name__ == "__main__":
    raise SystemExit(client.run(verify))
