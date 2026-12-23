# Project rules

Android app (Kotlin, single `:app` module). Docs index: `docs/README.md`.

Where is what: `docs/design/code-map.md`. Start there; read other docs only when the change touches them.

## Commands
- Fast checks, no SDK needed: `scripts/lint.sh` (`--fix` formats). The pre-commit hook runs it;
  switch it on with `git config core.hooksPath .githooks`.
- Checks (run before every PR): `./gradlew testDebugUnitTest lintDebug assembleDebug`
- One test class: `./gradlew testDebugUnitTest --tests '*NameOfTest'`
- Local builds need `local.properties` with `sdk.dir=…` (gitignored); in cloud
  sessions the SDK is at `/opt/android-sdk`.

## Workflow (details: `docs/development/workflow.md`)
- Never commit to `main` directly. One ticket → one branch → one PR, with
  `Closes #<issue>`.
- Test-first: red → green, one vertical slice at a time
  (`docs/development/testing.md`). Show test output as evidence in the PR.
- A reviewer with fresh context reviews every PR (`docs/development/code-review.md`)
  and ends with `Verdict: APPROVE` or `Verdict: REQUEST CHANGES`.
- Squash-merge only after `Verdict: APPROVE` and green `checks`.
- After a big new feature is merged, build the APK from `main` and send it to the
  owner in the chat (`docs/development/workflow.md`, step 9).
- PR body follows `.github/pull_request_template.md`.
- `gh pr …`/`gh issue create` don't work in cloud sessions (no GraphQL): use the
  `gh api` REST commands in `docs/development/workflow.md`.

## Code
- Data must survive updates: never change the signing key or lower the version
  code; a database version bump always ships a migration plus a migration test,
  never destructive fallback (`docs/design/data.md`).
- Follow `docs/development/coding-standards.md` and the package/dependency rules
  in `docs/design/architecture.md` (`feature` → `core`, never `feature` → `feature`).
- KDoc: prose with `[references]`, no `@param` lists, no ticket numbers. Never add to the detekt baseline.
- Use the words in `docs/glossary.md`.
- A GPS position reading is a *loc* (plural *locs*), never a "fix". User-facing sentences may say "location".
- Tunable numbers are settings in `assets/settings/defaults.json`, never constants in code
  (`docs/design/settings.md`).

## Documentation
- Update docs in the same PR as the code: architecture, `docs/decisions.md`,
  glossary, `TODO.md`, the spec's status, and the code map when an entry point moves.
- Every doc must be reachable from the home `README.md`, directly or through a
  chain of links (normally via `docs/README.md`). When you add, rename or move
  a doc, update the links so this stays true.
- Keep `README.md` short: what the app does and how to get the APK.
- Regenerate `docs/development/versions.md` in every PR (`python3 scripts/version-table.py`).
- New ideas go in `docs/product/brainstorm.md`; specs in `docs/specs/`.
- `TODO.md` holds only work an agent can (partly) do. Never add "verify on the
  real phone" items: the owner verifies on the phone.
