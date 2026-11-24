#!/usr/bin/env bash
# scripts/run-bounded-pipeline.sh: validates and plans ONE bounded Hadoop/Spark pipeline run from an
# approved run config. Operator script: deploy-engineer, after human approval. Owner (author):
# infra-engineer. See --help.
#
# P13 status: no live submission exists. A live request validates everything and then ends
# PENDING (exit 3) naming D-07, D-08, D-09 and D-11. Nothing is submitted to EMR.
set -Eeuo pipefail
# shellcheck source=scripts/lib/common.sh
. "$(dirname "${BASH_SOURCE[0]}")/lib/common.sh"

usage() {
  cat <<'EOF'
Usage: scripts/run-bounded-pipeline.sh --run-config FILE --env NAME --account-id ID --region REGION
                                       --package-manifest FILE [--approval FILE] [--dry-run]
                                       [--evidence-dir DIR]
       scripts/run-bounded-pipeline.sh --help

The run config (scholarchain-run-config-v1, JSON) is data: evidenceLabel, runName, context
(environment, accountId, region), snapshot {id, sha256, manifestPath
"datasets/dataset-manifest.yaml"}, jobs [{name hadoop-parse|entity-resolution|spark-graph,
artifact hadoop|sparkAnalytics, mainClass, args[]}], limits {maxUsd <= 25, maxMinutes,
maxCoreInstances, maxInputBytes}, outputs {s3Prefix}. The snapshot ID and SHA-256 must appear
together in datasets/dataset-manifest.yaml. Job arguments are argv tokens, never shell text.

Steps: preflight, evidence, source (HEAD, dirty), inputs (private copies, hashed), plan
(scripts/lib/run_config.py: run ID, config SHA-256, per-job step IDs, output locations),
approval (evidence committed at HEAD; ancestry facts when HEAD is not the approval's source
commit), gate (scripts/lib/operator_gate.py pipeline: clean tree; the run plan's configSha256
equal to the SHA-256 this script computed of the copied run config; package manifest clean and
made at the reviewed commit, which is the approval's sourceCommit S or HEAD without an approval;
HEAD equal to S or an evidence-only descendant of S; approval bound to the run config and
package manifest, target set = job names, limits within the approved cost bounds). --dry-run
prints the step plan and stops. The committed human evidence must quote the approval ID, the
source commit, runConfigSha256, packageManifestSha256 and the recordDigest (SHA-256 of the
canonical record without provenance.evidence; rule and value: `python3 -I -B
scripts/lib/approval.py --help` and `... approval.py digest --record FILE`).
Live: after the same checks, every submission is PENDING: D-07 (no Hadoop entry point), D-08
(no Spark job entry point on this baseline), D-09 (no accepted entity-resolution run; Phase 5
open), D-11 (no published EMR cluster or application, S3 prefixes or roles).

Options:
  --run-config FILE        run config (required)
  --env/--account-id/--region  target context (required; must equal the config's context)
  --package-manifest FILE  package.sh manifest (required)
  --approval FILE          approval record, action pipeline (required live)
  --dry-run                validate and print the step plan
  --evidence-dir DIR       new run directory outside tracked source
  --help                   this text

Exit codes: 0 dry run valid, 1 gate failure, 2 usage, 3 pending dependency (every live run in
P13), 4 refused, 124 timeout.
Evidence labels: DRY_RUN (--dry-run), REAL_INTEGRATED (live request).
Environment variable names: SCHOLARCHAIN_EVIDENCE_ROOT.
Validators: scripts/lib/run_config.py (plan), scripts/lib/operator_gate.py (pipeline),
  scripts/lib/approval.py (evidence-path), scripts/lib/repo_gates.py (context, evidence-dir).
Pending dependencies: D-07, D-08, D-09, D-11 (and D-16 for the approval contract).
EOF
}

CONFIG= ENVN= ACCOUNT= REGION= PKG= APPROVAL= DRY=false EVID=
for a in "$@"; do [ "$a" = --help ] && { usage; exit 0; }; done
sc_init run-bounded-pipeline
sc_refuse_approval_flags "$@"
while [ $# -gt 0 ]; do
  case "$1" in
    --run-config) CONFIG=$(sc_arg "$1" "${2:-}"); shift 2 ;;
    --run-config=*) CONFIG=${1#*=}; shift ;;
    --env) ENVN=$(sc_arg "$1" "${2:-}"); shift 2 ;;
    --env=*) ENVN=${1#*=}; shift ;;
    --account-id) ACCOUNT=$(sc_arg "$1" "${2:-}"); shift 2 ;;
    --account-id=*) ACCOUNT=${1#*=}; shift ;;
    --region) REGION=$(sc_arg "$1" "${2:-}"); shift 2 ;;
    --region=*) REGION=${1#*=}; shift ;;
    --package-manifest) PKG=$(sc_arg "$1" "${2:-}"); shift 2 ;;
    --package-manifest=*) PKG=${1#*=}; shift ;;
    --approval) APPROVAL=$(sc_arg "$1" "${2:-}"); shift 2 ;;
    --approval=*) APPROVAL=${1#*=}; shift ;;
    --evidence-dir) EVID=$(sc_arg "$1" "${2:-}"); shift 2 ;;
    --evidence-dir=*) EVID=${1#*=}; shift ;;
    --dry-run) DRY=true; shift ;;
    *) usage >&2; printf 'run-bounded-pipeline.sh: unknown argument %s\n' "$1" >&2; exit 2 ;;
  esac
