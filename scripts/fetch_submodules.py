#!/usr/bin/env python3
"""Fetch only the pinned runtime submodules for recharged/ without cloning recharged itself."""
from __future__ import annotations

import json
from pathlib import Path
import shutil
import subprocess
import sys
import tempfile
import time

REPO = Path("recharged").resolve()
PINS_FILE = REPO / "recharged_pins.json"

RUNTIME = (
    "extern/mscharged-decomp", "extern/nod", "extern/corrosion",
    "extern/sdl", "extern/imgui", "extern/libusb",
    "extern/aurora", "extern/dawn", "extern/fmt", "extern/xxhash",
    "extern/tracy", "extern/zlib-ng", "extern/libpng", "extern/freetype",
    "extern/sqlite", "extern/zstd", "extern/abseil-cpp",
)
DAWN_SUBS = (
    "third_party/abseil-cpp", "third_party/jinja2", "third_party/markupsafe",
    "third_party/spirv-headers/src", "third_party/spirv-tools/src",
    "third_party/vulkan-headers/src", "third_party/vulkan-utility-libraries/src",
)
RETRY_DELAYS = (10, 30, 60)
# Sumber asli Recharged. CMake ikut mengompilasi file di tests/diagnostics,
# jadi tests/ diambil dari commit yang sama dengan isi recharged/.
UPSTREAM_URL = "https://github.com/previouslevelgames/recharged.git"
UPSTREAM_COMMIT = "16f5ff41568f6d97f5b7d384be832187da3e70ab"


def run(*cmd: str, cwd: Path | None = None) -> None:
    subprocess.run(cmd, cwd=cwd, check=True)


def fetch_at_commit(target: Path, url: str, commit: str) -> None:
    if (target / ".git").exists():
        head = subprocess.run(
            ["git", "-C", str(target), "rev-parse", "HEAD"],
            capture_output=True, text=True,
        )
        if head.returncode == 0 and head.stdout.strip() == commit:
            print(f"[ok] {target.relative_to(REPO)} already at {commit[:12]}")
            return
    target.mkdir(parents=True, exist_ok=True)
    if not (target / ".git").exists():
        run("git", "-C", str(target), "init", "-q")
        run("git", "-C", str(target), "remote", "add", "origin", url)
    print(f"[fetch] {target.relative_to(REPO)} <- {url} @ {commit[:12]}")
    for attempt, delay in enumerate((0, *RETRY_DELAYS), start=1):
        if delay:
            time.sleep(delay)
        try:
            run("git", "-C", str(target), "fetch", "--depth", "1", "origin", commit)
            run("git", "-C", str(target), "checkout", "-q", "FETCH_HEAD")
            return
        except subprocess.CalledProcessError:
            if attempt > len(RETRY_DELAYS):
                raise
            print(f"[retry {attempt}] {target.relative_to(REPO)} failed, waiting...")


def fetch_tests() -> None:
    target = REPO / "tests"
    if (target / "diagnostics").is_dir():
        print("[ok] tests/ sudah ada")
        return
    with tempfile.TemporaryDirectory() as temp:
        checkout = Path(temp)
        run("git", "-C", str(checkout), "init", "-q")
        run("git", "-C", str(checkout), "remote", "add", "origin", UPSTREAM_URL)
        print(f"[fetch] tests/ <- {UPSTREAM_URL} @ {UPSTREAM_COMMIT[:12]}")
        run("git", "-C", str(checkout), "fetch", "--depth", "1", "origin", UPSTREAM_COMMIT)
        run("git", "-C", str(checkout), "checkout", "-q", "FETCH_HEAD", "--", "tests")
        shutil.copytree(checkout / "tests", target, dirs_exist_ok=True)


def record_pins() -> None:
    """Catat tiap library sebagai pin submodule di index git.

    tools/prepare_sources.py membaca versi dari index, sedangkan folder yang
    di-upload biasa tidak punya catatan itu. Hanya index di runner yang berubah.
    """
    prefix = subprocess.run(
        ["git", "-C", str(REPO), "rev-parse", "--show-prefix"],
        capture_output=True, text=True, check=True,
    ).stdout.strip()
    pins = json.loads(PINS_FILE.read_text())
    for rel in RUNTIME:
        run("git", "-C", str(REPO), "update-index", "--add", "--cacheinfo",
            f"160000,{pins[rel]['commit']},{prefix}{rel}")
    print(f"[pins] {len(RUNTIME)} pin submodule dicatat")


def main() -> int:
    if not PINS_FILE.is_file():
        print(f"ERROR: {PINS_FILE} not found", file=sys.stderr)
        return 1
    fetch_tests()
    pins = json.loads(PINS_FILE.read_text())
    for rel in RUNTIME:
        if rel not in pins:
            raise KeyError(f"Missing pin for {rel} in {PINS_FILE}")
        info = pins[rel]
        fetch_at_commit(REPO / rel, info["url"], info["commit"])

    # FreeType punya satu submodule di dalamnya yang juga diperiksa saat build.
    run("git", "-C", str(REPO / "extern/freetype"), "submodule", "update",
        "--init", "--depth", "1", "--", "subprojects/dlg")
    record_pins()

    dawn = REPO / "extern/dawn"
    print("[fetch] Dawn third_party submodules...")
    for attempt, delay in enumerate((0, *RETRY_DELAYS), start=1):
        if delay:
            time.sleep(delay)
        try:
            run(
                "git", "-C", str(dawn), "-c", "submodule.recurse=false",
                "submodule", "update", "--init", "--checkout", "--depth", "1",
                "--", *DAWN_SUBS,
            )
            return 0
        except subprocess.CalledProcessError:
            if attempt > len(RETRY_DELAYS):
                raise
            print(f"[retry {attempt}] dawn submodules failed, waiting...")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
