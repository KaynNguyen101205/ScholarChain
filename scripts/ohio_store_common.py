"""Shared helpers for the Ohio store-and-query step (prepare, load, query).

No network access here. The only AWS use is in `aws_session_checked`, which the load and query
scripts call after the owner passes --apply or --run.

Key design (the same pk/sk strings as the Scala converter in modules/storage graphload):
  researcher-metrics -> pk RESEARCHER#<run>#<researcherId>  sk METRICS#<window>
  coauthor-edges     -> pk EDGE#<run>#<edgeId>              sk SUMMARY#<window>
  edge-evidence      -> pk EDGE#<run>#<edgeId>   sk EVIDENCE#<window>#<workId>#<mentionIdA>#<mentionIdB>
  community-summary  -> pk COMMUNITY#<run>#<communityId>    sk SUMMARY#<window>
Added by this Python path (not in the Scala converter): one adjacency item per edge endpoint,
  pk RESEARCHER#<run>#<researcherId>  sk COAUTHOR#<window>#<otherResearcherId>
so "who are this researcher's coauthors" is one Query and not a Scan.

The embedding is DETERMINISTIC and NOT semantic (label deterministic-fixture-v1). The algorithm is
the one in GraphVectors.scala: block i = SHA-256(utf8(text) 0x00 bigEndian32(i)); each 4 bytes of a
block give one signed 32-bit integer divided by 2**31; 512 values; L2 normalised; float32.
"""
import hashlib
import json
import math
import os
import re
import struct

LOADER_VERSION = "graph-loader-py-v1"
EMBEDDING_LABEL = "deterministic-fixture-v1"
DIMENSION = 512
METADATA_SCHEMA = "storage-vector-metadata-v1"
SOURCE_DATASET = "scholarchain-graph"
ACCOUNT_ID = "123456789012"
REGION = "us-east-2"
# Only resources with this name prefix may be touched by --apply / --run. The O1 line's table and
# vector bucket (scholarchain-o1-*) must never be used here.
NAME_PREFIX = "scholarchain-demo-store-"
# Exact shape of every resource name: prefix (24 chars) + run id of 8..39 chars = at most 63.
NAME_RE = re.compile(r"scholarchain-demo-store-[a-z0-9][a-z0-9-]{6,37}[a-z0-9]")
RUN_ID_RE = re.compile(r"[a-z0-9][a-z0-9-]{6,37}[a-z0-9]")
RESERVED_COLUMNS = ("pk", "sk", "recordType", "contentHash", "sourceTable", "loaderVersion")
REQUIRED_PROVENANCE = ("graphRunId", "mappingPolicyVersion")
CONVERTED_TABLES = ("researcher-metrics", "coauthor-edges", "edge-evidence", "community-summary")
RECORD_TYPES = {
    "researcher-metrics": "graph-researcher-summary-v1",
    "coauthor-edges": "graph-edge-summary-v1",
    "edge-evidence": "graph-edge-evidence-v1",
    "community-summary": "graph-community-summary-v1",
}
ADJACENCY_TYPE = "graph-coauthor-adjacency-v1"
INDEX_RESEARCHER = "researcher-profile-v1"
INDEX_COMMUNITY = "collaboration-community-v1"
NON_FILTERABLE = ["chunkId", "embeddingConfigRevision", "embeddingModel", "metadataSchema",
                  "runId", "textHash", "textS3Uri"]
WINDOW_RE = re.compile(r"^([0-9]{4})-([0-9]{4})$")


def check_store_name(name):
    """Exit unless name is exactly scholarchain-demo-store-<run id> (fullmatch: no whitespace,
    no uppercase, no ARN, no bare prefix, at most 63 characters)."""
    if not isinstance(name, str) or not NAME_RE.fullmatch(name):
        raise SystemExit("refusing name %r: must be scholarchain-demo-store-<run id> matching "
                         "^scholarchain-demo-store-[a-z0-9][a-z0-9-]{6,37}[a-z0-9]$" % (name,))
    return name


def store_name(demo_run_id):
    if not isinstance(demo_run_id, str) or not RUN_ID_RE.fullmatch(demo_run_id):
        raise SystemExit("refusing run id %r: must match ^[a-z0-9][a-z0-9-]{6,37}[a-z0-9]$" % (
            demo_run_id,))
    return NAME_PREFIX + demo_run_id


