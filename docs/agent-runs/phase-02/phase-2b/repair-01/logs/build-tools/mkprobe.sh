#!/usr/bin/env bash
# Usage: mkprobe.sh <pre|final> <probe-name>
# Copies source into project/target/repair-01/probes/<probe-name>. Never touches the active build.
# pre   = the read-only pre-repair archive
# final = the active working tree, without any target directory
set -euo pipefail
ROOT=/home/namkhanh/ScholarChain
DEST=$ROOT/project/target/repair-01/probes/$2
[ ! -e "$DEST" ] || { echo "probe exists, pick a fresh name: $DEST" >&2; exit 1; }
mkdir -p "$DEST"
case "$1" in
  pre)
    SRC=$ROOT/docs/agent-runs/phase-02/phase-2b/repair-01/pre-repair-source
    tar -C "$SRC" -cf - . | tar -C "$DEST" -xf -
    chmod -R u+w "$DEST"
    ;;
  final)
    tar -C "$ROOT" --exclude=target --exclude=project/project \
      -cf - build.sbt .scalafmt.conf .gitignore project modules tests/contracts | tar -C "$DEST" -xf -
    ;;
  *) echo "first argument must be pre or final" >&2; exit 2 ;;
esac
# A probe-only command that labels each case in the log.
cat >"$DEST/probe-commands.sbt" <<'EOF'
ThisBuild / resolvers += "synth" at "file:///home/namkhanh/ScholarChain/project/target/repair-01/synth-repo"
commands += Command.args("case", "<id>") { (state, args) =>
  println("=== CASE " + args.mkString(" "))
  state
}
EOF
echo "$DEST"
