# shellcheck shell=bash
# N-5 cases (WO-P13-T1R3): no SCHOLARCHAIN_ variable reaches any sbt child of check.sh or
# package.sh, while the scripts still use SCHOLARCHAIN_EVIDENCE_ROOT and SCHOLARCHAIN_JAVA_HOME
# for themselves. Owner: test-engineer. Code under test: sc_sbt_env in scripts/lib/common.sh,
# scripts/check.sh and scripts/package.sh (owner infra-engineer).
#
# The stub sbt writes one `ENV-CALL scholarchain=<n>` line per call, plus the names, to env.log
# (tests/scripts/lib/stubs/sbt). The harness already passes SCHOLARCHAIN_JAVA_HOME; each case
# adds, through `env`, SCHOLARCHAIN_EVIDENCE_ROOT (no --evidence-dir is given), an operator
# variable the scripts do not own, and SCHOLARCHAIN_A-B, whose name is not a shell identifier.

ENV_OPV=sc-operator-value-7f3a91
ENV_ABV=sc-invalid-name-value-c55e
ENV_NAMES=(SCHOLARCHAIN_A-B SCHOLARCHAIN_EVIDENCE_ROOT SCHOLARCHAIN_JAVA_HOME SCHOLARCHAIN_OPERATOR_X)

env_vars() { # the variables every scrub case adds (printed as env arguments)
  ENV_ARGS=(env "SCHOLARCHAIN_A-B=$ENV_ABV" "SCHOLARCHAIN_EVIDENCE_ROOT=$CASE/evroot" "SCHOLARCHAIN_OPERATOR_X=$ENV_OPV")
}
envlog() { printf '%s' "$CASE/stub/env.log"; }
env_calls() { # env_calls <n>: exactly n sbt calls, every one with zero SCHOLARCHAIN_ entries
  local f
  f=$(envlog)
  [ -f "$f" ] && [ "$(grep -c '^ENV-CALL ' "$f")" -eq "$1" ] &&
    [ "$(grep -c '^ENV-CALL scholarchain=0$' "$f")" -eq "$1" ] && ! grep -q '^ENV-NAME ' "$f"
}
one_run_dir() { # one_run_dir <script>: exactly one run directory under the evidence root; sets RUN_DIR
  local m=()
  mapfile -t m < <(find "$CASE/evroot/$1" -mindepth 1 -maxdepth 1 -type d 2>/dev/null)
  [ "${#m[@]}" -eq 1 ] && RUN_DIR=${m[0]} && [ -f "$RUN_DIR/EVIDENCE.txt" ]
}
log_lists_names() { # log_lists_names <log>: the N-5 line names every added variable
  local n line
  line=$(grep -m 1 '^# environment: SCHOLARCHAIN_\* removed for sbt (N-5): ' "$1" 2>/dev/null) || return 1
  for n in "${ENV_NAMES[@]}"; do [[ " ${line##*: } " == *" $n "* ]] || return 1; done
}
no_values_in_evidence() { tree_lacks_fixed "$CASE/evroot" "$ENV_OPV" && tree_lacks_fixed "$CASE/evroot" "$ENV_ABV"; }
env_stub() { # env_stub <mode>: installs the env stub for this case only
  cp -- "$H_LIB/stubs/env" "$CASE/stub/env"
  chmod 700 "$CASE/stub/env"
  printf '%s\n' "$1" >"$CASE/stub/env.mode"
}

