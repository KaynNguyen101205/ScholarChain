"""Phase 3H API pilot: capture machinery, bounds, refusals, provenance, ORCID block, and the manifest extension.

Every test uses a fake transport and a temporary repository root. A module-level fail-hard network mock makes any
real connection attempt raise AssertionError. Nothing here reads or writes datasets/cache of the real repository.
"""
import _egress_guard  # noqa: F401  (first statement: the runtime egress guard, _egress_guard/__init__.py)
import contextlib
import copy
import hashlib
import importlib
import io
import json
import re
import shutil
import tempfile
import unittest
from datetime import datetime, timedelta, timezone
from pathlib import Path
from unittest import mock

import dataset_test_support as support
from dataset_test_support import real_manifest, validate, vm

import api_pilot_transport as transport_module
import capture_api_pilot as cap

REAL = support.REPO_ROOT
SCRIPT = support.SCRIPTS_DIR / "capture_api_pilot.py"
ALLOW = [
    "10.1145/3489517.3530546",
    "10.1109/IGARSS.2017.8127922",
    "10.1109/IGARSS.2002.1026518",
    "10.1109/IGARSS.2007.4422913",
    "10.1145/1065579.1065685",
]
SUBSET = "datasets/samples/dblp-real/dblp-real-sample.xml"
MANIFEST = "datasets/dataset-manifest.yaml"
POLICY = cap.POLICY_PATH
ORDER = cap.ORDER_PATH
WORK_ORDER = cap.WORK_ORDER_PATH
BATCH = "datasets/cache/api-pilot/api-pilot-2026-11-02-b1"
SECRET_ORCID = "0000-0002-3950-3209"

_PATCHERS = []


def setUpModule():
    """Fail-hard network mocks for the whole module: any real connection attempt raises AssertionError."""
    def boom(*args, **kwargs):
        raise AssertionError("a real network operation was attempted in a test")

    for target in (
        "socket.socket.connect",
        "socket.socket.connect_ex",
        "socket.create_connection",
        "socket.getaddrinfo",
        "ssl.SSLContext.wrap_socket",
        "http.client.HTTPConnection.connect",
        "http.client.HTTPSConnection.connect",
        "http.client.HTTPConnection.request",
    ):
        patcher = mock.patch(target, side_effect=boom)
        patcher.start()
        _PATCHERS.append(patcher)


def tearDownModule():
    for patcher in reversed(_PATCHERS):
        patcher.stop()
    _PATCHERS.clear()


# ---------------------------------------------------------------------------------------------
# Fakes and fixtures
# ---------------------------------------------------------------------------------------------


class FakeClock:
    def __init__(self):
        self.t = 1000.0
        self.sleeps = []

    def __call__(self):
        return self.t

    def sleep(self, seconds):
        self.sleeps.append(seconds)
        self.t += seconds


class FakeResponse:
    def __init__(self, status=200, body=b"", headers=None, over_deliver=False, no_length=False):
        self.status = status
        self._buf = body
        self.over = over_deliver
        self.headers = {k.lower(): v for k, v in (headers or {}).items()}
        if status == 200 and not no_length and "content-length" not in self.headers:
            self.headers["content-length"] = str(len(body))
        self.reads = []
        self.closed = False

    def read(self, size):
        self.reads.append(size)
        if self.over:
            data, self._buf = self._buf, b""
            return data
        data, self._buf = self._buf[:size], self._buf[size:]
        return data

    def close(self):
        self.closed = True


def decode_pct(text):
    return re.sub(r"%([0-9A-F]{2})", lambda m: chr(int(m.group(1), 16)), text)


def doi_of(url):
    if "api.openalex.org" in url:
        return decode_pct(url.split("doi:", 1)[1].split("?", 1)[0])
    return decode_pct(url.split("filter=doi:", 1)[1].split("&", 1)[0])


def provider_of(url):
    return "openalex" if "api.openalex.org" in url else "crossref"


def openalex_doc(doi, returned_doi=None, **extra):
    doc = {
        "id": "https://openalex.org/W1",
        "doi": "https://doi.org/" + (returned_doi or doi),
        "title": "T",
        "display_name": "T",
        "type": "article",
        "publication_year": 2020,
        "publication_date": "2020-01-01",
        "ids": {"openalex": "https://openalex.org/W1"},
        "authorships": [{"author": {"id": "https://openalex.org/A1", "display_name": "X", "orcid": "https://orcid.org/" + SECRET_ORCID}}],
        "primary_location": {},
        "primary_topic": {},
        "topics": [],
        "biblio": {},
        "created_date": "2024-01-01",
        "updated_date": "2025-05-05T00:00:00.000000",
    }
    doc.update(extra)
    return doc


def crossref_doc(doi, items=1, item_extra=None):
    item = {
        "DOI": doi,
        "title": ["T"],
        "author": [{"given": "A", "family": "B", "ORCID": "http://orcid.org/" + SECRET_ORCID}],
        "type": "proceedings-article",
        "indexed": {"date-time": "2025-01-01T00:00:00Z"},
        "deposited": {"date-time": "2024-01-01T00:00:00Z"},
        "created": {"date-time": "2023-01-01T00:00:00Z"},
    }
    item.update(item_extra or {})
    return {
        "status": "ok",
        "message-type": "work-list",
        "message-version": "1.0.0",
        "message": {"total-results": items, "items": [item] if items else [], "items-per-page": 1},
    }


def jbytes(doc):
    return json.dumps(doc).encode("utf-8")


def ok_handler(url):
    doi = doi_of(url)
    doc = openalex_doc(doi) if provider_of(url) == "openalex" else crossref_doc(doi)
    return FakeResponse(200, jbytes(doc), {"Content-Type": "application/json"})


class FakeTransport:
    is_real_network_transport = False

    def __init__(self, handler=ok_handler, clock=None):
        self.handler, self.clock = handler, clock
        self.calls = []
        self.responses = []

    def request(self, method, url, headers, connect_timeout, read_timeout):
        self.calls.append({"method": method, "url": url, "headers": dict(headers), "connect": connect_timeout, "read": read_timeout,
                           "at": self.clock() if self.clock else None})
        result = self.handler(url)
        if isinstance(result, BaseException):
            raise result
        self.responses.append(result)
        return result


def tree(root):
    return sorted(p.relative_to(root).as_posix() for p in Path(root).rglob("*"))


def sha_file(path):
    return hashlib.sha256(Path(path).read_bytes()).hexdigest()


class Env:
    """A temporary repository root holding copies of exactly the files the script reads."""

    def __init__(self, test):
        self._tmp = tempfile.TemporaryDirectory()
        test.addCleanup(self._tmp.cleanup)
        self.root = Path(self._tmp.name) / "repo"
        for relative in (MANIFEST, SUBSET, POLICY, ORDER, WORK_ORDER):
            target = self.root / relative
            target.parent.mkdir(parents=True, exist_ok=True)
            shutil.copyfile(REAL / relative, target)
        (self.root / ".gitignore").write_text("/datasets/cache/\n", encoding="utf-8")
        self.clock = FakeClock()
        self.start = datetime(2026, 11, 2, 12, 0, 0, tzinfo=timezone.utc)
        self.ticks = 0

    def now(self):
        self.ticks += 1
        return self.start + timedelta(seconds=self.ticks)

    def path(self, relative):
        return self.root / relative

    def run(self, argv, handler=ok_handler, transport=None):
        transport = transport or FakeTransport(handler, self.clock)
        out, err = io.StringIO(), io.StringIO()
        with contextlib.redirect_stdout(out), contextlib.redirect_stderr(err):
            code = cap.main(
                argv,
                repo_root=self.root,
                transport_factory=lambda: transport,
                clock=self.clock,
                sleeper=self.clock.sleep,
                now=self.now,
                script_path=SCRIPT,
            )
        return code, out.getvalue(), err.getvalue(), transport

    def execute(self, handler=ok_handler):
        return self.run(["--execute-capture"], handler)

    def records(self):
        lines = (self.root / BATCH / "requests.jsonl").read_text(encoding="utf-8").splitlines()
        return [json.loads(line) for line in lines]

    def batch_record(self):
        return json.loads((self.root / BATCH / "batch-record.json").read_text(encoding="utf-8"))


def plan_capture(env, handler=ok_handler, allowlist=None):
    """A Capture over a ready batch directory, for tests that probe one rule."""
    allowlist = allowlist or ALLOW
    batch_dir = env.root / BATCH
    batch_dir.mkdir(parents=True)
    transport = FakeTransport(handler, env.clock)
    capture = cap.Capture(cap.make_plan(allowlist), allowlist, transport, batch_dir, clock=env.clock, sleeper=env.clock.sleep, now=env.now)
    return capture, transport


# ---------------------------------------------------------------------------------------------
# The shipped policy, order and constants
# ---------------------------------------------------------------------------------------------


