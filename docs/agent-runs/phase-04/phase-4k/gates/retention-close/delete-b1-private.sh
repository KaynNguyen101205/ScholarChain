#!/bin/bash
# Order 20 item 1: the scoped deletion of exactly two private directories.
#
#   datasets/cache/orcid/orcid-works-anchor-2026-11-06-b1/
#   datasets/cache/orcid/orcid-works-anchor-2026-11-06-b1-d1-review/
#
# HUMAN-RUN ONLY, in a separate terminal. The project guard blocks recursive
# deletion by agents, so the orchestrator prepared this script and does not run
# its --apply mode.
#
#   --check  (default) every check, no change
#   --apply  the same checks; if all pass, delete the two directories, then
#            verify their absence
#
# Output: PASS/FAIL lines, the two target paths, counts, and one inner name,
# batch-record.json, which the manifest pin already names. It never prints any
# other name or any content from inside either target, and rm's own messages
# are discarded (exit codes and post-checks decide). The second target has a
# location and identity check only; it has no content pin.
#
# Each run writes a new log, deletion-<mode>-<n>.txt, beside this script and
# never overwrites an earlier one.
#
# Exit codes: 0 all PASS; 1 a check failed, nothing deleted; 2 usage or log
# problem; 3 a deletion or the post-check failed (state reported, no retry).
set -u
umask 077
REPO=/home/namkhanh/ScholarChain
PARENT=datasets/cache/orcid
T1=orcid-works-anchor-2026-11-06-b1
T2=orcid-works-anchor-2026-11-06-b1-d1-review
BATCH_RECORD_SHA=54eca6fc373b767245d848f54eb0b071460c86c419538672b84ea5595643520f
PHASE=docs/agent-runs/phase-04/phase-4k
LOGDIR="$REPO/$PHASE/gates/retention-close"

