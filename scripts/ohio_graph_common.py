"""Shared helpers for the Ohio Neptune Analytics scripts (ohio-graph-load.py, ohio-graph-query.py).

Reads the typed items written by scripts/ohio-store-prepare.py (dynamodb-items.ndjson), checks their
provenance, builds idempotent openCypher statements with parameters, and talks to one Amazon Neptune
Analytics graph named scholarchain-demo-graph-<demo run id>. No AWS call is made by anything here
except aws_session_checked, find_graph and run_query, which the scripts call only with --apply or --run.
"""
import hashlib
import json
import math
import os
import re

ACCOUNT_ID = "123456789012"
REGION = "us-east-2"
NAME_PREFIX = "scholarchain-demo-graph-"
RUN_ID_RE = re.compile(r"[a-z0-9][a-z0-9-]{6,37}[a-z0-9]")
NAME_RE = re.compile(r"scholarchain-demo-graph-[a-z0-9][a-z0-9-]{6,37}[a-z0-9]")
LOADER_VERSION = "graph-neptune-loader-py-v1"
ITEMS_FILE = "dynamodb-items.ndjson"
BATCH = 25
INT_RE = re.compile(r"-?[0-9]{1,18}")

RT_RES = "graph-researcher-summary-v1"
RT_COMM = "graph-community-summary-v1"
RT_EDGE = "graph-edge-summary-v1"
RT_EVID = "graph-edge-evidence-v1"
RT_ADJ = "graph-coauthor-adjacency-v1"
KNOWN_TYPES = (RT_RES, RT_COMM, RT_EDGE, RT_EVID, RT_ADJ)

RES_PROPS = ("window", "works", "distinctCoauthors", "coauthorSlots", "avgCoauthorsPerWork",
             "maxCoauthors", "maxTeamSize", "weightedDegree", "coreness", "componentId",
             "componentSize", "communityId", "maxCoauthorWorkIds", "resolvedSubsetWorks",
             "metricVersion", "teamSizeBasis")
COMM_PROPS = ("window", "communitySize", "internalEdges", "internalWeight", "crossEdges",
              "crossWeight", "metricVersion")
EDGE_PROPS = ("window", "weight", "firstYear", "lastYear", "supportingWorkIds",
              "edgePolicyVersion", "metricVersion")
EVID_PROPS = ("edgeId", "workId", "workYear", "mentionIdA", "mentionIdB", "resolutionA",
              "resolutionB", "researcherA", "researcherB", "j08PairPresent",
              "workMentionPairCount", "incompleteWorkPolicy", "edgeEvidenceVersion", "exportRunId",
              "exportManifestSha256", "dblpExtractRunId", "dblpExtractSnapshot", "resolutionRunId",
              "resolutionSnapshot", "resolutionPolicySha256", "projectionRule", "window",
              "metricVersion")
PROV_PROPS = ("mappingPolicyVersion", "mappingRunId", "evidenceClass", "sourceContentHash",
              "loaderVersion")
PROVENANCE_KEYS = ("graphRunId", "mappingPolicyVersion", "evidenceClass")


# ----- names -------------------------------------------------------------------------------------
def graph_name(demo_run_id):
    """scholarchain-demo-graph-<run id>, or exit when the run id is not acceptable."""
    if not isinstance(demo_run_id, str) or not RUN_ID_RE.fullmatch(demo_run_id):
        raise SystemExit("refusing run id %r: must match ^[a-z0-9][a-z0-9-]{6,37}[a-z0-9]$" % (
            demo_run_id,))
    return NAME_PREFIX + demo_run_id


def check_graph_name(name):
    """Exit unless name is exactly scholarchain-demo-graph-<run id> (no whitespace, no uppercase, no
    ARN, no bare prefix, at most 63 characters, never a store table or an O1 resource)."""
    if not isinstance(name, str) or not NAME_RE.fullmatch(name):
        raise SystemExit("refusing graph name %r: must be scholarchain-demo-graph-<run id> matching "
                         "^scholarchain-demo-graph-[a-z0-9][a-z0-9-]{6,37}[a-z0-9]$" % (name,))
    return name


