# Settings

Every tunable number lives in one settings file instead of in code. The
behaviour is specified in [Spec: Settings](../specs/settings.md); this article
says how it is built and how to add a setting.

## Files
- **Defaults:** `app/src/main/assets/settings/defaults.json`. The only place a
  default value is written down; code never repeats one. It has a top-level
  `"version"` and a `"settings"` list. Each entry has `key`, `type` (`int`,
  `double`, `bool`, `date`, `enum`), `unit` (`s`, `min`, `h`, `m`, `%` or none),
  `default`, `min` and `max` (numbers) or `options` (enum), and `group`
  (`tracking`, `map`, `pins`, `detection`, `classification`: the section of the screen).
- **User file:** `filesDir/settings.json`:
  `{"version": 1, "values": {"<key>": <value>}}`, with only the values that
  differ from the default, keys sorted. It is written to `settings.json.tmp`
  and renamed over the real file, so a crash never leaves half a file.
- **Dates** are ISO `yyyy-MM-dd` strings (or `null`). The pair
  `map.customFirstDay` ≤ `map.customLastDay` is checked together: if the first
  is after the last, both fall back to `null`.

## Loading
`SettingsFormat.read` lays the user file over the defaults:
- a missing file means all defaults;
- a file that can't be read or parsed: see *A damaged file* below;
- unknown keys are ignored (downgrades, removed settings);
- a value of the wrong type or outside its min/max (a date: outside 1900–2100) falls back to the default,
  is logged, and is dropped from the file at the next save;
- a file of an older `version` goes through `SettingsMigrations` first: one
  pure function per version step (`SettingsMigration(from)`), each with a test.
  A newer file is read by its known keys. The steps are in `SettingsMigrations.STEPS`:
  - 1 → 2: `pins.onlyMove` goes; where it was on, `pins.showGuesses` is off.
  - 2 → 3: `pins.askOnlyOwn` is now `pins.askAboutGuesses`, with the value it had.

### A damaged file
A file whose content isn't a settings object, or has a version that can't be migrated, is replaced at start by the backup's
copy (`settings_snapshot`, below), or by the defaults if there is no usable copy. The same happens when there is no file but
one was set aside (a write failed after setting it aside).

A file that can't be read may be readable later, and so may a copy that can't be read. Then the start writes nothing: the
copy, or the defaults, apply in memory, and neither the file nor the copy changes until a setting is changed.

Before the first write over a file that wasn't used, it is renamed to `settings.json.unreadable` (then `.unreadable2` and
so on; none is replaced or deleted). If that fails, the file stays and the change is not saved, like any failed write. If the
copy couldn't be read, it is not written for the rest of that run.

