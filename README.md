# Calarm

Turns calendar events into alarms that ring until you dismiss them. Android 14 and newer.

It reads the calendars already synced to the phone, so there is no sign-in. It has no internet permission.

## Behaviour

- Alarms are set per event, per series, or by rules (every event, or title contains a text).
  A single event's setting beats the series, which beats the rules.
- Default is 30 minutes before the start; can be changed globally, per calendar and per event.
- If an alarm is set too late for that, it rings 5 minutes, 1 minute or 0 minutes before the start, whichever comes next.
- Snooze is 5 minutes, or 30 seconds when the start is 5 minutes away or less.
- Unanswered alarms ring for 10 minutes, pause for 5, and repeat until dismissed (configurable)
- Moved events ring at the new time. Deleted and cancelled events stop ringing.
- Alarms survive a reboot, even before the first unlock. For this, titles and times of planned alarms
  are kept in storage that is readable before unlocking.
- To open over the lock screen, Calarm needs Android's full-screen permission (on by default) or "Display over other apps".
  If neither is allowed, the app shows a warning that leads to the first one.

## Installing

Copy the APK to the phone and open it. Calarm asks for calendar and notification access on first start.

## Building

`./gradlew assembleRelease` needs JDK 21 and the Android SDK. Without `keystore/` the APK is unsigned.

GitHub Actions builds every push. A tag like `v0.1.0` also creates a release with the APK. It needs two repository secrets:

- `KEYSTORE_BASE64`: output of `base64 -i keystore/calarm.jks`
- `KEYSTORE_PASSWORD`: content of `keystore/password.txt`

**Back up `keystore/`.** Android only installs an update if it is signed with the same key.
