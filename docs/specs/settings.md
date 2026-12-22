# Spec: Settings file and Settings screen

**Status:** built (T13) · **Ticket:** T13 [#36](https://github.com/BagelOrb/dude-park/issues/36)

## Goal
Every tunable number lives in one settings file instead of in code. The
defaults are a file in the repo, the user's changes are saved to a file on the
phone, and an Advanced settings screen can change all of them. Detection
constants such as the 5-minute gap can then be tuned on the phone while
looking at real data.

## Out of scope
- Settings surviving an uninstall. Until then, they can be saved to a file
  and loaded back; see TODO.
- Per-vehicle settings.
- Syncing settings between devices.

## Files
- **Defaults:** `app/src/main/assets/settings/defaults.json`, in the repo. It
  is the only place a default value is written down: code never repeats a
  default. For each setting it gives the key, the type (`int`, `double`,
  `bool` or `date`, or `enum` with its options), the unit (`s`, `min`, `m`, `%` or none),
  the default, the minimum and maximum (or the options), and the group. It
  also has a top-level `"version": 1`.
- **Date type:** a `date` is an ISO `yyyy-MM-dd` string or null (null is the
  default). Anything else falls back to the default. The pair
  `map.customFirstDay` ≤ `map.customLastDay` is checked together; if the
  first is after the last, both fall back to null.
- **User file:** `filesDir/settings.json` holds
  `{"version": 1, "values": {"<key>": <value>, ...}}`, with only the values
  that differ from the default. It is written atomically: a temp file, then a
  rename.
- **Loading:** read the defaults, then lay the user file over them.
  - A missing or unreadable user file means all defaults.
  - Unknown keys are ignored. This allows downgrades and settings that were
    removed.
  - A value with the wrong type, or outside its min/max, falls back to the
    default. It is logged and dropped from the file on the next save.
- **Versioning:** the file's `version` is bumped when the meaning of a key
  changes. A pure migration function maps old values to new ones, with a test
  for each step, as for the database.

## Settings in version 1
Keys are grouped by the screen section they appear in. Every existing constant
named below moves to the file, and later tickets add their keys there.

| Key | Default | Range | Was |
|-----|---------|-------|-----|
| `tracking.fixIntervalSeconds` | 60 | 10–3600 | `LocationRecorder.INTERVAL_MILLIS` |
| `tracking.activityIntervalSeconds` | 60 | 10–3600 | `GoogleActivityUpdates.INTERVAL_MILLIS` |
| `tracking.backupIntervalMinutes` | 30 | 5–1440 | the `BackupRefresher` constructor default (`Duration.ofMinutes(30)`) |
| `tracking.gpsSearchTimeoutSeconds` | 60 | 5–600 | `GpsCheckViewModel.SEARCH_TIMEOUT_MILLIS` |
| `map.timeRange` | `last24h` | today, last24h, last7d, all, custom | T10 default |
| `map.customFirstDay`, `map.customLastDay` | none | `date` or null | T10 custom range |
| `map.hideInaccurate` | true | — | T11 |
| `map.mergeStationary` | true | — | T9 |
| `map.showLegend` | true | — | the legend overlay on the map (expanded or a chip) |
| `detection.accuracyLimitMeters` | 50 | 5–500 | `DEFAULT_ACCURACY_LIMIT` |
| `detection.significancePercent` | 5.0 | 0.1–20 | `DEFAULT_SIGNIFICANCE` |
| `detection.maxGapMinutes` | 5 | 1–60 | `MAX_GAP` |
| `detection.maxJoinAccuracyMeters` | 100 | 5–1000 | `MAX_JOIN_ACCURACY` |
| `detection.estimateMaxAgeMinutes` | 2 | 1–30 | `MAX_ESTIMATE_AGE` |

`detection.significancePercent` is stored as a percent (5.0). The conversion
to a fraction (0.05) happens only in `DetectionSettings`, in one tested
function; no other code divides by 100.

`AppContainer` passes the live setting to `BackupRefresher` instead of its
constructor default, so the backup interval is read live. The activity
interval and the loc interval are read when tracking starts.

The `map.*` keys hold the map filter choices, so the filters now survive
an app restart. T10/T11's `SavedStateHandle` keys go away, because the
settings are the source.

Later tickets add their keys: T18
(added) `detection.walkingSpeedMetersPerMinute` (80, range 20–200, m/min) and
`detection.positionReachMinutes` (30, range 10–120, min); T12 `detection.errorCorrelationMinutes` (5),
`detection.maxBridgeGapMinutes` (30), `detection.movingConfidencePercent` (50);
T25 (added) `detection.minStopLocs` (5, range 3–30, locs);
T19 `detection.minStopMinutes` (3), `map.hidePauses` (true).

## Not settings
- Drawing constants: dot sizes, zoom levels, the style URL.
- Identifiers: channel IDs, routes.
- Definitions, which are not tunable because changing them would change what
  a word means: `RADIUS_PER_SIGMA` = 1.510 (`Statistics.kt`), which turns an
  accuracy into a σ because 68 % of locs lie inside the reported accuracy
  radius.
- Plumbing: `MapViewModel.STOP_TIMEOUT_MILLIS`.

## Code
- **`core.settings`:**
  - `SettingsSpec`, the parsed defaults, with their constraints;
  - `Settings`, an immutable set of values with typed access through a `SettingKey<T>` per setting;
  - `SettingsRepository`, which exposes `settings: StateFlow<Settings>`,
    `set(key, value)`, `reset(key)`, `resetAll()`, `exportTo(uri)` and
    `importFrom(uri)`. A file store does the reading and writing.

  These are pure parsing, validation and migration, built test-first.
- **Where the settings go:**
  - `domain.detection` functions take a `DetectionSettings` parameter
    object instead of top-level constants, and tests build it from the
    defaults file. A unit test reads `defaults.json` straight from the source
    tree (`src/main/assets/settings/defaults.json`, relative to the app
    module directory, which is Gradle's working directory for unit tests), so
    the tests and the app use the same defaults.
  - Tracking reads its intervals when it starts.
  - The map and detection react to changes live, through the flow.
- **One instance:** `AppContainer` creates one `SettingsRepository`.

## Settings screen
- **Placement:** Account › **Settings** is a new menu entry, above About.
- **Sections:**
  - *Tracking*;
  - *Map*: the same filter choices as the Filters sheet, plus *Show map legend* (the legend on the map has no
    other switch than tapping it), which writes
    through the same repository. The Filters sheet keeps its preset lists
    (`SIGNIFICANCE_LEVELS`, `ACCURACY_LIMITS`, `TIME_PRESETS` in
    `MapScreen.kt`) as quick-pick chips that write the setting. If the
    current value is not a preset, a "Custom: <value>" chip shows it
    selected. A free number is edited here in Settings;
  - *Detection (advanced)*, collapsed by default.
- **Rows:** each row shows the title, the current value with its unit, and
  a dot when the value differs from the default.
  - Tapping a number opens a dialog with a text field. It checks the value
    against min/max and shows the range, and has Reset to default.
  - Booleans are switches; enums open a single-choice dialog.
- **Menu:** the overflow menu has *Reset all*, *Save to file…* (a
  `CreateDocument` picker, writing `dudepark-settings.json`) and *Load from
  file…* (`OpenDocument`). Loading accepts a settings file or a data export
  ([T14](data-export.md)), which contains the settings. From an export it
  applies only the values that differ from the defaults, and it skips
  `map.*` (the sender's view state). Viewing an import
  ([T14](data-export.md)) uses the file's settings in memory only and never
  writes `filesDir/settings.json`.
- **Help text:** each setting has a one-line description in string
  resources, shown under its title. The resource name is derived from the key
  (`setting_detection_maxGapMinutes_title` and `…_summary`), and a test
  checks that every key in the defaults file has both.

## Ticket

### T13: Settings · #36
- Test-first:
  - parsing the defaults, with a test that the real file parses;
  - overlay, unknown key, wrong type and out-of-range;
  - an atomic save and reload round trip;
  - the migration framework, with one identity step;
  - the resource-coverage test;
  - the `date` type and the percent → fraction function in
    `DetectionSettings`;
  - loading an export applies only non-default, non-`map.*` values.
- Move each constant in the table into the file and delete it from code.
  Existing tests build their settings from the defaults.
- The repository in `AppContainer`. The map filters read and write the
  `map.*` keys, and the `SavedStateHandle` keys are removed.
- The Settings screen and the Account menu entry.
- Docs:
  - a new settings article `docs/design/settings.md` with the file format,
    how to add a setting and the key table, linked from the docs index;
  - [ui](../design/ui.md) and [architecture](../design/architecture.md)
    (`core.settings`);
  - decisions and TODO;
  - a CLAUDE.md rule: "Tunable numbers are settings in
    `assets/settings/defaults.json`, never constants in code".

## Done when
T13 is merged with green checks. Every constant in the table is read from the
settings, and the docs describe what was built.
