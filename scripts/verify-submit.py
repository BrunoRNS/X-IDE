#!/usr/bin/env python3
"""Verify the isolated submit execution role through the main server.

The stack must be running with the ``submit`` role enabled. The script checks
subtask aggregation and O(n)/O(n^2) expected outputs for every supported
language. Submit responses must not include execution time.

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
import language_cases as cases


async def verify() -> None:
    async with client.connect() as ws:
        await client.login(ws)
        print("ok   login")

        for language in cases.LANGUAGES:
            submission = await client.request(
                ws,
                "/submit",
                cases.submit_payload(language, [
                    {"timeoutMs": 30_000, "cases": [
                        {"input": "3 4\n", "expectedOutput": "7\n"},
                        {"input": "10 20\n", "expectedOutput": "30\n"},
                    ]},
                    {"timeoutMs": 30_000,
                     "cases": [{"input": "1 2\n", "expectedOutput": "3\n"}]},
                    {"timeoutMs": 30_000,
                     "cases": [{"input": "1 2\n", "expectedOutput": "4\n"}]},
                ]),
            )
            client.check(submission.get("subtasks") == [True, True, False],
                         f"{language} subtasks: {submission}")
            client.check(submission.get("passed") is False,
                         f"{language} passed flag: {submission}")
            client.check("time" not in submission,
                         f"{language} response must not include time: {submission}")
            print(f"ok   /submit {language} subtask aggregation")

        for language in cases.LANGUAGES:
            io_payload, expected = cases.io_case(language)
            submission = cases.submit_payload(language, [{
                "cases": [{
                    "input": io_payload["input"],
                    "expectedOutput": expected,
                }],
            }])
            submission["code"] = io_payload["code"]
            result = await client.request(ws, "/submit", submission)
            client.check(result.get("subtasks") == [True],
                         f"{language} input/print subtask: {result}")
            client.check(result.get("passed") is True,
                         f"{language} input/print passed: {result}")
            client.check("time" not in result,
                         f"{language} input/print response must not include time: {result}")
            print(f"ok   /submit {language} input/print")

        for language in cases.LANGUAGES:
            for quadratic in (False, True):
                payload, expected, _ = cases.timing_case(language, quadratic)
                submission = cases.submit_payload(language, [{
                    "timeoutMs": 60_000,
                    "cases": [{"input": payload["input"], "expectedOutput": expected}],
                }])
                submission["code"] = payload["code"]
                result = await client.request(ws, "/submit", submission)
                complexity = "O(n^2)" if quadratic else "O(n)"
                client.check(result.get("subtasks") == [True],
                             f"{language} {complexity} result: {result}")
                client.check(result.get("passed") is True,
                             f"{language} {complexity} passed: {result}")
                client.check("time" not in result,
                             f"{language} response must not include time: {result}")
            print(f"ok   /submit {language} O(n) and O(n^2) outputs")


if __name__ == "__main__":
    raise SystemExit(client.run(verify))
