#!/bin/bash
# 4K ORCID package r2 gate. Only the DRAFT order text changed since r1 (tree diff: one path), so the r1 sbt check is reused.
# This reruns the dataset-side checks on the final pinned tree (G-1: nothing else running).
cd /home/namkhanh/ScholarChain || exit 90
G=docs/agent-runs/phase-04/phase-4k/gates; O=$G/check-package-r2; mkdir -p "$O"
if pgrep -f 'sbt-launch|xsbt.boot|sbt\.ForkMain|unittest discover' >/dev/null; then echo "G-1: another sbt or dataset suite is running" > "$O/preflight.txt"; exit 91; fi
echo "no other sbt or dataset suite" > "$O/preflight.txt"
diff "$G/tree.4k-package-r1.sha256" "$G/tree.4k-package-r2.sha256" > "$O/tree-r1-vs-r2.diff.txt"; echo "diff exit $?" >> "$O/tree-r1-vs-r2.diff.txt"
sha256sum -c "$G/tree.4k-package-r2.sha256" > "$O/tree.pre.check.txt" 2>&1; echo "pre-check exit $?" >> "$O/tree.pre.check.txt"
sha256sum -c "$G/delta-4k-cumulative-r2.sha256" > "$O/delta.check.txt" 2>&1; echo "exit $?" >> "$O/delta.check.txt"
sha256sum -c "$G/../../phase-4j/gates/4j-d/fixture-copy.sha256" > "$O/fixtures.check.txt" 2>&1; echo "exit $?" >> "$O/fixtures.check.txt"
python3 -I -B -m unittest discover -s datasets/tests > "$O/dataset-suite.out.txt" 2>&1; echo $? > "$O/dataset-suite.exit.txt"
python3 -I -B datasets/scripts/validate_manifest.py > "$O/validate-manifest.out.txt" 2>&1; echo $? > "$O/validate-manifest.exit.txt"
cmp "$O/validate-manifest.out.txt" "$G/check-package-r1/validate-manifest.out.txt" > "$O/validator-cmp-r1.txt" 2>&1; echo "cmp exit $?" >> "$O/validator-cmp-r1.txt"
python3 -I -B datasets/scripts/select_orcid_anchor_cohort.py > "$O/cohort.out.txt" 2>&1; echo $? > "$O/cohort.exit.txt"
python3 -I -B datasets/scripts/capture_orcid_anchor_batch.py --plan > "$O/capture-plan.out.txt" 2>&1; echo $? > "$O/capture-plan.exit.txt"
sha256sum -c "$G/tree.4k-package-r2.sha256" > "$O/tree.post.check.txt" 2>&1; echo "post-check exit $?" >> "$O/tree.post.check.txt"
{ echo "r1 sbt check reused: $(head -2 $G/check-package-r1/check.summary.txt | tr '\n' ' ')"; echo "tree r1 vs r2: $(grep -c '^[<>]' $O/tree-r1-vs-r2.diff.txt) changed lines (order only: $(grep -c 'orcid-works-anchor-2026-11-06.yaml' $O/tree-r1-vs-r2.diff.txt))"; echo "dataset suite exit $(cat $O/dataset-suite.exit.txt): $(grep -E '^(Ran|OK|FAILED)' $O/dataset-suite.out.txt | tr '\n' ' ')"; echo "validator exit $(cat $O/validate-manifest.exit.txt); $(tail -1 $O/validator-cmp-r1.txt) vs r1"; echo "cohort exit $(cat $O/cohort.exit.txt): $(tail -1 $O/cohort.out.txt | cut -c1-120)"; echo "capture --plan exit $(cat $O/capture-plan.exit.txt): DRAFT refusal lines $(grep -c "DRAFT" $O/capture-plan.out.txt)"; tail -1 "$O/tree.pre.check.txt"; tail -1 "$O/tree.post.check.txt"; echo "delta $(tail -1 $O/delta.check.txt), OK $(grep -c ': OK$' $O/delta.check.txt)"; echo "fixtures $(tail -1 $O/fixtures.check.txt), OK $(grep -c ': OK$' $O/fixtures.check.txt)"; echo "__pycache__ under datasets/scripts: $([ -e datasets/scripts/__pycache__ ] && echo PRESENT || echo absent)"; } > "$O/check.summary.txt"
