#!/usr/bin/env bash
# Starts the real server with Docker Compose, as on a family's machine, then checks it from outside:
# first link, phones, protected container, backup and restore. Everything is erased at the end.
#
# Usage: scripts/server-trial.sh
set -euo pipefail
cd "$(dirname "$0")/../server"

# A name of its own: a real server on the same machine is left alone.
export COMPOSE_PROJECT_NAME=tabbalia-trial
export TABBALIA_SOURCE=. TABBALIA_DOMAIN=tabbalia.example.org TABBALIA_BEHIND_PROXY=true
export TABBALIA_PORT=127.0.0.1:8099:8080
url=http://127.0.0.1:8099
copy=$(mktemp)
trap 'docker compose logs; docker compose down --volumes; rm -f "$copy"' EXIT

fail() { echo "FAILED: $*" >&2; exit 1; }
start() {
  docker compose up --detach
  for _ in {1..30}; do
    if curl --silent --fail "$url/healthz"; then return; fi
    sleep 1
  done
  fail "the server does not start"
}
members() { curl --silent --show-error --fail --header "Authorization: Bearer $1" "$url/v1/family" | jq '.devices | length'; }

docker compose build
start

link=$(docker compose exec -T server /tabbalia-server new-family | grep -oE 'https://tabbalia\.example\.org/join#[A-Za-z0-9_-]{43}')
token=$(curl --silent --show-error --fail --json "{\"invite\":\"${link#*#}\"}" "$url/v1/join" | jq --raw-output .token)
[[ "$(members "$token")" == 1 ]] || fail "the first phone does not see its family"

container=$(docker compose ps --quiet server)
[[ "$(docker inspect --format '{{.Config.User}} {{.HostConfig.ReadonlyRootfs}} {{.HostConfig.CapDrop}}' "$container")" == "nonroot true [ALL]" ]] ||
  fail "the container has too many rights"

docker compose exec -T server /tabbalia-server backup > "$copy"
docker compose down --volumes
docker compose run --rm -T server restore < "$copy"
start
[[ "$(members "$token")" == 1 ]] || fail "the restored server does not know the phone"
echo "All good."
