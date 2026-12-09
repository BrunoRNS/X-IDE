#!/usr/bin/env python3
"""Run the Ogro development exam in a disposable, isolated Docker project."""

from __future__ import annotations

import asyncio
import json
import os
import secrets
import shutil
import signal
import ssl
import subprocess
import sys
import tempfile
import threading
import time
import urllib.error
import urllib.request
import uuid
from datetime import datetime, timedelta, timezone
from pathlib import Path
from typing import Mapping

ROOT = Path(__file__).resolve().parents[2]
COMPOSE_FILE = Path(__file__).with_name("compose.yaml")
CLIENT_JAR = ROOT / "client/target/client-all.jar"
PDF_PATH = "/tmp/ogro.pdf"
LANGUAGE_FACTORS = {
    "python": 2, "kotlin": 4, "java": 2, "cpp": 1, "c": 1,
    "rust": 1, "go": 1, "groovy": 3, "javascript": 2,
}
LANGUAGE_ALIASES = {"c++": "cpp", "js": "javascript", "golang": "go"}
AI_MODEL = os.environ.get("OGRO_AI_MODEL", "qwen2.5-coder:3b").strip() or "qwen2.5-coder:3b"
# Dedicated model cache, isolated from the default stack's Ollama volume.
AI_VOLUME = os.environ.get("OGRO_AI_VOLUME", "xide-ogro-ai-models").strip() or "xide-ogro-ai-models"
AI_CASES = (
    ("O(1)", "n = int(input())\nprint(n * (n + 1) // 2)\n", True),
    ("O(n)", "n = int(input())\ntotal = 0\nfor value in range(1, n + 1):\n    total += value\nprint(total)\n", False),
    ("O(n^2)", "n = int(input())\ntotal = 0\nfor left in range(n):\n    for right in range(n):\n"
     "        if left == right:\n            total += left + 1\nprint(total)\n", False),
)


def settings(values: Mapping[str, str]) -> tuple[str, str, str, int, tuple[str, ...], int, int]:
    name = values.get("OGRO_USER_NAME", "default").strip()
    email = values.get("OGRO_USER_EMAIL", "default@xide.local").strip()
    password = values.get("OGRO_USER_PASSWORD", "default")
    duration = int(values.get("OGRO_DURATION_MINUTES", "5"))
    default_timeout = int(values.get("SUBMIT_DEFAULT_TIMEOUT_MS", "5000"))
    max_timeout = int(values.get("SUBMIT_MAX_TIMEOUT_MS", "60000"))
    for label, value, limit in (("name", name, 100), ("email", email, 200), ("password", password, 100)):
        if not value or len(value) > limit or any(char in value for char in ("\x00", "\r", "\n")):
            raise ValueError(f"OGRO_USER_{label.upper()} is invalid.")
    if duration < 1 or default_timeout < 1 or max_timeout < 1:
        raise ValueError("Duration and submit timeouts must be positive integers.")

    raw_languages = values.get("OGRO_LANGUAGES", "all").strip().lower()
    if raw_languages in ("", "all"):
        languages = tuple(LANGUAGE_FACTORS)
    else:
        selected = [LANGUAGE_ALIASES.get(item.strip().lower(), item.strip().lower())
                    for item in raw_languages.split(",")]
        if any(language not in LANGUAGE_FACTORS for language in selected):
            raise ValueError(f"Unsupported language in OGRO_LANGUAGES: {raw_languages}")
        languages = tuple(dict.fromkeys(selected))
    return name, email, password, duration, languages, default_timeout, max_timeout


def sql(value: str) -> str:
    if "\x00" in value:
        raise ValueError("SQL values cannot contain NUL.")
    return "'" + value.replace("\\", "\\\\").replace("'", "''") + "'"


def seed_sql(account: tuple[str, str, str, int, tuple[str, ...], int, int]) -> str:
    name, email, password, _, languages, default_timeout, max_timeout = account
    lines = [
        "INSERT INTO users (name, email, password) VALUES "
        f"({sql(name)}, {sql(email)}, {sql(password)});",
        "INSERT INTO problem (title, balao, big_o, restriction, pdf) VALUES "
        f"({sql('Ogro - OBI 2023')}, {sql('#0891b2')}, 'n1', NULL, {sql(PDF_PATH)});",
        "SET @ogro_problem_id = LAST_INSERT_ID();",
    ]
    for language in languages:
        timeout = min(default_timeout * LANGUAGE_FACTORS[language], max_timeout)
        lines.append(
            "INSERT INTO problem_times (id_problem, lang, time_ms) "
            f"VALUES (@ogro_problem_id, {sql(language)}, {timeout});"
        )
    for input_value, output_value in (("3\n2\n", "5"), ("2\n5\n", "6")):
        lines.append(
            "INSERT INTO soluctions (input, output, id_problem) "
            f"VALUES ({sql(input_value)}, {sql(output_value)}, @ogro_problem_id);"
        )
    lines.append("SELECT @ogro_problem_id;")
    return "\n".join(lines) + "\n"


