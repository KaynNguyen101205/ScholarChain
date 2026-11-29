#!/usr/bin/env bash
# scripts/emr-hadoop-scale.sh: the four c10k scale stages of the private scale entry (ScaleRawErMain: j03-j04 identifier,
# j05-j06 candidate, j10 decision, j11 resolution), run as plain JVM processes on one host. Owner: infra-engineer.
#
# SCOPE (honest): LocalJobRunner (mapreduce.framework.name=local on file:///, hard-wired in the scale source set's JobSupport),
# NOT MapReduce on YARN (unless --yarn, see below), on ONE node. It is a different source set and jar from modules/ (see scale/README.md). The jar here is
# the capacity build 05 jar, which is not the jar that produced the Phase 5 c10k outputs (builds 01 and 02); do not call the
# result a reproduction of that run, compare completion digests instead (the summary prints them).
#
# Usage:
#   emr-hadoop-scale.sh --bundle TAR --bundle-sha256 HEX --work-dir NEWDIR [--java PATH] [--stage-timeout-seconds 900]
#                       [--output-uri s3://BUCKET/runs/NS/working/outputs/ID/hadoop-scale] [--no-upload] [--with-export] [--yarn]
# --with-export (chain mode): after j11 also run the J09 graph export (GraphExportLocalMain, same jar, upstream = the bundle's J01 run,
# the Phase 4 run id) and, with the upload, copy the export output and the resolution run (without .crc and hadoop-tmp) under
# OUTURI/chain/ in the layout Spark reads, so that Spark can use the Hadoop output of THIS run instead of the pinned scale-inputs.
# TAR is scale-c10k-bundle.tar made by scale/make_c10k_bundle.py. Everything is unpacked under WORK; no absolute path of the
# machine that produced the upstream runs is needed (the j11 configuration is regenerated for WORK and its hash recorded).
# The last line is `SCALE-HADOOP OK` only if every stage exited 0 and printed outcome=SUCCEEDED and its completion file exists.
set -Eeuo pipefail
umask 077
export LC_ALL=C.UTF-8 LANG=C.UTF-8
SELF=emr-hadoop-scale
step() { printf '::step:: %s %s %s%s\n' "$SELF" "$1" "$2" "${3:+ $3}"; }
fail() { printf '::step:: %s fatal FAIL %s\n' "$SELF" "$*" >&2; exit 1; }

BUNDLE= BSHA= WORK= JAVA=java TMO=400 OUTURI= UPLOAD=1 EXPORT=0 YARN=0
while [ $# -gt 0 ]; do
  case "$1" in
    --bundle) BUNDLE=$2; shift 2;;
    --bundle-sha256) BSHA=$2; shift 2;;
    --work-dir) WORK=$2; shift 2;;
    --java) JAVA=$2; shift 2;;
    --stage-timeout-seconds) TMO=$2; shift 2;;
    --output-uri) OUTURI=$2; shift 2;;
    --no-upload) UPLOAD=0; shift;;
    --with-export) EXPORT=1; shift;;
    --yarn) YARN=1; shift;;
    *) fail "unknown argument $1";;
  esac