# ----- input -------------------------------------------------------------------------------------
def file_sha256(path):
    h = hashlib.sha256()
    with open(path, "rb") as fh:
        for chunk in iter(lambda: fh.read(1 << 20), b""):
            h.update(chunk)
    return h.hexdigest()


def read_items(data_dir, expect_graph_run):
    """Typed items of dynamodb-items.ndjson after the sha256, run id and rejected-rows checks."""
    rp = os.path.join(data_dir, "load-report.json")
    if not os.path.isfile(rp):
        raise SystemExit("load-report.json not found in " + data_dir)
    with open(rp, encoding="utf-8") as fh:
        report = json.load(fh)
    if report.get("rejected"):
        raise SystemExit("load-report.json lists rejected rows; fix the input first")
    meta = (report.get("files") or {}).get(ITEMS_FILE)
    if not isinstance(meta, dict) or not meta.get("sha256"):
        raise SystemExit("load-report.json has no sha256 for " + ITEMS_FILE)
    path = os.path.join(data_dir, ITEMS_FILE)
    if not os.path.isfile(path):
        raise SystemExit(ITEMS_FILE + " not found in " + data_dir)
    if file_sha256(path) != meta["sha256"]:
        raise SystemExit("sha256 of %s differs from load-report.json: input was changed" % ITEMS_FILE)
    if report.get("graphRunId") != expect_graph_run:
        raise SystemExit("load-report.json is of graph run %r, not %r" % (
            report.get("graphRunId"), expect_graph_run))
    items = []
    with open(path, encoding="utf-8") as fh:
        for n, line in enumerate(fh, 1):
            line = line.strip()
            if not line:
                continue
            try:
                items.append(json.loads(line))
            except ValueError:
                raise SystemExit("line %d of %s is not JSON" % (n, ITEMS_FILE))
    if isinstance(report.get("items"), int) and report["items"] != len(items):
        raise SystemExit("%s has %d items, load-report.json says %d" % (
            ITEMS_FILE, len(items), report["items"]))
    return items


def plain(v):
    """Python value of one typed attribute value ({"S": ...}, {"N": ...}, ...)."""
    if not isinstance(v, dict) or len(v) != 1:
        raise ValueError("not a typed attribute value")
    (t, x), = v.items()
    if t == "S" and isinstance(x, str):
        return x
    if t == "N" and isinstance(x, str):
        try:
            f = float(x)
        except ValueError:
            raise ValueError("bad number " + repr(x))
        if not math.isfinite(f):
            raise ValueError("non-finite number")
        return int(x) if INT_RE.fullmatch(x) else f
    if t == "BOOL" and isinstance(x, bool):
        return x
    if t == "NULL":
        return None
    if t == "L" and isinstance(x, list):
        return [plain(i) for i in x]
    if t == "M" and isinstance(x, dict):
        return {k: plain(i) for k, i in x.items()}
    raise ValueError("unsupported attribute type " + str(t))


def scalar(v):
    """Scalar property value: lists and maps become canonical JSON strings."""
    p = plain(v)
    if isinstance(p, (list, dict)):
        return json.dumps(p, sort_keys=True, separators=(",", ":"), ensure_ascii=False)
    return p


def _text(row, name):
    v = row.get(name)
    return v if isinstance(v, str) and v != "" else None


