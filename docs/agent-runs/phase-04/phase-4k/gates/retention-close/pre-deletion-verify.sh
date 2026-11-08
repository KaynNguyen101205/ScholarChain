#!/bin/bash
# Order 20 item 1: before deleting anything, verify the Git-safe D-1 receipt and
# the registered projection and sidecar against their pins. Reads tracked or
# Git-safe files only. It does not list, traverse or read anything under
# datasets/cache. Output: PASS or FAIL lines only.
cd /home/namkhanh/ScholarChain || exit 90
G=docs/agent-runs/phase-04/phase-4k/gates; O=$G/retention-close
{
  echo "HEAD $(git rev-parse HEAD)"
  echo "staged entries: $(git diff --cached --name-only | wc -l)"
  (cd docs/agent-runs/phase-04/phase-4k && sha256sum -c gates/j02-d1-handoff.sha256) > "$O/receipt-pin.check.txt" 2>&1
  echo "record 19 handoff pin (incl. gates/d1-run receipt): exit $?, not OK $(grep -vc ': OK$' "$O/receipt-pin.check.txt")"
  echo "D-1 run exit file: $(cat $G/d1-run/d1-run.exit.txt)"
  echo "D-1 result line present: $(grep -cx 'RESULT D-1 MATCH' $G/d1-run/d1-run.stdout.txt)"
  printf '%s\n' \
    "5613beff2dc6c2b265f86b87ac9cf1795f73f7bdfd20e084de674ce77074219a  datasets/samples/orcid-anchor/orcid-works-anchor-2026-11-06-b1.record-01.projection.json" \
    "eea61650ef65df8d3c5d3e57a5dae8ea86578784735051ae9eaad561816fc1d6  datasets/samples/orcid-anchor/orcid-works-anchor-2026-11-06-b1.projection.sidecar.json" \
    | sha256sum -c > "$O/registered-fixture.check.txt" 2>&1
  echo "registered projection and sidecar: exit $?, not OK $(grep -vc ': OK$' "$O/registered-fixture.check.txt")"
  echo "projection in index (expected: untracked new sample, present on disk): $(git ls-files --error-unmatch datasets/samples/orcid-anchor/orcid-works-anchor-2026-11-06-b1.record-01.projection.json >/dev/null 2>&1 && echo tracked || echo untracked-new-sample)"
  sha256sum -c "$G/tree.4k-package-r9.sha256" > "$O/tree-r9.check.txt" 2>&1
  echo "r9 tree pin: exit $?, mismatches $(grep -vc ': OK$' "$O/tree-r9.check.txt")"
} > "$O/pre-deletion-verify.txt" 2>&1
cat "$O/pre-deletion-verify.txt"
