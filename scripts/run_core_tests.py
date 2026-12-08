#!/usr/bin/env python3
"""Compile and run the dependency-free Java 17 core test suite."""

from __future__ import annotations

import shutil
import subprocess
import sys
import tempfile
from pathlib import Path


ROOT = Path(__file__).resolve().parents[1]
JAVA_ROOTS = (
    ROOT / "core" / "src" / "main" / "java",
    ROOT / "core" / "src" / "test" / "java",
)
MAIN_CLASS = "com.btvolumetuner.core.CoreTestSuite"


def main() -> int:
    javac = shutil.which("javac")
    java = shutil.which("java")
    if javac is None or java is None:
        missing = ", ".join(name for name, path in (("javac", javac), ("java", java)) if path is None)
        print(f"Error: required Java 17 tool(s) not found on PATH: {missing}", file=sys.stderr)
        return 2

    sources = sorted(
        (source for source_root in JAVA_ROOTS if source_root.is_dir() for source in source_root.rglob("*.java")),
        key=lambda path: path.as_posix(),
    )
    if not sources:
        print("Error: no Java sources found under core/src/main/java or core/src/test/java", file=sys.stderr)
        return 2

    with tempfile.TemporaryDirectory(prefix="bt-volume-tuner-core-") as temporary_directory:
        classes_directory = Path(temporary_directory) / "classes"
        classes_directory.mkdir()
        compile_command = [javac, "--release", "17", "-encoding", "UTF-8", "-d", str(classes_directory)]
        compile_command.extend(str(source) for source in sources)

        print(f"Compiling {len(sources)} Java source file(s) with --release 17...", flush=True)
        compile_result = subprocess.run(compile_command, cwd=ROOT, check=False)
        if compile_result.returncode != 0:
            print(f"Error: javac exited with status {compile_result.returncode}", file=sys.stderr)
            return compile_result.returncode or 1

        print("Running core test suite...", flush=True)
        test_result = subprocess.run(
            [java, "-cp", str(classes_directory), MAIN_CLASS],
            cwd=ROOT,
            check=False,
        )
        if test_result.returncode != 0:
            print(f"Error: CoreTestSuite exited with status {test_result.returncode}", file=sys.stderr)
        return test_result.returncode


if __name__ == "__main__":
    raise SystemExit(main())