MODE=${1:---check}
case "$MODE" in --check|--apply) ;; *) echo "usage: $0 [--check|--apply]" >&2; exit 2 ;; esac
[ $# -le 1 ] || { echo "usage: $0 [--check|--apply]" >&2; exit 2; }

cd "$REPO" || { echo "FAIL cannot enter $REPO"; exit 1; }
[ -d "$LOGDIR" ] && [ -w "$LOGDIR" ] || { echo "FAIL log directory missing or not writable"; exit 2; }
N=1
while [ -e "$LOGDIR/deletion-${MODE#--}-$N.txt" ]; do N=$((N + 1)); done
LOG="$LOGDIR/deletion-${MODE#--}-$N.txt"
( set -C; : > "$LOG" ) 2>/dev/null || { echo "FAIL cannot create a new log $LOG"; exit 2; }

say() { printf '%s\n' "$*" | tee -a "$LOG"; }
FAILS=0
pass() { say "PASS $*"; }
fail() { say "FAIL $*"; FAILS=$((FAILS + 1)); }

say "mode $MODE, log $(basename "$LOG"), run on $(date -u +%F) (UTC date only)"

pgrep -f 'sbt-launch|xsbt.boot|sbt\.ForkMain|OrcidD1ReviewHarness' >/dev/null; rc=$?
if [ "$rc" -eq 1 ]; then pass "no sbt or D-1 harness process"
else fail "an sbt or D-1 harness process is running, or pgrep failed (rc $rc)"; fi

# The tracked evidence must still match its pins (the pre-deletion verification, re-run here).
if [ "$(git rev-parse HEAD)" = 27ec5676484d3271131636e5fd6297ff1f773872 ]; then pass "HEAD is 27ec5676"
else fail "HEAD is not 27ec5676484d3271131636e5fd6297ff1f773872"; fi
if (cd "$PHASE" && sha256sum --quiet -c gates/j02-d1-handoff.sha256 >/dev/null 2>&1); then
  pass "record 19 handoff pin, including the gates/d1-run D-1 receipt"
else fail "record 19 handoff pin or D-1 receipt does not match"; fi
if printf '%s\n' \
    "5613beff2dc6c2b265f86b87ac9cf1795f73f7bdfd20e084de674ce77074219a  datasets/samples/orcid-anchor/orcid-works-anchor-2026-11-06-b1.record-01.projection.json" \
    "eea61650ef65df8d3c5d3e57a5dae8ea86578784735051ae9eaad561816fc1d6  datasets/samples/orcid-anchor/orcid-works-anchor-2026-11-06-b1.projection.sidecar.json" \
    | sha256sum --quiet -c >/dev/null 2>&1; then
  pass "registered projection and sidecar match their pins"
else fail "registered projection or sidecar does not match its pin"; fi

# The parent must be the real repository path, not a link.
if [ "$(realpath -e "$PARENT" 2>/dev/null)" = "$REPO/$PARENT" ] && [ ! -L "$PARENT" ] && [ ! -L datasets/cache ] && [ ! -L datasets ]; then
  pass "$PARENT resolves to $REPO/$PARENT with no symlink on the path"
else fail "$PARENT does not resolve to $REPO/$PARENT, or a component is a symlink"; fi
if git check-ignore -q "$PARENT/$T1/" && git check-ignore -q "$PARENT/$T2/"; then pass "both targets are git-ignored"
else fail "a target is not git-ignored"; fi
if [ -z "$(git ls-files -- "$PARENT/$T1" "$PARENT/$T2")" ]; then pass "no tracked file under either target"
else fail "a tracked file is under a target"; fi
REPO_DEV=$(stat -c %d "$REPO")
ME=$(id -u)

check_target() { # $1 = directory name under $PARENT
  local p="$PARENT/$1" n
  if [ -L "$p" ]; then fail "$p is a symlink"; return; fi
  if [ ! -d "$p" ]; then fail "$p is not an existing directory"; return; fi
  if [ "$(realpath -e "$p")" = "$REPO/$p" ]; then pass "$p resolves to $REPO/$p"; else fail "$p resolves elsewhere"; fi
  if [ "$(stat -c %u "$p")" = "$ME" ]; then pass "$p is owned by uid $ME"; else fail "$p is not owned by uid $ME"; fi
  if [ "$(stat -c %d "$p")" = "$REPO_DEV" ]; then pass "$p is on the repository file system"; else fail "$p is on another file system"; fi
  if mountpoint -q "$p"; then fail "$p is a mount point"; else pass "$p is not a mount point"; fi
  n=$(awk '{print $5}' /proc/self/mountinfo | grep -c -F -e "$REPO/$p/")
  if [ "$n" -eq 0 ]; then pass "no mount below $p"; else fail "$n mount(s) below $p"; fi
  # Removability, counts only: entries not owned by this user, directories without u+w or u+x,
  # and entries on another device. find's own messages are discarded.
  n=$(find "$p" ! -user "$ME" 2>/dev/null | wc -l)
  if [ "$n" -eq 0 ]; then pass "every entry under $p is owned by uid $ME"; else fail "$n entries under $p are not owned by uid $ME"; fi
  n=$(find "$p" -type d \( ! -perm -u+w -o ! -perm -u+x \) 2>/dev/null | wc -l)
  if [ "$n" -eq 0 ]; then pass "every directory under $p is writable and searchable"; else fail "$n directories under $p are not writable or not searchable"; fi
  n=$(find "$p" -xdev 2>/dev/null | wc -l); m=$(find "$p" 2>/dev/null | wc -l)
  if [ "$n" -eq "$m" ]; then pass "all entries under $p are on one file system"; else fail "entries under $p cross a file-system boundary"; fi
}
check_target "$T1"
check_target "$T2"

# Identity of the batch directory: its batch record must carry the manifest pin.
if [ -f "$PARENT/$T1/batch-record.json" ] && [ ! -L "$PARENT/$T1/batch-record.json" ] \
   && [ "$(sha256sum < "$PARENT/$T1/batch-record.json" | cut -d' ' -f1)" = "$BATCH_RECORD_SHA" ]; then
  pass "$PARENT/$T1/batch-record.json matches the manifest pin 54eca6fc..."
else fail "$PARENT/$T1/batch-record.json is missing or does not match the manifest pin"; fi
if grep -qF "batch_record: {path: $PARENT/$T1/batch-record.json, sha256: $BATCH_RECORD_SHA}" datasets/dataset-manifest.yaml; then
  pass "the manifest entry pins the same batch-record hash"
else fail "the manifest does not pin this batch-record hash"; fi

BEFORE=$(find "$PARENT" -mindepth 1 -maxdepth 1 | wc -l)
say "direct entries in $PARENT before: $BEFORE"

if [ "$FAILS" -ne 0 ]; then say "RESULT FAIL ($FAILS checks), nothing deleted"; exit 1; fi
if [ "$MODE" = --check ]; then say "RESULT CHECK PASS, nothing deleted"; exit 0; fi

# --apply: exactly the two literal paths, nothing else. rm's messages are discarded.
rm -r -f --one-file-system -- "$REPO/$PARENT/$T1" 2>/dev/null; RC1=$?
rm -r -f --one-file-system -- "$REPO/$PARENT/$T2" 2>/dev/null; RC2=$?
say "rm exit codes: $RC1 $RC2"
POST=0
for t in "$T1" "$T2"; do
  if [ ! -e "$PARENT/$t" ] && [ ! -L "$PARENT/$t" ]; then pass "test ! -e $PARENT/$t: absent"
  else say "FAIL $PARENT/$t still exists"; POST=1; fi
done
if [ -d "$PARENT" ]; then pass "$PARENT itself kept (not in scope)"; else say "FAIL $PARENT itself is gone"; POST=1; fi
AFTER=$(find "$PARENT" -mindepth 1 -maxdepth 1 | wc -l)
say "direct entries in $PARENT after: $AFTER (expected $((BEFORE - 2)))"
[ "$AFTER" -eq $((BEFORE - 2)) ] || POST=1
if [ "$RC1" -eq 0 ] && [ "$RC2" -eq 0 ] && [ "$POST" -eq 0 ]; then say "RESULT APPLY PASS"; exit 0; fi
say "RESULT APPLY FAIL; state above, nothing retried"; exit 3
