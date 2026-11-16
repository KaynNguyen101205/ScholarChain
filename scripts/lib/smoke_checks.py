#!/usr/bin/env python3
"""smoke_checks.py: PURE decisions for scripts/smoke-test.sh.

Every route, field name and selector below comes from the P10-L1 producer at commit
632801a496f85dbc75b46c9ab3a3a53ffc7627e4 (local only, unmerged); the citations are in the
infra-engineer report for WO-P13-I1. This file reads saved status, header and body files and
prints facts and a verdict. It never opens a connection.

Subcommands:
  smoke-data   --file F --label L
  request-body --file F                      (prints the exact request body bytes, no newline)
  auth-header  --file F --label L            (checks mode and shape; never prints the header)
  urls         --label L --query-url U --evidence-url U --graph-url U [--metrics-url U]
               (LOCAL_FIXTURE: loopback http only; REAL_INTEGRATED: https to a DNS name only,
               never loopback, localhost or an IP literal, the metrics URL included)
  health       --status F --body F
  ready        --status F --body F --unit query|evidence|graph --smoke-data F
  accepted     --status F --headers F --body F
  job          --status F --body F --job-id J --query-id Q
  result       --status F --body F --query-id Q --smoke-data F
  linkage      --evidence-status F --evidence-body F --explain-status F --explain-body F
               --result-body F --query-id Q --evidence-id E --trace-id T --smoke-data F
  replay       --first-status F --first-body F --replay-status F --replay-headers F --replay-body F
  metric       --file F                      (p10_p9_runs_total{unit="query-api"})
  p9-count     --before N --after N
  graph-node   --status F --body F --node-id N
  graph-page   --status F --body F --smoke-data F --require-cursor true|false
  graph-query  --smoke-data F --limit page|misuse [--cursor C]   (prints GRAPH_QUERY)
  error        --status F --headers F --body F --expect-status N --expect-code C [--expect-header H]

smoke-data schema (scholarchain-smoke-data-v1), all keys allowlisted:
  schemaVersion  "scholarchain-smoke-data-v1"
  label          LOCAL_FIXTURE | REAL_INTEGRATED (must equal --label)
  release        release or fixture identifier, [A-Za-z0-9._:-]{1,128}
  query.request  the POST /v1/query body: keys question (required), constraints, analysis,
                 retrieval, output, execution; execution.mode, when present, must be
                 ASYNCHRONOUS (it is added when absent)
  query.idempotencyKeyPrefix  [A-Za-z0-9._:-]{1,64}
  evidence.claimIndex, evidence.evidenceIndex   integers 0..99 (020 step 6 used 0 and 0)
  evidence.explainList        deterministicEvidence | semanticEvidence (020 step 7b used the first)
  readiness.<query|evidence|graph>.fields   object of expected top-level /readyz scalars, keys
                 from status, mode, realIntegrationReady, unit, schemaVersion, dataMode, fixture
  readiness.<unit>.checks     optional list of {name, status, adapter} that must appear in checks
  graph.nodeId   scr1:<32 hex> or scw1:<32 hex>
  graph.edgeTypes  1..5 of COAUTHORED_WITH, AUTHORED, HAS_TOPIC, AFFILIATED_WITH, PUBLISHED_IN
  graph.pageLimit  1..200; graph.misuseLimit 1..200 and different from pageLimit
  graph.direction  in | out | both (optional); graph.depth 1..3 (optional)
  graph.maxPages   1..50

Exit codes: 0 pass (or CONTINUE for a non-terminal job), 1 assertion failed, 2 usage or
unreadable input, 3 pending (observation unavailable), 4 refused input.
"""

import json
import os
import re
import stat
import sys

sys.dont_write_bytecode = True
import importlib.util as _ilu

_here = os.path.dirname(os.path.realpath(__file__))
L = sys.modules.get("sc__sclib")
if L is None:
    _spec = _ilu.spec_from_file_location("sc__sclib", os.path.join(_here, "_sclib.py"))
    L = _ilu.module_from_spec(_spec)
    sys.modules["sc__sclib"] = L
    _spec.loader.exec_module(L)

