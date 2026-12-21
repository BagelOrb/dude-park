# Spec: Export and import data files

**Status:** ready · **Ticket:** T14 [#37](https://github.com/BagelOrb/dude-park/issues/37)

## Goal
Share a failure case. One tap writes a time range of the recorded data, the
settings and the app version to one plain JSON file. Another phone can open
that file and see exactly what the sender saw, and Claude can read it in a
chat.

## Out of scope
- Mixing someone else's data into your own database. An imported file is
  only viewed.
- Anonymising locations. The export dialog warns that the file contains
  location history.
- Compression. The file is about 0.3 MB per tracked day.

## File format (`dudepark-export`, version 1)
One UTF-8 JSON object, pretty-printed with one record per line so that it
reads and diffs well:

```json
{
  "format": "dudepark-export",
  "formatVersion": 1,
  "exportedAt": "2026-12-21T18:30:00+01:00",
  "app": { "versionName": "0.2-66822f2", "versionCode": 1036427, "commit": "66822f2", "databaseVersion": 2 },
  "device": { "model": "SM-S731B", "androidApi": 35 },
  "timeZone": "Europe/Amsterdam",
  "range": { "from": "2026-12-20T18:30:00+01:00", "to": null, "choice": "last24h" },
  "settings": { "version": 1, "values": { "detection.maxGapMinutes": 5 } },
  "fixes": [
    {"time": "2026-12-21T17:28:32.120+01:00", "lat": 52.2297001, "lon": 21.0122002, "accuracy": 12.0},
    ...
  ],
  "activityEstimates": [
    {"time": "2026-12-21T17:28:01.000+01:00", "IN_VEHICLE": 0, "STILL": 100},
    ...
  ]
}
```

- **Settings:** the effective values, all keys, not only the changed ones,
  so the reader knows every number that was in force.
- **Times:** ISO-8601 with the device's offset at that moment, to the
  millisecond. A reader then sees local clock times, and the conversion back
  to epoch millis is exact.
- **Fixes:** `accuracy` is omitted when unknown. Each record carries every
  column of the table, so new columns are added as new optional fields.
- **Activity estimates:** only the types that were reported, with the type
  names of `ActivityType`.
- **Versioning:** `formatVersion` is bumped when a field changes meaning. The
  reader accepts every older version, with a test per version, and refuses a
  newer one with a clear message.
- **Documentation:** the format is documented in
  `docs/design/data.md`, with an example. That is the page to point Claude to.

## Export
- **Where:** Account › **Data** is a new menu entry that holds Export,
  Import and the T6 *Restore from backup*, which moves here from About.
- **Export…** opens a dialog:
  - the range, with the same choices as the map's time filter and the map's
    current choice preselected;
  - the number of fixes and estimates it will contain;
  - the location-history warning.
- **Share** writes the file to the cache and opens the Android share sheet
  (`ACTION_SEND`, `application/json`, through a `FileProvider`).
  **Save…** writes it with a `CreateDocument` picker. The file name is
  `dudepark-<yyyyMMdd-HHmm>-<range>.json`.
- **Background work:** the export runs off the main thread with streaming
  JSON, so a week of data doesn't load into memory at once.

## Import (view a shared file)
- **Opening a file:** Account › Data › **Open export…** (`OpenDocument`,
  `application/json`) reads the file into a separate Room database,
  `imported.db`, which replaces any earlier import. The app also registers
  for `ACTION_VIEW` / `ACTION_SEND` of `application/json`, so a file shared
  from a chat app opens the same way.
- **Viewing the import:** while an import is open, the Map and Timeline tabs
  show the imported data instead of your own, with a banner at the top:
  "Viewing <file name> · <model> · <range> · Close".
  - Detection uses the file's settings while viewing, so the sender's
    result is reproduced. A switch in the banner's menu, "Use my settings",
    compares the two.
  - The Status tab and recording are not affected: tracking keeps writing to
    your own database.
- **Close:** closing deletes `imported.db` and switches back.
- **Errors:** a refused file (wrong `format`, a newer `formatVersion`,
  invalid JSON) shows the reason and changes nothing.
- **Code:**
  - `core.export` holds `ExportWriter`, `ExportReader` and the model.
    These are pure and tested.
  - The repositories get a `DataSource` switch, own or imported, that the
    map and timeline view models observe.

## Ticket

### T14: Export and import · #37
**Blocked by:** T13 (#36), because the settings are part of the file.
- Test-first:
  - a writer → reader round trip, with and without accuracy, estimates,
    an empty range and offsets across a DST change;
  - the reader refuses a wrong format, a newer version and invalid JSON;
  - a golden file test: a small committed example under
    `app/src/test/resources` matches the writer's output byte for byte;
  - streaming 10 000 fixes stays under a memory bound.
- The Data menu with Export, Open export and Restore (moved from About), the
  intent filter and the import banner.
- Docs:
  - [data](../design/data.md) with the format;
  - [ui](../design/ui.md) and decisions;
  - TODO: phone verification, and "share a failure case" added to the
    workflow docs.

## Done when
T14 is merged with green checks. A file exported on one phone opens on
another and shows the same map, and the docs describe the format.
