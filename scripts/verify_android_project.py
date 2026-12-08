#!/usr/bin/env python3
"""Deterministically validate the Android project scaffold and staged source layout."""

from __future__ import annotations

import argparse
import re
import sys
from pathlib import Path
from typing import Iterable


ROOT = Path(__file__).resolve().parents[1]
STAGES = ("scaffold", "audio", "service", "full")


class VerificationError(Exception):
    """Raised when a required project file or setting is missing."""


def require_file(relative_path: str) -> Path:
    path = ROOT / relative_path
    if not path.is_file():
        raise VerificationError(f"Missing required file: {relative_path}")
    return path


def require_directory(relative_path: str) -> Path:
    path = ROOT / relative_path
    if not path.is_dir():
        raise VerificationError(f"Missing required directory: {relative_path}")
    return path


def require_patterns(path: Path, checks: Iterable[tuple[str, str]]) -> None:
    content = path.read_text(encoding="utf-8-sig")
    for label, pattern in checks:
        if re.search(pattern, content, flags=re.IGNORECASE | re.MULTILINE) is None:
            raise VerificationError(f"{path.relative_to(ROOT)} does not define {label}")


def java_sources(relative_root: str) -> list[Path]:
    source_root = ROOT / relative_root
    if not source_root.is_dir():
        return []
    return sorted(source_root.rglob("*.java"), key=lambda path: path.as_posix())


def verify_scaffold() -> None:
    required_files = (
        ".gitignore",
        "settings.gradle",
        "build.gradle",
        "gradle.properties",
        "gradle/wrapper/gradle-wrapper.properties",
        "core/build.gradle",
        "app/build.gradle",
        "app/proguard-rules.pro",
        "core/src/test/java/com/btvolumetuner/core/TestAssert.java",
        "core/src/test/java/com/btvolumetuner/core/CoreTestSuite.java",
        "scripts/run_core_tests.py",
    )
    files = {relative: require_file(relative) for relative in required_files}

    require_directory("core")
    require_directory("core/src")
    require_directory("core/src/test/java/com/btvolumetuner/core")
    require_directory("app")
    require_directory("gradle/wrapper")
    require_directory("scripts")

    require_patterns(files["settings.gradle"], (
        ("the :core and :app modules", r"include\s+['\"]:core['\"]\s*,\s*['\"]:app['\"]"),
        ("the Google plugin repository", r"google\(\)"),
        ("the Maven Central plugin repository", r"mavenCentral\(\)"),
    ))
    require_patterns(files["build.gradle"], (
        ("Android Gradle Plugin 8.5.x", r"id\s+['\"]com\.android\.application['\"]\s+version\s+['\"]8\.5(?:\.\d+)?['\"]\s+apply\s+false"),
    ))
    require_patterns(files["gradle/wrapper/gradle-wrapper.properties"], (
        ("Gradle 8.7 wrapper distribution", r"distributionUrl=.*gradle-8\.7-(?:bin|all)\.zip"),
    ))
    require_patterns(files["core/build.gradle"], (
        ("the java-library plugin", r"id\s+['\"]java-library['\"]"),
        ("Java 17 compilation", r"(?:JavaLanguageVersion\.of\(17\)|options\.release\s*=\s*17)"),
    ))
    require_patterns(files["app/build.gradle"], (
        ("the Android application plugin", r"id\s+['\"]com\.android\.application['\"]"),
        ("compileSdk 34", r"compileSdk\s*(?:=\s*)?34\b"),
        ("minSdk 26", r"minSdk\s*(?:=\s*)?26\b"),
        ("targetSdk 34", r"targetSdk\s*(?:=\s*)?34\b"),
        ("Java 17 source and target compatibility", r"sourceCompatibility\s+JavaVersion\.VERSION_17[\s\S]*targetCompatibility\s+JavaVersion\.VERSION_17"),
        ("a dependency on project(':core')", r"implementation\s+project\(['\"]:core['\"]\)"),
    ))
    require_patterns(files[".gitignore"], (
        ("Gradle build output exclusions", r"(?:^|/)build/"),
        (".gradle exclusion", r"^\.gradle/$"),
        ("local.properties exclusion", r"^local\.properties$"),
        ("IDE file exclusions", r"^\.idea/$"),
        ("compiled .class exclusion", r"^\*\.class$"),
    ))


def verify_stage(stage: str) -> None:
    verify_scaffold()
    if stage in ("audio", "full"):
        if not java_sources("core/src/main/java"):
            raise VerificationError("Audio stage requires Java source under core/src/main/java")
    if stage in ("service", "full"):
        if not java_sources("app/src/main/java"):
            raise VerificationError("Service stage requires Java source under app/src/main/java")


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--stage", choices=STAGES, default="scaffold", help="verification milestone (default: scaffold)")
    args = parser.parse_args()

    try:
        verify_stage(args.stage)
    except (OSError, VerificationError) as error:
        print(f"Android project verification failed: {error}", file=sys.stderr)
        return 1

    print(f"Android project verification passed (stage: {args.stage}).")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
