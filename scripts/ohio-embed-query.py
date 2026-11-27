#!/usr/bin/env python3
"""Natural-language question -> nearest researchers or communities, from a provider-specific index.

Read-only. Plan only unless --run is given (no AWS, network or model call without it).

  ohio-embed-query.py --vector-bucket B --run-id run-... --provider voyage|local|bedrock \
      --question "researchers with many coauthors" [--kind researcher|community] \
      [--table T] [--model M] [--dimension N] [--top-k 3] [--run]

The question is embedded with the SAME provider and model that built the index (input_type query),
then searched with S3 Vectors QueryVectors in researcher-profile-<tag>-v1 (or
collaboration-community-<tag>-v1). With --table the matching DynamoDB metrics item is read and its
graphRunId, mappingPolicyVersion and evidenceClass are printed ("absent" when missing).
Vector results print runId, embeddingModel and embeddingProvider from the vector metadata.
The question text is sent to the provider (Voyage and Bedrock are external services).
"""
import argparse
import json
import os
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import ohio_embed_providers as P  # noqa: E402
import ohio_store_common as C  # noqa: E402

PROVENANCE = ("graphRunId", "mappingPolicyVersion", "evidenceClass")


def top_k(text):
    n = int(text)
    if not 1 <= n <= 30:
        raise argparse.ArgumentTypeError("--top-k must be between 1 and 30")
    return n


def index_for(kind, tag):
    return ("researcher-profile-%s-v1" if kind == "researcher" else "collaboration-community-%s-v1") % tag


def provenance(ddb, table, run_id, rid, window):
    """Provenance fields of the metrics item of one researcher, or a note."""
    try:
        r = ddb.get_item(TableName=table, ConsistentRead=True, Key={
            "pk": {"S": "RESEARCHER#%s#%s" % (run_id, rid)}, "sk": {"S": "METRICS#" + window}})
    except Exception as e:
        return {"provenance": "unavailable (%s)" % (getattr(e, "response", {}).get("Error", {}).get("Code")
                                                    or type(e).__name__)}
    item = {k: C.from_attr(v) for k, v in r.get("Item", {}).items()}
    return {k: item.get(k, "absent") for k in PROVENANCE}


def main(argv=None, provider_factory=None, session_factory=None):
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawTextHelpFormatter)
    ap.add_argument("--vector-bucket", required=True)
    ap.add_argument("--run-id", required=True, help="graph run id, e.g. run-941471ea...")
    ap.add_argument("--provider", required=True, choices=("voyage", "local", "bedrock"))
    ap.add_argument("--question", required=True)
    ap.add_argument("--kind", default="researcher", choices=("researcher", "community"))
    ap.add_argument("--table")
    ap.add_argument("--model")
    ap.add_argument("--dimension", type=int)
    ap.add_argument("--top-k", type=top_k, default=3)
    ap.add_argument("--run", action="store_true")
    a = ap.parse_args(argv)
    C.check_store_name(a.vector_bucket)
    if a.table:
        C.check_store_name(a.table)
    if not a.question.strip() or len(a.question) > 1000:
        raise SystemExit("--question must be 1 to 1000 characters")
    try:
        model, dim, tag = P.describe_provider(a.provider, a.model, a.dimension)
    except P.EmbedError as e:
        raise SystemExit(str(e))
    index = index_for(a.kind, tag)
    print("bucket: %s\nindex: %s (%s, %d dimensions)\nprovider: %s" % (a.vector_bucket, index, model, dim, a.provider))
    if not a.run:
        print("WOULD embed the question (input_type query) and call s3vectors query_vectors topK=%d" % a.top_k)
        print("PLAN ONLY: no AWS, network or model call was made. Add --run to execute.")
        return 0
    session = (session_factory or C.aws_session_checked)(need_names=tuple(n for n in (a.vector_bucket, a.table) if n))
    if provider_factory is not None:
        provider = provider_factory(a.provider, model, dim)
    elif a.provider == "bedrock":
        provider = P.build_provider("bedrock", model, dim, client=session.client("bedrock-runtime"))
    else:
        provider = P.build_provider(a.provider, model, dim)
    try:
        vec = provider.embed([a.question], "query")[0]
    except P.EmbedError as e:
        raise SystemExit("embedding failed: %s" % e)
    s3v = session.client("s3vectors")
    resp = s3v.query_vectors(vectorBucketName=a.vector_bucket, indexName=index, topK=a.top_k,
                             queryVector={"float32": vec}, returnMetadata=True, returnDistance=True)
    ddb = session.client("dynamodb") if a.table else None
    for v in resp.get("vectors", []):
        m = v.get("metadata", {})
        row = {"key": v["key"], "distance": v.get("distance"), "runId": m.get("runId"),
               "embeddingModel": m.get("embeddingModel"), "embeddingProvider": m.get("embeddingProvider")}
        if ddb is not None and a.kind == "researcher" and m.get("researcherId"):
            window = "%s-%s" % (m.get("windowStartYear"), m.get("windowEndYear"))
            row.update(provenance(ddb, a.table, a.run_id, m["researcherId"], window))
        print(json.dumps(row, sort_keys=True))
    print("%d result(s)" % len(resp.get("vectors", [])))
    return 0


if __name__ == "__main__":
    sys.exit(main())
