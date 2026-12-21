# Data storage

All recorded data lives in one Room (SQLite) database, `dudepark.db`, in the
app's private storage. The location log never goes to cloud backup
(`allowBackup="false"`).

## Keeping the data
| Situation | What keeps the data |
|-----------|---------------------|
| Install a newer APK over the app | Same signing key (committed debug keystore) and a higher version code: Android updates in place. See [build](../development/build.md). |
| Storage format changes | Room migrations (below). |
| Uninstall | `hasFragileUserData`: Android 10+ may offer "keep app data". Independently, a backup copy in `Documents/DudePark/` (one file per install, Android 11+ only) survives the uninstall. |
| Reinstall after uninstall | *Restore from backup* merges a picked backup file into the database. |

## Backup copy and restore
- **Backup copy** (Android 11+; Android 7–10 get none, because `VACUUM INTO` needs SQLite 3.27 and Android 10 ships 3.22): `DatabaseSnapshot`
  runs `VACUUM INTO` a cache file on the live database (a consistent copy,
  also of the WAL), and `MediaStoreBackupTarget` writes it to
  `Documents/DudePark/dudepark-backup-<install id>.db` through `MediaStore` (no
  permission). The install id is a random UUID in private SharedPreferences;
  the entry's content URI is remembered there. Each backup inserts a new entry,
  writes it completely, remembers its URI and only then deletes the previous
  entry this install created, so the only backup is never truncated half-way
  (a failed write deletes the partial new entry and keeps the old one). Files
  this install didn't create are never touched or deleted, so after reinstalls
  several backup files exist.
- **When:** `BackupRefresher` (called by `LocationRecorder`) backs up when
  tracking stops and, while tracking, after a saved fix if the last attempt
  was ≥ 30 minutes ago. A failure is logged and ignored; it never stops
  tracking. After each successful backup `BackupRefresher` writes `lastBackupAt` to the
  persisted `BackupState`; About shows it ("never" until then; not written on Android 10 and older,
  where there is no backup copy).
- **Restore:** *Restore from backup* on the About screen (Account tab) picks a file with the
  system picker; `BackupRestorer` copies it to the cache, reads
  `PRAGMA user_version` (newer than `DudeParkDatabase.VERSION` → refused,
  nothing changed), opens it as a separate `DudeParkDatabase` (Room migrates
  older versions) and inserts, in one transaction, every fix and activity
  estimate whose time doesn't exist in the live database (new ids). A file that
  isn't a Dude Park database gives an error message, and a failure while
  writing into the live database (rolled back) gets its own message. Restoring several backups
  in turn is fine.
- Not backed up: anything outside the database (there is none yet). A change
  to the backup format is a database change: it follows the migration rules.

## Migration rules
- Never enable `fallbackToDestructiveMigration`.
- Every database version has an exported schema in `app/schemas/`; never edit
  an exported schema after it is merged.
- Raising the version always comes with an `AutoMigration` or a `Migration`
  in the same PR, and a case in the migration test that creates the old
  version with sample rows and checks them after migrating to the newest
  version.
- Add a row to the table below and regenerate
  [versions](../development/versions.md).
- A backup file from an older version is migrated when it is restored.

## Migration tests
`MigrationTest` (`app/src/test/.../core/database/`) runs on Robolectric with
Room's `MigrationTestHelper`. For every version from 1 up to
`DudeParkDatabase.VERSION` it creates that version's database from its
exported schema, fills it with sample fixes, migrates to the newest version
with schema validation and checks the fixes. **When you raise the version, add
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

Which app versions and commits use which database version:
[versions](../development/versions.md).