SCHEMA = "scholarchain-smoke-data-v1"
QUERY_ID = re.compile(r"^qry-[0-9A-Z]{26}$")  # Ids.scala L62 (632801a)
JOB_ID = re.compile(r"^job-[0-9A-Z]{26}$")  # Ids.scala L63
EVIDENCE_ID = re.compile(r"^ev1:[0-9a-f]{32}$")  # core Ids.scala L200
NODE_ID = re.compile(r"^(scr1|scw1):[0-9a-f]{32}$")  # GraphExploration.scala L74-75
CURSOR = re.compile(r"^[A-Za-z0-9_-]{1,2048}$")  # GraphApi.scala L54
TRACE_ID = re.compile(r"^[0-9a-f]{32}$")  # Ids.scala L71
EDGE_TYPES = ("COAUTHORED_WITH", "AUTHORED", "HAS_TOPIC", "AFFILIATED_WITH", "PUBLISHED_IN")  # GraphExploration.scala L71-72
REQUEST_KEYS = ("question", "constraints", "analysis", "retrieval", "output", "execution")
READY_FIELDS = ("status", "mode", "realIntegrationReady", "unit", "schemaVersion", "dataMode", "fixture")
UNITS = ("query", "evidence", "graph")
P9_METRIC_PREFIX = 'p10_p9_runs_total{unit="query-api"} '  # LifecycleScript.scala L121
INBUNDLE_CAP = 20  # Views.scala L177 MaxListedQueries
LOOPBACK = re.compile(r"^http://(127\.0\.0\.1|localhost|\[::1\]):[0-9]{1,5}$")
REAL_URL = re.compile(r"^https://([a-z0-9]([a-z0-9-]{0,61}[a-z0-9])?(\.[a-z0-9]([a-z0-9-]{0,61}[a-z0-9])?)+)(:[0-9]{1,5})?(/[A-Za-z0-9._~-]+)*$")
# A deployed host is a DNS name whose last label is a real top-level-domain shape. This refuses
# IP literals in any notation (127.0.0.1, 0x7f.0.0.1, 2130706433), localhost and *.localhost.
REAL_TLD = re.compile(r"^([a-z]{2,63}|xn--[a-z0-9-]{1,59})$")
LOOPBACK_METRICS = re.compile(r"^http://(127\.0\.0\.1|localhost|\[::1\]):[0-9]{1,5}(/[A-Za-z0-9._~-]+)*/metrics$")
AUTH_LINE = re.compile(r"^Authorization: Bearer [A-Za-z0-9._~+/=-]{16,512}\r?\n?$")  # Auth.scala L32-L37
AUTH_LINE_REAL = re.compile(r"^Authorization: [\x21-\x7e][\x20-\x7e]{0,4095}\r?\n?$")


# ---------------------------------------------------------------- reading saved exchanges


def status_of(path):
    raw = L.read_bytes(path, 64, "status file").decode("ascii", "replace").strip()
    if not re.match(r"^[0-9]{3}$", raw):
        L.fail(L.EX_GATE, "NO_HTTP_STATUS", "%s holds no HTTP status (connection failed?)" % path)
    return int(raw)


def headers_of(path):
    text = L.read_bytes(path, 256 * 1024, "headers file").decode("iso-8859-1")
    blocks = [b for b in re.split(r"\r?\n\r?\n", text) if b.strip()]
    if not blocks:
        L.fail(L.EX_GATE, "NO_HEADERS", path)
    out = {}
    for line in blocks[-1].splitlines()[1:]:
        if ":" in line:
            k, v = line.split(":", 1)
            out.setdefault(k.strip().lower(), []).append(v.strip())
    return out


def json_of(path, what):
    return L.parse_json_bytes(L.read_bytes(path, 32 * 1024 * 1024, what), what)


def need(cond, reason, detail):
    if not cond:
        L.fail(L.EX_GATE, reason, detail)


def at(obj, *keys):
    cur = obj
    for k in keys:
        if isinstance(k, int):
            if not isinstance(cur, list) or k >= len(cur):
                return None
            cur = cur[k]
        else:
            if not isinstance(cur, dict) or k not in cur:
                return None
            cur = cur[k]
    return cur


# ---------------------------------------------------------------- smoke data