def file_sha256(path):
    h = hashlib.sha256()
    with open(path, "rb") as fh:
        for block in iter(lambda: fh.read(1 << 20), b""):
            h.update(block)
    return h.hexdigest()


def canonical_json(value):
    return json.dumps(value, sort_keys=True, separators=(",", ":"), ensure_ascii=False,
                      allow_nan=False)


def text_hash(text):
    return "sha256:" + hashlib.sha256(text.encode("utf-8")).hexdigest()


def content_hash(row):
    return text_hash(canonical_json(row))


def embed(text, dimension=DIMENSION):
    body = text.encode("utf-8")
    raw = []
    i = 0
    while len(raw) < dimension:
        digest = hashlib.sha256(body + b"\x00" + struct.pack(">I", i)).digest()
        for j in range(8):
            (v,) = struct.unpack(">i", digest[4 * j:4 * j + 4])
            raw.append(v / 2147483648.0)
        i += 1
    raw = raw[:dimension]
    norm = math.sqrt(sum(x * x for x in raw))
    return [struct.unpack(">f", struct.pack(">f", x / norm))[0] for x in raw]


def to_attr(value):
    """Python value -> DynamoDB typed attribute (low-level client shape).

    Raises ValueError (a rejected row, never a crash) for NaN/Infinity, numbers outside what
    DynamoDB stores, non-string map keys and unsupported types (Decimal, datetime, bytes, ...)."""
    if value is None:
        return {"NULL": True}
    if isinstance(value, bool):
        return {"BOOL": value}
    if isinstance(value, int):
        if abs(value) >= 10 ** 38:
            raise ValueError("integer outside DynamoDB's 38 digits")
        return {"N": str(value)}
    if isinstance(value, float):
        if not math.isfinite(value):
            raise ValueError("non-finite number (NaN or Infinity)")
        if value != 0.0 and not (1e-130 <= abs(value) <= 9.9e125):
            raise ValueError("number outside DynamoDB's range")
        return {"N": repr(value)}
    if isinstance(value, str):
        return {"S": value}
    if isinstance(value, (list, tuple)):
        return {"L": [to_attr(v) for v in value]}
    if isinstance(value, dict):
        for k in value:
            if not isinstance(k, str):
                raise ValueError("map key is not a string")
        return {"M": {k: to_attr(v) for k, v in value.items()}}
    raise ValueError("unsupported value type " + type(value).__name__)


def from_attr(attr):
    (kind, val), = attr.items()
    if kind == "NULL":
        return None
    if kind == "N":
        return float(val) if any(c in val for c in ".eE") else int(val)
    if kind == "L":
        return [from_attr(v) for v in val]
    if kind == "M":
        return {k: from_attr(v) for k, v in val.items()}
    return val


def key_of(table, row):
    """(pk, sk) or raise ValueError naming the missing column."""
    def need(*names):
        out = []
        for n in names:
            v = row.get(n)
            if not isinstance(v, str) or v == "":
                raise ValueError("column " + n + " is missing or not a string")
            out.append(v)
        return out

    if table == "researcher-metrics":
        r, i, w = need("graphRunId", "researcherId", "window")
        return "RESEARCHER#%s#%s" % (r, i), "METRICS#" + w
    if table == "coauthor-edges":
        r, e, w = need("graphRunId", "edgeId", "window")
        return "EDGE#%s#%s" % (r, e), "SUMMARY#" + w
    if table == "edge-evidence":
        r, e, w, wk, ma, mb = need("graphRunId", "edgeId", "window", "workId", "mentionIdA",
                                   "mentionIdB")
        return "EDGE#%s#%s" % (r, e), "EVIDENCE#%s#%s#%s#%s" % (w, wk, ma, mb)
    if table == "community-summary":
        r, c, w = need("graphRunId", "communityId", "window")
        return "COMMUNITY#%s#%s" % (r, c), "SUMMARY#" + w
    raise ValueError("table " + table + " has no DynamoDB item mapping")


