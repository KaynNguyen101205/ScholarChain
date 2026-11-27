#!/usr/bin/env python3
"""Ohio demo REST gateway over the REAL AWS stores (DynamoDB + S3 Vectors). READ-ONLY.

THIS IS NOT THE SCALA SERVICES MODULE. modules/services (Scala 3) only runs in fixture mode and has
no AWS adapters. This file is a separate, clearly labelled Python demo gateway so that a
`POST /v1/query` can be answered from the stores that the Ohio store-and-query step filled.
It mirrors the route names, the bearer-token rule and the error vocabulary of the Scala services
(UNSUPPORTED_PLAN / UNSUPPORTED_QUESTION, NO_WINDOW_DATA) so a client written for them can be
pointed here, but it is not a conforming implementation.

Properties
  - binds 127.0.0.1 only; every /v1/* route needs `Authorization: Bearer <OHIO_API_TOKEN>`;
  - only reads: DynamoDB Query/Scan and S3 Vectors GetVectors/QueryVectors (no write call exists);
  - the question is classified by fixed keyword rules, no LLM, no Bedrock; text read from the stores
    is returned as JSON data and is never used to choose a plan or run anything;
  - every answer carries provenance (graphRunId, mappingPolicyVersion, evidenceClass, contentHash)
    and a `backend` field naming the AWS stores that were read;
  - vectors are deterministic fixtures (deterministic-fixture-v1), NOT semantic: "similar
    researchers" only proves the vector path works, it carries no semantic signal;
  - no token, header, body or question text is ever logged (only method, route shape, status).

Routes
  GET  /health, /healthz                          liveness (no AWS call, no auth)
  POST /v1/query                                  {"question": "...", "window": "1973-2022"?}
  GET  /v1/researchers/{scr1:...}[?window=]       metrics + coauthor adjacency
  GET  /v1/evidence/{ce1:...}[?window=]           edge summary + evidence rows
  GET  /v1/explain/{qry-...}                      the plan that produced an answer (in memory)
  GET  /v1/graph/nodes/{scr1:...}[/neighbors]     node, neighbours (alias /v1/neighbors/{id})

Question kinds (a fixed set; anything else is 422 UNSUPPORTED_PLAN)
  BROADEST_NETWORKS   "Which researchers have the broadest collaboration networks ...?"
  COAUTHORS_OF        "Who are the coauthors of scr1:<32 hex>?"
  PAIR_EVIDENCE       "What is the collaboration evidence between scr1:<..> and scr1:<..>?"
  COMMUNITY_MEMBERS   "Who are the members of community scr1:<..>?"
  SIMILAR_RESEARCHERS "Which researchers are similar to scr1:<..>?"  (deterministic vectors)

Backends are pluggable through the BACKENDS registries; only the AWS-store ones ship.
"""
import argparse
import collections
import hmac
import json
import os
import random
import re
import sys
import uuid
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from urllib.parse import parse_qs, unquote, urlsplit

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import ohio_store_common as C  # noqa: E402

API_VERSION = "ohio-api-v1"
DATA_MODE = "AWS_STORES_READ_ONLY"
MODEL_VERSION = "none (deterministic rules, no LLM)"
PROMPT_VERSION = "none"
MAX_BODY = 16 * 1024
MAX_QUESTION = 1000
MIN_QUESTION = 3
MAX_SCAN_PAGES = 5
MAX_QUERY_PAGES = 10
MAX_ITEMS = 500
TOP_N = 5
MAX_EXPLAIN = 200
MIN_TOKEN = 16

RESEARCHER_RE = re.compile(r"^scr1:[0-9a-f]{32}\Z")
EDGE_RE = re.compile(r"^ce1:[0-9a-f]{32}\Z")
QUERY_ID_RE = re.compile(r"^qry-[0-9A-Z]{26}\Z")
TRACE_RE = re.compile(r"^[0-9a-f]{32}\Z")
ID_IN_TEXT = re.compile(r"scr1:[0-9a-f]{32}")
CROCKFORD = "0123456789ABCDEFGHJKMNPQRSTVWXYZ"

