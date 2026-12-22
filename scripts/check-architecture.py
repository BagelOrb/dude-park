#!/usr/bin/env python3
"""Fail if a Kotlin import breaks the package rules of docs/design/architecture.md.

The rules, for main code under `com.bagelorb.dudepark`:
- `feature.x` imports no other `feature.y`, nor `core.database` (go through `core.data`), nor `app`.
- `domain` and `core.model` don't use Android, nor the app's own `R` and `BuildConfig`.
- `core` and `domain` import neither `feature` nor `app`; `core.model` imports no other package of the app.
- `domain` imports only `core.model`, `core.settings` and `domain`; `core` imports `domain` only as CORE_USING_DOMAIN says.
- Packages don't depend on each other in a cycle.
"""

import os
import re
import sys

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
SOURCES = os.path.join(ROOT, "app", "src", "main", "java")
BASE = "com.bagelorb.dudepark."
IMPORT = re.compile(r"^import\s+([\w.]+)", re.MULTILINE)
DOMAIN_MAY_USE = {"core.model", "core.settings"}
CORE_USING_DOMAIN = {"core.labels": {"domain.labels", "domain.detection"}, "core.backup": {"domain.labels"}}
# Old violations by package, file name and imported area. Remove them here when fixed; don't add new ones.
KNOWN = {("feature.tracking", "TrackingService.kt", "app")}
PLATFORM = ("android.", "androidx.", "com.google.android.", "org.maplibre.")


def module(name):
    """Return the package area of an app name: `core.labels` for `core.labels.ui.X`, `app` for `app.X`."""
    parts = name.split(".")
    return parts[0] if parts[0] == "app" else ".".join(parts[:2])


def violation(source, target):
    """Return why code in area `source` may not import app area `target`, or None when it may."""
    if source == target or source == "app":
        return None
    layer, target_layer = source.split(".")[0], target.split(".")[0]
    if target_layer == "app":
        return "only app may use app"
    if source == "core.model":
        return "core.model depends on nothing"
    if target_layer == "feature":
        return "a feature never uses another feature" if layer == "feature" else f"{layer} never uses a feature"
    if layer == "feature" and target == "core.database":
        return "features read data through core.data"
    if layer == "domain" and target_layer == "core" and target not in DOMAIN_MAY_USE:
        return "domain may use only core.model and core.settings"
    if layer == "core" and target_layer == "domain" and target not in CORE_USING_DOMAIN.get(source, ()):
        return "this core package may not use this part of domain"
    return None


def platform_violation(source, name):
    """Return why area `source` may not import `name`, a platform or generated class, or None when it may."""
    pure = source == "core.model" or source.startswith("domain.")
    platform = name.startswith((*PLATFORM, BASE + "R.")) or name in (BASE + "R", BASE + "BuildConfig")
    return "domain and core.model are pure Kotlin" if pure and platform else None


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
                reason = platform_violation(source, name)
            else:
                target = module(rest)
                if (package, os.path.basename(path), target) in KNOWN:
                    continue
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
