#!/usr/bin/env python3
"""p10_stub_server.py: LOCAL_FIXTURE loopback stub of the three P10-L1 service units.

Test helper for WO-P13-T1 (test-engineer). It emulates only the routes, fields and headers that
record 006 section 5 cites for the P10-L1 producer (commit 632801a496f85dbc75b46c9ab3a3a53ffc7627e4)
and that scripts/smoke-test.sh exercises. It is NOT the P10 service and proves nothing about it;
the real fixture run is separate (tests/scripts/fixtures/README.md).

It binds 127.0.0.1 only, on three ephemeral ports (query, evidence, graph), and writes them to
--ports-file as `query=N`, `evidence=N`, `graph=N`. It never opens an outbound connection.

Usage: python3 -I -B p10_stub_server.py --scenario NAME --token-file F --ports-file F --log F

Scenarios (one fault each; `ok` is the faithful emulation):
  ok                       every step behaves as the P10 contract describes
  never-terminal           the job stays RUNNING forever
  job-failed               the job ends FAILED with an error
  claim-no-evidence        answer.claims[0].evidenceIds is empty
  evidence-404             GET /v1/evidence/{id} returns 404 EVIDENCE_NOT_FOUND
  explain-bundle-mismatch  explain runtime.bundleId differs from answer.bundleId
  explain-trace-mismatch   explain originTraceId differs from the POST X-Trace-Id
  inbundle-capped          inBundleOfQueryIds lists 20 other queries (the producer cap)
  replay-different-body    the replay returns different bytes
  replay-status-200        the replay returns 200 instead of 202
  replay-no-header         the replay lacks Idempotency-Replayed: true
  p9-increments-on-replay  the P9 run counter increases on the replay
  metrics-absent           /metrics lacks the p10_p9_runs_total{unit="query-api"} line
  cursor-misuse-accepted   a cursor reused with another limit returns 200
  cursor-misuse-wrong-code a cursor reused with another limit returns 400 with another code
  graph-endless            every neighbors page carries a nextCursor
  noauth-no-www            401 responses lack WWW-Authenticate
"""

import base64
import hashlib
import json
import os
import secrets
import signal
import sys
import threading
import urllib.parse
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer

sys.dont_write_bytecode = True

SCENARIOS = (
    "ok",
    "never-terminal",
    "job-failed",
    "claim-no-evidence",
    "evidence-404",
    "explain-bundle-mismatch",
    "explain-trace-mismatch",
    "inbundle-capped",
    "replay-different-body",
    "replay-status-200",
    "replay-no-header",
    "p9-increments-on-replay",
    "metrics-absent",
    "cursor-misuse-accepted",
    "cursor-misuse-wrong-code",
    "graph-endless",
    "noauth-no-www",
)
FIXTURE = {"dataMode": "SYNTHETIC_FIXTURE", "fixture": "p9-l1-runtime-fixture-v1"}
READY = {
    "query": {"unit": "query-api", "checks": [{"name": "runtime", "status": "UP", "adapter": "P9_SYNTHETIC_FIXTURE"}, {"name": "recordStore", "status": "UP", "adapter": "LOCAL_DIRECTORY_PROVISIONAL"}]},
    "evidence": {"unit": "evidence-api", "checks": [{"name": "recordStore", "status": "UP", "adapter": "LOCAL_DIRECTORY_PROVISIONAL"}]},
    "graph": {"unit": "graph-api", "checks": [{"name": "graphSource", "status": "UP", "adapter": "FIXTURE_GRAPH_PROVISIONAL"}]},
}
ALPHABET = "0123456789ABCDEFGHJKMNPQRSTVWXYZ"
NEIGHBORS = ["scr1:%032x" % n for n in (2, 3, 4)]


def ulid():
    return "".join(secrets.choice(ALPHABET) for _ in range(26))


def compact(obj):
    return json.dumps(obj, separators=(",", ":")).encode("utf-8")


