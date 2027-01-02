#!/usr/bin/env bash
# Real family trial: the app on a simulated phone, the real server, and nginx for HTTPS as in
# server/README.md. The screen stays off, in Doze:
#   1. it opens an invitation and joins a family;
#   2. nobody answers the alarm: the missed dose reaches the server at once;
#   3. a relative's dose could be missed: the phone asks the server three minutes later.
# Run it after scripts/alarm-trial.sh, on the same phone. WARNING: erases the app's data.
#
# Usage: scripts/family-trial.sh [app-debug.apk]
set -euo pipefail

source "$(dirname "$0")/simulated-phone.sh"
server=$(realpath "$(dirname "$0")/../server")
images=app/build/family-trial
nginx=nginx:1.31.11-alpine@sha256:25a0ee122bb000ec1286aa01f6dd34c8e01fb1a2c730e723398c513093cdc2c8
# How the simulated phone calls this machine.
host=10.0.2.2
work=$(mktemp -d)
mkdir -p "$images" "$work/data"
trap 'docker logs tabbalia-trial-nginx 2>&1 | tail -20; docker rm --force tabbalia-trial-nginx > /dev/null || true; kill "${program:-}" 2> /dev/null || true' EXIT

say "Server"
(cd "$server" && go build -o "$work/server" .)
export TABBALIA_DATA="$work/data" TABBALIA_DOMAIN="$host:8443" TABBALIA_BEHIND_PROXY=true
"$work/server" serve &
program=$!
openssl req -x509 -newkey rsa:2048 -nodes -days 60 -subj "/CN=$host" -addext "subjectAltName=IP:$host" \
  -keyout "$work/key.pem" -out "$work/cert.pem" 2> /dev/null
cat > "$work/nginx.conf" <<'CONF'
events {}
http {
  access_log /dev/stdout;
  server {
    listen 8443 ssl;
    ssl_certificate /trial/cert.pem;
    ssl_certificate_key /trial/key.pem;
    location / {
      proxy_pass http://127.0.0.1:8080;
      proxy_set_header X-Forwarded-For $remote_addr;
    }
  }
}
CONF
chmod -R a+rX "$work"
docker run --detach --name tabbalia-trial-nginx --network host --volume "$work:/trial:ro" "$nginx" nginx -c /trial/nginx.conf -g 'daemon off;' > /dev/null
answers() { curl --silent --fail --cacert "$work/cert.pem" --connect-to "$host:8443:127.0.0.1:8443" "https://$host:8443/healthz"; }
wait_for 60 "the server does not answer" answers
# requests <text>: how many requests the phone made
requests() { docker logs tabbalia-trial-nginx 2> /dev/null | grep -c "\"$1" || true; }
more_requests() { (($(requests "$1") > $2)); }
[[ "${SERVER_ONLY:-}" != true ]] || { "$work/server" new-family; requests 'GET /healthz'; exit; }

say "Phone"
# The alarm trial leaves it rebooted, with its PIN never entered.
unlock() {
  adb shell input keyevent WAKEUP
  adb shell wm dismiss-keyguard
  sleep 2
  if locked; then
    adb shell input text 1234
    adb shell input keyevent ENTER
    sleep 2
  fi
  ! locked
}
wait_for 60 "the phone stays locked" unlock
adb shell locksettings clear --old 1234 || true
adb shell dumpsys deviceidle unforce > /dev/null
adb shell dumpsys battery reset
set_time_zone Europe/Paris
set_clock '2027-01-15 11:00:00'
adb shell pm clear "$app" > /dev/null
if since 33; then adb shell pm grant "$app" android.permission.POST_NOTIFICATIONS; fi
# Only debug builds accept certificates added by hand.
name=$(openssl x509 -in "$work/cert.pem" -noout -subject_hash_old).0
certificates=/data/misc/user/0/cacerts-added
adb push "$work/cert.pem" "/data/local/tmp/$name" > /dev/null
adb shell "mkdir -p $certificates && mv /data/local/tmp/$name $certificates/ && chown -R system:system $certificates && chmod 755 $certificates && chmod 644 $certificates/$name && restorecon -R $certificates"
wait_for 60 "France is not on screen" choose_france

say "Invitation"
link=$("$work/server" new-family | grep -oE "join#[A-Za-z0-9_-]{43}")
adb shell "am start -W -a android.intent.action.VIEW -d 'tabbalia://$host:8443/$link' $app" > /dev/null
wait_for 30 "the invitation does not open" tap Papa
photo 1-invitation
wait_for 10 "the invitation cannot be accepted" tap "Oui, rejoindre"
wait_for 60 "the phone does not send its doses" more_requests "PUT /v1/state" 0
sleep 3
photo 2-family

say "Missed dose, phone in Doze"
adb shell input keyevent HOME
adb shell am kill "$app"
adb shell input keyevent SLEEP
sleep 3
enter_doze
set_clock '2027-01-15 12:59:30'
wait_for 90 "the 13:00 alarm did not ring" ringing
set_clock '2027-01-15 13:59:20'
# The alarm that comes back every ten minutes is sent too: let it pass.
sleep 20
sent=$(requests "PUT /v1/state")
wait_for 60 "the dose is not marked as missed" equals MISSED "SELECT event FROM dose WHERE at='2027-01-15T13:00'"
wait_for 60 "the missed dose does not reach the server" more_requests "PUT /v1/state" "$sent"

say "A relative's dose, phone in Doze"
# The server knows this relative, but cannot say anything about her dose of 14:30.
adb shell am force-stop "$app"
python3 - "$work" <<'PYTHON'
import datetime, json, sqlite3, sys, zoneinfo
work = sys.argv[1]
server = sqlite3.connect(f"{work}/data/tabbalia.db")
server.execute("INSERT INTO device SELECT 'relative', id, 'none', 1, NULL, 1 FROM family")
server.commit()
due = datetime.datetime(2027, 1, 15, 14, 30, tzinfo=zoneinfo.ZoneInfo("Europe/Paris"))
milliseconds = int(due.timestamp() * 1000)
dose = {"at": "2027-01-15T14:30", "due": milliseconds, "status": "LATER"}
shared = {"sentAt": milliseconds - 3_600_000, "place": "Europe/Paris", "doses": [dose]}
relatives = json.dumps([{"id": "relative", "name": "Maman", "publicKey": "none", "shared": shared}])
with open(f"{work}/relative.sql", "w") as file:
    file.write(f"UPDATE setting SET value='{relatives}' WHERE name='family_relatives';\n")
PYTHON
adb push "$work/relative.sql" /data/local/tmp/ > /dev/null
adb shell "sqlite3 /data/user_de/0/$app/databases/tabbalia.db < /data/local/tmp/relative.sql"
# A force-stopped app receives nothing until it is opened again.
wait_for 60 "the phone stays locked" unlock
adb shell am start -W -n "$app/.MainActivity" > /dev/null
sleep 5
adb shell input keyevent HOME
adb shell am kill "$app"
adb shell input keyevent SLEEP
sleep 3
enter_doze
set_clock '2027-01-15 15:32:20'
sleep 15
dozing || fail "the phone left Doze before the check"
asked=$(requests "GET /v1/family")
wait_for 75 "the phone does not ask about its relative" more_requests "GET /v1/family" "$asked"

! contains "$app" "$(adb logcat -d -b crash)" || fail "the app crashed"
say "All good. Screenshots: $images"