class ShippedRecords(unittest.TestCase):
    def test_policy_loads_and_repeats_the_code_constants(self):
        policy, digest = cap.load_policy(REAL)
        self.assertEqual(sha_file(REAL / POLICY), digest)
        self.assertEqual(ALLOW, policy["input"]["allowlist"])
        self.assertEqual("BLOCKED", policy["providers"]["orcid"]["state"])

    def test_order_is_issued_and_records_the_work_order_and_policy_hashes(self):
        policy, digest = cap.load_policy(REAL)
        self.assertEqual([], cap.load_order(REAL, digest))
        text = (REAL / ORDER).read_text(encoding="utf-8")
        self.assertIn("order_status: ISSUED", text)
        self.assertEqual(cap.WORK_ORDER_SHA256, sha_file(REAL / WORK_ORDER))
        self.assertEqual("16998bc9bdeeb537490add5ef4d97a3dc36b64988cd41e0fd0944d83a7c9d5fd", cap.WORK_ORDER_SHA256)

    def test_the_manifest_batch_entry_records_the_same_hashes_as_the_files(self):
        batch = real_manifest()["api_capture_batches"][0]
        self.assertEqual(sha_file(REAL / ORDER), batch["order"]["sha256"])
        self.assertEqual(sha_file(REAL / POLICY), batch["policy"]["sha256"])
        self.assertEqual(cap.WORK_ORDER_SHA256, batch["work_order"]["sha256"])

    def test_the_bound_constants_are_the_work_order_values(self):
        self.assertEqual(22, cap.MAX_GET_ATTEMPTS)
        self.assertEqual(10, cap.PLANNED_GET_ATTEMPTS)
        self.assertEqual(1024 * 1024, cap.MAX_BODY_BYTES_PER_REQUEST)
        self.assertEqual(22 * 1024 * 1024, cap.MAX_CUMULATIVE_BODY_BYTES)
        self.assertGreaterEqual(cap.MIN_SECONDS_BETWEEN_STARTS, 1.0)
        for value in (cap.CONNECT_TIMEOUT_SECONDS, cap.READ_TIMEOUT_SECONDS, cap.REQUEST_DEADLINE_SECONDS):
            self.assertTrue(0 < value < float("inf"))

    def test_a_policy_that_differs_from_the_code_is_refused(self):
        for mutate in (
            lambda p: p["bounds"].update(max_get_attempts=23),
            lambda p: p["bounds"].update(max_cumulative_body_bytes=23068673),
            lambda p: p["providers"]["openalex"].update(host="example.org"),
            lambda p: p["providers"]["crossref"]["select"].append("abstract"),
            lambda p: p["providers"]["orcid"].update(state="READY"),
            lambda p: p["providers"]["orcid"].update(planned_requests=1),
            lambda p: p["request"]["headers"].update({"From": "x"}),
            lambda p: p["input"].update(allowlist=ALLOW + ALLOW),
            lambda p: p["work_order"].update(sha256="0" * 64),
        ):
            env = Env(self)
            policy = json.loads((env.root / POLICY).read_text(encoding="utf-8"))
            mutate(policy)
            (env.root / POLICY).write_text(json.dumps(policy), encoding="utf-8")
            with self.assertRaises(cap.Refusal):
                cap.load_policy(env.root)


# ---------------------------------------------------------------------------------------------
# Inputs
# ---------------------------------------------------------------------------------------------


def subset_xml(dois, extra=""):
    records = "".join(f'<inproceedings key="k{i}"><ee>https://doi.org/{d}</ee></inproceedings>' for i, d in enumerate(dois))
    return f"<dblp-real-sample>{records}{extra}</dblp-real-sample>".encode("utf-8")


class Allowlist(unittest.TestCase):
    def retarget(self, env, content):
        (env.root / SUBSET).write_bytes(content)
        manifest = (env.root / MANIFEST).read_text(encoding="utf-8")
        old = "subset_sha256: 93917f5d48e8355e7e6448ccaf649a227d14e0a7630dffb0053d4466094bc2a4"
        self.assertIn(old, manifest)
        (env.root / MANIFEST).write_text(manifest.replace(old, "subset_sha256: " + hashlib.sha256(content).hexdigest()), encoding="utf-8")

    def test_the_registered_subset_yields_exactly_the_five_dois_in_order(self):
        self.assertEqual(ALLOW, cap.derive_allowlist(REAL))

    def test_extraction_rules(self):
        xml = (
            b"<root><a><ee>https://doi.org/10.1000/x1</ee><ee>http://doi.org/10.1000/x2</ee><ee>https://example.org/10.1000/x3</ee>"
            b"<ee> https://doi.org/10.1000/x4</ee><ee>https://doi.org/10.1000/x1</ee><nest><ee>https://doi.org/10.1000/x5</ee></nest></a>"
            b"<b><ee>https://doi.org/10.1000/X6</ee><ee>https://doi.org/10.12/short</ee></b></root>"
        )
        self.assertEqual(["10.1000/x1", "10.1000/X6"], cap.extract_dois(xml))

    def test_a_doctype_is_refused(self):
        with self.assertRaises(cap.Refusal):
            cap.extract_dois(b'<!DOCTYPE x [<!ENTITY e "v">]><root/>')

    def test_a_subset_changed_without_the_manifest_is_refused(self):
        env = Env(self)
        (env.root / SUBSET).write_bytes(subset_xml(ALLOW[:1]))
        with self.assertRaisesRegex(cap.Refusal, "differs from the manifest"):
            cap.derive_allowlist(env.root)

    def test_more_than_ten_dois_is_refused(self):
        env = Env(self)
        self.retarget(env, subset_xml([f"10.1000/doi{i}" for i in range(11)]))
        with self.assertRaisesRegex(cap.Refusal, "more than 10"):
            cap.derive_allowlist(env.root)

    def test_a_different_set_of_dois_is_refused_at_the_gates(self):
        env = Env(self)
        self.retarget(env, subset_xml(ALLOW[:4]))
        self.assertEqual(ALLOW[:4], cap.derive_allowlist(env.root))
        code, out, err, transport = env.execute()
        self.assertEqual(cap.EXIT_REFUSED, code)
        self.assertIn("differ from the policy allowlist", err)
        self.assertEqual([], transport.calls)

    def test_an_example_doi_in_the_policy_is_refused(self):
        env = Env(self)
        policy = (env.root / POLICY).read_text(encoding="utf-8").replace(ALLOW[0], "10.7717/peerj.4375")
        (env.root / POLICY).write_text(policy, encoding="utf-8")
        code, out, err, transport = env.execute()
        self.assertEqual(cap.EXIT_REFUSED, code)
        self.assertEqual([], transport.calls)
        self.assertFalse((env.root / "datasets/cache").exists())

    def test_a_request_for_a_doi_outside_the_allowlist_is_refused(self):
        plan = cap.make_plan(ALLOW)
        outside = cap.build_request("openalex", "10.7717/peerj.4375", 1)
        with self.assertRaises(cap.Refusal):
            cap.validate_plan([outside] + plan[1:], ALLOW)

    def test_the_input_file_comes_only_from_the_manifest_entry(self):
        env = Env(self)
        other = env.root / "datasets/samples/other.xml"
        other.write_bytes(subset_xml(["10.1000/other"]))
        manifest = (env.root / MANIFEST).read_text(encoding="utf-8")
        (env.root / MANIFEST).write_text(
            manifest.replace(f"path: {SUBSET}", "path: datasets/samples/other.xml", 1), encoding="utf-8"
        )
        with self.assertRaises(cap.Refusal):
            cap.derive_allowlist(env.root)


# ---------------------------------------------------------------------------------------------
# Request construction
# ---------------------------------------------------------------------------------------------

OA_SELECT = "id,doi,title,display_name,type,publication_year,publication_date,ids,authorships,primary_location,primary_topic,topics,biblio,created_date,updated_date"
CR_SELECT = "DOI,title,container-title,author,issued,type,published-print,published-online,created,deposited,indexed,member,prefix,publisher,ISSN,ISBN,is-referenced-by-count"


