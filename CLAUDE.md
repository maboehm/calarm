# Calarm

Android app (Kotlin, Compose, single module). The user does not read the code; verify behaviour yourself.

- `Planner.kt`: all decisions about what rings when. Pure Kotlin, tested in `PlannerTest`. Put logic here.
- `Engine.kt`: persisted state (JSON, device-protected storage), registers one system alarm for the next due item.
- `RingService` rings exactly while `state.ringing` is non-empty; `RingActivity` is the lock screen UI.
- `CalendarSource.kt`: read-only access to the calendar provider. Keys use sync ids, falling back to row ids.
- Accessibility: text contrast 4.5:1 (`textOn`), labels for screen readers, usable at font scale 2.0 and in landscape.
- New permissions go into `scripts/check-permissions.sh` and the table in the README. `CONTRIBUTING.md` lists all files.
- All UI text lives in `values/strings.xml` and `values-de/strings.xml`; keep both complete (lint fails otherwise).
- The version comes from the release tag. `appVersion` in `app/build.gradle.kts` is the fallback for local builds; the version code is derived from it.
- Changing dependencies needs new checksums, see README. Verify with an empty `GRADLE_USER_HOME`: a warm cache hides missing entries.
- Workflows: pin actions to commits, no secrets or write access in jobs that run Gradle, no cache in releases. Check with `UV_TOOL_DIR=$PWD/.tooling/uv-tools uvx zizmor .github`.

## Toolchain
Self-contained in `.tooling/` (SDK, Gradle, emulator image `calarm`). `. scripts/env.sh` in zsh, then `g <tasks>`.
`scripts/unit-test.sh` runs the unit tests without Gradle's test workers.
The nono profile `claude` opens ports 5037, 5554 and 5555 for adb and the emulator. Gradle workers cannot run in the sandbox, `g` avoids them. The profile blocks writes to `.git/config` and hooks on purpose.
Never commit `keystore/`.