def ai_seed_sql(account: tuple[str, str, str, int, tuple[str, ...], int, int]) -> str:
    name, email, password, _, languages, default_timeout, max_timeout = account
    lines = [
        "INSERT INTO users (name, email, password) VALUES "
        f"({sql(name)}, {sql(email)}, {sql(password)});",
        "INSERT INTO problem (title, balao, big_o, restriction, pdf) VALUES "
        f"({sql('Ogro AI review')}, {sql('#0891b2')}, 'n1', NULL, {sql(PDF_PATH)});",
        "SET @ogro_ai_problem_id = LAST_INSERT_ID();",
    ]
    for language in languages:
        timeout = min(default_timeout * LANGUAGE_FACTORS[language], max_timeout)
        lines.append(
            "INSERT INTO problem_times (id_problem, lang, time_ms) "
            f"VALUES (@ogro_ai_problem_id, {sql(language)}, {timeout});"
        )
    for input_value, output_value in (("5\n", "15"), ("10\n", "55")):
        lines.append(
            "INSERT INTO soluctions (input, output, id_problem) "
            f"VALUES ({sql(input_value)}, {sql(output_value)}, @ogro_ai_problem_id);"
        )
    lines.append(
        "INSERT INTO example (code, id_problem, lang) VALUES "
        f"({sql(AI_CASES[0][1])}, @ogro_ai_problem_id, 'python');"
    )
    lines.append("SELECT @ogro_ai_problem_id;")
    return "\n".join(lines) + "\n"


def compose_command(env_file: Path, project: str) -> list[str]:
    return [
        "docker", "compose", "--env-file", str(env_file), "-p", project, "-f", str(COMPOSE_FILE),
    ]


def compose_environment(run_id: str) -> dict[str, str]:
    return {
        "OGRO_DB_NAME": f"xide_ogro_{run_id}",
        "OGRO_DB_USER": "ogro",
        "OGRO_DB_PASSWORD": secrets.token_urlsafe(24),
        "OGRO_DB_ROOT_PASSWORD": secrets.token_urlsafe(32),
        "OGRO_SUBMIT_TOKEN": secrets.token_urlsafe(32),
        "OGRO_SERVER_IMAGE": f"xide-ogro-server:{run_id}",
        "OGRO_WORKER_IMAGE": f"xide-ogro-worker:{run_id}",
        "OGRO_AI_IMAGE": f"xide-ogro-ai:{run_id}",
        "OGRO_AI_MODEL": AI_MODEL,
        "OGRO_AI_VOLUME": AI_VOLUME,
    }


def ensure_ai_volume() -> None:
    """Creates the shared, Ogro-only model cache without touching the default stack."""
    subprocess.run(["docker", "volume", "create", AI_VOLUME], check=True, capture_output=True)


def server_port(compose: list[str], env: Mapping[str, str]) -> int:
    container_id = subprocess.run(
        compose + ["ps", "-q", "server"],
        cwd=ROOT, env=env, check=True, capture_output=True, text=True,
    ).stdout.strip()
    if not container_id:
        raise RuntimeError("The isolated server container was not found.")
    inspect = subprocess.run(
        ["docker", "inspect", container_id],
        cwd=ROOT, env=env, check=True, capture_output=True, text=True,
    )
    mappings = json.loads(inspect.stdout)[0]["NetworkSettings"]["Ports"].get("8443/tcp")
    if not mappings:
        raise RuntimeError("The isolated server has no published localhost port.")
    port = int(mappings[0]["HostPort"])
    if not 1 <= port <= 65535:
        raise RuntimeError(f"Invalid isolated server port: {port}")
    return port


def wait_for_server(port: int, timeout: int = 1800) -> bool:
    context = ssl._create_unverified_context()
    deadline = time.monotonic() + timeout
    while time.monotonic() < deadline:
        try:
            with urllib.request.urlopen(f"https://localhost:{port}/", context=context, timeout=3):
                return True
        except urllib.error.HTTPError as error:
            if error.code < 500:
                return True
        except (OSError, TimeoutError):
            time.sleep(2)
    return False