A data export ([format](export-format.md)) carries its settings as `{"settings": {"version", "values"}}`.
`SettingsFormat.readExport` applies only the values that differ from the
default and skips `map.*` (the sender's view state).

## Carry over in the backup
`settings.json` is mirrored into the database table `settings_snapshot` after every change, reset and file load, at app start and
just before each backup snapshot (except as under *A damaged file*), so each backup file carries the settings ([data](data.md), [spec](../specs/settings-carry-over.md)).
Restore reads that row, `SettingsRepository.readText` parses it and `replaceAll` applies it exactly like loading a file: unknown keys ignored, invalid values
default, an older `version` through `SettingsMigrations` (so **any layout change needs a version bump and a step with a test**, or old
backups restore wrongly). A fresh install (no override outside `map.*`) applies it at once; otherwise the user chooses *Replace* or
*Keep mine*, unless both are the same outside `map.*` or the current ones only came from another backup: then those saved last count.

## Code (`core.settings`)
| Class | Role |
|-------|------|
| `SettingsSpec`, `SettingDef` | The parsed defaults with their constraints; `SettingDef.check(raw)` validates one value (type, range, options, date). |
| `Settings` | Immutable full set of values; `settings[key]` reads one as the type of its `SettingKey`, `value(name)` reads any by name; `changed()`; `withValues(changes)` (null if any is invalid). |
| `SettingsFormat` | Pure: read, overlay, write, read an export. |
| `SettingsRepository` | One instance, made by `AppContainer`. `settings: StateFlow<Settings>`, `set`, `update` (several values in one step), `reset`, `resetAll`, `exportTo(uri)`, `importFrom(uri)`. Each change is saved at once. |
| `SettingsStore` / `FileSettingsStore` | Reads and writes the text of the user file. |
| `SettingsDocuments` / `ContentResolverSettingsDocuments` | Reads and writes the files the user picks (URIs as strings). |
| `SettingKeys` | The keys code refers to, each a `SettingKey<T>` with the name and the Kotlin type of the value, so that `settings[key]` and `set(key, value)` with another type don't compile. `SettingKeysTest` checks every key against `defaults.json`. |

Loading a file through *Load from file…* replaces the values with those of a
settings file, or applies an export's non-default non-`map.*` values on top of
the current ones; anything else changes nothing.

## Where the settings go
- `ClassificationSettings` (`domain.classification`) is the parameter object of the classification
  ([spec](../specs/activity-classification.md)), built by `core.settings.classificationSettingsOf`: speeds in m/s,
  percents as fractions, and detection's gap and estimate age.
- `DetectionSettings` (`domain.detection`) is the parameter object of the
  detection functions (`mergeStationaryPeriods`, `estimateFor`'s max age,
  `filterInaccurate`'s limit). It is built from `Settings` by
  `core.settings.detectionSettingsOf`; `significanceFraction` is the only place percent
  becomes a fraction. Tests build it from the defaults file
  (`testDetection`), which they read from the source tree.
- `LocationRecorder` reads the loc and activity intervals when `run()` starts,
  so a change applies after Stop/Start. `BackupRefresher` reads its intervals on
  every saved loc (live). `GpsCheckViewModel` reads the timeout at each search.
- `MapViewModel` keeps no state of its own: the filters are `map.*` and
  `detection.*` settings, so they survive a restart, and a change in the
  Settings screen reaches the map at once through the flow.

- `ParkPinKeeper` reads the `pins.*` rules (`core.settings.parkPinRulesOf`) at every look (live), and `ParkingAnnouncer` `pins.notify*` at every new pin.

## Settings screen
One screen per `SettingsPage` (`SettingsScreen`, `SettingsViewModel`): Detection settings, Tracking, Backup, the raw data's map, and
Advanced. `settingsPageOf` gives each setting its page, by group; `SettingsPageTest` holds it to exactly one. A row shows title, summary, the
value with its unit and a dot when it differs from the default. A number or
date opens a dialog (range, *Reset to default*); a boolean is a switch; an enum
opens a single-choice dialog, for a pin's logo or colour with a picture of each option. The overflow of the settings menu has *Reset all*, *Save to
file…* (`dudepark-settings.json`) and *Load from file…*. The Filters sheet on
the map keeps its preset chips; a value that is no preset shows as a selected
"Custom: …" chip.

## Adding a setting
1. Add the entry to `defaults.json` (the default must be inside its range;
   `SettingsSpecTest` parses the real file).
2. Add `setting_<key with . → _>_title` and `…_summary` to `strings.xml`
   (and `…_option_<option>` for each enum option, `settings_section_<group>` for
   a new group). `SettingsStringsTest` fails until they exist.
3. Add a `SettingKey` of the matching type to `SettingKeys` (`int` → `Int`,
   `double` → `Double`, `bool` → `Boolean`, `enum` → `String`, `date` →
   `LocalDate?`) and pin its stored name in `SettingKeysTest`, which also
   fails while the file and `SettingKeys` differ. Read the value through
   `Settings`; never write the default in code. A detection setting also gets a
   field in `DetectionSettings` and `detectionSettingsOf`; its slider in the
   map's Filters sheet then appears by itself (give it `min` and `max`).
4. Add its row to *Keys* below.
5. If the meaning of an existing key changes, bump `"version"` in
   `defaults.json` and add a `SettingsMigration` with a test.

## Not settings
Drawing constants (dot sizes, zoom, style URL), identifiers (channel IDs,
routes), definitions (the 68 % of Android's accuracy and what derives from it,
`RADIUS_PER_SIGMA` = 1.510), plumbing (`MapViewModel.STOP_TIMEOUT_MILLIS`),
and the limits of `core.exits`, which must also work when the settings are what fails.

## Keys (version 3)
| Key | Type | Default | Range | Unit |
|-----|------|---------|-------|------|
| `tracking.resumeAfterRestart` | bool | true | | |
| `tracking.fixIntervalSeconds` | int | 60 | 10–3600 | s |
| `tracking.sparseIntervalSeconds` | int | 120 | 10–240 | s |
| `tracking.fastKmh` | int | 70 | 20–300 | km/h |
| `tracking.steadyMinutes` | int | 5 | 1–60 | min |
| `tracking.stayMinutes` | int | 6 | 5–240 | min |
| `tracking.activityIntervalSeconds` | int | 60 | 10–3600 | s |
| `tracking.stillMinutes` | int | 3 | 1–1440 | min |
| `tracking.stillConfidencePercent` | int | 75 | 51–100 | % |
| `tracking.noLocsMinutes` | int | 15 | 1–1440 | min |
| `tracking.backupAfterEditSeconds` | int | 10 | 1–600 | s |
| `tracking.fullBackupHours` | int | 24 | 1–168 | h |
| `tracking.backupDays` | int | 3 | 2–30 | |
| `tracking.backupMuchLessPercent` | int | 50 | 1–100 | % |
| `tracking.backupRetryMinutes` | int | 30 | 5–1440 | min |
| `tracking.gpsSearchTimeoutSeconds` | int | 60 | 5–600 | s |
| `map.timeRange` | enum | `last24h` | today, last24h, last7d, all, custom | |
| `map.customFirstDay`, `map.customLastDay` | date | none | | |
| `map.hideInaccurate` | bool | true | | |
| `map.mergeStationary` | bool | true | | |
| `map.showLegend` | bool | true | | |
| `map.showDetection`, `map.showParking`, `map.showSegments` | bool | true | | |
| `map.showParkPins`, `map.showRawData` | bool | true | | |
| `map.streetsPatienceSeconds` | int | 4 | 1–60 | s |
| `map.streetsBriefPatienceSeconds` | int | 2 | 1–60 | s |
| `map.streetsTimeoutSeconds` | int | 10 | 1–120 | s |
| `map.streetsRetrySeconds` | int | 30 | 10–3600 | s |
| `pins.automatic` | bool | true | | |
| `pins.notify` | bool | true | | |
| `pins.showGuesses` | bool | true | | |
| `pins.takeMeters` | int | 500 | 10–100000 | m |
| `pins.nearMeters` | int | 100 | 10–1000 | m |
| `pins.minTripMeters` | int | 300 | 50–5000 | m |
| `pins.minStopMinutes` | int | 5 | 1–60 | min |
| `pins.notifyLateMinutes` | int | 30 | 1–240 | min |
| `pins.walkMetersPerMinute` | int | 120 | 20–300 | m/min |
| `pins.runMetersPerMinute` | int | 300 | 120–600 | m/min |
| `pins.estimateLagMinutes` | int | 3 | 0–5 | min |
| `pins.lateStartWalkMinutes` | int | 1 | 0–5 | min |
| `pins.catchUpHours` | int | 24 | 1–168 | h |
| `pins.vehicleIcon`, `pins.bicycleIcon` | enum | `car`, `bicycle` | the logos of `PinIcon` | |
| `pins.vehicleColor`, `pins.bicycleColor` | enum | `blue`, `green` | the colours of `PinColor` | |
| `pins.candidateHours` | int | 24 | 1–168 | h |
| `pins.guessDays` | int | 14 | 1–365 | d |
| `pins.historyTrips` | int | 10 | 1–100 | |
| `pins.addMapMeters` | int | 5000 | 200–50000 | m |
| `pins.handAccuracyMeters` | int | 10 | 1–1000 (also of the ring itself) | m |
| `pins.ringViewRatio` | double | 4.0 | 2.5–20 | |
| `pins.askAboutGuesses` | bool | true | | |
| `pins.vehiclePicturePixels` | int | 256 | 64–1024 | px |
| `pins.spotPhotoPixels` | int | 1280 | 320–2048 | px |
| `pins.pictureQuality` | int | 85 | 10–100 | % |
| `detection.accuracyLimitMeters` | int | 50 | 5–500 | m |
| `detection.significancePercent` | double | 5.0 | 0.1–20 | % |
| `detection.maxGapMinutes` | int | 5 | 1–60 | min |
| `detection.maxJoinAccuracyMeters` | int | 100 | 5–1000 | m |
| `detection.estimateMaxAgeMinutes` | int | 2 | 1–30 | min |
| `detection.errorCorrelationMinutes` | double | 5.0 | 0.5–60 | min |
| `detection.maxBridgeGapMinutes` | int | 30 | 1–240 | min |
| `detection.movingConfidencePercent` | int | 50 | 1–100 | % |
| `detection.walkingSpeedMetersPerMinute` | int | 80 | 20–200 | m/min |
| `detection.positionReachMinutes` | int | 30 | 10–120 | min |
| `detection.minStopLocs` | int | 5 | 3–30 | locs |
| `detection.jumpSpeedKmh` | int | 30 | 10–1000 | km/h |
| `classification.stillSpeedSpreadKmh` | double | 1.0 | 0.1–10 | km/h |
| `classification.onFootSpeedKmh` | double | 4.8 | 1–15 | km/h |
| `classification.onFootSpeedSpreadKmh` | double | 2.0 | 0.5–10 | km/h |
| `classification.bicycleSpeedKmh` | double | 16.0 | 5–45 | km/h |
| `classification.bicycleSpeedSpreadKmh` | double | 6.0 | 1–20 | km/h |
| `classification.vehicleSpeedKmh` | double | 45.0 | 10–200 | km/h |
| `classification.vehicleSpeedSpreadKmh` | double | 28.0 | 5–100 | km/h |
| `classification.onFootStandstillPercent` | int | 10 | 0–90 | % |
| `classification.bicycleStandstillPercent` | int | 10 | 0–90 | % |
| `classification.vehicleStandstillPercent` | int | 15 | 0–90 | % |
| `classification.speedOutlierPercent` | double | 5.0 | 0.1–50 | % |
| `classification.maxSpeedKmh` | double | 200.0 | 50–1000 | km/h |
| `classification.defaultSpeedAccuracyKmh` | double | 2.0 | 0.1–30 | km/h |
| `classification.defaultAccuracyMeters` | int | 50 | 5–1000 | m |
| `classification.speedWeightPercent` | int | 100 | 0–500 | % |
| `classification.distanceWeightPercent` | int | 100 | 0–500 | % |
| `classification.estimateWeightPercent` | int | 150 | 0–500 | % |
| `classification.estimateFloorPercent` | double | 5.0 | 0.1–50 | % |
| `classification.evidenceMinutes` | double | 1.0 | 0.1–30 | min |
| `classification.distanceWindowMinutes` | double | 2.0 | 0–30 | min |
| `classification.typicalPeriodMinutes` | int | 20 | 1–240 | min |
| `classification.directRideChangePercent` | double | 2.0 | 0.1–100 | % |
| `classification.minPeriodMinutes` | double | 2.0 | 0–30 | min |
| `battery.capacityMah` | int | 4500 | 500–30000 | mAh |
| `battery.mahPerLoc` | double | 0.1 | 0–10 | mAh |
| `battery.mahPerEstimate` | double | 0.005 | 0–10 | mAh |
| `app.developerMode` | bool | false | | |
