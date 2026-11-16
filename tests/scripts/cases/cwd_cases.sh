# shellcheck shell=bash
# N-6 cases (WO-P13-T1R4, review P13-CR3): sbt runs against THIS clone whatever the caller's
# working directory is. Owner: test-engineer. Code under test: sc_in_root in
# scripts/lib/common.sh, scripts/check.sh and scripts/package.sh (owner infra-engineer).
#
# The stub sbt writes `CWD <pwd -P>` per call to cwd.log (tests/scripts/lib/stubs/sbt). A decoy is
# a separate, committed git checkout outside every repository with its own build.sbt, .jvmopts and
# project/build.properties: the files a real sbt reads from its working directory. Before N-6 a
# run from the decoy built the decoy (the reviewer's false-green scenario).
# CWD-04..07 call sc_in_root itself through common_probe.sh on a per-case sandbox root, and
# change that root on disk after sc_init, so the helper's own fail-closed checks run.
# The full-mode check.sh case (constitution gate with a foreign CLAUDE_PROJECT_DIR, shellcheck
# working directory through a stub shellcheck) is CHK-12 in check_cases.sh: full mode is slow and
# runs in parallel with the other full-mode runs.

cwd_decoy() { # cwd_decoy <dir>: builds a committed decoy checkout at <dir>; sets DECOY
  DECOY=$1
  mkdir -p -- "$DECOY/project" || return 1
  printf '// decoy build: a real sbt started here would build THIS tree\nlazy val decoy = project.in(file("."))\n' >"$DECOY/build.sbt"
  printf -- '-Dscholarchain.decoy=true\n' >"$DECOY/.jvmopts"
  printf 'sbt.version=1.0.0\n' >"$DECOY/project/build.properties"
  "${H_GIT[@]}" -c init.defaultBranch=main init -q -- "$DECOY" &&
    "${H_GIT[@]}" -C "$DECOY" add -A && "${H_GIT[@]}" -C "$DECOY" commit -q -m "decoy checkout (WO-P13-T1R4)"
}
cwd_decoy_ok() { # the decoy is its own work tree with the sbt input files, and is not the clone
  [ "$("${H_GIT[@]}" -C "$1" rev-parse --show-toplevel 2>/dev/null)" = "$1" ] &&
    [ -f "$1/build.sbt" ] && [ -f "$1/.jvmopts" ] && [ "$(cd "$1" && pwd -P)" != "$2" ]
}
cwd_decoy_untouched() { # nothing was written into the decoy (no target/, no marker, no change)
  [ -z "$("${H_GIT[@]}" -C "$1" status --porcelain=v1 --untracked-files=all --ignored)" ]
}
sbt_cwds() { # sbt_cwds <n> <dir>: exactly n sbt calls, every one with physical working directory <dir>
  local f=$CASE/stub/cwd.log
  [ -f "$f" ] && [ "$(grep -c '^CWD ' "$f")" -eq "$1" ] && [ "$(grep -c -x -F "CWD $2" "$f")" -eq "$1" ]
}
log_cwd() { grep -q -x -F "# cwd: $2" "$1" 2>/dev/null; } # log_cwd <log> <dir>
cwd_sandbox() { # cwd_sandbox: $CASE/root with scripts/lib from the clone and the test-clone marker; sets SBX
  SBX=$CASE/root
  mkdir -p -- "$SBX/scripts/lib" "$SBX/.git" || return 1
  cp -a -- "$CLONE/scripts/lib/." "$SBX/scripts/lib/" || return 1
  : >"$SBX/.git/sc-p13-test-clone"
}
cwd_in_root() { h_run "$CASE" bash "$H_LIB/common_probe.sh" "$SBX" in-root "$1" "$CASE/ran-in"; }

