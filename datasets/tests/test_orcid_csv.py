"""Phase 3I: the ONE public ORCID CSV-search lookup (build stage). Machinery, bounds, refusals, outcomes, provenance, validator rules.

Every test uses a fake transport and a temporary repository root with SYNTHETIC CSV fixtures. A module-level fail-hard network
mock makes any real connection attempt raise AssertionError. Nothing here makes a request, reads or writes the real ignored cache,
or reads the DBLP dump (only the tracked 10-record subset file is copied into temporary roots).
"""
import _egress_guard  # noqa: F401  (first statement: the runtime egress guard, _egress_guard/__init__.py)
import contextlib
import copy
import hashlib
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

import capture_orcid_csv as cap
import orcid_csv_transport as transport_module

REAL = support.REPO_ROOT
SCRIPT = support.SCRIPTS_DIR / "capture_orcid_csv.py"
TRANSPORT_FILE = support.SCRIPTS_DIR / "orcid_csv_transport.py"
SUBSET = "datasets/samples/dblp-real/dblp-real-sample.xml"
MANIFEST = "datasets/dataset-manifest.yaml"
POLICY = cap.POLICY_PATH
ORDER = cap.ORDER_PATH
WORK_ORDER = cap.WORK_ORDER_PATH
BATCH = "datasets/cache/orcid-csv/orcid-csv-2026-11-02-b1"
ORCID = "0000-0002-3950-3209"
OTHER_VALID = "0000-0001-6302-813X"
EXACT_URL = "https://pub.orcid.org/v3.0/csv-search/?q=orcid:0000-0002-3950-3209&rows=1&fl=orcid,given-names,family-name"
EXACT_TARGET = "/v3.0/csv-search/?q=orcid:0000-0002-3950-3209&rows=1&fl=orcid,given-names,family-name"
HEADER = "orcid,given-names,family-name"
GOOD_ROW = f"{ORCID},Synthetic,Person"
CSV = {"Content-Type": "text/csv;charset=UTF-8"}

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

    def __call__(self):
        return self.t


class FakeResponse:
    def __init__(self, status=200, body=b"", headers=None, over_deliver=False, no_length=False, read_error=None):
        self.status = status
        self._buf = body
        self.over = over_deliver
        self.read_error = read_error
        self.headers = {k.lower(): v for k, v in (headers or {}).items()}
        if status == 200 and not no_length and "content-length" not in self.headers:
            self.headers["content-length"] = str(len(body))
        self.reads = []
        self.closed = False

    def read(self, size):
        self.reads.append(size)
        if self.read_error is not None:
            raise self.read_error
        if self.over:
            data, self._buf = self._buf, b""
            return data
        data, self._buf = self._buf[:size], self._buf[size:]
        return data

    def close(self):
        self.closed = True


def csv_response(text, headers=None, **kwargs):
    merged = dict(CSV)
    merged.update(headers or {})
    return FakeResponse(200, text.encode("utf-8") if isinstance(text, str) else text, merged, **kwargs)


class FakeTransport:
    is_real_network_transport = False

    def __init__(self, result=None):
        self.result = result if result is not None else csv_response(HEADER + "\n" + GOOD_ROW + "\n")
        self.calls = []

    def request(self, method, url, headers, connect_timeout, read_timeout):
        self.calls.append({"method": method, "url": url, "headers": dict(headers), "connect": connect_timeout, "read": read_timeout})
        if isinstance(self.result, BaseException):
            raise self.result
        return self.result


def tree(root):
    return sorted(p.relative_to(root).as_posix() for p in Path(root).rglob("*"))


def sha_file(path):
    return hashlib.sha256(Path(path).read_bytes()).hexdigest()


def sha(data):
    return hashlib.sha256(data).hexdigest()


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

    def run(self, argv, transport=None):
        transport = transport or FakeTransport()
        out, err = io.StringIO(), io.StringIO()
        with contextlib.redirect_stdout(out), contextlib.redirect_stderr(err):
            code = cap.main(argv, repo_root=self.root, transport_factory=lambda: transport, clock=self.clock, now=self.now, script_path=SCRIPT)
        return code, out.getvalue(), err.getvalue(), transport

    def execute(self, result=None, transport=None):
        return self.run(["--execute-lookup"], transport or FakeTransport(result))

    def records(self):
        lines = (self.root / BATCH / "requests.jsonl").read_text(encoding="utf-8").splitlines()
        return [json.loads(line) for line in lines]

    def batch_record(self):
        return json.loads((self.root / BATCH / "batch-record.json").read_text(encoding="utf-8"))

    def rewrite_subset(self, mutate, resync_manifest=True):
        """Change the copied subset file and, by default, keep the manifest hash equal so only the input rule is under test."""
        path = self.root / SUBSET
        old = path.read_bytes()
        new = mutate(old.decode("utf-8")).encode("utf-8")
        path.write_bytes(new)
        if resync_manifest:
            manifest = self.root / MANIFEST
            manifest.write_text(manifest.read_text(encoding="utf-8").replace(sha(old), sha(new)), encoding="utf-8")


# ---------------------------------------------------------------------------------------------
# The shipped policy, order and constants
# ---------------------------------------------------------------------------------------------


class ShippedRecords(unittest.TestCase):
    def test_policy_loads_and_repeats_the_code_constants(self):
        policy, digest = cap.load_policy(REAL)
        self.assertEqual(sha_file(REAL / POLICY), digest)
        self.assertEqual(ORCID, policy["input"]["orcid_id"])
        self.assertEqual(EXACT_URL, policy["request"]["url"])
        self.assertIs(False, policy["terms"]["caching_or_storage_clause_found"])

    def test_order_is_issued_records_the_hashes_and_cannot_verify_the_approve(self):
        policy, digest = cap.load_policy(REAL)
        self.assertEqual([], cap.load_order(REAL, digest))
        text = (REAL / ORDER).read_text(encoding="utf-8")
        self.assertIn("order_status: ISSUED", text)
        self.assertIn("CANNOT VERIFY", text)
        self.assertIn("reviewer_approve_verified_by_this_record: false", text)
        self.assertIn("only AFTER the official\n# code-reviewer APPROVE", text)
        self.assertEqual("39d1808065c8d8ec8f1f8f5123a60b8c3b67bf6bbe08df62a7bb5e56c95ace7d", cap.WORK_ORDER_SHA256)
        self.assertEqual(cap.WORK_ORDER_SHA256, sha_file(REAL / WORK_ORDER))

    def test_the_order_is_a_different_order_from_the_consumed_ones(self):
        text = (REAL / ORDER).read_text(encoding="utf-8")
        self.assertIn("order_id: orcid-csv-2026-11-02", text)
        self.assertIn("NOT reusable permission", text)
        for other in ("dblp-2026-10-03.yaml", "api-pilot-2026-11-02.yaml"):
            self.assertNotEqual(sha_file(REAL / "datasets/acquisition-orders" / other), sha_file(REAL / ORDER))

    def test_the_bound_constants_are_the_work_order_values(self):
        self.assertEqual(1, cap.MAX_GET_ATTEMPTS)
        self.assertEqual(262144, cap.MAX_BODY_BYTES)
        self.assertEqual(256 * 1024, cap.MAX_BODY_BYTES)
        self.assertEqual(15.0, cap.CONNECT_TIMEOUT_SECONDS)
        self.assertEqual(30.0, cap.READ_TIMEOUT_SECONDS)
        self.assertEqual(443, cap.PORT)

    def test_the_manifest_entry_records_the_same_hashes_as_the_files(self):
        entry = real_manifest()["orcid_csv_lookups"][0]
        self.assertEqual(sha_file(REAL / ORDER), entry["order"]["sha256"])
        self.assertEqual(sha_file(REAL / POLICY), entry["policy"]["sha256"])
        self.assertEqual(cap.WORK_ORDER_SHA256, entry["work_order"]["sha256"])

    def test_a_policy_that_differs_from_the_code_is_refused(self):
        mutations = (
            lambda p: p["bounds"].update(max_get_attempts=2),
            lambda p: p["bounds"].update(max_body_bytes=262145),
            lambda p: p["bounds"].update(follow_redirects=True),
            lambda p: p["bounds"].update(retries=1),
            lambda p: p["bounds"].update(credentials=True),
            lambda p: p["request"].update(host="api.crossref.org"),
            lambda p: p["request"]["parameters"][1].update(value="5"),
            lambda p: p["request"]["parameters"][2].update(value="orcid,given-names,family-name,email"),
            lambda p: p["request"].update(url=EXACT_URL.replace("rows=1", "rows=2")),
            lambda p: p["request"]["headers"].update(Authorization="Bearer x"),
            lambda p: p["request"]["headers"].update(Accept="application/json"),
            lambda p: p["input"].update(orcid_id=OTHER_VALID),
            lambda p: p["work_order"].update(sha256="0" * 64),
            lambda p: p["terms"].update(caching_or_storage_clause_found=True),
            lambda p: p.update(policy_version="x"),
        )
        for index, mutate in enumerate(mutations):
            with self.subTest(index=index):
                env = Env(self)
                policy = json.loads((env.root / POLICY).read_text(encoding="utf-8"))
                mutate(policy)
                (env.root / POLICY).write_text(json.dumps(policy), encoding="utf-8")
                with self.assertRaises(cap.Refusal):
                    cap.load_policy(env.root)


