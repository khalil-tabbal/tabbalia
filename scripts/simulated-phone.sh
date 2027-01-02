# Shared by the trials on a simulated phone: source it, do not run it. The APK is the first argument.
# WARNING: the trials change the phone's clock and PIN. Never run them on a real phone.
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
  echo "On screen:" >&2
  adb exec-out uiautomator dump /dev/tty | grep -oE 'text="[^"]+"' >&2 || true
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
# On a first boot, the slow Android launcher or status bar can cover the app with "not responding".
choose_france() {
  local stuck
  stuck=$(adb shell dumpsys window | grep -oE 'mCurrentFocus=.*Application Not Responding: [a-z0-9.]+' | grep -oE '[a-z0-9.]+$' | head -1 || true)
  case "$stuck" in
    '' | "$app") ;;
    # Android restarts it at once, and it would be just as slow again: give it time.
    com.android.systemui) tap Wait || true ;;
    *) adb shell am force-stop "$stuck" ;;
  esac
  adb shell am start -W -n "$app/.MainActivity" > /dev/null
  # Asked once, before the country.
  if tap 'Prendre mes m[^"]*'; then sleep 2; fi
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
