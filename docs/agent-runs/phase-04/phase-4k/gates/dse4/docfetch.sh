#!/usr/bin/env bash
# Guarded documentation fetch for WO 4K-DOC-DSE-4. Usage: docfetch.sh <seq> <name> <url>
set -u
LOG_DIR=/home/namkhanh/ScholarChain/datasets/target/4k-doc/dse4
RAW="$LOG_DIR/raw"
LOG="$LOG_DIR/fetch-log.tsv"
UA='Mozilla/5.0 (compatible; doc-reader/1.0)'
seq="$1"; name="$2"; url="$3"
case "$url" in
  https://info.orcid.org/*|https://github.com/ORCID/*|https://raw.githubusercontent.com/ORCID/*) ;;
  *) echo "REFUSED host: $url" >&2; exit 90 ;;
esac
case "$url" in
  *pub.orcid.org*|*api.orcid.org*|*sandbox.orcid.org*|*/v3.0/*|*/v2.0/*|*/v2.1/*) echo "REFUSED api-like: $url" >&2; exit 91 ;;
esac
if printf '%s' "$url" | grep -Eq '[0-9]{4}-[0-9]{4}-[0-9]{4}-[0-9]{3}[0-9Xx]'; then echo "REFUSED iD-shaped: $url" >&2; exit 92; fi
out="$RAW/$(printf '%02d' "$seq")-$name"
if [ -e "$out" ]; then echo "exists: $out" >&2; exit 93; fi
ts=$(date -u +%Y-%m-%dT%H:%M:%SZ)
meta=$(curl -q --fail-with-body -sS --proto '=https' --max-redirs 0 --connect-timeout 15 --max-time 60 \
  -A "$UA" -H 'Accept-Encoding: identity' -o "$out" \
  -w '%{http_code}\t%{content_type}\t%{redirect_url}' "$url")
rc=$?
status=$(printf '%s' "$meta" | cut -f1); ctype=$(printf '%s' "$meta" | cut -f2); redir=$(printf '%s' "$meta" | cut -f3)
[ -e "$out" ] || : > "$out"
bytes=$(stat -c %s "$out"); sha=$(sha256sum "$out" | cut -d' ' -f1)
printf '%s\t%s\t%s\t%s\t%s\t%s\trc=%s\t%s\t%s\t%s\n' "$(printf '%02d' "$seq")" "$ts" "$url" "$status" "$redir" "$ctype" "$rc" "$bytes" "$sha" "raw/$(basename "$out")" >> "$LOG"
printf '%s %s %s bytes=%s rc=%s %s\n' "$(printf '%02d' "$seq")" "$status" "$ctype" "$bytes" "$rc" "$redir"
