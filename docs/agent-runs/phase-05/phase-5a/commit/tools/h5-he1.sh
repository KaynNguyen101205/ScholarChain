#!/usr/bin/env bash
# Work order 5A-HE-1, H5. Local only, JDK 17, empty network namespace. Writes only under
# modules/hadoop/target/5a/<label>; refuses an existing directory; deletes nothing.
# Usage (from the repo root): h5.sh <label> <classpath file>
set -u
LABEL=$1
CPFILE=$2
F=modules/hadoop/target/5a/$LABEL
if [ -e "$F" ]; then echo "refusing: $F exists"; exit 9; fi
mkdir -p "$F"
JAVA=/usr/lib/jvm/java-17-openjdk-amd64/bin/java
BASE=$(git rev-parse HEAD)
TREE="phase-5a 5A-HE-1 local run on the uncommitted working tree over base $BASE (blocking-key-v2 DRAFT)"
CONF=docs/agent-runs/phase-04/phase-4e/tools/demo-a.conf
D=modules/hadoop/target/4e/demo
DBLP_DIR=$PWD/$D/dblp/runs/snapshot=2026-10-03/run=run-4e000000000000000000000000000d01
SRC1_DIR=$PWD/$D/source/runs/snapshot=api-pilot-2026-11-02/run=run-4e000000000000000000000000000d02
IDN1_DIR=$PWD/$D/identifier/runs/snapshot=2026-10-03__api-pilot-2026-11-02/run=run-4e000000000000000000000000000d03
DBLP_ID=run-4e000000000000000000000000000d01
SRC1_ID=run-4e000000000000000000000000000d02
IDN1_ID=run-4e000000000000000000000000000d03
IDN_SNAP=2026-10-03__api-pilot-2026-11-02
A_ID=run-5a000000000000000000000000000a0a      # H5(a), fresh RunId
AR_ID=run-4e000000000000000000000000000d0a     # H5(a) replay with candidate-a's own RunId, new root
S2_ID=run-5a000000000000000000000000000b02     # H5(b) J02 openalex-slice-v2
I2_ID=run-5a000000000000000000000000000b03     # H5(b) identifier
C2_ID=run-5a000000000000000000000000000b0a     # H5(b) candidate blocking-key-v2
cp "$CPFILE" "$F/classpath.txt"
sha256sum "$CONF" > "$F/config.sha256"
echo "base=$BASE" > "$F/base.txt"
J() { timeout 1800 unshare --map-current-user --net sh -c 'exec "$@"' sh "$JAVA" -XX:-UsePerfData -cp "$(cat "$F/classpath.txt")" "$@"; }

cand() { # name runid label dblp_dir src_dir src_id idn_dir idn_id
  J scholarchain.hadoop.LocalCandidateRunner \
    --dblp-run-dir "$4" --dblp-run-id $DBLP_ID --dblp-snapshot 2026-10-03 \
    --source-run-dir "$5" --source-run-id "$6" --source-snapshot api-pilot-2026-11-02 \
    --identifier-run-dir "$7" --identifier-run-id "$8" --identifier-snapshot $IDN_SNAP \
    --snapshot $IDN_SNAP --config "$PWD/$CONF" --base-commit "$BASE" --tree-statement "$TREE" \
    --run-root "$PWD/$F/$1/runs" --log-dir "$PWD/$F/$1/logs" --reducers 2 --run-id "$2" \
    --blocking-policy "$3" > "$F/$1.out.txt" 2> "$F/$1.err.txt"
  echo "$1 exit=$?" >> "$F/exits.txt"
}

# H5(a): blocking-key-v1 over the 4E demo upstreams (openalex-slice-v1 chain), explicit label.
cand candidate-a-v1 $A_ID blocking-key-v1 "$DBLP_DIR" "$SRC1_DIR" $SRC1_ID "$IDN1_DIR" $IDN1_ID
cand candidate-a-v1-replay $AR_ID blocking-key-v1 "$DBLP_DIR" "$SRC1_DIR" $SRC1_ID "$IDN1_DIR" $IDN1_ID

# H5(b): a NEW J02 run of the tracked OpenAlex pilot input under openalex-slice-v2.
J scholarchain.hadoop.LocalSourceRunner --input "$PWD/datasets/samples/api-pilot/openalex/openalex-works.minimized.jsonl" \
  --source OPENALEX --evidence-class REAL_API_SAMPLE --snapshot api-pilot-2026-11-02 --base-commit "$BASE" \
  --tree-statement "$TREE" --run-root "$PWD/$F/source-v2/runs" --log-dir "$PWD/$F/source-v2/logs" --reducers 2 \
  --run-id $S2_ID --openalex-policy openalex-slice-v2 > "$F/source-v2.out.txt" 2> "$F/source-v2.err.txt"
echo "source-v2 exit=$?" >> "$F/exits.txt"
SRC2_DIR=$(grep '^run.dir=' "$F/source-v2.out.txt" | cut -d= -f2-)
J scholarchain.hadoop.LocalIdentifierRunner \
  --dblp-run-dir "$DBLP_DIR" --dblp-run-id $DBLP_ID --dblp-snapshot 2026-10-03 \
  --source-run-dir "$SRC2_DIR" --source-run-id $S2_ID --source-snapshot api-pilot-2026-11-02 \
  --snapshot $IDN_SNAP --base-commit "$BASE" --tree-statement "$TREE" \
  --run-root "$PWD/$F/identifier-v2/runs" --log-dir "$PWD/$F/identifier-v2/logs" --reducers 2 --run-id $I2_ID \
  > "$F/identifier-v2.out.txt" 2> "$F/identifier-v2.err.txt"
echo "identifier-v2 exit=$?" >> "$F/exits.txt"
IDN2_DIR=$(grep '^run.dir=' "$F/identifier-v2.out.txt" | cut -d= -f2-)
cand candidate-v2 $C2_ID blocking-key-v2 "$DBLP_DIR" "$SRC2_DIR" $S2_ID "$IDN2_DIR" $I2_ID
cat "$F/exits.txt"
