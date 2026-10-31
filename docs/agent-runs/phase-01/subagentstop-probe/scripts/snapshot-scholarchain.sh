#!/usr/bin/env bash
# Read-only ScholarChain fingerprint. Usage: snapshot-scholarchain.sh <output-file>
set -euo pipefail
export LC_ALL=C GIT_OPTIONAL_LOCKS=0

SC=/home/namkhanh/ScholarChain
marker=$SC/.claude/.last-test-run

{
  echo "head $(git -C "$SC" rev-parse HEAD)"
  echo '--- status, including ignored files'
  git -C "$SC" status --porcelain=v1 --ignored
  echo '--- local git config'
  sha256sum "$SC/.git/config"
  echo '--- git hooks'
  find "$SC/.git/hooks" -type f -print0 | sort -z | xargs -0 -r sha256sum
  echo '--- test marker'
  if [ -e "$marker" ]; then sha256sum "$marker"; else echo absent; fi
} >"$1"
