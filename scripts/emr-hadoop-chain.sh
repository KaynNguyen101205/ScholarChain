#!/usr/bin/env bash
# scripts/emr-hadoop-chain.sh: the seven ScholarChain Hadoop runners, run as plain JVM processes in
# LOCAL (LocalJobRunner) mode on the EMR primary node. Owner: infra-engineer.
#
# SCOPE (honest): this is local-mode MapReduce on ONE EMR node, not YARN-distributed MapReduce. The
# Hadoop code is hard-wired to mapreduce.framework.name=local on file:/// (JobSupport.scala,
# LocalJobConfig.forRun). Nothing here submits to YARN.
#
# It runs on the node, started by the Terraform step demo-hadoop-chain (infra/emr-b2/demo-single), which
# fetches this file from S3 by sha256, verifies it, and runs it. It can also be run by hand on any host
# with Java 17, `hadoop`, `aws` and python3 once the objects are in S3 (--fetch-from) or already in
# --input-dir and --jar-dir (no S3 fetch) with --no-upload.
#
# Usage:
#   emr-hadoop-chain.sh --demo-run-id ID --base-commit <40 hex> \
#       ( --fetch-from s3://BUCKET/artifacts --sha NAME=HEX ... | --input-dir DIR --jar-dir DIR ) \
#       [--output-uri s3://BUCKET/runs/NS/working/outputs/ID/hadoop] [--work-dir DIR] [--java PATH]
#       [--stage-timeout-seconds 300] [--no-upload]
#   NAME is one of: assembly-jar tests-jar dblp-xml openalex-jsonl candidate-conf decision-conf
#                   scoring-policy resolution-policy        (all eight are required with --fetch-from)
#   Each object lives at <fetch-from>/<sha256>/<fixed file name below>; its sha256 is verified.
#   With --input-dir/--jar-dir the files must carry the fixed names below.
#
# Fixed file names (shared with scripts/emr-hadoop-upload.sh and infra/emr-b2/demo-single/locals.tf):
#   assembly-jar=hadoop-assembly-0.1.0-SNAPSHOT.jar  tests-jar=hadoop-tests-0.1.0-SNAPSHOT.jar
#   dblp-xml=dblp-real-sample.xml  openalex-jsonl=openalex-works.minimized.jsonl
#   candidate-conf=demo-a.conf  decision-conf=decision-local-profile-v1.conf
#   scoring-policy=match-scoring-v1.md  resolution-policy=researcher-resolution-v1.md
#
# Why a tests jar: the seven Local*Runner mains and their supervisor live in modules/hadoop/src/test, not
# in the main assembly. They also locate "the repository" from their own jar location (a build.sbt above
# it) and allow only run roots under <that root>/modules/hadoop/target. This script therefore lays out
#   WORK/build.sbt (empty marker)  WORK/lib/*.jar  WORK/modules/hadoop/target/chain/...
# so the runners' own containment rules hold unchanged. No Scala or Hadoop source is changed.
#
# Class path: assembly jar FIRST, tests jar second, then `hadoop classpath --glob` minus /etc/hadoop/conf.
#   The hadoop-client jars are Provided (absent from the assembly), so the assembly carries only project
#   code, the Scala 3 and 2.13 libraries, typesafe-config and upickle; none overlaps what Hadoop ships, and
#   first position makes the Scala libraries the ones the code was built against even if the node has
#   another copy. The cluster's Hadoop config dir is dropped so LocalJobConfig sees the same defaults as the
#   proven local run (EMR's core-site points fs.defaultFS at HDFS; the code overrides it, but nothing else
#   from that file is wanted). The child JVM the runners spawn reuses this class path (java.class.path).
#
# Output: runs and logs under WORK/modules/hadoop/target/chain, stdout and stderr of each runner under
#   WORK/logs, chain-summary.json, uploaded with `aws s3 cp --recursive` to --output-uri (hadoop-tmp and
#   jvm-tmp scratch excluded). The last line is `HADOOP-CHAIN OK` only if every runner exited 0, printed
#   outcome=SUCCEEDED and COMMITTED, its completion file exists, and the upload exited 0.
# No secrets: the node role supplies S3 access; this file holds none and reads none.
set -Eeuo pipefail
umask 077
# The node role needs an explicit region for every aws call (the bootstrap passes --region too).
export AWS_DEFAULT_REGION=us-east-2 AWS_REGION=us-east-2
AWS=(aws --region us-east-2)

