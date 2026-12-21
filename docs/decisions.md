# Decision log

Newest first. Link to the article that explains the decision in more detail.

| Date       | Decision | Details |
|------------|----------|---------|
| 2026-12-21 | Full app stays native Kotlin; planned stack: Compose, Room, WorkManager | [technology](technology.md) |
| 2026-12-21 | Full app tracks with fused location + Activity Recognition; direct GPS becomes a debug mode | [location](location.md) |
| 2026-12-21 | All docs must be linked, directly or indirectly, from the home `README.md` (rule kept in `CLAUDE.md`) | [docs index](README.md) |
| 2026-12-21 | First goal is only to prove GPS works: one screen, lat/long, refresh | [ui](ui.md) |
| 2026-12-21 | Native Android in Kotlin, no AndroidX or third-party libraries | [architecture](architecture.md) |
| 2026-12-21 | Use framework `LocationManager` GPS provider, not Play Services fused location | [location](location.md) |
| 2026-12-21 | Foreground location only; request fine + coarse at runtime | [location](location.md) |
| 2026-12-21 | CI builds a debug APK on manual trigger only, uploaded as an artifact | [build](build.md) |
| 2026-12-21 | Commit straight to `main`, no PRs | [build](build.md) |
