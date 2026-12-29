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

Download the APK from the [releases page](https://github.com/maboehm/calarm/releases) and open it. Calarm asks for
calendar and notification access on first start.

## Updating

Calarm does not update itself, on purpose: that would need internet access and the right to install apps. An app that
reads all your calendars should have neither. Instead, use one of these:

- [Obtainium](https://github.com/ImranR98/Obtainium): add `https://github.com/maboehm/calarm` once, and it tells you about
  new releases and installs them.
- Settings > Check for updates in Calarm opens the releases page in the browser.

Android only accepts updates signed with the same key as the installed app.

### If Android blocks the update

Google is introducing [developer verification](https://developer.android.com/developer-verification): phones with Google
services will block apps from developers who are not registered with Google. Calarm is not registered. As of December 2026
this only affects some app stores in four countries, but it is to reach all countries and ways of installing
[during 2027](https://developer.android.com/blog/posts/android-developer-verification-2027).

This is controversial. Google says it protects people from fraud and malware. Critics object that developers have to
register with Google even for apps outside the Play Store, and that you should decide yourself what runs on your phone.
[Keep Android Open](https://keepandroidopen.org/) explains the objections and what you can do about it. It is worth a look.

Once it reaches your phone, new installs and updates of Calarm fail. Google only describes installs and updates as
blocked, so an installed version should keep working. To install updates again, do this once
([Google's guide](https://support.google.com/android/answer/17588095)):

1. In the developer options, turn on "Allow apps from unverified developers".
2. Restart the phone and wait 24 hours.
3. Confirm, and choose "indefinitely". After the 7-day option, updates would probably stop again.

This setting applies to all apps, not just Calarm. Installing with `adb install` works without it.
Registering Calarm is the alternative, and only worth it if many other people use it.

## Building

`./gradlew assembleRelease` needs JDK 21 and the Android SDK. Without `keystore/` the APK is unsigned.

GitHub Actions checks every push and pull request, without access to any secrets. A tag like `v1.2.3` builds, signs
and publishes a release. The version comes from the tag. Signing happens in a separate job that runs no build code,
and waits for approval if the repository is public. `scripts/github-setup.sh` sets all of this up once.

Dependabot suggests updates once a month, for versions that are at least 5 days old.

Every dependency is checked against `gradle/verification-metadata.xml`. Dependabot can't update that file, so its Gradle
pull requests fail until you add the new checksums to their branch. To do that, delete the file and run:

    GRADLE_USER_HOME=$(mktemp -d) ./gradlew --write-verification-metadata sha256 assembleRelease lintDebug testDebugUnitTest

The empty Gradle home matters, because Gradle leaves out files it has already processed. It also only records the `aapt2`
tool of the system it runs on. When run on a Mac, add the entry for the `-linux.jar` by hand, as CI needs it.

**Back up `keystore/`.** Android only installs an update if it is signed with the same key.
