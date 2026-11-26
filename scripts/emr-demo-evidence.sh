#!/usr/bin/env bash
# scripts/emr-demo-evidence.sh: READ-ONLY evidence collection after the single-run EMR demo
# (infra/emr-b2/demo-single). Owner: infra-engineer.
#
# It never creates, resizes, stops or terminates anything, never touches Terraform or IAM, and never
# writes to AWS. Calls used: sts get-caller-identity, emr describe-cluster / list-steps / describe-step /
# list-instances, s3api list-objects-v2, s3 cp (download only). It prints DEMO PROVEN only when every
# check below was observed to succeed; any other outcome prints DEMO NOT PROVEN (exit 1). An AWS or
# parse error never aborts silently: it writes EVIDENCE.json with status FAILED, then exits nonzero.
#
# Usage: scripts/emr-demo-evidence.sh --cluster-id j-XXXX --demo-run-id ID
#          [--bucket NAME] [--evidence-root DIR] [--max-download-mib 256]
#   Needs AWS_PROFILE (a profile NAME) and AWS_REGION=us-east-2 in the environment, as for every script here.
#   Evidence root default: $SCHOLARCHAIN_EVIDENCE_ROOT, else <repo>/infra/emr-b2/demo-single/evidence
#   (git-ignored by that directory's .gitignore; never /tmp).
# Checks required for DEMO PROVEN (all observed, none assumed):
#   1. account is 123456789012 and region us-east-2 (hard stop otherwise)
#   2. the cluster is named scholarchain-demo-<ID>, carries tag scholarchain:demo-run-id = <ID>, and its
#      state is TERMINATED (RUNNING, WAITING, TERMINATING and TERMINATED_WITH_ERRORS all fail)
#   3. exactly two steps, demo-collab-graph and demo-r4-verifier, both COMPLETED with ActionOnFailure
#      TERMINATE_CLUSTER, and their recorded command lines equal the pinned expectation token for token
#      (jar sha, export, J11 run, window, policy, lpa seed, expected graph run id, output prefixes)
#   4. the downloaded graph manifest collab-graph-run-manifest.json has status COMPLETE and mentions the
#      expected graph run id (whole-string equality or embedded in a longer string value anywhere in the
#      manifest); the only run=<id> directory under out/graph is the expected one (mandatory)
#   5. the downloaded r4-verification-summary.json has status PASS
# The expected graph run id is run-<md5("scholarchain-demo-graph:<ID>")>, the same rule as locals.tf.
# The pins below mirror infra/emr-b2/demo-single/locals.tf; if they drift the check fails closed.
# Output: <evidence-root>/emr-demo-evidence-<UTC>-<pid>/ with cluster.json, steps.json, step-*.json,
#   instances.json, receipts-listing.json, outputs-listing.tsv (key, bytes), outputs.sha256 (sha256 of every
#   downloaded file), out/, EVIDENCE.json (status PROVEN | NOT_PROVEN | FAILED).
set -Eeuo pipefail
. "$(dirname "${BASH_SOURCE[0]}")/lib/common.sh"
sc_init emr-demo-evidence

readonly ACCOUNT=123456789012 REGION=us-east-2 NS=ohio-o3-20261123-01
CLUSTER= RUNID= BUCKET=scholarchain-b2-123456789012-us-east-2
EVID_ROOT=${SCHOLARCHAIN_EVIDENCE_ROOT:-$SC_ROOT/infra/emr-b2/demo-single/evidence} MAX_MIB=256
RUN= LAST_STEP=none REASON= CSTATE=UNKNOWN

step() { LAST_STEP="$1 $2"; sc_step "$@"; }

# Write a FAILED EVIDENCE.json once, unless a verdict already wrote one. Never itself fails the script.
write_failed() { # write_failed <reason>
  { [ -n "$RUN" ] && [ -d "$RUN" ] && [ ! -e "$RUN/EVIDENCE.json" ]; } || return 0
  python3 -I - "$RUN/EVIDENCE.json" "$1" "$LAST_STEP" "$CLUSTER" "$RUNID" "$NS" "$BUCKET" "$CSTATE" <<'PY' || true
import datetime as dt, json, sys
path, reason, last, cluster, run_id, ns, bucket, cstate = sys.argv[1:9]
ev = {"schema": "scholarchain-emr-demo-evidence-v1", "status": "FAILED", "demoProven": False,
      "writtenAtUtc": dt.datetime.now(dt.timezone.utc).strftime("%Y-%m-%dT%H:%M:%SZ"),
      "reason": reason, "lastStep": last, "clusterId": cluster, "demoRunId": run_id,
      "dataNamespace": ns, "bucket": bucket, "clusterStateObserved": cstate,
      "notes": ["Collection did not finish. Nothing here proves the demo. Fix the cause and re-run; the script is read-only.",
                "The NAT gateway and EIP keep billing until the owner-typed destroy of infra/emr-b2/demo-single."]}
json.dump(ev, open(path, "w"), indent=1, sort_keys=True)
PY
}
on_exit() {
  local rc=$?
  trap - EXIT
  if [ "$rc" -ne 0 ]; then
    write_failed "${REASON:-aborted at step ${LAST_STEP} with exit ${rc}}"
    [ -z "$RUN" ] || printf 'evidence: %s/EVIDENCE.json (status FAILED unless a verdict was written)\n' "$RUN" >&2
  fi
  exit "$rc"
}
trap on_exit EXIT
fail() { REASON=$1; printf '::step:: %s fatal FAIL %s\n' "$SC_SCRIPT" "$1" >&2; exit 1; }

