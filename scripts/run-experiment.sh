#!/usr/bin/env bash
# scripts/run-experiment.sh: validates an experiment manifest and its approval, and records SHA,
# limits, times, Region and metric locations. Owner: infra-engineer. See --help.
#
# P13 status: no experiment runner or approved manifest exists (D-20). A live request validates
# everything and ends PENDING (exit 3). Nothing is started.
set -Eeuo pipefail
# shellcheck source=scripts/lib/common.sh
. "$(dirname "${BASH_SOURCE[0]}")/lib/common.sh"

usage() {
  cat <<'EOF'
Usage: scripts/run-experiment.sh --manifest FILE [--mode validate|live] [--approval FILE]
                                 [--env NAME --account-id ID --region REGION]
                                 [--evidence-dir DIR]
       scripts/run-experiment.sh --help

The manifest (scholarchain-experiment-manifest-v1, JSON) is data: evidenceLabel
(LOCAL_FIXTURE | REAL_INTEGRATED), experimentId, owner experiment-engineer, kind
(load-test | retrieval-eval | pipeline-scale), description, context, limits {maxUsd <= 25,
maxDurationMinutes, maxRequests, maxConcurrency}, inputs [{path, sha256}], metrics
[{name, location s3://... or evidence:...}]. It names no command.

validate (default): checks the manifest and records its SHA-256, limits, Region and metric
  locations with start and end times. With --approval (and the context options) it also checks
  the approval, which requires a clean tree.
live: requires --approval (scholarchain-approval-v1, action experiment, bound to the manifest's
  SHA-256 and scope.targets [experimentId], limits within costBounds) and the context options.
  The committed human evidence must quote the approval ID, the source commit,
  experimentManifestSha256 and the recordDigest (SHA-256 of the canonical record without
  provenance.evidence; rule and value: `python3 -I -B scripts/lib/approval.py --help` and
  `... approval.py digest --record FILE`).
  A LOCAL_FIXTURE manifest is refused (exit 4): a fixture never authorizes a live or paid run.
  After every check passes the run is PENDING(D-20), exit 3.

Options:
  --manifest FILE        experiment manifest (required)
  --mode validate|live   default validate
  --approval FILE        approval record (required for live)
  --env/--account-id/--region  context (required with --approval or live)
  --evidence-dir DIR     new run directory outside tracked source
  --help                 this text

Exit codes: 0 valid, 1 gate failure, 2 usage, 3 pending (every live run in P13), 4 refused,
124 timeout.
Evidence labels: DRY_RUN (validate), REAL_INTEGRATED (live request). The manifest's own label
is recorded separately.
Environment variable names: SCHOLARCHAIN_EVIDENCE_ROOT.
Validators: scripts/lib/experiment_manifest.py (check), scripts/lib/operator_gate.py
  (experiment), scripts/lib/approval.py (evidence-path), scripts/lib/repo_gates.py.
Pending dependencies: D-20 (approved manifest and runner under experiments/**, owner
  experiment-engineer), D-16 (approval contract).
EOF
}

MANIFEST= MODE=validate APPROVAL= ENVN= ACCOUNT= REGION= EVID=
for a in "$@"; do [ "$a" = --help ] && { usage; exit 0; }; done
sc_init run-experiment
sc_refuse_approval_flags "$@"
while [ $# -gt 0 ]; do
  case "$1" in
    --manifest) MANIFEST=$(sc_arg "$1" "${2:-}"); shift 2 ;;
    --manifest=*) MANIFEST=${1#*=}; shift ;;
    --mode) MODE=$(sc_arg "$1" "${2:-}"); shift 2 ;;
    --mode=*) MODE=${1#*=}; shift ;;
    --approval) APPROVAL=$(sc_arg "$1" "${2:-}"); shift 2 ;;
    --approval=*) APPROVAL=${1#*=}; shift ;;
    --env) ENVN=$(sc_arg "$1" "${2:-}"); shift 2 ;;
    --env=*) ENVN=${1#*=}; shift ;;
    --account-id) ACCOUNT=$(sc_arg "$1" "${2:-}"); shift 2 ;;
    --account-id=*) ACCOUNT=${1#*=}; shift ;;
    --region) REGION=$(sc_arg "$1" "${2:-}"); shift 2 ;;
    --region=*) REGION=${1#*=}; shift ;;
    --evidence-dir) EVID=$(sc_arg "$1" "${2:-}"); shift 2 ;;
    --evidence-dir=*) EVID=${1#*=}; shift ;;
    *) usage >&2; printf 'run-experiment.sh: unknown argument %s\n' "$1" >&2; exit 2 ;;
  esac
done
[ -n "$MANIFEST" ] || { printf 'run-experiment.sh: --manifest is required\n' >&2; exit 2; }
case "$MODE" in validate) SC_LABEL=DRY_RUN; GMODE=dry-run ;; live) SC_LABEL=REAL_INTEGRATED; GMODE=live ;; *) printf 'run-experiment.sh: --mode must be validate or live\n' >&2; exit 2 ;; esac
NEED_GATE=false
if [ "$MODE" = live ] || [ -n "$APPROVAL" ]; then
  NEED_GATE=true
  [ -n "$ENVN" ] && [ -n "$ACCOUNT" ] && [ -n "$REGION" ] || { printf 'run-experiment.sh: --env, --account-id and --region are required with --approval or live\n' >&2; exit 2; }
fi
if [ "$MODE" = live ] && [ -z "$APPROVAL" ]; then
  sc_step approval FAIL approval-missing
  sc_die 4 "a live experiment requires --approval (scholarchain-approval-v1, action experiment)"
fi

sc_step preflight START
sc_need_tool sha256sum "sha256sum is required"
[ "$NEED_GATE" = false ] || sc_need_tool git "git is required to check the approval"
sc_step preflight OK

sc_evidence_init false "$EVID"
STARTED=$(sc_now)

sc_step manifest START
MANIFEST_COPY=$(sc_copy_in "$MANIFEST" experiment-manifest.json) || sc_finish 2 "missing or unreadable input: manifest"
MSHA=$(sc_sha256 "$MANIFEST_COPY")
RECORD=$SC_RUN_DIR/experiment-record.txt
sc_evidence_file "$RECORD"
rc=0
sc_py experiment_manifest check --manifest "$MANIFEST_COPY" --mode "$MODE" >>"$RECORD" || rc=$?
cat "$RECORD"
[ "$rc" -eq 0 ] || { sc_step manifest FAIL "exit=$rc"; sc_finish "$rc" "manifest refused"; }
printf 'mode: %s\nmanifest-sha256: %s\nstarted-at: %s\n' "$MODE" "$MSHA" "$STARTED" >>"$RECORD"
sc_step manifest OK "sha256=$MSHA"

if [ "$NEED_GATE" = true ]; then
  sc_step approval START
  HEAD=$(sc_git_head) || sc_finish 1 "git rev-parse failed"
  DIRTY=$(sc_git_dirty)
  [ "$DIRTY" = false ] || { sc_step approval FAIL dirty-tree; sc_finish 4 "refused: approval checks need a clean tree"; }
  APPROVAL_COPY=$(sc_copy_in "$APPROVAL" approval.json) || sc_finish 2 "missing or unreadable input: approval"
  sc_approval_args "$APPROVAL_COPY" "$HEAD"
  GATE_FACTS=$SC_RUN_DIR/gate.facts
  rc=0
  sc_py operator_gate experiment --mode "$GMODE" --head "$HEAD" --dirty "$DIRTY" --now "$(sc_now)" --env "$ENVN" \
    --account "$ACCOUNT" --region "$REGION" --manifest "$MANIFEST_COPY" --manifest-sha256 "$MSHA" "${SC_APPROVAL_ARGS[@]}" >"$GATE_FACTS" || rc=$?
  cat "$GATE_FACTS"
  cat "$GATE_FACTS" >>"$RECORD"
  printf 'ended-at: %s\n' "$(sc_now)" >>"$RECORD"
  case "$rc" in
    0) sc_step approval OK approval-valid ;;
    3) sc_step approval OK approval-valid; sc_step run PENDING "D-20"; sc_finish 3 "PENDING(D-20): no experiment runner exists; nothing was started" ;;
    *) sc_step approval FAIL "exit=$rc"; sc_finish "$rc" "refused" ;;
  esac
else
  printf 'ended-at: %s\n' "$(sc_now)" >>"$RECORD"
fi
sc_step run SKIP-NOT-ALLOWED validate-mode
sc_finish 0 "manifest valid (validate mode); nothing was started"
