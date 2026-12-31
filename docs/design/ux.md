# UX: making it easy to use

How a UX decision is made and checked, by people and by agents. What the screens hold is in [User interface](ui.md), how they are
connected in [Navigation](navigation.md), who uses them and for what in [Users](../product/users.md).

## What wins
When two rules disagree, the first of these wins:
1. What the owner asks for, and the [owner's taste](../development/coding-standards.md#user-interface).
2. The [tasks](../product/users.md#tasks-most-important-first), in their order.
3. What Android users are used to: Material 3 (`.claude/skills/ux/references/material-android.md`).
4. General usability rules (`.claude/skills/ux/references/usability-rubric.md`).

So an icon button without a text label is fine here, although the general rules ask for one; an icon that isn't well known gets text.

## Principles
- **The answer first.** A screen answers one question, the one in its *Answers* column in [Navigation](navigation.md). What else is on it
  is there because that question raises it.
- **Take away before adding.** Can the app work it out, remember it, or do it and offer *Undo*? Only then a button, only then a setting,
  only then an explanation. A screen that needs explaining is redesigned.
- **Same thing, same place, same word.** Look for a component and a label that do it already before making one.
- **Show what happened.** Everything one does shows a result at once. What takes longer says so; what fails says what one can do.
- **Undo rather than ask.** A question beforehand is for what can't be undone, and for deleting a vehicle, which the owner wants asked.
- **Every state is designed:** nothing yet, loading, not allowed, no GPS or network, unsure, one, many, long text.

## Deciding
For a new or changed interaction. A changed word or margin needs only the look at the end.
1. **Task.** Which [task](../product/users.md#tasks-most-important-first) is it for, in which of the moments? If none, say so to the owner.
2. **Now.** Read that part of the graph and look at the [pictures](../development/ui-shots.md) of the screens on the way.
3. **Two or three different ways**, at least one of which removes something instead of adding. A few words or a sketch each, with
   the presses for the task and what it costs task 1. Choose, and say why the others lost.
4. **Walk the way**, step by step, as somebody who opens the app for the first time in weeks (a *cognitive walkthrough*):
   Do they know what to do next? Do they see that it can be done? Do they recognise it as the way to it? Do they see that it worked?
   Each "no" is a finding.
5. **States:** list which of those above can occur, and what each shows.
6. **Update the [graph](navigation.md)** and do its *UX checks*. Then build.
7. **Look** at the new [pictures](../development/ui-shots.md), also dark and with large text. Compare with the choice, not with the code.

## Reviewing
A PR that changes what the user sees or does is looked at by an agent that hasn't seen the reasoning (`.claude/agents/ux-reviewer.md`),
before the [code review](../development/code-review.md). It walks the tasks on the pictures, in order, and reports:

| Severity | Means | Then |
|----------|-------|------|
| **Blocks** | A task fails, data is lost, or task 1 gets worse | fix before merging |
| **Hinders** | Somebody hesitates, goes wrong or takes a detour | fix, or say in the PR why not |
| **Minor** | Noticed, but nobody is held up | up to the author |

Each finding has its evidence (a picture and the number of the element, or a line of code), and says whether it was **seen** there or is
**suspected**. AI reviewers find real problems but also report ones that aren't (in published tests a quarter to half of them), and
they miss what only shows between screens. So the author checks each finding first, a suspicion doesn't block, and there is no score.
The owner's phone has the last word.

## Why it is done this way
Looked at in December 2026, for how to have Claude make good UX decisions. The skills and workflows were read at their source; of the
two about how accurate AI reviews are, only a search engine's extracts.

| Idea | From | Here |
|------|------|------|
| Load design knowledge when it is needed instead of always | [Anthropic on design skills](https://claude.com/blog/improving-frontend-design-through-skills) | the `ux` skill; a rule that points to it when a UI file is opened |
| Give the agent a check it can run, and let it look at the result | [Claude Code best practices](https://code.claude.com/docs/en/best-practices) | `scripts/ui-shots.py` |
| Agents misjudge small layout changes in a picture; give them the numbers too | [Roborazzi, UI tree dump](https://takahirom.github.io/roborazzi/) | `*.uitree.json` and the numbered pictures |
| Write down who the product is for, apart from how it looks | [impeccable](https://github.com/pbakaus/impeccable) (`PRODUCT.md`) | [Users](../product/users.md) |
| Critique by task, state and evidence, by a separate agent | [Claude design review workflow](https://github.com/OneRedOak/claude-code-workflows/tree/main/design-review), [Anthropic's design plugin](https://github.com/anthropics/knowledge-work-plugins/tree/main/design) | the `ux-reviewer` agent |
| The four questions of a cognitive walkthrough | [cognitive-walkthrough skill](https://github.com/mastepanoski/claude-skills) | *Deciding*, step 4 |
| Tell what was seen from what is suspected | [mobile-app-inspector](https://github.com/paldom/mobile-app-inspector) | *Reviewing* |
| AI reviews miss problems between screens unless told to go through them in order | [Synthetic heuristic evaluation](https://arxiv.org/abs/2507.02306) | the reviewer walks tasks, not screens |
| AI reviews are 50–75% accurate | [Baymard](https://baymard.com/blog/ai-heuristic-evaluations) | findings are checked; no score |