def build_plan(items, run):
    """(plan, expected counts). Exits on a missing provenance column, a foreign run, an unknown
    record type, a duplicate key or a dangling reference. Adjacency items are skipped (derivable)."""
    by_type = {RT_RES: [], RT_COMM: [], RT_EDGE: [], RT_EVID: []}
    for n, item in enumerate(items, 1):
        try:
            row = {k: scalar(v) for k, v in item.items()}
        except ValueError as e:
            raise SystemExit("item %d: %s" % (n, e))
        rt = row.get("recordType")
        if rt not in KNOWN_TYPES:
            raise SystemExit("item %d has unknown recordType %r" % (n, rt))
        for col in ("graphRunId", "mappingPolicyVersion"):
            if _text(row, col) is None:
                raise SystemExit("item %d lacks provenance column %s" % (n, col))
        if row["graphRunId"] != run:
            raise SystemExit("item %d is of graph run %s, not %s" % (n, row["graphRunId"], run))
        if rt != RT_ADJ:
            by_type[rt].append((n, row))

    def need(n, row, *cols):
        for c in cols:
            if _text(row, c) is None:
                raise SystemExit("item %d (%s) lacks %s" % (n, row["recordType"], c))

    def props(row, names):
        p = {k: row[k] for k in names if row.get(k) is not None}
        p["mappingPolicyVersion"] = row["mappingPolicyVersion"]
        for k, src in (("mappingRunId", "mappingRunId"), ("evidenceClass", "evidenceClass"),
                       ("sourceContentHash", "contentHash")):
            if row.get(src) is not None:
                p[k] = row[src]
        p["loaderVersion"] = LOADER_VERSION
        return p

    def rel(row, **ids):
        out = dict(ids)
        out["graphRunId"] = run
        out["p"] = props(row, ())
        return out

    plan = {"researchers": [], "communities": [], "evidence": [], "member_of": [],
            "coauthors": [], "has_evidence": []}
    res_ids, comm_ids, evid_ids, edge_ids = set(), set(), set(), set()
    for n, row in by_type[RT_RES]:
        need(n, row, "researcherId", "communityId")
        if row["researcherId"] in res_ids:
            raise SystemExit("duplicate researcher " + row["researcherId"])
        res_ids.add(row["researcherId"])
        plan["researchers"].append({"id": row["researcherId"], "graphRunId": run,
                                    "p": props(row, RES_PROPS)})
    for n, row in by_type[RT_COMM]:
        need(n, row, "communityId")
        if row["communityId"] in comm_ids:
            raise SystemExit("duplicate community " + row["communityId"])
        comm_ids.add(row["communityId"])
        plan["communities"].append({"id": row["communityId"], "graphRunId": run,
                                    "p": props(row, COMM_PROPS)})
    for n, row in by_type[RT_RES]:
        if row["communityId"] not in comm_ids:
            raise SystemExit("researcher %s refers to unknown community %s" % (
                row["researcherId"], row["communityId"]))
        plan["member_of"].append(rel(row, r=row["researcherId"], c=row["communityId"]))
    for n, row in by_type[RT_EDGE]:
        need(n, row, "edgeId", "researcherA", "researcherB")
        if row["edgeId"] in edge_ids:
            raise SystemExit("duplicate edge " + row["edgeId"])
        edge_ids.add(row["edgeId"])
        for end in ("researcherA", "researcherB"):
            if row[end] not in res_ids:
                raise SystemExit("edge %s refers to unknown researcher %s" % (row["edgeId"], row[end]))
        plan["coauthors"].append({"id": row["edgeId"], "a": row["researcherA"],
                                  "b": row["researcherB"], "graphRunId": run,
                                  "p": props(row, EDGE_PROPS)})
    pairs = set()
    for n, row in by_type[RT_EVID]:
        need(n, row, "edgeId", "workId", "mentionIdA", "mentionIdB", "researcherA", "researcherB")
        vid = "%s#%s#%s#%s" % (row["edgeId"], row["workId"], row["mentionIdA"], row["mentionIdB"])
        if vid in evid_ids:
            raise SystemExit("duplicate evidence " + vid)
        evid_ids.add(vid)
        plan["evidence"].append({"id": vid, "graphRunId": run, "p": props(row, EVID_PROPS)})
        for end in ("researcherA", "researcherB"):
            if row[end] not in res_ids:
                raise SystemExit("evidence %s refers to unknown researcher %s" % (vid, row[end]))
            pairs.add((row[end], vid))
            plan["has_evidence"].append(rel(row, r=row[end], v=vid))
    # one HAS_EVIDENCE per distinct (researcher, evidence) pair
    seen, unique = set(), []
    for r in plan["has_evidence"]:
        key = (r["r"], r["v"])
        if key not in seen:
            seen.add(key)
            unique.append(r)
    plan["has_evidence"] = unique
    if not (plan["researchers"] and plan["coauthors"] and plan["evidence"]):
        raise SystemExit("refusing an input with no researchers, coauthor edges or evidence rows")
    expected = {"Researcher": len(plan["researchers"]), "Community": len(plan["communities"]),
                "COAUTHOR": len(plan["coauthors"]), "Evidence": len(plan["evidence"]),
                "MEMBER_OF": len(plan["member_of"]), "HAS_EVIDENCE": len(pairs)}
    return plan, expected


