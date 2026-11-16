# shellcheck shell=bash
# tests/scripts/lib/common_probe.sh: calls single functions of a disposable clone's
# scripts/lib/common.sh (WO-P13-T1R3). Owner: test-engineer. Code under test: scripts/** (owner
# infra-engineer). Run as: bash common_probe.sh <clone root> <probe> [args...], always inside the
# harness sandbox (env -i, case-local HOME and TMPDIR) and always against a disposable clone.
#
# Probes:
#   dirty                         sc_init, then sc_git_dirty; prints its true/false verdict
#   new-file-timeout SECS DEST    `{ printf partial; sleep SLOW; } | sc__new_file SECS DEST`;
#                                 prints rc=<status of sc__new_file>
#   copy-new SRC DEST [--keep-times]
#                                 sc_copy_new; prints rc=<status>
#   copy-new-helper-fails RC SRC DEST
#                                 sc_copy_new with sc__new_file replaced by a stand-in that plants
#                                 a FOREIGN file at DEST (another writer winning the race between
#                                 sc_copy_new's existence check and the helper's O_EXCL open) and
#                                 then returns RC; prints rc=<status>. The stand-in only fixes the
#                                 helper's exit status; sc_copy_new's own logic is what runs.
#   retry-read-to OUT SECS CMD... sc_retry_read_to OUT git-status 1 0 SECS CMD...; prints rc=<status>
#   in-root ACTION OUT            WO-P13-T1R4 (N-6): after sc_init, changes the root on disk by
#                                 ACTION, then runs `sc_in_root sh -c 'pwd -P >OUT; exit 7'`;
#                                 prints rc=<status> and caller-cwd=<pwd -P afterwards>. ACTION:
#                                 none (control), remove (the root moved away), unsearchable
#                                 (mode 000), symlink (the root moved and a symbolic link to it
#                                 put in its place). The root must be a disposable sandbox.
set -Eeuo pipefail
CLONE_ROOT=$1
PROBE=$2
shift 2
case "$CLONE_ROOT" in /*) ;; *) echo "common_probe: clone root must be absolute" >&2; exit 2 ;; esac
[ -e "$CLONE_ROOT/.git/sc-p13-test-clone" ] || { echo "common_probe: $CLONE_ROOT is not a disposable test clone" >&2; exit 2; }
# shellcheck source=/dev/null
. "$CLONE_ROOT/scripts/lib/common.sh"
sc_init probe
trap - ERR
set +e

case "$PROBE" in
  dirty)
    set -e
    sc_git_dirty
    ;;
  new-file-timeout)
    secs=$1 dest=$2 slow=${3:-8}
    { printf 'partial bytes that must not survive\n'; exec sleep "$slow"; } | sc__new_file "$secs" "$dest"
    st=("${PIPESTATUS[@]}")
    printf 'rc=%s\n' "${st[1]}"
    ;;
  copy-new)
    sc_copy_new "$@"
    printf 'rc=%s\n' "$?"
    ;;
  copy-new-helper-fails)
    want=$1
    shift
    sc__new_file() { # stand-in: a foreign writer creates DEST first, then the helper "fails"
      local d=$2
      cat >/dev/null
      printf 'foreign bytes, not created by sc_copy_new\n' >"$d"
      return "$want"
    }
    sc_copy_new "$@"
    printf 'rc=%s\n' "$?"
    ;;
  retry-read-to)
    out=$1 secs=$2
    shift 2
    sc_retry_read_to "$out" git-status 1 0 "$secs" "$@"
    printf 'rc=%s\n' "$?"
    ;;
  in-root)
    action=$1 out=$2
    case "$action" in
      none) ;;
      remove) mv -- "$SC_ROOT" "$SC_ROOT.moved" ;;
      unsearchable) chmod 000 -- "$SC_ROOT" ;;
      symlink) mv -- "$SC_ROOT" "$SC_ROOT.moved" && ln -s -- "$SC_ROOT.moved" "$SC_ROOT" ;;
      *) echo "common_probe: unknown in-root action $action" >&2; exit 2 ;;
    esac
    # shellcheck disable=SC2016 # $1 is expanded by the inner sh
    sc_in_root sh -c 'pwd -P >"$1"; exit 7' sh "$out"
    printf 'rc=%s\n' "$?"
    printf 'caller-cwd=%s\n' "$(pwd -P)"
    ;;
  *)
    echo "common_probe: unknown probe $PROBE" >&2
    exit 2
    ;;
esac
