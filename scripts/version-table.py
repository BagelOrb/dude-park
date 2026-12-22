#!/usr/bin/env python3
"""Regenerate docs/development/versions.md from `git log --first-parent main`.

Usage: python3 scripts/version-table.py [--check] [--ref <ref>]

--check  write nothing; exit 1 if the file differs from what would be generated.
--ref    the history to list (default: origin/main if it exists, else main).

Needs the full history, so don't run it in a shallow CI checkout; CI only runs
the unit test (scripts/test_version_table.py).
"""

import argparse
import os
import re
import subprocess
import sys

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
OUTPUT = os.path.join(ROOT, "docs", "development", "versions.md")
EPOCH = 1735689600  # 2025-01-01T00:00:00Z
GRADLE_FILE = "app/build.gradle.kts"
DATABASE_FILE = "app/src/main/java/com/bagelorb/dudepark/core/database/DudeParkDatabase.kt"

INTRO = """# Versions

Every commit on `main` with its app version code and the database version it
uses (see [data](../design/data.md)). Newest first.

- **Version code** = the commit's committer time in whole minutes since
  2025-01-01T00:00Z, so every later build has a higher code. Committer time can
  go backwards (clock skew, rebases): a code that isn't higher than the one
  before it is marked ⚠ (and warned about on stderr by the generator).
- **Version name** = `0.2-<commit>`.
- The table is regenerated in every PR with `python3 scripts/version-table.py`
  (it lists `main` up to the PR's base; the PR's own squash commit appears in
  the next PR). `python3 scripts/version-table.py --check` verifies it.
  A commit whose `app/build.gradle.kts` sets a literal `versionCode` (all
  commits before T4) shows that number instead.

| Date | Version code | Commit | DB version | Change |
|------|-------------:|--------|-----------:|--------|
"""


def version_code(commit_time):
    """Whole minutes between 2025-01-01T00:00Z and the commit's committer time (unix seconds)."""
    return (commit_time - EPOCH) // 60


def literal_version_code(gradle_source):
    """The number in `versionCode = <n>` of a build file, or None if it's computed."""
    match = re.search(r"^\s*versionCode\s*=\s*(\d+)\s*$", gradle_source or "", re.MULTILINE)
    return int(match.group(1)) if match else None


def database_version(database_source):
    """The Room database version in DudeParkDatabase.kt, or None if unknown."""
    if database_source is None:
        return None
    match = re.search(r"\bversion\s*=\s*(\d+)", database_source)
    if not match:
        match = re.search(r"\bconst\s+val\s+VERSION\s*=\s*(\d+)", database_source)
    return int(match.group(1)) if match else None


def flag_decreases(rows):
    """rows: newest-first (code, is_literal). True where the code isn't greater than the older row's.

    An older commit with a literal 1 (the pre-T4 placeholder) is exempt.
    """
    flags = []
    for i, (code, _) in enumerate(rows):
        if i + 1 >= len(rows):
            flags.append(False)
            continue
        older_code, older_literal = rows[i + 1]
        flags.append(not (older_literal and older_code == 1) and code <= older_code)
    return flags


def git(*args, check=True):
    result = subprocess.run(["git", "-C", ROOT, *args], capture_output=True, text=True)
    if check and result.returncode != 0:
        sys.exit(f"git {' '.join(args)} failed: {result.stderr.strip()}")
    return result


def file_at(sha, path):
    result = git("show", f"{sha}:{path}", check=False)
    return result.stdout if result.returncode == 0 else None


def default_ref():
    return "origin/main" if git("rev-parse", "--verify", "-q", "origin/main", check=False).returncode == 0 else "main"


def collect(ref):
    log = git("log", "--first-parent", "--format=%H%x09%ct%x09%cs%x09%s", ref).stdout
    commits = []
    for line in log.splitlines():
        sha, committed, date, subject = line.split("\t", 3)
        literal = literal_version_code(file_at(sha, GRADLE_FILE))
        code = literal if literal is not None else version_code(int(committed))
        commits.append((sha[:7], date, code, literal is not None, database_version(file_at(sha, DATABASE_FILE)), subject))
    return commits


def render(commits):
    flags = flag_decreases([(code, literal) for _, _, code, literal, _, _ in commits])
    lines = [INTRO.rstrip("\n")]
    for (sha, date, code, _, db, subject), flagged in zip(commits, flags, strict=True):
        if flagged:
            print(f"warning: version code of {sha} ({code}) is not greater than the one before it", file=sys.stderr)
        lines.append(f"| {date} | {code}{' ⚠' if flagged else ''} | `{sha}` | {db if db is not None else '—'} | {subject} |")
    return "\n".join(lines) + "\n"


def main():
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("--check", action="store_true", help="exit 1 if versions.md is out of date")
    parser.add_argument("--ref", default=None)
    args = parser.parse_args()

    content = render(collect(args.ref or default_ref()))
    if args.check:
        current = open(OUTPUT, encoding="utf-8").read() if os.path.exists(OUTPUT) else ""
        if current != content:
            sys.exit("docs/development/versions.md is out of date: run python3 scripts/version-table.py")
        return
    with open(OUTPUT, "w", encoding="utf-8") as f:
        f.write(content)


if __name__ == "__main__":
    main()
