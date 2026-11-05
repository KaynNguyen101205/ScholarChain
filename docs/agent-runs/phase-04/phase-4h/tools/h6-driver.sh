#!/usr/bin/env bash
# Phase 4H H6 driver (orchestrator): enrichment runs and strict preservation against the H0 baseline, on the final tree.
set -u
cd /home/namkhanh/ScholarChain || exit 9
T=docs/agent-runs/phase-04/phase-4h/tools
G=docs/agent-runs/phase-04/phase-4h/gates/h6
S=docs/agent-runs/phase-04/phase-4g/tools/compare-strict.py
mkdir -p $G
sha256sum $S $T/* > $G/tools.sha256
bash $T/enrichment-runs.sh h6-enrich > $G/enrichment-runs.out.txt 2>&1; echo "exit=$?" > $G/enrichment-runs.exit.txt
bash $T/regression-runs.sh h6-regression > $G/regression-runs.out.txt 2>&1; echo "exit=$?" > $G/regression-runs.exit.txt
python3 -I -B $S modules/hadoop/target/4h/h0-regression modules/hadoop/target/4h/h6-regression h0-regression h6-regression --runs real-r1,real-r2,fixture-r1,fixture-r2,openalex-r1,openalex-r2,identifier-r1,identifier-r2 --byte-identical-runs openalex-r1,openalex-r2 --key-diff > $G/strict-regression.out.txt 2>&1; echo "exit=$?" > $G/strict-regression.exit.txt
bash $T/candidate-demo.sh h6-demo > $G/candidate-demo.out.txt 2>&1; echo "exit=$?" > $G/candidate-demo.exit.txt
python3 -I -B $S modules/hadoop/target/4h/h0-demo modules/hadoop/target/4h/h6-demo h0-demo h6-demo --runs dblp,source,identifier,candidate-a,candidate-a-r1,candidate-b --byte-identical-runs source --key-diff > $G/strict-demo.out.txt 2>&1; echo "exit=$?" > $G/strict-demo.exit.txt
bash $T/crossref-runs.sh h6-crossref > $G/crossref-runs.out.txt 2>&1; echo "exit=$?" > $G/crossref-runs.exit.txt
python3 -I -B $S modules/hadoop/target/4h/h0-crossref modules/hadoop/target/4h/h6-crossref h0-crossref h6-crossref --runs crossref-r1,crossref-r2,crossref-r1-again --byte-identical-runs crossref-r1,crossref-r2,crossref-r1-again --key-diff > $G/strict-crossref.out.txt 2>&1; echo "exit=$?" > $G/strict-crossref.exit.txt
bash $T/raw-s1-runs.sh h6-raw > $G/raw-s1-runs.out.txt 2>&1; echo "exit=$?" > $G/raw-s1-runs.exit.txt
python3 -I -B $S modules/hadoop/target/4h/h0-raw modules/hadoop/target/4h/h6-raw h0-raw h6-raw --runs raw-r1,raw-r2 --byte-identical-runs raw-r1,raw-r2 --key-diff > $G/strict-raw.out.txt 2>&1; echo "exit=$?" > $G/strict-raw.exit.txt
echo done > $G/done.txt
