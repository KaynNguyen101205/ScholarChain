#!/bin/bash
cd /home/namkhanh/ScholarChain || exit 9
D=modules/hadoop/target/4g/c6-2
G=docs/agent-runs/phase-04/phase-4g/gates
mkdir -p $D
H=docs/agent-runs/phase-04/phase-4f/tools/gate-hash.sh
bash $H $D c6-2 pre > $D/gate-pre.out.txt 2>&1; echo "exit=$?" > $D/gate-pre.exit.txt
./docs/agent-runs/phase-04/phase-4b1/tools/offline-sbt.sh check > $D/c6-2-check.out.txt 2>&1; echo "exit=$?" > $D/c6-2-check.exit.txt
python3 -B -m unittest discover -s datasets/tests -v > $D/dataset-suite.out.txt 2>&1; echo "exit=$?" > $D/dataset-suite.exit.txt
python3 -B datasets/scripts/validate_manifest.py > $D/validate-manifest.out.txt 2>&1; echo "exit=$?" > $D/validate-manifest.exit.txt
bash $H $D c6-2 post > $D/gate-post.out.txt 2>&1; echo "exit=$?" > $D/gate-post.exit.txt
cmp $D/validate-manifest.out.txt $G/g0-start/validate-manifest.out.txt > $D/validator-cmp.txt 2>&1; echo "cmp=$?" >> $D/validator-cmp.txt
cmp $D/validate-manifest.exit.txt $G/g0-start/validate-manifest.exit.txt >> $D/validator-cmp.txt 2>&1; echo "cmp-exit=$?" >> $D/validator-cmp.txt
mkdir -p $G/c6-2 && cp -r $D/. $G/c6-2/
echo done > $D/done.txt
