#!/usr/bin/env bash
# scripts/emr-hadoop-upload.sh: PRINTS the exact commands the owner types to put the Hadoop-chain objects
# into S3, plus the matching terraform variable lines. Owner: infra-engineer.
#
# It NEVER executes an AWS call, never writes to S3 and never runs a printed command. It reads local files
# only (sha256sum, and git rev-parse/status for the base commit hint).
#
# Usage: scripts/emr-hadoop-upload.sh --assembly-jar PATH --tests-jar PATH [--repo DIR]
#   --assembly-jar  sbt hadoop/assembly output (hadoop-assembly-0.1.0-SNAPSHOT.jar)
#   --tests-jar     sbt hadoop/Test/packageBin output (the seven Local*Runner mains live in test sources;
#                   it is uploaded under the fixed name hadoop-tests-0.1.0-SNAPSHOT.jar)
#   --repo          the clean checkout the inputs come from (default: this repository)
# Each object goes to s3://BUCKET/artifacts/<sha256>/<fixed name>, one put-object per object, with
# --if-none-match '*' (create only) and --checksum-algorithm SHA256, from the owner's own profile.
# The names are the same table as scripts/emr-hadoop-chain.sh and infra/emr-b2/demo-single/locals.tf.
set -Eeuo pipefail
SELF=emr-hadoop-upload
fail() { printf '::step:: %s fatal FAIL %s\n' "$SELF" "$*" >&2; exit 1; }
HERE=$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)
REPO=$(cd "$HERE/.." && pwd) AJ= TJ=
BUCKET=scholarchain-b2-123456789012-us-east-2 PROFILE=scholarchain-ohio REGION=us-east-2
while [ $# -gt 0 ]; do
  case "$1" in
    --assembly-jar) [ -n "${2:-}" ] || fail "$1 needs a value"; AJ=$2; shift 2 ;;
    --tests-jar) [ -n "${2:-}" ] || fail "$1 needs a value"; TJ=$2; shift 2 ;;
    --repo) [ -n "${2:-}" ] || fail "$1 needs a value"; REPO=$(cd "$2" && pwd); shift 2 ;;
    --help|-h) sed -n '2,19p' "$0"; exit 0 ;;
    *) fail "unknown argument $1" ;;
  esac
done
[ -f "$AJ" ] && [ -f "$TJ" ] || fail "--assembly-jar and --tests-jar must be existing files"
command -v sha256sum >/dev/null || fail "sha256sum not found"

# name | tfvars key | fixed S3 file name | local path
ROWS=(
  "script|hadoop_script_sha256|emr-hadoop-chain.sh|$HERE/emr-hadoop-chain.sh"
  "assembly-jar|hadoop_jar_sha256|hadoop-assembly-0.1.0-SNAPSHOT.jar|$AJ"
  "tests-jar|hadoop_tests_jar_sha256|hadoop-tests-0.1.0-SNAPSHOT.jar|$TJ"
  "dblp-xml|dblp_xml|dblp-real-sample.xml|$REPO/datasets/samples/dblp-real/dblp-real-sample.xml"
  "openalex-jsonl|openalex_jsonl|openalex-works.minimized.jsonl|$REPO/datasets/samples/api-pilot/openalex/openalex-works.minimized.jsonl"
  "candidate-conf|candidate_conf|demo-a.conf|$REPO/tests/adversarial/hadoop/expected/configs/demo-a.conf"
  "decision-conf|decision_conf|decision-local-profile-v1.conf|$REPO/modules/hadoop/src/test/resources/decision/decision-local-profile-v1.conf"
  "scoring-policy|scoring_policy|match-scoring-v1.md|$REPO/modules/entity-resolution/policy/match-scoring-v1.md"
  "resolution-policy|resolution_policy|researcher-resolution-v1.md|$REPO/modules/entity-resolution/policy/researcher-resolution-v1.md"
)

echo "# Hadoop-chain objects. Nothing below has been run. Type each put-object yourself, with a login that"
echo "# is valid for account 123456789012; a second run of the same command fails (create-only) and that is correct."
echo "# Files read: $REPO"
TFV=()
for row in "${ROWS[@]}"; do
  IFS='|' read -r name tfkey fname path <<<"$row"
  [ -f "$path" ] || fail "missing file for $name: $path"
  sha=$(sha256sum "$path" | cut -d' ' -f1)
  size=$(stat -c %s "$path")
  printf '\n# %s  (%s bytes, sha256 %s)\n' "$name" "$size" "$sha"
  printf "aws s3api put-object --profile %s --region %s --bucket %s --key artifacts/%s/%s --body '%s' --if-none-match '*' --checksum-algorithm SHA256\n" \
    "$PROFILE" "$REGION" "$BUCKET" "$sha" "$fname" "$path"
  TFV+=("$tfkey|$sha")
done

HEADSHA=$(git -C "$REPO" rev-parse HEAD 2>/dev/null || echo UNKNOWN)
DIRTY=$(git -C "$REPO" status --porcelain -- datasets/samples/dblp-real datasets/samples/api-pilot/openalex \
  tests/adversarial/hadoop/expected/configs modules/hadoop/src/test/resources/decision \
  modules/entity-resolution/policy/match-scoring-v1.md modules/entity-resolution/policy/researcher-resolution-v1.md 2>/dev/null | wc -l || true)
echo
echo "# Terraform variables for infra/emr-b2/demo-single (add to demo.auto.tfvars; no secrets):"
echo "enable_hadoop_step        = true"
echo "hadoop_base_commit        = \"$HEADSHA\"   # must be the commit the jars were built from"
for t in "${TFV[@]}"; do
  k=${t%%|*}; v=${t#*|}
  case "$k" in hadoop_*) printf '%-25s = "%s"\n' "$k" "$v" ;; esac
done
echo "hadoop_inputs_sha256 = {"
for t in "${TFV[@]}"; do
  k=${t%%|*}; v=${t#*|}
  case "$k" in hadoop_*) ;; *) printf '  %-18s = "%s"\n' "$k" "$v" ;; esac
done
echo "}"
[ "$DIRTY" = 0 ] || echo "# WARNING: $DIRTY of the input paths differ from HEAD in $REPO; the base commit would not describe the uploaded bytes."
echo "# After the nine put-object lines succeed and the variables are in place: terraform plan, human review, owner-typed apply."
