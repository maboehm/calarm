# Calarm

Android app (Kotlin, Compose, single module). The user does not read the code; verify behaviour yourself.

- `Planner.kt`: all decisions about what rings when. Pure Kotlin, tested in `PlannerTest`. Put logic here.
- `Engine.kt`: persisted state (JSON, device-protected storage), registers one system alarm for the next due item.
- `RingService` rings exactly while `state.ringing` is non-empty; `RingActivity` is the lock screen UI.
- `CalendarSource.kt`: read-only access to the calendar provider. Keys use sync ids, falling back to row ids.
- All UI text lives in `values/strings.xml` and `values-de/strings.xml`; keep both complete (lint fails otherwise).
- Raise `versionCode` and `versionName` in `app/build.gradle.kts` for every APK handed to the user (`dist/`).

## Toolchain
Self-contained in `.tooling/` (SDK, Gradle, emulator image `calarm`). `. scripts/env.sh` in zsh, then `g <tasks>`.
`scripts/unit-test.sh` runs the unit tests without Gradle's test workers.
The nono profile `claude` opens ports 5037, 5554 and 5555 for adb and the emulator. Gradle workers cannot run in the sandbox, `g` avoids them. The profile blocks writes to `.git/config` and hooks on purpose.
Never commit `keystore/`.
