# Spec: About as a plain overview

**Status:** ready · **Ticket:** T15 [#38](https://github.com/BagelOrb/dude-park/issues/38)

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
| Environment | Device model · Android version (API level) · Google Play services version · Activity Recognition (available / not available) · MapLibre version · Map tiles host |
| Permissions | Location (precise / approximate / denied) · Background location · Notifications · Physical activity |
| Data | Fixes · Activity estimates · Oldest fix date · Database size · Last backup time (or "none") · Imported file (name, or "none") |

- **Selecting values:** values are selectable, so they can be copied into a
  chat. *Copy all* in the top bar copies every row as plain text.
- **Restore from backup** moves to Account › Data ([T14](data-export.md)).
  Until T14 is built, it stays at the bottom of About as one button.
- **Removed:** the strings `about_description`, `about_service_*` and the
  other explanatory text.

## Ticket

### T15: About overview · #38
- Write a pure `AboutRows` builder from the ViewModel state test-first:
  - each row's value is formatted;
  - missing values show "—".
- Fetch each value from its source:
  - Play services version from `PackageManager` (`com.google.android.gms`);
  - MapLibre version from its `BuildConfig`;
  - the database size from its file;
  - the last backup from `BackupState`.
- Docs: [ui](../design/ui.md), decisions, and TODO (phone verification).

## Done when
T15 is merged with green checks, and About shows only rows.
