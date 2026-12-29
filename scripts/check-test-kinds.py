#!/usr/bin/env python3
"""Fail if a test class doesn't have exactly one kind, `@Category(TestKind.…::class)`, or has the wrong one.

The kinds are described in docs/development/testing.md#kinds-of-tests. Except for `Simulation`, which is chosen by hand,
the source tells which one a class is.
"""

import os
import re
import sys

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
TESTS = os.path.join(ROOT, "app", "src", "test", "java")
CLASS = re.compile(r"^(?:@\w+(?:\([^)\n]*\))? )*(?:[a-z]+ )*class (\w+)", re.MULTILINE)
KIND = re.compile(r"\bTestKind\.(\w+)::class")
SCREEN = re.compile(r"\bComposeHost\b|\bsetContent\b")
DATABASE = re.compile(r"\bRoom\b|\bSQLiteDatabase\b|\bMigrationTestHelper\b|^import androidx\.room\.", re.MULTILINE)


def allowed_kinds(name, annotations, code):
    """Return the kinds a test class may have, the most likely one first."""
    if "RobolectricTestRunner::class" not in annotations:
        return ["ViewModel" if "ViewModel" in name else "Logic", "Simulation"]
    if SCREEN.search(code):
        return ["Screen"]
    return ["Database" if DATABASE.search(code) else "Android"]


def test_classes(text):
    """Yield (name, annotations, code) of every top-level class with tests; the code includes the file's imports."""
    imports = "\n".join(re.findall(r"^import .*$", text, re.MULTILINE))
    matches = list(CLASS.finditer(text))
    for index, match in enumerate(matches):
        previous = text[: match.start()]
        annotations = previous[previous.rfind("\n}\n") + 1 :]
        body = text[match.start() : matches[index + 1].start() if index + 1 < len(matches) else len(text)]
        if re.search(r"^\s+@Test\b", body, re.MULTILINE):
            yield match.group(1), re.sub(r"^import .*$", "", annotations, flags=re.MULTILINE), imports + "\n" + body


def check(files):
    """Return the problems in `files`, an iterable of (path, source text)."""
    problems = []
    for path, text in files:
        for name, annotations, code in test_classes(text):
            kinds, allowed = KIND.findall(annotations), allowed_kinds(name, annotations, code)
            if len(kinds) != 1 or kinds[0] not in allowed:
                found = ", ".join(kinds) or "none"
                problems.append(f"{path}: {name} needs @Category(TestKind.{' or '.join(allowed)}::class), has {found}")
    return problems


def test_sources():
    """Yield (path, text) of every Kotlin file with tests or test helpers."""
    for base, _, names in os.walk(TESTS):
        for name in sorted(names):
            if name.endswith(".kt"):
                path = os.path.join(base, name)
                with open(path, encoding="utf-8") as source:
                    yield os.path.relpath(path, ROOT), source.read()


def main():
    """Print the problems and exit 1 if there are any."""
    files = list(test_sources())
    if not files:
        sys.exit(f"no Kotlin files under {TESTS}")
    problems = check(files)
    for problem in problems:
        print(problem)
    sys.exit(1 if problems else 0)


if __name__ == "__main__":
    main()
