# Spec: Durable data and activity estimates

**Status:** done (T4–T6 merged); phone verification is still open in [TODO](../../TODO.md) · **Tickets:** T4 [#12](https://github.com/BagelOrb/dude-park/issues/12),
T5 [#13](https://github.com/BagelOrb/dude-park/issues/13),
T6 [#14](https://github.com/BagelOrb/dude-park/issues/14)

## Goal
The recorded data is never lost by installing a new version, by uninstalling
and reinstalling, or by a change of the storage format. Every build has a
higher version than the one before. Next to GPS fixes, the app records Google's
activity estimates (in a vehicle, on foot, still …) in the same database.

## Out of scope
Cloud backup (the location log stays off Google's servers, see
[data](../design/data.md)), Activity Recognition *transitions*, detection of
mode changes, a release signing key.

## User stories
1. When I install a newer APK over the installed app, it installs without
   uninstalling first and all my data is still there.
2. Every APK I get has a higher version than the previous one; the home screen
   shows the app version, its commit and the database version.
3. When the storage format changes, my old data is converted and kept.
4. While tracking, the app also records how Google estimates I'm moving
   (vehicle, bicycle, foot, still …, with confidence), and the map's tap card
   and the home screen show the estimate that belongs to a fix.
5. When I uninstall the app, a copy of my data stays on the phone, and after
   reinstalling I can restore it.

## Behaviour details
- **Signing:** debug builds (local and CI) are signed with one debug keystore
  that is committed to the repo (`app/debug.keystore`, standard debug
  passwords). Same key → Android installs updates in place and keeps the data.
  The committed key is the one that signed the arm64 POC APK sent to the
  owner (certificate SHA-256 `c6967c45…3cf5a3`), so that install updates in
  place too. Any older install signed with another key must be uninstalled
  once; its data is lost.
- **Version code:** the HEAD commit's committer time in whole minutes since
  2025-01-01T00:00Z. It grows with every commit, also across squash merges.
  **Version name:** `0.2-<7-char sha>` (`-dirty` when the tree has
  uncommitted changes). `BuildConfig` exposes the commit sha. Committer
  time can go backwards (clock skew, rebases): the version table script
  flags any decrease along `main`.
- **Version table:** `scripts/version-table.py` writes
  [versions](../development/versions.md) from `main`'s first-parent history
  (date, version code, commit, PR title, database version). It reads the
  database version from `DudeParkDatabase.kt` at each commit; a commit whose
  `app/build.gradle.kts` sets a literal `versionCode` shows that number.
- **Uninstall:** `android:hasFragileUserData="true"`, so on Android 10+ the
  system uninstaller can offer "keep app data" (not every phone shows it).
- **Migrations:** see [data](../design/data.md). Room schemas are exported
  for every version, a version bump always comes with a `Migration` or
  `AutoMigration`, and destructive fallback is never enabled. A migration test
  opens every older schema version with sample rows and checks that the data
  survives the migration to the current version.
- **Activity estimates:** `ActivityRecognitionClient.requestActivityUpdates`
  every 60 s while tracking, delivered to a `BroadcastReceiver` through a
  mutable `PendingIntent`. Each result is stored as one **activity estimate**:
  its time plus a confidence (0–100, missing = not reported) for each
  activity type (`IN_VEHICLE`, `ON_BICYCLE`, `ON_FOOT`, `WALKING`, `RUNNING`,
  `STILL`, `TILTING`, `UNKNOWN`). The estimate that belongs to a fix is the
  latest one at or before the fix's time, at most 2 minutes earlier.
  `ACTIVITY_RECOGNITION` (Android 10+) is requested on Start; without it
  tracking still runs and the home screen says activity isn't recorded.
- **Backup copy:** on Android 11+, the app keeps a copy of its database in
  `Documents/DudePark/` through `MediaStore` (no permission needed). It is
  refreshed when tracking stops and at most every 30 minutes while tracking,
  using `VACUUM INTO` a cache file, then written to the backup file. Files in
  `Documents` survive an uninstall. Each install writes its own file,
  `dudepark-backup-<install id>.db` (a random id kept in the app's private
  preferences), and remembers its `MediaStore` URI to replace it: after a
  reinstall the app no longer owns the old file, so it starts a new one and
  the old one stays. Android 7–10 get no backup copy (`VACUUM INTO` needs SQLite 3.27; Android 10
  ships 3.22). Each refresh writes a new entry completely, then deletes the
  previous one.
- **Restore:** the home screen has *Restore from backup*: the system file
  picker (`ACTION_OPEN_DOCUMENT`, no permission, starting in
  `Documents/DudePark/`) chooses one of the backup files; restoring several in
  turn is fine because merging skips duplicates. The
  file is opened as a separate Room database (so older versions are migrated),
  and its fixes and activity estimates are merged into the live database;
  rows whose time already exists are skipped. A newer database version than
  the app knows is refused with a message.

## Tickets

### T4: Stable signing and automatic app versions · #12 (done)
**Blocked by:** nothing.
- Committed `app/debug.keystore` (the existing key above); `signingConfigs.debug` uses it.
- Version code/name from git as above (Gradle `providers.exec`, works in CI
  shallow clones), `BuildConfig.GIT_SHA`, `buildConfig = true`.
- `hasFragileUserData="true"`.
- Home screen footer: `v<name> · db <version>`.
- `scripts/version-table.py` (+ a small Python test of the version-code
  formula) and the generated [versions](../development/versions.md).
- Docs: [build](../development/build.md) (signing, versions), CLAUDE.md rule
  to regenerate the version table in every PR.

### T5: Record activity estimates (database v2) · #13 (done)
**Blocked by:** nothing (rebase on T4 if it merged first).
- `core.model.ActivityEstimate`, `ActivityEstimateEntity`/DAO, database
  version 2 with `AutoMigration(1, 2)`; schema `2.json` exported.
- Migration test infrastructure: schemas as test assets,
  `MigrationTestHelper` on Robolectric, a test that fills a v1 database and
  checks the fixes after migrating to v2. The test covers every version from
  1 up, so later versions only add a case.
- `core.activity`: an `ActivitySource`/recorder seam started and stopped with
  tracking; Android adapter with the receiver.
- `ActivityEstimateRepository` (`save`, `observeLatest`, `observeAll`); the
  fix ↔ estimate matching is a pure, tested function.
- Home screen: latest estimate (most likely type + confidence) or why it's
  missing; map tap card: the matching estimate.
- Docs: [data](../design/data.md) table row for v2,
  [location](../design/location.md), glossary.

### T6: Backup copy outside the app and restore · #14 (done)
**Blocked by:** T5 (the backup must include activity estimates).
- `core.backup`: snapshot (`VACUUM INTO`), MediaStore writer, throttle
  (≤ every 30 min while tracking, plus on stop), restore-by-merge from a
  picked file.
- Tests: merge skips duplicates; restore of a v1 backup migrates; a newer
  version is refused; throttle logic.
- Home screen: *Restore from backup* button and result message.
- Docs: [data](../design/data.md), TODO.

## Done when
T4–T6 are merged with green checks, a newer APK installs over an older one
on the owner's phone keeping the data, and the docs (including the
[versions](../development/versions.md) table) describe what was built.
