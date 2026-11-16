#!/usr/bin/env bash
# scripts/check.sh: the repository gate. Runs the sbt `check` alias on JDK 17 plus the gates that
# sbt check does not cover. Owner: infra-engineer. See --help.
set -Eeuo pipefail
# shellcheck source=scripts/lib/common.sh
. "$(dirname "${BASH_SOURCE[0]}")/lib/common.sh"

usage() {
  cat <<'EOF'
Usage: scripts/check.sh [--subset NAME] [--evidence-dir DIR] [--sbt-timeout-seconds N]
       scripts/check.sh --help

Runs every required gate and prints one verdict.

Gates (full mode, in order):
  constitution    bash .claude/hooks/validate-agent-files.sh, with CLAUDE_PROJECT_DIR set to
                  this repository (the validator checks CLAUDE_PROJECT_DIR when it is set)
  guard-fixtures  bash .claude/hooks/test-guard.sh
  settings-json   strict JSON parse of .claude/settings.json and .mcp.json
  shell-syntax    bash -n over scripts/**/*.sh and .claude/hooks/*.sh
  python-compile  in-memory compile of scripts/**/*.py (no bytecode written)
  shellcheck      shellcheck -x -S warning, run in the repository root (its relative
                  `source=` directives resolve against the working directory); PENDING while
                  shellcheck is not installed: D-03
  secret-scan     gitleaks (PENDING while no scanner is installed: D-04; expected tool gitleaks)
  terraform       terraform fmt -check and validate per root module under
                  infra/terraform/environments/* (PENDING(D-05) while no configuration exists;
                  validate is PENDING for a root that is not initialized, because init needs a
                  provider download)
  script-tests    bash tests/scripts/run.sh --group safe (PENDING while it does not exist)
  sbt-check       sbt -java-home $SCHOLARCHAIN_JAVA_HOME -batch -no-colors check, teed to a log;
                  the verdict is sbt's own exit status. sbt always runs with this repository's
                  root as its working directory, wherever check.sh is called from (N-6; the
                  log records it as `# cwd: <root>`). sbt runs with NO SCHOLARCHAIN_*
                  variable in its environment (every such name is removed, the script's own
                  and any other; the names are logged, never the values): the build's tests
                  refuse or cancel on undocumented SCHOLARCHAIN_ variables (N-5)

Working directory: check.sh does not change the caller's directory; only sbt and shellcheck run
in the repository root. Every other gate addresses the repository by absolute path.

Verdicts:
  full mode   VERDICT=FULL_PASS only when every gate passed (exit 0). Any FAIL gives
              VERDICT=FAIL (exit 1). Otherwise any PENDING gate gives VERDICT=INCOMPLETE and
              lists the pending gates (exit 3). Full mode never exits 0 while a gate is pending.
  --subset    runs a fixed, documented gate list and prints
              "VERDICT=SUBSET_PASS scope=<gates>" plus EXCLUDED=<gates>. Never FULL_PASS.
                static        constitution, guard-fixtures, settings-json, shell-syntax,
                              python-compile (no sbt)
                static-tests  static plus script-tests (no sbt)
                sbt           sbt-check only

Options:
  --subset NAME              run a named subset (static | static-tests | sbt)
  --evidence-dir DIR         new run directory for logs (default under SCHOLARCHAIN_EVIDENCE_ROOT)
  --sbt-timeout-seconds N    bound for sbt check (default 5400, at most 14400)
  --help                     this text

Exit codes: 0 pass, 1 gate failure, 2 usage, 3 pending gate (incomplete), 4 refused, 124 timeout.
Evidence label: LOCAL_FIXTURE (local execution, no cloud resource).
Environment variable names: SCHOLARCHAIN_EVIDENCE_ROOT, SCHOLARCHAIN_JAVA_HOME
  (default /usr/lib/jvm/java-17-openjdk-amd64). Both are read by this script only; sbt never
  sees them or any other SCHOLARCHAIN_* variable (N-5). gitleaks, terraform and shellcheck are
  not scrubbed: they read no SCHOLARCHAIN_ variable and run no repository code.
Passed through to sbt unchanged (CR3 S-3): everything else in the environment, including the sbt
  launcher's JAVA_OPTS, SBT_OPTS and JAVA_TOOL_OPTIONS (read by the launcher or the JVM), and the
  repository's own .jvmopts and .sbtopts in the root, which the launcher reads from its working
  directory. They can change the JVM, its memory and sbt's behaviour; check.sh neither sets,
  inspects nor removes them.
Validators: scripts/lib/repo_gates.py (gates, verdict, json-parse, py-compile, evidence-dir).
EOF
}

SUBSET=
EVID=
SBT_TIMEOUT=5400
for a in "$@"; do [ "$a" = --help ] && { usage; exit 0; }; done
sc_init check
sc_refuse_approval_flags "$@"
while [ $# -gt 0 ]; do
  case "$1" in
    --subset) SUBSET=$(sc_arg "$1" "${2:-}"); shift 2 ;;
    --subset=*) SUBSET=${1#*=}; shift ;;
    --evidence-dir) EVID=$(sc_arg "$1" "${2:-}"); shift 2 ;;
    --evidence-dir=*) EVID=${1#*=}; shift ;;
    --sbt-timeout-seconds) SBT_TIMEOUT=$(sc_arg "$1" "${2:-}"); shift 2 ;;
    --sbt-timeout-seconds=*) SBT_TIMEOUT=${1#*=}; shift ;;
    *) usage >&2; printf 'check.sh: unknown argument %s\n' "$1" >&2; exit 2 ;;
  esac
done
[[ $SBT_TIMEOUT =~ ^[0-9]{1,5}$ ]] && [ "$SBT_TIMEOUT" -ge 60 ] && [ "$SBT_TIMEOUT" -le 14400 ] ||
  { printf 'check.sh: --sbt-timeout-seconds must be 60..14400\n' >&2; exit 2; }

SC_LABEL=LOCAL_FIXTURE
JAVA17=${SCHOLARCHAIN_JAVA_HOME:-/usr/lib/jvm/java-17-openjdk-amd64}

if [ -n "$SUBSET" ]; then MODE=(--mode subset --subset "$SUBSET"); else MODE=(--mode full); fi
sc_step gates START
GATES_OUT=$(sc_py repo_gates gates "${MODE[@]}") || { printf '%s\n' "$GATES_OUT"; sc_step gates FAIL bad-subset; exit 2; }
GATES=$(printf '%s\n' "$GATES_OUT" | sed -n 's/^GATES=//p')
EXCLUDED=$(printf '%s\n' "$GATES_OUT" | sed -n 's/^EXCLUDED=//p')
sc_step gates OK "run=$GATES excluded=$EXCLUDED"

sc_evidence_init false "$EVID"
RESULTS=$SC_RUN_DIR/gate-results.txt
sc_evidence_file "$RESULTS"

record() { # record <gate> <PASS|FAIL|PENDING> <detail>
  printf 'GATE=%s STATUS=%s DETAIL=%s\n' "$1" "$2" "$3" >>"$RESULTS"
  case "$2" in PASS) sc_step "$1" OK "$3" ;; FAIL) sc_step "$1" FAIL "$3" ;; *) sc_step "$1" PENDING "$3" ;; esac
}

run_logged() { # run_logged <gate> <timeout> <command...>: PASS on exit 0, FAIL otherwise
  local gate=$1 secs=$2 rc=0 log
  shift 2
  log=$SC_RUN_DIR/$gate.log
  sc_evidence_file "$log"
  sc_tee "$log" sc_timeout "$secs" "$@" </dev/null || rc=$?
  if [ "$rc" -eq 0 ]; then record "$gate" PASS "exit=0"; else record "$gate" FAIL "exit=$rc"; fi
}

shell_files() {
  find "$SC_ROOT/scripts" -type f -name '*.sh' -print | LC_ALL=C sort
  find "$SC_ROOT/.claude/hooks" -maxdepth 1 -type f -name '*.sh' -print | LC_ALL=C sort
}

# N-6: the validator checks $CLAUDE_PROJECT_DIR when it is set (for example by a Claude session
# opened in ANOTHER checkout), so the gate pins it to this repository.
gate_constitution() { run_logged constitution 300 env CLAUDE_PROJECT_DIR="$SC_ROOT" bash "$SC_ROOT/.claude/hooks/validate-agent-files.sh"; }
gate_guard_fixtures() { run_logged guard-fixtures 900 bash "$SC_ROOT/.claude/hooks/test-guard.sh"; }
gate_settings_json() { run_logged settings-json 60 "${SC_PY[@]}" "$SC_LIB/repo_gates.py" json-parse --file "$SC_ROOT/.claude/settings.json" --file "$SC_ROOT/.mcp.json"; }

gate_shell_syntax() {
  local f bad=0 n=0 log=$SC_RUN_DIR/shell-syntax.log
  sc_evidence_file "$log"
  while IFS= read -r f; do
    n=$((n + 1))
    if ! sc_timeout 30 bash -n "$f" >>"$log" 2>&1; then
      bad=$((bad + 1))
      printf 'SYNTAX_ERROR %s\n' "${f#"$SC_ROOT"/}" >>"$log"
    fi
  done < <(shell_files)
  if [ "$bad" -eq 0 ]; then record shell-syntax PASS "files=$n"; else record shell-syntax FAIL "files=$n errors=$bad"; fi
}

gate_python_compile() {
  local args=() f
  while IFS= read -r f; do args+=(--file "$f"); done < <(find "$SC_ROOT/scripts" -type f -name '*.py' -print | LC_ALL=C sort)
  if [ "${#args[@]}" -eq 0 ]; then record python-compile PASS "files=0"; return; fi
  run_logged python-compile 120 "${SC_PY[@]}" "$SC_LIB/repo_gates.py" py-compile "${args[@]}"
}

gate_shellcheck() {
  if ! command -v shellcheck >/dev/null 2>&1; then
    record shellcheck PENDING "SHELLCHECK=PENDING shellcheck-not-installed D-03 (no install authorized, HD-2)"
    return
  fi
  local files=() rc=0 log=$SC_RUN_DIR/shellcheck.log
  mapfile -t files < <(shell_files)
  sc_evidence_file "$log"
  # N-6: `# shellcheck source=scripts/lib/common.sh` is relative to the working directory.
  printf '# cwd: %s\n' "$SC_ROOT" | LC_ALL=C tr -c '[:print:]\n' '?' >>"$log"
  sc_tee "$log" sc_in_root sc_timeout 300 shellcheck -x -S warning "${files[@]}" </dev/null || rc=$?
  if [ "$rc" -eq 0 ]; then record shellcheck PASS "exit=0"; else record shellcheck FAIL "exit=$rc"; fi
}

gate_secret_scan() {
  if ! command -v gitleaks >/dev/null 2>&1; then
    record secret-scan PENDING "SECRET_SCAN=PENDING no-scanner-installed D-04 expected-tool=gitleaks (no install authorized, HD-2)"
    return
  fi
  local rc=0 d log=$SC_RUN_DIR/secret-scan.log
  sc_evidence_file "$log"
  sc_tee "$log" sc_timeout 900 gitleaks detect --source "$SC_ROOT" --redact --no-banner --exit-code 1 </dev/null || rc=$?
  for d in scripts infra .claude docs modules tests; do
    [ -d "$SC_ROOT/$d" ] || continue
    sc_tee "$log" sc_timeout 900 gitleaks detect --no-git --source "$SC_ROOT/$d" --redact --no-banner --exit-code 1 </dev/null || rc=$?
  done
  if [ "$rc" -eq 0 ]; then record secret-scan PASS "gitleaks git-history and working-tree scans clean"; else record secret-scan FAIL "exit=$rc"; fi
}

gate_terraform() {
  local roots=() d status=PASS detail="" rc
  for d in "$SC_ROOT"/infra/terraform/environments/*/; do
    [ -d "$d" ] || continue
    compgen -G "$d*.tf" >/dev/null && roots+=("${d%/}")
  done
  if [ "${#roots[@]}" -eq 0 ]; then
    record terraform PENDING "TERRAFORM=PENDING(D-05) no-configuration-under-infra/terraform/environments"
    return
  fi
  if ! command -v terraform >/dev/null 2>&1; then
    record terraform PENDING "terraform-not-installed"
    return
  fi
  local log=$SC_RUN_DIR/terraform.log
  sc_evidence_file "$log"
  rc=0
  sc_tee "$log" sc_timeout 120 terraform -chdir="$SC_ROOT/infra/terraform" fmt -check -recursive -no-color </dev/null || rc=$?
  [ "$rc" -eq 0 ] || { status=FAIL; detail+="fmt-exit=$rc "; }
  for d in "${roots[@]}"; do
    if [ ! -d "$d/.terraform" ]; then
      [ "$status" = FAIL ] || status=PENDING
      detail+="validate-pending:${d##*/}(not-initialized) "
      continue
    fi
    rc=0
    sc_tee "$log" sc_timeout 300 terraform -chdir="$d" validate -no-color </dev/null || rc=$?
    [ "$rc" -eq 0 ] || { status=FAIL; detail+="validate-exit:${d##*/}=$rc "; }
  done
  record terraform "$status" "${detail:-fmt-and-validate-clean}"
}

