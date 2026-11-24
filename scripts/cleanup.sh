#!/usr/bin/env bash
# scripts/cleanup.sh: previews cleanup targets from an inventory, with retention decisions.
# Execution needs an explicit human invocation and an approval record; no agent runs this script
# (guard). Owner (author): infra-engineer. See --help.
#
# P13 status: --preview is the default. --execute validates everything and then ends
# PENDING(D-23); this version contains NO deletion command at all.
set -Eeuo pipefail
# shellcheck source=scripts/lib/common.sh
. "$(dirname "${BASH_SOURCE[0]}")/lib/common.sh"

usage() {
  cat <<'EOF'
Usage: scripts/cleanup.sh --inventory FILE [--preview] [--evidence-dir DIR]
       scripts/cleanup.sh --inventory FILE --execute --approval FILE
                          --env NAME --account-id ID --region REGION [--evidence-dir DIR]
       scripts/cleanup.sh --help

The inventory (scholarchain-cleanup-inventory-v1, JSON) is data: evidenceLabel, inventoryId,
context, scope {s3Prefixes, localRoots, resourceNamePrefix}, targets [{id, kind, locator,
retentionClass, requestedDecision DELETE|RETAIN, reason}].

--preview (default): prints one TARGET line per entry with its decision (DELETE_CANDIDATE or
  RETAIN, and why) and DELETE_TARGETS. Nothing is contacted or changed.
--execute: requires a human-issued approval (action cleanup, bindings.inventorySha256 equal to
  the inventory's SHA-256, scope.targets exactly the DELETE target IDs), a clean tree and a
  REAL_INTEGRATED inventory; then ends PENDING(D-23), exit 3. No deletion is implemented.
  The committed human evidence must quote the approval ID, the source commit,
  inventorySha256 and the recordDigest (SHA-256 of the canonical record without
  provenance.evidence; rule and value: `python3 -I -B scripts/lib/approval.py --help` and
  `... approval.py digest --record FILE`). costBounds are not compared with the inventory.

The whole inventory is refused (exit 4) when a DELETE target is empty, a glob, a traversal,
out of scope, or a protected class (Terraform state, logs, evidence, KMS keys, secrets), when
a RETAIN target's locator is empty, a glob, a traversal or has whitespace or control
characters, and when there are no targets at all. Control characters are never printed: the
preview replaces them with '?'.

Options:
  --inventory FILE   cleanup inventory (required)
  --preview          list targets and decisions (default)
  --execute          see above
  --approval FILE    approval record (required with --execute)
  --env/--account-id/--region  context (required with --execute; checked when given)
  --evidence-dir DIR new run directory outside tracked source
  --help             this text

Exit codes: 0 preview valid, 1 gate failure, 2 usage, 3 pending (every --execute in P13),
4 refused, 124 timeout.
Evidence labels: DRY_RUN (preview), REAL_INTEGRATED (execute request).
Environment variable names: SCHOLARCHAIN_EVIDENCE_ROOT.
Validators: scripts/lib/cleanup_inventory.py (preview), scripts/lib/operator_gate.py (cleanup),
  scripts/lib/approval.py (evidence-path), scripts/lib/repo_gates.py.
Pending dependencies: D-22 (approved archive location before deletion), D-23 (Phase 12
  inventory outputs, deletion protection, retention classes), D-16 (approval contract).
EOF
}

INV= EXECUTE=false APPROVAL= ENVN= ACCOUNT= REGION= EVID=
for a in "$@"; do [ "$a" = --help ] && { usage; exit 0; }; done
sc_init cleanup
sc_refuse_approval_flags "$@"
while [ $# -gt 0 ]; do
  case "$1" in
    --inventory) INV=$(sc_arg "$1" "${2:-}"); shift 2 ;;
    --inventory=*) INV=${1#*=}; shift ;;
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
    --preview) shift ;;
    --execute) EXECUTE=true; shift ;;
    *) usage >&2; printf 'cleanup.sh: unknown argument %s\n' "$1" >&2; exit 2 ;;
  esac
