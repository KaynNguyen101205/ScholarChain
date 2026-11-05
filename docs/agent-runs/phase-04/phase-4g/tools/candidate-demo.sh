#!/usr/bin/env bash
# Phase 4G (4G copy of the 4F tool; base f529c2b; 4g paths and run IDs). preservation baseline of the 4E candidate demonstration (orchestrator, step 0; derived from phase-4e/tools/candidate-demo.sh). Usage: candidate-demo.sh <label>
# Fresh DBLP run (tracked real sample), fresh J02 run (tracked OpenAlex API sample), fresh identifier run (J03, J04)
# over both, then three candidate runs (J05i..J06b) over the three: run (a) with $C/demo-a.conf (tests/adversarial/hadoop/expected/configs) at R=2, run (a) again
# at R=1 (determinism C3 on real-sample input), and run (b) with $C/demo-b.conf at R=2. All in a unique directory
# modules/hadoop/target/4g/<label>/, hash-bracketed, Java 17, empty network namespace. Refuses an existing directory.
# Deletes nothing. Real-sample evidence: 10 DBLP works and 5 OpenAlex works. It shows logic only, not scale or quality.
set -u
LABEL=$1
F=modules/hadoop/target/4g/$LABEL
if [ -e "$F" ]; then echo "refusing: $F exists"; exit 9; fi
mkdir -p "$F"
T=docs/agent-runs/phase-04/phase-4f/tools; C=tests/adversarial/hadoop/expected/configs
G=$T/gate-hash.sh
JAVA=/usr/lib/jvm/java-17-openjdk-amd64/bin/java
BASE=f529c2beafe9487f9ffb14d689ad8dc97168b265
TREE="phase-4g demonstration baseline on the working tree at base f529c2b"
DBLP_ID=run-49000000000000000000000000000d01
SRC_ID=run-49000000000000000000000000000d02
IDN_ID=run-49000000000000000000000000000d03
CA_ID=run-49000000000000000000000000000d0a
CA1_ID=run-49000000000000000000000000000d1a
CB_ID=run-49000000000000000000000000000d0b
IDN_SNAP=2026-10-03__api-pilot-2026-11-02

ls -A1 . | LC_ALL=C sort > "$F/repo-root-before.txt"
{ find /tmp/hadoop -printf '%y %p\n' 2>&1 || true; } | LC_ALL=C sort > "$F/tmp-hadoop-before.txt"
bash "$G" "$F/hashes" "$LABEL" pre; echo "pre exit=$?" > "$F/exits.txt"
sha256sum "$C/demo-a.conf" "$C/demo-b.conf" > "$F/configs.sha256"
./docs/agent-runs/phase-04/phase-4b1/tools/offline-sbt.sh "export hadoop/Test/fullClasspath" > "$F/export-classpath.out.txt" 2>&1
echo "export exit=$?" >> "$F/exits.txt"
tail -n 1 "$F/export-classpath.out.txt" > "$F/classpath.txt"
case "$(head -c 1 "$F/classpath.txt")" in /) ;; *) echo "classpath line invalid" >> "$F/exits.txt"; exit 8;; esac
J() { timeout 1800 unshare --map-current-user --net sh -c 'exec "$@"' sh "$JAVA" -XX:-UsePerfData -cp "$(cat "$F/classpath.txt")" "$@"; }

J scholarchain.hadoop.LocalPipelineRunner --input "$PWD/datasets/samples/dblp-real/dblp-real-sample.xml" \
  --evidence-class REAL_RESERIALIZED --snapshot 2026-10-03 --base-commit "$BASE" --tree-statement "$TREE" \
  --run-root "$PWD/$F/dblp/runs" --log-dir "$PWD/$F/dblp/logs" --reducers 2 --run-id $DBLP_ID \
  > "$F/dblp.out.txt" 2> "$F/dblp.err.txt"; echo "dblp exit=$?" >> "$F/exits.txt"
J scholarchain.hadoop.LocalSourceRunner --input "$PWD/datasets/samples/api-pilot/openalex/openalex-works.minimized.jsonl" \
  --source OPENALEX --evidence-class REAL_API_SAMPLE --snapshot api-pilot-2026-11-02 --base-commit "$BASE" \
  --tree-statement "$TREE" --run-root "$PWD/$F/source/runs" --log-dir "$PWD/$F/source/logs" --reducers 2 \
  --run-id $SRC_ID > "$F/source.out.txt" 2> "$F/source.err.txt"; echo "source exit=$?" >> "$F/exits.txt"
DBLP_DIR=$(grep '^run.dir=' "$F/dblp.out.txt" | cut -d= -f2-)
SRC_DIR=$(grep '^run.dir=' "$F/source.out.txt" | cut -d= -f2-)
J scholarchain.hadoop.LocalIdentifierRunner \
  --dblp-run-dir "$DBLP_DIR" --dblp-run-id $DBLP_ID --dblp-snapshot 2026-10-03 \
  --source-run-dir "$SRC_DIR" --source-run-id $SRC_ID --source-snapshot api-pilot-2026-11-02 \
  --snapshot $IDN_SNAP --base-commit "$BASE" --tree-statement "$TREE" \
  --run-root "$PWD/$F/identifier/runs" --log-dir "$PWD/$F/identifier/logs" --reducers 2 --run-id $IDN_ID \
  > "$F/identifier.out.txt" 2> "$F/identifier.err.txt"; echo "identifier exit=$?" >> "$F/exits.txt"
IDN_DIR=$(grep '^run.dir=' "$F/identifier.out.txt" | cut -d= -f2-)

cand() { # name config reducers runid
  J scholarchain.hadoop.LocalCandidateRunner \
    --dblp-run-dir "$DBLP_DIR" --dblp-run-id $DBLP_ID --dblp-snapshot 2026-10-03 \
    --source-run-dir "$SRC_DIR" --source-run-id $SRC_ID --source-snapshot api-pilot-2026-11-02 \
    --identifier-run-dir "$IDN_DIR" --identifier-run-id $IDN_ID --identifier-snapshot $IDN_SNAP \
    --snapshot $IDN_SNAP --config "$PWD/$2" --base-commit "$BASE" --tree-statement "$TREE" \
    --run-root "$PWD/$F/$1/runs" --log-dir "$PWD/$F/$1/logs" --reducers "$3" --run-id "$4" \
    > "$F/$1.out.txt" 2> "$F/$1.err.txt"
  echo "$1 exit=$?" >> "$F/exits.txt"
}
cand candidate-a "$C/demo-a.conf" 2 $CA_ID
cand candidate-a-r1 "$C/demo-a.conf" 1 $CA1_ID
cand candidate-b "$C/demo-b.conf" 2 $CB_ID

bash "$G" "$F/hashes" "$LABEL" post; echo "post exit=$?" >> "$F/exits.txt"
ls -A1 . | LC_ALL=C sort > "$F/repo-root-after.txt"
{ find /tmp/hadoop -printf '%y %p\n' 2>&1 || true; } | LC_ALL=C sort > "$F/tmp-hadoop-after.txt"
cat "$F/exits.txt"
