#!/usr/bin/env bash
# scripts/archive-evidence.sh: copies allowlisted evidence into a new, versioned archive directory
# with a SHA-256 manifest and provenance, or verifies an existing archive. Owner: infra-engineer.
# See --help.
set -Eeuo pipefail
# shellcheck source=scripts/lib/common.sh
. "$(dirname "${BASH_SOURCE[0]}")/lib/common.sh"

usage() {
  cat <<'EOF'
Usage: scripts/archive-evidence.sh --spec FILE --dest-root DIR [--evidence-root DIR] [--plan-only]
       scripts/archive-evidence.sh --verify ARCHIVE_DIR
       scripts/archive-evidence.sh --help

Archive mode:
  The spec (scholarchain-archive-spec-v1, JSON) lists items {id, class, path, required}. class is
  one of test-report, check-evidence, plan-summary, plan-meta, package-manifest, smoke-evidence,
  run-plan, metric-export, release-metadata, review-record. path is a repository path under
  target/, reports/ or docs/agent-runs/ (never docs/agent-runs/phase-05/), or an absolute path
  under --evidence-root (default SCHOLARCHAIN_EVIDENCE_ROOT). Directories are walked without
  following links.
  Each item is resolved against its allowed root (the repository or --evidence-root); a
  symbolic link in ANY component (the item, a middle directory, or a file met while walking)
  is refused, and the resolved path must stay under that root. An --evidence-root inside the
  repository must lie under target/, reports/ or docs/agent-runs/.
  Refused (the whole archive, exit 4), checked on EVERY path segment, directories included:
  secrets and key files, .env files, Terraform state (*.tfstate*), binary plans, *.tfvars,
  .terraform/, datasets, a raw/ or private/ segment, every Phase 5 evaluation path, and any
  pool, gold, label, ballot or return segment (see archive_policy.py --help for the exact
  rule); symbolic links; unusual file names.
  Output: <dest-root>/archive-<UTC stamp>-<12 hex of HEAD>/ holding files/<item>/..., ARCHIVE.txt
  (label, MISSING lines), PROVENANCE.json (source commit, dirty flag, time, label, per-file
  source and SHA-256) and SHA256SUMS. An existing directory is never reused. The archive is
  verified before the script ends. One MISSING line is printed per missing item; a missing
  required item ends with exit 3 after the rest is archived.
  --plan-only prints the plan (files, MISSING, REFUSED) and copies nothing.

Verify mode:
  --verify DIR recomputes every SHA256SUMS entry and fails on a mismatch, a missing file, an
  unlisted file or a link. It also cross-checks PROVENANCE.json against SHA256SUMS: every
  provenance file entry must be listed with the same SHA-256 and every listed files/ entry
  must appear in PROVENANCE.json (this also catches a source changed between plan and copy).

Options:
  --spec FILE          archive spec (archive mode)
  --dest-root DIR      where the new archive directory is created; outside the repository or
                       under its ignored target/
  --evidence-root DIR  absolute root that spec items may name
  --plan-only          plan and report only
  --verify DIR         verify an archive
  --help               this text

Exit codes: 0 archived (or verified, or planned), 1 verification failure, 2 usage, 3 required
evidence missing, 4 refused, 124 timeout.
Evidence label: from the spec (DRY_RUN | LOCAL_FIXTURE | REAL_INTEGRATED), written into
ARCHIVE.txt, PROVENANCE.json and SHA256SUMS.
Environment variable names: SCHOLARCHAIN_EVIDENCE_ROOT.
Validators: scripts/lib/archive_policy.py (plan, report, copy-list, provenance, sums, verify),
  scripts/lib/repo_gates.py (evidence-dir).
Pending dependencies: D-21 (producer evidence), D-22 (approved archival location for graded
  evidence).
EOF
}

