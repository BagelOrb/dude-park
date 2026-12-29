#!/usr/bin/env python3
"""Run a selection of the unit tests: by kind, by area, or both (docs/development/testing.md#choosing-tests).

Usage: scripts/run-tests.py all
       scripts/run-tests.py logic viewmodel           two kinds
       scripts/run-tests.py all in feature.map        a package and those below it
       scripts/run-tests.py logic in core.pins TripsTest
       scripts/run-tests.py none                      only compiles them
       scripts/run-tests.py --for-pr < body.md        what the "Tests:" line of a PR selects, as GitHub step outputs
"""

import glob
import os
import re
import sys

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
BASE = "com.bagelorb.dudepark."
TESTS = os.path.join(ROOT, "app", "src", "test", "java", *BASE.strip(".").split("."))
KINDS = ["logic", "viewmodel", "android", "database", "screen", "simulation"]  # TestKind.kt and app/build.gradle.kts have them too
AREA = re.compile(r"[a-z]\w*(\.[a-z]\w*)*|[A-Z]\w*")


def parse(text):
    """Return the (kinds, areas) of a selection such as `logic in core.pins`; raise ValueError when it isn't one."""
    words = [word for word in re.split(r"[\s,]+", text) if word]
    split = words.index("in") if "in" in words else len(words)
    kinds, areas = words[:split], words[split + 1 :]
    if kinds not in (["all"], ["none"]) and (not kinds or not set(kinds) <= set(KINDS)):
        raise ValueError(f"'{text}': start with all, none, or one or more of {', '.join(KINDS)}")
    if split < len(words) and (not areas or kinds == ["none"]):
        raise ValueError(f"'{text}': 'in' goes between kinds of tests and packages or classes")
    for area in areas:
        if not AREA.fullmatch(area):
            raise ValueError(f"'{area}' is not a package (core.pins) or class (TripsTest)")
    return kinds, areas


def unknown_areas(areas):
    """Return the areas without tests: Gradle itself only complains when none of them has any."""

    def exists(area):
        if area[0].islower():
            return os.path.isdir(os.path.join(TESTS, *area.split(".")))
        for path in glob.iglob(os.path.join(TESTS, "**", "*.kt"), recursive=True):
            with open(path, encoding="utf-8") as source:
                if re.search(rf"^(?:[^\s/*].* )?class {area}\b", source.read(), re.MULTILINE):
                    return True
        return False

    return [area for area in areas if not exists(area)]


def gradle_arguments(selection):
    """Return the Gradle task and options that run the selection."""
    kinds, areas = selection
    if kinds == ["none"]:
        return ["compileDebugUnitTestKotlin"]
    arguments = ["testDebugUnitTest"]
    if kinds != ["all"]:
        arguments.append("-Pkinds=" + ",".join(kinds))
    for area in areas:
        arguments += ["--tests", f"*.{area}" if area[0].isupper() else f"{BASE}{area}.*"]
    return arguments


def includes_real_tracks(selection):
    """Return whether the selection includes RealTracksTest, which has a CI job of its own."""
    kinds, areas = selection
    return bool({"all", "simulation"} & set(kinds)) and (not areas or bool({"scenario", "RealTracksTest"} & set(areas)))


def selection_in(body):
    """Return the selection on the `Tests:` line of a PR body, without the reason after a dash; `all` when it has none."""
    body = re.sub(r"<!--.*?-->|```.*?```", "", body, flags=re.DOTALL)
    line = re.search(r"^[-*\s]*Tests:[*]*(.*)$", body, re.MULTILINE)
    text = re.split(r"\s[-–—]+\s", line.group(1))[0] if line else ""
    return text.replace("`", "").strip() or "all"


def main():
    """Run the selection, or print it for CI."""
    arguments = sys.argv[1:]
    for_pr = arguments == ["--for-pr"]
    try:
        selection = parse(selection_in(sys.stdin.read()) if for_pr else " ".join(arguments))
    except ValueError as error:
        sys.exit(f"run-tests: {error}")
    unknown = unknown_areas(selection[1])
    if unknown:
        sys.exit(f"run-tests: no package or class with tests is called {', '.join(unknown)}")
    gradle = gradle_arguments(selection)
    if for_pr:
        print("gradle=" + " ".join(gradle))
        print("real_tracks=" + str(includes_real_tracks(selection)).lower())
        return
    os.chdir(ROOT)
    os.execv("./gradlew", ["./gradlew", *gradle])


if __name__ == "__main__":
    main()