# ---------------------------------------------------------------------------------------------
# The exact request
# ---------------------------------------------------------------------------------------------


class ExactRequest(unittest.TestCase):
    def test_exact_url_target_and_parameters(self):
        self.assertEqual(EXACT_URL, cap.URL)
        self.assertEqual(EXACT_URL, cap.EXPECTED_URL)
        self.assertEqual(EXACT_URL, transport_module.URL)
        self.assertEqual(EXACT_TARGET, cap.REQUEST_TARGET)
        self.assertEqual(EXACT_TARGET, transport_module.TARGET)
        self.assertEqual((("q", f"orcid:{ORCID}"), ("rows", "1"), ("fl", "orcid,given-names,family-name")), cap.QUERY_PARAMS)
        self.assertEqual("pub.orcid.org", cap.HOST)
        self.assertEqual("pub.orcid.org", transport_module.HOST)

    def test_the_literal_colon_and_comma_equal_their_encoded_form(self):
        # Every byte but ':' and ',' is unreserved, and both are legal in a query, so the literal form is the encoded form.
        allowed = set("ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-._~:,=&?/")
        self.assertEqual(set(), set(EXACT_TARGET) - allowed)
        self.assertNotIn("%", EXACT_URL)
        policy, _ = cap.load_policy(REAL)
        self.assertIn("percent-encoding would change no byte", policy["request"]["encoding_choice"])

    def test_no_authorization_cookie_token_name_or_affiliation_query(self):
        lowered = EXACT_URL.lower()
        for text in ("token", "key", "mailto", "authorization", "family-names", "affiliation", "name:", "start=", "email"):
            self.assertNotIn(text, lowered)
        self.assertEqual(["q", "rows", "fl"], [name for name, _ in cap.QUERY_PARAMS])
        self.assertEqual({"Accept", "Accept-Encoding", "User-Agent"}, set(cap.REQUEST_HEADERS))
        agent = cap.REQUEST_HEADERS["User-Agent"]
        self.assertEqual("ScholarChain-course-project-metadata-pilot/1 (non-commercial university course project)", agent)
        for text in ("@", "mailto", "cookie", "token"):
            self.assertNotIn(text, agent.lower())

    def test_the_request_made_has_exactly_the_documented_form(self):
        env = Env(self)
        code, out, err, transport = env.execute()
        self.assertEqual(0, code, err)
        self.assertEqual(1, len(transport.calls))
        call = transport.calls[0]
        self.assertEqual("GET", call["method"])
        self.assertEqual(EXACT_URL, call["url"])
        self.assertEqual(
            {"Accept": "text/csv", "Accept-Encoding": "identity", "User-Agent": cap.REQUEST_HEADERS["User-Agent"]},
            call["headers"],
        )
        self.assertEqual((15.0, 30.0), (call["connect"], call["read"]))

    def test_the_documentation_and_schema_state_the_request_and_the_three_gaps(self):
        policy, _ = cap.load_policy(REAL)
        gaps = " ".join(policy["documentation"]["gaps_carried"])
        for text in ("rows=1", "NOT documented for csv-search", "INFERRED", "UNDOCUMENTED"):
            self.assertIn(text, gaps)
        schema = (REAL / "datasets/schemas/orcid.md").read_text(encoding="utf-8")
        self.assertIn(EXACT_URL, schema)
        self.assertIn("GET " + EXACT_TARGET + " HTTP/1.1", schema)
        for text in ("Three documentation gaps", "NOT documented for csv-search", "INFERRED", "UNDOCUMENTED", "NO caching or storage clause was found"):
            self.assertIn(text, schema)

    def test_orcid_checksum_function(self):
        for value in (ORCID, OTHER_VALID, "0000-0003-4290-1408"):
            self.assertTrue(cap.orcid_checksum_valid(value), value)
        for value in ("0000-0002-3950-3208", ORCID.lower().replace("-", ""), "0000-0002-3950-320X", "", None, 5):
            self.assertFalse(cap.orcid_checksum_valid(value), value)


# ---------------------------------------------------------------------------------------------
# Input re-derivation and refusal
# ---------------------------------------------------------------------------------------------


class InputDerivation(unittest.TestCase):
    def test_the_real_registered_subset_yields_exactly_the_one_id(self):
        self.assertEqual(ORCID, cap.derive_input(REAL))

    def test_a_subset_file_that_differs_from_the_manifest_hash_is_refused(self):
        env = Env(self)
        env.rewrite_subset(lambda text: text.replace("Zhuohui Duan", "Zhuohui Duan "), resync_manifest=False)
        with self.assertRaises(cap.Refusal) as caught:
            cap.derive_input(env.root)
        self.assertIn("sha256 differs", str(caught.exception))

    def test_a_second_distinct_id_is_refused(self):
        env = Env(self)
        env.rewrite_subset(lambda text: text.replace("<author>Haobo Wang</author>", f'<author orcid="{OTHER_VALID}">Haobo Wang</author>', 1))
        self.assertIn(OTHER_VALID, (env.root / SUBSET).read_text(encoding="utf-8"))
        with self.assertRaises(cap.Refusal) as caught:
            cap.derive_input(env.root)
        self.assertIn("exactly the one fixed iD", str(caught.exception))

    def test_no_id_at_all_is_refused(self):
        env = Env(self)
        env.rewrite_subset(lambda text: re.sub(r' orcid="[^"]+"', "", text))
        with self.assertRaises(cap.Refusal):
            cap.derive_input(env.root)

    def test_another_single_valid_id_is_refused(self):
        env = Env(self)
        env.rewrite_subset(lambda text: text.replace(ORCID, OTHER_VALID))
        with self.assertRaises(cap.Refusal):
            cap.derive_input(env.root)

    def test_a_bad_checksum_is_refused(self):
        env = Env(self)
        env.rewrite_subset(lambda text: text.replace(ORCID, "0000-0002-3950-3208"))
        with self.assertRaises(cap.Refusal) as caught:
            cap.derive_input(env.root)
        self.assertIn("checksum", str(caught.exception))

    def test_a_malformed_id_alongside_the_good_one_is_refused(self):
        env = Env(self)
        env.rewrite_subset(lambda text: text.replace("<author>Haobo Wang</author>", '<author orcid="https://orcid.org/0000-0002-3950-3209">Haobo Wang</author>', 1))
        with self.assertRaises(cap.Refusal):
            cap.derive_input(env.root)

    def test_the_same_id_repeated_is_still_one_distinct_id(self):
        env = Env(self)
        env.rewrite_subset(lambda text: text.replace("<author>Haobo Wang</author>", f'<author orcid="{ORCID}">Haobo Wang</author>', 1))
        self.assertEqual(ORCID, cap.derive_input(env.root))

    def test_a_doctype_or_malformed_xml_is_refused(self):
        for mutate in (lambda text: '<!DOCTYPE x [<!ENTITY a "b">]>' + text, lambda text: text + "<"):
            with self.subTest():
                env = Env(self)
                env.rewrite_subset(mutate)
                with self.assertRaises(cap.Refusal):
                    cap.derive_input(env.root)

    def test_a_missing_or_wrong_manifest_entry_is_refused(self):
        env = Env(self)
        manifest = env.root / MANIFEST
        manifest.write_text(manifest.read_text(encoding="utf-8").replace("sample_id: dblp-real-prefix-subset-v2", "sample_id: other-sample", 1), encoding="utf-8")
        with self.assertRaises(cap.Refusal):
            cap.derive_input(env.root)
        env = Env(self)
        (env.root / MANIFEST).unlink()
        with self.assertRaises(cap.Refusal):
            cap.derive_input(env.root)

    def test_execution_with_a_changed_input_is_refused_before_any_network_use(self):
        env = Env(self)
        env.rewrite_subset(lambda text: text.replace(ORCID, OTHER_VALID))
        before = tree(env.root)
        code, out, err, transport = env.execute()
        self.assertEqual(cap.EXIT_REFUSED, code)
        self.assertEqual([], transport.calls)
        self.assertEqual(before, tree(env.root))
        self.assertFalse((env.root / "datasets/cache").exists())

    def test_the_input_never_comes_from_another_provider(self):
        source = SCRIPT.read_text(encoding="utf-8")
        self.assertIn('root.iter("author")', source)
        self.assertIn('element.get("orcid")', source)
        self.assertEqual(1, source.count("def derive_input"))