SELF=emr-hadoop-chain
step() { printf '::step:: %s %s %s%s\n' "$SELF" "$1" "$2" "${3:+ $3}"; }
fail() { printf '::step:: %s fatal FAIL %s\n' "$SELF" "$*" >&2; exit 1; }
WORKD= UPLOAD=1 OUTURI=
export YARN_STAGES=
on_exit() {
  local rc=$?
  trap - EXIT
  if [ "$rc" -ne 0 ]; then
    printf '::step:: %s exit FAIL rc=%s\n' "$SELF" "$rc" >&2
    # Best effort: keep the evidence of a failed run (logs and run directories, scratch excluded).
    if [ "$UPLOAD" = 1 ] && [ -n "$OUTURI" ] && [ -n "$WORKD" ] && [ -d "$WORKD/logs" ]; then
      "${AWS[@]}" s3 cp --recursive --only-show-errors "$WORKD/logs/" "$OUTURI/failed/stdout/" >&2 || true
      "${AWS[@]}" s3 cp --recursive --only-show-errors --exclude '*/hadoop-tmp/*' --exclude '*/jvm-tmp/*' \
        "$WORKD/modules/hadoop/target/chain/" "$OUTURI/failed/stages/" >&2 || true
    fi
  fi
  exit "$rc"
}
# `timeout -s TERM` from the step wrapper reaches this shell (exec'd, same pid). A trapped TERM runs only
# between foreground commands, so every long command below runs in the background and is waited on; the
# handler stops the child and exits 143, which runs on_exit (failed/ log upload) within the -k 30 grace.
CHILD=
on_term() { trap - TERM INT; [ -z "$CHILD" ] || kill -TERM "$CHILD" 2>/dev/null || true; exit 143; }
trap on_exit EXIT
trap on_term TERM INT

declare -A FILE=(
  [assembly-jar]=hadoop-assembly-0.1.0-SNAPSHOT.jar
  [tests-jar]=hadoop-tests-0.1.0-SNAPSHOT.jar
  [dblp-xml]=dblp-real-sample.xml
  [openalex-jsonl]=openalex-works.minimized.jsonl
  [candidate-conf]=demo-a.conf
  [decision-conf]=decision-local-profile-v1.conf
  [scoring-policy]=match-scoring-v1.md
  [resolution-policy]=researcher-resolution-v1.md
)
declare -A SHA=()
RUNID= BASE= FETCH= INDIR= JARDIR= JAVA=/usr/lib/jvm/jre-17/bin/java STAGE_TO=300 YARN_STAGES=
NS=ohio-o3-20261123-01

need_arg() { [ -n "${2:-}" ] || fail "$1 needs a value"; }
while [ $# -gt 0 ]; do
  case "$1" in
    --demo-run-id) need_arg "$@"; RUNID=$2; shift 2 ;;
    --base-commit) need_arg "$@"; BASE=$2; shift 2 ;;
    --fetch-from) need_arg "$@"; FETCH=${2%/}; shift 2 ;;
    --sha) need_arg "$@"; k=${2%%=*}; v=${2#*=}; [ -n "${FILE[$k]+x}" ] || fail "unknown --sha name $k"
           [[ "$v" =~ ^[0-9a-f]{64}$ ]] || fail "--sha $k is not 64 lower-case hex"; SHA[$k]=$v; shift 2 ;;
    --input-dir) need_arg "$@"; INDIR=$2; shift 2 ;;
    --jar-dir) need_arg "$@"; JARDIR=$2; shift 2 ;;
    --output-uri) need_arg "$@"; OUTURI=${2%/}; shift 2 ;;
    --work-dir) need_arg "$@"; WORKD=$2; shift 2 ;;
    --java) need_arg "$@"; JAVA=$2; shift 2 ;;
    --stage-timeout-seconds) need_arg "$@"; STAGE_TO=$2; shift 2 ;;
    --yarn-stages) need_arg "$@"; YARN_STAGES=$2; shift 2 ;;
    --no-upload) UPLOAD=0; shift ;;
    --help|-h) sed -n '2,50p' "$0"; exit 0 ;;
    *) fail "unknown argument $1" ;;
  esac