def smoke_data(path, label=None):
    d = L.load_json(path, "smoke data", 256 * 1024)
    L.expect_keys(d, "smoke data", ("schemaVersion", "label", "release", "query", "evidence", "readiness", "graph"))
    if d["schemaVersion"] != SCHEMA:
        L.fail(L.EX_REFUSED, "WRONG_SCHEMA", "schemaVersion must be %s" % SCHEMA)
    if d["label"] not in ("LOCAL_FIXTURE", "REAL_INTEGRATED"):
        L.fail(L.EX_REFUSED, "BAD_VALUE", "label must be LOCAL_FIXTURE or REAL_INTEGRATED")
    if label is not None and d["label"] != label:
        L.fail(L.EX_REFUSED, "LABEL_MISMATCH", "smoke data is %s but the run is %s" % (d["label"], label))
    L.expect_str(d["release"], "release", L.SAFE_TOKEN, 128)
    q = L.expect_keys(d["query"], "query", ("request", "idempotencyKeyPrefix"))
    req = L.expect_keys(q["request"], "query.request", ("question",), REQUEST_KEYS[1:])
    L.expect_str(req["question"], "query.request.question", None, 2000)
    ex = req.get("execution")
    if ex is not None:
        L.expect_keys(ex, "query.request.execution", ("mode",))
        if ex["mode"] != "ASYNCHRONOUS":
            L.fail(L.EX_REFUSED, "BAD_VALUE", "the smoke query must be ASYNCHRONOUS")
    L.expect_str(q["idempotencyKeyPrefix"], "query.idempotencyKeyPrefix", re.compile(r"^[A-Za-z0-9._:-]{1,64}$"), 64)
    ev = L.expect_keys(d["evidence"], "evidence", ("claimIndex", "evidenceIndex", "explainList"))
    L.expect_int(ev["claimIndex"], "evidence.claimIndex", 0, 99)
    L.expect_int(ev["evidenceIndex"], "evidence.evidenceIndex", 0, 99)
    if ev["explainList"] not in ("deterministicEvidence", "semanticEvidence"):
        L.fail(L.EX_REFUSED, "BAD_VALUE", "evidence.explainList must be deterministicEvidence or semanticEvidence")
    rd = L.expect_keys(d["readiness"], "readiness", UNITS)
    for u in UNITS:
        r = L.expect_keys(rd[u], "readiness." + u, ("fields",), ("checks",))
        L.expect_keys(r["fields"], "readiness.%s.fields" % u, (), READY_FIELDS)
        for k, v in r["fields"].items():
            if not isinstance(v, (str, bool)):
                L.fail(L.EX_REFUSED, "WRONG_TYPE", "readiness.%s.fields.%s must be a string or boolean" % (u, k))
        for i, c in enumerate(L.expect_list(r.get("checks", []), "readiness.%s.checks" % u, 0, 10)):
            L.expect_keys(c, "readiness.%s.checks[%d]" % (u, i), ("name", "status", "adapter"))
            for k in ("name", "status", "adapter"):
                L.expect_str(c[k], "readiness.%s.checks[%d].%s" % (u, i, k), L.SAFE_TOKEN, 128)
    g = L.expect_keys(d["graph"], "graph", ("nodeId", "edgeTypes", "pageLimit", "misuseLimit", "maxPages"), ("direction", "depth"))
    L.expect_str(g["nodeId"], "graph.nodeId", NODE_ID, 37)
    et = L.expect_list(g["edgeTypes"], "graph.edgeTypes", 1, 5)
    if any(t not in EDGE_TYPES for t in et) or len(set(et)) != len(et):
        L.fail(L.EX_REFUSED, "BAD_VALUE", "graph.edgeTypes must be distinct values from %s" % ", ".join(EDGE_TYPES))
    L.expect_int(g["pageLimit"], "graph.pageLimit", 1, 200)
    L.expect_int(g["misuseLimit"], "graph.misuseLimit", 1, 200)
    if g["misuseLimit"] == g["pageLimit"]:
        L.fail(L.EX_REFUSED, "BAD_VALUE", "graph.misuseLimit must differ from graph.pageLimit")
    L.expect_int(g["maxPages"], "graph.maxPages", 1, 50)
    if "direction" in g and g["direction"] not in ("in", "out", "both"):
        L.fail(L.EX_REFUSED, "BAD_VALUE", "graph.direction must be in, out or both")
    if "depth" in g:
        L.expect_int(g["depth"], "graph.depth", 1, 3)
    return d


def request_body(d):
    req = dict(d["query"]["request"])
    req["execution"] = {"mode": "ASYNCHRONOUS"}
    return json.dumps(req, separators=(",", ":"), ensure_ascii=False).encode("utf-8")


