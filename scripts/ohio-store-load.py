#!/usr/bin/env python3
"""Offline-by-default loader: NDJSON from ohio-store-prepare.py -> DynamoDB + S3 Vectors.

DEFAULT IS A DRY RUN: it verifies the input files offline and prints exactly what it WOULD write.
It makes no AWS call at all (not even sts).

  ohio-store-load.py --data-dir <prepare out dir> --table scholarchain-demo-store-<id> \
      --vector-bucket scholarchain-demo-store-<id> [--expect-run <id> --expect-graph-run run-...] [--apply]

Verification before anything is written (dry run and --apply alike): the sha256 and line counts of the
four data files equal load-report.json; every item and vector is of the report's graph run; every
vector has dimension 512, finite values and the deterministic-fixture-v1 label; no rejected rows.

--apply additionally requires --expect-run <demo run id> and --expect-graph-run <graph run id>; the
table and the vector bucket must both equal scholarchain-demo-store-<demo run id> exactly (the name
must also match ^scholarchain-demo-store-[a-z0-9][a-z0-9-]{6,37}[a-z0-9]$), and AWS_PROFILE (a
profile name), AWS_REGION=us-east-2 and account 123456789012 are checked first.

Write semantics and re-runs:
- Vectors are inspected first (get_vectors on both indexes). A stored vector with the same textHash
  and run id is skipped; a different one aborts BEFORE any write. Only missing vectors are put.
- DynamoDB: put_item with attribute_not_exists(pk) AND attribute_not_exists(sk), one item per call.
  An existing item with an equal contentHash is a no-op; a different one aborts.
- A partial failure (for example index 1 written, index 2 failed) is recovered by running the same
  command again: finished items and vectors are skipped, the rest is written.
No texts are uploaded: texts.ndjson stays a local file.
"""
import argparse
import json
import math
import os
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import ohio_store_common as C  # noqa: E402

DATA_FILES = ("dynamodb-items.ndjson", "vectors-researcher.ndjson", "vectors-community.ndjson",
              "texts.ndjson")
VECTOR_BATCH = 25


def read_ndjson(path):
    out = []
    with open(path, encoding="utf-8") as fh:
        for n, line in enumerate(fh, 1):
            if line.strip():
                try:
                    out.append(json.loads(line))
                except ValueError as e:
                    raise SystemExit("%s line %d: %s" % (path, n, e))
    return out


def error_code(exc):
    return getattr(exc, "response", {}).get("Error", {}).get("Code")


def verify_inputs(d):
    """Offline verification. Returns (report, items, vr, vc, texts) or exits."""
    with open(os.path.join(d, "load-report.json"), encoding="utf-8") as fh:
        report = json.load(fh)
    if report.get("rejected"):
        raise SystemExit("load-report.json lists rejected rows; fix the input first")
    files = report.get("files") or {}
    for name in DATA_FILES:
        meta = files.get(name)
        if not meta:
            raise SystemExit("load-report.json has no sha256 for " + name)
        path = os.path.join(d, name)
        if C.file_sha256(path) != meta["sha256"]:
            raise SystemExit("sha256 of %s differs from load-report.json: input was changed" % name)
    items = read_ndjson(os.path.join(d, DATA_FILES[0]))
    vr = read_ndjson(os.path.join(d, DATA_FILES[1]))
    vc = read_ndjson(os.path.join(d, DATA_FILES[2]))
    texts = read_ndjson(os.path.join(d, DATA_FILES[3]))
    run = report.get("graphRunId")
    if not run:
        raise SystemExit("load-report.json has no graphRunId")
    if (len(items), len(vr), len(vc), len(texts)) != (
            report["items"], report["vectorsResearcher"], report["vectorsCommunity"],
            report["texts"]):
        raise SystemExit("record counts differ from load-report.json")
    for i in items:
        if i.get("graphRunId", {}).get("S") != run:
            raise SystemExit("an item is not of graph run %s" % run)
    for v in vr + vc:
        data = v.get("data", {}).get("float32")
        if not isinstance(data, list) or len(data) != C.DIMENSION:
            raise SystemExit("vector %s is not dimension %d" % (v.get("key"), C.DIMENSION))
        if not all(isinstance(x, float) and math.isfinite(x) for x in data):
            raise SystemExit("vector %s has non-finite or non-float values" % v.get("key"))
        meta = v.get("metadata", {})
        if meta.get("runId") != run or meta.get("embeddingModel") != C.EMBEDDING_LABEL:
            raise SystemExit("vector %s has wrong runId or embedding label" % v.get("key"))
    return report, items, vr, vc, texts


