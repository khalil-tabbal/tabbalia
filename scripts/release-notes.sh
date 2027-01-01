#!/usr/bin/env bash
# Prints the CHANGELOG.md text of one version, for the GitHub release.
# Usage: scripts/release-notes.sh 1.2.3
set -euo pipefail
cd "$(dirname "$0")/.."

notes=$(awk -v title="## [$1]" '
    index($0, "## [") == 1 { inside = index($0, title) == 1; next }
    /^\[[^]]+\]: / { inside = 0 }
    inside' CHANGELOG.md)
if [[ -z "${notes//[[:space:]]/}" ]]; then
    echo "::error::Version $1 has no text in CHANGELOG.md" >&2
    exit 1
fi
echo "$notes"
