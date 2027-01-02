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

source "$(dirname "$0")/simulated-phone.sh"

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
