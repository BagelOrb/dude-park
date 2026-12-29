# Export file format (`dudepark-export`, version 2)

One plain UTF-8 JSON file holds a time range of the recorded data (with the parking marks and class corrections), the settings that were in force and the app version, so
another phone can open it ([spec](../specs/data-export.md)) and a person or Claude can read it in a chat. Code: `ExportWriter`
(writes), `ExportReader` (reads), both in `core.export`; the byte-exact example is
`app/src/test/resources/export/golden-v2.json`.

Version 2 added the optional `parkingMarks` array, and a `labels` array that newer apps no longer write: the reader ignores it in an
older file. The reader accepts 1 and 2; `golden-v1.json` stays as the version 1 example.

## Example
```json
{
  "format": "dudepark-export",
  "formatVersion": 2,
  "exportedAt": "2026-12-21T18:30:00+01:00",
  "app": {"versionName": "0.2-66822f2", "versionCode": 1036427, "commit": "66822f2", "databaseVersion": 4},
  "device": {"model": "SM-S731B", "androidApi": 35},
  "timeZone": "Europe/Amsterdam",
  "range": {"from": "2026-12-20T18:30:00.000+01:00", "to": null, "choice": "last24h"},
  "settings": {"version": 1, "values": {
    "tracking.fixIntervalSeconds": 60,
    "map.timeRange": "last24h",
    "map.customFirstDay": null,
    "detection.maxGapMinutes": 5
  }},
  "fixes": [
    {"t": "2026-12-21T17:28:32.120+01:00", "lat": 52.2297001, "lon": 21.0122002, "acc": 12.0, "prov": "fused"},
    {"t": "2026-12-21T17:29:32.004+01:00", "lat": 52.2297105, "lon": 21.0122310, "acc": 9.5, "alt": 101.5, "spd": 0.4, "brg": 270.0, "prov": "fused"}
  ],
  "activityEstimates": [
    {"t": "2026-12-21T17:28:01.000+01:00", "in_vehicle": 0, "still": 100}
  ],
  "parkingMarks": [
    {"t": "2026-12-21T08:31:00.000+01:00", "lat": 52.2297001, "lon": 21.0122002, "created": "2026-12-21T12:00:00.000+01:00"}
  ]
}
```
(The real file lists every setting; this example shows four.)

## Fields
| Field | Meaning |
|-------|---------|
| `format`, `formatVersion` | Always `dudepark-export` and a whole number. A reader accepts every version up to the one it knows and refuses a newer one with a message. |
| `exportedAt` | When the file was written, to the second. |
| `app` | The build that wrote it: version name, version code, git commit and the Room database version. |
| `device` | Phone model and Android API level. |
| `timeZone` | The phone's zone when it exported. It only decides the offsets written next to the instants (see Times). |
| `range` | `from` (included) and `to` (excluded) of the locs in the file; `null` is open. `choice` is the time filter that was chosen: `today`, `last24h`, `last7d`, `all` or `custom`. |
| `settings` | The effective values of **every** setting at export time, not only the changed ones, so the reader knows each number that was in force. The same `{"version", "values"}` shape as the user's settings file, with the keys from [settings](settings.md). `map.*` keys are the sender's view state. |
| `fixes` | The location log inside the range, one record per line, in database order (by `id`, normally oldest first; do not rely on it). |
| `activityEstimates` | The activity estimates, one record per line, from the range's start minus `detection.estimateMaxAgeMinutes` (so the first loc still finds its estimate) to its end. |

### Loc record
| Key | Column | Unit | Always there |
|-----|--------|------|--------------|
| `t` | `time_millis` | ISO-8601 instant | yes |
| `lat`, `lon` | `latitude`, `longitude` | degrees | yes |
| `acc` | `accuracy_meters` | m (68 % radius) | no |
| `alt` | `altitude_meters` | m | no |
| `spd` | `speed_mps` | m/s | no |
| `brg` | `bearing_degrees` | degrees | no |
| `prov` | `provider` | text, e.g. `fused` | yes |
| `speedAccuracy` | `extra`, key `speedAccuracy` | m/s (one σ) | no |

A key whose value is unknown is **omitted**, never `null`. The database `id` is not exported.

Of the column `extra` ([data](data.md#the-extra-column-of-the-location-log)) each known fact has its own key; unknown ones are not
exported. Extra info never fails a file: a `speedAccuracy` that isn't a usable number (text, `true`, an object or list, `null`, negative,
not finite) is read as absent.

### Activity estimate record
`t` plus one confidence (0–100) per reported type, named like the stored columns: `in_vehicle`, `on_bicycle`, `on_foot`,
`walking`, `running`, `still`, `tilting`, `unknown`. A type that was not reported is omitted.

### Parking mark record (version 2)
`t` (the moment), `lat`, `lon`, `acc` (optional, as of a loc), `note` (optional) and `created` (falls back to `t`). Marks with `t` inside the range are written.
Database ids are not exported.

### Class correction record (version 2, optional)
`from`, `to`, `class` (`vehicle`, `bicycle`, `on_foot`, `still`) and `created` (falls back to `to`): what the user said that time was, by
merging activity periods. The array `classCorrections` has those of some time inside the range, the one made last at the end, and is left out
when there are none.

## Times
Every time is ISO-8601 to the millisecond (`range` and the records) or the second (`exportedAt`) with a UTC offset. The database
stores only epoch milliseconds, so the offset is the one `timeZone` had **at that instant** (daylight saving included), applied
at export time. Read the **instant** (`2026-12-21T17:28:32.120+01:00` is `16:28:32.120Z`) and ignore the zone: the offset shows
the clock of the exporting phone's zone, not necessarily where the person was. Epoch millis → file → epoch millis is exact.

## Compatibility
- New columns and settings arrive as new optional keys. A reader ignores keys it doesn't know.
- Leaving out an optional array needs no new version: readers of version 2 take a missing `labels` as none, so they open newer files.
- `formatVersion` is bumped when a field changes meaning. The reader keeps a test per accepted version (today:
  `ExportReaderTest.theCommittedFormatVersion1FileIsRead`).
- A file with anything unreadable in a record (other than the extra info of a loc, above; a missing `lat`, a time that isn't ISO or doesn't fit in epoch milliseconds) is refused as a whole, because a partly shown
  track would pass for the sender's.

## Reading it by hand
The numbers behind a map are `fixes` plus the `detection.*` values in `settings`: that is everything the detection ran on. The classes also follow
`classCorrections`. To
check one stop, take the locs between two times and read `acc` as the 68 % radius of each loc.
