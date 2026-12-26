# Testing

Test-driven development, adapted from Matt Pocock's
[`tdd` skill](https://github.com/mattpocock/skills/tree/main/skills/engineering/tdd) (MIT).

## The loop
- **Red before green.** Write one failing test, run it and see it fail for
  the right reason, then write only enough code to pass it.
- **Vertical slices.** One test → one implementation → repeat. Never write
  all the tests first: bulk tests test imagined behaviour.
- **Refactor in review,** not inside the red/green loop.

## What a good test is
- Tests **behaviour through public interfaces** (seams), not implementation
  details. It survives a refactor that doesn't change behaviour.
- Named like a spec: `savedLocIsReturnedByObserveAll`, not `testInsert`.
- **Expected values come from an independent source** (a literal, a worked
  example, the spec), never recomputed the way the code computes them.
- One logical assertion per test.

## Seams and fakes
- Before writing tests for a feature, list the seams under test in the PR
  description, each with one line on what it catches and misses.
- **Mock only at system boundaries**: location provider, clock, Android
  services. Use hand-written **fakes** in `app/src/test/.../core/testing/`
  (e.g. `FakeLocationSource`), not mocking libraries. A fake must behave like
  the real thing would (no "mock drift").
- **No test-only defaults in production code**: a constructor defaults only what production really uses (`Dispatchers.IO`).
  Tests that don't care about a dependency use a no-op from `core/testing` (`NoParkingMarks`, `NoSettingsMirror`) or a test
  builder that supplies it (`testSettingsRepository`, `testViewedData`).
- **Don't fake what you own**: test the real repository against a real
  in-memory Room database (Robolectric), not a fake DAO.

## Kinds of tests
| Kind | Where | Runs on | Use for |
|------|-------|---------|---------|
| Unit / integration | `app/src/test` | JVM (`testDebugUnitTest`), Robolectric where Android is needed | Domain logic, ViewModels, recorder, repository + Room |
| Instrumented | `app/src/androidTest` | Device/emulator | Only when the JVM can't: not used in CI yet |

ViewModels are tested through their `StateFlow<UiState>` with Turbine and
`kotlinx-coroutines-test` (`runTest`, `StandardTestDispatcher` injected or set as
`Dispatchers.Main`).

Statistical code is tested on seeded simulations with the thresholds of its
spec (`SegmentationSimulationTest`, `SegmentationDayTest`); the measured rates
are printed into the test report. The full-day test has the JUnit category
`SlowTest`; it runs with the others, in CI too.

The detection, classification and park pins together are scored on whole [test journeys](test-journeys.md), made up and real.

## Robolectric
Used for tests that need real Android classes: the repository on in-memory
Room (`LocRepositoryTest`) and `Location.toLoc()`
(`LocationMappingTest`). `app/src/test/resources/robolectric.properties` pins
the emulated SDK to 35.

Robolectric downloads its Android jar (200 MB; `LocationMappingTest` also needs the 89 MB one of SDK 25) the first time and
keeps it in `~/.m2/repository/org/robolectric`. Maven Central answers busy machines with a 429, so `app/build.gradle.kts`
points Robolectric (`robolectric.dependency.repo.url`) at Google's mirror,
`https://maven-central.storage-download.googleapis.com/maven2`. The machine running the tests needs access to that host for
these jars, not to `repo1.maven.org`; Gradle's own dependencies still come from Maven Central. CI caches the folder between
runs. The setup script of the `dude-park` cloud environment can put the SDK 35 jar there beforehand; when a new Robolectric
or SDK version needs another jar, update the version and hash in that script (until then the tests download it from the mirror).

## Composables
Keep logic out of composables, so that plain tests reach it. Where a gesture or a dialog's text has to be pinned down, `ComposeHost`
(`core/testing`) shows the composable in a Robolectric activity, reads its semantics and touches it (`ScrubberGestureTest`,
`InspectDialogTest`).

## Commands
- All unit tests: `./gradlew testDebugUnitTest`
- One class: `./gradlew testDebugUnitTest --tests '*LocationRecorderTest'`

Locally, run the classes a change affects; CI runs them all ([workflow](workflow.md#from-ticket-to-main)).
