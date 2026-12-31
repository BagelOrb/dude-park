# Spec: About as a plain overview

**Status:** built · **Ticket:** T15 [#38](https://github.com/BagelOrb/dude-park/issues/38)

## Goal
About becomes a plain key–value overview of what differs from install to
install: versions, environment, permissions, data. It holds no explanations
and no actions.

## Content
Rows of `label   value`, in three groups with small headers. There is no
paragraph text and no buttons.

| Group | Rows |
|-------|------|
| App | Version name · Version code · Commit · Database version · Settings version · Install ID (first 8 characters) |
| Environment | Device model · Android version (API level) · Google Play services version · Activity recognition (`available`, `no-play-services` or `not-granted`) · MapLibre version · Map tiles host |
| Permissions | Location (precise / approximate / denied) · Background location · Notifications · Physical activity |
| Data | Locs · Activity estimates · Oldest loc date · Database size · Last backup and last full backup (or "never") · Imported file (name, or "none") |

- **Selecting values:** values are selectable, so they can be copied into a
  chat. *Copy all* in the top bar copies every row as plain text.
- **Restore from backup** moved to Account › Data ([T14](data-export.md)),
  which also removed the button from About.
- **Removed:** the strings `about_description`, `about_service_*` and the
  other explanatory text.

## Ticket

### T15: About overview · #38
- Write a pure `AboutRows` builder from the ViewModel state test-first:
  - each row's value is formatted;
  - missing values show "—".
- Fetch each value from its source:
  - Play services version from `PackageManager` (`com.google.android.gms`).
    The manifest gets `<queries><package android:name="com.google.android.gms"/></queries>`,
    because on Android 11+ the lookup otherwise throws
    `NameNotFoundException`. A failed lookup shows "—".
  - MapLibre version from a `buildConfigField` in the app's `BuildConfig`,
    read from `libs.versions.toml` (`maplibre`), so there is one source;
  - Activity recognition: `available` when `GoogleApiAvailability` returns
    SUCCESS and `ACTIVITY_RECOGNITION` is granted; otherwise the reason in one
    word, `no-play-services` or `not-granted`;
  - the database size from its file;
  - Last backup from a new field `lastBackupAt` in the persisted
    `BackupState`, written by `BackupRefresher` after each successful backup.
    It shows "never" until then.
- Docs: [ui](../design/ui.md), decisions, and TODO (phone verification).

## Status notes
- The **Imported file** row and the removal of the Restore button came with [T14](data-export.md).

## Done when
T15 is merged with green checks, and About shows only rows.
