#!/usr/bin/env bash
# Pushes the local 10K and 50K Spark inputs (J09 graph export + J11 resolution run of each scale) to the B2 bucket.
# Written by Claude 2026-11-27. It WRITES to S3 (about 1.9 GB, a few cents), so YOU type it, after `aws login`:
#   export AWS_PROFILE=scholarchain-ohio-cp AWS_REGION=us-east-2
#   bash /home/namkhanh/work/scale-upload.sh           -> preview only (sizes, file counts, destination), writes nothing
#   bash /home/namkhanh/work/scale-upload.sh --go      -> uploads, then verifies file count and bytes against the local copy
# Only reads local files. hadoop-tmp scratch directories are left out. Layout kept as on disk (snapshot=.../run=.../...).
# This does NOT start any compute. Using these inputs on EMR needs a Spark-only plan and read access for the node role
# (a Terraform change that Claude prepares separately and you approve).
set -euo pipefail
GO=0; [ "${1:-}" = "--go" ] && GO=1
: "${AWS_PROFILE:?export AWS_PROFILE=scholarchain-ohio-cp}"; : "${AWS_REGION:?export AWS_REGION=us-east-2}"
H=/home/namkhanh
NS=ohio-o3-20261123-01
S10E="$H/ScholarChain-p4-ordinary-scale-20261122-01/jobs/c10k-j09/snapshot=dblp-20261003-authored-c10k/run=run-480189ae851e0dcc1552f551dfb7eca8"
S50E="$H/ScholarChain-p4-ordinary-scale-20261122-02/jobs/c50k-j09/snapshot=dblp-20261003-authored-c50k/run=run-96ba0d0a885df5671da7740f4e6714ea"
S10R="$H/scholarchain-p5-scale-er-20261122-02/stages/c10k-resolution-01/job/snapshot=scale-c10k-b2-20261122/run=run-2b88cebfc12455849c504f4a259c4def"
S50R="/mnt/k/ScholarChain-private/p5-scale-capacity-entry-02/c50k-k02/work/c50k-resolution-k05/job/snapshot=scale-c50k-b2-20261122/run=run-0b4f601a51b842ea9096390f5ee7c0e2"
# label | local source | destination suffix under scale-inputs/
ITEMS=(
  "c10k export|$S10E/GraphCandidateExportJob/output|c10k/export/snapshot=dblp-20261003-authored-c10k/run=run-480189ae851e0dcc1552f551dfb7eca8/GraphCandidateExportJob/output"
  "c10k resolution|$S10R|c10k/resolution/snapshot=scale-c10k-b2-20261122/run=run-2b88cebfc12455849c504f4a259c4def"
  "c50k export|$S50E/GraphCandidateExportJob/output|c50k/export/snapshot=dblp-20261003-authored-c50k/run=run-96ba0d0a885df5671da7740f4e6714ea/GraphCandidateExportJob/output"
  "c50k resolution|$S50R|c50k/resolution/snapshot=scale-c50k-b2-20261122/run=run-0b4f601a51b842ea9096390f5ee7c0e2"
)
ACCT=$(aws sts get-caller-identity --query Account --output text)
B=scholarchain-b2-$ACCT-us-east-2
DEST=s3://$B/runs/$NS/working/scale-inputs
echo "destination: s3://scholarchain-b2-<account>-us-east-2/runs/$NS/working/scale-inputs/"
df -h /mnt/k | tail -1
MAN=/home/namkhanh/work/scale-upload-manifest.sha256
: > "$MAN.tmp"
for it in "${ITEMS[@]}"; do
  IFS='|' read -r label src rel <<<"$it"
  [ -d "$src" ] || { echo "MISSING source: $label ($src)"; exit 1; }
  n=$(find "$src" -type f -not -path '*/hadoop-tmp/*' | wc -l)
  b=$(find "$src" -type f -not -path '*/hadoop-tmp/*' -printf '%s\n' | awk '{s+=$1} END{print s+0}')
  printf '  %-16s %6d files %10.1f MB\n' "$label" "$n" "$(echo "$b/1048576" | bc -l)"
  ( cd "$src" && find . -type f -not -path '*/hadoop-tmp/*' -print0 | sort -z | xargs -0 sha256sum | sed "s|  \./|  $rel/|" ) >> "$MAN.tmp"
done
mv "$MAN.tmp" "$MAN"; echo "local sha256 manifest: $MAN ($(wc -l < "$MAN") files)"
[ "$GO" = 1 ] || { echo "preview only. Run again with --go to upload."; exit 0; }
for it in "${ITEMS[@]}"; do
  IFS='|' read -r label src rel <<<"$it"
  aws s3 sync --only-show-errors --exclude '*/hadoop-tmp/*' "$src" "$DEST/$rel"
  n=$(find "$src" -type f -not -path '*/hadoop-tmp/*' | wc -l)
  b=$(find "$src" -type f -not -path '*/hadoop-tmp/*' -printf '%s\n' | awk '{s+=$1} END{print s+0}')
  r=$(aws s3 ls "$DEST/$rel/" --recursive --summarize | awk '/Total Objects/{o=$3} /Total Size/{z=$3} END{print o" "z}')
  if [ "$r" = "$n $b" ]; then echo "OK       $label: $n objects, $b bytes match"; else echo "MISMATCH $label: local '$n $b' vs S3 '$r'"; exit 1; fi
done
cp "$MAN" /home/namkhanh/work/scale-upload-manifest.uploaded.sha256
echo "all four uploaded and verified. Tell Claude: the Spark-only EMR plan for 10K/50K comes next."
