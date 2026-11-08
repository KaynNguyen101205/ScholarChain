#!/bin/bash
# 4K-POST-DSE-8 dataset-suite runner. Usage: run-suite.sh <label> [unittest discover pattern]. G-1: refuse to start if another
# sbt or dataset suite runs (this script's own pid excluded).
L=/home/namkhanh/ScholarChain/datasets/target/4k-post/dse8; T="$1"; PAT="${2:-test*.py}"
cd /home/namkhanh/ScholarChain || exit 90
{ date -u +%FT%TZ; M=$(pgrep -af 'sbt-launch|xsbt.boot|sbt\.ForkMain|unittest discover' | grep -v "^$$ "); if [ -n "$M" ]; then echo "G-1 BLOCK:"; echo "$M" | cut -c1-300; else echo "G-1: no sbt or dataset suite running"; fi; } > "$L/g1-suite-$T.txt"
grep -q 'G-1 BLOCK' "$L/g1-suite-$T.txt" && exit 91
sha256sum datasets/acquisition-orders/orcid-works-anchor-2026-11-06.yaml datasets/dataset-manifest.yaml datasets/scripts/validate_manifest.py > "$L/suite-$T.tree-state.txt"
python3 -I -B -m unittest discover -s datasets/tests -p "$PAT" > "$L/suite-$T.out.txt" 2>&1; echo $? > "$L/suite-$T.exit.txt"
date -u +%FT%TZ >> "$L/suite-$T.exit.txt"