def make_item(table, row, expected_run):
    """Typed DynamoDB item for a row, or raise ValueError (rejected, never loaded)."""
    for col in REQUIRED_PROVENANCE:
        if not isinstance(row.get(col), str) or not row.get(col):
            raise ValueError("column " + col + " is missing or not a string")
    if row["graphRunId"] != expected_run:
        raise ValueError("row of run %s is not run %s" % (row["graphRunId"], expected_run))
    clash = [c for c in RESERVED_COLUMNS if c in row]
    if clash:
        raise ValueError("row has reserved column(s) " + ", ".join(clash))
    pk, sk = key_of(table, row)
    item = {k: to_attr(v) for k, v in row.items()}
    item.update({
        "pk": {"S": pk}, "sk": {"S": sk},
        "recordType": {"S": RECORD_TYPES[table]},
        "contentHash": {"S": content_hash(row)},
        "sourceTable": {"S": table},
        "loaderVersion": {"S": LOADER_VERSION},
    })
    if len(pk.encode()) > 2048 or len(sk.encode()) > 1024:
        raise ValueError("partition or sort key too long")
    if len(canonical_json(row).encode()) > 380 * 1024:
        raise ValueError("item would exceed 400 KB")
    return item


def adjacency_items(edge_row):
    """Two adjacency items for one coauthor-edges row (one per endpoint)."""
    out = []
    run, w = edge_row["graphRunId"], edge_row["window"]
    for me, other in ((edge_row["researcherA"], edge_row["researcherB"]),
                      (edge_row["researcherB"], edge_row["researcherA"])):
        base = {c: edge_row[c] for c in ("edgeId", "weight", "firstYear", "lastYear",
                                         "supportingWorkIds", "graphRunId",
                                         "mappingPolicyVersion", "mappingRunId", "evidenceClass",
                                         "metricVersion", "window") if c in edge_row}
        base["researcherId"] = me
        base["coauthorId"] = other
        item = {k: to_attr(v) for k, v in base.items()}
        item.update({
            "pk": {"S": "RESEARCHER#%s#%s" % (run, me)},
            "sk": {"S": "COAUTHOR#%s#%s" % (w, other)},
            "recordType": {"S": ADJACENCY_TYPE},
            "contentHash": {"S": content_hash(base)},
            "sourceTable": {"S": "coauthor-edges"},
            "loaderVersion": {"S": LOADER_VERSION},
        })
        out.append(item)
    return out


def _describe_researcher(r):
    return "Researcher %s in window %s: %d works, %d distinct coauthors, community %s." % (
        r.get("researcherId", "?"), r.get("window", "?"), r.get("works") or 0,
        r.get("distinctCoauthors") or 0, r.get("communityId", "?"))


def _describe_community(r):
    return ("Community %s in window %s: %d researchers, %d internal edges (weight %d), "
            "%d cross edges (weight %d).") % (
        r.get("communityId", "?"), r.get("window", "?"), r.get("communitySize") or 0,
        r.get("internalEdges") or 0, r.get("internalWeight") or 0, r.get("crossEdges") or 0,
        r.get("crossWeight") or 0)


def make_vector(kind, row, text, expected_run, text_prefix):
    """(vector record dict for put_vectors, text record) or raise ValueError."""
    for col in REQUIRED_PROVENANCE:
        if not isinstance(row.get(col), str) or not row.get(col):
            raise ValueError("column " + col + " is missing or not a string")
    if row["graphRunId"] != expected_run:
        raise ValueError("row of run %s is not run %s" % (row["graphRunId"], expected_run))
    window = row.get("window") or ""
    m = WINDOW_RE.match(window)
    if not m:
        raise ValueError("window %r is not <startYear>-<endYear>" % window)
    if kind == "researcher":
        rid, doc_type, ref = row["researcherId"], "researcher-profile", "researcherId"
    else:
        rid, doc_type, ref = row["communityId"], "collaboration-community", "communityId"
    vid = "%s/%s/%s/%s" % (kind, expected_run, rid, window)
    if len(vid) > 1024:
        raise ValueError("vector id too long")
    th = text_hash(text)
    metadata = {
        "documentType": doc_type, "sourceDataset": SOURCE_DATASET,
        "windowStartYear": int(m.group(1)), "windowEndYear": int(m.group(2)),
        "chunkId": vid, "embeddingConfigRevision": EMBEDDING_LABEL,
        "embeddingModel": EMBEDDING_LABEL, "metadataSchema": METADATA_SCHEMA,
        "runId": expected_run, "textHash": th, ref: rid,
    }
    if text_prefix:
        # Only with a real s3:// prefix. The texts are NOT uploaded by these scripts.
        metadata["textS3Uri"] = text_prefix.rstrip("/") + "/" + th[len("sha256:"):] + ".txt"
    rec = {"key": vid, "data": {"float32": embed(text)}, "metadata": metadata}
    txt = {"vectorId": vid, "text": text, "textHash": th, "sourceRunId": expected_run,
           "mappingPolicyVersion": row["mappingPolicyVersion"],
           "sourceTable": "researcher-metrics" if kind == "researcher" else "community-summary",
           "embeddingModel": EMBEDDING_LABEL}
    return rec, txt