# ---------------------------------------------------------------------------------------------
# Safe defaults, the fail-hard mock, the execution flag
# ---------------------------------------------------------------------------------------------


class SafeDefaults(unittest.TestCase):
    def test_the_fail_hard_mock_is_active_and_stops_even_the_real_transport(self):
        with self.assertRaises(AssertionError):
            transport_module.http.client.HTTPSConnection("pub.orcid.org", 443, timeout=1).connect()
        # The real transport passes its own gates for the exact request and then hits the mock at connect time.
        with self.assertRaises(AssertionError):
            transport_module.HttpsTransport().request("GET", EXACT_URL, dict(cap.REQUEST_HEADERS), 15.0, 30.0)

    def test_default_and_dry_run_make_no_request_and_write_nothing(self):
        for argv in ([], ["--dry-run"]):
            with self.subTest(argv=argv):
                env = Env(self)
                before = tree(env.root)

                def factory():
                    raise AssertionError("the transport factory must not be called")

                out = io.StringIO()
                with contextlib.redirect_stdout(out):
                    code = cap.main(argv, repo_root=env.root, transport_factory=factory, clock=env.clock, now=env.now, script_path=SCRIPT)
                self.assertEqual(0, code)
                self.assertEqual(before, tree(env.root))
                self.assertIn("DRY RUN", out.getvalue())
                self.assertIn(EXACT_URL, out.getvalue())
                self.assertIn("All gates are clear.", out.getvalue())

    def test_the_flags_are_exclusive_and_abbreviations_or_extra_flags_are_refused(self):
        env = Env(self)
        code, out, err, transport = env.run(["--dry-run", "--execute-lookup"])
        self.assertEqual(cap.EXIT_USAGE, code)
        self.assertEqual([], transport.calls)
        for flag in ("--execute", "--exec", "--execute-capture", "--orcid", "--orcid-id", "--id", "--url", "--rows", "--allow-network"):
            with self.subTest(flag=flag):
                with contextlib.redirect_stderr(io.StringIO()):
                    with self.assertRaises(SystemExit) as caught:
                        cap.main([flag], repo_root=env.root, script_path=SCRIPT)
                self.assertEqual(2, caught.exception.code)
        self.assertEqual([], [p for p in tree(env.root) if "cache" in p])

    def test_the_only_options_are_the_two_documented_flags(self):
        out = io.StringIO()
        with contextlib.redirect_stdout(out):
            with self.assertRaises(SystemExit):
                cap.main(["--help"], script_path=SCRIPT)
        flags = set(re.findall(r"--[a-z-]+", out.getvalue()))
        self.assertEqual({"--help", "--dry-run", "--execute-lookup"}, flags)

    def test_a_clean_execution_succeeds_and_consumes_the_order(self):
        env = Env(self)
        order_before = (env.root / ORDER).read_bytes()
        self.assertIn("ISSUED_UNUSED", cap.order_state(env.root))
        code, out, err, transport = env.execute()
        self.assertEqual(cap.EXIT_OK, code, err)
        self.assertIn("OK_RECORDED", out)
        self.assertIn("CONSUMED", cap.order_state(env.root))
        self.assertEqual(order_before, (env.root / ORDER).read_bytes())
        self.assertEqual(["01-orcid-csv.body", "batch-record.json", "requests.jsonl"], sorted(p.name for p in (env.root / BATCH).iterdir()))

    def test_a_second_execution_is_refused_and_changes_nothing(self):
        env = Env(self)
        env.execute()
        before = {p: (env.root / p).read_bytes() for p in tree(env.root) if (env.root / p).is_file()}
        code, out, err, transport = env.execute()
        self.assertEqual(cap.EXIT_REFUSED, code)
        self.assertEqual([], transport.calls)
        self.assertIn("consumed", err)
        self.assertEqual(before, {p: (env.root / p).read_bytes() for p in tree(env.root) if (env.root / p).is_file()})

    def test_the_real_transport_is_built_only_after_the_gates_and_is_never_used_by_the_tests(self):
        built = cap.build_real_transport()
        self.assertTrue(built.is_real_network_transport)
        self.assertIsInstance(built, transport_module.HttpsTransport)
        env = Env(self)
        (env.root / POLICY).unlink()
        with mock.patch.object(cap, "build_real_transport", side_effect=AssertionError("built before the gates")):
            out, err = io.StringIO(), io.StringIO()
            with contextlib.redirect_stdout(out), contextlib.redirect_stderr(err):
                code = cap.main(["--execute-lookup"], repo_root=env.root, clock=env.clock, now=env.now, script_path=SCRIPT)
        self.assertEqual(cap.EXIT_REFUSED, code)


# ---------------------------------------------------------------------------------------------
# Refusal gates and ordering
# ---------------------------------------------------------------------------------------------


class Gates(unittest.TestCase):
    def assert_refused_cleanly(self, env, fragment=None):
        before = tree(env.root)
        code, out, err, transport = env.execute()
        self.assertEqual(cap.EXIT_REFUSED, code, err)
        self.assertEqual([], transport.calls)
        self.assertEqual(before, tree(env.root))
        if fragment:
            self.assertIn(fragment, err)

    def test_each_gate_refuses_before_any_network_use_or_directory_creation(self):
        def edit_order(env, key, value):
            path = env.root / ORDER
            text = path.read_text(encoding="utf-8")
            path.write_text(re.sub(rf"(?m)^{key}: .*$", f"{key}: {value}", text), encoding="utf-8")

        cases = {
            "order missing": (lambda e: (e.root / ORDER).unlink(), "order record is missing"),
            "policy missing": (lambda e: (e.root / POLICY).unlink(), "policy file is missing"),
            "work order missing": (lambda e: (e.root / WORK_ORDER).unlink(), "work-order file is missing"),
            "work order edited on disk": (lambda e: (e.root / WORK_ORDER).write_bytes((e.root / WORK_ORDER).read_bytes() + b"\n"), "work-order file on disk"),
            "policy edited after the order": (lambda e: (e.root / POLICY).write_bytes((e.root / POLICY).read_bytes() + b"\n"), "policy.sha256"),
            "order not issued": (lambda e: edit_order(e, "order_status", "CONSUMED"), "order_status"),
            "order wrong id": (lambda e: edit_order(e, "order_id", "other"), "order_id"),
            "order says the approve is verified": (lambda e: edit_order(e, "reviewer_approve_verified_by_this_record", "true"), "reviewer_approve_verified_by_this_record"),
            "order wrong iD": (lambda e: edit_order(e, "orcid_id", OTHER_VALID), "orcid_id"),
            "order wrong host": (lambda e: edit_order(e, "host", "api.crossref.org"), "host"),
            "ignore rule absent": (lambda e: (e.root / ".gitignore").write_text("*.pyc\n", encoding="utf-8"), ".gitignore"),
            "batch directory exists": (lambda e: (e.root / BATCH).mkdir(parents=True), "already exists"),
            "an earlier orcid-csv batch exists": (lambda e: (e.root / "datasets/cache/orcid-csv/earlier").mkdir(parents=True), "already exists under"),
            "manifest missing": (lambda e: (e.root / MANIFEST).unlink(), "manifest"),
        }
        for label, (mutate, fragment) in cases.items():
            with self.subTest(label=label):
                env = Env(self)
                mutate(env)
                self.assert_refused_cleanly(env, fragment)

    def test_the_work_order_hash_in_the_order_must_equal_the_constant(self):
        env = Env(self)
        path = env.root / ORDER
        path.write_text(path.read_text(encoding="utf-8").replace(cap.WORK_ORDER_SHA256, "1" * 64), encoding="utf-8")
        self.assert_refused_cleanly(env, "authorization_evidence.sha256")

    def test_a_symlinked_cache_root_is_refused(self):
        env = Env(self)
        elsewhere = Path(env._tmp.name) / "elsewhere"
        elsewhere.mkdir()
        (env.root / "datasets/cache").symlink_to(elsewhere, target_is_directory=True)
        code, out, err, transport = env.execute()
        self.assertEqual(cap.EXIT_REFUSED, code)
        self.assertEqual([], transport.calls)
        self.assertEqual([], list(elsewhere.iterdir()))

    def test_the_consumed_state_is_derived_from_the_batch_directory_only(self):
        env = Env(self)
        self.assertIn("ISSUED_UNUSED", cap.order_state(env.root))
        (env.root / BATCH).mkdir(parents=True)
        self.assertIn("CONSUMED_INTERRUPTED", cap.order_state(env.root))
        (env.root / BATCH / "batch-record.json").write_text("{}", encoding="utf-8")
        self.assertIn("CONSUMED (", cap.order_state(env.root))

    def test_an_internal_failure_after_the_request_leaves_a_consumed_batch(self):
        env = Env(self)
        with mock.patch.object(cap, "classify_csv", side_effect=RuntimeError("bug")):
            code, out, err, transport = env.execute()
        self.assertEqual(cap.EXIT_FAILED, code)
        self.assertEqual(1, len(transport.calls))
        self.assertEqual("FAILED_INTERNAL", env.batch_record()["status"])
        self.assertEqual("FAILED_INTERNAL", env.records()[0]["outcome"])
        code, out, err, transport = env.execute()
        self.assertEqual(cap.EXIT_REFUSED, code)
        self.assertEqual([], transport.calls)


