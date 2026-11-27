#!/usr/bin/env python3
"""Read-only query demo over the Ohio store (DynamoDB items + S3 Vectors).

It only reads. Without --run it prints the calls it would make and exits (no AWS call). With
--run it checks AWS_PROFILE, AWS_REGION=us-east-2 and the account, then queries.

  ohio-store-query.py --table T --vector-bucket B --run-id run-... --sample [--run]
  ohio-store-query.py ... --researcher scr1:... [--run]    metrics + coauthors (one Query)
  ohio-store-query.py ... --edge ce1:...        [--run]    edge summary + evidence rows
  ohio-store-query.py ... --similar-text "text" [--index researcher-profile-v1] [--run]

The vector search embeds the text with the DETERMINISTIC fixture embedding (deterministic-fixture-v1).
It is NOT semantic: an exact-text match returns distance ~0, a paraphrase gives no ranking signal.
DynamoDB results always print graphRunId, mappingPolicyVersion and evidenceClass (or the word
"absent" when an item does not carry that field). Vector results print the stored runId and
embeddingModel only: the vector metadata schema has no slot for the mapping policy version (it is
in texts.ndjson and in the matching DynamoDB items).
"""
import argparse
import json
import os
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import ohio_store_common as C  # noqa: E402


PROVENANCE = ("graphRunId", "mappingPolicyVersion", "evidenceClass")


def show(item):
    plain = {k: C.from_attr(v) for k, v in item.items()}
    keep = ("pk", "sk", "recordType", "weight", "works", "distinctCoauthors", "communityId",
            "coauthorId", "workId", "workYear", "supportingWorkIds", "researcherA", "researcherB",
            "contentHash")
    out = {k: plain[k] for k in keep if k in plain}
    for k in PROVENANCE:
        out[k] = plain.get(k, "absent")
    return out


def top_k(text):
    n = int(text)
    if not 1 <= n <= 30:
        raise argparse.ArgumentTypeError("--top-k must be between 1 and 30")
    return n


def main(argv=None):
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawTextHelpFormatter)
    ap.add_argument("--table", required=True)
    ap.add_argument("--vector-bucket", required=True)
    ap.add_argument("--run-id", required=True)
    ap.add_argument("--researcher")
    ap.add_argument("--edge")
    ap.add_argument("--sample", action="store_true", help="list a few ids (small Scan, limit 25)")
    ap.add_argument("--similar-text")
    ap.add_argument("--index", default=C.INDEX_RESEARCHER,
                    choices=[C.INDEX_RESEARCHER, C.INDEX_COMMUNITY])
    ap.add_argument("--top-k", type=top_k, default=3)
    ap.add_argument("--run", action="store_true", help="really call AWS (default: print plan)")
    a = ap.parse_args(argv)
    C.check_store_name(a.table)
    C.check_store_name(a.vector_bucket)
    steps = []
    if a.sample:
        steps.append("dynamodb Scan %s Limit=25 (demo-size table only)" % a.table)
    if a.researcher:
        steps.append("dynamodb Query pk=RESEARCHER#%s#%s (METRICS# and COAUTHOR# items)" % (
            a.run_id, a.researcher))
    if a.edge:
        steps.append("dynamodb Query pk=EDGE#%s#%s (SUMMARY# and EVIDENCE# items)" % (a.run_id, a.edge))
    if a.similar_text:
        steps.append("s3vectors query_vectors %s/%s topK=%d with embed(%r)" % (
            a.vector_bucket, a.index, a.top_k, a.similar_text))
    if not steps:
        raise SystemExit("nothing to do: pass --sample, --researcher, --edge or --similar-text")
    if not a.run:
        for s in steps:
            print("WOULD: " + s)
        print("PLAN ONLY: no AWS call was made. Re-run with --run.")
        return 0
    session = C.aws_session_checked(need_names=(a.table, a.vector_bucket))
    ddb, s3v = session.client("dynamodb"), session.client("s3vectors")

    def query(pk):
        out, kw = [], {"TableName": a.table, "ConsistentRead": True,
                       "KeyConditionExpression": "pk = :p", "ExpressionAttributeValues": {":p": {"S": pk}}}
        while True:
            r = ddb.query(**kw)
            out += r["Items"]
            if "LastEvaluatedKey" not in r:
                return out
            kw["ExclusiveStartKey"] = r["LastEvaluatedKey"]

    if a.sample:
        for it in ddb.scan(TableName=a.table, Limit=25)["Items"]:
            print(json.dumps(show(it), sort_keys=True))
    if a.researcher:
        for it in query("RESEARCHER#%s#%s" % (a.run_id, a.researcher)):
            print(json.dumps(show(it), sort_keys=True))
    if a.edge:
        for it in query("EDGE#%s#%s" % (a.run_id, a.edge)):
            print(json.dumps(show(it), sort_keys=True))
    if a.similar_text:
        r = s3v.query_vectors(vectorBucketName=a.vector_bucket, indexName=a.index, topK=a.top_k,
                              queryVector={"float32": C.embed(a.similar_text)},
                              returnMetadata=True, returnDistance=True)
        for v in r.get("vectors", []):
            m = v.get("metadata", {})
            print(json.dumps({"key": v["key"], "distance": v.get("distance"),
                              "runId": m.get("runId"), "embeddingModel": m.get("embeddingModel"),
                              "documentType": m.get("documentType")}, sort_keys=True))
    return 0


if __name__ == "__main__":
    sys.exit(main())
