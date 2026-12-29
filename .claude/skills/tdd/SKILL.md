---
name: tdd
description: Build a feature or fix a bug test-first in this Android project (red → green, vertical slices, fakes at system boundaries). Use whenever writing production Kotlin code.
---

# TDD in Dude Park

Rules: `docs/development/testing.md` (read it first). Adapted from Matt Pocock's `tdd` skill.

1. List the seams under test (public interfaces), one line each on what the
   test catches/misses. Put this list in the PR body.
2. For each behaviour, one at a time:
   - Write one test through the seam, with its kind (`@Category(TestKind.Logic::class)`). Run it:
     `./gradlew testDebugUnitTest --tests '*ThatTest'`. Confirm it fails **for
     the right reason**.
   - Write the least code that makes it pass. Run it again: green.
3. Fakes for boundaries live in `app/src/test/java/com/bagelorb/dudepark/core/testing/`.
   Don't mock your own classes; use real Room in-memory via Robolectric.
4. Don't refactor inside the loop; tidy up after all tests are green, then rerun.
5. Finish with `scripts/lint.sh`, and decide which further tests are worth running: none, some or all
   (`docs/development/testing.md`, *Choosing tests*).
