# Build and delivery

## Toolchain
- Gradle 8.14.3 (wrapper), Android Gradle Plugin 8.11.1, Kotlin 2.2.0
- compileSdk/targetSdk 35, minSdk 24 (Android 7.0)
- Native code (MapLibre) is packaged for `arm64-v8a` only: the single supported
  test device is a Galaxy S25 FE. This makes the APK about half the size, but
  it won't install on x86/x86_64 emulators or 32-bit phones (see [TODO](../../TODO.md)).
- Java/Kotlin bytecode target 17

## CI
**PR checks**: `.github/workflows/checks.yml` runs on every pull request (and
on `main`): unit tests, lint, a debug build and the version-table script's unit test. `main` requires it to be green.

**Debug APK**: `.github/workflows/build-debug-apk.yml` runs only when started by hand
(`workflow_dispatch`): **Actions → Build debug APK → Run workflow**. It builds
`assembleDebug` and uploads the APK as the `dude-park-debug-apk` artifact.
It doesn't run on push, which keeps Actions minutes free while the app is tiny.

## Signing
All debug builds (local and CI) are signed with the debug keystore committed
as `app/debug.keystore` (standard debug passwords, alias `androiddebugkey`).
Same key → Android installs a newer APK over the installed one and keeps its
data, so **don't uninstall first**. Never replace or regenerate this key: it is
the key of the APK the owner already has (certificate SHA-256
`c6967c45ffa8f016127efdc9de02df909ef94147ba18bc81a03072b3853cf5a3`). An APK
signed with any other key can't be installed over it. Check with
`apksigner verify --print-certs app-debug.apk`. The key is public, so before
any public release it must be replaced by a secret release key (see
[TODO](../../TODO.md)). The manifest sets `hasFragileUserData`, so Android 10+
offers to keep the app data when the app is uninstalled.

## Versions
Set in `app/build.gradle.kts` from git (Gradle `providers.exec`, so it works
with the configuration cache and in CI's shallow clone):
- **versionCode** = the HEAD commit's committer time in whole minutes since
  2025-01-01T00:00Z. Android refuses to install a lower code over a higher one,
  so never lower it. Without git (or a commit) it falls back to `1`.
- **versionName** = `0.2-<7-char sha>`, plus `-dirty` with uncommitted changes
  (`unknown` without git). `BuildConfig.GIT_SHA` holds the sha.
- The About screen shows `v<versionName> · commit <sha> · database version <n>`.

[versions](versions.md) lists every commit on `main` with its code and database
version. Regenerate it in every PR with `python3 scripts/version-table.py`
(`--check` verifies it; it needs the full git history, so CI only runs the
script's unit test). It flags a version code that isn't higher than the one
before it.

## Git workflow
Pull requests with review and squash-merge: see [workflow](workflow.md).