done

[[ "$RUNID" =~ ^[a-z0-9][a-z0-9-]{6,38}[a-z0-9]$ ]] || fail "--demo-run-id must match ^[a-z0-9-]{8,40}$"
[[ "$BASE" =~ ^[0-9a-f]{40}$ ]] || fail "--base-commit must be 40 lower-case hex (the Hadoop drivers refuse anything else)"
[[ "$STAGE_TO" =~ ^[0-9]{2,4}$ ]] || fail "--stage-timeout-seconds must be a number"
# Stages named here run their MapReduce jobs as YARN applications (SC_HADOOP_FRAMEWORK=yarn reaches the runner
# and the child JVM it starts); the others stay local runners. The run directories stay on this node's local disk, and the YARN
# containers write into them as another user, so the file mode mask is opened (a throw-away demo node holds no secret here).
# A YARN job on one node needs time for submission and container start: the stage cap is at least 600 s with --yarn-stages.
if [ -n "$YARN_STAGES" ] && [ "$STAGE_TO" -lt 600 ]; then STAGE_TO=600; fi
if [ -n "$YARN_STAGES" ]; then
  [[ "$YARN_STAGES" =~ ^(j01|j02|idn|cand|dec|res|exp)(,(j01|j02|idn|cand|dec|res|exp))*$ ]] \
    || fail "--yarn-stages must be a comma list of j01,j02,idn,cand,dec,res,exp"
  umask 000