def graph_query(g, limit, cursor=None):
    """The neighbors query string. Every parameter that enters the cursor fingerprint
    (GraphApi.scala L203: nodeId, direction, depth, edgeTypes, limit) is repeated on each page."""
    parts = []
    if "direction" in g:
        parts.append("direction=" + g["direction"])
    if "depth" in g:
        parts.append("depth=%d" % g["depth"])
    parts.append("limit=%d" % limit)
    parts.append("edgeTypes=" + ",".join(sorted(g["edgeTypes"])))
    if cursor is not None:
        parts.append("cursor=" + cursor)
    return "&".join(parts)


# ---------------------------------------------------------------- subcommands


def cmd_auth_header(a):
    path = a.need("file")
    label = a.need("label")
    try:
        st = os.lstat(path)
    except OSError:
        L.fail(L.EX_USAGE, "INPUT_UNREADABLE", "the auth header file does not exist")
    if stat.S_ISLNK(st.st_mode) or not stat.S_ISREG(st.st_mode):
        L.fail(L.EX_REFUSED, "AUTH_FILE_NOT_REGULAR", "the auth header file must be a regular file, not a link")
    if st.st_mode & 0o077:
        L.fail(L.EX_REFUSED, "AUTH_FILE_TOO_OPEN", "the auth header file must be mode 600 or stricter")
    if st.st_uid != os.getuid():
        L.fail(L.EX_REFUSED, "AUTH_FILE_OWNER", "the auth header file must belong to the current user")
    data = L.read_bytes(path, 4200, "auth header file")
    try:
        text = data.decode("ascii")
    except UnicodeDecodeError:
        L.fail(L.EX_REFUSED, "AUTH_FILE_SHAPE", "the auth header file is not ASCII")
    pattern = AUTH_LINE if label == "LOCAL_FIXTURE" else AUTH_LINE_REAL
    if text.count("\n") > 1 or not pattern.match(text):
        L.fail(L.EX_REFUSED, "AUTH_FILE_SHAPE", "the file must hold exactly one Authorization header line")
    scheme = "AD-1 local bearer (fixture loopback only)" if label == "LOCAL_FIXTURE" else "deployed scheme UNSPECIFIED (D-AUTH, Phase 12)"
    L.emit("AUTH_FILE_OK", [("AUTH_SCHEME", scheme)])


def _real_url(u):
    """REAL_INTEGRATED rule: https to a DNS name only; never loopback, localhost or an IP literal."""
    m = REAL_URL.match(u)
    if not m:
        return False
    tld = m.group(1).rsplit(".", 1)[-1]
    return REAL_TLD.match(tld) is not None and tld != "localhost"


def cmd_urls(a):
    """URL rules (O-3, WO-P13-I1R1).

    LOCAL_FIXTURE: query, evidence, graph and metrics URLs are http on 127.0.0.1, localhost or
    [::1] with a port; the metrics URL ends in /metrics.
    REAL_INTEGRATED: every URL, the metrics URL included, is https to a DNS name whose last label
    is a top-level-domain shape. Loopback, localhost, *.localhost and IP literals are refused
    (URL_NOT_ALLOWED), so a loopback or port-forwarded /metrics can never count as deployed
    verification; without an allowed --metrics-url the p9-count step stays PENDING. The rule is
    lexical: DNS resolution is not checked here, and a passed metrics check covers only the URL
    given, not other replicas.
    """
    label = a.need("label")
    if label not in ("LOCAL_FIXTURE", "REAL_INTEGRATED"):
        L.fail(L.EX_USAGE, "BAD_ARGUMENT", "--label must be LOCAL_FIXTURE or REAL_INTEGRATED")
    facts = []
    names = [("query-url", "QUERY_URL"), ("evidence-url", "EVIDENCE_URL"), ("graph-url", "GRAPH_URL")]
    if a.get("metrics-url") is not None:
        names.append(("metrics-url", "METRICS_URL"))
    for arg, key in names:
        u = a.need(arg).rstrip("/")
        if label == "LOCAL_FIXTURE":
            ok = (LOOPBACK_METRICS if arg == "metrics-url" else LOOPBACK).match(u) is not None
        else:
            ok = _real_url(u) and (arg != "metrics-url" or u.endswith("/metrics"))
        if not ok:
            L.fail(
                L.EX_REFUSED,
                "URL_NOT_ALLOWED",
                "--%s is not allowed for %s (LOCAL_FIXTURE: loopback http only; REAL_INTEGRATED: https to a DNS name, never loopback or an IP literal)" % (arg, label),
            )
        facts.append((key, u))
    facts.append(("METRICS_SCOPE", "LOCAL_FIXTURE_LOOPBACK" if label == "LOCAL_FIXTURE" else ("SUPPLIED_URL_ONLY" if a.get("metrics-url") is not None else "UNSPECIFIED")))
    L.emit("URLS_OK", facts)


