#!/usr/bin/env python3
"""Fail if a Markdown doc isn't reachable from README.md, or a relative link is broken."""

import os
import re
import sys

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
SKIP_DIRS = {".git", "build", ".gradle", "node_modules", ".claude", ".github"}
LINK = re.compile(r"\]\(([^)\s]+)\)")


def all_docs():
    for base, dirs, files in os.walk(ROOT):
        dirs[:] = [d for d in dirs if d not in SKIP_DIRS]
        for f in files:
            if f.endswith(".md"):
                yield os.path.normpath(os.path.join(base, f))


def main():
    seen, broken, stack = set(), [], [os.path.join(ROOT, "README.md")]
    while stack:
        doc = os.path.normpath(stack.pop())
        if doc in seen:
            continue
        seen.add(doc)
        with open(doc, encoding="utf-8") as fh:
            for target in LINK.findall(fh.read()):
                if re.match(r"^[a-z]+:", target) or target.startswith("#"):
                    continue
                path = os.path.normpath(os.path.join(os.path.dirname(doc), target.split("#")[0]))
                if not os.path.exists(path):
                    broken.append(f"{os.path.relpath(doc, ROOT)} -> {target}")
                elif path.endswith(".md"):
                    stack.append(path)
    unreachable = sorted(os.path.relpath(d, ROOT) for d in set(all_docs()) - seen)
    for b in broken:
        print(f"broken link: {b}")
    for u in unreachable:
        print(f"not reachable from README.md: {u}")
    sys.exit(1 if broken or unreachable else 0)


if __name__ == "__main__":
    main()