# ---------------------------------------------------------------------------------------------
# One attempt only, no retry, no redirect
# ---------------------------------------------------------------------------------------------


class SingleAttempt(unittest.TestCase):
    def test_exactly_one_transport_call_for_every_kind_of_result(self):
        results = {
            "ok": csv_response(GOOD_ROW + "\n"),
            "429": FakeResponse(429, b"slow down", {"Retry-After": "5"}),
            "503": FakeResponse(503, b"x"),
            "302 with location": FakeResponse(302, b"", {"Location": "https://pub.orcid.org/elsewhere"}),
            "timeout": TimeoutError("timed out"),
            "network": OSError("boom"),
            "401": FakeResponse(401, b"x"),
        }
        for label, result in results.items():
            with self.subTest(label=label):
                env = Env(self)
                code, out, err, transport = env.execute(result)
                self.assertEqual(1, len(transport.calls))
                self.assertEqual(1, env.batch_record()["consumed"]["getAttempts"])
                self.assertEqual(1, len(env.records()))

    def test_a_redirect_is_not_followed_and_not_read(self):
        env = Env(self)
        response = FakeResponse(301, b"moved", {"Location": "https://example.invalid/"})
        code, out, err, transport = env.execute(response)
        self.assertEqual(cap.EXIT_STOPPED, code)
        self.assertEqual(1, len(transport.calls))
        self.assertEqual([], response.reads)
        self.assertEqual("HTTP_REDIRECT_NOT_FOLLOWED", env.records()[0]["outcome"])
        self.assertNotIn("location", env.records()[0]["responseHeaders"])

    def test_the_real_transport_refuses_a_second_request_even_after_a_failed_first(self):
        class Boom:
            made = 0

            def __init__(self, *args, **kwargs):
                Boom.made += 1

            def connect(self):
                raise OSError("synthetic connect failure")

            def close(self):
                pass

        transport = transport_module.HttpsTransport()
        headers = dict(cap.REQUEST_HEADERS)
        with mock.patch.object(transport_module.http.client, "HTTPSConnection", Boom):
            with self.assertRaises(OSError):
                transport.request("GET", EXACT_URL, headers, 15.0, 30.0)
            with self.assertRaises(transport_module.TransportRefused):
                transport.request("GET", EXACT_URL, headers, 15.0, 30.0)
        self.assertEqual(1, Boom.made)


# ---------------------------------------------------------------------------------------------
# Outcomes with synthetic CSV fixtures
# ---------------------------------------------------------------------------------------------


class Outcomes(unittest.TestCase):
    def outcome_of(self, result):
        env = Env(self)
        code, out, err, transport = env.execute(result)
        return env, code, env.records()[0]

    def test_ok_recorded_with_and_without_a_header_row(self):
        cases = {
            "header lf": (HEADER + "\n" + GOOD_ROW + "\n", True),
            "header crlf": (HEADER + "\r\n" + GOOD_ROW + "\r\n", True),
            "no header": (GOOD_ROW + "\n", False),
            "no header no trailing newline": (GOOD_ROW, False),
            "blank lines ignored": ("\n" + GOOD_ROW + "\n\n", False),
            "bom": ("﻿" + HEADER + "\n" + GOOD_ROW + "\n", True),
            "quoted names with a comma": (f'{ORCID},"Synthetic, Jr.",Person\n', False),
        }
        for label, (text, header) in cases.items():
            with self.subTest(label=label):
                env, code, record = self.outcome_of(csv_response(text))
                self.assertEqual(cap.EXIT_OK, code)
                self.assertEqual("OK_RECORDED", record["outcome"])
                self.assertIs(header, record["formatObserved"]["headerRowPresent"])
                self.assertEqual(3, record["formatObserved"]["columnCount"])
                self.assertEqual(1, record["formatObserved"]["dataRows"])
                self.assertEqual(ORCID, record["returnedFields"]["orcid"])
                self.assertEqual(["orcid", "given-names", "family-name"], record["returnedFieldNames"])
                self.assertTrue(record["bodyStored"])

    def test_content_type_parameters_are_accepted_but_only_text_csv(self):
        for content_type in ("text/csv", "text/csv;charset=UTF-8", "TEXT/CSV; charset=utf-8"):
            with self.subTest(content_type=content_type):
                env, code, record = self.outcome_of(FakeResponse(200, (GOOD_ROW + "\n").encode(), {"Content-Type": content_type}))
                self.assertEqual("OK_RECORDED", record["outcome"])

    def test_zero_data_rows_is_no_match(self):
        for label, text in (("empty", ""), ("header only", HEADER + "\n"), ("blank", "\n\n")):
            with self.subTest(label=label):
                env, code, record = self.outcome_of(csv_response(text))
                self.assertEqual(cap.EXIT_STOPPED, code)
                self.assertEqual("NO_MATCH", record["outcome"])
                self.assertEqual(0, record["formatObserved"]["dataRows"])
                self.assertIsNone(record["returnedFields"])
                self.assertTrue(record["bodyStored"])

    def test_more_than_one_row_or_a_different_id_is_ambiguous_or_unexpected(self):
        other = f"{OTHER_VALID},Other,Person"
        cases = {
            "two rows": HEADER + "\n" + GOOD_ROW + "\n" + other + "\n",
            "two identical rows": GOOD_ROW + "\n" + GOOD_ROW + "\n",
            "different id": HEADER + "\n" + other + "\n",
            "different id without header": other + "\n",
            "a different id first": other + "\n" + GOOD_ROW + "\n",
        }
        for label, text in cases.items():
            with self.subTest(label=label):
                env, code, record = self.outcome_of(csv_response(text))
                self.assertEqual(cap.EXIT_STOPPED, code)
                self.assertEqual("AMBIGUOUS_OR_UNEXPECTED_ID", record["outcome"])
                self.assertIsNone(record["returnedFields"])
                self.assertTrue(record["bodyStored"])

    def test_unsupported_formats_are_recorded_and_the_body_is_kept(self):
        cases = {
            "html with html type": FakeResponse(200, b"<html><body>Sign in</body></html>", {"Content-Type": "text/html"}),
            "html with csv type": csv_response("<html><body>Sign in</body></html>"),
            "json": FakeResponse(200, b'{"result": []}', {"Content-Type": "application/json"}),
            "no content type": FakeResponse(200, (GOOD_ROW + "\n").encode(), {}),
            "wrong columns two": csv_response(f"{ORCID},Synthetic\n"),
            "wrong columns four": csv_response(f"{ORCID},Synthetic,Person,Extra\n"),
            "header with an extra column": csv_response("orcid,given-names,family-name,email\n" + GOOD_ROW + ",x\n"),
            "other header": csv_response("id,first,last\n" + GOOD_ROW + "\n"),
            "other header only": csv_response("id,first,last\n"),
            "header names reordered": csv_response("family-name,given-names,orcid\n" + GOOD_ROW + "\n"),
            "not utf-8": csv_response(b"\xff\xfe" + GOOD_ROW.encode()),
            "url form of the id": csv_response("https://orcid.org/" + ORCID + ",Synthetic,Person\n"),
        }
        for label, result in cases.items():
            with self.subTest(label=label):
                env, code, record = self.outcome_of(result)
                self.assertEqual(cap.EXIT_STOPPED, code)
                self.assertEqual("UNSUPPORTED_FORMAT", record["outcome"], record["outcomeDetail"])
                self.assertIsNone(record["returnedFields"])
                self.assertTrue(record["bodyStored"])
                self.assertEqual(record["rawBodySha256"], sha_file(env.root / BATCH / "01-orcid-csv.body"))

    def test_error_statuses_are_recorded_their_bodies_are_not_read_and_nothing_is_stored(self):
        cases = {400: "HTTP_400", 401: "HTTP_401", 403: "HTTP_403", 429: "HTTP_429", 500: "HTTP_5XX", 503: "HTTP_5XX", 404: "HTTP_UNEXPECTED_STATUS", 204: "HTTP_UNEXPECTED_STATUS", 302: "HTTP_REDIRECT_NOT_FOLLOWED"}
        for status, outcome in cases.items():
            with self.subTest(status=status):
                response = FakeResponse(status, b"secret-looking error body", {"Content-Type": "text/plain", "Retry-After": "7"})
                env, code, record = self.outcome_of(response)
                self.assertEqual(cap.EXIT_STOPPED, code)
                self.assertEqual(outcome, record["outcome"])
                self.assertEqual([], response.reads)
                self.assertFalse(record["bodyRead"])
                self.assertFalse(record["bodyStored"])
                self.assertIsNone(record["rawBodySha256"])
                self.assertEqual(["batch-record.json", "requests.jsonl"], sorted(p.name for p in (env.root / BATCH).iterdir()))
                self.assertTrue(response.closed)

    def test_timeouts_and_network_errors(self):
        cases = {
            "connect timeout": (TimeoutError("timed out"), "TIMEOUT"),
            "os timeout text": (OSError("the read operation timed out"), "TIMEOUT"),
            "network": (OSError("connection reset"), "NETWORK_ERROR"),
            "refused by the transport": (transport_module.TransportRefused("no"), "NETWORK_ERROR"),
            "failure wrapper": (transport_module.TransportFailure("RemoteDisconnected"), "NETWORK_ERROR"),
        }
        for label, (error, outcome) in cases.items():
            with self.subTest(label=label):
                env, code, record = self.outcome_of(error)
                self.assertEqual(cap.EXIT_STOPPED, code)
                self.assertEqual(outcome, record["outcome"])
                self.assertFalse(record["bodyStored"])
                self.assertEqual(["batch-record.json", "requests.jsonl"], sorted(p.name for p in (env.root / BATCH).iterdir()))

    def test_a_read_that_times_out_or_fails_stores_nothing(self):
        for error, outcome in ((TimeoutError("timed out"), "TIMEOUT"), (OSError("reset"), "NETWORK_ERROR")):
            with self.subTest(outcome=outcome):
                response = csv_response(HEADER + "\n" + GOOD_ROW + "\n", read_error=error)
                env, code, record = self.outcome_of(response)
                self.assertEqual(outcome, record["outcome"])
                self.assertTrue(record["bodyRead"])
                self.assertFalse(record["bodyStored"])

    def test_a_truncated_body_is_a_network_error(self):
        body = (GOOD_ROW + "\n").encode()
        response = FakeResponse(200, body, {"Content-Type": "text/csv", "Content-Length": str(len(body) + 50)})
        env, code, record = self.outcome_of(response)
        self.assertEqual("NETWORK_ERROR", record["outcome"])
        self.assertEqual("TRUNCATED_BODY", record["outcomeDetail"])
        self.assertFalse(record["bodyStored"])

    def test_an_ok_run_exits_zero_and_every_other_outcome_exits_six(self):
        env = Env(self)
        self.assertEqual(0, env.execute()[0])
        env = Env(self)
        self.assertEqual(6, env.execute(FakeResponse(503, b""))[0])