def wait_for_worker(compose: list[str], env: Mapping[str, str], timeout: int = 300) -> bool:
    deadline = time.monotonic() + timeout
    while time.monotonic() < deadline:
        result = subprocess.run(
            compose + ["logs", "--no-color", "--tail=100", "server"],
            cwd=ROOT, env=env, capture_output=True, text=True, check=False,
        )
        if "Submit worker authenticated from" in result.stdout + result.stderr:
            return True
        time.sleep(2)
    return False


def wait_for_ai(compose: list[str], env: Mapping[str, str], model: str, timeout: int = 3600) -> bool:
    deadline = time.monotonic() + timeout
    while time.monotonic() < deadline:
        result = subprocess.run(
            compose + ["exec", "-T", "server-ai", "ollama", "list"],
            cwd=ROOT, env=env, capture_output=True, text=True, check=False,
        )
        if result.returncode == 0 and model in result.stdout:
            return True
        time.sleep(2)
    return False


def client_command(java: str, home: Path, port: int) -> list[str]:
    return [
        java, "-Dxide.dev.mode=true", f"-Duser.home={home}", "-jar", str(CLIENT_JAR),
        "--endpoint", f"wss://localhost:{port}/ws/socket", "/develop/ping", "--message", "ping",
    ]


def watch_login(compose: list[str], env: Mapping[str, str]) -> tuple[subprocess.Popen[str], threading.Event]:
    process = subprocess.Popen(
        compose + ["logs", "--follow", "--no-color", "--since=0s", "server"],
        cwd=ROOT, env=env, stdout=subprocess.PIPE, stderr=subprocess.DEVNULL, text=True,
    )
    logged_in = threading.Event()

    def read_logs() -> None:
        assert process.stdout is not None
        for line in process.stdout:
            if "Login success" in line:
                logged_in.set()

    threading.Thread(target=read_logs, daemon=True).start()
    return process, logged_in


def start_competition(port: int, problem_id: int, duration: int) -> None:
    now = datetime.now(timezone.utc)
    body = json.dumps({
        "startDate": now.isoformat(),
        "endDate": (now + timedelta(minutes=duration)).isoformat(),
        "problemIds": [problem_id],
    }).encode()
    request = urllib.request.Request(
        f"https://localhost:{port}/competition/start",
        body,
        {"Content-Type": "application/json"},
        method="POST",
    )
    with urllib.request.urlopen(request, context=ssl._create_unverified_context(), timeout=10) as response:
        if json.loads(response.read()).get("status") != "started":
            raise RuntimeError("The isolated server did not start the Ogro exam.")


def stop_stack(compose: list[str], env: Mapping[str, str], images: tuple[str, ...]) -> bool:
    ok = subprocess.run(compose + ["down", "--volumes", "--remove-orphans"],
                        cwd=ROOT, env=env, check=False).returncode == 0
    for image in images:
        result = subprocess.run(
            ["docker", "image", "rm", "--force", image],
            cwd=ROOT, env=env, capture_output=True, text=True, check=False,
        )
        if result.returncode and "No such image" not in result.stderr:
            print(f"Could not remove temporary image {image}: {result.stderr.strip()}", file=sys.stderr)
            ok = False
    return ok


async def ws_request(ws: object, route: str, payload: dict, timeout: float) -> dict:
    await ws.send(json.dumps({"route": route, "payload": payload})) # pyright: ignore[reportAttributeAccessIssue]
    deadline = time.monotonic() + timeout
    while True:
        remaining = deadline - time.monotonic()
        if remaining <= 0:
            raise RuntimeError(f"Timed out waiting for {route}.")
        message = json.loads(await asyncio.wait_for(ws.recv(), timeout=remaining)) # pyright: ignore[reportAttributeAccessIssue]
        current = message.get("route")
        if current == "/error":
            raise RuntimeError(f"{route} rejected: {message.get('payload')}")
        if current == route and message.get("response"):
            return message.get("payload") or {}


