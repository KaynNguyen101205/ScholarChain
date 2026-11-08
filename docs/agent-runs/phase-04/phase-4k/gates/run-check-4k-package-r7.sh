#!/bin/bash
# 4K ORCID package, gate r7 (post-run, after F1-F4).
# Since r1, only files under datasets/ have changed (validator, manifest, schema, tests and order). No sbt input changed,
# so the r1 sbt check is reused. This script reruns the dataset-side checks on the final pinned tree.
# G-1: refuse to start if another sbt or dataset suite is running.
cd /home/namkhanh/ScholarChain || exit 90
G=docs/agent-runs/phase-04/phase-4k/gates; O=$G/check-package-r7; mkdir -p "$O"
if pgrep -f 'sbt-launch|xsbt.boot|sbt\.ForkMain|unittest discover' >/dev/null; then echo "G-1: another sbt or dataset suite is running" > "$O/preflight.txt"; exit 91; fi
echo "no other sbt or dataset suite" > "$O/preflight.txt"
diff "$G/tree.4k-package-r1.sha256" "$G/tree.4k-package-r7.sha256" > "$O/tree-r1-vs-r7.diff.txt"; echo "diff exit $?" >> "$O/tree-r1-vs-r7.diff.txt"
sha256sum -c "$G/tree.4k-package-r7.sha256" > "$O/tree.pre.check.txt" 2>&1; echo "pre-check exit $?" >> "$O/tree.pre.check.txt"
sha256sum -c "$G/delta-4k-cumulative-r7.sha256" > "$O/delta.check.txt" 2>&1; echo "exit $?" >> "$O/delta.check.txt"
sha256sum -c "$G/../../phase-4j/gates/4j-d/fixture-copy.sha256" > "$O/fixtures.check.txt" 2>&1; echo "exit $?" >> "$O/fixtures.check.txt"
python3 -I -B -m unittest discover -s datasets/tests > "$O/dataset-suite.out.txt" 2>&1; echo $? > "$O/dataset-suite.exit.txt"
python3 -I -B datasets/scripts/validate_manifest.py > "$O/validate-manifest.out.txt" 2>&1; echo $? > "$O/validate-manifest.exit.txt"
diff "$G/check-package-r6/validate-manifest.out.txt" "$O/validate-manifest.out.txt" > "$O/validator-diff-vs-r2.txt"; echo "diff exit $?" >> "$O/validator-diff-vs-r2.txt"
python3 -I -B datasets/scripts/select_orcid_anchor_cohort.py > "$O/cohort.out.txt" 2>&1; echo $? > "$O/cohort.exit.txt"
python3 -I -B datasets/scripts/capture_orcid_anchor_batch.py --plan > "$O/capture-plan.out.txt" 2>&1; echo $? > "$O/capture-plan.exit.txt"
sha256sum -c "$G/tree.4k-package-r7.sha256" > "$O/tree.post.check.txt" 2>&1; echo "post-check exit $?" >> "$O/tree.post.check.txt"
{ echo "r1 sbt check reused: $(head -2 $G/check-package-r1/check.summary.txt | tr '\n' ' ')"
  echo "tree r1 vs r7: changed paths outside datasets/: $(grep '^[<>]' $O/tree-r1-vs-r7.diff.txt | awk '{print $3}' | grep -vc '^datasets/')"
  echo "dataset suite exit $(cat $O/dataset-suite.exit.txt): $(grep -E '^(Ran|OK|FAILED)' $O/dataset-suite.out.txt | tr '\n' ' ')"
  echo "validator exit $(cat $O/validate-manifest.exit.txt); $(grep -m1 'STRUCTURAL VALIDITY' $O/validate-manifest.out.txt); vs r6: $(grep -c '^>' $O/validator-diff-vs-r2.txt) added, $(grep -c '^<' $O/validator-diff-vs-r2.txt) removed"
  grep '^>' "$O/validator-diff-vs-r2.txt" | cut -c1-140 | sed 's/^/  /'
  echo "cohort exit $(cat $O/cohort.exit.txt): $(tail -1 $O/cohort.out.txt | cut -c1-120)"
  echo "capture --plan exit $(cat $O/capture-plan.exit.txt): DRAFT lines $(grep -c 'DRAFT' $O/capture-plan.out.txt); not-ISSUED lines $(grep -c 'not ISSUED' $O/capture-plan.out.txt)"
  tail -1 "$O/tree.pre.check.txt"; tail -1 "$O/tree.post.check.txt"
  echo "delta $(tail -1 $O/delta.check.txt), OK $(grep -c ': OK$' $O/delta.check.txt)"
  echo "fixtures $(tail -1 $O/fixtures.check.txt), OK $(grep -c ': OK$' $O/fixtures.check.txt)"
  echo "__pycache__ under datasets/scripts or datasets/tests: $(ls -d datasets/scripts/__pycache__ datasets/tests/__pycache__ 2>/dev/null | wc -l)"; } > "$O/check.summary.txt"