# ---------------------------------------------------------------------------------------------
# Body-byte allowance, enforced before each read
# ---------------------------------------------------------------------------------------------


class BodyAllowance(unittest.TestCase):
    def run_body(self, response):
        env = Env(self)
        code, out, err, transport = env.execute(response)
        return env, code, env.records()[0]

    def test_every_read_asks_for_no_more_than_the_remaining_allowance(self):
        body = b"x" * 200000
        response = FakeResponse(200, body, CSV)
        env, code, record = self.run_body(response)
        self.assertTrue(all(0 < n <= cap.READ_CHUNK_BYTES for n in response.reads), response.reads)
        delivered = 0
        for n in response.reads:
            self.assertLessEqual(n, cap.MAX_BODY_BYTES - delivered)
            delivered += min(n, len(body) - delivered)
        self.assertEqual(200000, record["bodyBytesCounted"])
        self.assertEqual("UNSUPPORTED_FORMAT", record["outcome"])
        self.assertTrue(record["bodyStored"])

    def test_the_last_read_is_cut_to_the_remaining_allowance(self):
        response = FakeResponse(200, b"y" * 262144, dict(CSV, **{"Content-Length": "262144"}))
        env, code, record = self.run_body(response)
        self.assertLessEqual(sum(response.reads), 262144)
        self.assertTrue(all(0 < n <= cap.READ_CHUNK_BYTES for n in response.reads))
        self.assertEqual(262144, record["bodyBytesCounted"])
        self.assertEqual(262144, record["rawBodyByteLength"])
        self.assertTrue(record["bodyStored"])

    def test_a_body_over_the_declared_limit_is_refused_without_reading(self):
        response = FakeResponse(200, b"z" * 10, dict(CSV, **{"Content-Length": "262145"}))
        env, code, record = self.run_body(response)
        self.assertEqual("BODY_LIMIT", record["outcome"])
        self.assertEqual([], response.reads)
        self.assertFalse(record["bodyStored"])
        self.assertEqual(0, record["bodyBytesCounted"])

    def test_an_undeclared_body_over_the_limit_never_reads_past_the_allowance(self):
        response = FakeResponse(200, b"w" * 400000, CSV, no_length=True)
        env, code, record = self.run_body(response)
        self.assertEqual("BODY_LIMIT", record["outcome"])
        self.assertLessEqual(sum(response.reads), 262144)
        self.assertLessEqual(record["bodyBytesCounted"], 262144)
        self.assertFalse(record["bodyStored"])
        self.assertEqual(["batch-record.json", "requests.jsonl"], sorted(p.name for p in (env.root / BATCH).iterdir()))

    def test_an_undeclared_body_that_exactly_fills_the_allowance_is_treated_as_over(self):
        response = FakeResponse(200, b"v" * 262144, CSV, no_length=True)
        env, code, record = self.run_body(response)
        self.assertEqual("BODY_LIMIT", record["outcome"])
        self.assertEqual(262144, record["bodyBytesCounted"])
        self.assertFalse(record["bodyStored"])

    def test_an_over_delivering_transport_is_caught_and_counted(self):
        response = FakeResponse(200, b"u" * 300000, CSV, over_deliver=True, no_length=True)
        env, code, record = self.run_body(response)
        self.assertEqual("BODY_LIMIT", record["outcome"])
        self.assertEqual(300000, record["bodyBytesCounted"])
        self.assertFalse(record["bodyStored"])
        self.assertEqual(65536, response.reads[0])

    def test_the_real_response_wrapper_caps_each_read_and_flags_an_over_delivery(self):
        class FakeHttpResponse:
            status = 200

            def __init__(self, data):
                self.data = data

            def getheaders(self):
                return [("Content-Type", "text/csv")]

            def read(self, size):
                return self.data

        class Conn:
            closed = False

            def close(self):
                self.closed = True

        wrapper = transport_module.HttpsResponse(Conn(), FakeHttpResponse(b"abc"))
        self.assertEqual(b"abc", wrapper.read(10))
        with self.assertRaises(ValueError):
            wrapper.read(0)
        with self.assertRaises(ValueError):
            wrapper.read(True)
        over = transport_module.HttpsResponse(Conn(), FakeHttpResponse(b"abcdef"))
        with self.assertRaises(transport_module.OversizedRead) as caught:
            over.read(4)
        self.assertEqual(b"abcd", caught.exception.partial)
        self.assertEqual({"content-type": "text/csv"}, over.headers)

    def test_a_per_request_deadline_stops_a_slow_read(self):
        env = Env(self)

        class SlowResponse(FakeResponse):
            def read(self, size):
                env.clock.t += 40.0
                return super().read(size)

        body = b"q" * 150000
        response = SlowResponse(200, body, dict(CSV, **{"Content-Length": str(len(body))}))
        code, out, err, transport = env.execute(response)
        self.assertEqual("TIMEOUT", env.records()[0]["outcome"])
        self.assertFalse(env.records()[0]["bodyStored"])


# ---------------------------------------------------------------------------------------------
# The real transport: refusals before connecting, and the connection it makes
# ---------------------------------------------------------------------------------------------