scrub_cases() {
  local S=$CLONE/scripts/check.sh P=$CLONE/scripts/package.sh l

  h_case ENV-01 "detector self-test: the stub sbt, called directly with the four SCHOLARCHAIN_ variables, counts all four names (so a zero count elsewhere is real)"
  env_vars
  h_env SBT_MODE check-pass
  h_env SBT_JDK "$H_JDK"
  h_run "$CASE" "${ENV_ARGS[@]}" "$CASE/stub/sbt" -java-home "$H_JDK" -batch -no-colors check
  h_expect "exit 0" rc_is 0
  h_expect "one call with scholarchain=4" f_has "$(envlog)" '^ENV-CALL scholarchain=4$'
  for l in "${ENV_NAMES[@]}"; do h_expect "name $l seen" grep -q -x -F "ENV-NAME $l" "$(envlog)"; done
  h_expect "no value recorded" f_lacks "$(envlog)" "$ENV_OPV"
  h_end

  h_case ENV-02 "check.sh --subset sbt with SCHOLARCHAIN_ variables (one an invalid name): sbt sees zero SCHOLARCHAIN_ names; evidence goes to SCHOLARCHAIN_EVIDENCE_ROOT; SUBSET_PASS"
  env_vars
  h_env SBT_MODE check-pass
  h_env SBT_JDK "$H_JDK"
  h_run "$CLONE" "${ENV_ARGS[@]}" bash "$S" --subset sbt
  h_expect "exit 0" rc_is 0
  h_expect "VERDICT=SUBSET_PASS scope=sbt-check" out_has '^VERDICT=SUBSET_PASS scope=sbt-check$'
  h_expect "exactly one sbt call, with zero SCHOLARCHAIN_ entries" env_calls 1
  h_expect "sbt got -java-home from SCHOLARCHAIN_JAVA_HOME (no UNEXPECTED)" calls_lack UNEXPECTED
  h_expect "one run directory under SCHOLARCHAIN_EVIDENCE_ROOT/check" one_run_dir check
  h_expect "sbt-check.log names every removed variable" log_lists_names "${RUN_DIR:-/nonexistent}/sbt-check.log"
  h_expect "no variable value in the evidence" no_values_in_evidence
  h_end

  h_case ENV-03 "package.sh with a services main class (four sbt calls) and SCHOLARCHAIN_ variables: every sbt call sees zero SCHOLARCHAIN_ names; evidence goes to SCHOLARCHAIN_EVIDENCE_ROOT"
  env_vars
  pkg_stub normal scholarchain.services.query.QueryApiMain
  h_run "$CLONE" "${ENV_ARGS[@]}" bash "$P"
  h_expect "exit 0" rc_is 0
  h_expect "four sbt calls, each with zero SCHOLARCHAIN_ entries" env_calls 4
  h_expect "no UNEXPECTED stub call" calls_lack UNEXPECTED
  h_expect "one run directory under SCHOLARCHAIN_EVIDENCE_ROOT/package" one_run_dir package
  h_expect "manifest written there" test -f "${RUN_DIR:-/nonexistent}/package-manifest.json"
  for l in packageJobs.log sbt-query.log dockerLocal.log docker-alias.log; do
    h_expect "$l names every removed variable" log_lists_names "${RUN_DIR:-/nonexistent}/$l"
  done
  h_expect "no variable value in the evidence" no_values_in_evidence
  h_end
  pkg_cleanup

  h_case ENV-04 "check.sh fails closed when the scrub cannot be verified (an env that ignores -u SCHOLARCHAIN_*): exit 1, sbt never called"
  env_vars
  env_stub keep-scholarchain
  h_env SBT_MODE check-pass
  h_env SBT_JDK "$H_JDK"
  h_run "$CLONE" "${ENV_ARGS[@]}" bash "$S" --subset sbt
  h_expect "exit 1" rc_is 1
  h_expect "survived-the-scrub message" out_has 'SCHOLARCHAIN_ variable survived the scrub'
  h_expect "the stub really dropped the -u options" f_has "$CASE/stub/env-stub.log" 'dropped -u SCHOLARCHAIN_'
  h_expect "sbt never called" calls_lack '^sbt'
  h_expect "no SUBSET_PASS" out_lacks 'SUBSET_PASS'
  h_end

  h_case ENV-05 "package.sh fails closed when the scrub cannot be verified: exit 1, sbt never called, no manifest"
  env_vars
  env_stub keep-scholarchain
  pkg_stub normal NONE
  h_run "$CLONE" "${ENV_ARGS[@]}" bash "$P"
  h_expect "exit 1" rc_is 1
  h_expect "survived-the-scrub message" out_has 'SCHOLARCHAIN_ variable survived the scrub'
  h_expect "sbt never called" calls_lack '^sbt'
  h_expect "no manifest anywhere under the evidence root" test -z "$(find "$CASE/evroot" -name package-manifest.json 2>/dev/null)"
  h_end
  pkg_cleanup

  h_case ENV-06 "check.sh fails closed when the environment cannot be read (env -0 prints nothing): exit 1, sbt never called"
  env_vars
  env_stub empty-dump
  h_env SBT_MODE check-pass
  h_env SBT_JDK "$H_JDK"
  h_run "$CLONE" "${ENV_ARGS[@]}" bash "$S" --subset sbt
  h_expect "exit 1" rc_is 1
  h_expect "environment-unreadable message" out_has 'the environment could not be read'
  h_expect "sbt never called" calls_lack '^sbt'
  h_end
}