class RequestConstruction(unittest.TestCase):
    def test_exact_urls_for_every_allowed_doi(self):
        plan = cap.make_plan(ALLOW)
        self.assertEqual(10, len(plan))
        expected = [f"https://api.openalex.org/works/doi:{d}?select={OA_SELECT}" for d in ALLOW]
        expected += [f"https://api.crossref.org/works?filter=doi:{d}&rows=1&select={CR_SELECT}" for d in ALLOW]
        self.assertEqual(expected, [item.url for item in plan])
        self.assertEqual(list(range(1, 11)), [item.seq for item in plan])
        self.assertEqual(["openalex"] * 5 + ["crossref"] * 5, [item.provider for item in plan])

    def test_no_extra_parameters_and_no_forbidden_names(self):
        for item in cap.make_plan(ALLOW):
            query = item.url.split("?", 1)[1]
            names = [pair.split("=", 1)[0] for pair in query.split("&")]
            self.assertEqual(["select"] if item.provider == "openalex" else ["filter", "rows", "select"], names)
            self.assertEqual(sorted(item.params), list(item.params))
            lowered = item.url.lower()
            select = dict(item.params)["select"].split(",")
            for forbidden in ("abstract", "abstract_inverted_index", "referenced_works", "related_works", "locations", "content_urls", "embeddings", "reference", "link", "funder", "license"):
                self.assertNotIn(forbidden, select)
            for text in ("abstract", "mailto", "api_key", "token", "embedding", "content_urls"):
                self.assertNotIn(text, lowered)
            self.assertEqual(len(select), len(set(select)))

    def test_the_select_whitelists_are_the_ordered_values(self):
        self.assertEqual(OA_SELECT, ",".join(cap.OPENALEX_SELECT))
        self.assertEqual(CR_SELECT, ",".join(cap.CROSSREF_SELECT))
        self.assertTrue(set(cap.OPENALEX_SELECT).isdisjoint(cap.FORBIDDEN_REQUEST_NAMES))
        self.assertTrue(set(cap.CROSSREF_SELECT).isdisjoint(cap.FORBIDDEN_REQUEST_NAMES))

    def test_hosts_are_fixed_and_the_transport_accepts_exactly_these_urls(self):
        for item in cap.make_plan(ALLOW):
            host, path = transport_module.split_url(item.url)
            self.assertEqual(cap.HOSTS[item.provider], host)
            self.assertTrue(path.startswith("/works"))

    def test_special_characters_are_percent_encoded_only_as_needed(self):
        item = cap.build_request("crossref", "10.1000/a#c?d,e<f")
        self.assertIn("filter=doi:10.1000/a%23c%3Fd%2Ce%3Cf&rows=1", item.url)
        self.assertEqual(("filter", "doi:10.1000/a#c?d,e<f"), item.params[0])
        self.assertEqual("10.1000/a(b)/c-d_e~f.g", decode_pct(cap.percent_encode("10.1000/a(b)/c-d_e~f.g", "/()")))
        with self.assertRaises(cap.Refusal):
            cap.build_request("openalex", "not a doi")
        with self.assertRaises(cap.Refusal):
            cap.build_request("openalex", "10.1000/has whitespace\n")

    def test_the_transport_refuses_other_hosts_methods_headers_and_timeouts_before_connecting(self):
        transport = transport_module.HttpsTransport()
        good = cap.make_plan(ALLOW)[0].url
        headers = dict(cap.REQUEST_HEADERS)
        cases = (
            ("POST", good, headers, 15.0, 30.0),
            ("GET", "https://example.org/works/doi:10.1000/x?select=id", headers, 15.0, 30.0),
            ("GET", good.replace("https://", "http://"), headers, 15.0, 30.0),
            ("GET", good.replace("api.openalex.org", "api.openalex.org.evil.example"), headers, 15.0, 30.0),
            ("GET", "https://pub.orcid.org/v3.0/0000-0002-3950-3209/works", headers, 15.0, 30.0),
            ("GET", good + "&mailto=x", headers, 15.0, 30.0),
            ("GET", good, dict(headers, Cookie="a=b"), 15.0, 30.0),
            ("GET", good, headers, float("inf"), 30.0),
            ("GET", good, headers, 15.0, 0),
            ("GET", good, headers, None, 30.0),
        )
        for case in cases:
            with self.subTest(case=case[1:3]):
                with self.assertRaises(transport_module.TransportRefused):
                    transport.request(*case)

    def test_headers_sent_are_exactly_the_three_generic_ones(self):
        env = Env(self)
        capture, transport = plan_capture(env)
        capture.run()
        self.assertEqual(10, len(transport.calls))
        for call in transport.calls:
            self.assertEqual("GET", call["method"])
            self.assertEqual({"Accept", "Accept-Encoding", "User-Agent"}, set(call["headers"]))
            self.assertEqual("application/json", call["headers"]["Accept"])
            self.assertEqual("identity", call["headers"]["Accept-Encoding"])
            agent = call["headers"]["User-Agent"]
            self.assertIn("course project", agent)
            self.assertIn("non-commercial", agent)
            for text in ("@", "mailto", "http", "cookie", "token", "key"):
                self.assertNotIn(text, agent.lower())
            self.assertEqual((15.0, 30.0), (call["connect"], call["read"]))

    def test_the_transport_source_enables_verification_and_follows_no_redirect(self):
        source = (support.SCRIPTS_DIR / "api_pilot_transport.py").read_text(encoding="utf-8")
        self.assertIn("ssl.create_default_context()", source)
        self.assertIn("CERT_REQUIRED", source)
        for text in ("_create_unverified_context", "CERT_NONE", "check_hostname = False", "follow_redirects", "allow_redirects", "orcid.org"):
            self.assertNotIn(text, source)


# ---------------------------------------------------------------------------------------------
# Safe defaults, the fail-hard mock, the execution flag
# ---------------------------------------------------------------------------------------------


class SafeDefaults(unittest.TestCase):
    def test_the_network_mock_is_active_and_fails_hard(self):
        socket = importlib.import_module("socket")
        client = importlib.import_module("http.client")
        with self.assertRaises(AssertionError):
            socket.create_connection(("api.openalex.org", 443))
        with self.assertRaises(AssertionError):
            socket.getaddrinfo("api.crossref.org", 443)
        with self.assertRaises(AssertionError):
            client.HTTPSConnection("api.openalex.org").connect()

    def test_default_invocation_makes_no_request_writes_nothing_and_creates_no_directory(self):
        for argv in ([], ["--dry-run"]):
            env = Env(self)
            before = tree(env.root)
            code, out, err, transport = env.run(argv)
            self.assertEqual(0, code)
            self.assertEqual([], transport.calls)
            self.assertEqual(before, tree(env.root))
            self.assertFalse((env.root / "datasets/cache").exists())
            self.assertIn("DRY RUN", out)
            self.assertIn("ORCID: BLOCKED", out)
            self.assertIn("22 GET attempts", out)
            self.assertIn("planned 10", out)
            self.assertIn("1048576", out)
            self.assertIn("23068672", out)
            self.assertIn("ISSUED_UNUSED", out)
            for doi in ALLOW:
                self.assertIn(doi, out)

    def test_a_dry_run_does_not_build_the_transport(self):
        env = Env(self)
        out, err = io.StringIO(), io.StringIO()

        def factory():
            raise AssertionError("the transport must not be built outside --execute-capture")

        with contextlib.redirect_stdout(out), contextlib.redirect_stderr(err):
            self.assertEqual(0, cap.main([], repo_root=env.root, transport_factory=factory, script_path=SCRIPT))

    def test_the_execution_flag_is_required_and_the_flags_are_exclusive(self):
        env = Env(self)
        self.assertEqual(0, env.run([])[0])
        self.assertFalse((env.root / "datasets/cache").exists())
        self.assertEqual(cap.EXIT_USAGE, env.run(["--dry-run", "--execute-capture"])[0])
        for flag in ("--execute", "--orcid", "--allow-network", "--execute-capt"):
            with self.subTest(flag=flag), contextlib.redirect_stderr(io.StringIO()):
                with self.assertRaises(SystemExit):
                    cap.main([flag], repo_root=env.root, script_path=SCRIPT)

    def test_a_refused_execution_creates_no_directory_and_makes_no_request(self):
        env = Env(self)
        (env.root / ".gitignore").write_text("", encoding="utf-8")
        before = tree(env.root)
        code, out, err, transport = env.execute()
        self.assertEqual(cap.EXIT_REFUSED, code)
        self.assertEqual([], transport.calls)
        self.assertEqual(before, tree(env.root))
        self.assertIn(".gitignore", err)


# ---------------------------------------------------------------------------------------------
# Bounds
# ---------------------------------------------------------------------------------------------


def exact_size_openalex(doi, size):
    base = openalex_doc(doi)
    base["title"] = ""
    pad = size - len(jbytes(base))
    base["title"] = "a" * pad
    body = jbytes(base)
    assert len(body) == size
    return body