class RealTransport(unittest.TestCase):
    def refusals(self):
        good = EXACT_URL
        headers = dict(cap.REQUEST_HEADERS)
        return (
            ("POST", good, headers, 15.0, 30.0),
            ("GET", good.replace("pub.orcid.org", "api.orcid.org"), headers, 15.0, 30.0),
            ("GET", good.replace("pub.orcid.org", "pub.orcid.org.evil.example"), headers, 15.0, 30.0),
            ("GET", good.replace("https://", "http://"), headers, 15.0, 30.0),
            ("GET", good.replace("pub.orcid.org", "pub.orcid.org:8443"), headers, 15.0, 30.0),
            ("GET", good.replace(ORCID, OTHER_VALID), headers, 15.0, 30.0),
            ("GET", good.replace("rows=1", "rows=2"), headers, 15.0, 30.0),
            ("GET", good + "&start=1", headers, 15.0, 30.0),
            ("GET", good + "&mailto=x", headers, 15.0, 30.0),
            ("GET", good.replace("orcid,given-names,family-name", "orcid,given-names,family-name,email"), headers, 15.0, 30.0),
            ("GET", good.replace("q=orcid:" + ORCID, "q=family-name:Person"), headers, 15.0, 30.0),
            ("GET", good.replace("/v3.0/", "/v3.0/0000-0002-3950-3209/"), headers, 15.0, 30.0),
            ("GET", good.replace("pub.orcid.org", "api.crossref.org"), headers, 15.0, 30.0),
            ("GET", good.replace("pub.orcid.org", "api.openalex.org"), headers, 15.0, 30.0),
            ("GET", None, headers, 15.0, 30.0),
            ("GET", good, dict(headers, Cookie="a=b"), 15.0, 30.0),
            ("GET", good, dict(headers, Authorization="Bearer x"), 15.0, 30.0),
            ("GET", good, dict(headers, Accept="application/json"), 15.0, 30.0),
            ("GET", good, dict(headers, **{"Accept-Encoding": "gzip"}), 15.0, 30.0),
            ("GET", good, {"Accept": "text/csv"}, 15.0, 30.0),
            ("GET", good, headers, float("inf"), 30.0),
            ("GET", good, headers, 15.0, 0),
            ("GET", good, headers, None, 30.0),
            ("GET", good, headers, True, 30.0),
        )

    def test_refusals_happen_before_any_connection_object_is_made(self):
        class Counting:
            made = 0

            def __init__(self, *args, **kwargs):
                Counting.made += 1

        with mock.patch.object(transport_module.http.client, "HTTPSConnection", Counting):
            for case in self.refusals():
                with self.subTest(case=str(case[1])[:90]):
                    transport = transport_module.HttpsTransport()
                    with self.assertRaises(transport_module.TransportRefused):
                        transport.request(*case)
        self.assertEqual(0, Counting.made)

    def test_a_valid_request_connects_to_the_one_host_with_verification_and_sends_the_exact_target(self):
        events = {}

        class FakeSock:
            def settimeout(self, value):
                events["read_timeout"] = value

        class FakeHttpResponse:
            status = 200

            def getheaders(self):
                return [("Content-Type", "text/csv")]

            def read(self, size):
                return b""

        class Conn:
            def __init__(self, host, port, timeout=None, context=None):
                events["init"] = (host, port, timeout, context.verify_mode, context.check_hostname)
                self.sock = FakeSock()

            def connect(self):
                events["connect"] = True

            def request(self, method, target, headers=None):
                events["request"] = (method, target, dict(headers))

            def getresponse(self):
                return FakeHttpResponse()

            def close(self):
                events["closed"] = True

        with mock.patch.object(transport_module.http.client, "HTTPSConnection", Conn):
            response = transport_module.HttpsTransport().request("GET", EXACT_URL, dict(cap.REQUEST_HEADERS), 15.0, 30.0)
        host, port, timeout, verify_mode, check_hostname = events["init"]
        self.assertEqual(("pub.orcid.org", 443, 15.0), (host, port, timeout))
        self.assertEqual(transport_module.ssl.CERT_REQUIRED, verify_mode)
        self.assertTrue(check_hostname)
        self.assertEqual(30.0, events["read_timeout"])
        method, target, sent = events["request"]
        self.assertEqual(("GET", EXACT_TARGET), (method, target))
        self.assertEqual(
            {"Accept": "text/csv", "Accept-Encoding": "identity", "User-Agent": cap.REQUEST_HEADERS["User-Agent"], "Host": "pub.orcid.org", "Connection": "close"},
            sent,
        )
        self.assertEqual(200, response.status)

    def test_the_transport_source_enables_verification_and_pins_one_host(self):
        source = TRANSPORT_FILE.read_text(encoding="utf-8")
        self.assertIn("ssl.create_default_context()", source)
        self.assertIn("CERT_REQUIRED", source)
        for text in ("_create_unverified_context", "cert_none", "check_hostname = false", "follow_redirects", "allow_redirects", "crossref", "openalex", "getenv", "environ"):
            self.assertNotIn(text, source.lower())
        self.assertLessEqual(set(re.findall(r"https?://([A-Za-z0-9.-]+)", source)), {"pub.orcid.org"})


# ---------------------------------------------------------------------------------------------
# Provenance, header whitelist and statements
# ---------------------------------------------------------------------------------------------


class Provenance(unittest.TestCase):
    def test_the_request_record_and_batch_record_carry_the_required_provenance(self):
        env = Env(self)
        headers = {
            "Content-Type": "text/csv;charset=UTF-8",
            "Date": "Mon, 02 Nov 2026 12:00:00 GMT",
            "ETag": "abc",
            "Set-Cookie": "session=SECRETVALUE; Path=/",
            "Authorization": "Bearer SECRETVALUE",
            "X-Rate-Limit-Remaining": "11",
            "X-RateLimit-Limit": "12",
            "X-Unlisted": "no",
            "Server": "synthetic",
            "Retry-After": "3",
        }
        body = (HEADER + "\n" + GOOD_ROW + "\n").encode()
        code, out, err, transport = env.execute(FakeResponse(200, body, headers))
        self.assertEqual(0, code, err)
        record = env.records()[0]
        batch = env.batch_record()
        self.assertEqual("orcid", record["provider"])
        self.assertEqual(ORCID, record["requestOrcidId"])
        self.assertEqual(EXACT_URL, record["url"])
        self.assertEqual({"q": f"orcid:{ORCID}", "rows": "1", "fl": "orcid,given-names,family-name"}, record["requestParams"])
        self.assertRegex(record["retrievedAt"], r"^2026-11-02T12:00:\d\dZ$")
        self.assertEqual(200, record["httpStatus"])
        self.assertEqual(len(body), record["rawBodyByteLength"])
        self.assertEqual(sha(body), record["rawBodySha256"])
        self.assertEqual("text/csv;charset=UTF-8", record["contentType"])
        self.assertEqual({"headerRowPresent": True, "columnCount": 3, "dataRows": 1}, record["formatObserved"])
        self.assertEqual(["orcid", "given-names", "family-name"], record["returnedFieldNames"])
        self.assertEqual("Synthetic", record["returnedFields"]["given-names"])
        self.assertEqual("OK_RECORDED", batch["outcome"])
        self.assertEqual(sha_file(SCRIPT), batch["scriptSha256"])
        self.assertEqual(sha_file(REAL / POLICY), batch["policySha256"])
        self.assertEqual(sha_file(TRANSPORT_FILE), batch["transportModuleSha256"])
        self.assertEqual("orcid-csv-2026-11-02", batch["orderId"])
        self.assertEqual({"path": WORK_ORDER, "sha256": cap.WORK_ORDER_SHA256}, batch["workOrder"])
        self.assertEqual({"getAttempts": 1, "bodyBytes": len(body)}, batch["consumed"])
        self.assertEqual(ORCID, batch["inputDerivation"]["derivedOrcidIds"][0])
        self.assertEqual(sha((env.root / BATCH / "requests.jsonl").read_bytes()), batch["requestsJsonl"]["sha256"])
        self.assertEqual([{"file": "01-orcid-csv.body", "bytes": len(body), "sha256": sha(body)}], batch["bodyFiles"])
        self.assertEqual(body, (env.root / BATCH / "01-orcid-csv.body").read_bytes())
        self.assertEqual(262144, batch["bounds"]["maxBodyBytes"])

    def test_only_whitelisted_response_headers_are_retained_and_no_secret_is_written(self):
        env = Env(self)
        headers = {
            "Content-Type": "text/csv", "Date": "d", "ETag": "e", "Last-Modified": "m", "Retry-After": "3",
            "Set-Cookie": "session=SECRETVALUE", "Authorization": "Bearer SECRETVALUE", "X-RateLimit-Limit": "12",
            "X-Rate-Limit-Remaining": "11", "X-Other": "no", "Server": "s", "Cookie": "SECRETVALUE", "Proxy-Authorization": "SECRETVALUE",
        }
        env.execute(FakeResponse(200, (GOOD_ROW + "\n").encode(), headers))
        kept = env.records()[0]["responseHeaders"]
        self.assertEqual(
            {"content-type", "date", "etag", "last-modified", "retry-after", "x-ratelimit-limit", "x-rate-limit-remaining", "content-length"},
            set(kept),
        )
        for path in (env.root / BATCH).iterdir():
            self.assertNotIn(b"SECRETVALUE", path.read_bytes())
        self.assertEqual({}, cap.retained_headers({"Set-Cookie": "x", "Authorization": "y", "Cookie": "z"}))
        self.assertEqual({}, cap.retained_headers(None))

    def test_statements_cover_every_required_label(self):
        env = Env(self)
        env.execute()
        joined = " | ".join(env.batch_record()["statements"])
        for text in (
            "LIVE_API", "not a bulk release", "no release or snapshot attribution", "not DBLP-derived",
            "public-registry fields from a CSV search", "NOT an authenticated identity", "NOT a researcher-match verdict",
            "Anonymous and Public APIs", "limited non-commercial use", "NO caching or storage clause was found",
            "not TCP or TLS", "unused requests are not reusable permission",
        ):
            self.assertIn(text, joined)

    def test_the_printed_output_carries_no_returned_name(self):
        env = Env(self)
        code, out, err, transport = env.execute()
        for text in ("Synthetic", "Person"):
            self.assertNotIn(text, out + err)

    def test_the_requests_record_has_exactly_one_line(self):
        env = Env(self)
        env.execute()
        self.assertEqual(1, len((env.root / BATCH / "requests.jsonl").read_text(encoding="utf-8").splitlines()))


