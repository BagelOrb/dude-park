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
All tests are in `app/src/test` and run on the JVM. Every test class has exactly one kind, a JUnit category from `TestKind`
(`core/testing`): `@Category(TestKind.Logic::class)`. `scripts/check-test-kinds.py`, part of `scripts/lint.sh`, refuses a
class without one or with one that doesn't fit its code.

| Kind | What | Runs in | Time |
|------|------|---------|------|
| `logic` | Plain code over values, files and fakes | JVM | 32 s |
| `viewmodel` | A ViewModel on fakes | JVM | 1 s |
| `android` | Real Android classes: intents, services, resources, bitmaps, the manifest | Robolectric | 6 s |
| `database` | A real Room or SQLite database: repositories, migrations, backup, import | Robolectric | 22 s |
| `screen` | A composable that is shown, read, touched or drawn | Robolectric | 14 s |
| `simulation` | Many made-up or real tracks or days, scored or timed; chosen by hand | JVM | 40 s |

The times are of one full run in a cloud session (2026-12-29), without building; Robolectric's start counts for the first kind
that needs it.

The package is the second way to divide them: tests mirror the packages of the app, so `core.pins` or `feature.map` is an area.

Instrumented tests (`app/src/androidTest`, on a device) are for what the JVM can't do; there are none yet.

## Choosing tests
When an implementation is finished, whoever made it decides which tests are worth running: none, some or all. Weigh what the
change can break against the time it takes:

| Change | Tests |
|--------|-------|
| Comments, a script, a workflow | `none` |
| Code in one area | the kinds it touches there: `logic viewmodel in feature.map` |
| A table, a query, backup or import | `database`, or narrower: `logic database in core.data core.database core.backup core.export` |
| Only how a screen looks or what it says | `screen`, in its area |
| Detection, classification or park pins | `logic simulation in domain core.pins core.track scenario` |
| A dependency, the Gradle setup, a model or setting that is used everywhere | `all` |

```
scripts/run-tests.py logic database            # kinds
scripts/run-tests.py all in feature.map        # an area: a package and those below it
scripts/run-tests.py logic in core.pins TripsTest
```

**In CI** the PR says it, in the same words, on the line `Tests:` of its body, with the reason after a dash: `Tests: none — only a
comment`. A PR without the line runs all; a line that can't be read fails the job. `none` still compiles the tests. The
job `real-tracks` scores the [real tracks](test-journeys.md#real-tracks) when the choice includes `simulation` in `scenario`. CI reads the line when a job starts, so after
editing it, push or run the job again. **On `main` all tests run** after each merge, so a wrong choice shows up there. Whoever
merged a PR that ran fewer looks at that run and fixes what is red.

## Techniques

ViewModels are tested through their `StateFlow<UiState>` with Turbine and
`kotlinx-coroutines-test` (`runTest`, `StandardTestDispatcher` injected or set as
`Dispatchers.Main`).

Statistical code is tested on seeded simulations with the thresholds of its
spec (`SegmentationSimulationTest`, `SegmentationDayTest`); the measured rates
are printed into the test report. Their kind is `simulation`.

The detection, classification and park pins together are scored on whole [test journeys](test-journeys.md), made up and real.

## Robolectric
Used for tests that need real Android classes: the repository on in-memory
Room (`LocRepositoryTest`) and `Location.toLoc()`
(`LocationMappingTest`). `app/src/test/resources/robolectric.properties` pins
the emulated SDK to 35.

Robolectric downloads its Android jar (200 MB; `LocationMappingTest` also needs the 89 MB one of SDK 25) the first time and
keeps it in `~/.m2/repository/org/robolectric`. Maven Central answers busy machines with a 429, so `app/build.gradle.kts`
points Robolectric (`robolectric.dependency.repo.url`) at Google's mirror,
`https://maven-central.storage-download.googleapis.com/maven2`, on every machine: the tests need access to that host for
these jars, not to `repo1.maven.org`. CI caches the folder between runs, and [cloud sessions](build.md#cloud-sessions) get the
SDK 35 jar beforehand. When a new Robolectric or SDK version needs another jar, update the version and hash in their setup
script; until then the tests download it from the mirror.

## Composables
Keep logic out of composables, so that plain tests reach it. Where a gesture or a dialog's text has to be pinned down, `ComposeHost`
(`core/testing`) shows the composable in a Robolectric activity, reads its semantics (`nodesOfAll` also those of a menu or dialog) and touches it (`ScrubberGestureTest`,
`InspectDialogTest`). `host.shoot(name)` keeps a [picture](ui-shots.md) of it.

## Commands
- A selection: `scripts/run-tests.py …` ([choosing tests](#choosing-tests)); in Gradle itself, `-Pkinds=logic,database`
- One class: `./gradlew testDebugUnitTest --tests '*LocationRecorderTest'`
