# shellcheck shell=bash
# tests/scripts/lib/harness.sh: sandbox, stub and assertion helpers for tests/scripts/run.sh.
# Owner: test-engineer (WO-P13-T1). Sourced, never executed.
#
# Sandbox per case (work order WO-P13-T1 item 2):
# - every case gets its own directory under a mktemp work dir OUTSIDE the repository;
# - commands run under `env -i` with PATH=<case stub dir>:/usr/bin:/bin, HOME and TMPDIR inside the
#   case directory, and SCHOLARCHAIN_JAVA_HOME pointing at a fake JDK directory (never executed;
#   it only satisfies the scripts' `-x $JAVA/bin/java` test). No AWS_*, TF_*, GITHUB_* variable is
#   passed. The stub dir always shadows terraform, aws, docker and sbt, so a real tool is never
#   reached even when it is installed in /usr/bin; every stub logs its argv to calls.log and fails
#   with exit 97 on any argument shape it does not expect;
# - tree-state cases use a disposable `git clone --no-hardlinks` of this repository with the
#   scripts/** candidate files copied in and committed inside the clone;
# - nothing contacts the network beyond 127.0.0.1.

h_init() {
  H_LIB=$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd -P)
  H_ROOT=$(cd "$H_LIB/../../.." && pwd -P)
  local base=${TMPDIR:-/tmp}
  case "$(cd "$base" 2>/dev/null && pwd -P)/" in "$H_ROOT"/*) base=/tmp ;; esac
  H_WORK=$(mktemp -d "$base/sc-p13-tests.XXXXXXXX")
  H_WORK=$(cd "$H_WORK" && pwd -P)
  case "$H_WORK/" in
    "$H_ROOT"/*)
      echo "harness: the work dir $H_WORK is inside the repository; refusing" >&2
      exit 2
      ;;
  esac
  mkdir -p "$H_WORK/cases" "$H_WORK/fakejdk/bin" "$H_WORK/home"
  printf '#!/bin/sh\necho "fake JDK for tests: never executed" >&2\nexit 99\n' >"$H_WORK/fakejdk/bin/java"
  chmod 700 "$H_WORK/fakejdk/bin/java"
  H_JDK=$H_WORK/fakejdk
  H_RESULTS=$H_WORK/results.txt
  : >"$H_RESULTS"
  H_FIX=$H_ROOT/tests/scripts/fixtures/smoke-data-p10-fixture.json
  H_GIT=(env -i PATH=/usr/bin:/bin HOME="$H_WORK/home" GIT_CONFIG_NOSYSTEM=1 GIT_CONFIG_GLOBAL=/dev/null
    git -c user.name=sc-test -c user.email=sc-test@invalid -c commit.gpgsign=false -c core.hooksPath=/dev/null)
}

# ------------------------------------------------------------------ disposable clone

h_clone() { # h_clone <dir>: HEAD of this repository plus the scripts/** candidates, committed; sets CLONE
  CLONE=$1
  "${H_GIT[@]}" clone -q --no-hardlinks -- "$H_ROOT" "$CLONE" || return 1
  : >"$CLONE/.git/sc-p13-test-clone"
  # A committed tests/scripts would make check.sh's script-tests gate call this suite inside the
  # clone (recursion). The clone never carries it.
  if [ -d "$CLONE/tests/scripts" ]; then "${H_GIT[@]}" -C "$CLONE" rm -r -q -- tests/scripts || return 1; fi
  cp -a -- "$H_ROOT/scripts/." "$CLONE/scripts/" || return 1
  "${H_GIT[@]}" -C "$CLONE" add -A -- scripts tests || return 1
  if ! "${H_GIT[@]}" -C "$CLONE" diff --cached --quiet; then
    "${H_GIT[@]}" -C "$CLONE" commit -q -m "test-only: scripts/** candidates (disposable clone, WO-P13-T1)" || return 1
  fi
  [ -z "$("${H_GIT[@]}" -C "$CLONE" status --porcelain=v1 --untracked-files=all)" ] || return 1
  CLONE_HEAD=$("${H_GIT[@]}" -C "$CLONE" rev-parse --verify HEAD)
}

h_clone_commit() { # h_clone_commit <message> <path...>: commits paths inside the disposable clone
  local msg=$1
  shift
  "${H_GIT[@]}" -C "$CLONE" add -A -- "$@" && "${H_GIT[@]}" -C "$CLONE" commit -q -m "$msg" &&
    CLONE_HEAD=$("${H_GIT[@]}" -C "$CLONE" rev-parse --verify HEAD)
}

h_clone_clean() { [ -z "$("${H_GIT[@]}" -C "$CLONE" status --porcelain=v1 --untracked-files=all)" ]; }

# ------------------------------------------------------------------ cases

h_case() { # h_case <id> <description>: a fresh sandbox; stubs installed in "none" mode
  H_ID=$1 H_DESC=$2 H_ERRS=() RC=
  CASE=$H_WORK/cases/$1
  mkdir -p "$CASE/home" "$CASE/tmp" "$CASE/stub" "$CASE/ev"
  printf '%s\n' "$2" >"$CASE/desc"
  local t
  for t in sbt terraform aws docker; do
    cp -- "$H_LIB/stubs/$t" "$CASE/stub/$t"
    chmod 700 "$CASE/stub/$t"
  done
  : >"$CASE/stub/stub.env"
  EV=$CASE/ev/run
}

h_env() { printf '%s=%q\n' "$1" "$2" >>"$CASE/stub/stub.env"; } # h_env <NAME> <value>: stub behaviour

h_cmdline() { # records the reproduction command for the current case
  local a
  {
    printf 'cd %q && env -i PATH=%q HOME=%q TMPDIR=%q SCHOLARCHAIN_JAVA_HOME=%q' "$1" "$CASE/stub:/usr/bin:/bin" "$CASE/home" "$CASE/tmp" "$H_JDK"
    for a in "${@:2}"; do printf ' %q' "$a"; done
    printf '\n'
  } >"$CASE/cmd"
}

h_run() { # h_run <cwd> <command...>: runs in the sandbox; output in $CASE/out, status in RC
  h_cmdline "$@"
  RC=0
  (cd "$1" && exec timeout -k 10 900 env -i PATH="$CASE/stub:/usr/bin:/bin" HOME="$CASE/home" TMPDIR="$CASE/tmp" \
    SCHOLARCHAIN_JAVA_HOME="$H_JDK" "${@:2}") >"$CASE/out" 2>&1 </dev/null || RC=$?
  printf '%s\n' "$RC" >"$CASE/rc"
}

h_spawn() { # h_spawn <cwd> <command...>: like h_run, in the background; collect with h_resume
  h_cmdline "$@"
  (
    rc=0
    (cd "$1" && exec timeout -k 10 1200 env -i PATH="$CASE/stub:/usr/bin:/bin" HOME="$CASE/home" TMPDIR="$CASE/tmp" \
      SCHOLARCHAIN_JAVA_HOME="$H_JDK" "${@:2}") >"$CASE/out" 2>&1 </dev/null || rc=$?
    printf '%s\n' "$rc" >"$CASE/rc"
  ) &
  H_PIDS+=($!)
}

h_resume() { # h_resume <id>: re-enters a spawned case after `wait`
  H_ID=$1 H_ERRS=()
  CASE=$H_WORK/cases/$1
  H_DESC=$(cat "$CASE/desc")
  EV=$CASE/ev/run
  RC=$(cat "$CASE/rc" 2>/dev/null || echo 255)
}

h_expect() { # h_expect <label> <command...>: records <label> as failed unless the command succeeds
  local label=$1
  shift
  "$@" >/dev/null 2>&1 || H_ERRS+=("$label")
}

h_end() {
  local line
  if [ "${#H_ERRS[@]}" -eq 0 ]; then line="PASS $H_ID $H_DESC"; else line="FAIL $H_ID $H_DESC"; fi
  printf '%s\n' "$line"
  printf '%s\n' "$line" >>"$H_RESULTS"
  if [ "${#H_ERRS[@]}" -gt 0 ]; then
    local e
    for e in "${H_ERRS[@]}"; do printf '  failed: %s\n' "$e"; done
    printf '  exit=%s output=%s\n' "$RC" "$CASE/out"
    [ -f "$CASE/cmd" ] && printf '  repro: %s' "$(cat "$CASE/cmd")" && printf '\n'
    printf '  last output lines:\n'
    tail -n 8 "$CASE/out" 2>/dev/null | sed 's/^/  | /'
  fi
}

# ------------------------------------------------------------------ assertions

rc_is() { [ "$RC" = "$1" ]; }
out_has() { grep -E -q -- "$1" "$CASE/out"; }
out_lacks() { ! grep -E -q -- "$1" "$CASE/out"; }
f_has() { [ -f "$1" ] && grep -E -q -- "$2" "$1"; }
f_lacks() { [ ! -f "$1" ] || ! grep -E -q -- "$2" "$1"; }
calls_empty() { [ ! -s "$CASE/stub/calls.log" ]; }
calls_has() { [ -f "$CASE/stub/calls.log" ] && grep -E -q -- "$1" "$CASE/stub/calls.log"; }
calls_lack() { [ ! -f "$CASE/stub/calls.log" ] || ! grep -E -q -- "$1" "$CASE/stub/calls.log"; }
calls_count() { # calls_count <regex> <n>
  local n=0
  [ -f "$CASE/stub/calls.log" ] && n=$(grep -E -c -- "$1" "$CASE/stub/calls.log")
  [ "$n" -eq "$2" ]
}
tree_lacks() { [ ! -e "$1" ] || ! grep -r -E -q -- "$2" "$1"; }      # tree_lacks <dir> <regex>
tree_lacks_fixed() { [ ! -e "$1" ] || ! grep -r -F -q -- "$2" "$1"; } # tree_lacks_fixed <dir> <text>
no_file_named() { [ -z "$(find "$1" -name "$2" -print 2>/dev/null)" ]; }
is_absent() { [ ! -e "$1" ]; }
jget() { python3 -I -B "$H_LIB/jget.py" "$@"; }                       # jget <file> <dotted.path>
json_is() { [ "$(jget "$1" "$2")" = "$3" ]; }                        # json_is <file> <path> <json text>
sha_of() { sha256sum -- "$1" | cut -d' ' -f1; }
same_sha() { [ "$(sha_of "$1")" = "$2" ]; }
