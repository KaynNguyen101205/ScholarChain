#!/usr/bin/env bash
# scripts/scale-hadoop-upload.sh: PRINTS the two put-object commands the owner types to publish the c10k scale-Hadoop
# objects (the runner script and the bundle tar of scale/make_c10k_bundle.py), plus the matching terraform variable lines.
# Owner: infra-engineer. It NEVER runs an AWS call and never runs a printed command; it only reads local files (sha256sum).
#
# Usage: scripts/scale-hadoop-upload.sh --bundle PATH/scale-c10k-bundle.tar
# Each object goes to s3://BUCKET/artifacts/<sha256>/<fixed name> with --if-none-match '*' and --checksum-algorithm SHA256.
set -Eeuo pipefail
SELF=scale-hadoop-upload
fail() { printf '::step:: %s fatal FAIL %s\n' "$SELF" "$*" >&2; exit 1; }
HERE=$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)
BUNDLE=
# NOTE: the account number in this bucket name is the masked placeholder used throughout the repository; replace it with your real
# account (the bucket is scholarchain-b2-<account>-us-east-2) before typing a printed command.
BUCKET=scholarchain-b2-123456789012-us-east-2 PROFILE=scholarchain-ohio REGION=us-east-2
while [ $# -gt 0 ]; do
  case "$1" in
    --bundle) [ -n "${2:-}" ] || fail "$1 needs a value"; BUNDLE=$2; shift 2 ;;
    --help|-h) sed -n '2,8p' "$0"; exit 0 ;;
    *) fail "unknown argument $1" ;;
  esac
done
[ -f "$BUNDLE" ] || fail "--bundle must be an existing file"
command -v sha256sum >/dev/null || fail "sha256sum not found"
SS=$(sha256sum "$HERE/emr-hadoop-scale.sh" | cut -d' ' -f1)
BS=$(sha256sum "$BUNDLE" | cut -d' ' -f1)
echo "# Scale-Hadoop objects. Nothing below has been run. Type each put-object yourself, with a login that can write artifacts/."
printf "aws s3api put-object --profile %s --region %s --bucket %s --key artifacts/%s/emr-hadoop-scale.sh --body '%s' --if-none-match '*' --checksum-algorithm SHA256\n" \
  "$PROFILE" "$REGION" "$BUCKET" "$SS" "$HERE/emr-hadoop-scale.sh"
printf "aws s3api put-object --profile %s --region %s --bucket %s --key artifacts/%s/scale-c10k-bundle.tar --body '%s' --if-none-match '*' --checksum-algorithm SHA256\n" \
  "$PROFILE" "$REGION" "$BUCKET" "$BS" "$BUNDLE"
echo
echo "# terraform variables for infra/emr-b2/demo-h2s (together with scale_label = \"c10k\" and the v2 spark_jar_sha256):"
echo "enable_scale_hadoop_step   = true"
echo "scale_hadoop_script_sha256 = \"$SS\""
echo "scale_hadoop_bundle_sha256 = \"$BS\""
