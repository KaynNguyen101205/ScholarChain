#!/usr/bin/env python3
"""Embed the 17 store texts with a chosen provider and load them into NEW S3 Vectors indexes.

DRY RUN BY DEFAULT: verifies texts.ndjson against load-report.json and prints the plan. It makes no
AWS call, no network call, loads no model and needs no API key.

  ohio-embed-load.py --data-dir DIR --vector-bucket scholarchain-demo-store-<id> \
      --provider voyage|local|bedrock [--model M] [--dimension N] \
      [--expect-run <id> --expect-graph-run run-...] [--report-file F] [--apply]

New indexes (in the EXISTING bucket, created beforehand by infra/emr-b2/demo-embed):
  researcher-profile-<tag>-v1 and collaboration-community-<tag>-v1, cosine, float32, <dimension>.
The old deterministic indexes (researcher-profile-v1, collaboration-community-v1) are never touched.

--apply requires --expect-run and --expect-graph-run; the bucket must equal
scholarchain-demo-store-<expect-run> exactly (and match the store-name pattern); AWS_PROFILE (a
profile name), AWS_REGION=us-east-2 and the account are checked first. Order: both indexes must
exist with the right dimension, cosine and float32 BEFORE any text is embedded (so no paid call is
made for nothing); then embed; then inspect stored vectors; a stored vector with a different
textHash, runId or model aborts before any write; equal vectors are skipped; only missing vectors
are put (create-only). A usage record (provider, model, dimension, calls, tokens, estimated USD at
list price) is written to --report-file (default: next to the data); it never holds a key.
The texts of this store describe numeric graph summaries only (no titles or names).
"""
import argparse
import json
import os
import sys
import time

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import ohio_embed_providers as P  # noqa: E402
import ohio_store_common as C  # noqa: E402

VECTOR_BATCH = 25
TEXTS_FILE = "texts.ndjson"


def index_names(tag):
    return "researcher-profile-%s-v1" % tag, "collaboration-community-%s-v1" % tag


def read_texts(data_dir, expect_graph_run):
    """Verified text records (vectorId, text, textHash, sourceRunId, ...) or exit."""
    rp = os.path.join(data_dir, "load-report.json")
    if not os.path.isfile(rp):
        raise SystemExit("load-report.json not found in " + data_dir)
    with open(rp, encoding="utf-8") as fh:
        report = json.load(fh)
    if report.get("rejected"):
        raise SystemExit("load-report.json lists rejected rows; fix the input first")
    meta = (report.get("files") or {}).get(TEXTS_FILE)
    if not isinstance(meta, dict) or not meta.get("sha256"):
        raise SystemExit("load-report.json has no sha256 for " + TEXTS_FILE)
    path = os.path.join(data_dir, TEXTS_FILE)
    if not os.path.isfile(path) or C.file_sha256(path) != meta["sha256"]:
        raise SystemExit("%s is missing or differs from load-report.json: input was changed" % TEXTS_FILE)
    run = report.get("graphRunId")
    if not run or (expect_graph_run and run != expect_graph_run):
        raise SystemExit("load-report.json is of graph run %r, not %r" % (run, expect_graph_run))
    rows = []
    with open(path, encoding="utf-8") as fh:
        for n, line in enumerate(fh, 1):
            if line.strip():
                try:
                    rows.append(json.loads(line))
                except ValueError:
                    raise SystemExit("line %d of %s is not JSON" % (n, TEXTS_FILE))
    if isinstance(report.get("texts"), int) and report["texts"] != len(rows):
        raise SystemExit("%s has %d records, load-report.json says %d" % (TEXTS_FILE, len(rows), report["texts"]))
    if not rows:
        raise SystemExit("no texts to embed")
    seen = set()
    for r in rows:
        vid, text = r.get("vectorId"), r.get("text")
        if not isinstance(vid, str) or not isinstance(text, str) or not text.strip():
            raise SystemExit("a text record lacks vectorId or text")
        if vid in seen:
            raise SystemExit("duplicate vectorId " + vid)
        seen.add(vid)
        if r.get("textHash") != C.text_hash(text):
            raise SystemExit("textHash of %s does not match its text" % vid)
        if r.get("sourceRunId") != run:
            raise SystemExit("%s is of run %r, not %r" % (vid, r.get("sourceRunId"), run))
        if vid.split("/")[0] not in ("researcher", "community"):
            raise SystemExit("unknown vector kind in " + vid)
    return run, rows


def vector_record(row, run, provider):
    kind, _, rid, window = row["vectorId"].split("/", 3)
    m = C.WINDOW_RE.match(window)
    if not m:
        raise SystemExit("vector id %s has no window" % row["vectorId"])
    doc, ref = (("researcher-profile", "researcherId") if kind == "researcher"
                else ("collaboration-community", "communityId"))
    return {"key": row["vectorId"], "metadata": {
        "documentType": doc, "sourceDataset": C.SOURCE_DATASET,
        "windowStartYear": int(m.group(1)), "windowEndYear": int(m.group(2)),
        "chunkId": row["vectorId"], "embeddingConfigRevision": "%s-v1" % provider.tag,
        "embeddingModel": provider.model, "embeddingProvider": provider.name,
        "metadataSchema": C.METADATA_SCHEMA, "runId": run, "textHash": row["textHash"],
        ref: rid, "dimension": provider.dimension}}


