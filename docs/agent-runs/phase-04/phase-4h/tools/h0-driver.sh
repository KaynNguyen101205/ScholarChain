#!/usr/bin/env bash
# Phase 4H H0 baseline driver (orchestrator). Runs at base cd53f45 before any 4H implementation. Usage: h0-driver.sh
set -u
cd /home/namkhanh/ScholarChain || exit 9
T=docs/agent-runs/phase-04/phase-4h/tools
G=docs/agent-runs/phase-04/phase-4h/gates/h0
mkdir -p $G
{ git rev-parse HEAD; git diff --cached --name-only | wc -l; git status --porcelain=v1 --untracked-files=all | grep -c '^?? docs/agent-runs/phase-04/phase-4g/gates/c5-3/'; git status --porcelain modules tests build.sbt project | wc -l; } > $G/preconditions.txt
sha256sum docs/agent-runs/phase-04/phase-4g/tools/compare-strict.py docs/agent-runs/phase-04/phase-4g/tools/selftest-strict.py $T/* > $G/tools.sha256
bash $T/regression-runs.sh h0-regression > $G/regression-runs.out.txt 2>&1; echo "exit=$?" > $G/regression-runs.exit.txt
bash $T/candidate-demo.sh h0-demo > $G/candidate-demo.out.txt 2>&1; echo "exit=$?" > $G/candidate-demo.exit.txt
bash $T/crossref-runs.sh h0-crossref > $G/crossref-runs.out.txt 2>&1; echo "exit=$?" > $G/crossref-runs.exit.txt
bash $T/raw-s1-runs.sh h0-raw > $G/raw-s1-runs.out.txt 2>&1; echo "exit=$?" > $G/raw-s1-runs.exit.txt
bash $T/baseline-refusals.sh h0-refusals h0-regression h0-raw h0-crossref > $G/baseline-refusals.out.txt 2>&1; echo "exit=$?" > $G/baseline-refusals.exit.txt
python3 -I -B $T/selftest-strict-4h.py modules/hadoop/target/4h/h0-regression h0-regression modules/hadoop/target/4h/h0-selftest modules/hadoop/target/4h/h0-crossref h0-crossref > $G/selftest.out.txt 2>&1; echo "exit=$?" > $G/selftest.exit.txt
echo done > $G/done.txt
