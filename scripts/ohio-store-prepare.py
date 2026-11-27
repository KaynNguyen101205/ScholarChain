#!/usr/bin/env python3
"""Offline step 1: graph tables (Parquet or NDJSON) -> DynamoDB items + vectors + texts (NDJSON).

No AWS calls, no credentials. Needs pyarrow only for Parquet input
(python3 -m venv V && V/bin/pip install pyarrow boto3).

  ohio-store-prepare.py --graph-dir <dir with <table>/... > --out-dir <dir> \
      [--run-id run-...] [--text-prefix s3://bucket/prefix]

Writes: dynamodb-items.ndjson (typed attributes), vectors-researcher.ndjson,
vectors-community.ndjson, texts.ndjson, load-report.json (with the sha256 of the four data files). Exit 1 if any row was rejected and
--allow-rejected was not given (a rejected row is never loaded).
"""
import argparse
import glob
import hashlib
import json
import os
import re
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import ohio_store_common as C  # noqa: E402

ALL_TABLES = list(C.CONVERTED_TABLES) + ["semantic-summaries"]


def _window_of(path, row):
    m = re.search(r"window=([0-9]{4}-[0-9]{4})", path)
    if m:
        return m.group(1)
    if row.get("windowStart") is not None and row.get("windowEnd") is not None:
        return "%s-%s" % (row["windowStart"], row["windowEnd"])
    return None


def read_tables(graph_dir):
    tables = {}
    for t in ALL_TABLES:
        rows = []
        for path in sorted(glob.glob(os.path.join(graph_dir, t, "**", "*"), recursive=True)):
            if os.path.isdir(path) or os.path.basename(path).startswith(("_", ".")):
                continue
            if path.endswith(".parquet"):
                import pyarrow.parquet as pq
                part = pq.read_table(path).to_pylist()
            elif path.endswith((".ndjson", ".json", ".jsonl")):
                part = []
                with open(path, encoding="utf-8") as fh:
                    for n, line in enumerate(fh, 1):
                        if line.strip():
                            try:
                                part.append(json.loads(line))
                            except ValueError as e:
                                raise SystemExit("%s line %d: %s" % (path, n, e))
            else:
                continue
            for r in part:
                w = _window_of(path, r)
                if w is not None and "window" not in r:
                    r["window"] = w
                rows.append(r)
        tables[t] = rows
    return tables


def write_ndjson(path, rows):
    with open(path, "w", encoding="utf-8") as fh:
        for r in rows:
            fh.write(json.dumps(r, sort_keys=True, separators=(",", ":"), ensure_ascii=False) + "\n")


def main(argv=None):
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawTextHelpFormatter)
    ap.add_argument("--graph-dir", required=True)
    ap.add_argument("--out-dir", required=True)
    ap.add_argument("--run-id", help="graphRunId to accept (default: the only one in the tables)")
    ap.add_argument("--text-prefix", default=None,
                    help="optional real s3://bucket/prefix recorded as textS3Uri in the vector "
                         "metadata; the texts are NOT uploaded by these scripts (default: none, "
                         "no textS3Uri)")
    ap.add_argument("--allow-rejected", action="store_true")
    a = ap.parse_args(argv)
    if a.text_prefix is not None and not a.text_prefix.startswith("s3://"):
        raise SystemExit("--text-prefix must be s3://bucket/prefix")
    tables = read_tables(a.graph_dir)
    runs = sorted({r.get("graphRunId") for rows in tables.values() for r in rows
                   if r.get("graphRunId")})
    run = a.run_id or (runs[0] if len(runs) == 1 else None)
    if run is None:
        raise SystemExit("cannot pick a run id: tables hold %s" % runs)
    out = C.convert(tables, run, a.text_prefix)
    os.makedirs(a.out_dir, exist_ok=True)
    write_ndjson(os.path.join(a.out_dir, "dynamodb-items.ndjson"), out["items"])
    write_ndjson(os.path.join(a.out_dir, "vectors-researcher.ndjson"), out["vectors_researcher"])
    write_ndjson(os.path.join(a.out_dir, "vectors-community.ndjson"), out["vectors_community"])
    write_ndjson(os.path.join(a.out_dir, "texts.ndjson"), out["texts"])
    by_type = {}
    for i in out["items"]:
        by_type[i["recordType"]["S"]] = by_type.get(i["recordType"]["S"], 0) + 1
    files = {}
    for name in ("dynamodb-items.ndjson", "vectors-researcher.ndjson",
                 "vectors-community.ndjson", "texts.ndjson"):
        path = os.path.join(a.out_dir, name)
        with open(path, "rb") as fh:
            data = fh.read()
        files[name] = {"sha256": hashlib.sha256(data).hexdigest(), "bytes": len(data),
                       "lines": data.count(b"\n")}
    report = {
        "loaderVersion": C.LOADER_VERSION, "graphRunId": run,
        "inputRowCounts": {t: len(r) for t, r in tables.items()},
        "items": len(out["items"]), "itemsByRecordType": by_type,
        "vectorsResearcher": len(out["vectors_researcher"]),
        "vectorsCommunity": len(out["vectors_community"]),
        "texts": len(out["texts"]), "rejected": out["rejected"],
        "embedding": C.EMBEDDING_LABEL + " (deterministic, NOT semantic)",
        "files": files, "dimension": C.DIMENSION, "textPrefix": a.text_prefix,
    }
    with open(os.path.join(a.out_dir, "load-report.json"), "w", encoding="utf-8") as fh:
        json.dump(report, fh, indent=2, sort_keys=True)
        fh.write("\n")
    print(json.dumps({k: report[k] for k in ("graphRunId", "items", "itemsByRecordType",
                                              "vectorsResearcher", "vectorsCommunity", "texts")},
                     sort_keys=True))
    for r in out["rejected"]:
        print("REJECTED " + r, file=sys.stderr)
    return 1 if out["rejected"] and not a.allow_rejected else 0


if __name__ == "__main__":
    sys.exit(main())