done
[ -n "$CONFIG" ] && [ -n "$ENVN" ] && [ -n "$ACCOUNT" ] && [ -n "$REGION" ] && [ -n "$PKG" ] ||
  { printf 'run-bounded-pipeline.sh: --run-config, --env, --account-id, --region and --package-manifest are required\n' >&2; exit 2; }
if [ "$DRY" = true ]; then SC_LABEL=DRY_RUN; MODE=dry-run; else SC_LABEL=REAL_INTEGRATED; MODE=live; fi
if [ "$MODE" = live ] && [ -z "$APPROVAL" ]; then
  sc_step approval FAIL approval-missing
  sc_die 4 "a live pipeline run requires --approval (scholarchain-approval-v1, action pipeline)"
fi

sc_step preflight START
sc_need_tool git "git is required"
sc_need_tool sha256sum "sha256sum is required"
sc_py repo_gates context --env "$ENVN" --account "$ACCOUNT" --region "$REGION" >/dev/null || { sc_step preflight FAIL invalid-context; exit 4; }
[ -f "$SC_ROOT/datasets/dataset-manifest.yaml" ] || { sc_step preflight PENDING "D-10 dataset manifest absent"; exit 3; }
sc_step preflight OK

sc_evidence_init true "$EVID"

sc_step source START
HEAD=$(sc_git_head) || sc_finish 1 "git rev-parse failed"
DIRTY=$(sc_git_dirty)
NOW=$(sc_now)
printf 'source-commit: %s\nsource-dirty: %s\nmode: %s\n' "$HEAD" "$DIRTY" "$MODE" >>"$SC_RUN_DIR/EVIDENCE.txt"
[ "$DIRTY" = false ] || { sc_step source FAIL dirty-tree; sc_finish 4 "refused: the working tree is dirty"; }
sc_step source OK "commit=$HEAD"

sc_step inputs START
CONFIG_COPY=$(sc_copy_in "$CONFIG" run-config.json) || sc_finish 2 "missing or unreadable input: run config"
PKG_COPY=$(sc_copy_in "$PKG" package-manifest.json) || sc_finish 2 "missing or unreadable input: package manifest"
MANIFEST_COPY=$(sc_copy_in "$SC_ROOT/datasets/dataset-manifest.yaml" dataset-manifest.yaml) || sc_finish 2 "dataset manifest unreadable"
PKG_SHA=$(sc_sha256 "$PKG_COPY")
CONFIG_SHA=$(sc_sha256 "$CONFIG_COPY")
SC_APPROVAL_ARGS=()
if [ -n "$APPROVAL" ]; then
  APPROVAL_COPY=$(sc_copy_in "$APPROVAL" approval.json) || sc_finish 2 "missing or unreadable input: approval"
fi
printf 'run-config-sha256: %s\npackage-manifest-sha256: %s\ndataset-manifest-sha256: %s\n' "$CONFIG_SHA" "$PKG_SHA" "$(sc_sha256 "$MANIFEST_COPY")" >>"$SC_RUN_DIR/EVIDENCE.txt"
sc_step inputs OK

sc_step plan START
RUN_ID=run-$(sc_rand_hex 16)
RUN_PLAN=$SC_RUN_DIR/run-plan.json
rc=0
(set -o noclobber; sc_py run_config plan --config "$CONFIG_COPY" --dataset-manifest "$MANIFEST_COPY" --run-id "$RUN_ID" >"$RUN_PLAN") || rc=$?
[ "$rc" -eq 0 ] || { sc_py run_config plan --config "$CONFIG_COPY" --dataset-manifest "$MANIFEST_COPY" --run-id "$RUN_ID" || true; sc_step plan FAIL "exit=$rc"; sc_finish "$rc" "run config refused"; }
printf 'run-id: %s\n' "$RUN_ID" >>"$SC_RUN_DIR/EVIDENCE.txt"
sc_step plan OK "run-id=$RUN_ID"

if [ -n "$APPROVAL" ]; then
  sc_step approval START
  sc_approval_args "$APPROVAL_COPY" "$HEAD"
  sc_step approval OK "evidence-committed-at-HEAD"
fi

sc_step gate START
GATE_FACTS=$SC_RUN_DIR/gate.facts
rc=0
sc_py operator_gate pipeline --mode "$MODE" --head "$HEAD" --dirty "$DIRTY" --now "$NOW" --env "$ENVN" --account "$ACCOUNT" \
  --region "$REGION" --run-plan "$RUN_PLAN" --run-config-sha256 "$CONFIG_SHA" --package-manifest "$PKG_COPY" \
  --package-manifest-sha256 "$PKG_SHA" "${SC_APPROVAL_ARGS[@]}" >"$GATE_FACTS" || rc=$?
cat "$GATE_FACTS"
cat "$GATE_FACTS" >>"$SC_RUN_DIR/EVIDENCE.txt"
case "$rc" in
  0)
    sc_step gate OK dry-run-valid
    cat "$RUN_PLAN"
    sc_step submit SKIP-NOT-ALLOWED dry-run
    sc_finish 0 "DRY_RUN step plan recorded; nothing submitted"
    ;;
  3)
    sc_step gate OK live-checks-passed
    sc_step submit PENDING "D-07,D-08,D-09,D-11"
    sc_finish 3 "PENDING(D-07,D-08,D-09,D-11): no submission is possible; nothing was submitted"
    ;;
  *) sc_step gate FAIL "exit=$rc"; sc_finish "$rc" "refused before any submission" ;;
esac
