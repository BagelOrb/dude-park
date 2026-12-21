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
on `main`): unit tests, lint and a debug build. `main` requires it to be green.

**Debug APK**: `.github/workflows/build-debug-apk.yml` runs only when started by hand
(`workflow_dispatch`): **Actions → Build debug APK → Run workflow**. It builds
`assembleDebug` and uploads the APK as the `dude-park-debug-apk` artifact.
It doesn't run on push, which keeps Actions minutes free while the app is tiny.

Debug builds are signed with the runner's throwaway debug key, so each CI APK
has a different signature: uninstall the old one before you install a new one.

## Git workflow
Pull requests with review and squash-merge: see [workflow](workflow.md).