class Bounds(unittest.TestCase):
    def test_reads_ask_for_at_most_the_chunk_and_the_remaining_allowance(self):
        env = Env(self)
        undeclared = lambda url: FakeResponse(200, jbytes(openalex_doc(doi_of(url))), no_length=True) if provider_of(url) == "openalex" else ok_handler(url)
        capture, transport = plan_capture(env, undeclared, allowlist=ALLOW[:1])
        capture.cumulative = cap.MAX_CUMULATIVE_BODY_BYTES - 100  # leaves 100 bytes
        capture.run()
        first = transport.responses[0]
        self.assertTrue(first.reads)
        self.assertTrue(all(0 < n <= 100 for n in first.reads))
        self.assertEqual(100, sum(first.reads))
        self.assertEqual("BODY_LIMIT", capture.records[0]["outcome"])
        self.assertFalse(capture.records[0]["bodyStored"])

    def test_a_large_body_is_read_in_chunks_never_beyond_the_per_request_limit(self):
        env = Env(self)
        huge = FakeResponse(200, b"x" * (3 * 1024 * 1024), no_length=True)
        capture, transport = plan_capture(env, lambda url: huge if provider_of(url) == "openalex" else ok_handler(url), allowlist=ALLOW[:1])
        capture.run()
        self.assertTrue(all(0 < n <= cap.READ_CHUNK_BYTES for n in huge.reads))
        self.assertLessEqual(sum(huge.reads), cap.MAX_BODY_BYTES_PER_REQUEST)
        record = capture.records[0]
        self.assertEqual("BODY_LIMIT", record["outcome"])
        self.assertFalse(record["bodyStored"])
        self.assertIsNone(record["rawBodySha256"])
        self.assertEqual(cap.MAX_BODY_BYTES_PER_REQUEST, record["bodyBytesCounted"])
        self.assertEqual([], list((env.root / BATCH).glob("*openalex.body")))
        self.assertIsNone(capture.failure)

    def test_a_declared_length_over_the_allowance_is_refused_before_any_read(self):
        env = Env(self)
        response = FakeResponse(200, b"{}", {"Content-Length": str(cap.MAX_BODY_BYTES_PER_REQUEST + 1)})
        capture, transport = plan_capture(env, lambda url: response, allowlist=ALLOW[:1])
        capture.run()
        self.assertEqual([], response.reads)
        self.assertEqual("BODY_LIMIT", capture.records[0]["outcome"])
        self.assertEqual(0, capture.cumulative)

    def test_a_body_of_exactly_the_per_request_limit_with_a_declared_length_is_accepted(self):
        env = Env(self)
        body = exact_size_openalex(ALLOW[0], cap.MAX_BODY_BYTES_PER_REQUEST)
        capture, transport = plan_capture(env, lambda url: FakeResponse(200, body) if provider_of(url) == "openalex" else ok_handler(url), allowlist=ALLOW[:1])
        capture.run()
        self.assertEqual("OK_RECORDED", capture.records[0]["outcome"])
        self.assertEqual(cap.MAX_BODY_BYTES_PER_REQUEST, capture.records[0]["rawBodyByteLength"])
        self.assertTrue(all(n <= cap.READ_CHUNK_BYTES for n in transport.responses[0].reads))

    def test_a_transport_that_over_delivers_is_recorded_body_limit_and_nothing_is_stored(self):
        env = Env(self)
        capture, transport = plan_capture(env, lambda url: FakeResponse(200, b"y" * 200000, over_deliver=True), allowlist=ALLOW[:2])
        capture.run()
        self.assertEqual("BODY_LIMIT", capture.records[0]["outcome"])
        self.assertEqual(["BODY_LIMIT", "SKIPPED_PROVIDER_STOPPED", "BODY_LIMIT", "SKIPPED_PROVIDER_STOPPED"], [r["outcome"] for r in capture.records])
        self.assertEqual([], list((env.root / BATCH).glob("*.body")))
        self.assertGreaterEqual(capture.cumulative, 200000)  # honest accounting of what arrived

    def test_the_cumulative_allowance_is_enforced_across_requests(self):
        env = Env(self)
        capture, transport = plan_capture(env, allowlist=ALLOW[:2])
        capture.cumulative = cap.MAX_CUMULATIVE_BODY_BYTES
        capture.run()
        self.assertEqual([], transport.calls)
        self.assertEqual({"SKIPPED_BODY_ALLOWANCE_EXHAUSTED"}, {r["outcome"] for r in capture.records})

    def test_the_attempt_cap_is_enforced_and_a_longer_plan_is_refused(self):
        env = Env(self)
        capture, transport = plan_capture(env, allowlist=ALLOW[:2])
        capture.attempts = cap.MAX_GET_ATTEMPTS
        capture.run()
        self.assertEqual([], transport.calls)
        self.assertEqual({"SKIPPED_ATTEMPT_CAP"}, {r["outcome"] for r in capture.records})
        long_plan = cap.make_plan(ALLOW) + [cap.build_request("openalex", ALLOW[0], n) for n in range(11, 24)]
        with self.assertRaisesRegex(cap.Refusal, "more than 22"):
            cap.validate_plan(long_plan, ALLOW)

    def test_every_attempt_failed_ones_included_counts(self):
        env = Env(self)
        capture, transport = plan_capture(env, lambda url: FakeResponse(503) if provider_of(url) == "openalex" else ok_handler(url))
        capture.run()
        self.assertEqual(6, capture.attempts)  # one failed OpenAlex attempt, then five Crossref
        self.assertEqual(6, len(transport.calls))

    def test_requests_are_spaced_at_least_one_second_apart(self):
        env = Env(self)
        capture, transport = plan_capture(env)
        capture.run()
        times = [call["at"] for call in transport.calls]
        self.assertEqual(10, len(times))
        for earlier, later in zip(times, times[1:]):
            self.assertGreaterEqual(later - earlier, 1.0 - 1e-9)
        self.assertEqual(9, len(env.clock.sleeps))
        self.assertEqual(times, capture.starts)

    def test_no_sleep_is_added_when_a_second_has_already_passed(self):
        env = Env(self)

        def slow(url):
            env.clock.t += 2.0
            return ok_handler(url)

        capture, transport = plan_capture(env, slow)
        capture.run()
        self.assertEqual([], env.clock.sleeps)

    def test_the_per_request_deadline_stops_a_slow_body(self):
        env = Env(self)

        class Slow(FakeResponse):
            def read(self, size):
                env.clock.t += cap.REQUEST_DEADLINE_SECONDS + 1
                return super().read(size)

        capture, transport = plan_capture(env, lambda url: Slow(200, b"{" + b" " * 200000 + b"}", no_length=True), allowlist=ALLOW[:1])
        capture.run()
        self.assertEqual("TIMEOUT", capture.records[0]["outcome"])


# ---------------------------------------------------------------------------------------------
# Outcomes
# ---------------------------------------------------------------------------------------------


