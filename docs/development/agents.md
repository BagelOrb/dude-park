# Working with coding agents

This project is largely built by coding agents (Claude Code). This page is
how we use them; the short rules they must follow are in
[`CLAUDE.md`](../../CLAUDE.md).

## Roles
- **Orchestrator**: turns a request into a spec and tickets, starts an
  implementer per ticket, starts a reviewer per PR (none for a docs-only PR), merges after approval and green CI.
- **Implementer**: one ticket, one branch, one PR. Works test-first, keeps
  docs current, runs lint, chooses which tests to run, opens the PR and gets CI green.
- **Reviewer**: a *fresh* agent that hasn't seen the implementer's reasoning
  (that's the point). Reviews along the two axes in [code review](code-review.md)
  and posts the verdict on the PR. Does not edit code.
- **UX reviewer** (`.claude/agents/ux-reviewer.md`): a *fresh* agent that walks the [user's tasks](../product/users.md) through
  [pictures](ui-shots.md) of the screens, for a change that the user sees. Reports to the implementer; does not edit code.

Implementation and review run on a fast model (Sonnet); planning and
merging stay with the orchestrator.

## Lessons learned
- **Agents running at the same time must not share one clone.** On 2026-12-21 a
  reviewer switched the shared clone to `main` while the orchestrator had a
  docs branch checked out, so the orchestrator's next commit went to `main`
  and was pushed directly (ae63c51, a one-line docs fix). Give each agent its
  own worktree (`git worktree add`), and check `git branch --show-current`
  before committing.
- **The guard hook only loads when the agent's session runs inside this repo**
  (`.claude/settings.json` is project-scoped). An orchestrator started
  outside the repo isn't protected by it, which is why `main` is also
  protected on GitHub ([workflow](workflow.md)).

## Practices we apply
From Anthropic's [Claude Code best practices](https://code.claude.com/docs/en/best-practices)
and Matt Pocock's [skills](https://github.com/mattpocock/skills):

- **Give the agent a check it can run.** The commands are in `CLAUDE.md`;
  agents show the command and its output as evidence, not "tests pass".
- **Specs before code**, broken into vertical-slice tickets that each fit in
  one fresh context.
- **TDD at agreed seams** ([testing](testing.md)).
- **Only the tests worth running.** The agent [chooses them](testing.md#choosing-tests) per change, for itself and for CI, instead of
  always running all.
- **Fresh-context review** before every merge (except docs-only), reporting correctness gaps and
  skipping style nits.
- **Keep `CLAUDE.md` short**: only what an agent can't learn from the repo
  (commands, rules, pointers). Architecture and rationale live in `docs/`.
- **Enforce hard rules deterministically**, not with more emphasis in prose.
  A `PreToolUse` hook
  (`.claude/hooks/guard-git.sh`) blocks direct pushes to `main`, force pushes
  and destructive resets. Branch protection on `main` is the backstop.
- **Procedures as project skills** in `.claude/skills/` (`tdd`,
  `review-pr`, `ship-ticket`, `ux`), which point to these docs instead of
  repeating them.
- **Rules that load by themselves** in `.claude/rules/`: `ui.md` points to the `ux` skill as soon as a UI file is opened, so that
  `CLAUDE.md` needn't say it all.
- **Shared vocabulary**: the [glossary](../glossary.md) is used in code, tests and docs.
- **Small PRs with a PR body that shows**: a summary visual, before/after
  evidence and a merge-danger call (one-way or two-way door, blast radius),
  following Pocock's [`pr` skill](https://github.com/mattpocock/skills/tree/main/skills/engineering/pr).