# ----- statements ----------------------------------------------------------------------------------
def _set(var, names):
    """One map merge: properties absent from row.p are left out instead of being set to null."""
    return "%s += row.p" % var


def statements():
    """(label, plan key, openCypher text). Rows come only through the $rows parameter."""
    return [
        ("Researcher", "researchers",
         "UNWIND $rows AS row MERGE (n:Researcher {id: row.id, graphRunId: row.graphRunId}) SET "
         + _set("n", RES_PROPS + PROV_PROPS)),
        ("Community", "communities",
         "UNWIND $rows AS row MERGE (n:Community {id: row.id, graphRunId: row.graphRunId}) SET "
         + _set("n", COMM_PROPS + PROV_PROPS)),
        ("Evidence", "evidence",
         "UNWIND $rows AS row MERGE (n:Evidence {id: row.id, graphRunId: row.graphRunId}) SET "
         + _set("n", EVID_PROPS + PROV_PROPS)),
        ("MEMBER_OF", "member_of",
         "UNWIND $rows AS row "
         "MATCH (r:Researcher {id: row.r, graphRunId: row.graphRunId}) "
         "MATCH (c:Community {id: row.c, graphRunId: row.graphRunId}) "
         "MERGE (r)-[m:MEMBER_OF {graphRunId: row.graphRunId}]->(c) SET "
         + _set("m", PROV_PROPS)),
        ("COAUTHOR", "coauthors",
         "UNWIND $rows AS row "
         "MATCH (a:Researcher {id: row.a, graphRunId: row.graphRunId}) "
         "MATCH (b:Researcher {id: row.b, graphRunId: row.graphRunId}) "
         "MERGE (a)-[e:COAUTHOR {edgeId: row.id, graphRunId: row.graphRunId}]->(b) SET "
         + _set("e", EDGE_PROPS + PROV_PROPS)),
        ("HAS_EVIDENCE", "has_evidence",
         "UNWIND $rows AS row "
         "MATCH (r:Researcher {id: row.r, graphRunId: row.graphRunId}) "
         "MATCH (v:Evidence {id: row.v, graphRunId: row.graphRunId}) "
         "MERGE (r)-[h:HAS_EVIDENCE {graphRunId: row.graphRunId}]->(v) SET "
         + _set("h", PROV_PROPS)),
    ]


COUNT_QUERIES = {
    "Researcher": "MATCH (n:Researcher {graphRunId: $run}) RETURN count(n) AS c",
    "Community": "MATCH (n:Community {graphRunId: $run}) RETURN count(n) AS c",
    "Evidence": "MATCH (n:Evidence {graphRunId: $run}) RETURN count(n) AS c",
    "MEMBER_OF": ("MATCH (:Researcher {graphRunId: $run})-[m:MEMBER_OF {graphRunId: $run}]->"
                  "(:Community {graphRunId: $run}) RETURN count(m) AS c"),
    "COAUTHOR": ("MATCH (:Researcher {graphRunId: $run})-[e:COAUTHOR {graphRunId: $run}]->"
                 "(:Researcher {graphRunId: $run}) RETURN count(e) AS c"),
    "HAS_EVIDENCE": ("MATCH (:Researcher {graphRunId: $run})-[h:HAS_EVIDENCE {graphRunId: $run}]->"
                     "(:Evidence {graphRunId: $run}) RETURN count(h) AS c"),
}