class Outcomes(unittest.TestCase):
    def outcomes(self, capture, provider):
        return [r["outcome"] for r in capture.records if r["provider"] == provider]

    def test_an_openalex_404_is_no_match_and_the_list_continues(self):
        env = Env(self)
        capture, transport = plan_capture(env, lambda url: FakeResponse(404, b'{"error":"Not Found"}') if provider_of(url) == "openalex" else ok_handler(url))
        capture.run()
        self.assertEqual(["NO_MATCH"] * 5, self.outcomes(capture, "openalex"))
        self.assertEqual(["OK_RECORDED"] * 5, self.outcomes(capture, "crossref"))
        self.assertEqual(10, len(transport.calls))
        self.assertIsNone(capture.stopped["openalex"])

    def test_a_crossref_200_with_zero_items_is_no_match_and_the_list_continues(self):
        env = Env(self)
        zero = lambda url: FakeResponse(200, jbytes(crossref_doc(doi_of(url), items=0))) if provider_of(url) == "crossref" else ok_handler(url)
        capture, transport = plan_capture(env, zero)
        capture.run()
        self.assertEqual(["NO_MATCH"] * 5, self.outcomes(capture, "crossref"))
        record = [r for r in capture.records if r["provider"] == "crossref"][0]
        self.assertEqual(0, record["observedSchema"]["total-results"])
        self.assertEqual(10, len(transport.calls))

    def test_a_stopping_outcome_stops_only_that_provider_and_nothing_is_retried(self):
        failures = {
            "HTTP_400": lambda: FakeResponse(400),
            "HTTP_401": lambda: FakeResponse(401),
            "HTTP_403": lambda: FakeResponse(403),
            "HTTP_429": lambda: FakeResponse(429, b"", {"Retry-After": "5"}),
            "HTTP_5XX": lambda: FakeResponse(503),
            "HTTP_UNEXPECTED_STATUS": lambda: FakeResponse(410),
            "TIMEOUT": lambda: TimeoutError("timed out"),
            "NETWORK_ERROR": lambda: ConnectionResetError("reset"),
        }
        for outcome, make in failures.items():
            for failing in ("openalex", "crossref"):
                with self.subTest(outcome=outcome, provider=failing):
                    env = Env(self)
                    other = "crossref" if failing == "openalex" else "openalex"
                    capture, transport = plan_capture(env, lambda url, f=failing, m=make: m() if provider_of(url) == f else ok_handler(url))
                    capture.run()
                    self.assertEqual([outcome] + ["SKIPPED_PROVIDER_STOPPED"] * 4, self.outcomes(capture, failing))
                    self.assertEqual(["OK_RECORDED"] * 5, self.outcomes(capture, other))
                    urls = [c["url"] for c in transport.calls]
                    self.assertEqual(len(urls), len(set(urls)))  # no retry
                    self.assertEqual(6, len(urls))
                    skipped = [r for r in capture.records if r["outcome"] == "SKIPPED_PROVIDER_STOPPED"]
                    self.assertTrue(all(not r["attempted"] and r["httpStatus"] is None for r in skipped))

    def test_a_crossref_404_is_not_a_no_match_and_stops_crossref(self):
        env = Env(self)
        capture, transport = plan_capture(env, lambda url: FakeResponse(404, b"{}") if provider_of(url) == "crossref" else ok_handler(url))
        capture.run()
        self.assertEqual(["HTTP_UNEXPECTED_STATUS"] + ["SKIPPED_PROVIDER_STOPPED"] * 4, self.outcomes(capture, "crossref"))

    def test_redirects_are_not_followed_and_stop_the_provider(self):
        for status in (301, 302, 303, 307, 308):
            with self.subTest(status=status):
                env = Env(self)
                redirect = lambda url, s=status: FakeResponse(s, b"", {"Location": "https://evil.example/x", "Set-Cookie": "a=b"})
                capture, transport = plan_capture(env, lambda url, r=redirect: r(url) if provider_of(url) == "openalex" else ok_handler(url))
                capture.run()
                self.assertEqual(["HTTP_REDIRECT_NOT_FOLLOWED"] + ["SKIPPED_PROVIDER_STOPPED"] * 4, self.outcomes(capture, "openalex"))
                self.assertTrue(all("evil.example" not in c["url"] for c in transport.calls))
                self.assertNotIn("location", capture.records[0]["responseHeaders"])
                self.assertEqual([], transport.responses[0].reads)  # the body of a redirect is not read

    def test_forbidden_or_unexpected_fields_stop_the_provider_and_the_body_is_not_stored(self):
        bodies = {
            "openalex": (
                openalex_doc(ALLOW[0], abstract_inverted_index={"a": [0]}),
                openalex_doc(ALLOW[0], referenced_works=[]),
                openalex_doc(ALLOW[0], locations=[]),
                openalex_doc(ALLOW[0], primary_location={"abstract": "text"}),
            ),
            "crossref": (
                crossref_doc(ALLOW[0], item_extra={"abstract": "<p>text</p>"}),
                crossref_doc(ALLOW[0], item_extra={"reference": []}),
                crossref_doc(ALLOW[0], item_extra={"link": []}),
                crossref_doc(ALLOW[0], item_extra={"funder": []}),
                crossref_doc(ALLOW[0], item_extra={"license": []}),
            ),
        }
        for provider, docs in bodies.items():
            for index, doc in enumerate(docs):
                with self.subTest(provider=provider, index=index):
                    env = Env(self)
                    capture, transport = plan_capture(env, lambda url, p=provider, d=doc: FakeResponse(200, jbytes(d)) if provider_of(url) == p else ok_handler(url))
                    capture.run()
                    rows = [r for r in capture.records if r["provider"] == provider]
                    self.assertEqual("FORBIDDEN_OR_UNEXPECTED_FIELD", rows[0]["outcome"])
                    self.assertFalse(rows[0]["bodyStored"])
                    self.assertIsNone(rows[0]["bodyFile"])
                    self.assertEqual(["SKIPPED_PROVIDER_STOPPED"] * 4, [r["outcome"] for r in rows[1:]])
                    self.assertFalse([p for p in (env.root / BATCH).glob("*") if p.name.endswith(".body") and provider in p.name])
                    self.assertNotIn("text", json.dumps(rows[0]))

    def test_an_unexpected_but_not_forbidden_top_level_key_is_stored_and_recorded(self):
        docs = {
            "openalex": openalex_doc(ALLOW[0], cited_by_count=3, language="en"),
            "crossref": crossref_doc(ALLOW[0], item_extra={"issn-type": [], "alternative-id": ["x"]}),
        }
        for provider, doc in docs.items():
            with self.subTest(provider=provider):
                env = Env(self)
                handler = lambda url, p=provider, d=doc: FakeResponse(200, jbytes(d)) if provider_of(url) == p else ok_handler(url)
                capture, transport = plan_capture(env, handler, allowlist=ALLOW[:2])
                capture.run()
                rows = [r for r in capture.records if r["provider"] == provider]
                self.assertEqual(["OK_RECORDED", "OK_RECORDED"], [r["outcome"] for r in rows])
                self.assertTrue(all(r["bodyStored"] for r in rows))
                self.assertIsNone(capture.stopped[provider])
                expected = ["cited_by_count", "language"] if provider == "openalex" else ["alternative-id", "issn-type"]
                self.assertEqual(expected, rows[0]["observedSchema"]["unexpectedTopLevelKeys"])
                self.assertEqual(4, len(transport.calls))
                self.assertIsNone(capture.failure)
                for r in capture.records:
                    if r["provider"] != provider:
                        self.assertEqual([], r["observedSchema"]["unexpectedTopLevelKeys"])
        env = Env(self)
        code, out, err, transport = env.execute(
            lambda url: FakeResponse(200, jbytes(crossref_doc(doi_of(url), item_extra={"issn-type": []}))) if provider_of(url) == "crossref" else ok_handler(url)
        )
        self.assertEqual(0, code, err)
        record = env.batch_record()
        self.assertEqual(["issn-type"], record["providerStatus"]["crossref"]["unexpectedTopLevelKeys"])
        self.assertEqual([], record["providerStatus"]["openalex"]["unexpectedTopLevelKeys"])
        self.assertEqual(1, len(record["notes"]))
        self.assertIn("issn-type", record["notes"][0])
        self.assertEqual(5, record["providerStatus"]["crossref"]["okRecorded"])

    def test_a_forbidden_key_anywhere_is_refused_even_next_to_an_unexpected_key(self):
        env = Env(self)
        doc = crossref_doc(ALLOW[0], item_extra={"issn-type": [], "author": [{"family": "B", "abstract": "t"}]})
        capture, transport = plan_capture(env, lambda url: FakeResponse(200, jbytes(doc)) if provider_of(url) == "crossref" else ok_handler(url))
        capture.run()
        row = [r for r in capture.records if r["provider"] == "crossref"][0]
        self.assertEqual("FORBIDDEN_OR_UNEXPECTED_FIELD", row["outcome"])
        self.assertFalse(row["bodyStored"])
        self.assertEqual(["abstract"], row["offendingKeys"])
        self.assertIsNotNone(capture.stopped["crossref"])

    def test_the_policy_states_the_field_rule(self):
        policy = json.loads((REAL / POLICY).read_text(encoding="utf-8"))
        self.assertIn("unexpectedTopLevelKeys", policy["outcomes"]["forbidden_or_unexpected_field_rule"])

    def test_unparseable_json_stops_the_provider_and_is_not_stored(self):
        for body in (b"not json", b"\xff\xfe", b"[1,2]", b'{"a": NaN}', b"", b'{"status":"error","message":{"items":[]}}'):
            with self.subTest(body=body):
                env = Env(self)
                capture, transport = plan_capture(env, lambda url, b=body: FakeResponse(200, b) if provider_of(url) == "crossref" else ok_handler(url))
                capture.run()
                rows = [r for r in capture.records if r["provider"] == "crossref"]
                self.assertEqual("UNPARSEABLE_JSON", rows[0]["outcome"])
                self.assertFalse(rows[0]["bodyStored"])
                self.assertEqual(["SKIPPED_PROVIDER_STOPPED"] * 4, [r["outcome"] for r in rows[1:]])

    def test_a_truncated_body_is_a_network_error(self):
        env = Env(self)
        short = lambda url: FakeResponse(200, b'{"id":', {"Content-Length": "100"}) if provider_of(url) == "openalex" else ok_handler(url)
        capture, transport = plan_capture(env, short)
        capture.run()
        self.assertEqual("NETWORK_ERROR", capture.records[0]["outcome"])
        self.assertEqual(6, capture.records[0]["bodyBytesCounted"])

    def test_a_programming_error_keeps_the_evidence_and_marks_the_rest_aborted(self):
        env = Env(self)
        calls = []

        def handler(url):
            calls.append(url)
            if len(calls) == 3:
                raise RuntimeError("bug")
            return ok_handler(url)

        capture, transport = plan_capture(env, handler)
        capture.run()
        self.assertEqual("RuntimeError", capture.failure)
        self.assertEqual(10, len(capture.records))
        self.assertEqual({"SKIPPED_BATCH_ABORTED"}, {r["outcome"] for r in capture.records[2:]})


# ---------------------------------------------------------------------------------------------
# Provenance and linkage observations
# ---------------------------------------------------------------------------------------------


