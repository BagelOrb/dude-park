# Architecture

**Status:** minimal proof of concept: prove that GPS works.

- One Gradle module, `:app`, package `com.bagelorb.dudepark`.
- One activity, `MainActivity`, holds all logic. There are no fragments,
  ViewModels or dependency injection yet, because one screen with one action
  doesn't need them. Split things out when a second screen or real state arrives.
- No third-party or AndroidX libraries: only the Android framework and the
  Kotlin standard library. This keeps the build small and the APK tiny.

The planned stack for the full app is in [technology](technology.md).