done
[ -n "$INV" ] || { printf 'cleanup.sh: --inventory is required\n' >&2; exit 2; }
if [ "$EXECUTE" = true ]; then
  SC_LABEL=REAL_INTEGRATED
  [ -n "$ENVN" ] && [ -n "$ACCOUNT" ] && [ -n "$REGION" ] || { printf 'cleanup.sh: --execute needs --env, --account-id and --region\n' >&2; exit 2; }
  [ -n "$APPROVAL" ] || { sc_step approval FAIL approval-missing; sc_die 4 "--execute requires --approval (scholarchain-approval-v1, action cleanup)"; }
else
  SC_LABEL=DRY_RUN
fi

sc_step preflight START
sc_need_tool sha256sum "sha256sum is required"
[ "$EXECUTE" = false ] || sc_need_tool git "git is required"
sc_step preflight OK

sc_evidence_init "$EXECUTE" "$EVID"

sc_step preview START
INV_COPY=$(sc_copy_in "$INV" inventory.json) || sc_finish 2 "missing or unreadable input: inventory"
INV_SHA=$(sc_sha256 "$INV_COPY")
CTX=()
[ -n "$ENVN" ] && CTX+=(--env "$ENVN")
[ -n "$ACCOUNT" ] && CTX+=(--account "$ACCOUNT")
[ -n "$REGION" ] && CTX+=(--region "$REGION")
PREVIEW=$SC_RUN_DIR/preview.txt
sc_evidence_file "$PREVIEW"
rc=0
sc_py cleanup_inventory preview --inventory "$INV_COPY" "${CTX[@]}" >>"$PREVIEW" || rc=$?
printf 'inventory-sha256: %s\n' "$INV_SHA" >>"$PREVIEW"
cat "$PREVIEW"
[ "$rc" -eq 0 ] || { sc_step preview FAIL "exit=$rc"; sc_finish "$rc" "inventory refused"; }
sc_step preview OK "inventory-sha256=$INV_SHA"

if [ "$EXECUTE" = false ]; then
  sc_step delete SKIP-NOT-ALLOWED preview-only
  sc_finish 0 "preview only; nothing was contacted or changed"
fi

sc_step source START
HEAD=$(sc_git_head) || sc_finish 1 "git rev-parse failed"
DIRTY=$(sc_git_dirty)
[ "$DIRTY" = false ] || { sc_step source FAIL dirty-tree; sc_finish 4 "refused: the working tree is dirty"; }
sc_step source OK "commit=$HEAD"

sc_step approval START
APPROVAL_COPY=$(sc_copy_in "$APPROVAL" approval.json) || sc_finish 2 "missing or unreadable input: approval"
sc_approval_args "$APPROVAL_COPY" "$HEAD"
sc_step approval OK

sc_step gate START
GATE_FACTS=$SC_RUN_DIR/gate.facts
rc=0
sc_py operator_gate cleanup --mode live --head "$HEAD" --dirty "$DIRTY" --now "$(sc_now)" --env "$ENVN" --account "$ACCOUNT" \
  --region "$REGION" --inventory "$INV_COPY" --inventory-sha256 "$INV_SHA" "${SC_APPROVAL_ARGS[@]}" >"$GATE_FACTS" || rc=$?
cat "$GATE_FACTS"
cat "$GATE_FACTS" >>"$SC_RUN_DIR/EVIDENCE.txt"
case "$rc" in
  3) sc_step gate OK approval-valid; sc_step delete PENDING "D-23"; sc_finish 3 "PENDING(D-23): no deletion mechanism exists; nothing was deleted" ;;
  *) sc_step gate FAIL "exit=$rc"; sc_finish "$([ "$rc" -eq 0 ] && echo 1 || echo "$rc")" "refused; nothing was deleted" ;;
esac
