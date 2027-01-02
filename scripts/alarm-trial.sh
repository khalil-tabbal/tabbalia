#!/usr/bin/env bash
# Real alarm trial on a simulated phone (Android image without Google Play, which accepts "adb root"):
#   1. phone locked with a PIN, screen off, app closed, in Doze, as if left on a table
#      all night: the alarm opens full screen;
#   2. phone rebooted, PIN not entered yet: the next alarm rings too;
#   3. app updated, then phone switched to Japan time: the reminder follows the chosen country;
#   4. nobody answers: the alarm comes back ten minutes later, then gives up after an hour.
# WARNING: changes the phone's clock and PIN. Never run it on a real phone.
#
# Usage: scripts/alarm-trial.sh [app-debug.apk]
set -euo pipefail

apk="${1:-app/build/outputs/apk/debug/app-debug.apk}"
app=io.github.khaliltabbal.tabbalia
images=app/build/alarm-trial
mkdir -p "$images"

if [[ "$(adb shell getprop ro.kernel.qemu)$(adb shell getprop ro.boot.qemu)" != *1* ]]; then
  echo "Refused: this is not a simulated phone." >&2
  exit 1
fi

# Some commands do not exist on older Android versions.
version=$(adb shell getprop ro.build.version.sdk | tr -d '\r')
since() { ((version >= $1)); }

say() { printf '\n== %s\n' "$*"; }
photo() { adb exec-out screencap -p > "$images/$1.png"; }
fail() {
  echo "FAILED: $*" >&2
  photo failure || true
  adb shell dumpsys window | grep -E 'mCurrentFocus|mFocusedApp' >&2 || true
  adb shell dumpsys alarm | grep -A12 "$app" | head -40 >&2 || true
  adb shell dumpsys audio | grep -E 'state:|usage=' | tail -15 >&2 || true
  adb logcat -d -t 300 '*:W' | tail -80 >&2
  exit 1
}

# wait_for <seconds> <failure message> <command…>
wait_for() {
  local deadline=$((SECONDS + $1)) message="$2"
  shift 2
  until "$@"; do
    ((SECONDS < deadline)) || fail "$message"
    sleep 2
  done
}

booted() { [[ "$(adb shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" == 1 ]]; }
# Right after a boot, the connection to the phone can still drop: ask again until it works.
is_root() { adb root > /dev/null 2>&1; adb wait-for-device; [[ "$(adb shell id -u 2>/dev/null | tr -d '\r')" == 0 ]]; }
# query <sql>: reads the app's data
query() { adb shell "sqlite3 /data/user_de/0/$app/databases/tabbalia.db \"$1\"" | tr -d '\r'; }
equals() { [[ "$(query "$2")" == "$1" ]]; }
# Time of the next alarm announced by Android, in milliseconds; empty if there is none.
next_alarm() { adb shell dumpsys alarm | sed -n '/Next alarm clock information/,/^ *$/p' | grep -oE 'time:[0-9]+' | head -1 | cut -d: -f2 || true; }
scheduled() { [[ -n "$(next_alarm)" ]]; }
# tap <text>: taps the element showing that text; fails if it is not there yet
tap() {
  local bounds_found
  bounds_found=$(adb exec-out uiautomator dump /dev/tty | grep -oE "text=\"$1\"[^>]*bounds=\"[^\"]*" | head -1 | grep -oE '[0-9]+' | tail -4 | xargs || true)
  read -r left top right bottom <<< "$bounds_found"
  [[ -n "${bottom:-}" ]] || return 1
  adb shell input tap $(((left + right) / 2)) $(((top + bottom) / 2))
}
# On a first boot, the slow Android launcher or system bars can cover the app with "not responding".
# Killing the system bars makes them start again, as slowly: give them time instead.
choose_france() {
  local stuck
  stuck=$(adb shell dumpsys window | grep -oE 'mCurrentFocus=.*Application Not Responding: [a-z0-9.]+' | grep -oE '[a-z0-9.]+$' | head -1 || true)
  if [[ "$stuck" == com.android.systemui ]]; then
    tap Wait || true
  elif [[ -n "$stuck" && "$stuck" != "$app" ]]; then
    adb shell am force-stop "$stuck"
  fi
  adb shell am start -W -n "$app/.MainActivity" > /dev/null
  tap France
}
become_root() { wait_for 60 "the simulated phone refuses adb root" is_root; }
# contains <pattern> <text>: no "command | grep -q", unreliable with pipefail
contains() { grep -qE "$1" <<< "$2"; }
ringing() { contains 'isForeground=true' "$(adb shell dumpsys activity services "$app")"; }
silent() { ! ringing; }
alarm_visible() { contains 'ResumedActivity.*AlarmActivity' "$(adb shell dumpsys activity activities)"; }
playing() { contains 'state:started.*usage=(USAGE_ALARM|4) ' "$(adb shell dumpsys audio)"; }
locked() { contains 'KeyguardShowing=true|mDreamingLockscreen=true|mShowingLockscreen=true|isStatusBarKeyguard=true' "$(adb shell dumpsys window; adb shell dumpsys activity activities)"; }

