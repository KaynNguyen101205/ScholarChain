# shellcheck shell=bash
# Meta cases (WO-P13-T1): HD-1 self-check, candidate identity, operator group, fixture labels.

meta_cases() {
  h_case META-01 "HD-1 self-check: no test file except the data file BLOCKED-OPERATOR-CASES.md names an operator entry point"
  local hits
  hits=$(grep -r -l -E '(deploy|rollback|run-bounded-pipeline|cleanup)\.sh' "$H_ROOT/tests/scripts" 2>/dev/null |
    grep -v -F "$H_ROOT/tests/scripts/BLOCKED-OPERATOR-CASES.md" || true)
  h_expect "no test file references an operator script ($hits)" test -z "$hits"
  RC=0
  h_end

  h_case META-02 "the scripts/** files in both disposable clones are byte-identical to the candidates in this checkout"
  h_expect "work clone matches" diff -r -q "$H_ROOT/scripts" "$H_WORK/clone/scripts"
  h_expect "check clone matches" diff -r -q "$H_ROOT/scripts" "$H_WORK/clone-check/scripts"
  RC=0
  h_end

  h_case META-03 "run.sh --group operator runs nothing: prints the HD-1 notice and exits 3"
  h_run "$CASE" bash "$H_ROOT/tests/scripts/run.sh" --group operator
  h_expect "exit 3" rc_is 3
  h_expect "exact notice" test "$(cat "$CASE/out")" = "GUARD-BLOCKED by HD-1; see BLOCKED-OPERATOR-CASES.md"
  h_expect "no stub call" calls_empty
  h_end

  h_case META-04 "fixture files carry LOCAL_FIXTURE visibly (label and release)"
  h_expect "label LOCAL_FIXTURE" json_is "$H_FIX" label '"LOCAL_FIXTURE"'
  h_expect "release names LOCAL_FIXTURE" grep -q '"release": "LOCAL_FIXTURE:' "$H_FIX"
  h_expect "README states LOCAL_FIXTURE only" grep -q 'LOCAL_FIXTURE only' "$H_ROOT/tests/scripts/fixtures/README.md"
  RC=0
  h_end
}

meta_final() {
  h_case META-05 "no Python bytecode was written into scripts/ or tests/scripts/ by any run"
  h_expect "no __pycache__ under scripts/" no_file_named "$H_ROOT/scripts" '__pycache__'
  h_expect "no __pycache__ under tests/scripts/" no_file_named "$H_ROOT/tests/scripts" '__pycache__'
  h_expect "no __pycache__ in the clone's scripts/" no_file_named "$H_WORK/clone/scripts" '__pycache__'
  RC=0
  h_end
}