def cmd_health(a):
    s = status_of(a.need("status"))
    b = json_of(a.need("body"), "healthz body")
    need(s == 200, "HEALTH_STATUS", "/healthz returned %d" % s)
    need(at(b, "status") == "UP", "HEALTH_BODY", "/healthz status is not UP")  # Routes.scala L59
    L.emit("PASS", [("HTTP", s)])


def cmd_ready(a):
    unit = a.need("unit")
    if unit not in UNITS:
        L.fail(L.EX_USAGE, "BAD_ARGUMENT", "--unit must be query, evidence or graph")
    exp = smoke_data(a.need("smoke-data"))["readiness"][unit]
    s = status_of(a.need("status"))
    b = json_of(a.need("body"), "readyz body")
    need(s == 200, "READY_STATUS", "/readyz returned %d" % s)  # Routes.scala L73
    for k, v in exp["fields"].items():
        need(at(b, k) == v, "READY_FIELD", "/readyz field %s is %r, expected %r" % (k, at(b, k), v))
    checks = at(b, "checks") or []
    for c in exp.get("checks", []):
        need(any(isinstance(x, dict) and x.get("name") == c["name"] and x.get("status") == c["status"] and x.get("adapter") == c["adapter"] for x in checks), "READY_CHECK", "/readyz lacks check %s %s %s" % (c["name"], c["status"], c["adapter"]))
    L.emit("PASS", [("HTTP", s)])


def cmd_accepted(a):
    s = status_of(a.need("status"))
    h = headers_of(a.need("headers"))
    b = json_of(a.need("body"), "accepted body")
    need(s == 202, "ACCEPTED_STATUS", "POST /v1/query returned %d, expected 202" % s)  # QueryService.scala L301
    q, j = at(b, "queryId"), at(b, "jobId")  # QueryService.scala L292, L294
    need(isinstance(q, str) and QUERY_ID.match(q), "ACCEPTED_QUERY_ID", "queryId missing or malformed")
    need(isinstance(j, str) and JOB_ID.match(j), "ACCEPTED_JOB_ID", "jobId missing or malformed")
    need(at(b, "status") == "QUEUED", "ACCEPTED_STATE", "status is not QUEUED")  # L295
    need(at(b, "statusUrl") == "/v1/jobs/" + j, "ACCEPTED_STATUS_URL", "statusUrl is not /v1/jobs/<jobId>")  # L289, L296
    need(h.get("location") == ["/v1/jobs/" + j], "ACCEPTED_LOCATION", "Location does not equal statusUrl")  # L301
    L.emit("PASS", [("QUERY_ID", q), ("JOB_ID", j)])


def cmd_job(a):
    s = status_of(a.need("status"))
    b = json_of(a.need("body"), "job body")
    need(s == 200, "JOB_STATUS", "GET /v1/jobs/{jobId} returned %d" % s)
    need(at(b, "jobId") == a.need("job-id") and at(b, "queryId") == a.need("query-id"), "JOB_IDS", "job body IDs differ from the accepted IDs")
    state = at(b, "state")  # JobStore.scala L40; states L9
    if state in ("QUEUED", "RUNNING"):
        L.emit("CONTINUE", [("STATE", state)])
        return L.EX_OK
    if state == "SUCCEEDED":
        need(at(b, "resultUrl") == "/v1/jobs/%s/result" % a.need("job-id"), "JOB_RESULT_URL", "resultUrl is not /v1/jobs/<jobId>/result")  # L48-49
        need(at(b, "error") is None, "JOB_ERROR", "a SUCCEEDED job carries an error")
        L.emit("SUCCEEDED", [("STATE", state), ("STAGE", at(b, "stage"))])
        return L.EX_OK
    code = at(b, "error", "error")
    L.emit("FAIL", [("STATE", state if isinstance(state, str) else "UNKNOWN"), ("JOB_ERROR", code if isinstance(code, str) else "none")])
    return L.EX_GATE