SPEC= DEST= EROOT=${SCHOLARCHAIN_EVIDENCE_ROOT:-} PLAN_ONLY=false VERIFY=
for a in "$@"; do [ "$a" = --help ] && { usage; exit 0; }; done
sc_init archive-evidence
sc_refuse_approval_flags "$@"
while [ $# -gt 0 ]; do
  case "$1" in
    --spec) SPEC=$(sc_arg "$1" "${2:-}"); shift 2 ;;
    --spec=*) SPEC=${1#*=}; shift ;;
    --dest-root) DEST=$(sc_arg "$1" "${2:-}"); shift 2 ;;
    --dest-root=*) DEST=${1#*=}; shift ;;
    --evidence-root) EROOT=$(sc_arg "$1" "${2:-}"); shift 2 ;;
    --evidence-root=*) EROOT=${1#*=}; shift ;;
    --verify) VERIFY=$(sc_arg "$1" "${2:-}"); shift 2 ;;
    --verify=*) VERIFY=${1#*=}; shift ;;
    --plan-only) PLAN_ONLY=true; shift ;;
    *) usage >&2; printf 'archive-evidence.sh: unknown argument %s\n' "$1" >&2; exit 2 ;;
  esac
done

if [ -n "$VERIFY" ]; then
  [ -z "$SPEC" ] && [ -z "$DEST" ] || { printf 'archive-evidence.sh: --verify takes no other option\n' >&2; exit 2; }
  [ -d "$VERIFY" ] && [ ! -L "$VERIFY" ] || { printf 'archive-evidence.sh: %s is not an archive directory\n' "$VERIFY" >&2; exit 2; }
  sc_step verify START
  rc=0
  sc_py archive_policy verify --dir "$VERIFY" || rc=$?
  if [ "$rc" -eq 0 ]; then sc_step verify OK; else sc_step verify FAIL "exit=$rc"; fi
  sc_step finish "$([ "$rc" -eq 0 ] && echo OK || echo FAIL)" "exit=$rc"
  exit "$rc"
fi

[ -n "$SPEC" ] || { printf 'archive-evidence.sh: --spec is required\n' >&2; exit 2; }
[ "$PLAN_ONLY" = true ] || [ -n "$DEST" ] || { printf 'archive-evidence.sh: --dest-root is required\n' >&2; exit 2; }

sc_step preflight START
sc_need_tool git "git is required for provenance"
sc_need_tool sha256sum "sha256sum is required"
sc_step preflight OK

PRIV=$(mktemp -d)
trap 'rm -f -- "$PRIV/plan.json" "$PRIV/report.txt" "$PRIV/copy.lst"; rmdir -- "$PRIV" 2>/dev/null || true' EXIT
PLAN=$PRIV/plan.json

sc_step plan START
EARGS=()
[ -n "$EROOT" ] && EARGS=(--evidence-root "$EROOT")
rc=0
sc_py archive_policy plan --spec "$SPEC" --repo-root "$SC_ROOT" "${EARGS[@]}" >"$PLAN" || rc=$?
REPORT=$PRIV/report.txt
# ARC-60: the validator writes either a plan (a JSON object whose first line is exactly "{") or,
# when it refuses the whole plan (for example BAD_EVIDENCE_ROOT), its REASON and VERDICT lines.
# Only a JSON plan is handed to `report`; a whole-plan refusal is reported with its own reason.
FIRST=
if [ -s "$PLAN" ]; then IFS= read -r FIRST <"$PLAN" || true; fi
if [ "$rc" -ne 0 ] && [ "$rc" -ne 2 ] && [[ $FIRST == REASON=* ]]; then
  sc_facts "$PLAN" REASON VERDICT
  printf 'REASON=%s\nVERDICT=%s\n' "$SC_F_REASON" "${SC_F_VERDICT:-REFUSED}"
  sc_step plan FAIL "plan-refused reason=$SC_F_REASON exit=$rc"
  exit "$rc"
fi
if [ "$FIRST" = '{' ] && [ "$rc" -ne 2 ]; then sc_py archive_policy report --plan "$PLAN" >"$REPORT" || true; cat "$REPORT"; fi
case "$rc" in
  0) [ "$FIRST" = '{' ] || { sc_step plan FAIL plan-not-json; exit 1; } ;;
  4) [ "$FIRST" = '{' ] || { [ -s "$PLAN" ] && cat "$PLAN" >&2; sc_step plan FAIL "plan-unreadable exit=4"; exit 4; }
    sc_step plan FAIL "refused-paths-present"; exit 4 ;;
  *) [ -s "$PLAN" ] && cat "$PLAN" >&2; sc_step plan FAIL "exit=$rc"; exit "$rc" ;;
