#!/bin/bash
# 4K-POST-DSE-8 step 5 gates. Usage: run-gates.sh <label>. Offline. Never lists or traverses datasets/cache.
L=/home/namkhanh/ScholarChain/datasets/target/4k-post/dse8; T="$1"; O="$L/gates-$T"; mkdir -p "$O"
cd /home/namkhanh/ScholarChain || exit 90
G=docs/agent-runs/phase-04/phase-4k/gates
{ date -u +%FT%TZ; M=$(pgrep -af 'sbt-launch|xsbt.boot|sbt\.ForkMain|unittest discover' | grep -v "^$$ "); if [ -n "$M" ]; then echo "G-1 BLOCK:"; echo "$M" | cut -c1-300; else echo "G-1: no sbt or dataset suite running"; fi; } > "$O/preflight.txt"
grep -q 'G-1 BLOCK' "$O/preflight.txt" && exit 91
CHANGED="datasets/scripts/validate_manifest.py datasets/scripts/project_orcid_anchor.py datasets/tests/orcid_anchor_fixtures.py datasets/tests/test_orcid_anchor_validator.py datasets/tests/test_orcid_anchor_capture_verdict.py datasets/tests/test_orcid_anchor_batch.py datasets/tests/test_orcid_anchor_post_run.py datasets/tests/dataset_test_support.py datasets/tests/test_closure_regressions.py datasets/tests/test_orcid_sample.py datasets/tests/test_api_samples.py datasets/tests/test_crossref_cohort_validator.py"
python3 -I -B -c "import ast,sys
for p in sys.argv[1:]:
    ast.parse(open(p, encoding='utf-8').read(), p); print('ast.parse OK', p)" $CHANGED > "$O/ast.txt" 2>&1; echo "exit $?" >> "$O/ast.txt"
sha256sum $CHANGED datasets/dataset-manifest.yaml datasets/acquisition-orders/orcid-works-anchor-2026-11-06.yaml datasets/schemas/manifest-schema.md datasets/samples/README.md datasets/LICENSES.md datasets/samples/orcid-anchor/orcid-works-anchor-2026-11-06-b1.record-01.projection.json datasets/samples/orcid-anchor/orcid-works-anchor-2026-11-06-b1.projection.sidecar.json > "$O/changed-files.sha256"
python3 -I -B -m unittest discover -s datasets/tests > "$O/dataset-suite.out.txt" 2>&1; echo $? > "$O/dataset-suite.exit.txt"; date -u +%FT%TZ >> "$O/dataset-suite.exit.txt"
python3 -I -B datasets/scripts/validate_manifest.py > "$O/validate-manifest.out.txt" 2>&1; echo $? > "$O/validate-manifest.exit.txt"
diff "$G/check-package-r5/validate-manifest.out.txt" "$O/validate-manifest.out.txt" > "$O/validator-diff-vs-r5.txt"; echo "diff exit $?" >> "$O/validator-diff-vs-r5.txt"
python3 -I -B datasets/scripts/select_orcid_anchor_cohort.py > "$O/cohort.out.txt" 2>&1; echo $? > "$O/cohort.exit.txt"
python3 -I -B datasets/scripts/capture_orcid_anchor_batch.py --plan > "$O/capture-plan.out.txt" 2> "$O/capture-plan.err.txt"; echo $? > "$O/capture-plan.exit.txt"
sha256sum -c "$G/tree.4k-package-r5.sha256" > "$O/tree-r5.check.txt" 2>&1; echo "exit $?" >> "$O/tree-r5.check.txt"
ls -d datasets/scripts/__pycache__ datasets/tests/__pycache__ > "$O/pycache.txt" 2>&1; echo "exit $? (2 = none)" >> "$O/pycache.txt"
cmp -s datasets/samples/orcid-anchor/orcid-works-anchor-2026-11-06-b1.record-01.projection.json "$L/staging/record-01.projection.json"; echo "fixture vs staging cmp $?" > "$O/fixture-vs-staging.txt"
cmp -s datasets/samples/orcid-anchor/orcid-works-anchor-2026-11-06-b1.projection.sidecar.json "$L/staging/projection.sidecar.json"; echo "sidecar vs staging cmp $?" >> "$O/fixture-vs-staging.txt"
{ echo "dataset suite exit $(head -1 $O/dataset-suite.exit.txt): $(grep -E '^(Ran|OK|FAILED)' $O/dataset-suite.out.txt | tr '\n' ' ')"
  echo "validator exit $(cat $O/validate-manifest.exit.txt); $(grep -m1 'STRUCTURAL VALIDITY' $O/validate-manifest.out.txt); batch: $(grep -A1 'ORCID ANCHOR BATCH EXECUTABILITY' $O/validate-manifest.out.txt | tail -1 | sed 's/^ *//'); vs r5: $(grep -c '^>' $O/validator-diff-vs-r5.txt) added, $(grep -c '^<' $O/validator-diff-vs-r5.txt) removed"
  echo "cohort exit $(cat $O/cohort.exit.txt): $(tail -1 $O/cohort.out.txt | cut -c1-160)"
  echo "capture --plan exit $(cat $O/capture-plan.exit.txt), stderr bytes $(wc -c < $O/capture-plan.err.txt), refusal lines: $(grep -c '^  - ' $O/capture-plan.out.txt)"
  echo "tree r5: $(tail -1 $O/tree-r5.check.txt); FAILED paths: $(grep -c 'FAILED$' $O/tree-r5.check.txt); outside datasets/: $(grep 'FAILED$' $O/tree-r5.check.txt | grep -vc '^datasets/')"
  echo "ast: $(grep -c 'ast.parse OK' $O/ast.txt) OK, $(tail -1 $O/ast.txt)"
  echo "pycache: $(tail -1 $O/pycache.txt)"; cat "$O/fixture-vs-staging.txt"; } > "$O/summary.txt"
