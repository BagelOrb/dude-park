# Project rules

Android app (Kotlin, single `:app` module). Docs index: `docs/README.md`.

Where is what: `docs/design/code-map.md`. Start there; read other docs only when the change touches them.

**Explore in a subagent.** In every conversation, the first mapping of the functionality and reading of the repo
happens in a subagent (the owner's standing request, so no need to ask), to keep the main agent's context small. The
subagent starts at the code map and reports only its conclusions: the relevant files with line numbers, how they work
together, and the rules that apply; no file dumps. The main agent then opens only the files it needs. If you are a
subagent yourself, explore directly.

## Commands
- Fast checks, no SDK needed: `scripts/lint.sh` (`--fix` formats). The pre-commit hook runs it;
  switch it on with `git config core.hooksPath .githooks`.
- Before every push: `scripts/lint.sh`.
- When the implementation is finished, **decide which tests are worth running: none, some or all**. Running them all is
  not the rule. `scripts/run-tests.py logic database in core.data` runs kinds of tests in an area; `all` and `none` work
  too. The PR's `Tests:` line makes the same choice for CI (`docs/development/testing.md`, *Choosing tests*).
- CI also runs Android lint and the debug build on every PR. Don't repeat those locally, except to reproduce a failure.
- Local builds need `local.properties` with `sdk.dir=…` (gitignored); in cloud
  sessions the SDK is at `/opt/android-sdk`.

## Workflow (details: `docs/development/workflow.md`)
- Never commit to `main` directly. One ticket → one branch → one PR, with
  `Closes #<issue>`.
- A request to build, change or fix something includes opening the PR and carrying it through to the merge: the owner's
  standing request, in every conversation, so don't stop to ask. A question or a request for a plan doesn't.
- **"Go."** from the owner means: start the implementation and in principle continue with the whole process until the PR is
  approved and merged, without requiring further human interaction.
- Test-first: red → green, one vertical slice at a time
  (`docs/development/testing.md`). Show test output as evidence in the PR.
- A reviewer with fresh context reviews every PR (`docs/development/code-review.md`)
  and ends with `Verdict: APPROVE` or `Verdict: REQUEST CHANGES`. A PR that changes only `.md` files needs no reviewer.
- Squash-merge only after `Verdict: APPROVE` (unless docs-only) and green `checks` and `lint`. Then always do it, without
  asking: the owner's standing request, in every conversation, for the PRs an agent opened for them.
- The owner wants the APK as a file in the chat, never a link or a zip: whenever they ask for it, and unasked after a
  big new feature is merged. Build it from `main` (`docs/development/workflow.md`, step 9).
- PR body follows `.github/pull_request_template.md`.
- `gh pr …`/`gh issue create` don't work in cloud sessions (no GraphQL): use the
  `gh api` REST commands in `docs/development/workflow.md`.

## Code
- Data must survive updates: never change the signing key or lower the version
  code; a database version bump always ships a migration plus a migration test,
  never destructive fallback (`docs/design/data.md`).
- Follow `docs/development/coding-standards.md` and the package/dependency rules
  in `docs/design/architecture.md` (`feature` → `core`, never `feature` → `feature`).
- KDoc: prose with `[references]`, no `@param` lists, no ticket numbers. Fix lint findings; a `@Suppress` needs a reason.
- Use the words in `docs/glossary.md`.
- What the user sees or does: decide and check it with the `ux` skill (`docs/design/ux.md`), and look at the result with
  `scripts/ui-shots.py`. Finding the parked vehicle comes before everything else (`docs/product/users.md`).
- UI: icons instead of text where a well-known icon exists, no full sentences for what the app shows, edit in place
  (`docs/development/coding-standards.md`, *User interface*).
- A GPS position reading is a *loc* (plural *locs*), never a "fix". User-facing sentences may say "location".
- Tunable numbers are settings in `assets/settings/defaults.json`, never constants in code
  (`docs/design/settings.md`).

## Documentation
- Update docs in the same PR as the code: architecture, glossary, `TODO.md`, the spec's status, the code map when an
  entry point moves, and the navigation graph (`docs/design/navigation.md`) when an interaction does.
- `docs/decisions.md` gets a row only for a real decision, not for every PR; its first lines say what counts.
- Every doc must be reachable from the home `README.md`, directly or through a
  chain of links (normally via `docs/README.md`). When you add, rename or move
  a doc, update the links so this stays true.
- Keep `README.md` short: what the app does and how to get the APK.
- New ideas go in `docs/product/brainstorm.md`; specs in `docs/specs/`.
- `TODO.md` holds only work an agent can (partly) do. Never add "verify on the
  real phone" items: the owner verifies on the phone.
