# Coding standards

Reviewers check changes against this page (the *Standards* axis of
[code review](code-review.md)).

## Kotlin and Android
- Follow the official Kotlin coding conventions and Android Kotlin style
  guide; `kotlin.code.style=official`.
- Prefer immutability: `val`, immutable collections, `data class` for values.
- Coroutines + `Flow` for async work; no callbacks leaking past an adapter.
  Inject dispatchers where tests need control. No `GlobalScope`.
- ViewModels expose one `StateFlow<…UiState>` and take events as methods;
  composables are stateless where possible (state hoisting) and get a
  `Modifier` parameter.
- User-visible text in `strings.xml`.
- No `!!` outside tests. Handle errors explicitly at adapters (permissions,
  provider off, I/O) and turn them into states the UI can show.
- Time comes from an injected `java.time.Clock`/`Instant`, never `System.currentTimeMillis()` in logic.

## Structure
- Packages and dependency rules from [architecture](../design/architecture.md):
  `feature` → `core`, no `feature` → `feature`, `core.model` depends on nothing.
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
