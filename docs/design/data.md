# Data storage

All recorded data lives in one Room (SQLite) database, `dudepark.db`, in the
app's private storage. The location log never goes to cloud backup
(`allowBackup="false"`).

## Keeping the data
| Situation | What keeps the data |
|-----------|---------------------|
| Install a newer APK over the app | Same signing key (committed debug keystore) and a higher version code: Android updates in place. See [build](../development/build.md). |
| Storage format changes | Room migrations (below). |
| Uninstall | `hasFragileUserData`: Android 10+ may offer "keep app data". Independently, a backup copy in `Documents/DudePark/` (one file per install, Android 10+ only) survives the uninstall. |
| Reinstall after uninstall | *Restore from backup* merges a picked backup file into the database. |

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

## Database versions
| DB version | Changes | Migration |
|------------|---------|-----------|
| 1 | `location_fix` table | — |

Which app versions and commits use which database version:
[versions](../development/versions.md).
