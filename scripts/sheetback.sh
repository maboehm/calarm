# Opens an event, taps something in its sheet, presses Back: must close every time.
. "${0:a:h}/env.sh"
for t in "Alarm" "Alarm" "5 min" "Zum Beginn" "30 min" "-" "Alarm" "Alarm"; do
  tap "Architecture review"; sleep .8; [ "$t" = - ] || tap "$t"; sleep .8; adb shell input keyevent BACK; sleep .9
  ui | grep -q 'Im Kalender' && { echo "$t: OPEN"; adb shell input tap 500 300; sleep 1; } || echo "$t: closed"
done
