# Calarm

Turns calendar events into alarms that ring until you dismiss them. Android 14 and newer.

It reads the calendars already synced to the phone, so there is no sign-in. It has no internet permission.

<p>
  <img src="docs/screenshots/list.webp" width="240" alt="List of events by day. Events with an alarm are filled with color and show when they ring.">
  <img src="docs/screenshots/week.webp" width="240" alt="Week view with events as blocks. Those with an alarm have an alarm icon.">
  <img src="docs/screenshots/alarm.webp" width="240" alt="Ringing alarm with the event's title, start time and room, a snooze button and a slider to dismiss.">
</p>

## Behaviour

- Alarms are set per event, per series, or by rules (every event, or title contains a text).
  A single event's setting beats the series, which beats the rules.
- Default is 30 minutes before the start; can be changed globally, per calendar and per event.
- If an alarm is set too late for that, it rings 5 minutes, 1 minute or 0 minutes before the start, whichever comes next.
- Snooze is 5 minutes, or 30 seconds when the start is 5 minutes away or less.
- Unanswered alarms ring for 10 minutes, pause for 5, and repeat until dismissed (configurable)
- The list, week and month can show all events, only those with an alarm, or only those without.
- Moved events ring at the new time. Deleted and cancelled events stop ringing.
- Alarms survive a reboot, even before the first unlock.
- To open over the lock screen, Calarm needs Android's full-screen permission (on by default) or "Display over other apps".
  If neither is allowed, the app shows a warning that leads to the first one.

## Privacy and security

Calarm can't send anything anywhere: it has no internet permission. It never changes your calendars, as it can only
read them. There are no ads, no analytics and no accounts.

| Permission | Why |
| --- | --- |
| `READ_CALENDAR` | Read your events |
| `POST_NOTIFICATIONS` | Show ringing and snoozed alarms |
| `USE_EXACT_ALARM` | Ring on the minute |
| `USE_FULL_SCREEN_INTENT` | Open the alarm over the lock screen |
| `SYSTEM_ALERT_WINDOW` | Other way to do that ("Display over other apps"). Off unless you allow it |
| `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_SYSTEM_EXEMPTED` | Keep ringing in the background |
| `RECEIVE_BOOT_COMPLETED` | Set the alarms again after a reboot |
| `VIBRATE`, `WAKE_LOCK` | Vibrate, and stay awake while ringing |

Good to know:

- **Lock screen:** a ringing alarm shows the event's title, time and location without unlocking.
  Settings > Hide event details makes it say "Upcoming event" instead.
- **Storage:** settings and the title, time and location of alarms planned for the next 14 days are kept in one file
  that only Calarm can read. It is readable before the first unlock after a reboot, otherwise alarms would be missed then.
  With "Hide event details", titles and locations are not stored at all. Your title rules and the names of the
  calendar accounts you changed settings for are still in there.
- **Backup:** Calarm is not part of cloud backups. Some phones may still copy its data when you move to a new phone.
- **Sound:** an alarm sound you pick is played from where it is stored, not copied.

### Check it yourself

You need `apksigner` and `aapt2` from the Android SDK build tools, with `ANDROID_HOME` set.

    apksigner verify --print-certs calarm-v1.2.3.apk    # who signed it
    scripts/check-permissions.sh calarm-v1.2.3.apk      # what it may do

The SHA-256 digest of the certificate must be `4613deb5bc482ad3ef9384c757cfe72c541e304496fb6c3acd348771b0fc8afd`.

Releases after v0.4.0 also come with a signed statement from GitHub about the workflow and commit that built them:

    gh attestation verify calarm-v1.2.3.apk --repo maboehm/calarm

To check without trusting GitHub that a release was built from this source, build the same version from a clone and compare the contents:

    git checkout v1.2.3
    CALARM_VERSION_NAME=1.2.3 ./gradlew assembleRelease
    scripts/compare-apk.py calarm-v1.2.3.apk app/build/outputs/apk/release/app-release-unsigned.apk

Reading the code: it is about 2,400 lines, and [CONTRIBUTING.md](CONTRIBUTING.md) says what is where. Start with
`AndroidManifest.xml` (what the app may do) and `CalendarSource.kt` (all calendar access). Releases are built by
[GitHub Actions](.github/workflows/release.yml), and the signing key is never available to build code.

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

Want to change something? See [CONTRIBUTING.md](CONTRIBUTING.md).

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

## License

[GPL-3.0](LICENSE): you may use, change and share Calarm, as long as versions you share stay open under the same license.