class Provenance(unittest.TestCase):
    def setUp(self):
        self.env = Env(self)
        self.code, self.out, self.err, self.transport = self.env.execute(
            lambda url: FakeResponse(
                200,
                ok_handler(url).read(10**7),
                {"Content-Type": "application/json", "Set-Cookie": "sessionid=abc123", "Authorization": "x", "X-Rate-Limit-Limit": "5",
                 "x-ratelimit-remaining": "4", "Server": "nginx", "ETag": 'W/"a"', "Date": "d", "X-Api-Pool": "public"},
            )
        )
        self.assertEqual(0, self.code, self.err)

    def test_every_request_record_carries_the_provenance_fields(self):
        required = {
            "captureBatchId", "seq", "acquisitionMode", "provider", "requestDoi", "endpointTemplate", "url", "requestParams",
            "attempted", "retrievedAt", "httpStatus", "bodyRead", "bodyBytesCounted", "rawBodyByteLength", "rawBodySha256",
            "bodyStored", "bodyFile", "responseHeaders", "outcome", "outcomeDetail", "observedSchema", "sourceUpdated", "linkageObservation",
        }
        records = self.env.records()
        self.assertEqual(10, len(records))
        for record in records:
            self.assertTrue(required <= set(record), sorted(required - set(record)))
            self.assertEqual("api-pilot-2026-11-02-b1", record["captureBatchId"])
            self.assertEqual("LIVE_API", record["acquisitionMode"])
            self.assertRegex(record["retrievedAt"], r"^\d{4}-\d{2}-\d{2}T\d{2}:\d{2}:\d{2}Z$")
            self.assertEqual(200, record["httpStatus"])
            body = (self.env.root / BATCH / record["bodyFile"]).read_bytes()
            self.assertEqual(len(body), record["rawBodyByteLength"])
            self.assertEqual(hashlib.sha256(body).hexdigest(), record["rawBodySha256"])
            self.assertEqual(record["rawBodyByteLength"], record["bodyBytesCounted"])
            self.assertEqual(cap.TEMPLATES[record["provider"]], record["endpointTemplate"])
            self.assertEqual(sorted(record["requestParams"]), list(record["requestParams"]))
        self.assertEqual(10, len(list((self.env.root / BATCH).glob("*.body"))))

    def test_source_update_fields_and_observed_schema(self):
        records = self.env.records()
        openalex = [r for r in records if r["provider"] == "openalex"][0]
        crossref = [r for r in records if r["provider"] == "crossref"][0]
        self.assertEqual("2025-05-05T00:00:00.000000", openalex["sourceUpdated"]["updated_date"])
        self.assertIn("topLevelKeys", openalex["observedSchema"])
        self.assertEqual({"indexed", "deposited", "created"}, set(crossref["sourceUpdated"]))
        for name in ("status", "message-type", "message-version", "total-results"):
            self.assertIn(name, crossref["observedSchema"])
        self.assertEqual("ok", crossref["observedSchema"]["status"])

    def test_only_whitelisted_headers_are_retained_and_no_cookie_is_stored(self):
        for record in self.env.records():
            self.assertEqual(
                {"content-type", "x-rate-limit-limit", "x-ratelimit-remaining", "etag", "date", "content-length"}, set(record["responseHeaders"])
            )
        raw = (self.env.root / BATCH / "requests.jsonl").read_text(encoding="utf-8").lower()
        for text in ("set-cookie", "authorization", "nginx", "sessionid", "abc123", "x-api-pool"):
            self.assertNotIn(text, raw)
        self.assertEqual({"retry-after": "1", "x-ratelimit": "1"}, cap.retained_headers({"Retry-After": "1", "Cookie": "z", "X-RateLimit": "1", "x-ratelimited": "n"}))

    def test_the_batch_record_states_identities_bounds_consumption_and_statements(self):
        record = self.env.batch_record()
        self.assertEqual("COMPLETE", record["status"])
        self.assertEqual("api-pilot-2026-11-02-b1", record["captureBatchId"])
        self.assertEqual(cap.ORDER_ID, record["orderId"])
        self.assertEqual({"path": WORK_ORDER, "sha256": cap.WORK_ORDER_SHA256}, record["workOrder"])
        self.assertEqual(sha_file(SCRIPT), record["scriptSha256"])
        self.assertEqual(sha_file(REAL / POLICY), record["policySha256"])
        self.assertEqual(sha_file(support.SCRIPTS_DIR / "api_pilot_transport.py"), record["transportModuleSha256"])
        self.assertEqual(ALLOW, record["allowlist"])
        self.assertEqual(10, record["consumed"]["getAttempts"])
        self.assertEqual(sum(f["bytes"] for f in record["bodyFiles"]), record["consumed"]["cumulativeBodyBytes"])
        self.assertEqual(22, record["bounds"]["maxGetAttempts"])
        self.assertIn("application-level", record["bounds"]["unit"])
        self.assertFalse(record["politePoolMailtoUsed"])
        self.assertEqual("BLOCKED", record["providerStatus"]["orcid"]["state"])
        self.assertEqual(0, record["providerStatus"]["orcid"]["attempted"])
        for provider in ("openalex", "crossref"):
            self.assertEqual("COMPLETE", record["providerStatus"][provider]["state"])
            self.assertEqual(5, record["providerStatus"][provider]["okRecorded"])
        joined = " ".join(record["statements"])
        for text in ("live API captures", "not a bulk release", "not DBLP-derived", "not corpus-wide", "application-level body-byte", "BLOCKED", "mailto was not used"):
            self.assertIn(text, joined)
        requests_bytes = (self.env.root / BATCH / "requests.jsonl").read_bytes()
        self.assertEqual(hashlib.sha256(requests_bytes).hexdigest(), record["requestsJsonl"]["sha256"])
        text = json.dumps(record).lower() + requests_bytes.decode("utf-8").lower()
        self.assertNotIn("snapshot=", text)
        self.assertNotRegex(text, r"release[a-z_]*\"\s*:")

    def test_the_order_file_is_not_edited_and_its_consumed_state_is_derived(self):
        self.assertEqual((REAL / ORDER).read_bytes(), (self.env.root / ORDER).read_bytes())
        self.assertIn("CONSUMED (batch-record.json present)", cap.order_state(self.env.root))


class LinkageObservation(unittest.TestCase):
    def test_doi_equality_is_normalized_and_orcid_strings_are_verbatim(self):
        doc = openalex_doc("10.1000/abc", returned_doi="10.1000/abc")
        doc["authorships"] = [
            {"author": {"orcid": "https://orcid.org/0000-0002-3950-3209"}},
            {"author": {"orcid": "not-an-orcid"}},
            {"author": {"orcid": None}},
            {"author": {}},
            {"author": {"orcid": "https://orcid.org/0000-0002-3950-3209"}},
        ]
        verdict = cap.inspect_openalex(doc, "10.1000/ABC")
        observation = verdict["linkageObservation"]
        self.assertTrue(observation["doiEqualsRequest"])
        self.assertEqual(["https://orcid.org/0000-0002-3950-3209", "not-an-orcid"], observation["authorOrcidStrings"])
        self.assertEqual({"returnedDoi", "doiEqualsRequest", "authorOrcidStrings"}, set(observation))

    def test_a_different_doi_is_an_observation_not_a_decision(self):
        verdict = cap.inspect_openalex(openalex_doc("10.1000/other"), "10.1000/asked")
        self.assertFalse(verdict["linkageObservation"]["doiEqualsRequest"])
        self.assertEqual("OK_RECORDED", verdict["outcome"])
        crossref = cap.inspect_crossref(crossref_doc("10.1000/other"), "10.1000/asked")
        self.assertFalse(crossref["linkageObservation"]["doiEqualsRequest"])

    def test_the_observation_claims_no_identity_match_or_yield(self):
        for verdict in (cap.inspect_openalex(openalex_doc(ALLOW[0]), ALLOW[0]), cap.inspect_crossref(crossref_doc(ALLOW[0]), ALLOW[0])):
            text = json.dumps(verdict["linkageObservation"]).lower()
            for word in ("identity", "same_person", "match", "yield", "confidence", "resolved", "verified"):
                self.assertNotIn(word, text)
        source = SCRIPT.read_text(encoding="utf-8")
        self.assertIn("not a researcher-identity decision", source)

    def test_the_no_match_observation_is_empty(self):
        verdict = cap.inspect_crossref(crossref_doc(ALLOW[0], items=0), ALLOW[0])
        self.assertEqual("NO_MATCH", verdict["outcome"])
        self.assertEqual([], verdict["linkageObservation"]["authorOrcidStrings"])
        self.assertIsNone(verdict["linkageObservation"]["doiEqualsRequest"])


# ---------------------------------------------------------------------------------------------
# ORCID
# ---------------------------------------------------------------------------------------------


class OrcidIsBlocked(unittest.TestCase):
    def test_no_request_form_exists_for_orcid(self):
        for provider in ("orcid", "ORCID", "Orcid"):
            with self.assertRaisesRegex(cap.Refusal, "ORCID is BLOCKED"):
                cap.build_request(provider, ALLOW[0])
        with self.assertRaises(cap.Refusal):
            cap.build_request("datacite", ALLOW[0])

    def test_an_injected_orcid_request_is_refused_before_any_network_use(self):
        env = Env(self)
        injected = cap.PlannedRequest(
            11, "orcid", ALLOW[0], f"https://pub.orcid.org/v3.0/{SECRET_ORCID}/works", "https://pub.orcid.org/v3.0/{id}/works", (("id", SECRET_ORCID),)
        )
        batch_dir = env.root / BATCH
        batch_dir.mkdir(parents=True)
        transport = FakeTransport(clock=env.clock)
        for plan in ([injected], cap.make_plan(ALLOW) + [injected]):
            with self.assertRaises(cap.Refusal):
                cap.Capture(plan, ALLOW, transport, batch_dir, clock=env.clock, sleeper=env.clock.sleep)
        self.assertEqual([], transport.calls)
        mislabeled = cap.PlannedRequest(1, "openalex", ALLOW[0], injected.url, cap.TEMPLATES["openalex"], injected.params)
        with self.assertRaises(cap.Refusal):
            cap.Capture([mislabeled], ALLOW, transport, batch_dir)
        with self.assertRaises(transport_module.TransportRefused):
            transport_module.HttpsTransport().request("GET", injected.url, dict(cap.REQUEST_HEADERS), 15.0, 30.0)

    def test_the_script_and_transport_carry_no_orcid_endpoint(self):
        for path in (SCRIPT, support.SCRIPTS_DIR / "api_pilot_transport.py"):
            text = path.read_text(encoding="utf-8").lower()
            for endpoint in ("pub.orcid.org", "api.orcid.org", "orcid.org/v", "sandbox.orcid.org"):
                self.assertNotIn(endpoint, text)
        self.assertEqual(("openalex", "crossref"), cap.PROVIDERS)
        self.assertNotIn("orcid", cap.HOSTS)

    def test_the_batch_never_lists_or_attempts_an_orcid_request(self):
        env = Env(self)
        code, out, err, transport = env.execute()
        self.assertEqual(0, code)
        self.assertTrue(all("orcid" not in c["url"] for c in transport.calls))
        self.assertEqual({"openalex", "crossref"}, {r["provider"] for r in env.records()})

    def test_the_blocked_candidate_is_recorded_as_a_candidate_not_a_request(self):
        policy = json.loads((REAL / POLICY).read_text(encoding="utf-8"))
        orcid = policy["providers"]["orcid"]
        self.assertEqual("BLOCKED", orcid["state"])
        self.assertEqual(0, orcid["planned_requests"])
        self.assertEqual([SECRET_ORCID], [c["id"] for c in orcid["blocked_candidates"]])
        self.assertTrue(orcid["blocked_candidates"][0]["checksum_valid"])


# ---------------------------------------------------------------------------------------------
# Order, one batch, create-exclusive
# ---------------------------------------------------------------------------------------------


