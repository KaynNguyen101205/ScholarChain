#!/bin/bash
# 4K-VAL-DSE-5 final gate (dataset-engineer). Offline only. Order per the work order item 4: suite, validator, cohort, capture --plan.
# G-1 is checked before the suite. Logs go to datasets/target/4k-val/dse5/final/. No __pycache__ is written (-B).
cd /home/namkhanh/ScholarChain || exit 90
L=/home/namkhanh/ScholarChain/datasets/target/4k-val/dse5
O=$L/final
mkdir -p "$O"
FILES="datasets/scripts/validate_manifest.py datasets/schemas/manifest-schema.md datasets/dataset-manifest.yaml datasets/tests/test_orcid_anchor_validator.py datasets/tests/test_orcid_anchor_batch.py datasets/tests/orcid_anchor_fixtures.py datasets/tests/test_orcid_works_pilot.py datasets/tests/test_crossref_cohort_validator.py datasets/acquisition-orders/orcid-works-anchor-2026-11-06.yaml datasets/scripts/capture_orcid_anchor_batch.py datasets/scripts/select_orcid_anchor_cohort.py datasets/scripts/project_orcid_anchor.py"
sha256sum $FILES > "$O/final-tree.sha256"
{ date -u +%FT%TZ; pgrep -fa '[s]bt-launch|[x]sbt.boot|[s]bt\.ForkMain'; echo "pgrep exit $?"; } > "$O/g1.txt"
if pgrep -f '[s]bt-launch|[x]sbt.boot|[s]bt\.ForkMain' >/dev/null; then echo "G-1: sbt running; wait 60 s and retry" >> "$O/g1.txt"; exit 91; fi
python3 -I -B -m unittest discover -s datasets/tests > "$O/dataset-suite.out.txt" 2>&1; echo $? > "$O/dataset-suite.exit.txt"
python3 -I -B datasets/scripts/validate_manifest.py > "$O/validate-manifest.out.txt" 2>&1; echo $? > "$O/validate-manifest.exit.txt"
diff docs/agent-runs/phase-04/phase-4k/gates/check-package-r2/validate-manifest.out.txt "$O/validate-manifest.out.txt" > "$O/validate-manifest.vs-r2.diff.txt"; echo "diff exit $?" >> "$O/validate-manifest.vs-r2.diff.txt"
python3 -I -B datasets/scripts/select_orcid_anchor_cohort.py > "$O/cohort.out.txt" 2>&1; echo $? > "$O/cohort.exit.txt"
python3 -I -B datasets/scripts/capture_orcid_anchor_batch.py --plan > "$O/capture-plan.out.txt" 2>&1; echo $? > "$O/capture-plan.exit.txt"
diff docs/agent-runs/phase-04/phase-4k/gates/check-package-r2/capture-plan.out.txt "$O/capture-plan.out.txt" > "$O/capture-plan.vs-r2.diff.txt"; echo "diff exit $?" >> "$O/capture-plan.vs-r2.diff.txt"
sha256sum -c "$O/final-tree.sha256" > "$O/final-tree.post.check.txt" 2>&1; echo "post-check exit $?" >> "$O/final-tree.post.check.txt"
{
  echo "dataset suite exit $(cat $O/dataset-suite.exit.txt): $(grep -E '^(Ran|OK|FAILED)' $O/dataset-suite.out.txt | tr '\n' ' ')"
  echo "validator exit $(cat $O/validate-manifest.exit.txt): $(head -1 $O/validate-manifest.out.txt); vs r2: $(tail -1 $O/validate-manifest.vs-r2.diff.txt), $(grep -c '^>' $O/validate-manifest.vs-r2.diff.txt) added, $(grep -c '^<' $O/validate-manifest.vs-r2.diff.txt) removed"
  echo "cohort exit $(cat $O/cohort.exit.txt): $(tail -1 $O/cohort.out.txt | cut -c1-120)"
  echo "capture --plan exit $(cat $O/capture-plan.exit.txt): DRAFT lines $(grep -c DRAFT $O/capture-plan.out.txt); vs r2 $(tail -1 $O/capture-plan.vs-r2.diff.txt)"
  tail -1 "$O/final-tree.post.check.txt"
  echo "__pycache__ under datasets: $(find datasets/scripts datasets/tests -name __pycache__ | wc -l)"
} > "$O/summary.txt"
cat "$O/summary.txt"