class State:
    def __init__(self, scenario, token, log_path):
        self.scenario = scenario
        self.token = token
        self.log_path = log_path
        self.lock = threading.Lock()
        self.p9_runs = 0
        self.idem = {}
        self.jobs = {}
        self.queries = {}

    def log(self, unit, method, path, auth):
        with self.lock, open(self.log_path, "a", encoding="utf-8") as f:
            f.write("%s %s %s auth=%s\n" % (unit, method, path.split("?")[0], "present" if auth else "absent"))


def make_handler(unit, st):
    class H(BaseHTTPRequestHandler):
        protocol_version = "HTTP/1.1"
        server_version = "p10-stub"
        sys_version = ""

        def log_message(self, *args):
            pass

        def send(self, status, body, ctype="application/json; charset=utf-8", extra=()):
            self.send_response(status)
            self.send_header("Content-Type", ctype)
            self.send_header("Content-Length", str(len(body)))
            self.send_header("X-Trace-Id", secrets.token_hex(16))
            self.send_header("Cache-Control", "no-store")
            for k, v in extra:
                self.send_header(k, v)
            self.end_headers()
            self.wfile.write(body)

        def error(self, status, code, extra=()):
            body = dict({"error": code, "message": "stub error", "traceId": secrets.token_hex(16), "requestId": "req-" + ulid(), "retryable": False, "details": {}}, **FIXTURE)
            self.send(status, compact(body), extra=extra)

        def authed(self):
            got = self.headers.get("Authorization")
            st.log(unit, self.command, self.path, got is not None)
            if got == "Bearer " + st.token:
                return True
            extra = () if st.scenario == "noauth-no-www" else (("WWW-Authenticate", 'Bearer realm="scholarchain-local"'),)
            self.error(401, "UNAUTHENTICATED", extra)
            return False

        def do_GET(self):
            path, _, qs = self.path.partition("?")
            if path == "/healthz":
                st.log(unit, "GET", path, False)
                return self.send(200, compact(dict({"status": "UP", "unit": READY[unit]["unit"], "schemaVersion": "p10-health-v1"}, **FIXTURE)))
            if path == "/readyz":
                st.log(unit, "GET", path, False)
                body = dict({"schemaVersion": "p10-ready-v1", "unit": READY[unit]["unit"], "status": "READY", "mode": "FIXTURE", "realIntegrationReady": False, "checks": READY[unit]["checks"], "limits": []}, **FIXTURE)
                return self.send(200, compact(body))
            if path == "/metrics" and unit == "query":
                st.log(unit, "GET", path, False)
                lines = ['p10_service_info{unit="query-api",dataMode="SYNTHETIC_FIXTURE",fixture="p9-l1-runtime-fixture-v1"} 1']
                if st.scenario != "metrics-absent":
                    lines.append('p10_p9_runs_total{unit="query-api"} %d' % st.p9_runs)
                return self.send(200, ("\n".join(lines) + "\n").encode(), "text/plain; version=0.0.4")
            if not self.authed():
                return None
            parts = path.strip("/").split("/")
            if unit == "query" and len(parts) >= 3 and parts[:2] == ["v1", "jobs"]:
                return self.job(parts)
            if unit == "evidence" and len(parts) == 3 and parts[:2] == ["v1", "evidence"]:
                return self.evidence(parts[2])
            if unit == "evidence" and len(parts) == 3 and parts[:2] == ["v1", "explain"]:
                return self.explain(parts[2])
            if unit == "graph" and len(parts) >= 4 and parts[:3] == ["v1", "graph", "nodes"]:
                return self.graph(urllib.parse.unquote(parts[3]), parts[4:], urllib.parse.parse_qs(qs))
            return self.error(404, "NOT_FOUND")

        def do_POST(self):
            path = self.path.partition("?")[0]
            n = int(self.headers.get("Content-Length") or 0)
            body = self.rfile.read(n)
            if not self.authed():
                return None
            if unit != "query" or path != "/v1/query":
                return self.error(404, "NOT_FOUND")
            key = self.headers.get("Idempotency-Key")
            trace = self.headers.get("X-Trace-Id") or secrets.token_hex(16)
            with st.lock:
                if key in st.idem:
                    stored_req, stored = st.idem[key]
                    if stored_req != body:
                        return self.error(409, "IDEMPOTENCY_KEY_REUSED")
                    if st.scenario == "p9-increments-on-replay":
                        st.p9_runs += 1
                    out = stored + b" " if st.scenario == "replay-different-body" else stored
                    status = 200 if st.scenario == "replay-status-200" else 202
                    extra = [("Location", json.loads(stored)["statusUrl"])]
                    if st.scenario != "replay-no-header":
                        extra.append(("Idempotency-Replayed", "true"))
                    return self.send(status, out, extra=extra)
                qid, jid = "qry-" + ulid(), "job-" + ulid()
                ev = ["ev1:" + secrets.token_hex(16) for _ in range(2)]
                st.queries[qid] = {"jobId": jid, "trace": trace, "evidence": ev, "bundle": "evb1:" + secrets.token_hex(16), "hash": hashlib.sha256(body).hexdigest()}
                st.jobs[jid] = {"queryId": qid, "polls": 0}
                st.p9_runs += 1
                accepted = compact(dict({"schemaVersion": "p10-job-accepted-v1", "queryId": qid, "mode": "asynchronous", "jobId": jid, "status": "QUEUED", "statusUrl": "/v1/jobs/" + jid}, **FIXTURE))
                if key is not None:
                    st.idem[key] = (body, accepted)
            return self.send(202, accepted, extra=[("Location", "/v1/jobs/" + jid)])

        def job(self, parts):
            jid = parts[2]
            j = st.jobs.get(jid)
            if j is None:
                return self.error(404, "JOB_NOT_FOUND")
            qid = j["queryId"]
            if len(parts) == 4 and parts[3] == "result":
                q = st.queries[qid]
                ids = [] if st.scenario == "claim-no-evidence" else q["evidence"]
                answer = {"schemaVersion": "answer-response-v1", "queryId": qid, "bundleId": q["bundle"], "answerHash": q["hash"], "claims": [{"schemaVersion": "answer-claim-v1", "claimId": "c-ranking", "text": "stub claim", "evidenceIds": ids}]}
                return self.send(200, compact(dict({"schemaVersion": "p10-query-response-v1", "queryId": qid, "mode": "asynchronous", "jobId": jid, "answer": answer}, **FIXTURE)))
            if len(parts) != 3:
                return self.error(404, "NOT_FOUND")
            with st.lock:
                j["polls"] += 1
                polls = j["polls"]
            state, err, result = "RUNNING", None, None
            if st.scenario == "job-failed" and polls >= 2:
                state, err = "FAILED", {"error": "DEPENDENCY_FAILURE", "message": "stub failure"}
            elif st.scenario not in ("never-terminal", "job-failed") and polls >= 2:
                state, result = "SUCCEEDED", "/v1/jobs/%s/result" % jid
            body = dict({"schemaVersion": "p10-job-status-v1", "jobId": jid, "queryId": qid, "state": state, "stage": "DONE" if state == "SUCCEEDED" else "RUNTIME", "resultUrl": result, "error": err}, **FIXTURE)
            return self.send(200, compact(body))

        def evidence(self, eid):
            owner = [q for q, v in st.queries.items() if eid in v["evidence"]]
            if st.scenario == "evidence-404" or not owner:
                return self.error(404, "EVIDENCE_NOT_FOUND")
            listed = sorted("qry-" + ulid() for _ in range(20)) if st.scenario == "inbundle-capped" else owner
            body = dict({"schemaVersion": "p10-evidence-v1", "evidenceId": eid, "evidenceType": "METRIC", "provenance": {"schemaVersion": "provenance-v1", "runId": "run-" + "0" * 28 + "a901"}, "inBundleOfQueryIds": listed}, **FIXTURE)
            return self.send(200, compact(body))

        def explain(self, qid):
            q = st.queries.get(qid)
            if q is None:
                return self.error(404, "QUERY_NOT_FOUND")
            trace = secrets.token_hex(16) if st.scenario == "explain-trace-mismatch" else q["trace"]
            bundle = "evb1:" + secrets.token_hex(16) if st.scenario == "explain-bundle-mismatch" else q["bundle"]
            runtime = {"bundleId": bundle, "answerHash": q["hash"], "deterministicEvidence": [{"label": "EV-%d" % i, "evidenceId": e} for i, e in enumerate(q["evidence"])], "semanticEvidence": []}
            body = dict({"schemaVersion": "p10-explain-v1", "queryId": qid, "originTraceId": trace, "mode": "asynchronous", "runtime": runtime}, **FIXTURE)
            return self.send(200, compact(body))

        def graph(self, node, rest, qs):
            if not rest:
                return self.send(200, compact(dict({"schemaVersion": "p10-graph-node-v1", "nodeId": node, "nodeType": "RESEARCHER"}, **FIXTURE)))
            if rest != ["neighbors"]:
                return self.error(404, "NOT_FOUND")
            limit = int((qs.get("limit") or ["50"])[0])
            edge = sorted((qs.get("edgeTypes") or ["COAUTHORED_WITH"])[0].split(","))
            direction = (qs.get("direction") or ["both"])[0]
            depth = int((qs.get("depth") or ["1"])[0])
            fp = hashlib.sha256(json.dumps([node, direction, depth, edge, limit]).encode()).hexdigest()[:32]
            start = 0
            cur = (qs.get("cursor") or [None])[0]
            if cur is not None:
                try:
                    c = json.loads(base64.urlsafe_b64decode(cur + "=" * (-len(cur) % 4)))
                except ValueError:
                    return self.error(400, "INVALID_CURSOR")
                if c.get("fp") != fp:
                    if st.scenario == "cursor-misuse-wrong-code":
                        return self.error(400, "INVALID_REQUEST")
                    if st.scenario != "cursor-misuse-accepted":
                        return self.error(400, "INVALID_CURSOR")
                start = int(c.get("after", 0))
            items = [{"neighborId": n, "nodeType": "RESEARCHER", "edgeType": "COAUTHORED_WITH", "hop": 1} for n in NEIGHBORS[start : start + limit]]
            end = start + limit
            nxt = None
            if end < len(NEIGHBORS) or st.scenario == "graph-endless":
                nxt = base64.urlsafe_b64encode(json.dumps({"fp": fp, "after": min(end, len(NEIGHBORS))}).encode()).decode().rstrip("=")
            body = dict({"schemaVersion": "p10-graph-neighbors-v1", "nodeId": node, "direction": direction, "depth": depth, "limit": limit, "edgeTypes": edge, "items": items, "nextCursor": nxt}, **FIXTURE)
            return self.send(200, compact(body))

    return H


def main(argv):
    args = dict(zip(argv[0::2], argv[1::2]))
    scenario = args.get("--scenario")
    if scenario not in SCENARIOS or not all(k in args for k in ("--token-file", "--ports-file", "--log")):
        sys.stderr.write(__doc__)
        return 2
    with open(args["--token-file"], encoding="ascii") as f:
        token = f.read().strip()
    st = State(scenario, token, args["--log"])
    servers = {}
    for unit in ("query", "evidence", "graph"):
        srv = ThreadingHTTPServer(("127.0.0.1", 0), make_handler(unit, st))
        srv.daemon_threads = True
        servers[unit] = srv
        threading.Thread(target=srv.serve_forever, daemon=True).start()
    tmp = args["--ports-file"] + ".tmp"
    with open(tmp, "w", encoding="ascii") as f:
        for unit, srv in servers.items():
            f.write("%s=%d\n" % (unit, srv.server_address[1]))
    os.replace(tmp, args["--ports-file"])
    done = threading.Event()
    signal.signal(signal.SIGTERM, lambda *_: done.set())
    signal.signal(signal.SIGINT, lambda *_: done.set())
    done.wait(600)
    for srv in servers.values():
        srv.shutdown()
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