def cmd_result(a):
    sd = smoke_data(a.need("smoke-data"))
    s = status_of(a.need("status"))
    b = json_of(a.need("body"), "result body")
    q = a.need("query-id")
    need(s == 200, "RESULT_STATUS", "GET /v1/jobs/{jobId}/result returned %d" % s)  # QueryApi.scala L75-81
    need(at(b, "queryId") == q and at(b, "answer", "queryId") == q, "RESULT_QUERY_ID", "result queryId differs from the accepted queryId")
    need(at(b, "mode") == "asynchronous", "RESULT_MODE", "result mode is not asynchronous")
    ci, ei = sd["evidence"]["claimIndex"], sd["evidence"]["evidenceIndex"]
    claim = at(b, "answer", "claims", ci)
    need(isinstance(claim, dict), "NO_CLAIM", "answer.claims[%d] is absent: the answer has no claim to check" % ci)
    ev = at(claim, "evidenceIds", ei)
    need(isinstance(ev, str) and EVIDENCE_ID.match(ev), "CLAIM_WITHOUT_EVIDENCE", "answer.claims[%d].evidenceIds[%d] is absent or malformed" % (ci, ei))
    bundle, ahash = at(b, "answer", "bundleId"), at(b, "answer", "answerHash")
    need(isinstance(bundle, str) and isinstance(ahash, str), "RESULT_LINKS", "answer.bundleId or answer.answerHash is absent")
    L.emit("PASS", [("EVIDENCE_ID", ev), ("CLAIM_ID", at(claim, "claimId") or "unknown")])


def cmd_linkage(a):
    sd = smoke_data(a.need("smoke-data"))
    q, e, t = a.need("query-id"), a.need("evidence-id"), a.need("trace-id")
    es = status_of(a.need("evidence-status"))
    eb = json_of(a.need("evidence-body"), "evidence body")
    xs = status_of(a.need("explain-status"))
    xb = json_of(a.need("explain-body"), "explain body")
    rb = json_of(a.need("result-body"), "result body")
    need(es == 200, "EVIDENCE_STATUS", "GET /v1/evidence/{id} returned %d" % es)
    need(at(eb, "evidenceId") == e, "EVIDENCE_ID", "the evidence body names another evidence ID")
    need(isinstance(at(eb, "provenance"), dict), "EVIDENCE_PROVENANCE", "the evidence carries no provenance")
    need(xs == 200, "EXPLAIN_STATUS", "GET /v1/explain/{queryId} returned %d" % xs)
    need(at(xb, "queryId") == q, "EXPLAIN_QUERY_ID", "explain names another queryId")
    need(at(xb, "originTraceId") == t, "EXPLAIN_TRACE", "explain originTraceId differs from the POST X-Trace-Id")  # 020 step 7b
    need(at(xb, "runtime", "bundleId") == at(rb, "answer", "bundleId"), "EXPLAIN_BUNDLE", "runtime.bundleId differs from answer.bundleId")  # Views.scala L162
    need(at(xb, "runtime", "answerHash") == at(rb, "answer", "answerHash"), "EXPLAIN_HASH", "runtime.answerHash differs from answer.answerHash")  # L163
    lst = sd["evidence"]["explainList"]
    entries = at(xb, "runtime", lst)  # Views.scala L149-150
    need(isinstance(entries, list) and any(isinstance(x, dict) and x.get("evidenceId") == e for x in entries), "EXPLAIN_EVIDENCE", "explain runtime.%s does not contain %s" % (lst, e))
    ib = at(eb, "inBundleOfQueryIds")  # Views.scala L196
    need(isinstance(ib, list), "EVIDENCE_IN_BUNDLE", "inBundleOfQueryIds is absent")
    if q not in ib:
        if len(ib) >= INBUNDLE_CAP:
            L.emit("PENDING", [("REASON_DETAIL", "inBundleOfQueryIds is capped at %d sorted IDs (Views.scala L177), so membership of this queryId is not observable" % INBUNDLE_CAP)])
            return L.EX_PENDING
        L.fail(L.EX_GATE, "EVIDENCE_IN_BUNDLE", "inBundleOfQueryIds does not contain the queryId")
    L.emit("PASS", [("EXPLAIN_LIST", lst)])


