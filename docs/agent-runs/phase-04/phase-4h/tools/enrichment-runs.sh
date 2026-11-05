#!/usr/bin/env bash
# Phase 4H H6 (orchestrator). The Crossref enrichment runs on the final tree: S2 J01/J07/J08 (REAL_RESERIALIZED), S1 raw
# J01/J07/J08 (REAL_RAW_EXTRACT, tracked DTD), Crossref J02 (REAL_API_SAMPLE), IR-S2 and IR-S1 with --source-type CROSSREF,
# each at R=1 (1 reducer) and R=2 (2 reducers), plus a same-RunId rerun of both R=1 identifier runs, then the
# LocalEnrichmentReport for R=1, R=2 and the reruns. Labels per next-slice-4h/07 F1. Fresh unique directory
# modules/hadoop/target/4h/<label>/, hash-bracketed, Java 17, empty network namespace. Tracked inputs only.
# Refuses an existing directory. Deletes nothing. Usage: enrichment-runs.sh <label>
set -u
LABEL=$1
F=modules/hadoop/target/4h/$LABEL
if [ -e "$F" ]; then echo "refusing: $F exists"; exit 9; fi
mkdir -p "$F"
G=docs/agent-runs/phase-04/phase-4f/tools/gate-hash.sh
JAVA=/usr/lib/jvm/java-17-openjdk-amd64/bin/java
BASE=cd53f45c99024c4db6856ee8023feebe90e55713
TREE="phase-4h H6 enrichment run on the working tree at base cd53f45"
S2=datasets/samples/dblp-real/dblp-real-sample.xml
RAW=datasets/samples/dblp-raw/dblp-raw-subset-v1.part-01.xml
DECL=datasets/samples/dblp-raw/dblp-2023-06-28.char-entities.dtd
XR=datasets/samples/crossref-doi-cohort/crossref-doi-cohort-2026-11-04-b1.part-01.jsonl
XS=crossref-doi-cohort-2026-11-04
sha256sum "$S2" "$RAW" "$DECL" "$XR" modules/entity-resolution/policy/dblp-crossref-field-comparison-v1.md \
  datasets/samples/crossref-doi-cohort/crossref-doi-cohort-2026-11-04-b1.provenance.jsonl > "$F/input.sha256"
