#!/usr/bin/env bash
# Phase 4H H7 final integrated check (orchestrator): sbt check, the dataset suite and the manifest validator, inside one
# hash bracket on the final tree. The validator output is compared byte for byte with the 4G final check (datasets/**
# is not changed by 4H).
set -u
cd /home/namkhanh/ScholarChain || exit 9
D=modules/hadoop/target/4h/h7
G=docs/agent-runs/phase-04/phase-4h/gates/h7
V4G=docs/agent-runs/phase-04/phase-4g/gates/c6-2
mkdir -p $D
H=docs/agent-runs/phase-04/phase-4f/tools/gate-hash.sh
{ git rev-parse HEAD; git diff --cached --name-only | wc -l; git diff --quiet HEAD -- datasets && echo "datasets unchanged vs HEAD"; git status --porcelain=v1 --untracked-files=all datasets | wc -l; } > $D/preconditions.txt
bash $H $D h7 pre > $D/gate-pre.out.txt 2>&1; echo "exit=$?" > $D/gate-pre.exit.txt
SBT_TIMEOUT=3000 ./docs/agent-runs/phase-04/phase-4b1/tools/offline-sbt.sh check > $D/h7-check.out.txt 2>&1; echo "exit=$?" > $D/h7-check.exit.txt
python3 -B -m unittest discover -s datasets/tests -v > $D/dataset-suite.out.txt 2>&1; echo "exit=$?" > $D/dataset-suite.exit.txt
python3 -B datasets/scripts/validate_manifest.py > $D/validate-manifest.out.txt 2>&1; echo "exit=$?" > $D/validate-manifest.exit.txt
bash $H $D h7 post > $D/gate-post.out.txt 2>&1; echo "exit=$?" > $D/gate-post.exit.txt
cmp $D/validate-manifest.out.txt $V4G/validate-manifest.out.txt > $D/validator-cmp.txt 2>&1; echo "cmp=$?" >> $D/validator-cmp.txt
cmp $D/validate-manifest.exit.txt $V4G/validate-manifest.exit.txt >> $D/validator-cmp.txt 2>&1; echo "cmp-exit=$?" >> $D/validator-cmp.txt
mkdir -p $G && cp -r $D/. $G/
echo done > $D/done.txt
