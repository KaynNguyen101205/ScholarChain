# shellcheck shell=bash
# check.sh cases (WO-P13-T1 item 3). Sourced by tests/scripts/run.sh after h_init and h_clone.
# The four runs that execute the static gates (constitution and guard fixtures, about 2.5 minutes
# each) run in parallel in the disposable clone; the rest run in sequence.

# CHK_CLONE is a second disposable clone used only by these cases, so the slow runs can overlap
# the other groups without seeing their tree changes.

check_spawn() {
  local S=$CHK_CLONE/scripts/check.sh CLONE=$CHK_CLONE
  H_PIDS=()

  h_case CHK-01 "check.sh full mode, stub sbt passing: INCOMPLETE exit 3 while shellcheck, secret-scan, terraform and script-tests are PENDING; FULL_PASS never printed"
  h_env SBT_MODE check-pass
  h_env SBT_JDK "$H_JDK"
  h_spawn "$CLONE" bash "$S" --evidence-dir "$EV"

  h_case CHK-02 "check.sh full mode, stub sbt failing behind a success-looking last line: FAIL exit 1 (sbt's own exit status through the tee)"
  h_env SBT_MODE check-fail
  h_env SBT_JDK "$H_JDK"
  h_spawn "$CLONE" bash "$S" --evidence-dir "$EV"

  h_case CHK-03 "check.sh --subset static: SUBSET_PASS with its scope and EXCLUDED list, exit 0, never FULL_PASS, no sbt call"
  h_spawn "$CLONE" bash "$S" --subset static --evidence-dir "$EV"

  h_case CHK-04 "check.sh --subset static-tests: script-tests PENDING (no tests/scripts/run.sh in the clone) gives INCOMPLETE exit 3, not SUBSET_PASS"
  h_spawn "$CLONE" bash "$S" --subset=static-tests --evidence-dir "$EV"

  # WO-P13-T1R4 (N-6): full mode from a decoy checkout (cwd_decoy, cwd_cases.sh) with a foreign
  # CLAUDE_PROJECT_DIR (an empty directory, on which the validator itself fails) and a stub
  # shellcheck. Preconditions are recorded to files here and asserted in check_collect.
  h_case CHK-12 "check.sh full mode started from a decoy checkout with a foreign CLAUDE_PROJECT_DIR and a stub shellcheck: constitution validates the clone (PASS), shellcheck and sbt run in the clone root with # cwd: logged, INCOMPLETE exit 3 with FAILED=none"
  local rc=0
  cwd_decoy "$CASE/decoy" >"$CASE/pre-decoy.out" 2>&1 || rc=$?
  printf '%s\n' "$rc" >"$CASE/pre-decoy.rc"
  mkdir -p "$CASE/foreign-project"
  rc=0
  env -i PATH=/usr/bin:/bin HOME="$CASE/home" CLAUDE_PROJECT_DIR="$CASE/foreign-project" \
    bash "$CLONE/.claude/hooks/validate-agent-files.sh" >"$CASE/pre-validator.out" 2>&1 </dev/null || rc=$?
  printf '%s\n' "$rc" >"$CASE/pre-validator.rc"
  cp -- "$H_LIB/stubs/shellcheck" "$CASE/stub/shellcheck"
  chmod 700 "$CASE/stub/shellcheck"
  h_env SBT_MODE check-pass
  h_env SBT_JDK "$H_JDK"
  h_spawn "$CASE/decoy" env CLAUDE_PROJECT_DIR="$CASE/foreign-project" bash "$S" --evidence-dir "$EV"
}

