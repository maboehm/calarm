# Source this in zsh: points all Android tooling at the self-contained copy in .tooling/
ROOT="${CALARM_ROOT:-${${(%):-%x}:a:h:h}}"
export JAVA_HOME="${CALARM_JAVA_HOME:-/Applications/Android Studio.app/Contents/jbr/Contents/Home}"
export ANDROID_HOME="$ROOT/.tooling/sdk" ANDROID_SDK_ROOT="$ROOT/.tooling/sdk"
export ANDROID_USER_HOME="$ROOT/.tooling/home" ANDROID_EMULATOR_HOME="$ROOT/.tooling/home"
export ANDROID_AVD_HOME="$ROOT/.tooling/home/avd" GRADLE_USER_HOME="$ROOT/.tooling/gradle-home"
export PATH="$JAVA_HOME/bin:$ANDROID_HOME/platform-tools:$ANDROID_HOME/emulator:$ROOT/.tooling/gradle/bin:$PATH"
# Java ignores HTTPS_PROXY, so translate it (kept in the environment only, never on disk).
if [ -n "${HTTPS_PROXY:-}" ]; then
  export GRADLE_OPTS="$(python3 - <<'P'
import os,urllib.parse as u
p=u.urlparse(os.environ['HTTPS_PROXY']);o=[]
for s in('http','https'):
  o+=[f'-D{s}.proxyHost={p.hostname}',f'-D{s}.proxyPort={p.port}']
  if p.username:o+=[f'-D{s}.proxyUser={u.unquote(p.username)}',f'-D{s}.proxyPassword={u.unquote(p.password or "")}']
print(' '.join(o+['-Djdk.http.auth.tunneling.disabledSchemes=','-Dhttp.nonProxyHosts=localhost|127.0.0.1']))
P
)"
fi
# IPv4 so Java matches the sandbox's proxy rule. Matching client/requested JVM args let
# `gradle --no-daemon` run in a single process (no localhost daemon connection needed).
CALARM_JVM="-Xms64m -Xmx3g -XX:MaxMetaspaceSize=1g -Dfile.encoding=UTF-8 -Djava.net.preferIPv4Stack=true"
export JAVA_OPTS="$CALARM_JVM"
g() { gradle --no-daemon --console=plain "-Dorg.gradle.jvmargs=$CALARM_JVM" -Pkotlin.compiler.execution.strategy=in-process "$@"; }
shot() { adb -e exec-out screencap -p > "$ROOT/.tooling/$1.png"; sips -Z 1000 "$ROOT/.tooling/$1.png" >/dev/null 2>&1; }
# tap "text": taps the first element whose text or description contains it
tap() { adb -e exec-out uiautomator dump /dev/tty 2>/dev/null | python3 "$ROOT/scripts/find.py" "$@" | while read x y; do adb -e shell input tap $x $y < /dev/null; done; }
ui() { adb -e exec-out uiautomator dump /dev/tty 2>/dev/null | grep -oE '(text|content-desc)="[^"]+"' | sed 's/^[^=]*=//' | tr '\n' ' '; echo; }
# Alarm state in readable form, and whether it is ringing right now.
st() { adb -e shell cat /data/user_de/0/de.maboehm.calarm/files/state.json | python3 "$ROOT/scripts/state.py"; adb -e shell dumpsys activity services de.maboehm.calarm | grep -q 'ServiceRecord.*RingService' && echo RINGING || echo silent; }
waitring() { for i in $(seq ${1:-40}); do adb -e shell dumpsys activity services de.maboehm.calarm | grep -q 'ServiceRecord.*RingService' && break; sleep 1; done; adb -e shell date +%T; }
boot() { (emulator -avd calarm -no-window -no-audio -no-boot-anim -no-snapshot -no-metrics > "$ROOT/.tooling/emu.log" 2>&1 &) 2>/dev/null; sleep 2; adb start-server >/dev/null 2>&1; waitboot; }
waitboot() { for i in $(seq 40); do [ "$(adb shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" = 1 ] && break; sleep 1.5; done; adb root >/dev/null 2>&1; sleep 2; }