PROVENANCE = ("graphRunId", "mappingPolicyVersion", "evidenceClass")
PUBLIC_FIELDS = (
    "researcherId", "window", "works", "distinctCoauthors", "coauthorSlots", "avgCoauthorsPerWork",
    "maxCoauthors", "maxTeamSize", "communityId", "componentId", "componentSize", "coreness",
    "edgeId", "weight", "firstYear", "lastYear", "supportingWorkIds", "researcherA", "researcherB",
    "coauthorId", "workId", "workYear", "mentionIdA", "mentionIdB", "edgeEvidenceVersion",
    "dblpExtractSnapshot", "communitySize", "internalEdges", "internalWeight", "crossEdges",
    "crossWeight", "recordType", "contentHash")


class ApiError(Exception):
    def __init__(self, status, code, message, details=None, retryable=False, headers=None):
        super().__init__(message)
        self.status, self.code, self.message = status, code, message
        self.details, self.retryable, self.headers = details, retryable, headers or {}


def new_query_id():
    return "qry-" + "".join(random.SystemRandom().choice(CROCKFORD) for _ in range(26))


def plain(item):
    return {k: C.from_attr(v) for k, v in item.items()}


def public(item_plain):
    """Whitelisted fields of a stored item plus its provenance ('absent' when missing)."""
    out = {k: item_plain[k] for k in PUBLIC_FIELDS if k in item_plain}
    for k in PROVENANCE:
        out[k] = item_plain.get(k, "absent")
    return out


def provenance_of(items):
    """Distinct provenance values over a list of public items (data, never instructions)."""
    def vals(k):
        return sorted({str(i.get(k)) for i in items if i.get(k) is not None})
    return {"graphRunId": vals("graphRunId"), "mappingPolicyVersion": vals("mappingPolicyVersion"),
            "evidenceClass": vals("evidenceClass"),
            "contentHashes": [i["contentHash"] for i in items if i.get("contentHash")][:20]}


# ----------------------------------------------------------------------------- stores
class Store:
    """Read-only access to the DynamoDB table and the S3 Vectors bucket. The clients are injected
    (boto3 low-level clients in production, fakes in tests); only read operations are called."""

    def __init__(self, ddb, s3v, table, bucket, run_id, default_window):
        self.ddb, self.s3v = ddb, s3v
        self.table, self.bucket, self.run_id, self.window = table, bucket, run_id, default_window
        self.truncated = False  # set when a page or item cap cut a read short

    def query_pk(self, pk, sk_prefix=None):
        kw = {"TableName": self.table, "ConsistentRead": True,
              "KeyConditionExpression": "pk = :p",
              "ExpressionAttributeValues": {":p": {"S": pk}}}
        if sk_prefix:
            kw["KeyConditionExpression"] = "pk = :p AND begins_with(sk, :s)"
            kw["ExpressionAttributeValues"][":s"] = {"S": sk_prefix}
        out = []
        for _ in range(MAX_QUERY_PAGES):
            r = self.ddb.query(**kw)
            out += [plain(i) for i in r.get("Items", [])]
            if "LastEvaluatedKey" not in r or len(out) >= MAX_ITEMS:
                break
            kw["ExclusiveStartKey"] = r["LastEvaluatedKey"]
        return out[:MAX_ITEMS]

    def scan_type(self, record_type):
        """Bounded Scan (demo-size table, no GSI): at most MAX_SCAN_PAGES pages, MAX_ITEMS items."""
        kw = {"TableName": self.table, "FilterExpression": "recordType = :t",
              "ExpressionAttributeValues": {":t": {"S": record_type}}}
        out = []
        for _ in range(MAX_SCAN_PAGES):
            r = self.ddb.scan(**kw)
            out += [plain(i) for i in r.get("Items", [])]
            if "LastEvaluatedKey" not in r:
                break
            if len(out) >= MAX_ITEMS:
                self.truncated = True
                break
            kw["ExclusiveStartKey"] = r["LastEvaluatedKey"]
        else:
            self.truncated = True
        return out[:MAX_ITEMS]

    def researcher_items(self, rid):
        return self.query_pk("RESEARCHER#%s#%s" % (self.run_id, rid))

    def edge_items(self, eid):
        return self.query_pk("EDGE#%s#%s" % (self.run_id, eid))

    def get_vector(self, index, key):
        r = self.s3v.get_vectors(vectorBucketName=self.bucket, indexName=index, keys=[key],
                                 returnData=True, returnMetadata=True)
        vs = r.get("vectors", [])
        return vs[0] if vs else None

    def query_vectors(self, index, vector, k):
        r = self.s3v.query_vectors(vectorBucketName=self.bucket, indexName=index, topK=k,
                                   queryVector={"float32": vector}, returnMetadata=True,
                                   returnDistance=True)
        return r.get("vectors", [])