check_fast() {
  local S=$CHK_CLONE/scripts/check.sh CLONE=$CHK_CLONE

  h_case CHK-05 "check.sh --subset sbt, stub sbt passing: SUBSET_PASS scope=sbt-check exit 0, exactly one sbt call with -java-home -batch -no-colors check"
  h_env SBT_MODE check-pass
  h_env SBT_JDK "$H_JDK"
  h_run "$CLONE" bash "$S" --subset sbt --evidence-dir "$EV"
  h_expect "exit 0" rc_is 0
  h_expect "VERDICT=SUBSET_PASS scope=sbt-check printed" out_has '^VERDICT=SUBSET_PASS scope=sbt-check$'
  h_expect "FULL_PASS never printed" out_lacks 'FULL_PASS'
  h_expect "one sbt call" calls_count '^sbt ' 1
  h_expect "no unexpected stub call" calls_lack UNEXPECTED
  h_expect "gate-results records sbt-check PASS" f_has "$EV/gate-results.txt" '^GATE=sbt-check STATUS=PASS'
  h_expect "evidence label LOCAL_FIXTURE" f_has "$EV/EVIDENCE.txt" '^# evidence-label: LOCAL_FIXTURE$'
  h_end

  h_case CHK-06 "check.sh --subset sbt, stub sbt failing: FAIL exit 1 although the teed log ends with [success]"
  h_env SBT_MODE check-fail
  h_env SBT_JDK "$H_JDK"
  h_run "$CLONE" bash "$S" --subset sbt --evidence-dir "$EV"
  h_expect "exit 1" rc_is 1
  h_expect "VERDICT=FAIL" out_has '^VERDICT=FAIL$'
  h_expect "sbt-check FAIL exit=1 recorded" f_has "$EV/gate-results.txt" '^GATE=sbt-check STATUS=FAIL DETAIL=exit=1$'
  h_expect "the teed sbt log holds the [success] line (so the verdict did not come from text)" f_has "$EV/sbt-check.log" '^\[success\]'
  h_expect "no SUBSET_PASS" out_lacks 'SUBSET_PASS'
  h_end

  h_case CHK-07 "check.sh --subset bogus: usage error exit 2, no run directory, no tool call"
  h_run "$CLONE" bash "$S" --subset bogus --evidence-dir "$EV"
  h_expect "exit 2" rc_is 2
  h_expect "no run directory" is_absent "$EV"
  h_expect "no stub call" calls_empty
  h_end

  h_case CHK-08 "check.sh --yes: approval flag refused exit 4 before anything runs"
  h_run "$CLONE" bash "$S" --yes --evidence-dir "$EV"
  h_expect "exit 4" rc_is 4
  h_expect "approval-flag-refused marker" out_has 'approval-flag-refused'
  h_expect "no run directory" is_absent "$EV"
  h_expect "no stub call" calls_empty
  h_end

  h_case CHK-09 "check.sh --sbt-timeout-seconds 5: out of range, usage error exit 2"
  h_run "$CLONE" bash "$S" --subset sbt --sbt-timeout-seconds 5 --evidence-dir "$EV"
  h_expect "exit 2" rc_is 2
  h_expect "no stub call" calls_empty
  h_end

  h_case CHK-10 "check.sh: an evidence directory inside tracked source is refused (exit 4), nothing written there"
  h_env SBT_MODE check-pass
  h_env SBT_JDK "$H_JDK"
  h_run "$CLONE" bash "$S" --subset sbt --evidence-dir "$CLONE/modules/check-evidence-$$"
  h_expect "exit 4" rc_is 4
  h_expect "EVIDENCE_IN_TRACKED_SOURCE" out_has 'REASON=EVIDENCE_IN_TRACKED_SOURCE'
  h_expect "directory not created" is_absent "$CLONE/modules/check-evidence-$$"
  h_expect "no sbt call" calls_empty
  h_end

  h_case CHK-11 "check.sh: an existing evidence directory is never reused (exit 4)"
  mkdir -p "$EV"
  printf 'pre-existing\n' >"$EV/canary.txt"
  h_run "$CLONE" bash "$S" --subset sbt --evidence-dir "$EV"
  h_expect "exit 4" rc_is 4
  h_expect "RUN_DIR_EXISTS" out_has 'REASON=RUN_DIR_EXISTS'
  h_expect "canary is the only file" test "$(ls -A "$EV")" = canary.txt
  h_end

}