cwd_cases() {
  local S=$CLONE/scripts/check.sh P=$CLONE/scripts/package.sh l
  printf -- '--- N-6 working-directory cases (sc_in_root, check.sh, package.sh)\n'

  h_case CWD-01 "check.sh --subset sbt started from a decoy checkout (own build.sbt, .jvmopts): the one sbt call runs in the clone root, sbt-check.log records # cwd: <clone root>, SUBSET_PASS, decoy untouched"
  h_expect "decoy checkout built" cwd_decoy "$CASE/decoy"
  h_expect "precondition: the decoy is a separate work tree with build.sbt and .jvmopts" cwd_decoy_ok "$CASE/decoy" "$CLONE"
  h_env SBT_MODE check-pass
  h_env SBT_JDK "$H_JDK"
  h_run "$CASE/decoy" bash "$S" --subset sbt --evidence-dir "$EV"
  h_expect "exit 0" rc_is 0
  h_expect "VERDICT=SUBSET_PASS scope=sbt-check" out_has '^VERDICT=SUBSET_PASS scope=sbt-check$'
  h_expect "exactly one sbt call, working directory = clone root" sbt_cwds 1 "$CLONE"
  h_expect "sbt-check.log records # cwd: <clone root>" log_cwd "$EV/sbt-check.log" "$CLONE"
  h_expect "no unexpected stub call" calls_lack UNEXPECTED
  h_expect "the decoy checkout is untouched" cwd_decoy_untouched "$CASE/decoy"
  h_end

  h_case CWD-02 "package.sh started from a decoy checkout, services with one main class (four sbt calls): every sbt call runs in the clone root, each of the four logs records # cwd:, manifest commit = clone HEAD, dirty=false, decoy untouched"
  h_expect "decoy checkout built" cwd_decoy "$CASE/decoy"
  h_expect "precondition: the decoy is a separate work tree with build.sbt and .jvmopts" cwd_decoy_ok "$CASE/decoy" "$CLONE"
  pkg_stub normal scholarchain.services.query.QueryApiMain
  h_run "$CASE/decoy" bash "$P" --evidence-dir "$EV"
  h_expect "exit 0" rc_is 0
  h_expect "four sbt calls, each with working directory = clone root" sbt_cwds 4 "$CLONE"
  for l in packageJobs.log sbt-query.log dockerLocal.log docker-alias.log; do
    h_expect "$l records # cwd: <clone root>" log_cwd "$EV/$l" "$CLONE"
  done
  h_expect "manifest sourceCommit is the clone's HEAD" json_is "$EV/package-manifest.json" sourceCommit "\"$CLONE_HEAD\""
  h_expect "manifest dirty=false" json_is "$EV/package-manifest.json" dirty false
  h_expect "no unexpected stub call" calls_lack UNEXPECTED
  h_expect "the decoy checkout is untouched" cwd_decoy_untouched "$CASE/decoy"
  h_end
  pkg_cleanup

  h_case CWD-03 "check.sh --subset sbt started from a subdirectory of the clone (modules/core): the sbt call runs in the clone root, not the subdirectory"
  h_env SBT_MODE check-pass
  h_env SBT_JDK "$H_JDK"
  h_run "$CLONE/modules/core" bash "$S" --subset sbt --evidence-dir "$EV"
  h_expect "exit 0" rc_is 0
  h_expect "exactly one sbt call, working directory = clone root" sbt_cwds 1 "$CLONE"
  h_expect "sbt-check.log records # cwd: <clone root>" log_cwd "$EV/sbt-check.log" "$CLONE"
  h_end

  h_case CWD-04 "sc_in_root control: the command runs with pwd -P = SC_ROOT, its own exit status (7) is returned, and the caller's working directory is unchanged"
  h_expect "sandbox root built" cwd_sandbox
  cwd_in_root none
  h_expect "rc=7 (the command's status)" out_has '^rc=7$'
  h_expect "the command ran in SC_ROOT" test "$(cat "$CASE/ran-in" 2>/dev/null)" = "$SBX"
  h_expect "caller's working directory unchanged" grep -q -x -F "caller-cwd=$CASE" "$CASE/out"
  h_end

  h_case CWD-05 "sc_in_root fails closed when SC_ROOT was moved away after sc_init: rc=1, the command never runs, cannot-change-directory message"
  h_expect "sandbox root built" cwd_sandbox
  cwd_in_root remove
  h_expect "precondition: SC_ROOT no longer exists" is_absent "$SBX"
  h_expect "rc=1" out_has '^rc=1$'
  h_expect "the command never ran" is_absent "$CASE/ran-in"
  h_expect "cannot change directory message" out_has 'probe: cannot change directory to '
  h_end

  h_case CWD-06 "sc_in_root fails closed when SC_ROOT is not searchable (mode 000): rc=1, the command never runs"
  h_expect "sandbox root built" cwd_sandbox
  h_expect "precondition: not running as uid 0 (mode 000 would not stop root)" test "$(id -u)" != 0
  cwd_in_root unsearchable
  chmod 700 -- "$SBX"
  h_expect "rc=1" out_has '^rc=1$'
  h_expect "the command never ran" is_absent "$CASE/ran-in"
  h_expect "cannot change directory message" out_has 'probe: cannot change directory to '
  h_end

  h_case CWD-07 "sc_in_root fails closed when SC_ROOT was replaced by a symbolic link to the moved tree (cd succeeds, pwd -P differs): rc=1, the command never runs"
  h_expect "sandbox root built" cwd_sandbox
  cwd_in_root symlink
  h_expect "precondition: SC_ROOT is now a symbolic link that cd can follow" eval '[ -L "$SBX" ] && (cd "$SBX")'
  h_expect "rc=1" out_has '^rc=1$'
  h_expect "the command never ran" is_absent "$CASE/ran-in"
  h_expect "working-directory mismatch message" out_has 'probe: the working directory is not '
  h_end
}