def cmd_replay(a):
    fs, rs = status_of(a.need("first-status")), status_of(a.need("replay-status"))
    first = L.read_bytes(a.need("first-body"), 32 * 1024 * 1024, "first body")
    again = L.read_bytes(a.need("replay-body"), 32 * 1024 * 1024, "replay body")
    h = headers_of(a.need("replay-headers"))
    need(fs == 202 and rs == 202, "REPLAY_STATUS", "first %d, replay %d; both must be 202" % (fs, rs))
    need(first == again, "REPLAY_BYTES", "the replay body differs byte for byte from the first body")
    need(h.get("idempotency-replayed") == ["true"], "REPLAY_HEADER", "Idempotency-Replayed: true is absent")  # QueryService.scala L178
    L.emit("PASS", [("BYTES", len(first))])


def cmd_metric(a):
    text = L.read_bytes(a.need("file"), 8 * 1024 * 1024, "metrics body").decode("utf-8", "replace")
    lines = [ln for ln in text.splitlines() if ln.startswith(P9_METRIC_PREFIX)]
    if not lines:
        L.emit("PENDING", [("REASON_DETAIL", "p10_p9_runs_total{unit=\"query-api\"} is absent from /metrics")])
        return L.EX_PENDING
    need(len(lines) == 1, "METRIC_AMBIGUOUS", "the P9 run counter appears %d times" % len(lines))
    value = lines[0][len(P9_METRIC_PREFIX):].strip()
    need(re.match(r"^[0-9]{1,18}$", value) is not None, "METRIC_VALUE", "the P9 run counter is not a non-negative integer")
    L.emit("PASS", [("P9_RUNS", int(value))])


def cmd_p9_count(a):
    try:
        before, after = int(a.need("before")), int(a.need("after"))
    except ValueError:
        L.fail(L.EX_USAGE, "BAD_ARGUMENT", "--before and --after must be integers")
    need(before >= 1, "P9_NOT_OBSERVED", "the counter read 0 after a successful job, so it does not observe this unit's runs")
    need(after == before, "P9_RAN_AGAIN", "the P9 run count changed from %d to %d across the replay" % (before, after))
    L.emit("PASS", [("P9_RUNS", before)])


def cmd_graph_node(a):
    s = status_of(a.need("status"))
    b = json_of(a.need("body"), "graph node body")
    need(s == 200, "GRAPH_NODE_STATUS", "GET /v1/graph/nodes/{nodeId} returned %d" % s)
    need(at(b, "nodeId") == a.need("node-id"), "GRAPH_NODE_ID", "the node body names another node")  # GraphApi.scala L136
    L.emit("PASS", [("NODE_TYPE", at(b, "nodeType") or "unknown")])


def cmd_graph_page(a):
    g = smoke_data(a.need("smoke-data"))["graph"]
    s = status_of(a.need("status"))
    b = json_of(a.need("body"), "graph neighbors body")
    need(s == 200, "GRAPH_PAGE_STATUS", "neighbors returned %d" % s)
    need(at(b, "nodeId") == g["nodeId"], "GRAPH_PAGE_NODE", "the page names another node")  # GraphApi.scala L242
    need(at(b, "limit") == g["pageLimit"], "GRAPH_PAGE_LIMIT", "the page limit differs")  # L245
    need(at(b, "edgeTypes") == sorted(g["edgeTypes"]), "GRAPH_PAGE_EDGES", "the page edgeTypes differ")  # L201, L246
    items = at(b, "items")
    need(isinstance(items, list) and len(items) <= g["pageLimit"], "GRAPH_PAGE_ITEMS", "items is absent or exceeds the limit")
    nxt = at(b, "nextCursor")  # L248
    if L.bool_arg(a.need("require-cursor"), "--require-cursor"):
        need(isinstance(nxt, str), "GRAPH_NO_CURSOR", "the first page has no nextCursor; the smoke data must choose a node and limit that page")
    need(nxt is None or (isinstance(nxt, str) and CURSOR.match(nxt)), "GRAPH_CURSOR_SHAPE", "nextCursor is malformed")
    L.emit("PASS", [("ITEMS", len(items)), ("NEXT_CURSOR", nxt if nxt is not None else "NULL")])


