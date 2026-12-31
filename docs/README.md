# Docs

The project wiki: decisions and how things work, as short articles. Keep it
current: docs change in the same PR as the code they describe.

## Product
- [Users](product/users.md): who uses the app, when, and their tasks in order of importance
- [Brainstorm](product/brainstorm.md): undecided ideas for the final app
- [Spec: POC location log](specs/poc-location-log.md): record a loc every minute, show it on a map
- [Spec: Map explore mode and the stationary filter](specs/map-explore.md): map modes; merge stationary periods
- [Spec: Map time filter](specs/map-time-filter.md): show one time range on the map
- [Spec: Accuracy filter and statistical stationary merging](specs/stationary-statistics.md): hide inaccurate locs; χ² tests at one significance level; bridging an outlier
- [Spec: Combined stop accuracy and bridging gaps](specs/still-period-gaps.md): stop accuracy shrinks with more locs; stops in one place merge across gaps
- [Spec: Settings](specs/settings.md): settings file with defaults in the repo; Settings screen
- [Spec: Settings carry over](specs/settings-carry-over.md): settings travel in the backup and come back with Restore
- [Spec: Export and import](specs/data-export.md): share a time range as a JSON file; view someone else's file
- [Spec: About overview](specs/about-overview.md): About as plain rows of versions and environment
- [Spec: Track segmentation](specs/track-segmentation.md): stops vs movement by statistics; short pauses
- [Spec: Bottom tabs and accuracy circles](specs/tabs-and-accuracy.md): accuracy circle per loc; the tabs are replaced by *The parking spot first*
- [Spec: Durable data and activity estimates](specs/durable-data.md): data survives updates and uninstalls; versions; activity estimates
- [Spec: Architecture refactor](specs/architecture-refactor.md): layers, one track analysis, one camera owner; tickets T26–T37
- [Spec: Park pins](specs/park-pins.md): a pin where the car or bicycle was left, set and removed by itself; map overlays
- [Spec: Keep tracking in the background](specs/keep-tracking.md): tracking resumes after Android ended the app; the notification stays
- [Spec: Activity classification](specs/activity-classification.md): one class per moment from speed, distance and estimates; labels removed; one look on the Map and the Timeline
- [Spec: Data levels](specs/data-levels.md) (draft): raw data becomes periods, then only park locs, then nothing; which data goes first
- [Spec: The parking spot first](specs/spot-first-ui.md): home is the answer; possible places, details and raw data lie behind it
- [Spec: Vehicles](specs/vehicles.md): a pin stands for one car or bicycle; its last trip, name and picture; swapping; exact place, note, photo
- [Spec: Tracked vehicles](specs/tracked-vehicles.md): the vehicles the app follows; guesses look like guesses and can be off; adding one by hand; tickets T49–T52
- [Spec: Adaptive sampling](specs/adaptive-sampling.md): fewer locs where nothing is expected to change, without losing parkings
- [Spec: Notification after parking](specs/parking-notification.md): says where a vehicle was parked once a trip has ended; when, for which vehicles, how it follows
- [Spec: Trip history](specs/trip-history.md): the trips of a vehicle, or all, on a map with a list; giving a trip to another vehicle
- [Glossary](glossary.md): the words we use

## Design
- [Technology](design/technology.md): platform and libraries
- [Code map](design/code-map.md): to change X, open file Y; recipes; surprises
- [Architecture](design/architecture.md): structure, target modules, dependency rules
- [Location](design/location.md): how positions are obtained, permissions, Activity Recognition
- [Settings](design/settings.md): the settings file, the Settings screen, how to add a setting
- [Data storage](design/data.md): database, keeping data across installs, migrations, DB versions, the import database
- [Export file format](design/export-format.md): the `dudepark-export` JSON file, so a person or Claude can read it
- [Battery](design/battery.md): what recording asks of the phone, before and after adaptive sampling; the estimated drain
- [User interface](design/ui.md): screens
- [UX](design/ux.md): how to decide what is easy to use, and how it is reviewed
- [Navigation](design/navigation.md): the graph of screens, menus and dialogs and the interactions between them

## Development
- [Workflow](development/workflow.md): specs, tickets, PRs, review, squash-merge
- [Testing](development/testing.md): test-driven development rules
- [Pictures of the screens](development/ui-shots.md): look at the app without a phone
- [Test journeys](development/test-journeys.md): made-up and real days with a known truth, scored; files to open in the app
- [Coding standards](development/coding-standards.md)
- [Code review](development/code-review.md)
- [Working with coding agents](development/agents.md)
- [Build and delivery](development/build.md): toolchain, CI, getting the APK

## History
- [Decision log](decisions.md): dated list of the real decisions, with their reasons

Project rules for contributors and AI agents are in [CLAUDE.md](../CLAUDE.md).
