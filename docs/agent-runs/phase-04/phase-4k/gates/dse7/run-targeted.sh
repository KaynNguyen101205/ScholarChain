#!/bin/bash
# 4K-ISSUE-DSE-7 targeted runner. Usage: run-targeted.sh <label> <pattern>. G-1 first.
L=/home/namkhanh/ScholarChain/datasets/target/4k-issue/dse7; T="$1"; P="$2"
cd /home/namkhanh/ScholarChain || exit 90
{ date -u +%FT%TZ; M=$(pgrep -af 'sbt-launch|xsbt.boot|sbt\.ForkMain|unittest discover' | grep -v "^$$ "); if [ -n "$M" ]; then echo "G-1 BLOCK:"; echo "$M" | cut -c1-300; else echo "no sbt or dataset suite running"; fi; } > "$L/g1-targeted-$T.txt"
grep -q 'G-1 BLOCK' "$L/g1-targeted-$T.txt" && { echo G-1 BLOCK; exit 91; }
python3 -I -B -m unittest discover -s datasets/tests -p "$P" > "$L/targeted-$T.out.txt" 2>&1; echo $? > "$L/targeted-$T.exit.txt"