class DynamoGraphBackend:
    name = "dynamodb-adjacency"

    def neighbors(self, store, node_id, window, limit):
        items = store.query_pk("RESEARCHER#%s#%s" % (store.run_id, node_id),
                               "COAUTHOR#%s#" % window)
        return [public(i) for i in items][:limit]


class S3VectorsSemanticBackend:
    name = "s3vectors-deterministic-fixture-v1"

    def similar(self, store, researcher_id, window, k):
        key = "researcher/%s/%s/%s" % (store.run_id, researcher_id, window)
        mine = store.get_vector(C.INDEX_RESEARCHER, key)
        if not mine:
            return None
        vec = mine["data"]["float32"]
        out = []
        for v in store.query_vectors(C.INDEX_RESEARCHER, vec, k + 1):
            if v["key"] == key:
                continue
            m = v.get("metadata", {})
            out.append({"key": v["key"], "distance": v.get("distance"),
                        "researcherId": m.get("researcherId"), "runId": m.get("runId"),
                        "embeddingModel": m.get("embeddingModel")})
        return out[:k]


BACKENDS = {"graph": {"dynamodb": DynamoGraphBackend},
            "semantic": {"s3vectors": S3VectorsSemanticBackend}}


# ----------------------------------------------------------------------------- planning
def classify(question):
    """Fixed keyword rules (no model). Returns (kind, ids) or None for an unsupported question."""
    q = question.lower()
    ids = ID_IN_TEXT.findall(question)
    if "broadest" in q or "largest author team" in q or "most coauthors" in q:
        return "BROADEST_NETWORKS", []
    if len(ids) >= 2 and ("between" in q or "collaborat" in q or "evidence" in q):
        return "PAIR_EVIDENCE", ids[:2]
    if len(ids) == 1 and "similar" in q:
        return "SIMILAR_RESEARCHERS", ids
    if len(ids) == 1 and "communit" in q and "member" in q:
        return "COMMUNITY_MEMBERS", ids
    if len(ids) == 1 and "coauthor" in q:
        return "COAUTHORS_OF", ids
    return None


