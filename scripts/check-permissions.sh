#!/bin/bash
# Fails if an APK asks for any permission that is not explained in the README. Usage: check-permissions.sh <apk>
# Looks at the finished APK, because libraries can add permissions that are not in our own manifest.
set -euo pipefail
apk="${1:?Usage: check-permissions.sh <apk>}"
tools=$(find "$ANDROID_HOME/build-tools" -mindepth 1 -maxdepth 1 -name '[0-9]*' ! -name '*-rc*' | sort -V | tail -1)
expected="android.permission.FOREGROUND_SERVICE
android.permission.FOREGROUND_SERVICE_SYSTEM_EXEMPTED
android.permission.POST_NOTIFICATIONS
android.permission.READ_CALENDAR
android.permission.RECEIVE_BOOT_COMPLETED
android.permission.SYSTEM_ALERT_WINDOW
android.permission.USE_EXACT_ALARM
android.permission.USE_FULL_SCREEN_INTENT
android.permission.VIBRATE
android.permission.WAKE_LOCK
de.maboehm.calarm.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION"
dump=$("$tools/aapt2" dump permissions "$apk")
actual=$(sed -nE "s/^uses-permission[^:]*: name='([^']*)'.*/\1/p" <<< "$dump" | LC_ALL=C sort)
diff <(echo "$expected") <(echo "$actual") || { echo "Permissions differ from the expected ones (left)" >&2; exit 1; }
echo "Permissions are as documented, no internet access"