def check_index(s3v, bucket, index, dimension):
    try:
        got = s3v.get_index(vectorBucketName=bucket, indexName=index)["index"]
    except Exception as e:
        code = getattr(e, "response", {}).get("Error", {}).get("Code")
        raise SystemExit("index %s is not usable (%s): create it first with infra/emr-b2/demo-embed" % (
            index, code or type(e).__name__))
    if (got.get("dimension"), got.get("distanceMetric"), got.get("dataType")) != (dimension, "cosine", "float32"):
        raise SystemExit("index %s is %s/%s/%s, expected %d/cosine/float32" % (
            index, got.get("dimension"), got.get("distanceMetric"), got.get("dataType"), dimension))


def main(argv=None, provider_factory=None, session_factory=None):
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawTextHelpFormatter)
    ap.add_argument("--data-dir", required=True)
    ap.add_argument("--vector-bucket", required=True)
    ap.add_argument("--provider", required=True, choices=P.PROVIDER_NAMES)
    ap.add_argument("--model")
    ap.add_argument("--dimension", type=int)
    ap.add_argument("--expect-run")
    ap.add_argument("--expect-graph-run")
    ap.add_argument("--report-file")
    ap.add_argument("--apply", action="store_true")
    a = ap.parse_args(argv)
    C.check_store_name(a.vector_bucket)
    try:
        model, dim, tag = P.describe_provider(a.provider, a.model, a.dimension)
    except P.EmbedError as e:
        raise SystemExit(str(e))
    if a.provider == "deterministic":
        raise SystemExit("the deterministic vectors already exist (ohio-store-load.py); choose a real provider")
    if a.apply:
        if not a.expect_run or not a.expect_graph_run:
            raise SystemExit("--apply requires --expect-run and --expect-graph-run")
        if a.vector_bucket != C.store_name(a.expect_run):
            raise SystemExit("--apply: the vector bucket must be exactly %s" % C.store_name(a.expect_run))
    run, rows = read_texts(a.data_dir, a.expect_graph_run)
    idx_r, idx_c = index_names(tag)
    plan = {"mode": "APPLY" if a.apply else "DRY-RUN", "graphRunId": run, "vectorBucket": a.vector_bucket,
            "provider": a.provider, "model": model, "dimension": dim, "indexes": [idx_r, idx_c],
            "texts": len(rows), "textsNote": "numeric graph summaries only: no titles or names",
            "external": {"voyage": "texts are sent to api.voyageai.com", "local": "texts stay on this machine",
                         "bedrock": "texts are sent to Amazon Bedrock"}.get(a.provider)}
    print(json.dumps(plan, sort_keys=True, indent=2))
    if not a.apply:
        print("DRY RUN: nothing was embedded or written; no AWS or network call was made. Re-run with --apply.")
        return 0

    session = (session_factory or C.aws_session_checked)(need_names=(a.vector_bucket,))
    s3v = session.client("s3vectors")
    check_index(s3v, a.vector_bucket, idx_r, dim)
    check_index(s3v, a.vector_bucket, idx_c, dim)
    if provider_factory is not None:
        provider = provider_factory(a.provider, model, dim)
    elif a.provider == "bedrock":
        provider = P.build_provider("bedrock", model, dim, client=session.client("bedrock-runtime"))
    else:
        provider = P.build_provider(a.provider, model, dim)
    try:
        vectors = provider.embed([r["text"] for r in rows], "document")
    except P.EmbedError as e:
        raise SystemExit("embedding failed: %s" % e)
    records = [vector_record(r, run, provider) for r in rows]
    for rec, vec in zip(records, vectors):
        rec["data"] = {"float32": vec}
    by_index = {idx_r: [r for r in records if r["key"].startswith("researcher/")],
                idx_c: [r for r in records if r["key"].startswith("community/")]}
    missing = {}
    for index, vecs in by_index.items():
        by_key = {v["key"]: v for v in vecs}
        stored = {}
        ids = list(by_key)
        for n in range(0, len(ids), 100):
            resp = s3v.get_vectors(vectorBucketName=a.vector_bucket, indexName=index, keys=ids[n:n + 100],
                                   returnData=False, returnMetadata=True)
            for got in resp.get("vectors", []):
                stored[got["key"]] = got.get("metadata", {})
        for k, meta in stored.items():
            mine = by_key[k]["metadata"]
            if any(meta.get(f) != mine[f] for f in ("textHash", "runId", "embeddingModel")):
                raise SystemExit("vector %s exists with a different textHash, runId or model: abort "
                                 "(nothing was written)" % k)
        missing[index] = [by_key[k] for k in ids if k not in stored]
    for index, vecs in missing.items():
        for n in range(0, len(vecs), VECTOR_BATCH):
            s3v.put_vectors(vectorBucketName=a.vector_bucket, indexName=index, vectors=vecs[n:n + VECTOR_BATCH])
        print("S3 Vectors %s: %d written, %d already equal" % (index, len(vecs), len(by_index[index]) - len(vecs)))
    record = dict(provider.cost_record(), graphRunId=run, vectorBucket=a.vector_bucket,
                  texts=len(rows), indexes=[idx_r, idx_c], generatedAtEpoch=int(time.time()))
    path = a.report_file or os.path.join(a.data_dir, "embed-report-%s.json" % tag)
    with open(path, "w", encoding="utf-8") as fh:
        json.dump(record, fh, indent=2, sort_keys=True)
        fh.write("\n")
    print("usage record written to " + path)
    print(json.dumps(record, sort_keys=True))
    return 0


if __name__ == "__main__":
    sys.exit(main())