async def check_ai_reviews(port: int, email: str, password: str, problem_id: int) -> None:
    import websockets

    url = f"wss://localhost:{port}/ws/socket"
    context = ssl._create_unverified_context()
    async with websockets.connect(url, ssl=context, max_size=4 * 1024 * 1024, ping_interval=None) as ws: # pyright: ignore[reportAttributeAccessIssue]
        login = await ws_request(ws, "/auth/login", {"email": email, "password": password}, 60)
        if login.get("status") != "sucess":
            raise RuntimeError(f"login failed: {login}")
        print("ok   login")
        for label, code, expected in AI_CASES:
            response = await ws_request(
                ws,
                "/submit",
                {
                    "problemId": problem_id,
                    "language": "python",
                    "fileName": "main.py",
                    "code": code,
                    "timeoutMs": 30_000,
                    "subtasks": [{
                        "timeoutMs": 30_000,
                        "cases": [
                            {"input": "5\n", "expectedOutput": "15\n"},
                            {"input": "10\n", "expectedOutput": "55\n"},
                        ],
                    }],
                },
                600,
            )
            passed = response.get("passed") is True
            review = response.get("codeReviewPassed")
            error = response.get("codeReviewError")
            print(f"     {label}: passed={passed} ai={review} error={error}")
            if not passed:
                raise RuntimeError(f"{label} solution did not pass the judge: {response}")
            if error:
                raise RuntimeError(f"{label} AI review unavailable: {error}")
            if review is not expected:
                raise RuntimeError(f"{label} AI review was {review}, expected {expected}: {response}")


def run_ai_review() -> int:
    try:
        account = settings(os.environ)
    except ValueError as error:
        print(f"Ogro AI review settings: {error}", file=sys.stderr)
        return 2
    if shutil.which("docker") is None:
        print("Docker is required to run the Ogro AI review.", file=sys.stderr)
        return 2
    try:
        import websockets  # noqa: F401
    except ImportError:
        print("websockets is required: python3 -m pip install websockets", file=sys.stderr)
        return 2

    run_id = uuid.uuid4().hex[:12]
    project = f"xide-ogro-ai-{run_id}"
    values = compose_environment(run_id)
    env = os.environ.copy()
    env.update(values)
    result_code = 1
    with tempfile.TemporaryDirectory(prefix="xide-ogro-ai-") as directory:
        env_file = Path(directory) / "compose.env"
        env_file.write_text("".join(f"{key}={value}\n" for key, value in values.items()), encoding="utf-8")
        env_file.chmod(0o600)
        compose = compose_command(env_file, project)
        try:
            ensure_ai_volume()
            subprocess.run(
                compose + ["up", "--build", "--detach", "--wait", "--wait-timeout", "3600",
                           "mysql", "server", "submit", "server-ai"],
                cwd=ROOT, env=env, check=True,
            )
            if not wait_for_worker(compose, env):
                raise RuntimeError("The isolated submit worker did not authenticate.")
            if not wait_for_ai(compose, env, values["OGRO_AI_MODEL"]):
                raise RuntimeError(f"The isolated AI model {values['OGRO_AI_MODEL']} did not become ready.")
            port = server_port(compose, env)
            if not wait_for_server(port):
                raise RuntimeError("The isolated Ogro server did not become ready.")

            provisioned = subprocess.run(
                compose + [
                    "exec", "-T", "mysql", "mysql", "--user=root",
                    f"--password={values['OGRO_DB_ROOT_PASSWORD']}", values["OGRO_DB_NAME"],
                ],
                cwd=ROOT, env=env, input=ai_seed_sql(account), capture_output=True, text=True, check=True,
            )
            try:
                problem_id = int(provisioned.stdout.strip().splitlines()[-1])
            except (IndexError, ValueError) as error:
                raise RuntimeError("The isolated database did not return the AI review problem ID.") from error

            print(f"Ogro AI review at https://localhost:{port}/")
            print(f"Model: {values['OGRO_AI_MODEL']}; allowed complexity: O(1)")
            asyncio.run(check_ai_reviews(port, account[1], account[2], problem_id))
            print("PASS: O(1) accepted; O(n) and O(n^2) rejected by the real /submit AI stage.")
            result_code = 0
        except KeyboardInterrupt:
            result_code = 130
        except (OSError, ValueError, RuntimeError, subprocess.CalledProcessError, urllib.error.URLError) as error:
            print(f"Ogro AI review failed: {error}", file=sys.stderr)
        finally:
            if not stop_stack(
                compose, env,
                (values["OGRO_SERVER_IMAGE"], values["OGRO_WORKER_IMAGE"], values["OGRO_AI_IMAGE"]),
            ):
                result_code = 1
    return result_code


