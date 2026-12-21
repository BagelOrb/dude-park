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
  - `SettingsRepository` writes the row after every change, after a reset
    and after a load from a file, with the same content as `settings.json`.
  - `settings.json` stays the source of truth; the row is a copy for the
    backup.
  - Adding the table is a Room version bump with a migration and a migration
    test (`docs/design/data.md`). Never use a destructive fallback.
- **Backup:** nothing changes. The snapshot copies the database, row
  included.
- **Restore** (Account › Data › *Restore*):
  1. After the fixes and estimates are restored, read `settings_snapshot`
     from the backup file.
  2. If the row is missing (a backup from before T21), restore no settings
     and say so in the result message.
  3. If the user's current settings are all defaults (a fresh install), apply
     the backup's settings. Otherwise ask: "Replace your settings with the
     ones from the backup (saved <date>)?" with *Replace* and *Keep mine*.
  4. Apply through `SettingsFormat`: unknown keys are ignored, invalid values
     fall back, and an older `version` goes through `SettingsMigrations`.
     Applying writes `settings.json` and the mirror row.
- **Layout changes** (already a rule in
  [settings design](../design/settings.md), restated here because restore
  now depends on it):
  - Any change to a key's name, type, unit or meaning bumps the settings
    `version` and adds a `SettingsMigration` step with a test.
  - A backup made by any older version restores correctly through the chain
    of steps.
  - A new key with a default needs no step.
- **About:** the Data group's "Last backup" row is unchanged. The App group
  already shows the settings version.

## Tests (test-first)
- The repository writes the mirror row on `set`, `reset`, `resetAll` and
  `importFrom`, and its JSON equals `settings.json`.
- Room migration test: from the previous DB version to the new one, the
  table exists and the old data is intact.
- Restore of a backup with a row on a fresh install applies its settings.
- Restore with changed settings asks first: *Keep mine* changes nothing,
  *Replace* applies.
- Restore of a pre-T21 backup restores data, leaves settings alone and
  reports it.
- Restore of a backup whose settings have an older `version` runs the
  migration chain (test with an injected step, as in T13).

## Ticket
### T21: Settings carry over · #53
**Blocked by:** T14 (#37), because Restore moves to Account › Data there.
- The mirror table and its migration, the repository writes, and the
  restore step with its dialog.
- Docs: [data](../design/data.md), [settings design](../design/settings.md),
  decisions, TODO (phone verification: uninstall, reinstall, restore brings
  back a changed setting).

## Done when
T21 is merged with green checks, and the phone check passes.
