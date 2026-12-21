# Docs

The project wiki: decisions and how things work, as short articles. Keep it
current: docs change in the same PR as the code they describe.

## Product
- [Brainstorm](product/brainstorm.md): undecided ideas for the final app
- [Spec: POC location log](specs/poc-location-log.md): record a fix every minute, show it on a map
- [Spec: Map explore mode and the stationary filter](specs/map-explore.md): map modes; merge stationary periods
- [Spec: Map time filter](specs/map-time-filter.md): show one time range on the map
- [Spec: Accuracy filter and statistical stationary merging](specs/stationary-statistics.md): hide inaccurate fixes; χ² tests at one significance level; bridging an outlier
- [Spec: Combined stop accuracy and bridging gaps](specs/still-period-gaps.md): stop accuracy shrinks with more fixes; stops at one spot merge across gaps
- [Spec: Bottom tabs and accuracy circles](specs/tabs-and-accuracy.md): Status/Map/Account tabs; accuracy circle per fix
- [Spec: Durable data and activity estimates](specs/durable-data.md): data survives updates and uninstalls; versions; activity estimates
- [Glossary](glossary.md): the words we use

## Design
- [Technology](design/technology.md): platform and libraries
- [Architecture](design/architecture.md): structure, target modules, dependency rules
- [Location](design/location.md): how positions are obtained, permissions, Activity Recognition
- [Data storage](design/data.md): database, keeping data across installs, migrations, DB versions
- [Battery](design/battery.md): **must fix**: current drain and the plan
- [User interface](design/ui.md): screens

## Development
- [Workflow](development/workflow.md): specs, tickets, PRs, review, squash-merge
- [Testing](development/testing.md): test-driven development rules
- [Coding standards](development/coding-standards.md)
- [Code review](development/code-review.md)
- [Working with coding agents](development/agents.md)
- [Build and delivery](development/build.md): toolchain, CI, getting the APK
- [Versions](development/versions.md): app version, commit and DB version of every `main` commit

## History
- [Decision log](decisions.md): dated list of every decision

Project rules for contributors and AI agents are in [CLAUDE.md](../CLAUDE.md).
