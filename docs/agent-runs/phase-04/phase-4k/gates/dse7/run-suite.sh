#!/bin/bash
# 4K-ISSUE-DSE-7 dataset-suite runner. Usage: run-suite.sh <label>. G-1: refuse to start if another sbt or dataset suite runs.
L=/home/namkhanh/ScholarChain/datasets/target/4k-issue/dse7; T="$1"
cd /home/namkhanh/ScholarChain || exit 90
{ date -u +%FT%TZ; M=$(pgrep -af 'sbt-launch|xsbt.boot|sbt\.ForkMain|unittest discover' | grep -v "^$$ "); if [ -n "$M" ]; then echo "G-1 BLOCK:"; echo "$M" | cut -c1-300; else echo "no sbt or dataset suite running"; fi; } > "$L/g1-suite-$T.txt"
grep -q 'G-1 BLOCK' "$L/g1-suite-$T.txt" && exit 91
sha256sum datasets/acquisition-orders/orcid-works-anchor-2026-11-06.yaml datasets/dataset-manifest.yaml > "$L/suite-$T.tree-state.txt"
python3 -I -B -m unittest discover -s datasets/tests > "$L/suite-$T.out.txt" 2>&1; echo $? > "$L/suite-$T.exit.txt"
date -u +%FT%TZ >> "$L/suite-$T.exit.txt"