gate_script_tests() {
  if [ ! -f "$SC_ROOT/tests/scripts/run.sh" ]; then
    record script-tests PENDING "tests/scripts/run.sh absent (WO-P13-T1, test-engineer)"
    return
  fi
  run_logged script-tests 1800 bash "$SC_ROOT/tests/scripts/run.sh" --group safe
}

gate_sbt_check() {
  if ! command -v sbt >/dev/null 2>&1; then record sbt-check PENDING "sbt-not-installed"; return; fi
  if [ ! -x "$JAVA17/bin/java" ]; then record sbt-check PENDING "JDK-17-missing-at-SCHOLARCHAIN_JAVA_HOME"; return; fi
  local rc=0 log=$SC_RUN_DIR/sbt-check.log
  sc_evidence_file "$log"
  sc_sbt_env
  printf '# command: sbt -java-home %s -batch -no-colors check\n' "$JAVA17" >>"$log"
  printf '# cwd: %s\n' "$SC_ROOT" | LC_ALL=C tr -c '[:print:]\n' '?' >>"$log"
  printf '# environment: SCHOLARCHAIN_* removed for sbt (N-5): %s\n' "${SC_SBT_ENV_REMOVED[*]:-none}" | LC_ALL=C tr -c '[:print:]\n' '?' >>"$log"
  # N-6: sbt reads the build, .jvmopts and .sbtopts from its working directory: always SC_ROOT.
  sc_tee "$log" sc_in_root sc_timeout "$SBT_TIMEOUT" "${SC_SBT_ENV[@]}" sbt -java-home "$JAVA17" -batch -no-colors check </dev/null || rc=$?
  case "$rc" in
    0) record sbt-check PASS "exit=0" ;;
    124) record sbt-check FAIL "timeout-after-${SBT_TIMEOUT}s" ;;
    *) record sbt-check FAIL "exit=$rc" ;;
  esac
}

IFS=',' read -r -a GATE_LIST <<<"$GATES"
for g in "${GATE_LIST[@]}"; do
  sc_step "$g" START
  case "$g" in
    constitution) gate_constitution ;;
    guard-fixtures) gate_guard_fixtures ;;
    settings-json) gate_settings_json ;;
    shell-syntax) gate_shell_syntax ;;
    python-compile) gate_python_compile ;;
    shellcheck) gate_shellcheck ;;
    secret-scan) gate_secret_scan ;;
    terraform) gate_terraform ;;
    script-tests) gate_script_tests ;;
    sbt-check) gate_sbt_check ;;
    *) sc_die "$SC_EX_GATE" "internal: unknown gate $g" ;;
  esac
done

rc=0
VERDICT_OUT=$(sc_py repo_gates verdict "${MODE[@]}" --results "$RESULTS") || rc=$?
printf '%s\n' "$VERDICT_OUT"
printf '%s\n' "$VERDICT_OUT" >>"$SC_RUN_DIR/EVIDENCE.txt"
sc_finish "$rc" "$(printf '%s\n' "$VERDICT_OUT" | sed -n 's/^VERDICT=//p')"
