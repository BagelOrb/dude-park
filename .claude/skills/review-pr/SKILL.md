---
name: review-pr
description: Review a pull request in this repo along the Spec and Standards axes and post the verdict on GitHub. Use when asked to review a PR.
---

# Review a PR

Rules: `docs/development/code-review.md`. You review; you don't edit code.

1. Read the PR and its diff with the `gh api` commands in
   `docs/development/workflow.md` (`gh pr …` needs GraphQL, which cloud sessions lack);
   `git fetch origin <branch> && git checkout <branch>` to read files in context.
2. Find the spec: the linked issue (`gh api repos/BagelOrb/dude-park/issues/<n> -q .body`) and the spec in `docs/specs/`.
3. Note the state of CI on the commit (`checks`, `lint`); don't repeat what it runs. Judge whether
   the PR's `Tests:` line fits the change. Run targeted tests
   where you doubt something: `./gradlew testDebugUnitTest --tests '*NameOfTest'`.
4. **Spec axis**: missing/partial requirements, scope creep, wrong
   implementations; quote the spec line.
5. **Standards axis**: `docs/development/coding-standards.md`,
   `docs/development/testing.md`, `docs/design/architecture.md`; cite the rule.
   Smells are judgement calls.
6. Check the docs are updated and the PR body has evidence, a merge-danger call and, when the user sees the change, its *UX* part
   (`docs/development/code-review.md`, *Also check*).
7. Post it: `gh api repos/BagelOrb/dude-park/pulls/<n>/reviews -f event=COMMENT -F body=@review.md` with sections
   `## Spec`, `## Standards`, `## Checks run`, and the last line
   `Verdict: APPROVE` or `Verdict: REQUEST CHANGES` (blocking findings listed first).
   Report correctness, architecture and test gaps; skip style nits.