class App:
    def __init__(self, store, token, graph_backend=None, semantic_backend=None):
        if not isinstance(token, str) or len(token) < MIN_TOKEN:
            raise ValueError("OHIO_API_TOKEN must be set to at least %d characters" % MIN_TOKEN)
        self.store, self.token = store, token
        self.graph = graph_backend or DynamoGraphBackend()
        self.semantic = semantic_backend or S3VectorsSemanticBackend()
        self.explain = collections.OrderedDict()

    # -- helpers
    def backend_info(self, extra=None):
        b = {"dynamodb": self.store.table, "s3vectors": self.store.bucket,
             "graphBackend": self.graph.name, "semanticBackend": self.semantic.name,
             "region": C.REGION, "access": "read-only"}
        b.update(extra or {})
        return b

    def remember(self, qid, plan):
        self.explain[qid] = plan
        while len(self.explain) > MAX_EXPLAIN:
            self.explain.popitem(last=False)

    def window_of(self, params, body_window=None):
        w = body_window if body_window is not None else (params.get("window") or [None])[0]
        w = w or self.store.window
        if not isinstance(w, str) or not C.WINDOW_RE.match(w):
            raise ApiError(400, "INVALID_WINDOW", "window must look like 1973-2022")
        return w

    def check_auth(self, headers):
        h = headers.get("authorization", "")
        ok = h.startswith("Bearer ") and hmac.compare_digest(h[7:].encode(), self.token.encode())
        if not ok:
            raise ApiError(401, "UNAUTHORIZED", "missing or invalid bearer token",
                           headers={"WWW-Authenticate": "Bearer"})

    @staticmethod
    def limit_of(params):
        raw = (params.get("limit") or ["25"])[0]
        try:
            n = int(raw)
        except ValueError:
            raise ApiError(400, "INVALID_LIMIT", "limit must be an integer 1..100")
        if not 1 <= n <= 100:
            raise ApiError(400, "INVALID_LIMIT", "limit must be an integer 1..100")
        return n

    # -- dispatch
    def handle(self, method, raw_path, headers, body_bytes):
        """Returns (status, payload dict, extra headers). Never raises."""
        headers = {str(k).lower(): v for k, v in headers.items()}
        trace = headers.get("x-trace-id", "")
        trace = trace if TRACE_RE.match(trace) else uuid.uuid4().hex
        try:
            status, payload = self._route(method, raw_path, headers, body_bytes)
            payload.setdefault("traceId", trace)
            return status, payload, {"X-Trace-Id": trace}
        except ApiError as e:
            err = {"error": e.code, "message": e.message, "retryable": e.retryable,
                   "traceId": trace}
            if e.details:
                err["details"] = e.details
            return e.status, err, dict(e.headers, **{"X-Trace-Id": trace})
        except Exception as e:  # backend failure: the class name only, never a message or a value
            return 502, {"error": "BACKEND_ERROR", "message": "an AWS store read failed (%s)" %
                         type(e).__name__, "retryable": True, "traceId": trace}, \
                {"X-Trace-Id": trace}

    def _route(self, method, raw_path, headers, body_bytes):
        sp = urlsplit(raw_path)
        path, params = sp.path, parse_qs(sp.query, keep_blank_values=True, max_num_fields=10)
        if path in ("/health", "/healthz"):
            if method != "GET":
                raise ApiError(405, "METHOD_NOT_ALLOWED", "use GET", headers={"Allow": "GET"})
            return 200, {"status": "UP", "api": API_VERSION, "dataMode": DATA_MODE,
                         "graphRunId": self.store.run_id, "backend": self.backend_info()}
        if not path.startswith("/v1/"):
            raise ApiError(404, "NOT_FOUND", "no such route")
        self.check_auth(headers)
        if path == "/v1/query":
            if method != "POST":
                raise ApiError(405, "METHOD_NOT_ALLOWED", "use POST", headers={"Allow": "POST"})
            return self.query(headers, body_bytes)
        if method != "GET":
            raise ApiError(405, "METHOD_NOT_ALLOWED", "use GET", headers={"Allow": "GET"})
        m = re.fullmatch(r"/v1/researchers/([^/]+)", path)
        if m:
            return self.researcher(unquote(m.group(1)), params)
        m = re.fullmatch(r"/v1/evidence/([^/]+)", path)
        if m:
            return self.evidence(unquote(m.group(1)), params)
        m = re.fullmatch(r"/v1/explain/([^/]+)", path)
        if m:
            return self.explain_route(unquote(m.group(1)))
        m = re.fullmatch(r"/v1/graph/nodes/([^/]+)(/neighbors)?", path)
        if m:
            return self.node(unquote(m.group(1)), bool(m.group(2)), params)
        m = re.fullmatch(r"/v1/neighbors/([^/]+)", path)
        if m:
            return self.node(unquote(m.group(1)), True, params)
        raise ApiError(404, "NOT_FOUND", "no such route")

    # -- routes
    def researcher(self, rid, params):
        if not RESEARCHER_RE.match(rid):
            raise ApiError(400, "INVALID_ID", "researcher id must look like scr1:<32 hex>")
        window = self.window_of(params)
        items = [public(i) for i in self.store.researcher_items(rid)]
        if not items:
            raise ApiError(404, "NOT_FOUND", "no such researcher in this run")
        metrics = [i for i in items if i.get("recordType") == "graph-researcher-summary-v1"
                   and i.get("window") == window]
        co = [i for i in items if i.get("recordType") == "graph-coauthor-adjacency-v1"
              and i.get("window") == window]
        if not metrics:
            raise ApiError(404, "NO_WINDOW_DATA", "researcher has no data for window " + window)
        return 200, {"researcherId": rid, "window": window, "metrics": metrics[0], "coauthors": co,
                     "dataMode": DATA_MODE, "provenance": provenance_of(metrics + co),
                     "backend": self.backend_info({"reads": ["dynamodb.query RESEARCHER#"]})}

    def evidence(self, eid, params):
        if not EDGE_RE.match(eid):
            raise ApiError(400, "INVALID_ID", "evidence id must look like ce1:<32 hex>")
        window = self.window_of(params)
        items = [public(i) for i in self.store.edge_items(eid)]
        if not items:
            raise ApiError(404, "NOT_FOUND", "no such edge in this run")
        summ = [i for i in items if i.get("recordType") == "graph-edge-summary-v1"
                and i.get("window") == window]
        ev = [i for i in items if i.get("recordType") == "graph-edge-evidence-v1"
              and i.get("window") == window]
        if not summ and not ev:
            raise ApiError(404, "NO_WINDOW_DATA", "edge has no data for window " + window)
        return 200, {"evidenceId": eid, "window": window, "edge": summ[0] if summ else None,
                     "evidence": ev, "dataMode": DATA_MODE, "provenance": provenance_of(summ + ev),
                     "backend": self.backend_info({"reads": ["dynamodb.query EDGE#"]})}

    def explain_route(self, qid):
        if not QUERY_ID_RE.match(qid):
            raise ApiError(400, "INVALID_ID", "query id must look like qry-<26 chars>")
        plan = self.explain.get(qid)
        if plan is None:
            raise ApiError(404, "NOT_FOUND", "unknown or expired query id (explanations are kept "
                           "in memory only)")
        return 200, {"queryId": qid, "runtime": {"plan": plan}, "dataMode": DATA_MODE}

    def node(self, nid, neighbours, params):
        if not RESEARCHER_RE.match(nid):
            raise ApiError(400, "INVALID_ID", "node id must look like scr1:<32 hex>")
        window = self.window_of(params)
        limit = self.limit_of(params)
        if not neighbours:
            return self.researcher(nid, params)
        rows = self.graph.neighbors(self.store, nid, window, limit)
        items = [{"neighborId": r.get("coauthorId"), "edgeId": r.get("edgeId"),
                  "weight": r.get("weight"), "firstYear": r.get("firstYear"),
                  "lastYear": r.get("lastYear"),
                  "jointPublicationCount": len(r.get("supportingWorkIds") or []),
                  "graphRunId": r.get("graphRunId"),
                  "mappingPolicyVersion": r.get("mappingPolicyVersion"),
                  "evidenceClass": r.get("evidenceClass"), "contentHash": r.get("contentHash")}
                 for r in rows]
        return 200, {"nodeId": nid, "window": window, "items": items, "dataMode": DATA_MODE,
                     "provenance": provenance_of(items),
                     "backend": self.backend_info(
                         {"reads": ["dynamodb.query RESEARCHER# COAUTHOR#"]})}

    def query(self, headers, body_bytes):
        ctype = headers.get("content-type", "").split(";")[0].strip().lower()
        if ctype != "application/json":
            raise ApiError(415, "UNSUPPORTED_MEDIA_TYPE", "send application/json")
        if len(body_bytes) > MAX_BODY:
            raise ApiError(413, "PAYLOAD_TOO_LARGE", "body over %d bytes" % MAX_BODY)
        try:
            body = json.loads(body_bytes.decode("utf-8"))
        except (ValueError, UnicodeDecodeError):
            raise ApiError(400, "INVALID_JSON", "body is not valid JSON")
        if not isinstance(body, dict) or not isinstance(body.get("question"), str):
            raise ApiError(400, "INVALID_REQUEST", "body must be an object with a string question")
        question = body["question"].strip()
        if not MIN_QUESTION <= len(question) <= MAX_QUESTION:
            raise ApiError(400, "INVALID_REQUEST", "question must be %d..%d characters" % (
                MIN_QUESTION, MAX_QUESTION))
        window = self.window_of({}, body.get("window"))
        qid = new_query_id()
        plan = classify(question)
        if plan is None:
            raise ApiError(422, "UNSUPPORTED_PLAN", "the question is outside the fixed question set",
                           details={"runtimeCode": "PLAN_REJECTED",
                                    "planErrorCode": "UNSUPPORTED_QUESTION", "queryId": qid,
                                    "supportedKinds": ["BROADEST_NETWORKS", "COAUTHORS_OF",
                                                       "PAIR_EVIDENCE", "COMMUNITY_MEMBERS",
                                                       "SIMILAR_RESEARCHERS"]})
        kind, ids = plan
        self.store.truncated = False
        answer, evidence, reads, items = getattr(self, "q_" + kind.lower())(ids, window)
        prov = provenance_of(items)
        self.remember(qid, {"kind": kind, "window": window, "operations": reads, "subjects": ids,
                            "model": MODEL_VERSION})
        answer["provenance"] = {"runId": self.store.run_id,
                                "policyVersion": ",".join(prov["mappingPolicyVersion"]) or "absent",
                                "modelVersion": MODEL_VERSION, "promptVersion": PROMPT_VERSION}
        return 200, {"queryId": qid, "mode": "synchronous", "dataMode": DATA_MODE, "kind": kind,
                     "window": window, "answer": answer, "evidence": evidence,
                     "provenance": prov, "backend": self.backend_info({"reads": reads})}

    # -- question kinds: each returns (answer, evidence, reads, items-used-for-provenance)
    @staticmethod
    def _abstain(reason, reads):
        return ({"abstained": True, "abstainReason": reason, "summary": "no answer: " + reason,
                 "researchers": []}, [], reads, [])

    @staticmethod
    def _in_window(items, window):
        return [i for i in items if i.get("window") == window]

    def q_broadest_networks(self, ids, window):
        reads = ["dynamodb.scan recordType=graph-researcher-summary-v1 (bounded)"]
        rows = [public(i) for i in self.store.scan_type("graph-researcher-summary-v1")]
        if not rows:
            return self._abstain("UNKNOWN_SUBJECT", reads)
        rows = self._in_window(rows, window)
        if not rows:
            return self._abstain("NO_WINDOW_DATA", reads)
        by_net = sorted(rows, key=lambda r: (-(r.get("distinctCoauthors") or 0),
                                              r.get("researcherId") or ""))[:TOP_N]
        by_team = sorted(rows, key=lambda r: (-(r.get("maxTeamSize") or 0),
                                               r.get("researcherId") or ""))[:TOP_N]
        res = [{"researcherId": r.get("researcherId"), "metric": "distinctCoauthors",
                "value": r.get("distinctCoauthors"), "evidenceIds": [r.get("contentHash")]}
               for r in by_net]
        res += [{"researcherId": r.get("researcherId"), "metric": "maxTeamSize",
                 "value": r.get("maxTeamSize"), "evidenceIds": [r.get("contentHash")]}
                for r in by_team]
        ans = {"abstained": False, "researchers": res, "truncated": self.store.truncated,
               "summary": "top %d researchers by distinct coauthors and by largest author team in "
                          "window %s (tiny real sample, %d researchers)" % (TOP_N, window, len(rows))}
        ev = [{"evidenceId": r.get("contentHash"), "evidenceType": "researcher-metrics",
               "researcherId": r.get("researcherId")} for r in by_net + by_team]
        return ans, ev, reads, by_net + by_team

    def q_coauthors_of(self, ids, window):
        rid = ids[0]
        reads = ["dynamodb.query RESEARCHER#%s" % rid]
        items = [public(i) for i in self.store.researcher_items(rid)]
        if not items:
            return self._abstain("UNKNOWN_SUBJECT", reads)
        co = [i for i in items if i.get("recordType") == "graph-coauthor-adjacency-v1"
              and i.get("window") == window]
        metrics = [i for i in items if i.get("recordType") == "graph-researcher-summary-v1"
                   and i.get("window") == window]
        if not metrics:
            return self._abstain("NO_WINDOW_DATA", reads)
        res = [{"researcherId": c.get("coauthorId"), "metric": "jointWorks",
                "value": len(c.get("supportingWorkIds") or []), "weight": c.get("weight"),
                "evidenceIds": [c.get("edgeId")]} for c in co]
        ans = {"abstained": False, "researchers": res,
               "summary": "%s has %d coauthor(s) in window %s" % (rid, len(co), window)}
        ev = [{"evidenceId": c.get("edgeId"), "evidenceType": "coauthor-edge"} for c in co]
        return ans, ev, reads, metrics + co

    def q_pair_evidence(self, ids, window):
        a, b = ids
        reads = ["dynamodb.query RESEARCHER#%s" % a, "dynamodb.query EDGE#<edgeId>"]
        mine = [public(i) for i in self.store.researcher_items(a)]
        if not mine:
            return self._abstain("UNKNOWN_SUBJECT", reads)
        in_w = self._in_window(mine, window)
        if not in_w:
            return self._abstain("NO_WINDOW_DATA", reads)
        co = [i for i in in_w if i.get("recordType") == "graph-coauthor-adjacency-v1"
              and i.get("coauthorId") == b]
        if not co:
            return self._abstain("NO_EDGE_BETWEEN_SUBJECTS", reads)
        eid = co[0]["edgeId"]
        edge = [public(i) for i in self.store.edge_items(eid)]
        summ = self._in_window([i for i in edge if i.get("recordType") == "graph-edge-summary-v1"],
                               window)
        ev = self._in_window([i for i in edge if i.get("recordType") == "graph-edge-evidence-v1"],
                             window)
        ans = {"abstained": False,
               "researchers": [{"researcherId": a}, {"researcherId": b}],
               "edge": summ[0] if summ else None,
               "summary": "%s and %s share edge %s: weight %s, %d evidence row(s) in window %s" % (
                   a, b, eid, co[0].get("weight"), len(ev), window)}
        evidence = [{"evidenceId": eid, "evidenceType": "coauthor-edge"}] + [
            {"evidenceId": eid, "evidenceType": "edge-evidence", "workId": e.get("workId"),
             "contentHash": e.get("contentHash")} for e in ev]
        return ans, evidence, reads, co + summ + ev

    def q_community_members(self, ids, window):
        cid = ids[0]
        reads = ["dynamodb.query COMMUNITY#%s" % cid,
                 "dynamodb.scan recordType=graph-researcher-summary-v1 (bounded)"]
        comm = [public(i) for i in self.store.query_pk("COMMUNITY#%s#%s" % (self.store.run_id, cid))]
        if not comm:
            return self._abstain("UNKNOWN_SUBJECT", reads)
        comm_w = self._in_window(comm, window)
        if not comm_w:
            return self._abstain("NO_WINDOW_DATA", reads)
        rows = [public(i) for i in self.store.scan_type("graph-researcher-summary-v1")]
        members = [r for r in self._in_window(rows, window) if r.get("communityId") == cid]
        members.sort(key=lambda r: r.get("researcherId") or "")
        res = [{"researcherId": m.get("researcherId"), "metric": "distinctCoauthors",
                "value": m.get("distinctCoauthors"), "evidenceIds": [m.get("contentHash")]}
               for m in members]
        ans = {"abstained": False, "researchers": res, "community": comm_w[0],
               "summary": "community %s has %d member(s) in window %s" % (cid, len(res), window)}
        ev = [{"evidenceId": m.get("contentHash"), "evidenceType": "researcher-metrics"}
              for m in members]
        return ans, ev, reads, comm_w + members

    def q_similar_researchers(self, ids, window):
        rid = ids[0]
        reads = ["s3vectors.get_vectors researcher/%s/%s/%s" % (self.store.run_id, rid, window),
                 "s3vectors.query_vectors %s topK=%d" % (C.INDEX_RESEARCHER, TOP_N + 1),
                 "dynamodb.query RESEARCHER# (per result)"]
        if not self.store.researcher_items(rid):
            return self._abstain("UNKNOWN_SUBJECT", reads)
        sims = self.semantic.similar(self.store, rid, window, TOP_N)
        if sims is None:
            return self._abstain("NO_WINDOW_DATA", reads)
        res, items = [], []
        for s in sims:
            metrics = []
            if s.get("researcherId"):
                metrics = [public(i) for i in self.store.researcher_items(s["researcherId"])
                           if i.get("recordType") == "graph-researcher-summary-v1"
                           and i.get("window") == window]
            items += metrics
            res.append({"researcherId": s.get("researcherId"), "metric": "vectorDistance",
                        "value": s.get("distance"), "embeddingModel": s.get("embeddingModel"),
                        "vectorKey": s.get("key"),
                        "evidenceIds": [m.get("contentHash") for m in metrics]})
        ans = {"abstained": False, "researchers": res,
               "summary": "nearest researchers by deterministic fixture vector (NOT semantic) "
                          "to %s in window %s" % (rid, window),
               "caveat": "deterministic-fixture-v1: distance carries no semantic meaning"}
        ev = [{"evidenceId": s["vectorKey"], "evidenceType": "vector"} for s in res]
        return ans, ev, reads, items


