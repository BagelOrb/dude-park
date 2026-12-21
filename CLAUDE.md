# Project rules

## Documentation
- Every doc in this repo must be reachable from the home page `README.md`,
  directly or through a chain of links (normally via `docs/README.md`).
  When you add, rename or move a doc, update the links so this stays true.
- Design decisions go in `docs/` as short articles, plus a row in
  `docs/decisions.md`. Undecided ideas go in `docs/brainstorm.md`.
- Keep `README.md` short: what the app does and how to get the APK.
- Track open work in `TODO.md`.

## Workflow
- Commit straight to `main`; no pull requests.
- CI (`.github/workflows/build-debug-apk.yml`) runs only on manual trigger.
