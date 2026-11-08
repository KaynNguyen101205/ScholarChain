#!/bin/bash
# 4K Order A integrated gate on the r9 pinned tree (after F1/F2/F3/F5).
#
# Rule G-1: sbt must run alone. The preflight refuses to start if another sbt
# or a dataset suite is already running, and the dataset checks below finish
# before sbt starts.
#
# Checks, in order:
#   1. pin checks: tree, the frozen claim expectation, the fixtures, and the
#      registered fixture and sidecar;
#   2. the expected-claims tool in --check mode;
#   3. dataset suite, validator, cohort check, capture --plan;
#   4. sbt check, run alone;
#   5. a tree post-check and a one-file summary.
cd /home/namkhanh/ScholarChain || exit 90
G=docs/agent-runs/phase-04/phase-4k/gates; O=$G/check-j02-r9; mkdir -p "$O"

if pgrep -f 'sbt-launch|xsbt.boot|sbt\.ForkMain|unittest discover' >/dev/null; then
  echo "G-1: another sbt or dataset suite is running" > "$O/preflight.txt"; exit 91
fi
echo "no other sbt or dataset suite" > "$O/preflight.txt"

# 1. Pin checks before any test runs.
sha256sum -c "$G/tree.4k-package-r9.sha256" > "$O/tree.pre.check.txt" 2>&1; echo "pre-check exit $?" >> "$O/tree.pre.check.txt"
sha256sum -c tests/contracts/src/test/resources/contracts/orcid-work-claims.expected.sha256 > "$O/expected-pins.check.txt" 2>&1; echo "exit $?" >> "$O/expected-pins.check.txt"
sha256sum -c "$G/../../phase-4j/gates/4j-d/fixture-copy.sha256" > "$O/fixtures.check.txt" 2>&1; echo "exit $?" >> "$O/fixtures.check.txt"
printf '%s\n' "5613beff2dc6c2b265f86b87ac9cf1795f73f7bdfd20e084de674ce77074219a  datasets/samples/orcid-anchor/orcid-works-anchor-2026-11-06-b1.record-01.projection.json" "eea61650ef65df8d3c5d3e57a5dae8ea86578784735051ae9eaad561816fc1d6  datasets/samples/orcid-anchor/orcid-works-anchor-2026-11-06-b1.projection.sidecar.json" | sha256sum -c > "$O/registered-fixture.check.txt" 2>&1; echo "exit $?" >> "$O/registered-fixture.check.txt"

# 2. The frozen claim expectation must still recompute byte for byte.
python3 -I -B tests/contracts/tools/expected_orcid_claims.py --check > "$O/expected-claims.check.txt" 2>&1; echo "exit $?" >> "$O/expected-claims.check.txt"

# 3. Dataset-side checks, before sbt so the two never overlap.
python3 -I -B -m unittest discover -s datasets/tests > "$O/dataset-suite.out.txt" 2>&1; echo $? > "$O/dataset-suite.exit.txt"
python3 -I -B datasets/scripts/validate_manifest.py > "$O/validate-manifest.out.txt" 2>&1; echo $? > "$O/validate-manifest.exit.txt"
python3 -I -B datasets/scripts/select_orcid_anchor_cohort.py > "$O/cohort.out.txt" 2>&1; echo $? > "$O/cohort.exit.txt"
python3 -I -B datasets/scripts/capture_orcid_anchor_batch.py --plan > "$O/capture-plan.out.txt" 2>&1; echo $? > "$O/capture-plan.exit.txt"
python3 -I -B datasets/scripts/count_orcid_anchor_pairs.py > "$O/pairs.out.txt" 2>&1; echo $? > "$O/pairs.exit.txt"

# 4. sbt check, alone.
date -u +%FT%TZ > "$O/start.txt"
SBT_TIMEOUT=3600 docs/agent-runs/phase-04/phase-4b1/tools/offline-sbt.sh check > "$O/check.out.txt" 2>&1
echo $? > "$O/check.exit.txt"; date -u +%FT%TZ > "$O/end.txt"

# 5. Tree post-check and summary.
sha256sum -c "$G/tree.4k-package-r9.sha256" > "$O/tree.post.check.txt" 2>&1; echo "post-check exit $?" >> "$O/tree.post.check.txt"
{ echo "sbt check exit $(cat $O/check.exit.txt)"
  echo "*** FAILED count: $(grep -c '\*\*\* FAILED' $O/check.out.txt)"
  grep 'markTestRun:' "$O/check.out.txt"
  echo "CANCELED lines: $(grep -c 'CANCELED' $O/check.out.txt)"
  grep 'CANCELED' "$O/check.out.txt" | sed 's/^/  /'
  echo "dataset suite exit $(cat $O/dataset-suite.exit.txt): $(grep -E '^(Ran|OK|FAILED)' $O/dataset-suite.out.txt | tr '\n' ' ')"
  echo "validator exit $(cat $O/validate-manifest.exit.txt); $(grep -m1 'STRUCTURAL VALIDITY' $O/validate-manifest.out.txt); $(grep 'orcid-works-anchor-2026-11-06-b1:' $O/validate-manifest.out.txt | head -1)"
  echo "cohort exit $(cat $O/cohort.exit.txt): $(tail -1 $O/cohort.out.txt | cut -c1-100)"
  echo "plan exit $(cat $O/capture-plan.exit.txt): $(grep -c 'EXECUTED or CONSUMED' $O/capture-plan.out.txt) consumed lines"
  echo "pairs exit $(cat $O/pairs.exit.txt): $(tr '\n' ' ' < $O/pairs.out.txt | cut -c1-200)"
  echo "expected-claims check: $(tail -2 $O/expected-claims.check.txt | tr '\n' ' ')"
  echo "expected pins: $(tail -1 $O/expected-pins.check.txt), not OK $(grep -vc ': OK$' $O/expected-pins.check.txt)"
  echo "registered fixture: $(tail -1 $O/registered-fixture.check.txt)"
  tail -1 "$O/tree.pre.check.txt"; tail -1 "$O/tree.post.check.txt"
  echo "fixtures $(tail -1 $O/fixtures.check.txt), OK $(grep -c ': OK$' $O/fixtures.check.txt)"
  echo "__pycache__: $(ls -d datasets/scripts/__pycache__ datasets/tests/__pycache__ tests/contracts/tools/__pycache__ 2>/dev/null | wc -l)"; } > "$O/check.summary.txt"