fi
if [ -n "$FETCH" ]; then
  [[ "$FETCH" =~ ^s3://[a-z0-9.-]+/[A-Za-z0-9._/-]+$ ]] || fail "--fetch-from must be s3://bucket/prefix"
  for k in "${!FILE[@]}"; do [ -n "${SHA[$k]:-}" ] || fail "--fetch-from needs --sha $k=<hex>"; done
else
  [ -d "$INDIR" ] && [ -d "$JARDIR" ] || fail "give --fetch-from with --sha, or --input-dir and --jar-dir"
fi
if [ "$UPLOAD" = 1 ]; then
  [[ "$OUTURI" =~ ^s3://[a-z0-9.-]+/runs/$NS/working/outputs/$RUNID/hadoop$ ]] \
    || fail "--output-uri must be s3://<bucket>/runs/$NS/working/outputs/$RUNID/hadoop (or pass --no-upload)"
fi

# ---- 0. environment: Java 17, UTF-8 locale, tools ------------------------------------------------------
step env START
export LC_ALL=C.UTF-8 LANG=C.UTF-8
unset JAVA_TOOL_OPTIONS _JAVA_OPTIONS JDK_JAVA_OPTIONS
[ -x "$JAVA" ] || fail "java not executable: $JAVA"
JV=$("$JAVA" -XshowSettings:properties -version 2>&1) || fail "cannot run $JAVA"
grep -q 'java.specification.version = 17$' <<<"$JV" || fail "$JAVA is not Java 17 (the drivers refuse any other)"
grep -Eq 'sun.jnu.encoding = UTF-8$' <<<"$JV" || fail "sun.jnu.encoding is not UTF-8 under LC_ALL=C.UTF-8 (the drivers refuse)"
command -v hadoop >/dev/null || fail "hadoop not found"
command -v python3 >/dev/null || fail "python3 not found"
command -v sha256sum >/dev/null || fail "sha256sum not found"
{ [ -z "$FETCH" ] && [ "$UPLOAD" = 0 ]; } || command -v aws >/dev/null || fail "aws CLI not found"
HV=$(hadoop version 2>/dev/null | head -1 || true)
step env OK "java=$JAVA hadoop='${HV}' (code is built against hadoop-client 3.4.2)"

# ---- 1. layout ------------------------------------------------------------------------------------------
step layout START
if [ -z "$WORKD" ]; then
  # With --yarn-stages the NodeManager (another user) must reach the run directories. The EMR step directory under $PWD is not
  # traversable by it (run 12: "job.splitmetainfo does not exist" during container localization), so use /mnt/var/tmp first.
  CANDS=("${PWD}/hadoop-chain-${RUNID}" "/mnt/var/tmp/hadoop-chain-${RUNID}" "/tmp/hadoop-chain-${RUNID}")
  [ -z "$YARN_STAGES" ] || CANDS=("/mnt/var/tmp/hadoop-chain-${RUNID}" "${PWD}/hadoop-chain-${RUNID}" "/tmp/hadoop-chain-${RUNID}")
  for c in "${CANDS[@]}"; do
    if mkdir -p "$c" 2>/dev/null && [ -w "$c" ]; then WORKD=$c; break; fi
  done
  [ -n "$WORKD" ] || fail "no writable work directory"
fi
[[ "$WORKD" =~ ^/[A-Za-z0-9._/-]+$ ]] || fail "work dir must be an absolute ASCII path"
[ ! -e "$WORKD/modules" ] || fail "$WORKD already holds a run; the drivers refuse an occupied run directory (use a fresh --demo-run-id)"
mkdir -p "$WORKD/lib" "$WORKD/in" "$WORKD/logs" "$WORKD/modules/hadoop/target/chain"
WORKD=$(readlink -f "$WORKD")
: > "$WORKD/build.sbt"      # marker only: DblpTestSupport.repositoryRoot looks for a build.sbt above its jar
LIB=$WORKD/lib; IN=$WORKD/in; LOGS=$WORKD/logs
CH=$WORKD/modules/hadoop/target/chain
step layout OK "work=$WORKD"

# ---- 2. fetch and verify, or copy ----------------------------------------------------------------------------
step objects START
for k in assembly-jar tests-jar; do
  dest=$LIB/${FILE[$k]}
  if [ -n "$FETCH" ]; then "${AWS[@]}" s3 cp --only-show-errors "$FETCH/${SHA[$k]}/${FILE[$k]}" "$dest"
  else cp -- "$JARDIR/${FILE[$k]}" "$dest"; fi
done
for k in dblp-xml openalex-jsonl candidate-conf decision-conf scoring-policy resolution-policy; do
  dest=$IN/${FILE[$k]}
  if [ -n "$FETCH" ]; then "${AWS[@]}" s3 cp --only-show-errors "$FETCH/${SHA[$k]}/${FILE[$k]}" "$dest"
  else cp -- "$INDIR/${FILE[$k]}" "$dest"; fi
done
if [ -n "$FETCH" ]; then
  for k in "${!FILE[@]}"; do
    d=$LIB/${FILE[$k]}; [ -f "$d" ] || d=$IN/${FILE[$k]}
    got=$(sha256sum "$d" | cut -d' ' -f1)
    [ "$got" = "${SHA[$k]}" ] || fail "sha256 mismatch for $k: expected ${SHA[$k]} got $got"
  done
fi
step objects OK "verified=$([ -n "$FETCH" ] && echo yes || echo no-s3-copy)"

# ---- 3. class path ----------------------------------------------------------------------------------------
step classpath START
AJ=$(readlink -f "$LIB/${FILE[assembly-jar]}"); TJ=$(readlink -f "$LIB/${FILE[tests-jar]}")
HCP=$(hadoop classpath --glob | tr ':' '\n' | grep -v -e '^/etc/hadoop/conf$' -e '^$' | paste -sd: -)
[ -n "$HCP" ] || fail "hadoop classpath is empty"
CP="$AJ:$TJ:$HCP"
[ "${#CP}" -lt 120000 ] || fail "class path is ${#CP} bytes, over the 128 KiB single-argument limit"
step classpath OK "bytes=${#CP}"

# ---- 4. ids and the runner function -------------------------------------------------------------------------
TAG=$(printf '%s' "$RUNID" | md5sum | cut -c1-2)
rid() { printf 'run-%s%030d' "$TAG" "$1"; }
TREE="emr primary node local-mode chain for $RUNID"
SNAP=2026-10-03__api-pilot-2026-11-02
DBLP_SNAP=2026-10-03
SRC_SNAP=api-pilot-2026-11-02

STAGES=()
run_stage() { # run_stage <name> <main class> <args...>
  local n=$1 cls=$2; shift 2
  step "$n" START
  local s rc=0; s=$(date +%s)
  # Same command as the proven local chain (demo-run.sh function H); the timeout is an outer cap only.
  # The variable is set ONLY for a YARN stage. A stage on the local runner must not see it: the runners that load a
  # configuration file (cand and later) refuse any SCHOLARCHAIN_ variable that is not documented (run 20: CONFIG_REFUSED).
  local fwenv=(); case ",$YARN_STAGES," in *",$n,"*) fwenv=(SC_HADOOP_FRAMEWORK=yarn) ;; esac
  timeout -k 20 "$STAGE_TO" env ${fwenv[@]+"${fwenv[@]}"} "$JAVA" -XX:-UsePerfData -cp "$CP" "scholarchain.hadoop.$cls" "$@" \
    > "$LOGS/$n.out" 2> "$LOGS/$n.err" &
  CHILD=$!
  wait "$CHILD" || rc=$?
  CHILD=
  if [ -n "$YARN_STAGES" ]; then
    # A timeout or a kill of the runner does not stop a YARN application: kill whatever the stage left, and let the next
    # stage's containers read what this one wrote.
    yarn application -list -appStates RUNNING,ACCEPTED,SUBMITTED 2>/dev/null | grep -o 'application_[0-9_]*' | xargs -r -n1 yarn application -kill >/dev/null 2>&1 || true
    chmod -R a+rX "$WORKD" 2>/dev/null || true
  fi
  STAGES+=("$n:$rc")
  printf '::step:: %s %s %s exit=%s wall=%ss %s\n' "$SELF" "$n" "$([ "$rc" = 0 ] && echo OK || echo FAIL)" "$rc" "$(( $(date +%s)-s ))" \
    "$(grep -m1 -E '^(RESULT )?outcome=' "$LOGS/$n.out" 2>/dev/null || true)"
  if [ "$rc" != 0 ]; then tail -n 20 "$LOGS/$n.out" "$LOGS/$n.err" 2>/dev/null | cut -c1-300 >&2 || true; fail "$n exited $rc"; fi
}
rundir() { grep -m1 '^run.dir=' "$LOGS/$1.out" | cut -d= -f2-; }

# ---- 5. the chain: arguments copied from OUT/demo-run.sh section chain, only paths and ids differ ------------
run_stage j01 LocalPipelineRunner \
  --input "$IN/${FILE[dblp-xml]}" --evidence-class REAL_RESERIALIZED --snapshot "$DBLP_SNAP" \
  --base-commit "$BASE" --tree-statement "$TREE" --run-root "$CH/dblp/runs" --log-dir "$CH/dblp/logs" \
  --reducers 2 --run-id "$(rid 1)"
DBLP=$(rundir j01)

run_stage j02 LocalSourceRunner \
  --input "$IN/${FILE[openalex-jsonl]}" --source OPENALEX --openalex-policy openalex-slice-v1 \
  --evidence-class REAL_API_SAMPLE --snapshot "$SRC_SNAP" --base-commit "$BASE" --tree-statement "$TREE" \
  --run-root "$CH/source/runs" --log-dir "$CH/source/logs" --reducers 2 --run-id "$(rid 2)"
SRC=$(rundir j02)

run_stage idn LocalIdentifierRunner \
  --dblp-run-dir "$DBLP" --dblp-run-id "$(rid 1)" --dblp-snapshot "$DBLP_SNAP" \
  --source-run-dir "$SRC" --source-run-id "$(rid 2)" --source-snapshot "$SRC_SNAP" \
  --snapshot "$SNAP" --base-commit "$BASE" --tree-statement "$TREE" \
  --run-root "$CH/identifier/runs" --log-dir "$CH/identifier/logs" --reducers 2 --run-id "$(rid 3)"
IDN=$(rundir idn)

run_stage cand LocalCandidateRunner \
  --dblp-run-dir "$DBLP" --dblp-run-id "$(rid 1)" --dblp-snapshot "$DBLP_SNAP" \
  --source-run-dir "$SRC" --source-run-id "$(rid 2)" --source-snapshot "$SRC_SNAP" \
  --identifier-run-dir "$IDN" --identifier-run-id "$(rid 3)" --identifier-snapshot "$SNAP" \
  --snapshot "$SNAP" --config "$IN/${FILE[candidate-conf]}" --base-commit "$BASE" --tree-statement "$TREE" \
  --run-root "$CH/candidate/runs" --log-dir "$CH/candidate/logs" --reducers 2 --run-id "$(rid 4)"
CAND=$(rundir cand)

# --scoring-policy-file and --policy-file are the runners' own flags. The local chain used their default
# (the repository's policy file); there is no repository here, so the same bytes are passed by path.
run_stage dec LocalDecisionRunner \
  --candidate-run-dir "$CAND" --candidate-run-id "$(rid 4)" --candidate-snapshot "$SNAP" \
  --snapshot "$SNAP" --run-id "$(rid 5)" --run-root "$CH/decision/runs" \
  --config "$IN/${FILE[decision-conf]}" --scoring-policy-file "$IN/${FILE[scoring-policy]}" \
  --base-commit "$BASE" --tree-statement "$TREE" --log-dir "$CH/decision/logs" --reducers 2
DEC=$(rundir dec)

python3 -I - "$CH/resolution-config.json" "$DBLP" "$SRC" "$IDN" "$CAND" "$DEC" \
  "$(rid 1)" "$(rid 2)" "$(rid 3)" "$(rid 4)" "$(rid 5)" "$SNAP" "$DBLP_SNAP" "$SRC_SNAP" <<'PY'
import json, sys
out, D, S, I, C, E, r1, r2, r3, r4, r5, snap, dsnap, ssnap = sys.argv[1:15]
e = lambda d, r, s: [{"runDir": d, "runId": r, "snapshot": s}]
cfg = {"schemaVersion": "researcher-resolution-run-config-v1", "decision": e(E, r5, snap),
       "candidate": e(C, r4, snap), "identifier": e(I, r3, snap),
       "dblpExtract": e(D, r1, dsnap), "sourceNormalize": e(S, r2, ssnap),
       "identityOptions": ["E5-A", "E6.1-A", "E6.2-A", "E7-B"], "maxClusterMembers": 1024, "otherInputs": []}
open(out, "w").write(json.dumps(cfg, separators=(",", ":")))
PY

run_stage res LocalResolutionRunner \
  --config "$CH/resolution-config.json" --policy-file "$IN/${FILE[resolution-policy]}" --run-id "$(rid 6)" \
  --run-root "$CH/resolution/runs" --base-commit "$BASE" --tree-statement "$TREE" \
  --log-dir "$CH/resolution/logs" --reducers 2
RES=$(rundir res)

run_stage exp LocalGraphExportRunner \
  --upstream-run-dir "$DBLP" --upstream-run-id "$(rid 1)" --snapshot "$DBLP_SNAP" \
  --base-commit "$BASE" --tree-statement "$TREE" --run-root "$CH/export/runs" --log-dir "$CH/export/logs" \
  --reducers 2 --run-id "$(rid 7)"
EXPR=$(rundir exp)

# YARN applications of the stages that ran on YARN (evidence only; a missing yarn command must not fail the chain).
if [ -n "$YARN_STAGES" ]; then yarn application -list -appStates ALL > "$CH/yarn-applications.txt" 2>&1 || true; fi

# ---- 6. verify: outcome, COMMITTED, completion file, counters ---------------------------------------------------
step verify START
python3 -I - "$LOGS" "$WORKD/chain-summary.json" "$RUNID" "$BASE" "$(printf '%s ' "${STAGES[@]}")" \
  "j01=$DBLP|run-completion.json|run.completion" \
  "j02=$SRC|source-run-completion.json|source.run.completion" \
  "idn=$IDN|identifier-run-completion.json|identifier.run.completion" \
  "cand=$CAND|candidate-run-completion.json|candidate.run.completion" \
  "dec=$DEC|decision-run-completion.json|decision.run.completion" \
  "res=$RES|resolution-run-completion.json|resolution.run.completion" \
  "exp=$EXPR|run-outcome.json|export.run.completion" <<'PY' || fail "verification failed (see above)"
import json, os, re, sys
logs, out, runid, base, rcs = sys.argv[1:6]
spec = sys.argv[6:]
rc = dict(x.split(":") for x in rcs.split())
stages, ok = {}, True
for s in spec:
    name, rest = s.split("=", 1)
    rdir, cfile, key = rest.split("|")
    text = open(os.path.join(logs, name + ".out"), encoding="utf-8", errors="replace").read()
    lines = text.splitlines()
    outcome = [l for l in lines if re.match(r"^(RESULT )?outcome=SUCCEEDED( |$)", l)]
    committed = (key + "=COMMITTED") in lines
    exists = os.path.isfile(os.path.join(rdir, cfile))
    counters = {}
    for l in lines:
        m = re.match(r"^counter (\S+) org\.apache\.hadoop\.mapreduce\.TaskCounter MAP_INPUT_RECORDS=(\d+)$", l)
        if m:
            counters[m.group(1)] = int(m.group(2))
    st = {"exit": int(rc.get(name, "-1")), "outcomeSucceeded": bool(outcome), "runCompletionCommitted": committed,
          "completionFile": cfile, "completionFileExists": exists, "runDir": rdir, "mapInputRecords": counters}
    st["ok"] = st["exit"] == 0 and st["outcomeSucceeded"] and committed and exists
    ok = ok and st["ok"]
    stages[name] = st
# MAP_INPUT_RECORDS must be present and positive for the two stages whose runner prints job counters.
mir = {}
for stage_name in ("j01", "exp"):
    mir.update(stages[stage_name]["mapInputRecords"])
ok = ok and mir.get("DblpExtractJob", 0) > 0 and mir.get("GraphCandidateExportJob", 0) > 0
summary = {"schema": "scholarchain-emr-hadoop-chain-summary-v1", "status": "OK" if ok else "FAILED",
           "hadoopMode": "local-runner-on-emr-master", "yarnStages": [x for x in os.environ.get("YARN_STAGES", "").split(",") if x], "demoRunId": runid, "baseCommit": base,
           "mapInputRecords": mir, "stages": stages}
json.dump(summary, open(out, "w"), indent=1, sort_keys=True)
for n, s in stages.items():
    print("stage %-5s exit=%s outcome=%s committed=%s file=%s" % (n, s["exit"], s["outcomeSucceeded"], s["runCompletionCommitted"], s["completionFileExists"]))
print("MAP_INPUT_RECORDS", json.dumps(mir, sort_keys=True))
sys.exit(0 if ok else 1)
PY
step verify OK "summary=$WORKD/chain-summary.json"

# ---- 7. upload (the Terraform role may write only outputs/<run>/hadoop/ and below) ------------------------------
if [ "$UPLOAD" = 1 ]; then
  step upload START "to=$OUTURI"
  EXC=(--exclude '*/hadoop-tmp/*' --exclude '*/jvm-tmp/*')
  "${AWS[@]}" s3 cp --recursive --only-show-errors "${EXC[@]}" "$CH/" "$OUTURI/stages/"
  "${AWS[@]}" s3 cp --recursive --only-show-errors "$LOGS/" "$OUTURI/stdout/"
  "${AWS[@]}" s3 cp --only-show-errors "$WORKD/chain-summary.json" "$OUTURI/chain-summary.json"
  step upload OK
else
  step upload SKIP "no-upload"
fi
step chain OK
echo "HADOOP-CHAIN OK"
