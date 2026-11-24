#!/usr/bin/env bash
# usage: fingerprint.sh <outdir>  ; writes per-input sorted sha256 lists and a summary
set -euo pipefail
OUT="$1"; mkdir -p "$OUT"
declare -A D=(
 [b2-j11]=/home/namkhanh/ScholarChain/modules/hadoop/target/5a/real-728/b2/j11/runs/snapshot=2026-10-03__openalex-venue-year-2026-11-11/run=run-5a72800000000000000000000000b2c0
 [4e-j11]=/home/namkhanh/ScholarChain/modules/hadoop/target/5a/real-728/4e/j11/runs/snapshot=2026-10-03__api-pilot-2026-11-02/run=run-5a728000000000000000000000004ec0
 [b2-j09]=/home/namkhanh/ScholarChain-phase06-integration/modules/hadoop/target/phase06-int/j09/b2/runs/snapshot=2026-10-03/run=run-6e09000000000000000000000000b201/GraphCandidateExportJob/output
 [4e-j09]=/home/namkhanh/ScholarChain-phase06-integration/modules/hadoop/target/phase06-int/j09/4e/runs/snapshot=2026-10-03/run=run-6e090000000000000000000000004e01/GraphCandidateExportJob/output
)
: > "$OUT/summary.txt"
for k in b2-j11 4e-j11 b2-j09 4e-j09; do
  (cd "${D[$k]}" && find . -type f -print0 | LC_ALL=C sort -z | xargs -0 sha256sum) > "$OUT/$k.sha256"
  n=$(wc -l < "$OUT/$k.sha256"); fp=$(sha256sum "$OUT/$k.sha256" | cut -d' ' -f1)
  echo "$k files=$n treeFingerprint=$fp dir=${D[$k]}" >> "$OUT/summary.txt"
done
{
 echo "b2 J11 completion: $(sha256sum "${D[b2-j11]}/resolution-run-completion.json" | cut -d' ' -f1)"
 echo "4e J11 completion: $(sha256sum "${D[4e-j11]}/resolution-run-completion.json" | cut -d' ' -f1)"
 echo "b2 J09 graph-export-manifest: $(sha256sum "${D[b2-j09]}/graph-export-manifest.json" | cut -d' ' -f1)"
 echo "4e J09 graph-export-manifest: $(sha256sum "${D[4e-j09]}/graph-export-manifest.json" | cut -d' ' -f1)"
} >> "$OUT/summary.txt"
cat "$OUT/summary.txt"