esac
sc_facts "$REPORT" VERDICT MISSING_REQUIRED FILES LABEL
SC_LABEL=$SC_F_LABEL
case "$SC_LABEL" in DRY_RUN | LOCAL_FIXTURE | REAL_INTEGRATED) ;; *) sc_step plan FAIL label-unreadable; exit 1 ;; esac
sc_step plan OK "files=$SC_F_FILES missing-required=$SC_F_MISSING_REQUIRED label=$SC_LABEL"
if [ "$PLAN_ONLY" = true ]; then
  sc_step copy SKIP-NOT-ALLOWED plan-only
  [ "$SC_F_MISSING_REQUIRED" = 0 ] || exit 3
  exit 0
fi

sc_step source START
HEAD=$(sc_git_head) || { sc_step source FAIL git; exit 1; }
DIRTY=$(sc_git_dirty)
CREATED=$(sc_now)
sc_step source OK "commit=$HEAD dirty=$DIRTY"

sc_step create START
ARCHIVE_ID=archive-$(sc_stamp)-${HEAD:0:12}
OUT=$(sc_py repo_gates evidence-dir --repo-root "$SC_ROOT" --path "${DEST%/}/$ARCHIVE_ID" --operator true) || {
  rc=$?; printf '%s\n' "$OUT"; sc_step create FAIL dest-refused; exit "$rc"
}
ADIR=$(printf '%s\n' "$OUT" | sed -n 's/^EVIDENCE_DIR=//p')
mkdir -p -- "$(dirname -- "$ADIR")"
mkdir -m 700 -- "$ADIR" || { sc_step create FAIL exists; exit 4; }
# SC_RUN_DIR stays unset: step markers are not written into the archive, whose file set is fixed.
sc_evidence_file "$ADIR/ARCHIVE.txt"
{
  printf 'archive-id: %s\nsource-commit: %s\nsource-dirty: %s\ncreated-at: %s\n' "$ARCHIVE_ID" "$HEAD" "$DIRTY" "$CREATED"
  grep -E '^(MISSING|REFUSED) ' "$REPORT" || true
} >>"$ADIR/ARCHIVE.txt"
sc_step create OK "dir=$ADIR"

sc_step copy START
sc_py archive_policy copy-list --plan "$PLAN" >"$PRIV/copy.lst" || { sc_step copy FAIL copy-list; exit 1; }
n=0
while IFS= read -r -d '' src && IFS= read -r -d '' dst; do
  mkdir -p -m 700 -- "$(dirname -- "$ADIR/$dst")"
  sc_copy_new "$src" "$ADIR/$dst" --keep-times || { sc_step copy FAIL "copy-failed"; exit 1; }
  n=$((n + 1))
done <"$PRIV/copy.lst"
sc_step copy OK "files=$n"

sc_step provenance START
(set -o noclobber; sc_py archive_policy provenance --plan "$PLAN" --archive-id "$ARCHIVE_ID" --commit "$HEAD" --dirty "$DIRTY" \
  --created-at "$CREATED" --label "$SC_LABEL" >"$ADIR/PROVENANCE.json") || { sc_step provenance FAIL; exit 1; }
(set -o noclobber; sc_py archive_policy sums --dir "$ADIR" --label "$SC_LABEL" >"$ADIR/SHA256SUMS") || { sc_step provenance FAIL sums; exit 1; }
sc_step provenance OK

sc_step verify START
rc=0
sc_py archive_policy verify --dir "$ADIR" || rc=$?
[ "$rc" -eq 0 ] || { sc_step verify FAIL "exit=$rc"; exit 1; }
sc_step verify OK "archive=$ADIR"

if [ "$SC_F_MISSING_REQUIRED" != 0 ]; then
  sc_step finish PENDING "exit=3 required-evidence-missing=$SC_F_MISSING_REQUIRED archive=$ADIR"
  exit 3
fi
sc_step finish OK "exit=0 archive=$ADIR"
exit 0