class OrderAndOneBatch(unittest.TestCase):
    def test_a_clean_execution_succeeds_and_consumes_the_order(self):
        env = Env(self)
        self.assertIn("ISSUED_UNUSED", cap.order_state(env.root))
        code, out, err, transport = env.execute()
        self.assertEqual(0, code, err)
        self.assertEqual(10, len(transport.calls))
        self.assertTrue((env.root / BATCH / "requests.jsonl").is_file())
        self.assertTrue((env.root / BATCH / "batch-record.json").is_file())
        self.assertIn("CONSUMED", out)

    def test_a_second_execution_is_refused_and_changes_nothing(self):
        env = Env(self)
        self.assertEqual(0, env.execute()[0])
        before = {p: (env.root / p).read_bytes() for p in tree(env.root) if (env.root / p).is_file()}
        code, out, err, transport = env.execute()
        self.assertEqual(cap.EXIT_REFUSED, code)
        self.assertEqual([], transport.calls)
        self.assertEqual(before, {p: (env.root / p).read_bytes() for p in tree(env.root) if (env.root / p).is_file()})

    def test_an_existing_batch_directory_or_result_is_refused(self):
        for setup in (
            lambda root: (root / BATCH).mkdir(parents=True),
            lambda root: (root / "datasets/cache/api-pilot/other-batch").mkdir(parents=True),
            lambda root: ((root / "datasets/cache/api-pilot").mkdir(parents=True), (root / "datasets/cache/api-pilot/stray.txt").write_text("x")),
        ):
            env = Env(self)
            setup(env.root)
            before = tree(env.root)
            code, out, err, transport = env.execute()
            self.assertEqual(cap.EXIT_REFUSED, code)
            self.assertEqual([], transport.calls)
            self.assertEqual(before, tree(env.root))
        env = Env(self)
        (env.root / BATCH).mkdir(parents=True)
        self.assertIn("CONSUMED_INTERRUPTED", cap.order_state(env.root))

    def test_the_batch_directory_is_created_exclusively(self):
        env = Env(self)
        gates = cap.evaluate_gates(env.root, SCRIPT)
        self.assertEqual([], gates["reasons"])
        (env.root / BATCH).mkdir(parents=True)  # appears after the gates passed
        out, err = io.StringIO(), io.StringIO()
        with contextlib.redirect_stderr(err), self.assertRaises(FileExistsError):
            cap.execute(env.root, gates, lambda: FakeTransport(), env.clock, env.clock.sleep, env.now)

    def test_a_symbolic_link_in_the_cache_path_is_refused(self):
        env = Env(self)
        elsewhere = env.root.parent / "elsewhere"
        elsewhere.mkdir()
        (env.root / "datasets/cache").symlink_to(elsewhere)
        code, out, err, transport = env.execute()
        self.assertEqual(cap.EXIT_REFUSED, code)
        self.assertEqual([], transport.calls)
        self.assertEqual([], list(elsewhere.iterdir()))

    def test_hash_and_status_mismatches_are_refused_before_any_write(self):
        def edit(env, relative, old, new):
            path = env.root / relative
            text = path.read_text(encoding="utf-8")
            self.assertIn(old, text)
            path.write_text(text.replace(old, new, 1), encoding="utf-8")

        cases = {
            "order status": lambda e: edit(e, ORDER, "order_status: ISSUED", "order_status: CONSUMED"),
            "order work-order hash": lambda e: edit(e, ORDER, cap.WORK_ORDER_SHA256, "0" * 64),
            "order policy hash": lambda e: edit(e, ORDER, cap.load_policy(REAL)[1], "1" * 64),
            "order id": lambda e: edit(e, ORDER, "order_id: api-pilot-2026-11-02", "order_id: other"),
            "order issuer": lambda e: edit(e, ORDER, "issued_by: human", "issued_by: agent"),
            "policy edited": lambda e: edit(e, POLICY, '"policy_version"', ' "policy_version"'),
            "work-order file edited": lambda e: edit(e, WORK_ORDER, "bounded Phase 3 enrichment pilot", "bounded Phase 3 enrichment PILOT"),
            "order missing": lambda e: (e.root / ORDER).unlink(),
            "policy missing": lambda e: (e.root / POLICY).unlink(),
            "manifest missing": lambda e: (e.root / MANIFEST).unlink(),
        }
        for label, mutate in cases.items():
            with self.subTest(label=label):
                env = Env(self)
                mutate(env)
                before = tree(env.root)
                code, out, err, transport = env.execute()
                self.assertEqual(cap.EXIT_REFUSED, code, err)
                self.assertEqual([], transport.calls)
                self.assertEqual(before, tree(env.root))
                self.assertFalse((env.root / "datasets/cache").exists())

    def test_an_internal_failure_after_the_first_request_leaves_a_consumed_batch(self):
        env = Env(self)
        calls = []

        def handler(url):
            calls.append(url)
            if len(calls) == 2:
                raise RuntimeError("bug")
            return ok_handler(url)

        code, out, err, transport = env.execute(handler)
        self.assertEqual(cap.EXIT_FAILED, code)
        record = env.batch_record()
        self.assertEqual("FAILED_INTERNAL", record["status"])
        self.assertEqual(10, len(env.records()))
        self.assertIn("CONSUMED", cap.order_state(env.root))
        code, out, err, transport = env.execute()
        self.assertEqual(cap.EXIT_REFUSED, code)
        self.assertEqual([], transport.calls)

    def test_the_default_suite_does_not_depend_on_the_real_cache(self):
        source = Path(__file__).read_text(encoding="utf-8")
        self.assertNotRegex(source, r"REPO_ROOT\s*/\s*[\"']datasets/cache")
        self.assertNotRegex(source, r"(?<![A-Za-z_])REAL\s*/\s*BATCH")


# ---------------------------------------------------------------------------------------------
# Manifest and validator extension
# ---------------------------------------------------------------------------------------------


def batch_of(doc):
    return doc["api_capture_batches"][0]


def codes(doc):
    return validate(doc).codes


def api_codes(doc):
    return {code for code in codes(doc) if code.startswith("API_BATCH")}