def cmd_error(a):
    s = status_of(a.need("status"))
    h = headers_of(a.need("headers"))
    b = json_of(a.need("body"), "error body")
    want = int(a.need("expect-status"))
    need(s == want, "ERROR_STATUS", "expected %d, got %d" % (want, s))
    need(at(b, "error") == a.need("expect-code"), "ERROR_CODE", "error is %r, expected %s" % (at(b, "error"), a.need("expect-code")))  # Errors.scala L44
    need(isinstance(at(b, "traceId"), str) and isinstance(at(b, "retryable"), bool), "ERROR_MODEL", "the error body lacks traceId or retryable")  # L46-L48
    if a.get("expect-header"):
        need(a.get("expect-header").lower() in h, "ERROR_HEADER", "%s header is absent" % a.get("expect-header"))  # Errors.scala L127
    L.emit("PASS", [("HTTP", s), ("ERROR", at(b, "error"))])


def main(argv):
    if not argv or argv[0] in ("-h", "--help"):
        sys.stdout.write(__doc__)
        return L.EX_OK if argv else L.EX_USAGE
    cmd, rest = argv[0], argv[1:]
    table = {
        "smoke-data": ("file", "label"),
        "request-body": ("file",),
        "auth-header": ("file", "label"),
        "urls": ("label", "query-url", "evidence-url", "graph-url", "metrics-url"),
        "health": ("status", "body"),
        "ready": ("status", "body", "unit", "smoke-data"),
        "accepted": ("status", "headers", "body"),
        "job": ("status", "body", "job-id", "query-id"),
        "result": ("status", "body", "query-id", "smoke-data"),
        "linkage": ("evidence-status", "evidence-body", "explain-status", "explain-body", "result-body", "query-id", "evidence-id", "trace-id", "smoke-data"),
        "replay": ("first-status", "first-body", "replay-status", "replay-headers", "replay-body"),
        "metric": ("file",),
        "p9-count": ("before", "after"),
        "graph-node": ("status", "body", "node-id"),
        "graph-page": ("status", "body", "smoke-data", "require-cursor"),
        "error": ("status", "headers", "body", "expect-status", "expect-code", "expect-header"),
        "graph-query": ("smoke-data", "limit", "cursor"),
    }
    if cmd not in table:
        L.fail(L.EX_USAGE, "BAD_ARGUMENT", "unknown subcommand %s" % cmd)
    a = L.Args(rest, table[cmd])
    if cmd == "smoke-data":
        label = a.need("label")
        d = smoke_data(a.need("file"), label)
        g = d["graph"]
        L.emit(
            "SMOKE_DATA_VALID",
            [
                ("RELEASE", d["release"]),
                ("KEY_PREFIX", d["query"]["idempotencyKeyPrefix"]),
                ("NODE_ID", g["nodeId"]),
                ("GRAPH_QUERY_FIRST", graph_query(g, g["pageLimit"])),
                ("GRAPH_MAX_PAGES", g["maxPages"]),
            ],
        )
        return L.EX_OK
    if cmd == "request-body":
        sys.stdout.buffer.write(request_body(smoke_data(a.need("file"))))
        sys.stdout.flush()
        return L.EX_OK
    if cmd == "graph-query":
        g = smoke_data(a.need("smoke-data"))["graph"]
        which = a.need("limit")
        if which not in ("page", "misuse"):
            L.fail(L.EX_USAGE, "BAD_ARGUMENT", "--limit must be page or misuse")
        cursor = a.get("cursor")
        if cursor is not None and not CURSOR.match(cursor):
            L.fail(L.EX_REFUSED, "BAD_CURSOR", "the cursor is not base64url")
        L.emit("OK", [("GRAPH_QUERY", graph_query(g, g["pageLimit"] if which == "page" else g["misuseLimit"], cursor))])
        return L.EX_OK
    fn = {
        "auth-header": cmd_auth_header,
        "urls": cmd_urls,
        "health": cmd_health,
        "ready": cmd_ready,
        "accepted": cmd_accepted,
        "job": cmd_job,
        "result": cmd_result,
        "linkage": cmd_linkage,
        "replay": cmd_replay,
        "metric": cmd_metric,
        "p9-count": cmd_p9_count,
        "graph-node": cmd_graph_node,
        "graph-page": cmd_graph_page,
        "error": cmd_error,
    }[cmd]
    rc = fn(a)
    return L.EX_OK if rc is None else rc


if __name__ == "__main__":
    L.main_guard(main)