while [ $# -gt 0 ]; do
  case "$1" in
    --cluster-id) CLUSTER=$(sc_arg "$1" "${2:-}"); shift 2 ;;
    --demo-run-id) RUNID=$(sc_arg "$1" "${2:-}"); shift 2 ;;
    --bucket) BUCKET=$(sc_arg "$1" "${2:-}"); shift 2 ;;
    --evidence-root) EVID_ROOT=$(sc_arg "$1" "${2:-}"); shift 2 ;;
    --max-download-mib) MAX_MIB=$(sc_arg "$1" "${2:-}"); shift 2 ;;
    --help|-h) sed -n '2,36p' "$0"; exit 0 ;;
    *) sc_die $SC_EX_USAGE "unknown argument $1" ;;
  esac
done
[ -n "$CLUSTER" ] && [ -n "$RUNID" ] || sc_die $SC_EX_USAGE "--cluster-id and --demo-run-id are required"
[[ "$CLUSTER" =~ ^j-[A-Z0-9]{8,20}$ ]] || sc_die $SC_EX_USAGE "cluster id must look like j-XXXXXXXXXXXXX"
[[ "$RUNID" =~ ^[a-z0-9][a-z0-9-]{6,38}[a-z0-9]$ ]] || sc_die $SC_EX_USAGE "demo run id must match ^[a-z0-9-]{8,40}$ (no leading or trailing hyphen)"
[[ "$MAX_MIB" =~ ^[0-9]{1,5}$ ]] || sc_die $SC_EX_USAGE "--max-download-mib must be a number"
sc_need aws; sc_need python3; sc_need sha256sum

export AWS_PAGER="" AWS_DEFAULT_OUTPUT=json
[ "${AWS_REGION:-${AWS_DEFAULT_REGION:-}}" = "$REGION" ] || sc_die $SC_EX_REFUSED "AWS_REGION must equal $REGION"
AWS=(aws --region "$REGION")

# The run directory exists before the first AWS call, so every later failure leaves an EVIDENCE.json.
RUN=$(sc_new_run_dir "$EVID_ROOT"); step evidence OK "dir=$RUN"

step identity START
sc_verify_identity "$ACCOUNT" "$REGION"
step identity OK "account=$ACCOUNT region=$REGION"

GRAPH_PFX="runs/${NS}/working/outputs/${RUNID}/graph/"
R4_PFX="runs/${NS}/working/outputs/${RUNID}/r4/"
CKPT_PFX="runs/${NS}/checkpoints/${RUNID}/"
RECEIPTS_PFX="runs/${NS}/receipts/j11-localization/"

# ---- 1. cluster -------------------------------------------------------------------------------------
step cluster START
"${AWS[@]}" emr describe-cluster --cluster-id "$CLUSTER" > "$RUN/cluster.json" \
  || fail "describe-cluster failed for $CLUSTER"
CSTATE= CREASON= CNAME= CTAG=
read -r CSTATE CREASON CNAME CTAG < <(python3 -I - "$RUN/cluster.json" <<'PY'
import json, sys
c = json.load(open(sys.argv[1]))["Cluster"]
tags = {t["Key"]: t["Value"] for t in c.get("Tags", [])}
st = c["Status"]
print(st["State"], st.get("StateChangeReason", {}).get("Code", "NONE"), c.get("Name", "NONE") or "NONE",
      tags.get("scholarchain:demo-run-id", "NONE"))
PY
) || true
[ -n "$CSTATE" ] && [ -n "$CTAG" ] || fail "cannot parse describe-cluster output"
step cluster OK "state=$CSTATE reason=$CREASON name=$CNAME tag=$CTAG"
IDENT_OK=false
{ [ "$CTAG" = "$RUNID" ] && [ "$CNAME" = "scholarchain-demo-${RUNID}" ]; } && IDENT_OK=true
$IDENT_OK || printf 'cluster name/tag is %s / %s, expected scholarchain-demo-%s / %s\n' "$CNAME" "$CTAG" "$RUNID" "$RUNID" >&2