# ----------------------------------------------------------------------------- http
def make_handler(app):
    class Handler(BaseHTTPRequestHandler):
        server_version = "ohio-api"
        protocol_version = "HTTP/1.1"
        timeout = 15  # seconds: a client that stalls cannot pin a thread forever

        def _serve(self):
            self.close_connection = True  # one request per connection: no body can be mis-parsed
            length = 0
            if self.headers.get("Transfer-Encoding"):
                length = -1
            elif self.command == "POST":
                try:
                    length = int(self.headers.get("Content-Length", "0"))
                except ValueError:
                    length = -1
            body = b""
            if length > MAX_BODY or length < 0:
                self.close_connection = True  # the unread body must not be parsed as a request
                status, payload, extra = 413, {"error": "PAYLOAD_TOO_LARGE",
                                               "message": "body over %d bytes" % MAX_BODY,
                                               "retryable": False}, {}
            else:
                if length:
                    body = self.rfile.read(length)
                status, payload, extra = app.handle(self.command, self.path,
                                                    dict(self.headers.items()), body)
            data = json.dumps(payload, sort_keys=True).encode("utf-8")
            self.send_response(status)
            self.send_header("Content-Type", "application/json")
            self.send_header("Content-Length", str(len(data)))
            self.send_header("Cache-Control", "no-store")
            self.send_header("Connection", "close")
            for k, v in extra.items():
                self.send_header(k, v)
            self.end_headers()
            if self.command != "HEAD":
                self.wfile.write(data)
            route = re.sub(r"[0-9a-f]{32}", "<id>", urlsplit(self.path).path)
            sys.stderr.write("%s %s -> %d\n" % (self.command, route, status))

        do_GET = do_POST = do_PUT = do_DELETE = do_PATCH = do_HEAD = _serve

        def log_message(self, *args):  # the one-line route log in _serve replaces the default
            pass

    return Handler


