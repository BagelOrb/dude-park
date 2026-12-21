# Spec: Export and import data files

**Status:** built (T14); phone verification is open in [TODO](../../TODO.md) · **Ticket:** T14 [#37](https://github.com/BagelOrb/dude-park/issues/37)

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
    {"t": "2026-12-21T17:28:32.120+01:00", "lat": 52.2297001, "lon": 21.0122002, "acc": 12.0, "prov": "fused"},
    ...
  ],
  "activityEstimates": [
    {"t": "2026-12-21T17:28:01.000+01:00", "in_vehicle": 0, "still": 100},
    ...
  ]
}
```

- **Settings:** the effective values, all keys, not only the changed ones,
  so the reader knows every number that was in force.
- **Times:** ISO-8601 to the millisecond. The database stores only epoch
  millis, so the offset comes from the zone at export time (`timeZone` in the
  header) applied to each instant. A reader sees local clock times for that
  zone, not necessarily the zone the user was in then, and reads the instant,
  ignoring the zone. The round trip (epoch millis → file → epoch millis) is
  exact.
- **Fixes:** the keys are `t` (time), `lat`, `lon`, `acc`, `alt`, `spd`,
  `brg` and `prov` (the columns `latitude`, `longitude`, `accuracy_meters`,
  `altitude_meters`, `speed_mps`, `bearing_degrees` and `provider`). A key
  whose value is null is omitted. The database `id` is not exported. New
  columns are added as new optional keys.
- **Activity estimates:** `t` plus one key per reported type, named like the
  stored columns: `in_vehicle`, `on_bicycle`, `on_foot`, `walking`,
  `running`, `still`, `tilting`, `unknown`. A type that was not reported is
  omitted.
- **Versioning:** `formatVersion` is bumped when a field changes meaning. The
  reader accepts every older version, with a test per version, and refuses a
  newer one with a clear message.
- **Documentation:** the format is documented in
  [export-format](../design/export-format.md), with an example. That is the page to point Claude to.

## Export
- **Where:** Account › **Data** is a new menu entry that holds Export,
  Import and the T6 *Restore from backup*, which moves here from About.
- **Export…** opens a dialog:
  - the range, with the same choices as the map's time filter and the map's
    current choice preselected;
  - the number of fixes and estimates it will contain;
  - the location-history warning.
- **Share** writes the file to the cache and opens the Android share sheet
  (`ACTION_SEND`, `application/json`, through a `FileProvider`). Plumbing: a
  FileProvider `<provider>` in the manifest (`grantUriPermissions`),
  `res/xml/file_paths.xml` with the cache directory `exports/`, and
  `FLAG_GRANT_READ_URI_PERMISSION` on the intent.
  **Save…** writes it with a `CreateDocument` picker. The file name is
  `dudepark-export-<first day>_<last day>.json` (local days; an open start is my oldest fix, an open end today).
- **Background work:** the export runs off the main thread and streams. The
  DAOs get a chunked query with keyset paging on `id` (1000 rows per chunk),
  because today's repositories only expose a `Flow<List<…>>` of everything.
  The writer is hand-written (no JSON library), one record per line, with a
  tested JSON string-escape helper, so the golden file is byte-exact.

## Import (view a shared file)
- **Opening a file:** Account › Data › **Open export…** (`OpenDocument`,
  `application/json`) reads the file into a separate Room database,
  `imported.db` (the same `DudeParkDatabase` class on another file name),
  which replaces any earlier import. The app also registers intent filters
  so a file shared from a chat app opens the same way:
  - `ACTION_VIEW` with the categories DEFAULT and BROWSABLE, and `ACTION_SEND`
    with DEFAULT;
  - the `content` scheme, and the MIME types `application/json`,
    `application/octet-stream` and `text/plain` (chat apps often deliver
    `.json` as one of the last two);
  - `ACTION_SEND` carries the file in `EXTRA_STREAM`, not in the intent data;
  - `MainActivity` is `singleTop` and handles `onNewIntent`, because the app
    is usually already running.
- **Viewing the import:** while an import is open, the Map and Timeline tabs
  show the imported data instead of your own, with a banner at the top:
  "Viewing <file name> · <model> · <range> · Close".
  - Detection uses the file's settings while viewing, so the sender's
    result is reproduced. A switch in the banner's menu, "Use my settings",
    compares the two.
  - The Status tab and recording are not affected: tracking keeps writing to
    your own database.
  - Viewing uses the file's settings in memory only; they are never written
    to `filesDir/settings.json`.
- **Close:** closing deletes `imported.db` and switches back.
- **Cold start:** an opened import does not survive a cold start: the app
  starts on the user's own data. The file stays and can be reopened from
  Account › Data.
- **Errors:** a refused file (wrong `format`, a newer `formatVersion`,
  invalid JSON) shows the reason and changes nothing. The import is written
  to `imported.db.tmp` in one transaction and renamed over `imported.db` only
  when complete, so a failure leaves the previous import untouched.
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
  - the JSON string-escape helper (quotes, backslash, control characters);
  - the chunked query: keyset paging returns every row once, across chunk
    boundaries;
  - streaming 10 000 fixes holds at most one chunk of rows at a time (the
    test counts held rows, not heap size);
  - a failed import leaves the previous `imported.db` untouched.
- The Data menu with Export, Open export and Restore (moved from About), the
  intent filters, the FileProvider and the import banner. The same PR
  removes the Restore button from About ([T15](about-overview.md)).
- Docs:
  - [data](../design/data.md) with the format;
  - [ui](../design/ui.md) and decisions;
  - TODO: phone verification, and "share a failure case" added to the
    workflow docs.

## Status notes
- Built as specified, with these details (also in the [decision log](../decisions.md)): the Map was the only tab that showed an
  import until [T17](timeline-and-activity-colors.md), whose Timeline tab reads the same `DataSource` and shows the banner too;
  while viewing, the time range is *all* in memory (the import already is the sender's range) and the filter changes of the
  Filters sheet change the in-memory copy only; the export's estimates start `detection.estimateMaxAgeMinutes` before the range;
  *Load from file…* in Settings already read exports since T13 and is covered by a test with the real writer.

## Done when
T14 is merged with green checks. A file exported on one phone opens on
another and shows the same map, and the docs describe the format.