# ---- 2. steps -----------------------------------------------------------------------------------------
step steps START
"${AWS[@]}" emr list-steps --cluster-id "$CLUSTER" > "$RUN/steps.json" || fail "list-steps failed"
STEP_IDS=$(python3 -I -c '
import json, sys
for s in json.load(open(sys.argv[1]))["Steps"]:
    print(s["Id"])' "$RUN/steps.json") || fail "cannot parse list-steps output"
for sid in $STEP_IDS; do
  [[ "$sid" =~ ^s-[A-Z0-9]{8,20}$ ]] || fail "unexpected step id $sid"
  "${AWS[@]}" emr describe-step --cluster-id "$CLUSTER" --step-id "$sid" > "$RUN/step-$sid.json" \
    || fail "describe-step failed for $sid"
done
python3 -I - "$RUN/steps.json" <<'PY' || fail "cannot print steps"
import json, sys
for s in json.load(open(sys.argv[1]))["Steps"]:
    st = s["Status"]; tl = st.get("Timeline", {})
    print("step %s name=%s state=%s start=%s end=%s" % (s["Id"], s["Name"], st["State"], tl.get("StartDateTime"), tl.get("EndDateTime")))
PY
step steps OK

# ---- 3. nodes and J11 localization receipts (informational) ----------------------------------------------
step nodes START
"${AWS[@]}" emr list-instances --cluster-id "$CLUSTER" > "$RUN/instances.json" || fail "list-instances failed"
"${AWS[@]}" s3api list-objects-v2 --bucket "$BUCKET" --prefix "$RECEIPTS_PFX" > "$RUN/receipts-listing.json" \
  || fail "cannot list the receipts prefix"
step nodes OK

# ---- 4. outputs: list with sizes, refuse oversize, download, hash ---------------------------------------
step outputs START
: > "$RUN/outputs-listing.tsv"
for pfx in "$GRAPH_PFX" "$R4_PFX" "$CKPT_PFX"; do
  "${AWS[@]}" s3api list-objects-v2 --bucket "$BUCKET" --prefix "$pfx" > "$RUN/listing.tmp.json" \
    || fail "cannot list $pfx (a list error is not an empty prefix)"
  python3 -I - "$RUN/listing.tmp.json" >> "$RUN/outputs-listing.tsv" <<'PY' || fail "cannot parse the listing of $pfx"
import json, sys
d = json.load(open(sys.argv[1]))
for o in d.get("Contents", []):
    print("%s\t%d" % (o["Key"], o["Size"]))
if d.get("IsTruncated"):
    print("TRUNCATED_LISTING\t0")
PY
done
rm -f "$RUN/listing.tmp.json"
if grep -q '^TRUNCATED_LISTING' "$RUN/outputs-listing.tsv"; then fail "a listing was truncated (more than 1000 keys); refusing to claim completeness"; fi
TOTAL=$(awk -F'\t' '$1 ~ /\/working\/outputs\// {s+=$2} END {print s+0}' "$RUN/outputs-listing.tsv")
[ "$TOTAL" -le $((MAX_MIB * 1048576)) ] || fail "outputs total $TOTAL bytes exceeds --max-download-mib $MAX_MIB"
mkdir -p "$RUN/out/graph" "$RUN/out/r4"
"${AWS[@]}" s3 cp --recursive --only-show-errors "s3://${BUCKET}/${GRAPH_PFX}" "$RUN/out/graph/" 2> "$RUN/download-graph.stderr" \
  || fail "download of the graph output failed (see $RUN/download-graph.stderr)"
"${AWS[@]}" s3 cp --recursive --only-show-errors "s3://${BUCKET}/${R4_PFX}" "$RUN/out/r4/" 2> "$RUN/download-r4.stderr" \
  || fail "download of the R4 output failed (see $RUN/download-r4.stderr)"
( cd "$RUN" && find out -type f -print0 | sort -z | xargs -0 -r sha256sum ) > "$RUN/outputs.sha256" \
  || fail "cannot hash the downloaded outputs"
step outputs OK "bytes=$TOTAL files=$(wc -l < "$RUN/outputs.sha256")"

# ---- 5. verdict (observed values only) --------------------------------------------------------------------
step verdict START
set +e
python3 -I - "$RUN" "$CLUSTER" "$RUNID" "$CSTATE" "$CREASON" "$IDENT_OK" "$NS" "$BUCKET" <<'PY'
import datetime as dt, glob, hashlib, json, os, shlex, sys
run, cluster, run_id, cstate, creason, ident_ok, ns, bucket = sys.argv[1:9]
ident_ok = ident_ok == "true"

# ---- pins: mirror infra/emr-b2/demo-single/locals.tf ----
JAR_SHA = "04f1824430daba2a8ca71f7800f41a12c777e590a96054b96c706a54bbfa82f3"
JAR_URI = "s3://%s/artifacts/%s/sparkAnalytics-assembly-0.1.0-SNAPSHOT.jar" % (bucket, JAR_SHA)
EXPORT = "s3://%s/runs/ohio-o1-20261121-01/inputs/j09/producer/run-3eb2dddd506debf1009dd2bdc2d3250b" % bucket
J11_RUN, J11_SNAP = "run-5c8846c077e72153036a3368fc34847d", "ohio10-dec-v1"
J11_LOCAL = "/mnt/var/tmp/scholarchain-b2/%s/j11" % ns
exp_run = "run-" + hashlib.md5(("scholarchain-demo-graph:" + run_id).encode()).hexdigest()
graph_out = "s3://%s/runs/%s/working/outputs/%s/graph" % (bucket, ns, run_id)
r4_out = "s3://%s/runs/%s/working/outputs/%s/r4" % (bucket, ns, run_id)
ckpt = "s3://%s/runs/%s/checkpoints/%s/graph" % (bucket, ns, run_id)
common = ["--export", EXPORT, "--resolution-run", J11_LOCAL, "--resolution-run-id", J11_RUN,
          "--resolution-snapshot", J11_SNAP]
SUBMIT_HEAD = ["env", "LC_ALL=C.UTF-8", "LANG=C.UTF-8", "spark-submit", "--deploy-mode", "cluster", "--master", "yarn",
               "--conf", "spark.yarn.appMasterEnv.LC_ALL=C.UTF-8", "--conf", "spark.yarn.appMasterEnv.LANG=C.UTF-8",
               "--conf", "spark.executorEnv.LC_ALL=C.UTF-8", "--conf", "spark.executorEnv.LANG=C.UTF-8"]
exp_graph = SUBMIT_HEAD + [
             "--class", "scholarchain.spark.collab.CollabGraphJob", JAR_URI] + common + [
            "--mapping-kind", "resolution", "--windows", "1973-2022",
            "--incomplete-work-policy", "G4-RESOLVED-PAIRS-v0", "--graph-run-id", exp_run,
            "--lpa-seed", "0", "--checkpoint-dir", ckpt, "--out", graph_out]
exp_r4 = SUBMIT_HEAD + [
          "--class", "scholarchain.spark.collab.CollabEdgeEvidenceVerifier", JAR_URI,
          "--graph-run", "%s/run=%s" % (graph_out, exp_run)] + common + ["--out", r4_out]

def pinned(step, expected, max_timeout):
    """True when the recorded command is `bash -c 'timeout -k 30 N <expected...>'` with N in 60..max."""
    cfg = step.get("config") or {}
    args = cfg.get("Args") or []
    if cfg.get("Jar") != "command-runner.jar" or len(args) != 3 or args[:2] != ["bash", "-c"]:
        return False
    tok = shlex.split(args[2])
    if tok[:3] != ["timeout", "-k", "30"] or len(tok) < 5 or not tok[3].isdigit():
        return False
    return 60 <= int(tok[3]) <= max_timeout and tok[4:] == expected

steps = {}
for p in glob.glob(os.path.join(run, "step-s-*.json")):
    s = json.load(open(p))["Step"]
    steps[s["Name"]] = {"id": s["Id"], "state": s["Status"]["State"], "timeline": s["Status"].get("Timeline"),
                        "failure": s["Status"].get("FailureDetails"), "actionOnFailure": s.get("ActionOnFailure"),
                        "config": s.get("Config")}
listed = json.load(open(os.path.join(run, "steps.json")))["Steps"]
def find(root, name):
    for dirpath, _, names in os.walk(root):
        if name in names:
            return os.path.join(dirpath, name)
    return None
def load(path):
    if not path:
        return None
    try:
        return json.load(open(path))
    except Exception:
        return "UNREADABLE"
def strings(o):
    if isinstance(o, str):
        yield o
    elif isinstance(o, dict):
        for v in o.values():
            yield from strings(v)
    elif isinstance(o, list):
        for v in o:
            yield from strings(v)
gm = load(find(os.path.join(run, "out", "graph"), "collab-graph-run-manifest.json"))
rs = load(find(os.path.join(run, "out", "r4"), "r4-verification-summary.json"))
graph_status = gm.get("status") if isinstance(gm, dict) else gm
r4_status = rs.get("status") if isinstance(rs, dict) else rs
run_dirs = set()
for dirpath, dirnames, _ in os.walk(os.path.join(run, "out", "graph")):
    run_dirs.update(d for d in dirnames if d.startswith("run="))
g = steps.get("demo-collab-graph", {}); r = steps.get("demo-r4-verifier", {})
inst = json.load(open(os.path.join(run, "instances.json")))["Instances"]
ids = sorted(i["Ec2InstanceId"] for i in inst if i.get("Ec2InstanceId"))
rec = json.load(open(os.path.join(run, "receipts-listing.json"))).get("Contents", [])
rec_ids = {o["Key"].rsplit("/", 1)[-1][:-5] for o in rec if o["Key"].endswith(".json")}
missing = [i for i in ids if i not in rec_ids]
checks = {
    "clusterNameAndTag": ident_ok,
    "clusterTerminated": cstate == "TERMINATED",
    "exactlyTwoNamedSteps": sorted(s["Name"] for s in listed) == ["demo-collab-graph", "demo-r4-verifier"],
    "graphStepCompleted": g.get("state") == "COMPLETED",
    "r4StepCompleted": r.get("state") == "COMPLETED",
    "stepsTerminateOnFailure": g.get("actionOnFailure") == "TERMINATE_CLUSTER" and r.get("actionOnFailure") == "TERMINATE_CLUSTER",
    "graphStepArgsPinned": pinned(g, exp_graph, 1800),
    "r4StepArgsPinned": pinned(r, exp_r4, 1200),
    "graphManifestComplete": graph_status == "COMPLETE",
    "graphRunIdMatchesExpected": run_dirs == {"run=" + exp_run} and isinstance(gm, dict) and any(exp_run in v for v in strings(gm)),
    "r4SummaryPass": r4_status == "PASS",
}
proven = all(checks.values())
ev = {
    "schema": "scholarchain-emr-demo-evidence-v1", "status": "PROVEN" if proven else "NOT_PROVEN",
    "writtenAtUtc": dt.datetime.now(dt.timezone.utc).strftime("%Y-%m-%dT%H:%M:%SZ"),
    "clusterId": cluster, "demoRunId": run_id, "dataNamespace": ns, "bucket": bucket,
    "expectedGraphRunId": exp_run, "graphRunDirsFound": sorted(run_dirs),
    "clusterState": cstate, "clusterStateChangeReason": creason,
    "steps": steps, "graphManifestStatus": graph_status, "r4SummaryStatus": r4_status,
    "nodes": ids, "nodesWithoutJ11Receipt": missing,
    "checks": checks, "demoProven": proven,
    "notes": ["Success is claimed only from observed step states, pinned step commands and the downloaded manifest and summary statuses.",
              "The graph manifest's run id field name is not known to this script; the id is matched as a substring of any string value in the manifest, and (mandatory) by the run=<id> output directory.",
              "Missing J11 receipts are informational: the receipt prefix is shared with earlier runs.",
              "The NAT gateway and EIP keep billing until the owner-typed destroy of infra/emr-b2/demo-single."],
}
json.dump(ev, open(os.path.join(run, "EVIDENCE.json"), "w"), indent=1, sort_keys=True)
print("cluster : %s state=%s reason=%s" % (cluster, cstate, creason))
print("graph   : step=%s manifest=%s expected-run-id=%s" % (g.get("state", "MISSING"), graph_status, exp_run))
print("r4      : step=%s summary=%s" % (r.get("state", "MISSING"), r4_status))
print("nodes   : %d, without J11 receipt: %d" % (len(ids), len(missing)))
for k, v in sorted(checks.items()):
    print("check %-28s %s" % (k, "OK" if v else "FAIL"))
if cstate != "TERMINATED":
    print("WARNING: cluster is %s, not TERMINATED; if the hard deadline has passed the owner stops it (README)." % cstate)
print("DEMO PROVEN" if proven else "DEMO NOT PROVEN")
sys.exit(0 if proven else 1)
PY
RC=$?
set -e
if [ "$RC" = 0 ]; then step verdict OK "DEMO PROVEN"; else step verdict FAIL "DEMO NOT PROVEN"; fi
printf 'evidence: %s/EVIDENCE.json\nREMINDER: the NAT gateway and EIP bill until the root is destroyed (README, Teardown).\n' "$RUN"
exit "$RC"