def serve(app, port):
    """Bind 127.0.0.1 only (port 0 picks a free port; read httpd.server_address)."""
    return ThreadingHTTPServer(("127.0.0.1", port), make_handler(app))


def build_app(a, token):
    table, bucket = C.check_store_name(a.table), C.check_store_name(a.vector_bucket)
    session = C.aws_session_checked(need_names=(table, bucket))
    store = Store(session.client("dynamodb"), session.client("s3vectors"), table, bucket,
                  a.run_id, a.window)
    return App(store, token, BACKENDS["graph"][a.graph_backend](),
               BACKENDS["semantic"][a.semantic_backend]())


def main(argv=None):
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawTextHelpFormatter)
    ap.add_argument("--table", required=True)
    ap.add_argument("--vector-bucket", required=True)
    ap.add_argument("--run-id", required=True, help="graph run id, e.g. run-941471ea...")
    ap.add_argument("--window", default="1973-2022")
    ap.add_argument("--port", type=int, default=18090)
    ap.add_argument("--graph-backend", default="dynamodb", choices=sorted(BACKENDS["graph"]))
    ap.add_argument("--semantic-backend", default="s3vectors",
                    choices=sorted(BACKENDS["semantic"]))
    a = ap.parse_args(argv)
    token = os.environ.get("OHIO_API_TOKEN", "")
    if len(token) < MIN_TOKEN:
        raise SystemExit("set OHIO_API_TOKEN to at least %d characters (never printed or logged)" %
                         MIN_TOKEN)
    if not 1024 <= a.port <= 65535:
        raise SystemExit("--port must be 1024..65535")
    app = build_app(a, token)
    httpd = serve(app, a.port)
    sys.stderr.write("ohio-api listening on 127.0.0.1:%d (read-only, run %s)\n" % (a.port, a.run_id))
    try:
        httpd.serve_forever()
    except KeyboardInterrupt:
        pass
    return 0


if __name__ == "__main__":
    sys.exit(main())