def run() -> int:
    try:
        account = settings(os.environ)
    except ValueError as error:
        print(f"Ogro test settings: {error}", file=sys.stderr)
        return 2
    if shutil.which("docker") is None or shutil.which("java") is None:
        print("Docker and Java are required to run the Ogro test.", file=sys.stderr)
        return 2
    if not CLIENT_JAR.is_file() or not (COMPOSE_FILE.parent / "ogro.pdf").is_file():
        print("Run make run-ogro-test to package the app and restore its test asset.", file=sys.stderr)
        return 2

    run_id = uuid.uuid4().hex[:12]
    project = f"xide-ogro-{run_id}"
    values = compose_environment(run_id)
    env = os.environ.copy()
    env.update(values)
    result_code = 1
    client: subprocess.Popen[bytes] | None = None
    log_process: subprocess.Popen[str] | None = None
    with tempfile.TemporaryDirectory(prefix="xide-ogro-") as directory:
        env_file = Path(directory) / "compose.env"
        env_file.write_text("".join(f"{key}={value}\n" for key, value in values.items()), encoding="utf-8")
        env_file.chmod(0o600)
        compose = compose_command(env_file, project)
        try:
            ensure_ai_volume()
            subprocess.run(
                compose + ["up", "--build", "--detach", "--wait", "--wait-timeout", "1800",
                           "mysql", "server", "submit", "server-ai"],
                cwd=ROOT, env=env, check=True,
            )
            if not wait_for_worker(compose, env):
                raise RuntimeError("The isolated submit worker did not authenticate.")
            print(f"Waiting for the isolated AI model {values['OGRO_AI_MODEL']} "
                  f"(cache volume {values['OGRO_AI_VOLUME']}).")
            if not wait_for_ai(compose, env, values["OGRO_AI_MODEL"]):
                raise RuntimeError(f"The isolated AI model {values['OGRO_AI_MODEL']} did not become ready.")
            port = server_port(compose, env)
            if not wait_for_server(port):
                raise RuntimeError("The isolated Ogro server did not become ready.")

            provisioned = subprocess.run(
                compose + [
                    "exec", "-T", "mysql", "mysql", "--user=root",
                    f"--password={values['OGRO_DB_ROOT_PASSWORD']}", values["OGRO_DB_NAME"],
                ],
                cwd=ROOT, env=env, input=seed_sql(account), capture_output=True, text=True, check=True,
            )
            try:
                problem_id = int(provisioned.stdout.strip().splitlines()[-1])
            except (IndexError, ValueError) as error:
                raise RuntimeError("The isolated database did not return an Ogro problem ID.") from error
            log_process, logged_in = watch_login(compose, env)
            print(f"Ogro test at https://localhost:{port}/")
            print(f"Login: {account[1]} / {account[2]}")
            print("The exam starts after login. Close the client to remove its database and containers.")
            # Each run generates a new certificate for a random localhost port. Keep the
            # client's TOFU pins in this disposable directory so a pin saved by an earlier
            # run for a reused port cannot reject the new certificate.
            client_home = Path(directory) / "client-home"
            client_home.mkdir(parents=True, exist_ok=True)
            client = subprocess.Popen(
                client_command(shutil.which("java") or "java", client_home, port),
                cwd=ROOT,
                env={key: value for key, value in os.environ.items()
                     if not key.startswith(("OGRO_", "XIDE_OGRO_"))},
            )
            started = False
            while client.poll() is None:
                if not started and logged_in.wait(timeout=0.2):
                    start_competition(port, problem_id, account[3])
                    started = True
                time.sleep(0.1)
            result_code = client.wait()
        except KeyboardInterrupt:
            result_code = 130
        except (OSError, ValueError, RuntimeError, subprocess.CalledProcessError, urllib.error.URLError) as error:
            print(f"Ogro test failed: {error}", file=sys.stderr)
        finally:
            if client is not None and client.poll() is None:
                client.terminate()
                try:
                    client.wait(timeout=5)
                except subprocess.TimeoutExpired:
                    client.kill()
                    client.wait()
            if log_process is not None and log_process.poll() is None:
                log_process.terminate()
                try:
                    log_process.wait(timeout=5)
                except subprocess.TimeoutExpired:
                    log_process.kill()
                    log_process.wait()
            if not stop_stack(
                compose, env,
                (values["OGRO_SERVER_IMAGE"], values["OGRO_WORKER_IMAGE"], values["OGRO_AI_IMAGE"]),
            ):
                result_code = 1
    return result_code


def _sigterm(_signum: int, _frame: object) -> None:
    raise KeyboardInterrupt


if __name__ == "__main__":
    signal.signal(signal.SIGTERM, _sigterm)
    raise SystemExit(run_ai_review() if "--ai-review" in sys.argv else run())
