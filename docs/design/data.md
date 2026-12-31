# Data storage

All recorded data lives in one Room (SQLite) database, `dudepark.db`, in the
app's private storage. The location log never goes to cloud backup
(`allowBackup="false"`).

## Keeping the data
| Situation | What keeps the data |
|-----------|---------------------|
| Install a newer APK over the app | Same signing key (committed debug keystore) and a higher version code: Android updates in place. See [build](../development/build.md). |
| Storage format changes | Room migrations (below). |
| Uninstall | `hasFragileUserData`: Android 10+ may offer "keep app data". Independently, a backup copy in `Documents/DudePark/` (Android 11+ only) survives the uninstall. |
| Damaged database | The file is set aside, not deleted, and the backup copies from before stay ([below](#a-damaged-database)). |
| Reinstall after uninstall | *Restore from backup* (Settings › Data & storage) merges a picked backup file into the database. |

## The `extra` column of the location log
`location_fix.extra` is nullable text: a JSON object with optional facts about a loc. `null` for every loc of before version 6 and for a
loc without any. One key is known: `speedAccuracy` (m/s, one σ; recorded on Android 8+). Nothing may require it. In code it is
`Loc.extra` (`LocExtra`); `LocExtraCodec` reads unknown keys, wrong types, negative numbers and text that isn't JSON as absent, never
as an error. A restore copies the text as it is, so keys of a newer app survive; the next known fact needs no new database version.

## Parking marks
`parking_marks(id, time_millis, lat, lon, note, created_millis)`: where a vehicle was parked, set by the user. Its own table: the
location log is never edited and detection never reads it. While an export is open, parking mark writes refuse.

## Class corrections
`class_corrections(id, start_millis, end_millis, activity_class, created_millis)`: the time of an activity period that the user merged into
one beside it, and the class it got (by name). It goes over the classification; of two that overlap, the one made last counts. The log itself
is never changed, so deleting the row undoes the merge. While an export is open, writes refuse. A restore adds the rows that aren't there yet (same time, class and
moment of making).

## The `labels` table
`labels(id, start_millis, end_millis, label_class, note, created_millis, updated_millis)` holds the periods the user labelled in older
versions of the app. Nothing reads them on screen or exports them any more; the table stays so that no data is deleted, and a restore
keeps it complete (below).

## Park pins
`park_pins(id, time_millis, lat, lon, transport, created_millis, removed_millis, removed_by, vehicle_id,
kept_millis, said_millis, moved_lat, moved_lon, note,
set_by_hand, accuracy_meters, moved_accuracy_meters, trip_said_millis)`: where a drive or ride ended ([spec](../specs/park-pins.md)),
`transport` stored by name (`VEHICLE`, `BICYCLE`). `core.pins.ParkPinKeeper` adds and removes them from the log. Removing sets
`removed_millis` and `removed_by` (`TRIP`, `USER` or `CORRECTION`) and keeps the row, so a second look at the same log doesn't add the pin again; a removal by a
trip can be taken back by a later look, one by the user only by *Undo*. A `CORRECTION` is a trip that
the user said it was, and as final. The pin that this trip had wrongly taken has the start of the trip in `kept_millis` and the moment the user
said so in `said_millis`: no trip from before that takes it again. `vehicle_id` is the row in `vehicles` the pin is of. The keeper
sees to it that every pin has one (below); `null` is only for the moment until it has.

`moved_lat` and `moved_lon` are where the user put the pin, `null` while that is nowhere else: `lat` and `lon` stay where the app found
it, by which the pin's trip is known. Moving it, also back, sets `said_millis`: no trip from before takes it
from its new place. `accuracy_meters` is how accurate `lat` and `lon` are and `moved_accuracy_meters` the same of the user's place, as the
`accuracy_meters` of a loc; `null` is unknown. Only another accuracy is a move too, to the same place. `note` is the user's, about this parking.

`spot_photos(kind, spot_id, photo)`: the photo of one parking as a JPEG file, of a row in `park_pins` (`kind` is `PIN`) or `parking_marks`
(`MARK`). Its own table, so that reading lists of pins doesn't read photos. The photo of a deleted mark stays until the next start of the
app. No photo is larger than 1.9 MB: Android can't read a row of more than 2 MB back.

`set_by_hand` is 1 for a pin that the user set, or claimed: it needs no trip that ended there.

`trip_said_millis` is when the user last said, in the history, what the trip that ended here was with; `null` when they never did. The keeper
leaves everything of that transport up to the last pin from before that moment as it is, or it would undo what they put right. A pin whose
vehicle was elsewhere later, without a known trip that took it, went by a `CORRECTION` just before it was there.

## Vehicles
`vehicles(id, transport, created_millis, name, icon, color, picture, is_known, plate)`: anything one parks ([spec](../specs/vehicles.md)).
All parkings of one vehicle point to its one row, and nothing about it is copied to them: a new name is one change of that row.
`is_known` (in code `isTracked`) is 1 for a [tracked vehicle](../specs/tracked-vehicles.md) and 0 while the user has said nothing about it. Then it can be a bus, so the lists don't
offer it, its pins are guesses, and which pins are of it is only what the app thinks. `domain.pins.vehicleLinks` works that out for the pins without a vehicle, by the trips that took one pin and
left the next: with a tracked vehicle, before or after it, or else a new one that isn't. Two of those that such a pin connects become one. The keeper does so after
each look, so also at the first start after an update and after a restore. Saying something about it makes it a tracked one, for all its parkings. `icon` and
`color` are options of `pins.vehicleIcon` and the like; `null`, or an option this version doesn't know, means the one in the settings.
`plate` is the number plate as the user typed it, only for them to look up: nothing is matched by it.
`picture` is a small square JPEG in the table itself, so that the backup copy holds it. A photo that is being taken waits in
`cache/camera/` and is deleted once it is read. A tracked vehicle that the user removed (`Vehicle.isFormer`) has `is_known` 0 but still its name, look or number plate, which one that the user
never said anything about can't have: its pins are no guesses, and it is neither linked, offered, claimed nor forgotten.
A vehicle is always stored together with a pin. One without a name, look or number plate that a swap leaves without a place is no longer tracked. It is only deleted when *Undo* takes back what made it (a swap, or saying where it stands),
and never while a pin is of it.

## Backup copy and restore
- **Backup copy** (Android 11+; Android 7–10 get none, because `VACUUM INTO` needs SQLite 3.27 and Android 10 ships 3.22): `DatabaseSnapshot`
  runs `VACUUM INTO` a cache file on the live database (a consistent copy,
  also of the WAL), and `MediaStoreBackupTarget` writes it to
  `Documents/DudePark/dudepark-backup-<date>-<time>-<install id>.db` through `MediaStore` (no
  permission). The install id is a random UUID in private SharedPreferences;
  the content URI, time and size of each copy are remembered there. Each backup inserts a new entry,
  writes it completely, remembers it and only then deletes older ones of this install, so no copy is ever truncated half-way
  (a failed write deletes the partial new entry and keeps the others). Until it is complete the entry is *pending* (`IS_PENDING`): other apps
  don't see it. When the app is ended while writing, as by the restart after [damage](#a-damaged-database), nothing remembers the partial entry, and
  `MediaStore` deletes it itself after about a week. Files
  this install doesn't remember are never touched or deleted, so after reinstalls
  those of earlier installs are still there.
- **Which copies stay** (`BackupKeeping`): the newest, and the last one of the days before, of `tracking.backupDays` (3) days with a backup
  in all. Also every copy that the new one is smaller than `tracking.backupMuchLessPercent` (50) of: something may have gone wrong with
  the data. A small new copy is still written, so backups go on; the large one goes once a copy holds enough again.
  Versions that kept one copy didn't remember its size; it is asked from the file, and while that can't be read, the copy stays.
- **When:** `BackupRefresher` (called by `LocationRecorder`) backs up when
  tracking stops and, while tracking, after a saved loc if the last attempt
  was ≥ 30 minutes ago. A failure is logged and ignored; it never stops
  tracking. After each successful backup `BackupRefresher` writes `lastBackupAt` to the
  persisted `BackupState`; About shows it ("never" until then; not written on Android 10 and older,
  where there is no backup copy).
  After a parking mark, park pin or class correction change, `EditBackup` backs up once the
  edits have paused for `tracking.backupAfterEditSeconds` (10), unless
  tracking is on, whose own backups cover it.
  After a restore it backs up at once, so that new [damage](#a-damaged-database) finds a copy with everything in it.
- **Restore:** *Restore from backup* in Settings › Data & storage picks a file with the
  system picker; `BackupRestorer` copies it to the cache, reads
  `PRAGMA user_version` (newer than `DudeParkDatabase.VERSION` → refused,
  nothing changed), opens it as a separate `DudeParkDatabase` (Room migrates
  older versions) and inserts, in one transaction, every loc and activity
  estimate whose time doesn't exist in the live database (new ids). Parking marks are added unless the same one exists (its
  time, and its place or when it was made, as it can have been moved since). Park pins too (class, time and place), whether the stored one was removed or not; the keeper then looks at the log anew.
  An older backup brings back a vehicle that was removed since and has no name, look or number plate.
  Vehicles that aren't and never were tracked are left out, and those here forgotten: the keeper links their pins anew, now that there are more. Tracked
  vehicles are added unless one of the same transport and creation time exists, which then keeps its own name, look and number plate; the added pins point to the ids they have here,
  and a stored pin without a vehicle gets that of the backup, but not what a swap said in it. So does a stored pin or mark get the note, the photo and,
  for a pin, the user's place if it has none itself. Label rows of the backup that the live
  table lacks (same start, end and class: already there) are copied as they are, and the result message doesn't count them. A file that
  isn't a Dude Park database gives an error message, and a failure while
  writing into the live database (rolled back) gets its own message. Restoring several backups
  in turn is fine.
- **Backing up a damaged database** fails, as `VACUUM INTO` reads all of it, and leaves the copies as they are.
- **Settings in the backup:** the table `settings_snapshot` holds one row (`id` = 1, `json` = the text of `settings.json`,
  `savedAt` = epoch millis), so the snapshot carries the settings. `SettingsRepository` hands every new file text to the
  `SettingsMirror` seam; `RoomSettingsMirror` writes the row on an IO coroutine through one lock and keeps only the newest
  waiting text (serial and conflated: an older text never lands last). A mirror write never blocks or fails `apply()`; an error is
  logged and the next sync repairs it. It also syncs at app start (`AppContainer`) and, with a flush, just before each snapshot
  (`SnapshotBackup`'s `beforeSnapshot`), so a user who never opens Settings still gets them in the backup. The row keeps its
  `savedAt` when the text is unchanged. `imported.db` never gets or reads a row; `settings.json` stays the source of truth.
  On restore, `BackupRestorer` reads the backup's row into `RestoreResult.Restored.settings` and never copies it into the live
  database; `DataViewModel` then applies it (fresh install: no override outside `map.*`) or asks *Replace* / *Keep mine*, through
  `SettingsRepository.readText` (parsed once, before any dialog) and `replaceAll`. A backup without a row (from an older version, migrated by Room to an empty table) or with unreadable
  JSON restores the data, leaves the settings alone and says so. See the [spec](../specs/settings-carry-over.md).
- Not backed up: anything outside the database (there is none yet). A change
  to the backup format is a database change: it follows the migration rules.

## A damaged database
When SQLite finds the database damaged, Android's default is to delete it. `SetAsideOpenHelperFactory` replaces that for `dudepark.db`:
1. `DatabaseDamageLog.onDamaged` stores, in one write that is on disk before anything else happens, that there was damage and which backup
   copy was the last, and forgets the remembered copies. So no later backup deletes one from before the damage, however long it takes the user to notice.
2. The file is renamed to `dudepark.db.corrupt`, with its `-wal`, `-journal` and `-shm`, which can hold the newest rows. A next one is
   `.corrupt2` and so on; none is ever replaced or deleted. Renaming needs no free space. When it fails, everything stays where it was.
3. The next open makes an empty database. Damage found while opening is over with that.
4. Damage found by a query on the open database closes it, and Room can't go on with a closed one: a restore would fail too. So `restartApp` ends the process at
   once. Home opens again if the app was in view, and Android resumes a recording as after any end of the process ([location](location.md#keeps-running)): when it
   refuses, there is a notification. Locs not saved yet are lost. When earlier damage isn't dealt with yet at that moment, the app isn't restarted, or a
   broken storage would have it restart for ever; what it does then fails until it is started again. Only the first such call in a run of the app sets anything aside, because other
   threads can report the same damage after the new database is there.

`DamageNotice` on Home ([ui](ui.md#home-homescreen--homeviewmodel)) tells the user, until a backup is restored or it is dismissed. It restores the last copy from before the damage at once, and
asks for a file when there was none or it can't be read. It leaves the settings alone: `settings.json` wasn't damaged. The files that were set aside are in the
app's private storage; nothing in the app opens them.
`imported.db` and the copy that a restore reads keep Android's default, as both can be made again.

## Export and the import database
- **Export:** *Export…* in Settings › Data & storage writes a time range of the log, the effective settings and the app version to one JSON
  file ([format](export-format.md)). `ExportWriter` is hand-written and streams: the DAOs have a keyset-paged query
  (`WHERE id > :afterId … ORDER BY id LIMIT 1000`, through `readInChunks` of both repositories), so the writer holds one chunk of
  1000 rows at a time. Share writes to `cache/exports/` (older exports there are deleted first) and hands it to the share sheet
  through a `FileProvider` (`res/xml/file_paths.xml`); Save writes to a document the user picks.
- **Import:** *Open export…*, or a file opened from / shared to another app (`ACTION_VIEW` / `ACTION_SEND` filters on
  `MainActivity`, which is `singleTop`), is read by `ExportReader` and written to a **second Room database, `imported.db`**
  (the same `DudeParkDatabase` class and entities as `dudepark.db`, in the same folder, rollback journal instead of WAL). It is
  only viewed, never merged into your own data. Atomic: the rows go in one transaction to `imported.db.tmp`, which is renamed over
  `imported.db` only when complete, so a failure leaves the previous import untouched; a leftover `.tmp` is replaced next time.
  *Close* deletes `imported.db`, and so does every app start (`DataSource` init): an import never survives a cold start.
- **No migration:** `imported.db` is always created fresh at the current schema and deleted at the next start, so it has no data to
  migrate and adds no database version; the user's `dudepark.db` is not touched by any of this (no destructive change).
- **What the Map and the Timeline read:** `DataSource` switches between the own repositories and the import's, with settings in memory while an
  import is open (see [ui](ui.md)). `ViewedData.current` holds whose log it is (a key that is new for each opened export) and its settings in one value.

## Migration rules
- Never enable `fallbackToDestructiveMigration`.
- Every database version has an exported schema in `app/schemas/`; never edit
  an exported schema after it is merged.
- Raising the version always comes with an `AutoMigration` or a `Migration`
  in the same PR, and a case in the migration test that creates the old
  version with sample rows and checks them after migrating to the newest
  version.
- Add a row to the table below.
- A backup file from an older version is migrated when it is restored.

## Migration tests
`MigrationTest` (`app/src/test/.../core/database/`) runs on Robolectric with
Room's `MigrationTestHelper`. For every version from 1 up to
`DudeParkDatabase.VERSION` it creates that version's database from its
exported schema, fills it with sample locs, migrates to the newest version
with schema validation and checks the locs, and that every row of every table
is still the same (with `extra` null for rows from before version 6). **When you raise the version, add
the new version to the `seeders` map in that test** (a test fails if one is
missing); the loop then covers the new migration. The schemas reach the test as
assets: `app/build.gradle.kts` adds `app/schemas` to the `debug` assets,
because Robolectric only sees the main variant's assets (the JSON files, a few
KB, are also packaged in the debug APK).

## Database versions
| DB version | Changes | Migration |
|------------|---------|-----------|
| 1 | `location_fix` table | — |
| 2 | `activity_estimate` table (time, one nullable confidence column per activity type) | `AutoMigration(1, 2)` |
| 3 | `settings_snapshot` table (one row: the settings file text and when it was saved) | `AutoMigration(2, 3)` |
| 4 | `labels` and `parking_marks` tables | `AutoMigration(3, 4)` |
| 5 | `park_pins` table | `AutoMigration(4, 5)` |
| 6 | nullable column `extra` on `location_fix` (JSON text with optional facts about a loc) | `AutoMigration(5, 6)` |
| 7 | `vehicles` table; nullable column `vehicle_id` on `park_pins` | `AutoMigration(6, 7)` |
| 8 | nullable columns `kept_millis` and `said_millis` on `park_pins` | `AutoMigration(7, 8)` |
| 9 | `spot_photos` table; nullable columns `moved_lat`, `moved_lon` and `note` on `park_pins` | `AutoMigration(8, 9)` |
| 10 | column `is_known` on `vehicles` (1 for those from before) | `AutoMigration(9, 10)` |
| 11 | `class_corrections` table | `AutoMigration(10, 11)` |
| 12 | column `set_by_hand` on `park_pins` (0 for those from before) | `AutoMigration(11, 12)` |
| 13 | nullable column `plate` on `vehicles` | `AutoMigration(12, 13)` |
| 14 | nullable columns `accuracy_meters` and `moved_accuracy_meters` on `park_pins`, and `accuracy_meters` on `parking_marks`; pins at the time of a loc get its accuracy, as do marks that are also still at its place | `AutoMigration(13, 14)` with `AccuracyFromLog` |
| 15 | nullable column `trip_said_millis` on `park_pins` | `AutoMigration(14, 15)` |

Which app versions and commits use which database version:
[versions](../development/build.md#versions).

## Errors of the app
`CrashRecorder` is set in `DudeParkApplication.attachBaseContext`, before anything else of the app exists. It writes an uncaught error on
a thread of its own, waits at most 2 s for it, and always hands the error on to Android's handler, which ends the app. `CrashLog`
keeps the last 5, each a text file in `no_backup/crashes/` (time, version, thread, stack trace; a long recursion loses its middle).
They never leave the phone by themselves: they are in no backup and no [export](export-format.md). What *Copy all* on
[About](ui.md#settings-featureaccount) takes along has no messages of errors (`withoutMessages`).
