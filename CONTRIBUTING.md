# Contributing

Open the folder in Android Studio, or run `./gradlew assembleDebug` with JDK 21 and the Android SDK. The debug build
installs next to a released Calarm. Before a pull request, run what CI runs:

    ./gradlew testDebugUnitTest lintDebug assembleRelease

## How it works

There is one state (`AppState`), saved as a JSON file. Every change goes through `Engine`, which asks `Planner` what should
ring when, saves the result and registers a single system alarm for the next thing due. The UI shows the state and never
decides anything itself.

    calendar change, reboot, user input  ->  Engine  ->  Planner  ->  new state  ->  system alarm, UI, RingService

All code is in `app/src/main/java/de/maboehm/calarm/`:

| File | Content |
| --- | --- |
| `Model.kt` | Data classes: events, settings, planned and active alarms |
| `Planner.kt` | All decisions about what rings when. No Android code, tested in `PlannerTest` |
| `CalendarSource.kt` | Reads events and calendars from Android |
| `Engine.kt` | Loads, changes and saves the state, sets the system alarm |
| `Receivers.kt` | Where Android wakes the app: alarm, reboot, calendar change, notification buttons |
| `RingService.kt`, `RingActivity.kt` | Sound and vibration, alarm screen |
| `Notifications.kt` | Ringing and snoozed notifications |
| `MainActivity.kt` | Start of the app, main screen with its three tabs |
| `ListView.kt`, `WeekView.kt`, `MonthView.kt` | The tabs. `CalendarUi.kt` has what they share |
| `EventSheet.kt`, `SettingsScreen.kt`, `Dialogs.kt` | Details of an event, settings |
| `Setup.kt` | Welcome screen, and checks for things that would keep alarms from ringing |
| `Format.kt`, `Theme.kt` | Times and dates as text, colors |

## Rules

- Put logic into `Planner` and add a test.
- New settings need a default value, and existing ones keep their name and type. Otherwise the saved state of installed
  apps can't be read, and all alarms are lost.
- Texts go into both `values/strings.xml` and `values-de/strings.xml`. Lint fails if one is missing.
- Everything has to work with a screen reader, with the largest font size, and in landscape.
- A new permission needs a very good reason, and an entry in the README and `scripts/check-permissions.sh`.
  Internet access will not be added.
- New dependencies need checksums, see the README.
- Formatting follows the official Kotlin style with 140 characters per line (`.editorconfig`).

`scripts/` also has helpers for testing on an emulator, written for macOS and zsh: `env.sh` (build and tap through the
app), `seed.py` (fill the calendar with test events).

Contributions are published under the [GPL-3.0](LICENSE), like the rest of Calarm.
