#!/usr/bin/env python3
"""Verify the isolated debug role.

Checks all four debug-capable languages, static input reaching EOF, rejection
of other languages, compile failures, and the exact no-breakpoint timeout event.

Usage:
  python3 scripts/verify-debug.py
"""

from __future__ import annotations

import worker_client as client
import language_cases as cases

TERMINAL_STATES = {"terminated", "error"}
TIMEOUT_MESSAGE = "Tempo limite de execução atingido sem ponto de parada"


def payload(language: str, file_name: str, code: str, breakpoints: list[int] | None = None,
            input_text: str = "", timeout_ms: int = 90_000) -> dict:
    return {
        "language": language,
        "fileName": file_name,
        "code": code,
        "input": input_text,
        "breakpoints": breakpoints or [],
        "timeoutMs": timeout_ms,
    }


def terminals(events: list[dict]) -> list[dict]:
    return [event for event in events if event.get("terminal") is True]


async def verify_valid(ws, label: str, request: dict, expected_output: str | None = None) -> None:
    events = await client.debug_session(ws, request)
    states = [event.get("state") for event in events]
    client.check("stopped" in states, f"{label} did not stop at a breakpoint: {states}")
    output = "\n".join(event.get("output", "") for event in events if event.get("state") == "output")
    if expected_output is not None:
        client.check(expected_output in output, f"{label} output {output!r} did not contain {expected_output!r}")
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

        for language, sample in cases.DEBUG_SAMPLES.items():
            await verify_valid(ws, language, payload(
                language,
                sample["file"],
                sample["code"],
                [sample["breakpoint"]],
            ), sample["expected"])

        for language in cases.DEBUGGABLE:
            sample = cases.IO_SAMPLES[language]
            await verify_valid(ws, language, payload(
                language,
                cases.LANGUAGES[language]["file"],
                sample["code"],
                [sample["breakpoint"]],
                sample["input"],
            ), sample["output"].strip())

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

        rejected = await client.debug_session(ws, payload(
            "cpp", "main.cpp", "#include <cstdio>\nint main(){return 0;}\n"
        ))
        terminal = terminals(rejected)
        client.check(len(terminal) == 1 and terminal[0].get("state") == "error",
                     f"non-debug language must be rejected: {terminal}")

        timeout_events = await client.debug_session(ws, payload(
            "python3", "main.py", "while True:\n    pass\n", timeout_ms=1500
        ))
        timeout_terminal = terminals(timeout_events)
        client.check(len(timeout_terminal) == 1
                     and timeout_terminal[0].get("state") == "timeout",
                     f"no-breakpoint timeout state: {timeout_terminal}")
        client.check(timeout_terminal[0].get("message") == TIMEOUT_MESSAGE,
                     f"no-breakpoint timeout message: {timeout_terminal[0]}")


if __name__ == "__main__":
    raise SystemExit(client.run(verify))
