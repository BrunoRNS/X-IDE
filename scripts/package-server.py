#!/usr/bin/env python3
"""Build the X-IDE server release bundles.

The launchers (``run.sh``/``run.cmd``) pull the required images from the
registry and start the stack with Docker Compose, so no image archives are
bundled. Six bundles are produced:

  xide-server-full-<version>.zip      server + Ollama + MySQL + submit worker
  xide-server-site-<version>.zip      HTTP site only (database is external)
  xide-server-server-<version>.zip    pure server (Java + Nginx, DB via .env)
  xide-server-ai-<version>.zip        Ollama service
  xide-server-database-<version>.zip  standalone MySQL 8.4
  xide-server-submit-<version>.zip    standalone submit worker for a remote server

Each ZIP contains ``compose.yaml``, the launchers, ``.env.example`` and a
README. Images come from:

  server   ${XIDE_SERVER_IMAGE:-seuuser/xide:latest}   (Docker Hub)
  ai       ${XIDE_AI_IMAGE:-ollama/ollama:latest}      (public)
  database ${XIDE_DB_IMAGE:-mysql:8.4}                 (public)
  submit   ${XIDE_SUBMIT_IMAGE:-<owner>/xide-submit:latest} (registry)

Use ``--compile-launchers`` to compile ``run.sh``/``run.cmd`` into standalone
``xide-<variant>`` executables (Linux/macOS via ``shc``, Windows ``.exe`` via
NSIS). This mode does not require Docker to be running, only the build tools.
"""

from __future__ import annotations

import argparse
import hashlib
import shutil
import subprocess
import sys
import zipfile
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
RELEASE = ROOT / "infra" / "release"

VARIANTS = ("full", "site", "server", "ai", "database", "submit")
TARGET_OSES = ("linux", "macos", "windows")

BUNDLE_COMPOSE = {
    "full": "compose.full.yaml",
    "site": "compose.site.yaml",
    "server": "compose.server.yaml",
    "ai": "compose.ai.yaml",
    "database": "compose.database.yaml",
    "submit": "compose.submit.yaml",
}

BUNDLE_README = {
    "full": "README.full.md",
    "site": "README.site.md",
    "server": "README.server.md",
    "ai": "README.ai.md",
    "database": "README.database.md",
    "submit": "README.submit.md",
}

# Docker builder images used to cross-compile launchers when the host lacks the
# native toolchain. Linux ships ``shc``; Windows ships NSIS (``makensis``).
LAUNCHER_BUILDERS = {
    "linux": {
        "image": "xide-launcher-linux:local",
        "dockerfile": "infra/Dockerfile.launcher-linux",
    },
    "windows": {
        "image": "xide-launcher-windows:local",
        "dockerfile": "infra/Dockerfile.launcher-windows",
    },
}


def run(cmd: list[object], cwd: Path | None = None) -> None:
    print("+ " + " ".join(str(part) for part in cmd), flush=True)
    subprocess.run([str(part) for part in cmd], cwd=cwd, check=True)


def project_version() -> str:
    version_file = ROOT / "VERSION"
    if version_file.is_file():
        value = version_file.read_text(encoding="utf-8").strip()
        if value:
            return value
    return "v0.0.0"


def safe_version(value: str) -> str:
    value = (value or "v0.0.0").strip()
    if value[:1] in ("v", "V"):
        value = "v" + value[1:]
    elif value[:1].isdigit():
        value = "v" + value
    import re

    return re.sub(r"[^0-9A-Za-z._+-]", "-", value) or "v0.0.0"


def host_os() -> str:
    if sys.platform.startswith("linux"):
        return "linux"
    if sys.platform == "darwin":
        return "macos"
    if sys.platform == "win32":
        return "windows"
    raise SystemExit(f"unsupported host operating system: {sys.platform}")


def parse_targets(value: str) -> list[str]:
    normalized = (value or "all").strip().lower()
    if normalized in ("all", ""):
        return list(TARGET_OSES)
    targets = [part.strip() for part in normalized.split(",") if part.strip()]
    invalid = [target for target in targets if target not in TARGET_OSES]
    if invalid:
        raise SystemExit(
            f"unknown target OS: {', '.join(invalid)} "
            f"(choose from {', '.join(TARGET_OSES)})"
        )
    return targets


def ensure_builder_image(os_name: str) -> str:
    spec = LAUNCHER_BUILDERS[os_name]
    image = spec["image"]
    probe = subprocess.run(["docker", "image", "inspect", image], capture_output=True)
    if probe.returncode != 0:
        run(
            ["docker", "build", "--tag", image, "--file", spec["dockerfile"], "."],
            cwd=ROOT,
        )
    return image


def compile_shc(script: Path, target: Path, os_name: str) -> None:
    if target.exists():
        target.unlink()
    host_shc = shutil.which("shc")
    if os_name == host_os() and host_shc is not None:
        run([host_shc, "-f", str(script), "-o", str(target)])
    else:
        image = ensure_builder_image(os_name)
        rel_script = script.resolve().relative_to(ROOT.resolve())
        rel_target = target.resolve().relative_to(ROOT.resolve())
        run(
            [
                "docker", "run", "--rm",
                "-v", f"{ROOT.resolve()}:/work", "-w", "/work",
                image, "-f", str(rel_script), "-o", str(rel_target),
            ]
        )
    target.chmod(0o755)


