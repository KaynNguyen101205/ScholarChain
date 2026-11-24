#!/usr/bin/env bash
# format-scala.sh: PostToolUse formatter. Silent for non-Scala writes.
# A formatter problem warns and never blocks; sbt check enforces formatting.
set -uo pipefail

warn() {
  printf 'WARNING from format-scala: %s\n' "$1" >&2
  exit 0
}

INPUT=$(cat)
command -v python3 >/dev/null 2>&1 || warn "python3 is not on PATH, so the written file was not formatted"
FILE=$(python3 -I -c 'import json,sys; print(json.load(sys.stdin).get("tool_input",{}).get("file_path") or "")' <<<"$INPUT" 2>/dev/null) ||
  warn "hook input was not valid JSON, so no file was formatted"

case "$FILE" in
  *.scala | *.sbt) ;;
  *) exit 0 ;;
esac

ROOT=${CLAUDE_PROJECT_DIR:-$(dirname "$0")/../..}
command -v scalafmt >/dev/null 2>&1 || warn "scalafmt is not installed, so $FILE was not formatted; sbt check enforces formatting"
[ -f "$ROOT/.scalafmt.conf" ] || warn ".scalafmt.conf does not exist yet, so $FILE was not formatted"
scalafmt --non-interactive --config "$ROOT/.scalafmt.conf" "$FILE" >/dev/null 2>&1 ||
  warn "scalafmt failed on $FILE; fix the syntax, then run sbt fmt"
exit 0