def convert(tables, expected_run, text_prefix):
    """tables: {name: [row dict, with 'window' where the table is partitioned]}.

    Returns dict(items, vectors_researcher, vectors_community, texts, rejected)."""
    items, rejected = [], []
    for t in CONVERTED_TABLES:
        for row in tables.get(t, []):
            try:
                items.append(make_item(t, row, expected_run))
                if t == "coauthor-edges":
                    items.extend(adjacency_items(row))
            except (ValueError, KeyError, TypeError) as e:
                rejected.append("%s: %s" % (t, e))
    summaries = {}
    for r in tables.get("semantic-summaries", []):
        if r.get("subjectKind") == "RESEARCHER_WINDOW" and r.get("text"):
            summaries[(r.get("subjectId"), r.get("window"))] = r["text"]
    vr, vc, texts = [], [], []
    for row in tables.get("researcher-metrics", []):
        try:
            text = summaries.get((row.get("researcherId"), row.get("window"))) or \
                _describe_researcher(row)
            rec, txt = make_vector("researcher", row, text, expected_run, text_prefix)
            vr.append(rec)
            texts.append(txt)
        except (ValueError, KeyError, TypeError) as e:
            rejected.append("researcher-metrics vector: %s" % e)
    for row in tables.get("community-summary", []):
        try:
            rec, txt = make_vector("community", row, _describe_community(row), expected_run,
                                   text_prefix)
            vc.append(rec)
            texts.append(txt)
        except (ValueError, KeyError, TypeError) as e:
            rejected.append("community-summary vector: %s" % e)
    vids = [r["key"] for r in vr + vc]
    for d in sorted({v for v in vids if vids.count(v) > 1}):
        rejected.append("duplicate vector id " + d)
    keys = [i["pk"]["S"] + "|" + i["sk"]["S"] for i in items]
    dup = {k for k in keys if keys.count(k) > 1}
    for d in sorted(dup):
        rejected.append("duplicate item key " + d)
    items = [i for i in items if (i["pk"]["S"] + "|" + i["sk"]["S"]) not in dup]
    return {"items": items, "vectors_researcher": vr, "vectors_community": vc, "texts": texts,
            "rejected": rejected}


def aws_session_checked(need_names=()):
    """boto3 session after the same style of checks as scripts/emr-demo-preflight.sh.

    Requires AWS_PROFILE (a profile NAME), AWS_REGION == us-east-2, account 123456789012, and
    every name in need_names starting with the demo-store prefix (never an O1 resource)."""
    profile = os.environ.get("AWS_PROFILE", "")
    if not profile or "/" in profile or profile.startswith("."):
        raise SystemExit("AWS_PROFILE must be set to a profile NAME")
    if os.environ.get("AWS_REGION") != REGION:
        raise SystemExit("AWS_REGION must be " + REGION)
    for n in need_names:
        check_store_name(n)
    import boto3  # imported late so a dry run needs no SDK
    session = boto3.Session(profile_name=profile, region_name=REGION)
    acct = session.client("sts").get_caller_identity()["Account"]
    if acct != ACCOUNT_ID:
        raise SystemExit("account %s is not %s" % (acct, ACCOUNT_ID))
    return session