def build_windows_exe(script: Path, target: Path) -> None:
    if target.exists():
        target.unlink()
    output_dir = target.parent
    staged_cmd = output_dir / script.name
    shutil.copy2(script, staged_cmd)
    nsi = output_dir / (target.stem + ".nsi")
    nsi.write_text(
        "\n".join(
            [
                f'OutFile "{target.name}"',
                "SilentInstall silent",
                "RequestExecutionLevel user",
                "Section",
                'SetOutPath "$EXEDIR"',
                f'File /oname={script.name} "{script.name}"',
                f'ExecWait \'"$SYSDIR\\\\cmd.exe" /C "$EXEDIR\\\\{script.name}"\'',
                f'Delete "$EXEDIR\\{script.name}"',
                "SectionEnd",
                "",
            ]
        ),
        encoding="utf-8",
    )
    makensis = shutil.which("makensis")
    try:
        if makensis is not None:
            run([makensis, nsi.name], cwd=output_dir)
        else:
            image = ensure_builder_image("windows")
            run(
                [
                    "docker", "run", "--rm",
                    "-v", f"{output_dir.resolve()}:/out", "-w", "/out",
                    image, nsi.name,
                ]
            )
    finally:
        if nsi.exists():
            nsi.unlink()
        if staged_cmd.exists():
            staged_cmd.unlink()
    if not target.is_file():
        raise SystemExit(f"Windows launcher was not produced: {target}")


def compile_launcher(script: Path, target: Path, os_name: str) -> None:
    if os_name == "windows":
        build_windows_exe(script, target)
        print(f"launcher: {target}")
        return
    if os_name == "macos" and host_os() != "macos":
        # A Mach-O binary needs the macOS SDK; ship the shell script instead.
        if target.exists():
            target.unlink()
        shutil.copy2(script, target)
        target.chmod(0o755)
        print(f"launcher: {target} (uncompiled; build on macOS for a native binary)")
        return
    compile_shc(script, target, os_name)
    print(f"launcher: {target}")


def build_launchers(output_dir: Path, targets: list[str]) -> None:
    run_sh = RELEASE / "run.sh"
    run_cmd = RELEASE / "run.cmd"
    built = 0
    for os_name in targets:
        script = run_cmd if os_name == "windows" else run_sh
        suffix = ".exe" if os_name == "windows" else (".sh" if os_name == "macos" else "")
        for variant in VARIANTS:
            target = output_dir / f"xide-{variant}{suffix}"
            compile_launcher(script, target, os_name)
            built += 1
    if built == 0:
        raise SystemExit("no launchers were compiled")


def make_zip(stage: Path, archive: Path) -> None:
    with zipfile.ZipFile(archive, "w") as bundle:
        for path in sorted(stage.rglob("*")):
            if not path.is_file():
                continue
            arcname = path.relative_to(stage).as_posix()
            info = zipfile.ZipInfo.from_file(path, arcname)
            info.compress_type = zipfile.ZIP_DEFLATED
            info.external_attr = (0o755 if path.suffix in (".sh", "") else 0o644) << 16
            with path.open("rb") as source, bundle.open(info, "w") as target:
                shutil.copyfileobj(source, target)


def write_checksum(path: Path) -> None:
    digest = hashlib.sha256()
    with path.open("rb") as source:
        for chunk in iter(lambda: source.read(1024 * 1024), b""):
            digest.update(chunk)
    checksum = path.with_name(path.name + ".sha256")
    checksum.write_text(f"{digest.hexdigest()}  {path.name}\n", encoding="utf-8")
    print(f"sha256: {checksum}")


def stage_bundle(variant: str, version: str, stage: Path) -> None:
    shutil.copy2(RELEASE / BUNDLE_COMPOSE[variant], stage / "compose.yaml")
    for name in ("run.sh", "run.cmd", "run.ps1", ".env.example"):
        shutil.copy2(RELEASE / name, stage / name)
    readme = (RELEASE / BUNDLE_README[variant]).read_text(encoding="utf-8")
    (stage / "README.md").write_text(
        readme.replace("__VERSION__", version), encoding="utf-8"
    )


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument(
        "--variant", choices=[*VARIANTS, "all"], default="all",
        help="bundle to build (default: all)",
    )
    parser.add_argument("--version", default=project_version(), help="release version")
    parser.add_argument(
        "--platforms",
        default="",
        help="accepted for backwards compatibility (images are pulled, not bundled)",
    )
    parser.add_argument("--output-dir", default="dist", help="bundle output directory")
    parser.add_argument(
        "--compile-launchers", action="store_true",
        help="compile run.sh/run.cmd into xide-<variant> and exit",
    )
    parser.add_argument(
        "--target-os", default="all",
        help="target OSes for --compile-launchers: linux,macos,windows,all (default: all)",
    )
    args = parser.parse_args()

    out_dir = Path(args.output_dir)
    if not out_dir.is_absolute():
        out_dir = ROOT / out_dir
    out_dir.mkdir(parents=True, exist_ok=True)

    if args.compile_launchers:
        build_launchers(out_dir, parse_targets(args.target_os))
        return

    variants = VARIANTS if args.variant == "all" else (args.variant,)
    version = safe_version(args.version)
    for variant in variants:
        stage = out_dir / f".stage-{variant}"
        if stage.exists():
            shutil.rmtree(stage)
        stage.mkdir(parents=True)
        stage_bundle(variant, version, stage)
        archive = out_dir / f"xide-server-{variant}-{version}.zip"
        if archive.exists():
            archive.unlink()
        make_zip(stage, archive)
        shutil.rmtree(stage)
        write_checksum(archive)
        print(f"bundle: {archive}")


if __name__ == "__main__":
    main()