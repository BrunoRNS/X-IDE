#!/usr/bin/env python3
"""Verify the isolated debug role.

Checks that a valid Python and a valid Java session stop at a breakpoint and
terminate, and that invalid code in Python, JavaScript, Go and Java always ends
with exactly one terminal event whose state is ``terminated`` or ``error``.

Usage:
  python3 scripts/verify-debug.py
"""

from __future__ import annotations

import uuid

import worker_client as client

TERMINAL_STATES = {"terminated", "error"}


def payload(language: str, file_name: str, code: str, breakpoints: list[int] | None = None) -> dict:
    return {
        "requestId": str(uuid.uuid4()),
        "language": language,
        "fileName": file_name,
        "code": code,
        "input": "",
        "breakpoints": breakpoints or [],
        "timeoutMs": 90_000,
    }


def terminals(events: list[dict]) -> list[dict]:
    return [event for event in events if event.get("terminal") is True]


async def verify_valid(ws, label: str, request: dict) -> None:
    events = await client.debug_session(ws, request)
    states = [event.get("state") for event in events]
    client.check("stopped" in states, f"{label} did not stop at a breakpoint: {states}")
    final = terminals(events)
    client.check(len(final) == 1, f"{label} must emit exactly one terminal event: {final}")
    client.check(final[0].get("state") == "terminated", f"{label} did not terminate: {final[0]}")
    print(f"ok   {label} stopped and terminated")


async def verify_invalid(ws, label: str, request: dict) -> None:
    events = await client.debug_session(ws, request)
    final = terminals(events)
    client.check(len(final) == 1, f"{label} must emit exactly one terminal event: {final}")
    client.check(final[0].get("state") in TERMINAL_STATES,
                 f"{label} ended with an unexpected state: {final[0]}")
    print(f"ok   {label} ended with {final[0].get('state')}")


async def verify() -> None:
    async with client.connect() as ws:
        await client.login(ws)
        print("ok   login")

        await verify_valid(ws, "python3", payload(
            "python3",
            "main.py",
            "x = 1\nprint(x)\n",
            [2],
        ))
        await verify_valid(ws, "java", payload(
            "java",
            "Main.java",
            "public class Main {\n"
            "    public static void main(String[] args) {\n"
            "        int x = 1;\n"
            "        System.out.println(x);\n"
            "    }\n"
            "}\n",
            [4],
        ))

        invalid = [
            ("python3", "main.py", "def broken(:\n    pass\n"),
            ("javascript", "main.js", "const = ;\n"),
            ("go", "main.go", "package main\n\nfunc main() {\n"),
            ("java", "Main.java",
             "public class Main {\n"
             "    public static void main(String[] args) {\n"
             "        int x = ;\n"
             "    }\n"
             "}\n"),
        ]
        for language, file_name, code in invalid:
            await verify_invalid(ws, language, payload(language, file_name, code))


if __name__ == "__main__":
    raise SystemExit(client.run(verify))
