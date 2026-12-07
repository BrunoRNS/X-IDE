#!/usr/bin/env python3
"""Run the Ogro development exam in a disposable, isolated Docker project."""

from __future__ import annotations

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
    }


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


def stop_stack(compose: list[str], env: Mapping[str, str], images: tuple[str, str]) -> bool:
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
            subprocess.run(
                compose + ["up", "--build", "--detach", "--wait", "--wait-timeout", "1800",
                           "mysql", "server", "submit"],
                cwd=ROOT, env=env, check=True,
            )
            if not wait_for_worker(compose, env):
                raise RuntimeError("The isolated submit worker did not authenticate.")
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
            client = subprocess.Popen(
                [
                    shutil.which("java") or "java", "-Dxide.dev.mode=true", "-jar", str(CLIENT_JAR),
                    "--endpoint", f"wss://localhost:{port}/ws/socket", "/develop/ping", "--message", "ping",
                ],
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
                compose, env, (values["OGRO_SERVER_IMAGE"], values["OGRO_WORKER_IMAGE"]),
            ):
                result_code = 1
    return result_code


def _sigterm(_signum: int, _frame: object) -> None:
    raise KeyboardInterrupt


if __name__ == "__main__":
    signal.signal(signal.SIGTERM, _sigterm)
    raise SystemExit(run())