check_collect() {
  local pid
  for pid in "${H_PIDS[@]}"; do wait "$pid" || true; done

  h_resume CHK-01
  h_expect "exit 3" rc_is 3
  h_expect "VERDICT=INCOMPLETE" out_has '^VERDICT=INCOMPLETE$'
  h_expect "FAILED=none" out_has '^FAILED=none$'
  h_expect "PENDING lists shellcheck" out_has '^PENDING=.*shellcheck'
  h_expect "PENDING lists secret-scan" out_has '^PENDING=.*secret-scan'
  h_expect "PENDING lists terraform" out_has '^PENDING=.*terraform'
  h_expect "PENDING lists script-tests" out_has '^PENDING=.*script-tests'
  h_expect "sbt-check passed" f_has "$EV/gate-results.txt" '^GATE=sbt-check STATUS=PASS'
  h_expect "FULL_PASS never printed" out_lacks 'FULL_PASS'
  h_expect "FULL_PASS in no evidence file" tree_lacks "$EV" 'FULL_PASS'
  h_expect "finish marker PENDING exit=3" out_has '::step:: check finish PENDING exit=3'
  h_expect "terraform never called (no configuration)" calls_lack '^terraform'
  h_expect "no unexpected stub call" calls_lack UNEXPECTED
  h_end

  h_resume CHK-02
  h_expect "exit 1" rc_is 1
  h_expect "VERDICT=FAIL" out_has '^VERDICT=FAIL$'
  h_expect "FAILED=sbt-check" out_has '^FAILED=sbt-check$'
  h_expect "sbt-check FAIL exit=1 recorded" f_has "$EV/gate-results.txt" '^GATE=sbt-check STATUS=FAIL DETAIL=exit=1$'
  h_expect "teed log ends with the [success] line" f_has "$EV/sbt-check.log" '^\[success\]'
  h_expect "FULL_PASS never printed" out_lacks 'FULL_PASS'
  h_end

  h_resume CHK-03
  h_expect "exit 0" rc_is 0
  h_expect "SUBSET_PASS scope line" out_has '^VERDICT=SUBSET_PASS scope=constitution,guard-fixtures,settings-json,shell-syntax,python-compile$'
  h_expect "EXCLUDED line" out_has '^EXCLUDED=shellcheck,secret-scan,terraform,script-tests,sbt-check$'
  h_expect "FULL_PASS never printed" out_lacks 'FULL_PASS'
  h_expect "no sbt call" calls_lack '^sbt'
  h_end

  h_resume CHK-04
  h_expect "exit 3" rc_is 3
  h_expect "VERDICT=INCOMPLETE" out_has '^VERDICT=INCOMPLETE$'
  h_expect "PENDING=script-tests" out_has '^PENDING=script-tests$'
  h_expect "no SUBSET_PASS" out_lacks 'SUBSET_PASS'
  h_expect "FULL_PASS never printed" out_lacks 'FULL_PASS'
  h_end

  h_resume CHK-12
  local C=$H_WORK/clone-check
  h_expect "precondition: decoy checkout built" test "$(cat "$CASE/pre-decoy.rc")" = 0
  h_expect "precondition: the decoy is a separate work tree with build.sbt and .jvmopts" cwd_decoy_ok "$CASE/decoy" "$C"
  h_expect "precondition: the validator run with the foreign CLAUDE_PROJECT_DIR fails (so a PASS means the clone was validated)" test "$(cat "$CASE/pre-validator.rc")" != 0
  h_expect "exit 3" rc_is 3
  h_expect "VERDICT=INCOMPLETE" out_has '^VERDICT=INCOMPLETE$'
  h_expect "FAILED=none" out_has '^FAILED=none$'
  h_expect "constitution PASS" f_has "$EV/gate-results.txt" '^GATE=constitution STATUS=PASS'
  h_expect "constitution.log holds the validator's clean summary" f_has "$EV/constitution.log" '^validate-agent-files: [0-9]+ agents, 0 finding'
  h_expect "shellcheck PASS through the stub" f_has "$EV/gate-results.txt" '^GATE=shellcheck STATUS=PASS'
  h_expect "shellcheck not PENDING" out_lacks '^PENDING=.*shellcheck'
  h_expect "the stub shellcheck ran once, in the clone root" eval '[ "$(grep -c "^SHELLCHECK-CWD " "$CASE/stub/cwd.log")" = 1 ] && grep -q -x -F "SHELLCHECK-CWD $C" "$CASE/stub/cwd.log"'
  h_expect "shellcheck.log records # cwd: <clone root>" log_cwd "$EV/shellcheck.log" "$C"
  h_expect "sbt-check PASS" f_has "$EV/gate-results.txt" '^GATE=sbt-check STATUS=PASS'
  h_expect "exactly one sbt call, in the clone root" sbt_cwds 1 "$C"
  h_expect "sbt-check.log records # cwd: <clone root>" log_cwd "$EV/sbt-check.log" "$C"
  h_expect "no unexpected stub call" calls_lack UNEXPECTED
  h_expect "FULL_PASS never printed" out_lacks 'FULL_PASS'
  h_expect "the decoy checkout is untouched" cwd_decoy_untouched "$CASE/decoy"
  h_end
}
