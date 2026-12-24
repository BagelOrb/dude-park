# Versions

Every commit on `main` with its app version code and the database version it
uses (see [data](../design/data.md)). Newest first.

- **Version code** = the commit's committer time in whole minutes since
  2025-01-01T00:00Z, so every later build has a higher code. Committer time can
  go backwards (clock skew, rebases): a code that isn't higher than the one
  before it is marked ⚠ (and warned about on stderr by the generator).
- **Version name** = `0.2-<commit>`.
- The table is regenerated in every PR with `python3 scripts/version-table.py`
  (it lists `main` up to the PR's base; the PR's own squash commit appears in
  the next PR). `python3 scripts/version-table.py --check` verifies it.
  A commit whose `app/build.gradle.kts` sets a literal `versionCode` (all
  commits before T4) shows that number instead.

| Date | Version code | Commit | DB version | Change |
|------|-------------:|--------|-----------:|--------|
| 2026-12-24 | 1040353 | `7057844` | 6 | feat: optional extra info of a loc (T42) (#127) |
| 2026-12-24 | 1040336 | `328ce75` | 5 | feat: remove labels, agreement and disagreement (T41) (#126) |
| 2026-12-24 | 1040297 | `0db9538` | 5 | docs: CLAUDE.md no longer mentions the removed detekt baseline (#121) |
| 2026-12-23 | 1039544 | `2c0d206` | 5 | chore: no long lines, warnings are errors, no lint baseline (#120) |
| 2026-12-23 | 1039517 | `4aac1ac` | 5 | fix: keep a damaged settings file and the backup copy of the settings (#114) |
| 2026-12-23 | 1039511 | `023334a` | 5 | fix: keep the report of a refused resume when the app is swiped away (#117) |
| 2026-12-23 | 1039502 | `e30267b` | 5 | feat: keep tracking in the background (T40) (#115) |
| 2026-12-23 | 1039488 | `74abee7` | 5 | refactor: simpler functions where lint found them complex (#111) |
| 2026-12-23 | 1039467 | `27d1791` | 5 | fix: precise exception handling; bad files no longer crash the app (#112) |
| 2026-12-22 | 1037989 | `6b9880c` | 5 | feat: map overlays for park pins and raw data (T39) (#107) |
| 2026-12-22 | 1037967 | `7309ab4` | 5 | feat: park pins are recorded and kept (T38) (#106) |
| 2026-12-22 | 1037818 | `f507bfb` | 4 | docs: architecture by subject, refactor closed (T37) (#103) |
| 2026-12-22 | 1037793 | `b600e25` | 4 | refactor: typed setting keys (T36) (#101) |
| 2026-12-22 | 1037740 | `b6b2f26` | 4 | fix: map camera follow-up: view kept when leaving mid-fling, parking mark tied to its log (#102) |
| 2026-12-22 | 1037731 | `724e2e3` | 4 | refactor: one navigation graph file per tab (T35) (#100) |
| 2026-12-22 | 1037722 | `338b29b` | 4 | refactor: one class decides the map camera (T34) (#99) |
| 2026-12-22 | 1037700 | `fec262b` | 4 | refactor: the Timeline files by function (T35b) (#98) |
| 2026-12-22 | 1037689 | `56db97d` | 4 | refactor: one shared track analysis for the Map and the Timeline (T32) (#97) |
| 2026-12-22 | 1037652 | `42d38ea` | 4 | refactor: MapScreen by function, MapLibre in one package (T33) (#96) |
| 2026-12-22 | 1037638 | `c8b69e7` | 4 | refactor: explicit wiring in app/ViewModels.kt (T31) (#95) |
| 2026-12-22 | 1037622 | `7dc7471` | 4 | refactor: rename fix to loc (T30) (#94) |
| 2026-12-22 | 1037603 | `b368322` | 4 | refactor: packages and layer rules (T29) (#93) |
| 2026-12-22 | 1037594 | `960501e` | 4 | T25 spec: large-sample rates and thresholds (#89) |
| 2026-12-22 | 1037583 | `544f4a8` | 4 | refactor: label editing in one place (T28) (#92) |
| 2026-12-22 | 1037576 | `85f5dbd` | 4 | refactor: the tracking service no longer depends on app (T27) (#90) |
| 2026-12-22 | 1037562 | `c884c7b` | 4 | refactor: one activity class, its rules in domain.detection (T26) (#91) |
| 2026-12-22 | 1037550 | `d125396` | 4 | docs: spec for the architecture refactor (#88) |
| 2026-12-22 | 1037468 | `ddaa980` | 4 | T25: Less merging (minimum Stop locs, posterior labelling) (#74) |
| 2026-12-22 | 1037442 | `684eca1` | 4 | Spec: less aggressive stop detection (T25) (#72) |
| 2026-12-22 | 1037383 | `f1c1b21` | 4 | chore: linters, automatic hooks and a code map (#69) |
| 2026-12-22 | 1037381 | `921af89` | 4 | Status page: trim static text (#70) |
| 2026-12-22 | 1037380 | `1681ae1` | 4 | Timeline: scroll follows the finger (#71) |
| 2026-12-22 | 1037297 | `36e5abe` | 4 | T18 follow-ups: day distance doc, max gap text, stop KDoc (#68) |
| 2026-12-22 | 1037289 | `ff66873` | 4 | Track segmentation by marginal likelihood (T18) (#67) |
| 2026-12-22 | 1037246 | `05f3164` | 4 | Timeline ease of use (T24) (#66) |
| 2026-12-22 | 1037240 | `0ff04a2` | 4 | Spec T18: marginal-likelihood segmentation (walking-speed prior) + reference scripts (#64) |
| 2026-12-22 | 1037203 | `205e1fc` | 4 | Map dashboard controls (T23) (#65) |
| 2026-12-22 | 1036929 | `d478167` | 4 | Labels core: labels, parking marks, edits, undo, agreement, export v2 (T22) (#63) |
| 2026-12-22 | 1036915 | `2176fd3` | 3 | Timeline tab (T17) (#59) |
| 2026-12-22 | 1036897 | `febb679` | 3 | Settings carry over in backups (T21) (#62) |
| 2026-12-21 | 1036717 | `2407ea7` | 2 | Map legend as an on-map overlay (#61) |
| 2026-12-21 | 1036710 | `8d31d26` | 2 | Call a GPS reading a loc, not a fix (#60) |
| 2026-12-21 | 1036696 | `0c43d4e` | 2 | docs: spec T22–T24 labels, map dashboard controls, Timeline ease of use; TODO without phone checks (#58) |
| 2026-12-21 | 1036691 | `d9889cc` | 2 | docs: spec T21 settings carry over; T19 later; adaptive sampling noted (#54) |
| 2026-12-21 | 1036686 | `9829222` | 2 | feat: data export, import viewer and Data menu (T14) (#51) |
| 2026-12-21 | 1036676 | `1f64a0b` | 2 | feat: activity-coloured track and regions (T20) (#52) |
| 2026-12-21 | 1036660 | `45c4b2d` | 2 | docs: spec T20, activity-coloured track and regions (#50) |
| 2026-12-21 | 1036643 | `b3093c3` | 2 | feat: stop accuracy from combined fixes and gap bridging (T12) (#47) |
| 2026-12-21 | 1036639 | `8257d27` | 2 | feat: activity classes and colours on the map (T16) (#46) |
| 2026-12-21 | 1036633 | `b39d97f` | 2 | feat: About as a key-value overview (T15) (#45) |
| 2026-12-21 | 1036619 | `64bf960` | 2 | feat: settings file and Settings screen (T13) (#44) |
| 2026-12-21 | 1036596 | `d715758` | 2 | docs: specs for settings, export, About, colours, timeline and segmentation (T13–T19) (#43) |
| 2026-12-21 | 1036451 | `20e87d1` | 2 | docs: spec for combined stop accuracy and gap bridging (T12) (#35) |
| 2026-12-21 | 1036427 | `66822f2` | 2 | feat: accuracy filter and statistical stationary merging (T11) (#33) |
| 2026-12-21 | 1036418 | `25cf559` | 2 | feat: map time filter (T10) (#31) |
| 2026-12-21 | 1036412 | `ff3fe67` | 2 | docs: spec for the accuracy filter and statistical stationary merging (T11) (#32) |
| 2026-12-21 | 1036402 | `c106da4` | 2 | docs: spec for the map time filter (T10) (#29) |
| 2026-12-21 | 1036388 | `cd0d07c` | 2 | feat: map explore mode with a stationary-period filter (T9) (#27) |
| 2026-12-21 | 1036379 | `376e6f0` | 2 | feat: bottom tabs Status, Map, Account (T7) (#26) |
| 2026-12-21 | 1036372 | `bd962e7` | 2 | feat: accuracy circle around each fix on the map (T8) (#23) |
| 2026-12-21 | 1036368 | `8815454` | 2 | docs: spec for map explore mode and the stationary filter (#25) |
| 2026-12-21 | 1036360 | `d414be6` | 2 | docs: spec for bottom tabs and accuracy circles (#22) |
| 2026-12-21 | 1036355 | `2605c6e` | 2 | feat: backup copy outside the app and restore (T6) (#19) |
| 2026-12-21 | 1036343 | `f1f5352` | 2 | feat: record activity estimates (T5) (#18) |
| 2026-12-21 | 1036335 | `df3299b` | 1 | feat: stable signing and automatic app versions (T4) (#17) |
| 2026-12-21 | 1 | `8a8f3d3` | 1 | docs: order TODO by priority and remove finished items (#16) |
| 2026-12-21 | 1 | `264523f` | 1 | docs: spec for durable data, versions and activity estimates (#15) |
| 2026-12-21 | 1 | `d976111` | 1 | chore: package native code for arm64-v8a only (#11) |
| 2026-12-21 | 1 | `ccf7348` | 1 | docs: mark the POC location log spec as done (#10) |
| 2026-12-21 | 1 | `ae63c51` | 1 | docs: T3 heading status |
| 2026-12-21 | 1 | `b3648d7` | 1 | feat: show the location log on a map (T3) (#9) |
| 2026-12-21 | 1 | `ce88f00` | 1 | fix: tracking service robustness (#8) |
| 2026-12-21 | 1 | `862470c` | 1 | feat: record a fix every minute (T2) (#6) |
| 2026-12-21 | 1 | `4949cc0` | — | feat: architecture skeleton on Compose (T1) (#5) |
| 2026-12-21 | 1 | `1219ffc` | — | docs: POC location log spec, architecture and development process (#4) |
| 2026-12-21 | 1 | `c8d4d42` | — | Docs: technology choice and planned location approach |
| 2026-12-21 | 1 | `0a0f59a` | — | Add brainstorm doc and rule that all docs are linked from README |
| 2026-12-21 | 1 | `0ab0c61` | — | CI: update checkout and setup-java actions to v5 |
| 2026-12-21 | 1 | `1e8bbe1` | — | Minimal Android app that shows the current GPS position |