dozing() { [[ "$(adb shell dumpsys deviceidle get deep | tr -d '\r')" == IDLE ]]; }
# Unplugged, with the app ranked among those almost never opened.
enter_doze() {
  adb shell dumpsys battery unplug
  if since 28; then adb shell am set-standby-bucket "$app" rare; fi
  adb shell dumpsys deviceidle enable all
  adb shell dumpsys deviceidle force-idle
  dozing || fail "the phone does not enter Doze"
}
set_time_zone() {
  # 3 is setTimeZone, from before the "alarm" command existed.
  if since 31; then adb shell cmd alarm set-timezone "$1"; else adb shell service call alarm 3 s16 "$1" > /dev/null; fi
  [[ "$(adb shell getprop persist.sys.timezone | tr -d '\r')" == "$1" ]] || fail "time zone $1 is refused"
}
# set_clock <Paris time>, whatever the phone's time zone
set_clock() {
  local wanted actual
  wanted=$(TZ=Europe/Paris date -d "$1" +%s)
  # 2 is setTime, from before the "alarm" command could do it.
  if since 31; then adb shell cmd alarm set-time "${wanted}000"; else adb shell service call alarm 2 i64 "${wanted}000"; fi > /dev/null
  actual=$(adb shell date +%s | tr -d '\r')
  ((actual >= wanted && actual < wanted + 10)) || fail "the clock is not set"
}

say "Installation"
adb wait-for-device
wait_for 600 "the phone does not boot" booted
become_root
# Otherwise the simulated network switches the phone back to London time.
adb shell settings put global auto_time 0
adb shell settings put global auto_time_zone 0
set_time_zone Europe/Paris
# Two hours before the alarm: with less than thirty minutes left, Android refuses Doze.
set_clock '2027-01-14 11:00:00'
adb install -r "$apk" > /dev/null
if since 33; then adb shell pm grant "$app" android.permission.POST_NOTIFICATIONS; fi
adb shell am start -W -n "$app/.MainActivity" > /dev/null
sleep 5
wait_for 180 "France is not on screen" choose_france
wait_for 10 "the country is not saved" equals Europe/Paris "SELECT value FROM setting WHERE name='place'"
photo 1-home

say "App closed, phone locked, in Doze"
adb shell locksettings set-pin 1234 > /dev/null
adb shell input keyevent HOME
adb shell am kill "$app"
adb shell input keyevent SLEEP
sleep 3
enter_doze
# Android leaves Doze by itself shortly before an alarm clock, so the state is not checked again.
set_clock '2027-01-14 12:59:30'
wait_for 90 "the 13:00 alarm did not ring" ringing
wait_for 30 "the alarm does not show on the locked screen" alarm_visible
locked || fail "the phone was not locked"
wait_for 20 "no alarm sound" playing
sleep 3
photo 2-alarm-locked

say "Reboot, PIN not entered yet"
# Old phones with full-disk encryption start no app before the PIN is entered: try without a PIN.
encryption=$(adb shell getprop ro.crypto.type | tr -d '\r')
if [[ "$encryption" != file ]]; then adb shell locksettings clear --old 1234; fi
adb reboot
sleep 10
adb wait-for-device
wait_for 900 "the phone does not reboot" booted
become_root
if [[ "$encryption" == file ]]; then
  [[ "$(adb shell getprop sys.user.0.ce_available | tr -d '\r')" != true ]] || fail "the phone is already unlocked"
fi
wait_for 60 "no alarm is scheduled after the reboot" scheduled
# The simulated phone takes the machine's time zone at every boot.
set_time_zone Europe/Paris
# Screen off: on an unlocked phone in use, Android only shows a banner.
adb shell input keyevent SLEEP
set_clock '2027-01-14 15:59:30'
wait_for 90 "the 16:00 alarm did not ring after the reboot" ringing
wait_for 30 "the alarm does not show before the PIN is entered" alarm_visible
sleep 3
photo 3-alarm-after-reboot

say "App update"
adb install -r "$apk" > /dev/null
wait_for 30 "no alarm is scheduled after the update" scheduled

say "Phone switched to Japan time"
set_time_zone Asia/Tokyo
sleep 5
set_clock '2027-01-14 18:59:30'
evening_dose="at='2027-01-14T19:00'"
wait_for 90 "the 19:00 alarm did not ring at the chosen country's time" \
  equals 1 "SELECT count(*) FROM alarm WHERE $evening_dose AND rang - due < 60000"
wait_for 20 "no alarm sound at 19:00" playing
photo 4-alarm-after-time-zone-change

say "Nobody answers"
set_clock '2027-01-14 19:10:20'
wait_for 60 "the alarm does not come back ten minutes later" \
  equals 1 "SELECT count(*) FROM dose NATURAL JOIN (SELECT at, due FROM alarm) WHERE $evening_dose AND event='REMINDED' AND moment - due > 600000"
wait_for 20 "no sound when the alarm comes back" playing
set_clock '2027-01-14 19:59:30'
wait_for 60 "the dose is not marked as missed after an hour" equals MISSED "SELECT event FROM dose WHERE $evening_dose"
wait_for 20 "the alarm still rings after the dose is missed" silent

! contains "$app" "$(adb logcat -d -b crash)" || fail "the app crashed"
say "All good. Screenshots: $images"