class ManifestExtension(unittest.TestCase):
    def test_the_real_manifest_records_the_executed_batch_and_validates(self):
        doc = real_manifest()
        result = validate(doc)
        self.assertTrue(result.structural_pass, [str(i) for i in result.issues])
        self.assertEqual(set(), api_codes(doc))
        batch = batch_of(doc)
        self.assertEqual("EXECUTED", batch["batch_state"])
        self.assertEqual(
            {"path": BATCH + "/batch-record.json", "sha256": "b9d5e19b3f9c31790bbf246ec4e21c84b399c9d77fc5b4b4bf0d22ca88fd4abb"},
            batch["batch_record"],
        )
        execution = batch["execution"]
        self.assertEqual("CONSUMED", execution["consumed_state"])
        self.assertEqual(7, execution["get_attempts"])
        self.assertEqual(33993, execution["cumulative_body_bytes"])
        self.assertEqual("COMPLETE", execution["providers"]["openalex"]["state"])
        self.assertEqual("STOPPED", execution["providers"]["crossref"]["state"])
        self.assertEqual("BLOCKED", execution["providers"]["orcid"]["state"])
        self.assertEqual("LIVE_API", batch["mode"])
        self.assertEqual("BLOCKED", batch["orcid"]["state"])
        self.assertEqual({"openalex", "crossref"}, set(batch["providers"]))
        for flag in vm.API_BATCH_FALSE_FLAGS:
            self.assertIs(False, batch[flag])

    def test_the_extension_changes_no_stage_limit_route_readiness_or_dblp_record(self):
        doc = real_manifest()
        self.assertEqual("IMPLEMENTED", doc["stage"]["acquisition_execution"])
        self.assertEqual({"network_requests": 8, "payload_bytes": 1107094320}, doc["stage"]["authorized_limits"])
        prerequisite = [p for p in doc["shared_prerequisites"] if p["id"] == "SP-ACQUISITION-WORK-ORDER"][0]
        self.assertEqual("OPEN", prerequisite["status"])
        readiness = validate(doc).readiness
        self.assertEqual({"dblp", "openalex", "crossref", "orcid"}, set(readiness))
        self.assertEqual({"BLOCKED"}, {item.state for item in readiness.values()})
        self.assertEqual("DECIDED_BATCH_SCOPE_ONLY", doc["human_decisions"]["DEC-3-ORCID-SAMPLE-ROUTE"]["status"])  # Phase 4K; clears nothing
        scoped = doc["human_decisions"]["DEC-3-ORCID-SAMPLE-ROUTE"]["scoped_choice"]
        self.assertEqual("BLOCKED", scoped["access_state"])
        self.assertIn("NOT the annual public-file route", doc["human_decisions"]["DEC-3-ORCID-SAMPLE-ROUTE"]["statement"])
        self.assertIn("order_status: CONSUMED", (REAL / "datasets/acquisition-orders/dblp-2026-10-03.yaml").read_text(encoding="utf-8"))
        for source in ("openalex", "crossref", "orcid"):
            self.assertEqual([], doc["datasets"][source]["locally_acquired_artifacts"])

    def test_the_key_is_optional_and_a_non_list_is_rejected(self):
        doc = real_manifest()
        del doc["api_capture_batches"]
        self.assertEqual(set(), api_codes(doc))
        doc["api_capture_batches"] = {"id": "x"}
        self.assertIn("WRONG_TYPE", codes(doc))

    def test_an_executed_batch_needs_its_record_and_a_planned_one_must_not_have_it(self):
        # The tracked manifest is now EXECUTED, so the PLANNED base is built from it by removing the result.
        def planned_base():
            doc = real_manifest()
            batch_of(doc)["batch_state"] = "PLANNED"
            del batch_of(doc)["batch_record"]
            del batch_of(doc)["execution"]
            return doc

        doc = planned_base()
        batch_of(doc)["batch_state"] = "EXECUTED"
        self.assertIn("MISSING_FIELD", codes(doc))
        batch_of(doc)["batch_record"] = {"path": BATCH + "/batch-record.json", "sha256": "a" * 64}
        # Phase 3I (F1): the record alone is no longer enough, the execution block is required.
        self.assertEqual({"API_BATCH_EXECUTION_MISSING"}, api_codes(doc))
        batch_of(doc)["execution"] = copy.deepcopy(batch_of(real_manifest())["execution"])
        self.assertEqual(set(), api_codes(doc))
        self.assertNotIn("MISSING_FIELD", codes(doc))
        batch_of(doc)["batch_record"]["sha256"] = "xyz"
        self.assertIn("MALFORMED_INTEGRITY", codes(doc))
        planned = planned_base()
        batch_of(planned)["batch_record"] = {"path": BATCH + "/batch-record.json", "sha256": "a" * 64}
        self.assertIn("API_BATCH_BAD_STATE", codes(planned))
        bad = real_manifest()
        batch_of(bad)["batch_state"] = "CONSUMED"
        self.assertIn("API_BATCH_BAD_STATE", codes(bad))

    def test_release_and_snapshot_attribution_is_rejected(self):
        mutations = (
            lambda b: b.update(releaseId="x"),
            lambda b: b["providers"]["openalex"].update(snapshot_date="2026-10-14"),
            lambda b: b["bounds"].update(release_note="x"),
            lambda b: b.update(note="stored under snapshot=2026-10-14"),
            lambda b: b.update(note="from 10.4230/dblp.xml.2026-10-03"),
            lambda b: b["input"].update(role="2026-10-03"),
            lambda b: b["statements"].append("2026-annual"),
        )
        for index, mutate in enumerate(mutations):
            with self.subTest(index=index):
                doc = real_manifest()
                mutate(batch_of(doc))
                self.assertIn("API_BATCH_RELEASE_ATTRIBUTION", codes(doc))

    def test_missing_bounds_are_rejected(self):
        for name in ("max_get_attempts", "planned_get_attempts", "max_body_bytes_per_request", "max_cumulative_body_bytes",
                     "min_seconds_between_request_starts", "connect_timeout_seconds", "read_timeout_seconds", "sequential",
                     "follow_redirects", "pagination", "retries"):
            with self.subTest(name=name):
                doc = real_manifest()
                del batch_of(doc)["bounds"][name]
                self.assertIn("API_BATCH_BOUND_MISSING", codes(doc))
        doc = real_manifest()
        del batch_of(doc)["bounds"]
        self.assertIn("MISSING_FIELD", codes(doc))

    def test_over_ceiling_and_unsafe_bounds_are_rejected(self):
        cases = (
            ("max_get_attempts", 23, "API_BATCH_BOUND_OVER_CEILING"),
            ("max_body_bytes_per_request", 1048577, "API_BATCH_BOUND_OVER_CEILING"),
            ("max_cumulative_body_bytes", 23068673, "API_BATCH_BOUND_OVER_CEILING"),
            ("planned_get_attempts", 23, "API_BATCH_BOUND_OVER_CEILING"),
            ("planned_get_attempts", 9, "API_BATCH_BOUND_MISMATCH"),
            ("min_seconds_between_request_starts", 0.5, "API_BATCH_BOUND_MISSING"),
            ("connect_timeout_seconds", float("inf"), "API_BATCH_BOUND_MISSING"),
            ("read_timeout_seconds", 0, "API_BATCH_BOUND_MISSING"),
            ("read_timeout_seconds", 301, "API_BATCH_BOUND_MISSING"),
            ("follow_redirects", True, "API_BATCH_BOUND_MISSING"),
            ("retries", 1, "API_BATCH_BOUND_MISSING"),
            ("sequential", False, "API_BATCH_BOUND_MISSING"),
            ("max_get_attempts", True, "API_BATCH_BOUND_MISSING"),
        )
        for name, value, code in cases:
            with self.subTest(name=name, value=value):
                doc = real_manifest()
                batch_of(doc)["bounds"][name] = value
                self.assertIn(code, codes(doc))

    def test_orcid_must_stay_blocked_and_out_of_the_request_list(self):
        doc = real_manifest()
        batch_of(doc)["providers"]["orcid"] = {"host": "pub.orcid.org", "endpoint_template": "https://pub.orcid.org/v3.0/{id}/works", "select": ["x"], "planned_requests": 1}
        self.assertIn("API_BATCH_ORCID_REQUESTED", codes(doc))
        for state in ("READY", "ENABLED", "APPROVED", "PLANNED"):
            doc = real_manifest()
            batch_of(doc)["orcid"]["state"] = state
            self.assertIn("API_BATCH_ORCID_NOT_BLOCKED", codes(doc))
        doc = real_manifest()
        batch_of(doc)["orcid"]["requests"] = ["0000-0002-3950-3209"]
        self.assertIn("API_BATCH_ORCID_REQUESTED", codes(doc))
        doc = real_manifest()
        batch_of(doc)["orcid"]["planned_requests"] = 2
        self.assertIn("API_BATCH_ORCID_REQUESTED", codes(doc))
        doc = real_manifest()
        del batch_of(doc)["orcid"]
        self.assertIn("MISSING_FIELD", codes(doc))

    def test_hosts_and_endpoints_are_fixed(self):
        mutations = (
            lambda b: b["providers"]["openalex"].update(host="example.org"),
            lambda b: b["providers"]["crossref"].update(host="api.crossref.org.evil.example"),
            lambda b: b["providers"]["openalex"].update(endpoint_template="http://api.openalex.org/works/doi:{doi}"),
            lambda b: b["providers"]["crossref"].update(endpoint_template="https://example.org/works"),
        )
        for index, mutate in enumerate(mutations):
            with self.subTest(index=index):
                doc = real_manifest()
                mutate(batch_of(doc))
                self.assertIn("API_BATCH_BAD_HOST", codes(doc))
        doc = real_manifest()
        batch_of(doc)["providers"]["datacite"] = {"host": "api.datacite.org"}
        self.assertIn("API_BATCH_BAD_PROVIDER", codes(doc))

    def test_forbidden_fields_cannot_be_selected(self):
        for field in ("abstract", "abstract_inverted_index", "referenced_works", "reference", "locations", "embeddings", "license"):
            with self.subTest(field=field):
                doc = real_manifest()
                batch_of(doc)["providers"]["openalex"]["select"].append(field)
                self.assertIn("API_BATCH_FORBIDDEN_FIELD", codes(doc))

    def test_dblp_derived_labelling_and_dblp_order_reuse_are_rejected(self):
        cases = (
            ("dblp_derived", True, "API_BATCH_DBLP_DERIVED"),
            ("counts_as_dblp_acquisition_traffic", True, "API_BATCH_DBLP_DERIVED"),
            ("bulk_extract_batch", True, "API_BATCH_BAD_LABEL"),
            ("counts_against_stage_authorized_limits", True, "API_BATCH_BAD_LABEL"),
            ("counts_as_real_linkage_yield", True, "API_BATCH_BAD_LABEL"),
            ("mode", "BULK_EXTRACT", "API_BATCH_BAD_MODE"),
        )
        for name, value, code in cases:
            with self.subTest(name=name):
                doc = real_manifest()
                batch_of(doc)[name] = value
                self.assertIn(code, codes(doc))
        doc = real_manifest()
        batch_of(doc)["order"] = {"path": "datasets/acquisition-orders/dblp-2026-10-03.yaml", "sha256": "a" * 64}
        self.assertIn("API_BATCH_DBLP_DERIVED", codes(doc))
        doc = real_manifest()
        del batch_of(doc)["dblp_derived"]
        self.assertIn("MISSING_FIELD", codes(doc))

    def test_recorded_file_hashes_must_match_the_files(self):
        for name in ("order", "policy", "work_order"):
            with self.subTest(name=name):
                doc = real_manifest()
                batch_of(doc)[name]["sha256"] = "0" * 64
                self.assertIn("API_BATCH_HASH_MISMATCH", codes(doc))
        doc = real_manifest()
        batch_of(doc)["order"]["path"] = "datasets/acquisition-orders/missing.yaml"
        self.assertIn("MISSING_FILE", codes(doc))
        doc = real_manifest()
        batch_of(doc)["policy"]["path"] = "datasets/../policy.json"
        self.assertIn("BAD_PATH", codes(doc))

    def test_unknown_keys_ids_and_inputs_are_rejected(self):
        doc = real_manifest()
        batch_of(doc)["extra_field"] = "x"
        self.assertIn("API_BATCH_UNKNOWN_KEY", codes(doc))
        doc = real_manifest()
        batch_of(doc)["id"] = "pilot-1"
        self.assertIn("API_BATCH_BAD_ID", codes(doc))
        doc = real_manifest()
        doc["api_capture_batches"].append(copy.deepcopy(batch_of(doc)))
        self.assertIn("API_BATCH_DUPLICATE_ID", codes(doc))
        doc = real_manifest()
        batch_of(doc)["input"]["sample_id"] = "unregistered"
        self.assertIn("API_BATCH_UNREGISTERED_INPUT", codes(doc))
        doc = real_manifest()
        batch_of(doc)["input"]["max_dois"] = 11
        self.assertIn("API_BATCH_BOUND_OVER_CEILING", codes(doc))


if __name__ == "__main__":
    unittest.main()
