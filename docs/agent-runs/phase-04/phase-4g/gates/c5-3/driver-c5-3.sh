#!/bin/bash
# C5-3 re-runs on the C3-R2/C4-R2 tree (orchestrator)
cd /home/namkhanh/ScholarChain || exit 9
T=docs/agent-runs/phase-04/phase-4g/tools
G=docs/agent-runs/phase-04/phase-4g/gates/c5-3
mkdir -p $G
bash $T/crossref-runs.sh c5-crossref-3 > $G/crossref-runs.out.txt 2>&1; echo "exit=$?" > $G/crossref-runs.exit.txt
W=modules/hadoop/target/4g/c5-crossref-3
python3 -I -B $T/compare-crossref-expected.py tests/adversarial/hadoop/src/test/resources/expected/crossref-demo.expected.json $W/crossref-r1 $W/crossref-r2 > $G/compare-expected.out.txt 2>&1; echo "exit=$?" > $G/compare-expected.exit.txt
python3 -I -B $T/compare-crossref-expected.py --same $W/crossref-r1 $W/crossref-r1-again > $G/compare-rerun.out.txt 2>&1; echo "exit=$?" > $G/compare-rerun.exit.txt
bash $T/regression-runs.sh c5-after-3 > $G/regression-runs.out.txt 2>&1; echo "exit=$?" > $G/regression-runs.exit.txt
python3 -I -B $T/compare-strict.py modules/hadoop/target/4g/c0-baseline modules/hadoop/target/4g/c5-after-3 c0-baseline c5-after-3 --runs real-r1,real-r2,fixture-r1,fixture-r2,openalex-r1,openalex-r2,identifier-r1,identifier-r2 --byte-identical-runs openalex-r1,openalex-r2 --key-diff > $G/strict-p3.out.txt 2>&1; echo "exit=$?" > $G/strict-p3.exit.txt
bash $T/candidate-demo.sh c5-demo-after-3 > $G/candidate-demo.out.txt 2>&1; echo "exit=$?" > $G/candidate-demo.exit.txt
python3 -I -B $T/compare-strict.py modules/hadoop/target/4g/c0-demo-baseline modules/hadoop/target/4g/c5-demo-after-3 c0-demo-baseline c5-demo-after-3 --runs dblp,source,identifier,candidate-a,candidate-a-r1,candidate-b --byte-identical-runs source --key-diff > $G/strict-demo.out.txt 2>&1; echo "exit=$?" > $G/strict-demo.exit.txt
echo done > $G/done.txt
