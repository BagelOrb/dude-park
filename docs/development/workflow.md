# Workflow

How a change gets from idea to `main`. Applies to humans and coding agents.

## From idea to tickets
1. Ideas go in the [brainstorm](../product/brainstorm.md).
2. When an idea is picked up, write a **spec** in `docs/specs/` (goal, out of
   scope, user stories, behaviour, tickets, done-when). Example:
   [POC location log](../specs/poc-location-log.md).
3. Break the spec into **tickets**: vertical slices ("tracer bullets") that
   each cut through every layer and are demoable on their own, sized for one
   PR. Each ticket lists what **blocks** it. Do prefactoring first. Tickets
   are tracked as GitHub issues that link to the spec.

## From ticket to `main`
When the owner says **"Go."**, an agent starts the implementation and in principle continues through all the steps below
until the PR is approved and merged, without requiring further human interaction. It settles open choices itself and names
them in its closing message.

1. **Branch** from the latest `main`: `feat/…`, `fix/…`, `docs/…`, `chore/…`.
2. **Decide on the UX first** when the change is one the user sees: the `ux` skill, by [UX](../design/ux.md#deciding).
   Then **build test-first** ([testing](testing.md)): one failing test, the least
   code to pass it, repeat. Look at [pictures](ui-shots.md) of the result, and have the `ux-reviewer` agent
   [walk the tasks](../design/ux.md#reviewing).
3. **Update the docs in the same PR**: architecture, glossary, TODO, and the
   spec's status. A PR that changes behaviour without the docs is not done.
   The [decision log](../decisions.md) gets a row only for a real decision; most PRs have none.
4. **Run `scripts/lint.sh`, and decide which tests are worth running**: none, some or all
   ([choosing tests](testing.md#choosing-tests)). Write the choice on the PR's `Tests:` line: CI runs those tests, with
   Android lint and the debug build. What CI runs needn't be run locally too.
5. **Open a PR** using the template (summary visual, evidence, merge danger)
   and `Closes #<issue>`. An agent that was asked to build, change or fix something does this without asking the owner first.
   Then watch CI: a red `checks` or `lint` is the author's to fix, also while the review is running.
6. **Code review** by a reviewer who did not write the change (a separate
   agent with fresh context, or a human), along the two axes in
   [code review](code-review.md). The reviewer posts a GitHub review ending with
   `Verdict: APPROVE` or `Verdict: REQUEST CHANGES`.
7. Fix review findings with new commits on the branch; review again until it's
   approved.
8. **Squash-merge** once the review is approved and the `checks` workflow is green (`checks` and `lint`, on the
   reviewed commit); `real-tracks` too, unless only its download keeps failing. An agent does this for its own PRs
   without asking the owner first.
   The squash commit title is the PR title (Conventional Commits style:
   `feat: record a loc every minute`). Delete the branch.
   If the PR ran fewer than all tests, look at the `checks` run on `main` afterwards and fix what is red in a new PR.
9. **After a big new feature**, an agent builds the APK from the merged, clean `main`
   (`./gradlew assembleDebug`), checks its signing key ([build](build.md#signing)) and
   sends the file to the owner in the chat, without being asked. The same goes for whenever the owner asks for the
   APK: send the `.apk` itself, not a link to a GitHub artifact or a zip. Cloud sessions download
   through a mirror of Maven Central: [build](build.md#cloud-sessions).

### Docs-only PRs
A PR that changes only `.md` files needs no reviewer: squash-merge it when the `checks` workflow is green. CI
recognises such a PR and skips the Android build; the docs checks still run. As soon as any other file changes, the
normal steps apply.

Nobody pushes to `main` directly. A local hook in `.claude/` stops agents from
trying. Branch protection on GitHub is the deterministic backstop: `main` requires a PR and a linear
history. Required status checks are the repo owner's setting, because agent sessions can't change
repository settings (see [TODO](../../TODO.md)).

## Share a failure case
When the app shows something wrong on the real phone, send the data that produced it instead of describing it:
1. Settings › Data & storage › **Export…**, pick the range around the failure, **Share** (or **Save…**). The file holds your location history
   for that range, your settings and the app version, so share it only with people you trust.
2. Attach the JSON file to the GitHub issue or paste it in the chat with Claude. Claude can read the file as it is:
   [export file format](../design/export-format.md).
3. Anyone with the app can reproduce the sender's map: open the file (tap it in a chat, or Settings › Data & storage › **Open export…**). The
   map shows the sender's data with the sender's settings; *Use my settings* in the banner compares the two.

When the app stopped by itself, Settings › About › **Copy all** gives the stack traces and why Android closed it. It leaves out the
messages of the errors, which can name a location; select one on the screen to add it.

## Why GitHub "approve" isn't used
All PRs are opened under the repo owner's account, and GitHub doesn't let an
account approve its own PR. So the review is recorded as a review comment with
an explicit `Verdict:` line, and merging happens only after `Verdict: APPROVE`.

## GitHub commands for agent sessions
Cloud agent sessions can't use GitHub's GraphQL API, so `gh pr create/view/review/merge`
and `gh issue create` fail there. Use the REST API through `gh api` (works
everywhere):

| Action | Command |
|--------|---------|
| Read an issue | `gh api repos/BagelOrb/dude-park/issues/<n> -q .body` |
| Create an issue | `gh api repos/BagelOrb/dude-park/issues -f title='…' -F body=@issue.md` |
| Open a PR | `gh api repos/BagelOrb/dude-park/pulls -f title='…' -f head=<branch> -f base=main -F body=@pr.md` |
| Read a PR | `gh api repos/BagelOrb/dude-park/pulls/<n>` |
| PR diff | `gh api repos/BagelOrb/dude-park/pulls/<n> -H 'Accept: application/vnd.github.diff'` |
| Post a review | `gh api repos/BagelOrb/dude-park/pulls/<n>/reviews -f event=COMMENT -F body=@review.md` |
| Read reviews | `gh api repos/BagelOrb/dude-park/pulls/<n>/reviews` |
| Check status | `gh api repos/BagelOrb/dude-park/commits/<sha>/check-runs -q '.check_runs[] \| .name+" "+.status+" "+(.conclusion//"")'` |
| Squash-merge | `gh api -X PUT repos/BagelOrb/dude-park/pulls/<n>/merge -f merge_method=squash -f commit_title='… (#<n>)'` |