# ---------------------------------------------------------------------------------------------
# No other provider path
# ---------------------------------------------------------------------------------------------


class NoOtherProvider(unittest.TestCase):
    def test_neither_source_file_names_another_provider_host_or_url(self):
        for path in (SCRIPT, TRANSPORT_FILE):
            with self.subTest(path=path.name):
                source = path.read_text(encoding="utf-8")
                self.assertNotIn("api.openalex.org", source)
                self.assertNotIn("api.crossref.org", source)
                self.assertNotIn("api.orcid.org", source)
                self.assertNotIn("sandbox.orcid.org", source)
                self.assertLessEqual(set(re.findall(r"https?://([A-Za-z0-9.-]+)", source)), {"pub.orcid.org"})

    def test_the_script_has_no_provider_parameter_and_no_other_request_builder(self):
        for name in ("build_request", "make_plan", "validate_plan", "PROVIDERS", "OPENALEX", "CROSSREF", "HOSTS", "TEMPLATES"):
            self.assertFalse(hasattr(cap, name), name)
        self.assertEqual({"pub.orcid.org"}, {cap.HOST})

    def test_the_script_does_not_import_the_api_pilot_modules(self):
        source = SCRIPT.read_text(encoding="utf-8")
        for text in ("capture_api_pilot", "api_pilot_transport", "export_api_pilot_samples", "dblp_http_transport"):
            self.assertNotIn(text, source)

    def test_the_default_suite_does_not_depend_on_the_real_cache(self):
        source = Path(__file__).read_text(encoding="utf-8")
        self.assertNotRegex(source, r"(?<![A-Za-z_])(?:REPO_)?ROOT\s*/\s*[\"']datasets/cache")
        self.assertNotRegex(source, r"(?<![A-Za-z_])REAL\s*/\s*BATCH")


# ---------------------------------------------------------------------------------------------
# Manifest and validator
# ---------------------------------------------------------------------------------------------


def lookup_of(doc):
    return doc["orcid_csv_lookups"][0]


def codes(doc):
    return validate(doc).codes


def lookup_codes(doc):
    return {code for code in codes(doc) if code.startswith("ORCID_LOOKUP")}


def executed(doc):
    entry = lookup_of(doc)
    entry["lookup_state"] = "EXECUTED"
    entry["batch_record"] = {"path": BATCH + "/batch-record.json", "sha256": "a" * 64}
    entry["execution"] = {
        "started_at": "2026-11-02T12:00:00Z",
        "finished_at": "2026-11-02T12:00:02Z",
        "consumed_state": "CONSUMED",
        "get_attempts": 1,
        "body_bytes": 60,
        "outcome": "OK_RECORDED",
        "script_sha256": "b" * 64,
        "transport_sha256": "c" * 64,
        "requests_jsonl_sha256": "d" * 64,
        "body_bytes_unit": "application-level HTTP body bytes returned by read(n) calls, not TCP or TLS traffic",
    }
    return doc


