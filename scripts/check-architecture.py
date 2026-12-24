#!/usr/bin/env python3
"""Fail if a Kotlin import breaks the package rules of docs/design/architecture.md.

The rules, for main code under `com.bagelorb.dudepark`:
1. `core.model` <- `domain` <- `core` <- `feature` <- `app`: a package imports its own layer or one further left.
2. A feature imports no other feature and not `core.database` (go through `core.data`).
3. `core.model` and `domain` don't use Android, nor the app's own `R` and `BuildConfig`.
4. In `core`, only packages with `ui` in their name use Compose.
5. Areas (`core.actions` and `core.actions.ui` are one) don't depend on each other in a cycle.
6. Only `feature.map.maplibre` uses MapLibre.
"""

import os
import re
import sys

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
SOURCES = os.path.join(ROOT, "app", "src", "main", "java")
BASE = "com.bagelorb.dudepark."
IMPORT = re.compile(r"^import\s+([\w.]+\*?)", re.MULTILINE)
LAYERS = ["core.model", "domain", "core", "feature", "app"]
PLATFORM = ("android.", "androidx.", "com.google.android.", "org.maplibre.")
MAPLIBRE_PACKAGE = "feature.map.maplibre"


def module(name):
    """Return the package area of an app name: `core.actions` for `core.actions.ui.X`, `app` for `app.X`."""
    parts = name.split(".")
    return parts[0] if parts[0] == "app" else ".".join(parts[:2])


def layer_of(area):
    """Return the layer of an area, one of LAYERS: `core.model` is its own, apart from the rest of `core`."""
    return area if area == "core.model" else area.split(".")[0]


def violation(source, target):
    """Return why code in area `source` may not import app area `target`, or None when it may."""
    if source == target:
        return None
    layer, target_layer = layer_of(source), layer_of(target)
    if target_layer not in LAYERS:
        return "not in a layer package"
    if LAYERS.index(target_layer) > LAYERS.index(layer):
        return f"{layer} may not use {target_layer}, a layer further out"
    if layer == "feature" and target_layer == "feature":
        return "a feature never uses another feature"
    if layer == "feature" and target == "core.database":
        return "features read data through core.data"
    return None


def platform_violation(package, name):
    """Return why `package` may not import `name`, a platform or generated class, or None when it may."""
    layer = layer_of(module(package))
    platform = name.startswith((*PLATFORM, BASE + "R.")) or name in (BASE + "R", BASE + "BuildConfig")
    if layer in ("core.model", "domain") and platform:
        return "domain and core.model are pure Kotlin"
    compose = name.startswith("androidx.") and "compose" in name.split(".")
    if layer == "core" and compose and "ui" not in package.split("."):
        return "in core, only ui packages use Compose"
    if name.startswith("org.maplibre.") and not f"{package}.".startswith(f"{MAPLIBRE_PACKAGE}."):
        return f"only {MAPLIBRE_PACKAGE} uses MapLibre"
    return None


def find_cycle(edges):
    """Return one dependency cycle in `edges` (area -> set of areas) as a list, or None."""
    done = set()

    def visit(node, path):
        if node in path:
            return path[path.index(node) :] + [node]
        if node in done:
            return None
        for target in sorted(edges.get(node, ())):
            cycle = visit(target, path + [node])
            if cycle:
                return cycle
        done.add(node)
        return None

    for start in sorted(edges):
        cycle = visit(start, [])
        if cycle:
            return cycle
    return None


def check(files):
    """Return the problems in `files`, an iterable of (path, package name without BASE, source text)."""
    problems, edges = [], {}
    for path, package, text in files:
        source = module(package)
        for name in IMPORT.findall(text):
            rest = name[len(BASE) :]
            if not name.startswith(BASE) or rest.split(".")[0] in ("R", "BuildConfig"):
                reason = platform_violation(package, name)
            else:
                target = module(rest)
                reason = violation(source, target)
                if target != source:
                    edges.setdefault(source, set()).add(target)
            if reason:
                problems.append(f"{path}: imports {name}: {reason}")
    cycle = find_cycle(edges)
    if cycle:
        problems.append("package cycle: " + " -> ".join(cycle))
    return problems


def main_sources():
    """Yield (path, package, text) of every main Kotlin file."""
    for base, _, names in os.walk(SOURCES):
        for name in sorted(names):
            if name.endswith(".kt"):
                path = os.path.join(base, name)
                package = os.path.relpath(base, SOURCES).replace(os.sep, ".")[len(BASE) :]
                with open(path, encoding="utf-8") as source:
                    yield os.path.relpath(path, ROOT), package, source.read()


def main():
    """Print the problems and exit 1 if there are any."""
    files = list(main_sources())
    if not files:
        sys.exit(f"no Kotlin files under {SOURCES}")
    problems = check(files)
    for problem in problems:
        print(problem)
    sys.exit(1 if problems else 0)


if __name__ == "__main__":
    main()
