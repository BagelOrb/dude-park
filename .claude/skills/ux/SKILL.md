---
name: ux
description: Decide how something in the app looks and works for the user, and check it on pictures of the screens. Use before adding or changing a screen, button, dialog, label, setting or gesture, when asked to make the app easier or more intuitive, and to review its UX.
---

# UX in Dude Park

Rules: `docs/design/ux.md`. The bar: somebody standing outside with one hand free gets it right the first time, without reading.

## Designing
1. Read `docs/product/users.md`, `docs/design/ux.md`, and the part of `docs/design/navigation.md` and `docs/design/ui.md` that
   the change touches.
2. Look at the screens as they are: `scripts/ui-shots.py <TestClass>` (`docs/development/ui-shots.md`), then open the `.png` files.
   Note the `bounds` of what you will move; the next run replaces them.
3. Follow *Deciding* in `docs/design/ux.md`. Write down the task, the two or three ways with their presses, the choice, and the
   states. Read `references/material-android.md` for a new screen or component. Ask the owner only when the ways differ
   in what the app is for; after "Go." settle it yourself and name the choice at the end.
4. Build it with the `tdd` skill. Shoot every new state in a test.
5. Look again, with `--looks light,dark,large`. Open the pictures: the code compiling isn't evidence. Prove a change of
   position or size with the `bounds` in the `.uitree.json`. Fix what you see and repeat.
6. Have the `ux-reviewer` agent look (when it isn't available: a fresh agent that is told to follow
   `.claude/agents/ux-reviewer.md`). Give it the task and the names of the pictures, not your reasoning. Check each finding yourself,
   fix the true ones, and put the result under *UX* in the PR.

## Reviewing what exists
Shoot all screens, have the `ux-reviewer` agent walk every task in `docs/product/users.md`, check its findings, and give the owner the
few that matter most, each with a proposal. Change nothing unasked.
