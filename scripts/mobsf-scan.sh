#!/usr/bin/env bash
# Analyses an APK with a local MobSF server, and fails on any high severity finding.
# The server runs on this machine only: the APK is not sent anywhere.
#
# Usage: scripts/mobsf-scan.sh app-release.apk
set -euo pipefail

apk="$1"
image=opensecurity/mobile-security-framework-mobsf:v4.7.1@sha256:1b45341273da0e3e520a979903b5c75a5814d165e31e3093fe20540ae70dec96
reports=app/build/reports/mobsf
url=http://127.0.0.1:8000
key=$(openssl rand -hex 32)
mkdir -p "$reports"

server=$(docker run --detach --publish 127.0.0.1:8000:8000 --env "MOBSF_API_KEY=$key" "$image")
trap 'docker rm --force "$server" > /dev/null' EXIT

call() { curl --silent --show-error --fail --header "Authorization: $key" "$@"; }

for _ in {1..60}; do
  if curl --silent --output /dev/null "$url"; then break; fi
  sleep 3
done

hash=$(call --form "file=@$apk;type=application/octet-stream" "$url/api/v1/upload" | jq --raw-output .hash)
call --data "hash=$hash" "$url/api/v1/scan" > "$reports/report.json"
call --data "hash=$hash" "$url/api/v1/scorecard" > "$reports/scorecard.json"

jq --raw-output '
  "MobSF security score: \(.security_score)/100",
  (.high[] | "HIGH: \(.title)"),
  (.warning[] | "warning: \(.title)")' "$reports/scorecard.json"
jq --raw-output '.secrets[] | "possible secret: \(.)"' "$reports/report.json"
jq --exit-status '.high == []' "$reports/scorecard.json" > /dev/null
