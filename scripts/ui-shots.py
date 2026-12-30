#!/usr/bin/env python3
"""Make pictures of the app's screens and list what to check on them (docs/development/ui-shots.md).

Usage: scripts/ui-shots.py                          every screen that a test shoots
       scripts/ui-shots.py HomeContentTest          only those of a test class or package (feature.map)
       scripts/ui-shots.py --looks light,dark,large HomeContentTest

Writes app/build/ui-shots/<look>/<name>.png, <name>.annotated.png and <name>.uitree.json.
"""

import argparse
import glob
import json
import os
import shutil
import subprocess
import sys

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
SHOTS = os.path.join(ROOT, "app", "build", "ui-shots")
LOOKS = ["light", "dark", "large"]  # Screenshots.kt has them too
PIXELS_PER_DP = 2  # the tests that shoot are @Config(xhdpi)
# Material draws a chip or switch 32 dp high and makes 48 dp around it react; the tree has only what is drawn.
SMALLEST_DRAWN_DP = 32


def nodes(node):
    """Yield the node and all below it."""
    yield node
    for child in node.get("children", []):
        yield from nodes(child)


def name_of(node):
    """Return what a screen reader says for the node: its own texts and those below it, or an empty string."""
    said = []
    for each in nodes(node):
        properties = each.get("properties", {})
        said += [properties[key].strip("[]") for key in ("ContentDescription", "Text", "EditableText") if key in properties]
    return " ".join(text for text in said if text)


def findings(tree):
    """Return what is suspect in a UI tree, one line each: pressable elements without a name, or drawn small."""
    lines = []
    _, _, window_width, window_height = tree["root"]["bounds"]
    for node in nodes(tree["root"]):
        left, top, right, bottom = node["bounds"]
        if "OnClick" not in node.get("actions", []) or right <= left or bottom <= top:
            continue
        name = name_of(node)
        # A nameless button inside another element has no number, so say where it is.
        label = f"#{node['n']} {name[:40]!r}" if "n" in node else f"{name[:40]!r} at {node['bounds']}"
        if not name:
            lines.append(f"{label}: a screen reader has nothing to say for it")
        width, height = (right - left) / PIXELS_PER_DP, (bottom - top) / PIXELS_PER_DP
        # What touches the edge of the window may be cut off by it, as in a list that scrolls.
        is_narrow = width < SMALLEST_DRAWN_DP and left > 0 and right < window_width
        is_low = height < SMALLEST_DRAWN_DP and top > 0 and bottom < window_height
        if is_narrow or is_low:
            lines.append(f"{label}: drawn {width:g} x {height:g} dp; is what reacts to a finger 48 dp?")
    return lines


def looks(text):
    """Return the looks in `light,dark`; raise ValueError when one is unknown."""
    chosen = text.split(",")
    if not set(chosen) <= set(LOOKS):
        raise ValueError(text)
    return chosen


def shoot(look, areas):
    """Run the tests that shoot, in one look; return whether they passed."""
    folder = os.path.join(SHOTS, look)
    shutil.rmtree(folder, ignore_errors=True)
    os.makedirs(folder)
    command = ["./gradlew", "testDebugUnitTest", "--rerun", "-q", "-Pkinds=screen,android"]
    for area in areas:
        command += ["--tests", f"*.{area}" if area[0].isupper() else f"com.bagelorb.dudepark.{area}.*"]
    environment = {**os.environ, "DUDEPARK_SHOTS": folder, "DUDEPARK_SHOTS_LOOK": look}
    run = subprocess.run(command, cwd=ROOT, env=environment, check=False, stdout=subprocess.PIPE, stderr=subprocess.STDOUT, text=True)
    if run.returncode != 0:
        print(run.stdout)
    return run.returncode == 0


def report(look):
    """Print the pictures of a look with their findings; return how many there are."""
    pictures = sorted(p for p in glob.glob(os.path.join(SHOTS, look, "*.png")) if not p.endswith(".annotated.png"))
    for picture in pictures:
        print(os.path.relpath(picture, ROOT))
        tree = picture.removesuffix(".png") + ".uitree.json"
        if os.path.exists(tree):
            with open(tree, encoding="utf-8") as file:
                for line in findings(json.load(file)):
                    print(f"  suspect {line}")
    return len(pictures)


def main():
    """Shoot and report each look."""
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("--looks", type=looks, default=["light"], help="light, dark, large (text at twice the size)")
    parser.add_argument("areas", nargs="*", help="test classes (HomeContentTest) or packages (feature.map)")
    options = parser.parse_args()
    failed = []
    for look in options.looks:
        if not shoot(look, options.areas):
            failed.append(look)
        if report(look) == 0:
            sys.exit(f"ui-shots: no pictures; does a test in {' '.join(options.areas) or 'the app'} call shoot(name)?")
    if failed:
        sys.exit(f"ui-shots: tests failed in {', '.join(failed)}; the pictures up to there are kept")


if __name__ == "__main__":
    main()
