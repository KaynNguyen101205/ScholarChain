#!/usr/bin/env bash
OUT=/home/namkhanh/ScholarChain/target/phase-2b-logs/deps
mkdir -p "$OUT/osv-resolved"
fail=0; n=0
while IFS=$'\t' read -r pkg v; do
  f="$OUT/osv-resolved/${pkg//:/__}__$v.json"
  code=$(curl -sS -m 20 -o "$f" -w '%{http_code}' -X POST https://api.osv.dev/v1/query -H 'Content-Type: application/json' -d "{\"package\":{\"name\":\"$pkg\",\"ecosystem\":\"Maven\"},\"version\":\"$v\"}" 2>&1)
  rc=$?; n=$((n+1))
  if [ "$rc" != 0 ] || [ "$code" != 200 ]; then echo "FAIL $pkg $v rc=$rc http=$code"; fail=$((fail+1)); fi
done < "$OUT/resolved-modules.tsv"
echo "resolved queries=$n failures=$fail"
