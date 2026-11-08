#!/bin/bash
# 4K ORCID package gate on the pinned tree: dataset suite, validator, then sbt check alone (G-1).
cd /home/namkhanh/ScholarChain || exit 90
G=docs/agent-runs/phase-04/phase-4k/gates; O=$G/check-package-r1; mkdir -p "$O"
if pgrep -f 'sbt-launch|xsbt.boot|sbt\.ForkMain|unittest discover' >/dev/null; then echo "G-1: another sbt or dataset suite is running" > "$O/preflight.txt"; exit 91; fi
echo "no other sbt or dataset suite" > "$O/preflight.txt"
sha256sum -c "$G/tree.4k-package-r1.sha256" > "$O/tree.pre.check.txt" 2>&1; echo "pre-check exit $?" >> "$O/tree.pre.check.txt"
sha256sum -c "$G/delta-4k-cumulative-r1.sha256" > "$O/delta.check.txt" 2>&1; echo "exit $?" >> "$O/delta.check.txt"
sha256sum -c "$G/../../phase-4j/gates/4j-d/fixture-copy.sha256" > "$O/fixtures.check.txt" 2>&1; echo "exit $?" >> "$O/fixtures.check.txt"
python3 -I -B -m unittest discover -s datasets/tests > "$O/dataset-suite.out.txt" 2>&1; echo $? > "$O/dataset-suite.exit.txt"
python3 -I -B datasets/scripts/validate_manifest.py > "$O/validate-manifest.out.txt" 2>&1; echo $? > "$O/validate-manifest.exit.txt"
python3 -I -B datasets/scripts/select_orcid_anchor_cohort.py > "$O/cohort.out.txt" 2>&1; echo $? > "$O/cohort.exit.txt"
python3 -I -B datasets/scripts/capture_orcid_anchor_batch.py --plan > "$O/capture-plan.out.txt" 2>&1; echo $? > "$O/capture-plan.exit.txt"
date -u +%FT%TZ > "$O/start.txt"
SBT_TIMEOUT=3600 docs/agent-runs/phase-04/phase-4b1/tools/offline-sbt.sh check > "$O/check.out.txt" 2>&1
echo $? > "$O/check.exit.txt"; date -u +%FT%TZ > "$O/end.txt"
sha256sum -c "$G/tree.4k-package-r1.sha256" > "$O/tree.post.check.txt" 2>&1; echo "post-check exit $?" >> "$O/tree.post.check.txt"
{ echo "sbt check exit $(cat $O/check.exit.txt)"; echo "*** FAILED count: $(grep -c '\*\*\* FAILED' $O/check.out.txt)"; grep 'markTestRun:' "$O/check.out.txt"; echo "CANCELED lines: $(grep -c 'CANCELED' $O/check.out.txt)"; grep 'CANCELED' "$O/check.out.txt" | sed 's/^/  /'; echo "HADOOP-WALK-VANISHED lines: $(grep -c HADOOP-WALK-VANISHED $O/check.out.txt)"; echo "dataset suite exit $(cat $O/dataset-suite.exit.txt): $(grep -E '^(Ran|OK|FAILED)' $O/dataset-suite.out.txt | tr '\n' ' ')"; echo "validator exit $(cat $O/validate-manifest.exit.txt): $(grep -c . $O/validate-manifest.out.txt) lines"; echo "cohort exit $(cat $O/cohort.exit.txt): $(tail -1 $O/cohort.out.txt | cut -c1-160)"; echo "capture --plan exit $(cat $O/capture-plan.exit.txt): $(tail -1 $O/capture-plan.out.txt | cut -c1-160)"; tail -1 "$O/tree.pre.check.txt"; tail -1 "$O/tree.post.check.txt"; echo "delta $(tail -1 $O/delta.check.txt), not OK $(grep -vc ': OK$' $O/delta.check.txt)"; echo "fixtures $(tail -1 $O/fixtures.check.txt), OK $(grep -c ': OK$' $O/fixtures.check.txt)"; } > "$O/check.summary.txt"