class ManifestAndValidator(unittest.TestCase):
    def test_the_real_manifest_registers_the_executed_lookup_and_validates(self):
        doc = real_manifest()
        result = validate(doc)
        self.assertTrue(result.structural_pass, [str(i) for i in result.issues])
        self.assertEqual(set(), lookup_codes(doc))
        entry = lookup_of(doc)
        self.assertEqual(1, len(doc["orcid_csv_lookups"]))
        self.assertEqual("EXECUTED", entry["lookup_state"])
        self.assertEqual("LIVE_API", entry["mode"])
        self.assertEqual(ORCID, entry["orcid_id"])
        self.assertEqual(EXACT_URL, entry["request"]["url"])
        self.assertEqual(1, entry["bounds"]["max_get_attempts"])
        self.assertEqual(262144, entry["bounds"]["max_body_bytes"])
        for flag in vm.ORCID_LOOKUP_FALSE_FLAGS:
            self.assertIs(False, entry[flag])
        self.assertEqual("e983428fd489c496dad9f52aecb46731faac47bafa2943a6930374761af417a4", entry["batch_record"]["sha256"])
        self.assertEqual("CONSUMED", entry["execution"]["consumed_state"])
        self.assertEqual((1, 63, "OK_RECORDED", 200), tuple(entry["execution"][k] for k in ("get_attempts", "body_bytes", "outcome", "http_status")))

    def test_dec3_and_the_blocked_rules_are_intact_and_no_route_is_ready(self):
        doc = real_manifest()
        decision = doc["human_decisions"]["DEC-3-ORCID-SAMPLE-ROUTE"]
        self.assertEqual("DECIDED_BATCH_SCOPE_ONLY", decision["status"])  # Phase 4K; clears nothing
        self.assertIn("exactly ONE public CSV-search lookup", decision["statement"])
        self.assertIn("HAS RUN once", decision["statement"])
        self.assertNotIn("has NOT run", decision["statement"])
        self.assertIn("does not confirm ORCID access generally", decision["statement"])
        self.assertEqual("BLOCKED", decision["scoped_choice"]["access_state"])
        self.assertIn(ORCID, decision["scoped_choice"]["single_lookup"])
        batch = doc["api_capture_batches"][0]
        self.assertEqual("BLOCKED", batch["orcid"]["state"])
        self.assertEqual({"state": "BLOCKED", "attempted": 0}, batch["execution"]["providers"]["orcid"])
        readiness = validate(doc).readiness
        self.assertEqual({"BLOCKED"}, {item.state for item in readiness.values()})
        self.assertNotIn("orcid", batch["providers"])
        self.assertEqual([], doc["datasets"]["orcid"]["locally_acquired_artifacts"])

    def test_the_key_is_optional_and_a_non_list_is_rejected(self):
        doc = real_manifest()
        del doc["orcid_csv_lookups"]
        self.assertEqual(set(), lookup_codes(doc))
        doc["orcid_csv_lookups"] = {"id": "x"}
        self.assertIn("WRONG_TYPE", codes(doc))
        doc["orcid_csv_lookups"] = ["x"]
        self.assertIn("WRONG_TYPE", codes(doc))

    def test_rejections(self):
        def second_entry(doc):
            clone = copy.deepcopy(lookup_of(doc))
            clone["id"] = "orcid-csv-2026-11-03-b1"
            doc["orcid_csv_lookups"].append(clone)

        cases = (
            ("a second lookup record", second_entry, "ORCID_LOOKUP_SECOND_REQUEST"),
            ("two attempts", lambda d: lookup_of(d)["bounds"].update(max_get_attempts=2), "ORCID_LOOKUP_SECOND_REQUEST"),
            ("wrong host", lambda d: lookup_of(d)["request"].update(host="api.orcid.org"), "ORCID_LOOKUP_BAD_HOST"),
            ("wrong url host", lambda d: lookup_of(d)["request"].update(url=EXACT_URL.replace("pub.orcid.org", "api.crossref.org")), "ORCID_LOOKUP_BAD_HOST"),
            ("http url", lambda d: lookup_of(d)["request"].update(url=EXACT_URL.replace("https:", "http:")), "ORCID_LOOKUP_BAD_HOST"),
            ("authorization header", lambda d: lookup_of(d)["request"]["headers"].update(Authorization="Bearer x"), "ORCID_LOOKUP_CREDENTIALS"),
            ("cookie header", lambda d: lookup_of(d)["request"]["headers"].update(Cookie="a=b"), "ORCID_LOOKUP_CREDENTIALS"),
            ("token field", lambda d: lookup_of(d)["request"].update(token="x"), "ORCID_LOOKUP_CREDENTIALS"),
            ("credentials true", lambda d: lookup_of(d)["bounds"].update(credentials=True), "ORCID_LOOKUP_CREDENTIALS"),
            ("cookies true", lambda d: lookup_of(d)["bounds"].update(cookies=True), "ORCID_LOOKUP_CREDENTIALS"),
            ("rows two", lambda d: lookup_of(d)["request"]["params"].update(rows="2"), "ORCID_LOOKUP_ROWS"),
            ("rows integer", lambda d: lookup_of(d)["request"]["params"].update(rows=1), "ORCID_LOOKUP_ROWS"),
            ("extra field", lambda d: lookup_of(d)["request"]["params"].update(fl="orcid,given-names,family-name,email"), "ORCID_LOOKUP_EXTRA_FIELDS"),
            ("fewer fields", lambda d: lookup_of(d)["request"]["params"].update(fl="orcid"), "ORCID_LOOKUP_EXTRA_FIELDS"),
            ("name query", lambda d: lookup_of(d)["request"]["params"].update(q="family-name:Person"), "ORCID_LOOKUP_BAD_QUERY"),
            ("affiliation query", lambda d: lookup_of(d)["request"]["params"].update(q="affiliation-org-name:ORCID"), "ORCID_LOOKUP_BAD_QUERY"),
            ("extra parameter", lambda d: lookup_of(d)["request"]["params"].update(start="1"), "ORCID_LOOKUP_BAD_QUERY"),
            ("other iD in the query", lambda d: lookup_of(d)["request"]["params"].update(q=f"orcid:{OTHER_VALID}"), "ORCID_LOOKUP_OTHER_ID"),
            ("other iD", lambda d: lookup_of(d).update(orcid_id=OTHER_VALID), "ORCID_LOOKUP_OTHER_ID"),
            ("url differs", lambda d: lookup_of(d)["request"].update(url=EXACT_URL + "&start=1"), "ORCID_LOOKUP_BAD_REQUEST"),
            ("accept json", lambda d: lookup_of(d)["request"]["headers"].update(Accept="application/json"), "ORCID_LOOKUP_BAD_REQUEST"),
            ("over-ceiling bytes", lambda d: lookup_of(d)["bounds"].update(max_body_bytes=262145), "ORCID_LOOKUP_OVER_CEILING"),
            ("redirects on", lambda d: lookup_of(d)["bounds"].update(follow_redirects=True), "API_BATCH_BOUND_MISSING"),
            ("retries on", lambda d: lookup_of(d)["bounds"].update(retries=1), "API_BATCH_BOUND_MISSING"),
            ("missing order hash", lambda d: lookup_of(d)["order"].pop("sha256"), "MALFORMED_INTEGRITY"),
            ("missing policy hash", lambda d: lookup_of(d)["policy"].pop("sha256"), "MALFORMED_INTEGRITY"),
            ("missing order", lambda d: lookup_of(d).pop("order"), "MISSING_FIELD"),
            ("missing policy", lambda d: lookup_of(d).pop("policy"), "MISSING_FIELD"),
            ("missing work order", lambda d: lookup_of(d).pop("work_order"), "MISSING_FIELD"),
            ("order hash wrong", lambda d: lookup_of(d)["order"].update(sha256="1" * 64), "ORCID_LOOKUP_HASH_MISMATCH"),
            ("policy hash wrong", lambda d: lookup_of(d)["policy"].update(sha256="1" * 64), "ORCID_LOOKUP_HASH_MISMATCH"),
            ("consumed dblp order", lambda d: lookup_of(d)["order"].update(path="datasets/acquisition-orders/dblp-2026-10-03.yaml"), "ORCID_LOOKUP_BAD_ORDER"),
            ("consumed 3H order", lambda d: lookup_of(d)["order"].update(path="datasets/acquisition-orders/api-pilot-2026-11-02.yaml"), "ORCID_LOOKUP_BAD_ORDER"),
            ("dblp derived", lambda d: lookup_of(d).update(dblp_derived=True), "ORCID_LOOKUP_DBLP_DERIVED"),
            ("counts as dblp traffic", lambda d: lookup_of(d).update(counts_as_dblp_acquisition_traffic=True), "ORCID_LOOKUP_DBLP_DERIVED"),
            ("counts against stage limits", lambda d: lookup_of(d).update(counts_against_stage_authorized_limits=True), "ORCID_LOOKUP_BAD_LABEL"),
            ("claims an authenticated identity", lambda d: lookup_of(d).update(is_authenticated_identity=True), "ORCID_LOOKUP_BAD_LABEL"),
            ("claims a match verdict", lambda d: lookup_of(d).update(is_researcher_match_verdict=True), "ORCID_LOOKUP_BAD_LABEL"),
            ("label missing", lambda d: lookup_of(d).pop("is_researcher_match_verdict"), "MISSING_FIELD"),
            ("bulk mode", lambda d: lookup_of(d).update(mode="BULK_EXTRACT"), "ORCID_LOOKUP_BAD_MODE"),
            ("another provider", lambda d: lookup_of(d).update(source="crossref"), "ORCID_LOOKUP_BAD_SOURCE"),
            ("caching clause claimed", lambda d: lookup_of(d)["terms"].update(caching_clause_found=True), "ORCID_LOOKUP_BAD_LABEL"),
            ("unregistered input", lambda d: lookup_of(d)["input"].update(sample_id="other"), "ORCID_LOOKUP_UNREGISTERED_INPUT"),
            ("release key", lambda d: lookup_of(d).update(release_id="x"), "ORCID_LOOKUP_RELEASE_ATTRIBUTION"),
            ("snapshot value", lambda d: lookup_of(d).update(note="stored under snapshot=2026-10-14"), "ORCID_LOOKUP_RELEASE_ATTRIBUTION"),
            ("dblp release value", lambda d: lookup_of(d)["statements"].append("from 10.4230/dblp.xml.2026-10-03"), "ORCID_LOOKUP_RELEASE_ATTRIBUTION"),
            ("unknown key", lambda d: lookup_of(d).update(extra=1), "ORCID_LOOKUP_UNKNOWN_KEY"),
            ("bad id", lambda d: lookup_of(d).update(id="lookup-1"), "ORCID_LOOKUP_BAD_ID"),
            ("bad state", lambda d: lookup_of(d).update(lookup_state="CONSUMED"), "ORCID_LOOKUP_BAD_STATE"),
            ("planned with an execution block", lambda d: lookup_of(d).update(execution={"outcome": "OK_RECORDED"}), "ORCID_LOOKUP_BAD_STATE"),
            ("documentation gaps removed", lambda d: lookup_of(d).pop("documentation_gaps"), "MISSING_FIELD"),
        )
        for label, mutate, code in cases:
            with self.subTest(label=label, code=code):
                doc = real_manifest()
                mutate(doc)
                self.assertIn(code, codes(doc))

    def test_an_executed_lookup_is_accepted_only_with_its_record_and_a_well_formed_outcome(self):
        doc = executed(real_manifest())
        self.assertEqual(set(), lookup_codes(doc))
        doc = executed(real_manifest())
        del lookup_of(doc)["execution"]
        self.assertIn("ORCID_LOOKUP_EXECUTION_MISSING", codes(doc))
        doc = executed(real_manifest())
        del lookup_of(doc)["batch_record"]
        self.assertIn("MISSING_FIELD", codes(doc))
        cases = (
            (lambda e: e.update(get_attempts=2), "ORCID_LOOKUP_SECOND_REQUEST"),
            (lambda e: e.update(body_bytes=262145), "ORCID_LOOKUP_OVER_CEILING"),
            (lambda e: e.update(consumed_state="OPEN"), "ORCID_LOOKUP_BAD_STATE"),
            (lambda e: e.update(outcome="RESOLVED"), "ORCID_LOOKUP_BAD_STATE"),
            (lambda e: e.update(script_sha256="xyz"), "MALFORMED_INTEGRITY"),
            (lambda e: e.update(finished_at="yesterday"), "BAD_EVIDENCE"),
            (lambda e: e.update(unknown=1), "ORCID_LOOKUP_UNKNOWN_KEY"),
            (lambda e: e.pop("body_bytes_unit"), "MISSING_FIELD"),
        )
        for index, (mutate, code) in enumerate(cases):
            with self.subTest(index=index, code=code):
                doc = executed(real_manifest())
                mutate(lookup_of(doc)["execution"])
                self.assertIn(code, codes(doc))

    def test_the_api_capture_batch_rules_still_keep_orcid_blocked(self):
        doc = real_manifest()
        doc["api_capture_batches"][0]["providers"]["orcid"] = {"host": "pub.orcid.org", "endpoint_template": "https://pub.orcid.org/v3.0/csv-search/", "select": ["orcid"], "planned_requests": 1}
        self.assertIn("API_BATCH_ORCID_REQUESTED", codes(doc))
        doc = real_manifest()
        doc["api_capture_batches"][0]["orcid"]["state"] = "READY"
        self.assertIn("API_BATCH_ORCID_NOT_BLOCKED", codes(doc))

    def test_manifest_stale_wording_is_narrowed_without_marking_a_bulk_snapshot_acquired(self):
        doc = real_manifest()
        for source in ("openalex", "crossref"):
            size = doc["datasets"][source]["observed_downloaded_size"]
            self.assertEqual("PENDING_ACQUISITION", size["status"])
            self.assertIn("NO bulk snapshot or release was acquired", size["next_step"])
            self.assertNotIn("Nothing has been downloaded", size["next_step"])
            self.assertEqual([], doc["datasets"][source]["locally_acquired_artifacts"])
        self.assertNotIn("Nothing has been downloaded", doc["datasets"]["orcid"]["observed_downloaded_size"]["next_step"])


if __name__ == "__main__":
    unittest.main()