ls -A1 . | LC_ALL=C sort > "$F/repo-root-before.txt"
{ find /tmp/hadoop -printf '%y %p\n' 2>&1 || true; } | LC_ALL=C sort > "$F/tmp-hadoop-before.txt"
bash "$G" "$F/hashes" "$LABEL" pre; echo "pre exit=$?" > "$F/exits.txt"
./docs/agent-runs/phase-04/phase-4b1/tools/offline-sbt.sh "export hadoop/Test/fullClasspath" > "$F/export-classpath.out.txt" 2>&1
echo "export exit=$?" >> "$F/exits.txt"
tail -n 1 "$F/export-classpath.out.txt" > "$F/classpath.txt"
case "$(head -c 1 "$F/classpath.txt")" in /) ;; *) echo "classpath line invalid" >> "$F/exits.txt"; exit 8;; esac
J() { timeout 600 unshare --map-current-user --net sh -c 'exec "$@"' sh "$JAVA" -XX:-UsePerfData -cp "$(cat "$F/classpath.txt")" "$@"; }
rd() { grep '^run.dir=' "$F/$1.out.txt" | cut -d= -f2-; }
dblp() { # name input class snapshot reducers runid [decl]
  local extra=(); [ -n "${7:-}" ] && extra=(--declarations "$PWD/$7")
  J scholarchain.hadoop.LocalPipelineRunner --input "$PWD/$2" "${extra[@]}" --evidence-class "$3" --snapshot "$4" \
    --base-commit "$BASE" --tree-statement "$TREE" --run-root "$PWD/$F/$1/runs" --log-dir "$PWD/$F/$1/logs" \
    --reducers "$5" --run-id "$6" > "$F/$1.out.txt" 2> "$F/$1.err.txt"
  echo "$1 exit=$?" >> "$F/exits.txt"
}
xref() { # name reducers runid
  J scholarchain.hadoop.LocalSourceRunner --input "$PWD/$XR" --source CROSSREF --evidence-class REAL_API_SAMPLE \
    --snapshot "$XS" --base-commit "$BASE" --tree-statement "$TREE" --run-root "$PWD/$F/$1/runs" \
    --log-dir "$PWD/$F/$1/logs" --reducers "$2" --run-id "$3" > "$F/$1.out.txt" 2> "$F/$1.err.txt"
  echo "$1 exit=$?" >> "$F/exits.txt"
}
idr() { # name dblp-name dblp-id dblp-snap src-name src-id reducers runid
  J scholarchain.hadoop.LocalIdentifierRunner --dblp-run-dir "$(rd "$2")" --dblp-run-id "$3" --dblp-snapshot "$4" \
    --source-run-dir "$(rd "$5")" --source-run-id "$6" --source-snapshot "$XS" --source-type CROSSREF \
    --snapshot "$4__$XS" --base-commit "$BASE" --tree-statement "$TREE" --run-root "$PWD/$F/$1/runs" \
    --log-dir "$PWD/$F/$1/logs" --reducers "$7" --run-id "$8" > "$F/$1.out.txt" 2> "$F/$1.err.txt"
  echo "$1 exit=$?" >> "$F/exits.txt"
}
report() { # name ir-s2-name ir-s2-id ir-s1-name ir-s1-id
  J scholarchain.hadoop.LocalEnrichmentReport --s2-run-dir "$(rd "$2")" --s2-run-id "$3" --s1-run-dir "$(rd "$4")" \
    --s1-run-id "$5" --out-dir "$PWD/$F/$1" > "$F/$1.out.txt" 2> "$F/$1.err.txt"
  echo "$1 exit=$?" >> "$F/exits.txt"
}
dblp s2-r1 "$S2" REAL_RESERIALIZED 2026-10-03 1 run-4a000000000000000000000000000a21
dblp s2-r2 "$S2" REAL_RESERIALIZED 2026-10-03 2 run-4a000000000000000000000000000a22
dblp s1-r1 "$RAW" REAL_RAW_EXTRACT 2026-10-03-raw-s1 1 run-4a000000000000000000000000000a31 "$DECL"
dblp s1-r2 "$RAW" REAL_RAW_EXTRACT 2026-10-03-raw-s1 2 run-4a000000000000000000000000000a32 "$DECL"
xref xr-r1 1 run-4a000000000000000000000000000f11
xref xr-r2 2 run-4a000000000000000000000000000f12
idr ir-s2-r1 s2-r1 run-4a000000000000000000000000000a21 2026-10-03 xr-r1 run-4a000000000000000000000000000f11 1 run-4a000000000000000000000000000e21
idr ir-s1-r1 s1-r1 run-4a000000000000000000000000000a31 2026-10-03-raw-s1 xr-r1 run-4a000000000000000000000000000f11 1 run-4a000000000000000000000000000e31
idr ir-s2-r2 s2-r2 run-4a000000000000000000000000000a22 2026-10-03 xr-r2 run-4a000000000000000000000000000f12 2 run-4a000000000000000000000000000e22
idr ir-s1-r2 s1-r2 run-4a000000000000000000000000000a32 2026-10-03-raw-s1 xr-r2 run-4a000000000000000000000000000f12 2 run-4a000000000000000000000000000e32
idr ir-s2-r1-again s2-r1 run-4a000000000000000000000000000a21 2026-10-03 xr-r1 run-4a000000000000000000000000000f11 1 run-4a000000000000000000000000000e21
idr ir-s1-r1-again s1-r1 run-4a000000000000000000000000000a31 2026-10-03-raw-s1 xr-r1 run-4a000000000000000000000000000f11 1 run-4a000000000000000000000000000e31
report report-r1 ir-s2-r1 run-4a000000000000000000000000000e21 ir-s1-r1 run-4a000000000000000000000000000e31
report report-r2 ir-s2-r2 run-4a000000000000000000000000000e22 ir-s1-r2 run-4a000000000000000000000000000e32
report report-again ir-s2-r1-again run-4a000000000000000000000000000e21 ir-s1-r1-again run-4a000000000000000000000000000e31
bash "$G" "$F/hashes" "$LABEL" post; echo "post exit=$?" >> "$F/exits.txt"
ls -A1 . | LC_ALL=C sort > "$F/repo-root-after.txt"
{ find /tmp/hadoop -printf '%y %p\n' 2>&1 || true; } | LC_ALL=C sort > "$F/tmp-hadoop-after.txt"
cat "$F/exits.txt"