done
[[ $BSHA =~ ^[0-9a-f]{64}$ ]] || fail "--bundle-sha256 must be 64 lowercase hex"
[[ $TMO =~ ^[0-9]+$ ]] || fail "--stage-timeout-seconds must be an integer"
[[ $WORK == /* && $WORK != *..* && $WORK =~ ^[A-Za-z0-9_./=:+,@-]+$ ]] || fail "--work-dir must be a plain absolute path"
[ -f "$BUNDLE" ] || fail "bundle not found"
[ ! -e "$WORK" ] || fail "work dir exists; use a new one"
if [ "$YARN" = 1 ]; then
  [ "$TMO" -ge 600 ] || fail "--yarn needs --stage-timeout-seconds >= 600 (job submission and container start on one node take time)"
  command -v yarn >/dev/null || fail "--yarn: no yarn command on this host (EMR primary node only)"
  [ -f /etc/hadoop/conf/yarn-site.xml ] || fail "--yarn: /etc/hadoop/conf/yarn-site.xml not found"
  # The YARN containers run as another user and read and write the run directories on this node's local disk (run 23 did the same in
  # emr-hadoop-chain.sh): open the file mode mask before anything is created, and open the tree after every stage. A throw-away demo node.
  umask 000
fi
[ "$UPLOAD" = 0 ] || [[ $OUTURI == s3://* ]] || fail "--output-uri s3://... or --no-upload required"

step bundle START
got=$(sha256sum "$BUNDLE" | cut -d' ' -f1)
[ "$got" = "$BSHA" ] || fail "bundle sha256 mismatch: $got"
tar -tf "$BUNDLE" > "$BUNDLE.list" || fail "cannot list the bundle"
if grep -Eq '(^/|(^|/)\.\.(/|$))' "$BUNDLE.list"; then fail "bundle has an absolute or parent-relative member"; fi
mkdir -p "$WORK"
tar -xf "$BUNDLE" --no-same-owner --no-same-permissions -C "$WORK"
B=$WORK/bundle
step bundle OK "sha256=$got"

DBLP_RUN=$(ls -d "$B"/upstream/dblp/snapshot=*/run=* | head -1)
OA_RUN=$(ls -d "$B"/upstream/openalex/snapshot=*/run=* | head -1)
[ -d "$DBLP_RUN" ] && [ -d "$OA_RUN" ] || fail "upstream runs missing in bundle"
SNAP=scale-c10k-b2-20261122
BASE=5146619fcde560ecb019e084b67965331248c9fe
ID_RUN=run-139ed12ad7c05358a3615972d1a15c7a
CA_RUN=run-ab65df444eaa598bb6ce82a1e108ae3e
DE_RUN=run-42b89e8e2d7052328015bcd592d55916
RE_RUN=run-2b88cebfc12455849c504f4a259c4def
EX_RUN=run-480189ae851e0dcc1552f551dfb7eca8   # the Phase 4 J09 run id, so the output can be compared with the pinned export
DBLP_ID=${DBLP_RUN##*run=}; DBLP_SNAP=$(basename "$(dirname "$DBLP_RUN")"); DBLP_SNAP=${DBLP_SNAP#snapshot=}
OA_ID=${OA_RUN##*run=};     OA_SNAP=$(basename "$(dirname "$OA_RUN")");     OA_SNAP=${OA_SNAP#snapshot=}
[ "$DBLP_SNAP" = dblp-20261003-authored-c10k ] || { echo "FAIL: bundle snapshot $DBLP_SNAP is not dblp-20261003-authored-c10k (Terraform and the evidence script hard-code it)" >&2; exit 1; }
ST=$WORK/stages
mkdir -p "$ST/identifier/job" "$ST/candidate/job" "$ST/decision/job" "$ST/resolution/job" "$WORK/logs" "$WORK/tmp"
ID_DIR=$ST/identifier/job/snapshot=$SNAP/run=$ID_RUN
CA_DIR=$ST/candidate/job/snapshot=$SNAP/run=$CA_RUN
DE_DIR=$ST/decision/job/snapshot=$SNAP/run=$DE_RUN
RE_DIR=$ST/resolution/job/snapshot=$SNAP/run=$RE_RUN
EX_DIR=$ST/export/job/snapshot=$DBLP_SNAP/run=$EX_RUN
CFG=$B/config

# The j11 configuration names its upstream runs by absolute path: regenerate it for this WORK and record the new hash.
O=/home/namkhanh
sed -e "s|$O/scholarchain-p5-scale-er-20261122-02/stages/c10k-decision-01/job|$ST/decision/job|" \
    -e "s|$O/scholarchain-p5-scale-er-20261122-02/stages/c10k-candidate-02/job|$ST/candidate/job|" \
    -e "s|$O/scholarchain-p5-scale-er-20261122-02/stages/c10k-identifier-01/job|$ST/identifier/job|" \
    -e "s|$O/ScholarChain-p4-ordinary-scale-20261122-01/jobs/c10k-j01|$B/upstream/dblp|" \
    -e "s|$O/scholarchain-p5-scale-er-20261122-02/jobs/shared-b2-j02-02|$B/upstream/openalex|" \
    "$CFG/c10k-resolution-01.json" > "$WORK/c10k-resolution-local.json"
# every absolute path left in the regenerated configuration must be inside WORK
if grep -o '"/[^"]*"' "$WORK/c10k-resolution-local.json" | grep -v "^\"$WORK/" | grep -q .; then fail "j11 config names a path outside the work dir"; fi
RCFG_SHA=$(sha256sum "$WORK/c10k-resolution-local.json" | cut -d' ' -f1)

CP="$B/jars/scholarchain-scale.jar"
for j in "$B"/jars/runtime/*.jar; do CP="$CP:$j"; done
JAR_SHA=$(sha256sum "$B/jars/scholarchain-scale.jar" | cut -d' ' -f1)
TREE="c10k scale stages run by scripts/emr-hadoop-scale.sh with the capacity-05 scale jar sha256 $JAR_SHA; $([ "$YARN" = 1 ] && echo "MapReduce on YARN, single node" || echo LocalJobRunner); no clean-tree claim"
SUMMARY=$WORK/scale-summary.jsonl
: > "$SUMMARY"
upload_partial() { # on any failure after the unpack: keep the logs and the partial summary (small) for the evidence
  local rc=$?
  if [ "$rc" != 0 ] && [ "$UPLOAD" = 1 ]; then
    aws --region us-east-2 s3 cp --recursive "$WORK/logs" "$OUTURI/failed/logs" >/dev/null 2>&1 || true
    aws --region us-east-2 s3 cp "$SUMMARY" "$OUTURI/failed/scale-summary.jsonl" >/dev/null 2>&1 || true
  fi
}
trap upload_partial EXIT
trap 'fail "terminated"' TERM

YARN_ENV=(); [ "$YARN" = 1 ] && YARN_ENV=(SC_HADOOP_FRAMEWORK=yarn)
if [ "$YARN" = 1 ]; then  # applications that exist before the first stage are not ours
  yarn application -list -appStates ALL 2>/dev/null | grep -o 'application_[0-9_]*' | sort -u > "$WORK/logs/yarn-baseline.txt" || true
fi
run_stage() { # name completion-file args...   (MAIN selects the entry point; default ScaleRawErMain, which takes the stage name first)
  local name=$1 done_file=$2; shift 2
  local main=${MAIN:-scholarchain.hadoop.ScaleRawErMain}
  step "$name" START
  local t0 t1 rc=0
  t0=$(date +%s)
  env -u JAVA_TOOL_OPTIONS -u JDK_JAVA_OPTIONS -u _JAVA_OPTIONS -u CLASSPATH TMPDIR="$WORK/tmp" ${YARN_ENV[@]+"${YARN_ENV[@]}"} \
    timeout -s TERM -k 30 "$TMO" "$JAVA" -Xmx3g -Dfile.encoding=UTF-8 -XX:-UsePerfData -cp "$CP" \
    "$main" "$@" > "$WORK/logs/$name.log" 2>&1 || rc=$?
  t1=$(date +%s)
  if [ "$YARN" = 1 ]; then
    # A timeout does not stop a YARN application: kill what the stage left, and open the tree for the next stage's containers.
    yarn application -list -appStates RUNNING,ACCEPTED,SUBMITTED 2>/dev/null | grep -o 'application_[0-9_]*' | xargs -r -n1 yarn application -kill >/dev/null 2>&1 || true
    chmod -R a+rX "$WORK" 2>/dev/null || true
  fi
  local ok=true
  [ "$rc" = 0 ] || ok=false
  grep -q 'outcome=SUCCEEDED' "$WORK/logs/$name.log" || ok=false
  [ -f "$done_file" ] || ok=false
  local csha=
  [ -f "$done_file" ] && csha=$(sha256sum "$done_file" | cut -d' ' -f1)
  printf '{"stage":"%s","exit":%s,"seconds":%s,"ok":%s,"completion":"%s","completionSha256":"%s"}\n' \
    "$name" "$rc" "$((t1 - t0))" "$ok" "${done_file#"$WORK"/}" "$csha" | tee -a "$SUMMARY"
  [ "$ok" = true ] || { tail -20 "$WORK/logs/$name.log" >&2; fail "stage $name did not succeed"; }
  step "$name" OK "seconds=$((t1 - t0))"
}

COMMON=(--base-commit "$BASE" --tree-statement "$TREE" --reducers 1)
run_stage j03-j04 "$ID_DIR/identifier-run-completion.json" j03-j04 --run-id "$ID_RUN" --run-root "$ST/identifier/job" \
  "${COMMON[@]}" --split-bytes 8388608 --snapshot "$SNAP" \
  --dblp-dir "$DBLP_RUN" --dblp-id "$DBLP_ID" --dblp-snapshot "$DBLP_SNAP" \
  --openalex-dir "$OA_RUN" --openalex-id "$OA_ID" --openalex-snapshot "$OA_SNAP" --max-input-bytes 119537664
run_stage j05-j06 "$CA_DIR/candidate-run-completion.json" j05-j06 --run-id "$CA_RUN" --run-root "$ST/candidate/job" \
  "${COMMON[@]}" --split-bytes 11534336 --snapshot "$SNAP" \
  --dblp-dir "$DBLP_RUN" --dblp-id "$DBLP_ID" --dblp-snapshot "$DBLP_SNAP" \
  --openalex-dir "$OA_RUN" --openalex-id "$OA_ID" --openalex-snapshot "$OA_SNAP" \
  --identifier-dir "$ID_DIR" --identifier-id "$ID_RUN" --identifier-snapshot "$SNAP" \
  --config "$CFG/candidate-local-profile-v1.conf" --config-sha256 d658fa0a9a6310f228d7de95b8d92565ddf0cf0980306afdab4b03a41e3a4496 \
  --max-input-bytes 140509184 --max-work-dir-bytes 1142947840 --max-pairs-total 15604 --max-pairs-per-task 15604
run_stage j10 "$DE_DIR/decision-run-completion.json" j10 --run-id "$DE_RUN" --run-root "$ST/decision/job" \
  "${COMMON[@]}" --split-bytes 8388608 --snapshot "$SNAP" \
  --candidate-dir "$CA_DIR" --candidate-id "$CA_RUN" --candidate-snapshot "$SNAP" \
  --policy "$CFG/match-scoring-v1.md" \
  --config "$CFG/decision-local-profile-v1.conf" --config-sha256 cf2427ff0c3e027bdc58f8f1b2850eae94f06425c2d990cd3fc1fef18ffbd9ba
run_stage j11 "$RE_DIR/resolution-run-completion.json" j11 --run-id "$RE_RUN" --run-root "$ST/resolution/job" \
  "${COMMON[@]}" --split-bytes 8388608 \
  --policy "$CFG/researcher-resolution-v2.md" \
  --config "$WORK/c10k-resolution-local.json" --config-sha256 "$RCFG_SHA"
if [ "$EXPORT" = 1 ]; then
  mkdir -p "$ST/export/job"
  MAIN=scholarchain.hadoop.GraphExportLocalMain run_stage j09 "$EX_DIR/run-outcome.json" \
    --upstream-run-dir "$DBLP_RUN" --upstream-run-id "$DBLP_ID" --snapshot "$DBLP_SNAP" \
    --base-commit "$BASE" --tree-statement "$TREE" --run-root "$ST/export/job" --run-id "$EX_RUN" \
    --reducers 2 --split-bytes 8388608   # 2 reducers like Phase 4, so the part files line up with the pinned export
fi

YARN_APPS=0
if [ "$YARN" = 1 ]; then
  # The cluster's own list of applications is the evidence that the jobs ran on YARN; no application means this was not YARN.
  yarn application -list -appStates ALL > "$WORK/logs/yarn-applications-all.txt" 2>&1 || true
  # Only applications that did not exist before the first stage count (the baseline was taken before it).
  grep 'MAPREDUCE' "$WORK/logs/yarn-applications-all.txt" | grep -v -F -f "$WORK/logs/yarn-baseline.txt" > "$WORK/logs/yarn-applications.txt" 2>/dev/null || true
  [ -s "$WORK/logs/yarn-baseline.txt" ] || grep 'MAPREDUCE' "$WORK/logs/yarn-applications-all.txt" > "$WORK/logs/yarn-applications.txt" || true
  YARN_APPS=$(grep -c 'MAPREDUCE' "$WORK/logs/yarn-applications.txt" || true)
  [ "${YARN_APPS:-0}" -gt 0 ] || fail "--yarn: no new MAPREDUCE application on the cluster since before the first stage"
  step yarn OK "mapreduce_applications=$YARN_APPS"
fi
printf '{"bundleSha256":"%s","scaleJarSha256":"%s","j11ConfigSha256":"%s","resolutionRunDir":"%s","yarn":%s,"yarnMapReduceApplications":%s}\n' \
  "$got" "$JAR_SHA" "$RCFG_SHA" "${RE_DIR#"$WORK"/}" "$([ "$YARN" = 1 ] && echo true || echo false)" "$YARN_APPS" > "$WORK/scale-summary.json"
# One hash per output file (the stage outputs are about 0.76 GB, too large to copy back): the data files can be compared
# with the Phase 5 run offline by relative path.
( cd "$ST" && find . -type f -not -path '*/hadoop-tmp/*' -print0 | sort -z | xargs -0 -r sha256sum ) > "$WORK/outputs.sha256"
if [ "$UPLOAD" = 1 ]; then
  step upload START
  aws --region us-east-2 s3 cp --recursive --exclude '*' --include '*-run-completion.json' --include 'run-manifest.json' \
    --include 'run-outcome.json' --include 'job-completion.json' "$ST" "$OUTURI/stages" >/dev/null
  aws --region us-east-2 s3 cp --recursive "$WORK/logs" "$OUTURI/logs" >/dev/null
  aws --region us-east-2 s3 cp "$WORK/outputs.sha256" "$OUTURI/outputs.sha256" >/dev/null
  aws --region us-east-2 s3 cp "$SUMMARY" "$OUTURI/scale-summary.jsonl" >/dev/null
  aws --region us-east-2 s3 cp "$WORK/scale-summary.json" "$OUTURI/scale-summary.json" >/dev/null
  if [ "$EXPORT" = 1 ]; then
    # The Spark steps of the chain read exactly these two prefixes (same layout as scripts/scale-upload.sh).
    aws --region us-east-2 s3 cp --recursive --only-show-errors --exclude '*.crc' --exclude 'hadoop-tmp/*' --exclude '*/hadoop-tmp/*' \
      "$EX_DIR/GraphCandidateExportJob" "$OUTURI/chain/export/snapshot=$DBLP_SNAP/run=$EX_RUN/GraphCandidateExportJob" >/dev/null
    aws --region us-east-2 s3 cp --recursive --only-show-errors --exclude '*.crc' --exclude 'hadoop-tmp/*' --exclude '*/hadoop-tmp/*' \
      "$RE_DIR" "$OUTURI/chain/resolution/snapshot=$SNAP/run=$RE_RUN" >/dev/null
  fi
  step upload OK
fi
echo "SCALE-HADOOP OK"
