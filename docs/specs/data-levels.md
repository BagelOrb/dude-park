# Spec: Data levels

**Status:** draft, incomplete on purpose: it only takes effect later, so nothing is built or scheduled · **Tickets:** none yet, see [Possible split](#possible-split)

*Direction* is what the owner asked for. *Proposal* parts are a first elaboration, not decided. What is missing is in
[Open questions](#open-questions).

## Goal
Old data gets coarser step by step instead of growing for ever: from raw locs, to periods, to only where something was parked, to
nothing. Screens that look far back read the small, processed data, so they are fast.

## Direction
1. Raw data is processed gradually: it is summarized into periods, and those are saved in a level 2 database that can be queried more
   efficiently.
2. Uninteresting periods can be filtered out, and part of a period's data can be dropped: a period of standing still keeps one loc
   instead of all its locs.
3. A whole period can be dropped from all databases, for example a walk that starts and ends in a period of standing still.
4. For an app that has run for long, all raw data older than, say, 2 months can be thrown away.
5. Level 3 holds the park locs, the coarsest information.
6. There are limits on the space the data takes. Near a limit, data is degraded gradually: raw → … → park loc only → deleted.
7. There can be steps in between, where raw data is deleted only partly, so that an approximation of the track with its mode of
   transport is kept.
8. A mapping of granularity levels tells the app unambiguously which periods to degrade next.

## Levels
| Level | Holds | Today |
|-------|-------|-------|
| 1 Raw | Every loc and activity estimate | `location_fix`, `activity_estimate` |
| 2 Periods | One row per activity period: class, start, end, places | Not stored: worked out again at each look. The classifier that makes the periods is T43 ([#124](https://github.com/BagelOrb/dude-park/issues/124)) |
| 3 Park locs | Where a vehicle was left | `park_pins` is close to this already |

For scale: a loc takes about 90 bytes, or 110 with its speed accuracy in `extra`, and an estimate about 44, indices included (SQLite on
made-up rows). At one of each per minute that is about 0.2 MB a day, or 80 MB a year of non-stop tracking. A shorter polling interval multiplies it.

## Degradation steps (proposal)
Levels say where data lives; **steps** say how much of one period is left. Each period is at exactly one step and only moves down.
A *period* is an activity period of the [classification](activity-classification.md); one of standing still has the class Still.

| Step | Period of standing still | Period of movement | Level |
|------|--------------------------|--------------------|-------|
| 0 Full | All locs and estimates | All locs and estimates | 1 + 2 |
| 1 Thinned | One loc | An approximated track: only the locs needed to stay within a set distance of the full one | 1 (partly) + 2 |
| 2 Summary | The period row, with its place | The period row, with the places of its start and end | 2 |
| 3 Park loc | Only the park loc, if there is one | Only the park loc, if there is one | 3 |
| 4 Deleted | Nothing | Nothing | – |

A period without a park loc skips step 3. A kind of period can skip more steps, up to going from 0 straight to 4: that is dropping a whole
period.

## Which period is next (proposal)
- **Kinds:** a round walk (between two periods of standing still) · standing still · another walk · a ride (Vehicle or Bicycle) · a ride
  that ended in a park loc. The kind is decided once, when the period is finished, and stored with it, so it doesn't change when its
  neighbours are degraded.
- **Keep times:** a table gives, per kind and per step, the age at which a period should move to that step. A step without a keep time
  is skipped. Within a kind the keep times increase from step to step. All are settings; less interesting kinds get shorter ones.
- **Age** counts from the end of the period.
- **Minimum age:** a younger period is never degraded, whatever the space limit says (see *Only finished periods* below).
- **Order:** urgency = age ÷ keep time of the period's next step. Of the periods above the minimum age the highest goes first; on a tie the
  one that started earlier. Periods don't overlap, so there is never more than one next period.
- **By age:** everything with urgency 1 or more moves down a step.
- **Raw limit:** one age for all kinds (say 2 months) after which no raw data is left, whatever the keep times say: a period at step 0 or 1
  goes to its first step after those.
- **By space:** above the limit, the most urgent period moves down one step, also below urgency 1, and then the order is
  worked out again, until the data is below a lower mark or no period is left to degrade. The gap between the two marks prevents a
  clean-up at every loc.

Example, with made-up keep times for the end of raw data of 20 days for a round walk and 60 for a ride: a round walk of 15 days old
(0.75) goes before a ride of 30 days old (0.5).

## What it has to respect
- **It is a one-way door.** Everything on the screens is worked out from the raw log, with the current settings. Without the raw locs, a period
  can't follow a changed setting or a better detector. The [classification spec](activity-classification.md) chose not to store
  periods for this reason; level 2 changes that decision. Proposal: while a period is at step 0 its row is a cache, made again when
  settings or detector change; from step 1 on it is frozen, and records which app version made it.
- **Only finished periods.** The class of a recent period can still turn. The [park pin keeper](park-pins.md) reads up to
  `pins.catchUpHours` (24) back, so the minimum age is at least that plus its lookback.
- **Thinned data must not go through detection.** The segmentation expects the locs as recorded; a stop of one loc is no longer a stop to it.
  The Map and the Timeline must draw degraded stretches from level 2.
- **Dropped is not the same as not recorded.** A deleted period would show as a recording gap. Decide whether that is acceptable or whether a
  trace of it stays.
- **Restore brings data back.** It adds every loc whose time isn't in the database, so an older backup copy undoes the
  degradation. And the backup copy is a snapshot of the live database: what is degraded disappears from it at the next backup.
- **Restore must learn the new tables.** It merges only the tables it knows. For a degraded period the stored row is the only copy, so a
  restore that skips level 2 loses it.
- **Freed space.** Whether the database file shrinks when rows are deleted depends on SQLite's auto-vacuum mode, which Android's build is
  reported to switch on (not checked on a phone). Check it, or measure the limit on used pages.
- **All or nothing.** Writing the summary and deleting its raw data is one transaction. That is simplest with the levels as tables in
  `dudepark.db`, which also puts them in the backup copy.
- **Data must survive updates** ([data storage](../design/data.md)). New tables come with a migration, and an update must not start deleting
  existing data without the user knowing.

## Open questions
1. Separate database files per level, or tables in one database? Proposal: tables, for the reasons above.
2. Which walks may go? Any walk between two periods of standing still, or only one that returns to the same place? Is it dropped at once, or
   only earlier than the rest? And do the two periods of standing still then become one?
3. What else makes a period uninteresting?
4. Is any deletion on by default, or does the user switch it on? Is there a warning or an export first?
5. Keep times per kind and step, the minimum age, the space limit, and the precision of the approximated track.
6. May the space limit degrade data that is younger than its keep time, or does the app ask the user? What happens when the limit is
   reached and no period may be degraded?
7. Is a park loc the same as a [park pin](park-pins.md)? Do removed pins and the user's own parking marks count, and are those ever deleted?
8. What do exports contain for degraded stretches? The [format](../design/export-format.md) has locs, estimates and parking marks, but no periods.
9. Does the user see how much space each level takes, and that a stretch is degraded?
10. Do activity estimates follow the locs of their period, or go earlier?

## Possible split
Vertical slices, to become tickets once the questions they depend on are answered.

**Likely**
- **A: Periods are stored.** Level 2 as a cache of the raw log; nothing is deleted. Blocked by T43; needs question 1.
- **B: Long ranges read level 2.** The Map and the Timeline show long time ranges from the stored periods. Blocked by A. May also ease
  the slow *Last 7 days* and *All* ([the shared track](../design/architecture.md#the-shared-track)).
- **C: Raw data expires.** Raw locs and estimates older than a set age are deleted, with their periods kept. Blocked by A and B; needs questions 4, 5 and 8.

**Maybe**
- **D: Standing still keeps one loc.** Blocked by B; needs question 4.
- **E: Approximated tracks** for movement. Blocked by B; needs questions 4 and 5.
- **F: Uninteresting periods are dropped** from all levels. Blocked by A; needs questions 2, 3 and 4.
- **G: Space limit** with the order above. Blocked by C; needs questions 5 and 6.
- **H: Level 3 only:** old periods go and their park locs stay. Blocked by C; needs question 7.