_WRITE_WORDS = re.compile(r"\b(CREATE|MERGE|DELETE|DETACH|SET|REMOVE|DROP|LOAD|CALL|FOREACH)\b",
                          re.IGNORECASE)


def assert_read_only(query):
    m = _WRITE_WORDS.search(query)
    if m:
        raise SystemExit("refusing a query that contains the write or procedure keyword " + m.group(1))
    return query


def batches(rows, size=BATCH):
    for i in range(0, len(rows), size):
        yield rows[i:i + size]


# ----- AWS (only after --apply or --run) -----------------------------------------------------------
def aws_session_checked():
    """boto3 session after the checks of scripts/emr-demo-preflight.sh: AWS_PROFILE is a profile name,
    AWS_REGION is us-east-2, the caller account is 123456789012."""
    profile = os.environ.get("AWS_PROFILE", "")
    if not profile or "/" in profile or profile.startswith("."):
        raise SystemExit("AWS_PROFILE must be set to a profile NAME")
    if os.environ.get("AWS_REGION") != REGION:
        raise SystemExit("AWS_REGION must be " + REGION)
    import boto3  # imported late so a dry run needs no SDK
    session = boto3.Session(profile_name=profile, region_name=REGION)
    acct = session.client("sts").get_caller_identity()["Account"]
    if acct != ACCOUNT_ID:
        raise SystemExit("account %s is not %s" % (acct, ACCOUNT_ID))
    return session


def find_graph(session, name):
    """(neptune-graph client, graph id) of the single AVAILABLE graph called name."""
    check_graph_name(name)
    client = session.client("neptune-graph")
    found, token = [], None
    while True:
        kw = {"maxResults": 100}
        if token:
            kw["nextToken"] = token
        resp = client.list_graphs(**kw)
        found += [g for g in resp.get("graphs", []) if g.get("name") == name]
        token = resp.get("nextToken")
        if not token:
            break
    if len(found) != 1:
        raise SystemExit("expected exactly one graph named %s, found %d" % (name, len(found)))
    if found[0].get("status") != "AVAILABLE":
        raise SystemExit("graph %s is %s, not AVAILABLE" % (name, found[0].get("status")))
    return client, found[0]["id"]


def run_query(client, graph_id, query, params=None):
    """Results (list of dicts) of one openCypher statement; parameters only through the map."""
    kw = {"graphIdentifier": graph_id, "queryString": query, "language": "OPEN_CYPHER"}
    if params:
        kw["parameters"] = params
    resp = client.execute_query(**kw)
    body = resp["payload"].read()
    if isinstance(body, bytes):
        body = body.decode("utf-8")
    doc = json.loads(body) if body else {}
    return doc.get("results", [])


def count_of(results):
    if len(results) != 1 or not isinstance(results[0].get("c"), int):
        raise SystemExit("unexpected count result %r" % (results,))
    return results[0]["c"]


def verify_counts(client, graph_id, run, expected):
    """List of 'label: graph has X, input expects Y' strings; empty when every count matches."""
    bad = []
    for label in ("Researcher", "Community", "Evidence", "MEMBER_OF", "COAUTHOR", "HAS_EVIDENCE"):
        got = count_of(run_query(client, graph_id, COUNT_QUERIES[label], {"run": run}))
        if got != expected[label]:
            bad.append("%s: graph has %d, input expects %d" % (label, got, expected[label]))
    return bad
