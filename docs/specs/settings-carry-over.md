# Spec: Settings carry over

**Status:** ready · **Ticket:** T21 [#53](https://github.com/BagelOrb/dude-park/issues/53)

## Goal
The user's settings survive the same events as the recorded data:
- installing a newer APK over the old one: they already survive this, because
  `settings.json` lives in the app's files directory;
- an uninstall followed by a reinstall and a restore;
- a change of the settings layout.

## Out of scope
- Cloud backup.
- Restoring settings without a backup file.
- Merging the settings of two phones.

## Behaviour
- **One backup file carries both.** The settings travel inside the database
  backup (`Documents/DudePark/dudepark-backup-….db`, [T6](durable-data.md)),
  so one file and one *Restore* bring back data and settings together.
- **Mirror table:**
  - The database gets a table `settings_snapshot` with one row: `id` = 1,
    `json` (the settings file's text, `{"version":…, "values":{…}}`) and
    `savedAt` (epoch millis).
  - `SettingsRepository` hands the new file text to a `SettingsMirror` seam
    after every change, reset and load from a file (an export included,
    since it goes through the same apply). The Room implementation writes
    the row on an IO coroutine, through one serial queue (conflated: only the latest text is written), so an older write can never land last. A mirror write never blocks `apply()` and
    never makes it fail: an error is logged, and the next sync repairs it.
  - **Sync points:** the row is also written at app start and just before
    each backup snapshot (`VACUUM INTO`), so a user who never opens Settings
    still gets the settings in the backup.
  - `imported.db` (T14) never gets or reads a mirror row.
  - `settings.json` stays the source of truth; the row is a copy for the
    backup.
  - Adding the table is a Room version bump with a migration and a migration
    test (`docs/design/data.md`). Never use a destructive fallback.
- **Backup:** nothing changes. The snapshot copies the database, row
  included.
- **Restore** (Account › Data › *Restore*):
  1. While restoring the fixes and estimates, read `settings_snapshot` from
     the backup file. Carry its text and `savedAt` in `RestoreResult.Restored`
     (`settings: SettingsSnapshot?`). The merge never copies the backup's
     row into the live database; the live row is only written by applying
     (step 4).
  2. If the row is missing (a backup from before T21), restore no settings
     and say so in the result message.
  3. If the user has no overrides outside `map.*` (map view state doesn't
     count, it changes by just using the map), apply the backup's settings.
     Otherwise ask: "Replace your settings with the ones from the backup
     (saved <date, local, medium format>)?" with *Replace* and *Keep mine*.
  4. Apply with a new `SettingsRepository.importText(text)`, through
     `SettingsFormat`: unknown keys are ignored, invalid values fall back,
     and an older `version` goes through `SettingsMigrations`. Applying
     writes `settings.json` and the mirror row. Unreadable snapshot JSON (`SettingsFormat.readFile` returns null)
     leaves the settings alone and says so; the data restore still counts.
- **Layout changes** (already a rule in
  [settings design](../design/settings.md), restated here because restore
  now depends on it):
  - Any change to a key's name, type, unit or meaning bumps the settings
    `version` and adds a `SettingsMigration` step with a test.
  - A backup made by any older version restores correctly through the chain
    of steps.
  - A new key with a default needs no step.
- **Android 10 and older** make no backup copy ([T6](durable-data.md)), so
  settings don't carry over there either. The owner's phone runs Android 15.
- **About:** the Data group's "Last backup" row is unchanged. The App group
  already shows the settings version.

## Tests (test-first)
- The repository writes the mirror row on `set`, `reset`, `resetAll` and
  `importFrom`, and its JSON equals `settings.json`.
- The mirror is written at app start and before each backup snapshot, also
  when Settings was never opened.
- A failing mirror write doesn't make `set()` fail.
- Loading an export file through Settings writes the mirror.
- Room: an `AutoMigration` to the new version with the exported schema JSON;
  the migration test shows the table exists and the old data is intact.
- Restore of a backup with a row on a fresh install applies its settings.
- Restore with changed settings asks first: *Keep mine* changes nothing,
  *Replace* applies.
- Restore of a pre-T21 backup (migrated by Room, so the table exists but
  is empty) restores data, leaves settings alone and reports it.
- Restore of a backup with corrupt snapshot JSON restores the data, leaves
  settings alone and reports it.
- `map.*` overrides alone still count as a fresh install.
- Restore of a backup whose settings have an older `version` runs the
  migration chain (test with an injected step, as in T13).

## Ticket
### T21: Settings carry over · #53
**Blocked by:** T14 (#37), only because Restore moves to Account › Data
there (the code it extends).
- The mirror table and its migration, the repository writes, and the
  restore step with its dialog.
- Docs: [data](../design/data.md), [settings design](../design/settings.md),
  decisions, TODO (phone verification: uninstall, reinstall, restore brings
  back a changed setting).

## Done when
T21 is merged with green checks, and the phone check passes.
