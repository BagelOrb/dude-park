# Coding standards

Reviewers check changes against this page (the *Standards* axis of
[code review](code-review.md)).

## Kotlin and Android
- Follow the official [Kotlin coding conventions](https://kotlinlang.org/docs/coding-conventions.html);
  ktlint formats the code (see *Automatic checks*).
- Prefer immutability: `val`, immutable collections, `data class` for values.
- Coroutines + `Flow` for async work; no callbacks leaking past an adapter.
  Inject dispatchers where tests need control. No `GlobalScope`.
- ViewModels expose one `StateFlow<…UiState>` and take events as methods;
  composables are stateless where possible (state hoisting) and get a
  `Modifier` parameter.
- User-visible text in `strings.xml`.
- A button says what it does, in one or two words where that is clear: *Change location*, not *It is somewhere else*. It is no
  question and doesn't describe when to use it. The same action has the same label everywhere; a button that only opens a
  screen or list may have its name (*Detected places*).
- No `!!` outside tests. Handle errors explicitly at adapters (permissions,
  provider off, I/O) and turn them into states the UI can show.
- Catch the specific exceptions and let programming errors crash. A broad `catch` is for a boundary that must not fail
  (recording, backup, export, another app's provider, Play services): `@Suppress` it with the reason, send the error to
  the UI state or the log, and rethrow `CancellationException`. No location data or file contents in logs. A clean-up
  that must also run on failure is a `finally`, not a `catch` that rethrows.
- Time comes from an injected `java.time.Clock`/`Instant`, never `System.currentTimeMillis()` in logic.

## User interface
The owner's taste, for every new or changed screen:
- **Icons, not text, for an action with a well-known icon**, such as choosing, taking or removing a photo. The icon button
  has a content description for screen readers.
- **No full sentences to say what the app shows or knows.** The icon, the name and the look of the pin say it: *Red car*,
  not "You said your red car is here". An explanation is for a dialog, an error, an empty screen or a setting's summary.
- **Edit in place.** Something is changed where it is shown, by tapping it, not on a separate screen or tab. What takes more than one
  field opens in a popup over it: a card or sheet doesn't unfold a form.

How the screens apply this is in [user interface](../design/ui.md); how to decide what is easy to use, in [UX](../design/ux.md).

## Automatic checks
`scripts/lint.sh` runs them all in about 10 seconds, without Gradle or the Android
SDK; `scripts/lint.sh --fix` formats first.

| Tool | Checks | Rules in |
|------|--------|----------|
| ktlint | Formatting, import order | `.editorconfig` |
| detekt | Function size, complexity, parameter count, swallowed exceptions, lines over 140 characters | `config/detekt/detekt.yml` |
| `check-architecture.py` | Package dependency rules | the script; [architecture](../design/architecture.md) |
| `check-test-kinds.py` | Every test class has one kind, and the right one | the script; [testing](testing.md#kinds-of-tests) |
| `check-doc-links.py` | Broken links and unreachable docs | the script |
| ruff | Python scripts: lint, format, Google-style docstrings | `ruff.toml` |

They run in the pre-commit hook (`.githooks/pre-commit`) and in the `lint` job on
every PR. The hook checks exactly what is being committed and never changes files;
when it refuses, run `scripts/lint.sh --fix`, stage and commit again. The hook is switched on by
`git config core.hooksPath .githooks`; Claude Code sessions do that at the start.

**No baseline.** Every finding fails: fix it, or `@Suppress` it with a comment that says why.

**Compiler and Android lint warnings fail the build.** `scripts/lint.sh` doesn't compile, so it can't see them;
the `checks` job (`./gradlew testDebugUnitTest lintDebug assembleDebug`) does, whichever tests it runs:
- Kotlin compiler warnings, in main and test code (`allWarningsAsErrors`). A deprecated API with no replacement for our
  `minSdk` gets a `@Suppress` with the reason.
- Android lint warnings (`warningsAsErrors`). The checks that change when something new is released (dependency, plugin
  and target versions) are only reported. What is switched off, and why, is in `app/build.gradle.kts` and `app/lint.xml`.

## KDoc
The style the code already uses, which is also the one in the Kotlin conventions:
- `/** … */` starts with a sentence that says what it is or does. Put the unit, the
  meaning of `null`, and ordering or threading rules there when they matter.
- Parameters and results are part of the text, as `[name]`; no `@param` or `@return` lists.
- Write it where the name and type leave a question. Don't restate the signature.
- Describe how it works now. No ticket numbers (T14) or history: git and
  the [decision log](../decisions.md) have those.
- At most about five lines on a class; longer explanations go in `docs/design/` with a link.

## Docs
- One home per fact: the *why* of a real decision in `decisions.md`, the *what* in the spec, the *how* in KDoc,
  the *where* in the [code map](../design/code-map.md). Link instead of repeating.
- `docs/design/` describes the present, by subject, not ticket by ticket.
- A spec is history once built: put its status at the top and stop editing it, except for that.

## Structure
- Packages and dependency rules from [architecture](../design/architecture.md):
  `core.model` ← `domain` ← `core` ← `feature` ← `app`, no `feature` → `feature`.
- **Deep modules**: small interfaces, much behaviour behind them. Only add an
  interface (seam) when there are two implementations (counting a test fake).
- Domain words from the [glossary](../glossary.md) in names.
- No speculative generality: build what the ticket asks, nothing for
  imagined futures.

## Smell baseline
From Matt Pocock's [`code-review` skill](https://github.com/mattpocock/skills/tree/main/skills/engineering/code-review)
(after Fowler, *Refactoring*, ch. 3). Always judgement calls; a rule above
wins over a smell.

Mysterious Name · Duplicated Code · Feature Envy · Data Clumps · Primitive
Obsession · Repeated Switches · Shotgun Surgery · Divergent Change ·
Speculative Generality · Message Chains · Middle Man · Refused Bequest.
