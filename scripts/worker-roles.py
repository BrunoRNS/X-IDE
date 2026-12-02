#!/usr/bin/env python3
"""Detect the worker feature roles present in a checkout.

The branch split keeps one Dockerfile and one CI workflow. This helper lets CI
build exactly the roles that exist on the current branch instead of assuming
that every feature is present.

Usage:
  python3 scripts/worker-roles.py --detected     # core test debug submit
  python3 scripts/worker-roles.py --submit-roles # all, or test,debug,...
  python3 scripts/worker-roles.py --features     # test debug submit
"""

from __future__ import annotations

import argparse
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent

FEATURES = {
    "test": "submit/src/main/java/org/xide/websocket/TestPort.java",
    "debug": "submit/src/main/java/org/xide/websocket/DebugPort.java",
    "submit": "submit/src/main/java/org/xide/websocket/SubmitPort.java",
}


def feature_roles() -> list[str]:
    return [role for role, marker in FEATURES.items() if (ROOT / marker).is_file()]


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    group = parser.add_mutually_exclusive_group()
    group.add_argument("--detected", action="store_true", help="print image roles including core")
    group.add_argument("--features", action="store_true", help="print feature roles only")
    group.add_argument("--submit-roles", action="store_true", help="print the SUBMIT_ROLES value")
    args = parser.parse_args()

    features = feature_roles()
    if args.features:
        print(" ".join(features))
    elif args.submit_roles:
        print("all" if len(features) == len(FEATURES) else (",".join(features) or "core"))
    else:
        print(" ".join(["core", *features]))
    return 0


if __name__ == "__main__":
    sys.exit(main())
