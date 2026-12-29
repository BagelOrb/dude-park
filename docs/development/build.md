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
on `main`). The `lint` job runs `scripts/lint.sh` and the scripts' unit tests; the `checks` job runs Android lint,
a debug build and the unit tests that the PR [chooses](testing.md#choosing-tests). In a [docs-only PR](workflow.md#docs-only-prs) `checks` skips
Gradle and passes in seconds. On `main` everything always runs, all tests too. A PR is merged only when both are green.

**Speed**: `gradle.properties` switches on Gradle's build cache and configuration cache. The unit tests run in one
process on purpose: 2 or 4 (`maxParallelForks`) made the full checks no faster on CI's 4 cores (median 223 s with one,
232–283 s with more, 3 runs each) and brought `SegmentationPerformanceTest` from about 220 ms to 910 ms, close to its limit of 1 s.

**Debug APK**: `.github/workflows/build-debug-apk.yml` runs only when started by hand
(`workflow_dispatch`): **Actions → Build debug APK → Run workflow**. It builds
`assembleDebug` and uploads the APK as the `dude-park-debug-apk` artifact.
It doesn't run on push, which keeps Actions minutes free while the app is tiny.

## Cloud sessions
Maven Central often answers cloud sessions with 429 (too many requests). The setup script of the `dude-park` cloud
environment, which is stored in the environment's settings and not in this repo, works around that before a session starts:
- It installs the Android SDK and Robolectric's Android jar.
- It writes `~/.gradle/init.d/maven-mirror.gradle`, which makes every Gradle build ask Google's mirror
  (`https://maven-central.storage-download.googleapis.com/maven2/`) before the project's own repositories.
- It runs one small test class (`SettingsViewModelTest`), which fills the Gradle cache. If that test is renamed, change the script too.

Claude Code saves the disk after the script and starts later sessions from that copy, for about two days, but only if the
script takes less than about five minutes (measured: 177 s from nothing). In a fresh clone the first test class then takes
about 32 s instead of 160 s. An APK build still downloads some 70 MB.

If a build does get a 429, check that the init script exists and read `/tmp/gradle-preload.log`. `scripts/lint.sh` doesn't
use Gradle: it downloads its two jars itself, also from the mirror first.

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

`python3 scripts/version-table.py` prints every commit on `main` with its code and database
version. The table isn't committed: run the script when you need it. It needs the full git
history, so CI only runs its unit test. It flags a version code that isn't higher than the one
before it.

## Git workflow
Pull requests with review and squash-merge: see [workflow](workflow.md).
