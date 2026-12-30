# Code review

Every PR is reviewed before merging by someone (or an agent with fresh
context) who did not write it, except a [docs-only PR](workflow.md#docs-only-prs). Adapted from Matt Pocock's
[`code-review` skill](https://github.com/mattpocock/skills/tree/main/skills/engineering/code-review).

## Two axes, reported separately
- **Spec**: does the change do what the ticket/spec asks? Report missing or
  partial requirements, behaviour nobody asked for (scope creep), and
  requirements that look implemented but are wrong. Quote the spec line.
- **Standards**: does it follow [coding standards](coding-standards.md),
  [testing](testing.md) and [architecture](../design/architecture.md)? Cite the
  rule for each violation; mark smells as judgement calls.

Don't merge the two lists: a change can pass one and fail the other.

## Also check
- Tests were written test-first and test behaviour through public interfaces.
- Docs are updated (see the [workflow](workflow.md) list); every doc is still
  linked from `README.md`.
- PR body has evidence (test output, screenshots) and a merge-danger call.
- A change that the user sees has its *UX* part filled in: the task, the choice and what the
  [UX review](../design/ux.md#reviewing) found. An open finding that **blocks**, or a missing review, is a blocking finding here. Don't
  redo that review.
- The `Tests:` line [fits the change](testing.md#choosing-tests); too few for what the change can break is a finding. Fewer than all is not.
- Report what affects correctness, architecture or maintainability; skip
  pure style: `scripts/lint.sh` checks that.
- No new `@Suppress`, `tools:ignore` or disabled check without a reason.

## What to run
Read the code first. Run only targeted tests: a class you doubt, or a throwaway test or deliberate break that proves a
finding. Don't repeat what CI runs on the same commit. Note the state of CI in the review; it may still be
running, as the merge waits for it anyway. If CI is red because of the change, that is a blocking finding.

## Verdict
End the review with `Verdict: APPROVE` or `Verdict: REQUEST CHANGES`, and list
blocking findings first.