def main(argv=None):
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawTextHelpFormatter)
    ap.add_argument("--data-dir", required=True)
    ap.add_argument("--table", required=True)
    ap.add_argument("--vector-bucket", required=True)
    ap.add_argument("--expect-run", help="demo run id; names must equal scholarchain-demo-store-<it>")
    ap.add_argument("--expect-graph-run", help="graph run id the load report must carry")
    ap.add_argument("--apply", action="store_true", help="really write (default: dry run)")
    a = ap.parse_args(argv)
    C.check_store_name(a.table)
    C.check_store_name(a.vector_bucket)
    if a.apply:
        if not a.expect_run or not a.expect_graph_run:
            raise SystemExit("--apply requires --expect-run and --expect-graph-run")
        want = C.store_name(a.expect_run)
        if a.table != want or a.vector_bucket != want:
            raise SystemExit("--apply: table and vector bucket must both be exactly %s" % want)
    report, items, vr, vc, texts = verify_inputs(a.data_dir)
    if a.expect_graph_run and a.expect_graph_run != report["graphRunId"]:
        raise SystemExit("--expect-graph-run %s differs from load-report.json (%s)" % (
            a.expect_graph_run, report["graphRunId"]))

    plan = {"mode": "APPLY" if a.apply else "DRY-RUN", "graphRunId": report["graphRunId"],
            "dynamodbTable": a.table, "dynamodbItems": len(items),
            "vectorBucket": a.vector_bucket,
            "vectorsResearcher": [C.INDEX_RESEARCHER, len(vr)],
            "vectorsCommunity": [C.INDEX_COMMUNITY, len(vc)],
            "embedding": C.EMBEDDING_LABEL + " (deterministic, NOT semantic)",
            "texts": "not uploaded (texts.ndjson stays local)"}
    print(json.dumps(plan, sort_keys=True, indent=2))
    if not a.apply:
        for i in items[:3]:
            print("WOULD PUT %s | %s (%s)" % (i["pk"]["S"], i["sk"]["S"], i["recordType"]["S"]))
        for v in (vr + vc)[:2]:
            print("WOULD PUT VECTOR %s dim=%d metadata=%s" % (
                v["key"], len(v["data"]["float32"]), sorted(v["metadata"])))
        print("DRY RUN: nothing was written and no AWS call was made. Re-run with --apply.")
        return 0

    session = C.aws_session_checked(need_names=(a.table, a.vector_bucket))
    ddb = session.client("dynamodb")
    s3v = session.client("s3vectors")

    # Phase A: inspect both vector indexes first; abort before any write on a differing vector.
    missing = {}
    for index, vecs in ((C.INDEX_RESEARCHER, vr), (C.INDEX_COMMUNITY, vc)):
        by_key = {v["key"]: v for v in vecs}
        ids = list(by_key)
        stored = {}
        for n in range(0, len(ids), 100):
            resp = s3v.get_vectors(vectorBucketName=a.vector_bucket, indexName=index,
                                   keys=ids[n:n + 100], returnData=False, returnMetadata=True)
            for got in resp.get("vectors", []):
                stored[got["key"]] = got.get("metadata", {})
        for k, meta in stored.items():
            mine = by_key[k]["metadata"]
            if meta.get("textHash") != mine["textHash"] or meta.get("runId") != mine["runId"]:
                raise SystemExit("vector %s exists with a different textHash or runId: abort "
                                 "(nothing was written)" % k)
        missing[index] = [by_key[k] for k in ids if k not in stored]
    print("vectors already stored and equal: %d researcher, %d community" % (
        len(vr) - len(missing[C.INDEX_RESEARCHER]), len(vc) - len(missing[C.INDEX_COMMUNITY])))

    # Phase B: DynamoDB, create-only.
    written = same = 0
    for it in items:
        try:
            ddb.put_item(TableName=a.table, Item=it,
                         ConditionExpression="attribute_not_exists(pk) AND attribute_not_exists(sk)")
            written += 1
        except Exception as e:  # botocore ClientError, recognised by its response code
            if error_code(e) != "ConditionalCheckFailedException":
                raise
            got = ddb.get_item(TableName=a.table, Key={"pk": it["pk"], "sk": it["sk"]},
                               ConsistentRead=True).get("Item", {})
            if got.get("contentHash") == it["contentHash"]:
                same += 1
            else:
                raise SystemExit("item %s | %s exists with a different contentHash: abort" % (
                    it["pk"]["S"], it["sk"]["S"]))
    print("DynamoDB: %d written, %d already equal" % (written, same))

    # Phase C: put only the missing vectors.
    for index, vecs in missing.items():
        for n in range(0, len(vecs), VECTOR_BATCH):
            s3v.put_vectors(vectorBucketName=a.vector_bucket, indexName=index,
                            vectors=vecs[n:n + VECTOR_BATCH])
        print("S3 Vectors %s: %d written" % (index, len(vecs)))
    return 0


if __name__ == "__main__":
    sys.exit(main())
