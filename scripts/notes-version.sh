#!/usr/bin/env bash
# Affiche le texte d'une version du CHANGELOG.md, pour l'annonce sur GitHub.
# Usage : scripts/notes-version.sh 1.2.3
set -euo pipefail
cd "$(dirname "$0")/.."

notes=$(awk -v title="## [$1]" '
    index($0, "## [") == 1 { inside = index($0, title) == 1; next }
    /^\[[^]]+\]: / { inside = 0 }
    inside' CHANGELOG.md)
if [[ -z "${notes//[[:space:]]/}" ]]; then
    echo "::error::La version $1 n'a pas de texte dans CHANGELOG.md" >&2
    exit 1
fi
echo "$notes"
