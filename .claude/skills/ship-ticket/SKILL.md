---
name: ship-ticket
description: Implement one ticket from a spec end to end — branch, TDD, docs, checks, PR. Use when asked to implement a ticket or issue.
disable-model-invocation: true
---

# Ship a ticket

Process: `docs/development/workflow.md`.

1. Read the ticket (GitHub issue) and its spec in `docs/specs/`, plus
   `docs/design/architecture.md`, `docs/development/coding-standards.md` and
   `docs/glossary.md`.
   Let a subagent find the files to change with `docs/design/code-map.md` (see `CLAUDE.md`).
2. `git checkout main && git pull --ff-only && git checkout -b feat/<short-name>`.
3. When the user sees the change, design and check it with the `ux` skill. Build it with the `tdd` skill. Commit in small steps with clear messages.
4. Update the docs in the same branch (architecture, glossary, TODO, spec
   status, `docs/README.md` links; `docs/decisions.md` only for a real decision). Run `python3 scripts/check-doc-links.py`.
5. Run `scripts/lint.sh --fix`. Decide which tests are worth running, none, some or all (`docs/development/testing.md`,
   *Choosing tests*), and put the choice on the PR's `Tests:` line; CI runs those.
6. `git push -u origin <branch>` and open the PR with
   `gh api repos/BagelOrb/dude-park/pulls -f title='<conventional title>' -f head=<branch> -f base=main -F body=@pr.md`, following
   `.github/pull_request_template.md` and including `Closes #<issue>`.
7. Watch CI and fix what is red.
8. Have a separate agent with fresh context review it (not for a PR with only `.md` files), and fix what it finds.
9. Squash-merge it without asking, once the review approves and CI is green (`docs/development/workflow.md`, step 8).
   If it ran fewer than all tests, look at the run on `main` afterwards and fix what is red.
