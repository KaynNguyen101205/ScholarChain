"""Phase 4G A1: the Crossref DOI-cohort capture tooling, tested with fake transports only (no socket, no real cache).

Maps to docs/agent-runs/phase-04/next-slice-4g/08-review-and-final-decisions.md (08) H-CR-2..4 and H-CR-9, the 06 section 14 and
07 section 1 fake-transport cases, and the human's three pre-execution clarifications in docs/agent-runs/phase-04/phase-4g/00-order.txt:
(a) error stops, (b) byte allowances before every read, (c) the exclusive attempt marker. A module-level fail-hard mock makes any
real connection or name resolution raise AssertionError.
"""
import _egress_guard  # noqa: F401  (first statement: the runtime egress guard, _egress_guard/__init__.py)
import contextlib
import hashlib
import io
import json
import os
import subprocess
import sys
import unittest
from pathlib import Path
from unittest import mock

import crossref_cohort_fixtures as fx
from crossref_cohort_fixtures import (
    BATCH, COHORT, FakeClock, FakeResponse, FakeTransport, Workspace, envelope, item, ok_response, run_execute, run_finalize, run_main,
)
from dataset_test_support import vm

import capture_crossref_cohort as cap
import crossref_cohort_transport as transport_module

_PATCHERS: list = []


def setUpModule():
    _PATCHERS.extend(fx.start_network_guard())
    # fsync is durability only. It is stubbed here to keep these many runs fast; Durability below proves it is called.
    fsync = mock.patch("os.fsync", lambda descriptor: None)
    fsync.start()
    _PATCHERS.append(fsync)


def tearDownModule():
    fx.stop_network_guard(_PATCHERS)


class WorkspaceCase(unittest.TestCase):
    def setUp(self):
        self.ws = Workspace()
        self.addCleanup(self.ws.close)

    def execute(self, transport, clock=None):
        return run_execute(self.ws, transport, clock)

    def finalize(self):
        return run_finalize(self.ws)

    def assert_identity(self, accounting=None):
        accounting = accounting or fx.meta(self.ws)["accounting"]
        self.assertEqual(33, sum(accounting[key] for key in vm.CR_ACCOUNTING_KEYS))
        self.assertEqual(33, accounting["total"])
        self.assertIn(accounting["stopped"], (0, 1))


# ---------------------------------------------------------------------------------------------
# Cohort, policy, order (08 H-CR-3, H-CR-4)
# ---------------------------------------------------------------------------------------------


class CohortAndPolicy(unittest.TestCase):
    def test_the_script_derives_exactly_the_33_dois_of_06_section_3_and_their_sha256(self):
        cohort = cap.derive_cohort(fx.REAL)
        self.assertEqual(fx.EXPECTED_COHORT_TEXT, "\n".join(cohort) + "\n")
        self.assertEqual(fx.EXPECTED_COHORT_SHA256, hashlib.sha256(fx.EXPECTED_COHORT_TEXT.encode("utf-8")).hexdigest())
        self.assertEqual(fx.EXPECTED_COHORT_SHA256, cap.COHORT_SHA256)
        self.assertEqual(33, len(cohort))
        self.assertEqual(4, sum(1 for doi in cohort if doi.startswith("10.5281/")))
        self.assertNotIn("10.1145/3489517.3530546", cohort)

    def test_the_two_inputs_contribute_29_and_5_disjoint_dois(self):
        raw = (fx.REAL / "datasets/samples/dblp-raw/dblp-raw-subset-v1.part-01.xml").read_bytes()
        real = (fx.REAL / "datasets/samples/dblp-real/dblp-real-sample.xml").read_bytes()
        from_raw = set(vm.crossref_cohort_dois(raw, b"<dblp></dblp>"))
        from_real = set(vm.crossref_cohort_dois(b"<dblp></dblp>", real))
        self.assertEqual((29, 4), (len(from_raw), len(from_real)))  # 5 in the real sample, less the one already answered
        self.assertEqual(set(), from_raw & from_real)

    def test_the_rule_takes_typed_and_untyped_ee_lowercases_and_refuses_entities(self):
        raw = b'<dblp><r><ee type="oa">https://doi.org/10.1/AB</ee><ee>https://doi.org/10.1/cd</ee><ee>http://x/y</ee></r></dblp>'
        self.assertEqual(["10.1/ab", "10.1/cd"], vm.crossref_cohort_dois(raw, b"<dblp/>"))
        with self.assertRaises(ValueError):
            vm.crossref_cohort_dois(b"<ee>https://doi.org/10.1/a&amp;b</ee>", b"")

    def test_the_policy_file_equals_every_08_value(self):
        policy, digest = cap.load_policy(fx.REAL)
        self.assertEqual(hashlib.sha256((fx.REAL / cap.POLICY_PATH).read_bytes()).hexdigest(), digest)
        self.assertEqual(
            ["DOI", "title", "container-title", "author", "issued", "type", "published-print", "published-online", "created",
             "deposited", "indexed", "member", "prefix", "publisher", "ISSN", "ISBN", "is-referenced-by-count"],
            policy["request"]["select"],
        )
        self.assertEqual(["subject", "reference", "funder", "license", "abstract", "link"], policy["request"]["not_requested"])
        self.assertEqual("https://api.crossref.org/works?filter=doi:{doi}&rows=1&select={select}", policy["request"]["endpoint_template"])
        bounds = policy["bounds"]
        for key, value in (
            ("max_dois", 33), ("max_get_attempts", 33), ("retries", 0), ("concurrency", 1), ("follow_redirects", False),
            ("min_seconds_between_request_starts", 5.0), ("connect_timeout_seconds", 15.0), ("read_timeout_seconds", 30.0),
            ("max_body_bytes_per_request", 262144), ("max_cumulative_body_bytes", 4194304), ("doi_comparison", "doi_equals_request_ci"),
        ):
            self.assertEqual(value, bounds[key], key)
            self.assertIs(type(value), type(bounds[key]), key)
        self.assertEqual(
            {"max_bytes_per_file": 65536, "max_record_part_bytes_total": 114688, "max_sidecar_bytes_total": 49152, "max_total_bytes": 163840, "max_records": 33},
            policy["tracked_output"]["caps"],
        )
        self.assertEqual(["doi", "outcome", "http_status", "retrieved_at", "raw_body_sha256", "raw_body_byte_length", "kept_line_sha256"], policy["provenance_line_fields"])
        self.assertEqual(list(fx.EXPECTED_COHORT_TEXT.split()), policy["cohort"]["dois"])
        self.assertEqual(fx.EXPECTED_COHORT_SHA256, policy["cohort"]["sha256"])
        self.assertIs(False, policy["request"]["contact_address_sent"])
        self.assertIs(False, policy["request"]["mailto_used"])
        self.assertIn("STOPPED is 0 or 1", policy["accounting_identity"])

    def test_no_superseded_figure_is_coded(self):
        source = (fx.REAL / "datasets/scripts/capture_crossref_cohort.py").read_text(encoding="utf-8")
        for figure in ("98304", "1048576", "96 * 1024"):
            self.assertNotIn(figure, source)
        self.assertNotIn("subject", cap.SELECT)

    def test_the_select_list_names_no_forbidden_or_not_requested_field(self):
        self.assertEqual(set(), set(name.lower() for name in cap.SELECT) & (vm.API_FORBIDDEN_FIELDS | {"subject"}))

    def test_the_request_is_the_h_cr_3_template_with_no_contact_address(self):
        for doi in COHORT:
            url = cap.build_url(doi)
            self.assertTrue(url.startswith("https://api.crossref.org/works?filter=doi:"))
            self.assertTrue(url.endswith("&rows=1&select=" + ",".join(cap.SELECT)))
            self.assertNotIn("mailto", url)
            self.assertEqual(url, cap.ENDPOINT_TEMPLATE.format(doi=doi, select=",".join(cap.SELECT)))  # no DOI needs escaping
        self.assertEqual({"Accept", "Accept-Encoding", "User-Agent"}, set(cap.REQUEST_HEADERS))
        self.assertEqual("identity", cap.REQUEST_HEADERS["Accept-Encoding"])
        self.assertNotIn("@", cap.REQUEST_HEADERS["User-Agent"])
        self.assertNotIn("mailto", cap.REQUEST_HEADERS["User-Agent"].lower())


class GateRefusals(unittest.TestCase):
    def setUp(self):
        self.ws = Workspace()
        self.addCleanup(self.ws.close)
        self.factory_calls = 0

    def factory(self):
        self.factory_calls += 1
        return FakeTransport()

    def assert_refused(self, text):
        code, out, err = run_main(self.ws, ["--execute", "--confirm-batch", BATCH], self.factory)
        self.assertEqual(cap.EXIT_REFUSED, code, err)
        self.assertIn(text, err)
        self.assertEqual(0, self.factory_calls)
        self.assertFalse((self.ws.root / "datasets/cache").exists())

    def test_a_policy_drift_is_refused_before_anything_is_created(self):
        path = self.ws.root / cap.POLICY_PATH
        path.write_text(path.read_text().replace('"max_get_attempts": 33', '"max_get_attempts": 34'))
        self.assert_refused("the policy file does not equal")

    def test_an_input_sample_that_differs_from_its_registered_hash_is_refused(self):
        path = self.ws.root / "datasets/samples/dblp-real/dblp-real-sample.xml"
        path.write_bytes(path.read_bytes().replace(b"10.1145/1065579.1065685", b"10.1145/1065579.1065686"))
        self.assert_refused("does not hash to the registered")

    def test_a_cohort_that_differs_from_the_fixed_list_is_refused(self):
        path = self.ws.root / "datasets/samples/dblp-real/dblp-real-sample.xml"
        data = path.read_bytes().replace(b"10.1145/1065579.1065685", b"10.1145/1065579.1065686")
        path.write_bytes(data)
        manifest = self.ws.root / "datasets/dataset-manifest.yaml"
        old = "93917f5d48e8355e7e6448ccaf649a227d14e0a7630dffb0053d4466094bc2a4"
        manifest.write_text(manifest.read_text().replace(old, hashlib.sha256(data).hexdigest()))
        self.assert_refused("differs from the fixed 33-DOI cohort")

    def test_an_order_that_is_not_issued_is_refused(self):
        path = self.ws.root / cap.ORDER_PATH
        path.write_text(path.read_text().replace("order_status: ISSUED", "order_status: CONSUMED"))
        self.assert_refused("order order_status must be 'ISSUED'")

    def test_an_order_naming_another_policy_hash_is_refused(self):
        path = self.ws.root / cap.ORDER_PATH
        text = path.read_text()
        digest = hashlib.sha256((self.ws.root / cap.POLICY_PATH).read_bytes()).hexdigest()
        path.write_text(text.replace(digest, "0" * 64))
        self.assert_refused("order policy must name")

    def test_a_changed_human_order_is_refused(self):
        path = self.ws.root / cap.HUMAN_ORDER["path"]
        path.write_bytes(path.read_bytes() + b"\n")
        self.assert_refused("does not hash to its recorded sha256")

    def test_a_manifest_batch_that_is_not_issued_is_refused(self):
        def executed(doc):
            next(b for b in doc[vm.API_BATCH_KEY] if b.get("id") == BATCH)["batch_state"] = "EXECUTED"

        self.ws.edit_manifest(executed)
        self.assert_refused("the manifest batch is not ISSUED")

    def test_the_tracked_manifest_now_refuses_a_second_execution(self):
        # Since A4 the tracked batch is EXECUTED: copying the tracked manifest as is makes --execute refuse before anything exists.
        import shutil
        shutil.copyfile(fx.REAL / "datasets/dataset-manifest.yaml", self.ws.root / "datasets/dataset-manifest.yaml")
        self.assert_refused("the manifest batch is not ISSUED")

    def test_a_missing_ignore_rule_is_refused(self):
        (self.ws.root / ".gitignore").write_text("target/\n")
        self.assert_refused(".gitignore does not ignore datasets/cache/")

    def test_usage_errors_create_nothing(self):
        for argv in (["--execute"], ["--execute", "--confirm-batch", "crossref-doi-cohort-2026-11-04-b2"], ["--finalize"],
                     ["--plan", "--confirm-batch", BATCH], ["--execute", "--finalize", "--confirm-batch", BATCH], ["--resume"], ["--exec"]):
            with self.subTest(argv=argv):
                code, _out, _err = run_main(self.ws, argv, self.factory)
                self.assertEqual(cap.EXIT_USAGE, code)
        self.assertEqual(0, self.factory_calls)
        self.assertFalse((self.ws.root / "datasets/cache").exists())


# ---------------------------------------------------------------------------------------------
# --plan opens no socket and reads no cache
# ---------------------------------------------------------------------------------------------


class Plan(unittest.TestCase):
    def setUp(self):
        self.ws = Workspace()
        self.addCleanup(self.ws.close)

    def test_plan_opens_no_socket_resolves_no_name_and_prints_the_cohort_hash(self):
        def never():
            raise AssertionError("the plan built a transport")

        with mock.patch("socket.socket", side_effect=AssertionError("socket created")) as sock, \
                mock.patch("socket.getaddrinfo", side_effect=AssertionError("dns")) as dns:
            code, out, err = run_main(self.ws, ["--plan"], never)
        self.assertEqual(cap.EXIT_OK, code, err)
        sock.assert_not_called()
        dns.assert_not_called()
        self.assertIn(f"SHA-256 {fx.EXPECTED_COHORT_SHA256}", out)
        self.assertIn("Offline gates are clear", out)
        self.assertEqual(33, sum(1 for line in out.splitlines() if line.startswith("  ") and " GET https://api.crossref.org/" in line))
        self.assertFalse((self.ws.root / "datasets/cache").exists())

    def test_the_default_is_the_plan(self):
        self.assertEqual(run_main(self.ws, ["--plan"])[1], run_main(self.ws, [])[1])

    @unittest.skipIf(hasattr(os, "geteuid") and os.geteuid() == 0, "root can list a mode-000 directory")
    def test_plan_reads_nothing_under_the_cache(self):
        before = run_main(self.ws, ["--plan"])[1]
        locked = self.ws.root / cap.CACHE_ROOT
        locked.mkdir(parents=True)
        (locked / "something").mkdir()
        os.chmod(locked, 0)
        self.addCleanup(os.chmod, locked, 0o755)
        code, after, _err = run_main(self.ws, ["--plan"])
        self.assertEqual(cap.EXIT_OK, code)
        self.assertEqual(before, after)

    def test_the_plan_on_the_repository_exits_zero_in_a_subprocess(self):
        # -B stops bytecode writes; the environment is inherited unchanged (the egress guard refuses other PYTHON* values).
        result = subprocess.run(
            [sys.executable, "-B", str(fx.REAL / "datasets/scripts/capture_crossref_cohort.py"), "--plan"],
            capture_output=True, text=True, timeout=60, cwd=fx.REAL, env=dict(os.environ), check=False,
        )
        self.assertEqual(0, result.returncode, result.stderr)
        self.assertIn(fx.EXPECTED_COHORT_SHA256, result.stdout)


# ---------------------------------------------------------------------------------------------
# Execution: continue cases and bounds (08 H-CR-4; 06 section 14)
# ---------------------------------------------------------------------------------------------


class Execution(WorkspaceCase):
    def test_a_full_run_records_33_outcomes_with_the_fixed_request_and_bounds(self):
        clock = FakeClock()
        transport = FakeTransport(clock=clock)
        code, out, err = self.execute(transport, clock)
        self.assertEqual(cap.EXIT_OK, code, err)
        self.assertEqual(33, len(transport.calls))
        self.assertEqual([cap.build_url(doi) for doi in COHORT], [call["url"] for call in transport.calls])
        for call in transport.calls:
            self.assertEqual(("GET", cap.REQUEST_HEADERS, 15.0, 30.0), (call["method"], call["headers"], call["connect"], call["read"]))
        starts = [call["at"] for call in transport.calls]
        self.assertTrue(all(later - earlier >= 5.0 for earlier, later in zip(starts, starts[1:])))
        record = fx.batch_record(self.ws)
        self.assertEqual(("COMPLETE", "NONE", 33), (record["runState"], record["stopReason"], record["getAttempts"]))
        self.assertEqual({"okRecorded": 33, "noMatch": 0, "notFound": 0, "stopped": 0, "skipped": 0}, record["captureCounts"])
        self.assertIs(False, record["mailtoUsed"])
        self.assertTrue(self.ws.marker.is_file())

    def test_no_retry_each_doi_is_requested_at_most_once(self):
        transport = FakeTransport(default=lambda doi: FakeResponse(404, b"{}"))
        self.execute(transport)
        self.assertEqual(sorted(COHORT), sorted(call["doi"] for call in transport.calls))
        self.assertEqual(len(transport.calls), len({call["url"] for call in transport.calls}))

    def test_no_match_and_not_found_continue_and_are_kept_as_evidence(self):
        answers = {COHORT[0]: FakeResponse(200, envelope([])), COHORT[1]: FakeResponse(404, b'{"status":"error"}')}
        transport = FakeTransport(answers)
        code, _out, err = self.execute(transport)
        self.assertEqual(cap.EXIT_OK, code, err)
        self.assertEqual(33, len(transport.calls))
        outcomes = [line["outcome"] for line in fx.requests_lines(self.ws) if line["event"] == "outcome"]
        self.assertEqual(["NO_MATCH", "NOT_FOUND"], outcomes[:2])
        self.assertTrue((self.ws.batch_dir / "01.body").is_file())
        self.assertTrue((self.ws.batch_dir / "02.body").is_file())
        self.assertEqual(cap.EXIT_OK, self.finalize()[0])
        lines = fx.provenance_lines(self.ws)
        self.assertEqual(("NO_MATCH", 200), (lines[0]["outcome"], lines[0]["http_status"]))
        self.assertEqual(("NOT_FOUND", 404), (lines[1]["outcome"], lines[1]["http_status"]))
        self.assertIsNotNone(lines[1]["raw_body_sha256"])

    def test_the_doi_comparison_is_case_insensitive_and_the_returned_doi_is_kept_as_returned(self):
        doi = "10.1109/igarss.2002.1026518"
        answers = {doi: FakeResponse(200, envelope([item("10.1109/IGARSS.2002.1026518")]))}
        self.execute(FakeTransport(answers))
        self.assertEqual(cap.EXIT_OK, self.finalize()[0])
        lines = [json.loads(line) for part in sorted(self.ws.tracked_dir.glob("*.part-*.jsonl")) for line in part.read_text().splitlines()]
        self.assertIn("10.1109/IGARSS.2002.1026518", [record["DOI"] for record in lines])

    def test_the_get_ceiling_and_the_fixed_cohort_bind_the_capture(self):
        files = cap.BatchFiles(self.ws.root)
        with self.assertRaises(cap.Refusal):
            cap.Capture(COHORT + ["10.1/extra"], FakeTransport(), files)
        with self.assertRaises(cap.Refusal):
            cap.Capture(COHORT[:-1], FakeTransport(), files)
        self.assertEqual(33, cap.MAX_GET_ATTEMPTS)

    def test_spacing_uses_the_injected_clock_and_never_starts_early(self):
        clock = FakeClock()
        transport = FakeTransport(clock=clock)

        class EarlySleeper:
            def __init__(self):
                self.calls = 0

            def __call__(self, seconds):  # returns early: only half the wait passes
                self.calls += 1
                clock.t += seconds / 2

        sleeper = EarlySleeper()
        with mock.patch("sys.stdout", io.StringIO()):
            cap.main(["--execute", "--confirm-batch", BATCH], repo_root=self.ws.root, transport_factory=lambda: transport,
                     clock=clock, sleeper=sleeper, now=fx.fake_now(clock), script_path=self.ws.script)
        starts = [call["at"] for call in transport.calls]
        self.assertEqual(33, len(starts))
        self.assertTrue(all(later - earlier >= 5.0 for earlier, later in zip(starts, starts[1:])))
        self.assertGreater(sleeper.calls, 32)

    def test_execute_writes_nothing_outside_its_batch_directory_and_never_edits_the_order(self):
        before = self.ws.files_outside_cache()
        self.execute(FakeTransport())
        self.assertEqual(before, self.ws.files_outside_cache())
        self.assertEqual([cap.BATCH_ID], [p.name for p in (self.ws.root / cap.CACHE_ROOT).iterdir()])


# ---------------------------------------------------------------------------------------------
# Stop cases (08 H-CR-4; 07 section 1; clarification (a))
# ---------------------------------------------------------------------------------------------


def _status(status):
    return lambda doi: FakeResponse(status, b"error body", content_length=True)


STOP_CASES = {
    "HTTP 400": (_status(400), "HTTP_STATUS_STOP"),
    "HTTP 401": (_status(401), "HTTP_STATUS_STOP"),
    "HTTP 403": (_status(403), "HTTP_STATUS_STOP"),
    "HTTP 409": (_status(409), "HTTP_STATUS_STOP"),
    "HTTP 429": (_status(429), "HTTP_STATUS_STOP"),
    "HTTP 500": (_status(500), "HTTP_STATUS_STOP"),
    "HTTP 503": (_status(503), "HTTP_STATUS_STOP"),
    "HTTP 301": (_status(301), "HTTP_STATUS_STOP"),
    "HTTP 302": (_status(302), "HTTP_STATUS_STOP"),
    "HTTP 100": (_status(100), "HTTP_STATUS_STOP"),
    "HTTP 204": (_status(204), "HTTP_STATUS_STOP"),
    "non-integer status": (lambda doi: FakeResponse("200", envelope([item(doi)])), "HTTP_STATUS_STOP"),
    "connect timeout": (lambda doi: TimeoutError("timed out"), "TIMEOUT"),
    "read timeout": (lambda doi: FakeResponse(200, envelope([item(doi)]), fail_after=10, fail_with=TimeoutError("timed out")), "TIMEOUT"),
    "declared body over the cap": (lambda doi: FakeResponse(200, b"x", content_length=262145), "BODY_OVER_CAP"),
    "forbidden key anywhere": (lambda doi: FakeResponse(200, envelope([item(doi, author=[{"given": "A", "x": {"abstract": "t"}}])])), "FORBIDDEN_KEY"),
    "forbidden top-level license": (lambda doi: FakeResponse(200, envelope([item(doi, license=[])])), "FORBIDDEN_KEY"),
    "forbidden top-level link": (lambda doi: FakeResponse(200, envelope([item(doi, link=[])])), "FORBIDDEN_KEY"),
    "forbidden reference": (lambda doi: FakeResponse(200, envelope([item(doi, reference=[])])), "FORBIDDEN_KEY"),
    "two items": (lambda doi: FakeResponse(200, envelope([item(doi), item(doi)])), "MULTIPLE_ITEMS"),
    "DOI mismatch": (lambda doi: FakeResponse(200, envelope([item("10.9999/other")])), "DOI_MISMATCH"),
    "malformed JSON": (lambda doi: FakeResponse(200, b'{"status": "ok", "message": {'), "MALFORMED_JSON"),
    "duplicate keys": (lambda doi: FakeResponse(200, b'{"status":"ok","status":"ok","message":{"items":[]}}'), "MALFORMED_JSON"),
    "non-finite number": (lambda doi: FakeResponse(200, b'{"status":"ok","message":{"items":[],"x":NaN}}'), "MALFORMED_JSON"),
    "invalid UTF-8": (lambda doi: FakeResponse(200, b'{"status":"ok","message":{"items":[],"x":"\xff"}}'), "MALFORMED_JSON"),
    "lone surrogate": (lambda doi: FakeResponse(200, b'{"status":"ok","message":{"items":[],"x":"\\ud800"}}'), "MALFORMED_JSON"),
    "envelope status not ok": (lambda doi: FakeResponse(200, envelope([item(doi)], status="failed")), "INVALID_ENVELOPE"),
    "items not a list": (lambda doi: FakeResponse(200, b'{"status":"ok","message":{"items":{}}}'), "INVALID_ENVELOPE"),
    "no message": (lambda doi: FakeResponse(200, b'{"status":"ok"}'), "INVALID_ENVELOPE"),
    "item not an object": (lambda doi: FakeResponse(200, b'{"status":"ok","message":{"items":["x"]}}'), "INVALID_ENVELOPE"),
    "top level a list": (lambda doi: FakeResponse(200, b"[]"), "INVALID_ENVELOPE"),
    "missing DOI": (lambda doi: FakeResponse(200, envelope([{k: v for k, v in item(doi).items() if k != "DOI"}])), "MISSING_OR_NON_STRING_DOI"),
    "integer DOI": (lambda doi: FakeResponse(200, envelope([item(doi, DOI=10)])), "MISSING_OR_NON_STRING_DOI"),
    "null DOI": (lambda doi: FakeResponse(200, envelope([item(doi, DOI=None)])), "MISSING_OR_NON_STRING_DOI"),
    "connection refused": (lambda doi: ConnectionRefusedError("refused"), "CONNECTION_ERROR"),
    "TLS error": (lambda doi: OSError("TLS handshake failed: certificate verify failed"), "CONNECTION_ERROR"),
    "connection reset during the body": (lambda doi: FakeResponse(200, envelope([item(doi)]), fail_after=40, fail_with=ConnectionResetError("reset")), "CONNECTION_ERROR"),
    "protocol error": (lambda doi: transport_module.TransportFailure("BadStatusLine"), "PROTOCOL_ERROR"),
    "protocol error during the body": (lambda doi: FakeResponse(200, envelope([item(doi)]), fail_after=40, fail_with=transport_module.TransportFailure("HTTPException")), "PROTOCOL_ERROR"),
    "compressed body": (lambda doi: FakeResponse(200, envelope([item(doi)]), headers={"Content-Encoding": "gzip"}), "PROTOCOL_ERROR"),
    "invalid Content-Length": (lambda doi: FakeResponse(200, envelope([item(doi)]), headers={"Content-Length": "12, 12"}), "PROTOCOL_ERROR"),
    "truncated body": (lambda doi: FakeResponse(200, envelope([item(doi)])[:50], content_length=400), "TRUNCATED_BODY"),
    "incomplete read": (lambda doi: FakeResponse(200, envelope([item(doi)]), fail_after=30, fail_with=transport_module.IncompleteBody("IncompleteRead")), "TRUNCATED_BODY"),
    "internal error": (lambda doi: FakeResponse(200, envelope([item(doi)]), fail_after=0, fail_with=ValueError("bug")), "INTERNAL_ERROR"),
}


class StopCases(WorkspaceCase):
    def run_stop(self, answer, position):
        doi = COHORT[position - 1]
        transport = FakeTransport({doi: answer})
        code, _out, err = self.execute(transport)
        return transport, code, err

    def check_stop(self, name, answer, expected, position):
        transport, code, err = self.run_stop(answer, position)
        self.assertEqual(cap.EXIT_FAILED if expected in ("INTERNAL_ERROR",) else cap.EXIT_OK, code, err)
        self.assertEqual(position, len(transport.calls), "no request after the stop, and no retry")
        record = fx.batch_record(self.ws)
        self.assertEqual(("STOPPED", expected, position), (record["runState"], record["stopReason"], record["stopSeq"]))
        lines = fx.requests_lines(self.ws)
        outcome = [line for line in lines if line["event"] == "outcome"][-1]
        self.assertEqual(expected, outcome["outcome"])
        skips = [line for line in lines if line["event"] == "skip"]
        self.assertEqual(COHORT[position:], [line["doi"] for line in skips])
        self.assertTrue(all(line["reason"] == cap.SKIP_AFTER_STOP for line in skips))
        code, _out, err = self.finalize()
        self.assertEqual(cap.EXIT_OK, code, err)
        accounting = fx.meta(self.ws)["accounting"] if position > 1 else None
        if accounting is not None:
            self.assert_identity(accounting)
            self.assertEqual((1, 33 - position), (accounting["stopped"], accounting["skipped"]))
            line = fx.provenance_lines(self.ws)[-1]
            self.assertEqual(expected, line["outcome"])
            if expected in vm.CR_BODYLESS_STOPS:
                self.assertEqual((None, None), (line["raw_body_sha256"], line["raw_body_byte_length"]))
                self.assertFalse((self.ws.batch_dir / f"{position:02d}.body").exists())
            else:
                self.assertIsNotNone(line["raw_body_sha256"])
                self.assertTrue((self.ws.batch_dir / f"{position:02d}.body").is_file())
            self.assertIsNone(line["kept_line_sha256"])
        return transport

    def test_every_stop_case_stops_at_the_first_middle_and_last_request(self):
        for name, (answer, expected) in STOP_CASES.items():
            for position in (1, 17, 33):
                with self.subTest(case=name, position=position):
                    self.ws.close()
                    self.ws = Workspace()
                    self.check_stop(name, answer, expected, position)

    def test_a_status_stop_reads_no_body(self):
        transport = self.check_stop("429", _status(429), "HTTP_STATUS_STOP", 3)
        self.assertEqual([], transport.responses[-1].reads)

    def test_a_stop_at_the_first_request_records_one_attempt_and_32_skipped(self):
        transport, code, err = self.run_stop(_status(400), 1)
        self.assertEqual(cap.EXIT_OK, code, err)
        self.assertEqual(1, len(transport.calls))
        out = run_finalize(self.ws)  # the zero-kept case writes no tracked file and prints the content
        self.assertEqual(cap.EXIT_OK, out[0])
        self.assertEqual({}, self.ws.tracked_files())
        self.assertIn('"skipped":32', out[1])
        self.assertIn('"stopped":1', out[1])
        self.assertEqual(33, sum(fx.final_for(self.ws)["accounting"].values()))

    def test_valid_no_match_is_distinct_from_every_error_stop(self):
        transport = FakeTransport(default=lambda doi: FakeResponse(200, envelope([])))
        self.execute(transport)
        self.assertEqual(33, len(transport.calls))
        self.assertEqual("COMPLETE", fx.batch_record(self.ws)["runState"])

    def test_the_accounting_identity_holds_under_every_stop_position(self):
        for position in range(1, 34):
            with self.subTest(position=position):
                self.ws.close()
                self.ws = Workspace()
                transport, code, _err = self.run_stop(_status(429), position)
                self.assertEqual(position, len(transport.calls))
                final = fx.final_for(self.ws)
                accounting = final["accounting"]
                self.assertEqual(33, sum(accounting.values()))
                self.assertEqual({"records_kept": position - 1, "record_over_part_cap": 0, "tracked_cap_excluded": 0, "no_match": 0,
                                  "not_found": 0, "stopped": 1, "skipped": 33 - position}, accounting)


# ---------------------------------------------------------------------------------------------
# Byte allowances before every read (clarification (b))
# ---------------------------------------------------------------------------------------------


CAP = cap.MAX_BODY_BYTES


def exact_body(size, doi):
    return envelope([item(doi)], pad_to=size)


class ByteAllowances(WorkspaceCase):
    def single(self, response):
        doi = COHORT[0]
        transport = FakeTransport({doi: response})
        code, _out, err = self.execute(transport)
        outcome = [line for line in fx.requests_lines(self.ws) if line["event"] == "outcome"][0]
        return outcome, response

    def assert_reads_within_allowance(self, response):
        taken = 0
        for size, returned in zip(response.reads, response.returned):
            self.assertLessEqual(size, cap.next_read_size(taken, 0))
            self.assertLessEqual(size, cap.READ_CHUNK_BYTES)
            taken += returned
        self.assertLessEqual(taken, CAP)

    def test_the_read_size_is_the_minimum_of_the_three_allowances(self):
        self.assertEqual(65536, cap.next_read_size(0, 0))
        self.assertEqual(1, cap.next_read_size(CAP - 1, 0))
        self.assertEqual(0, cap.next_read_size(CAP, 0))
        self.assertEqual(10, cap.next_read_size(0, cap.MAX_CUMULATIVE_BYTES - 10))
        self.assertEqual(0, cap.next_read_size(0, cap.MAX_CUMULATIVE_BYTES))
        self.assertEqual(65536, cap.next_read_size(1000, 1000))

    def test_exact_cap_with_content_length_is_accepted(self):
        outcome, response = self.single(FakeResponse(200, exact_body(CAP, COHORT[0])))
        self.assertEqual(("OK_RECORDED", CAP, CAP), (outcome["outcome"], outcome["bodyBytesCounted"], outcome["rawBodyByteLength"]))
        self.assert_reads_within_allowance(response)
        self.assertEqual(CAP, sum(min(size, CAP) for size in response.reads))  # no read past the cap, not even a 1-byte probe

    def test_exact_cap_without_content_length_is_over_the_cap(self):
        outcome, response = self.single(FakeResponse(200, exact_body(CAP, COHORT[0]), content_length=False))
        self.assertEqual(("BODY_OVER_CAP", CAP), (outcome["outcome"], outcome["bodyBytesCounted"]))
        self.assertIsNone(outcome["rawBodySha256"])
        self.assertEqual(CAP, sum(response.reads))  # the end of the body cannot be learned without reading past the cap
        self.assertEqual(CAP, response.delivered)

    def test_cap_plus_one_with_content_length_reads_nothing(self):
        outcome, response = self.single(FakeResponse(200, exact_body(CAP + 1, COHORT[0])))
        self.assertEqual(("BODY_OVER_CAP", 0), (outcome["outcome"], outcome["bodyBytesCounted"]))
        self.assertEqual([], response.reads)

    def test_cap_plus_one_without_content_length_stops_at_the_cap(self):
        outcome, response = self.single(FakeResponse(200, exact_body(CAP + 1, COHORT[0]), content_length=False))
        self.assertEqual(("BODY_OVER_CAP", CAP), (outcome["outcome"], outcome["bodyBytesCounted"]))
        self.assertEqual(CAP, response.delivered)
        self.assertEqual(1, len(response._buf))  # the last byte was never requested

    def test_short_reads_without_content_length_are_accepted_below_the_cap(self):
        outcome, response = self.single(FakeResponse(200, envelope([item(COHORT[0])]), content_length=False, chunk=7))
        self.assertEqual("OK_RECORDED", outcome["outcome"])
        self.assert_reads_within_allowance(response)

    def test_a_content_length_that_is_too_small_is_a_protocol_error(self):
        body = envelope([item(COHORT[0])])
        outcome, response = self.single(FakeResponse(200, body, content_length=len(body) - 20))
        self.assertEqual("PROTOCOL_ERROR", outcome["outcome"])
        self.assertEqual(len(body), outcome["bodyBytesCounted"])  # every byte received was counted
        self.assert_reads_within_allowance(response)

    def test_a_small_lying_content_length_cannot_carry_a_body_past_the_cap(self):
        body = exact_body(CAP + 5000, COHORT[0])
        outcome, response = self.single(FakeResponse(200, body, content_length=100))
        self.assertEqual("PROTOCOL_ERROR", outcome["outcome"])
        self.assertLessEqual(outcome["bodyBytesCounted"], CAP)
        self.assertLessEqual(response.delivered, CAP)

    def test_a_content_length_that_is_too_large_is_a_truncated_body(self):
        body = envelope([item(COHORT[0])])
        outcome, _response = self.single(FakeResponse(200, body, content_length=len(body) + 20))
        self.assertEqual(("TRUNCATED_BODY", len(body)), (outcome["outcome"], outcome["bodyBytesCounted"]))

    def test_an_over_delivering_transport_is_a_protocol_error_and_the_excess_is_recorded(self):
        outcome, response = self.single(FakeResponse(200, exact_body(100000, COHORT[0]), over_deliver=True))
        self.assertEqual("PROTOCOL_ERROR", outcome["outcome"])
        self.assertEqual(65536, outcome["bodyBytesCounted"])
        self.assertEqual(7, outcome["excessBytesDiscarded"])

    def test_partial_bytes_delivered_with_an_error_are_counted(self):
        error = ConnectionResetError("reset")
        outcome, _response = self.single(FakeResponse(200, exact_body(150000, COHORT[0]), fail_after=70000, fail_with=error))
        self.assertEqual(("CONNECTION_ERROR", 70000), (outcome["outcome"], outcome["bodyBytesCounted"]))
        self.assertEqual(70000, fx.batch_record(self.ws)["cumulativeBodyBytes"])

    def test_a_compressed_body_is_never_read_or_decompressed(self):
        outcome, response = self.single(FakeResponse(200, b"\x1f\x8b" + b"\x00" * 30, headers={"Content-Encoding": "gzip"}))
        self.assertEqual(("PROTOCOL_ERROR", 0), (outcome["outcome"], outcome["bodyBytesCounted"]))
        self.assertEqual([], response.reads)

    def test_the_per_request_deadline_stops_a_slow_body(self):
        clock = FakeClock()

        class Slow(FakeResponse):
            def read(inner, size):
                clock.t += 50.0
                return FakeResponse.read(inner, min(size, 10))

        doi = COHORT[0]
        transport = FakeTransport({doi: Slow(200, envelope([item(doi)]))}, clock=clock)
        self.execute(transport, clock)
        outcome = [line for line in fx.requests_lines(self.ws) if line["event"] == "outcome"][0]
        self.assertEqual("TIMEOUT", outcome["outcome"])

    def test_the_cumulative_precheck_stops_before_a_request_could_pass_the_cap(self):
        transport = FakeTransport(default=lambda doi: FakeResponse(200, exact_body(CAP, doi)))
        code, _out, err = self.execute(transport)
        self.assertEqual(cap.EXIT_OK, code, err)
        self.assertEqual(16, len(transport.calls))  # 16 x 262,144 = 4,194,304; a 17th could pass the cap, so it is not sent
        record = fx.batch_record(self.ws)
        self.assertEqual(("STOPPED", "CUMULATIVE_CAP_PRECHECK", 16, 4194304), (record["runState"], record["stopReason"], record["getAttempts"], record["cumulativeBodyBytes"]))
        self.assertLessEqual(record["cumulativeBodyBytes"], cap.MAX_CUMULATIVE_BYTES)
        lines = fx.requests_lines(self.ws)
        self.assertEqual([COHORT[16]], [line["doi"] for line in lines if line["event"] == "precheck_stop"])
        self.assertEqual(cap.EXIT_OK, self.finalize()[0])
        accounting = fx.meta(self.ws)["accounting"]
        self.assert_identity(accounting)
        self.assertEqual((0, 17, 16), (accounting["stopped"], accounting["skipped"], accounting["records_kept"]))
        self.assertEqual(("STOPPED", "CUMULATIVE_CAP_PRECHECK", COHORT[16]), (fx.meta(self.ws)["run"]["run_state"], fx.meta(self.ws)["run"]["stop_reason"], fx.meta(self.ws)["run"]["stop_doi"]))


# ---------------------------------------------------------------------------------------------
# The exclusive attempt marker (clarification (c))
# ---------------------------------------------------------------------------------------------


class AttemptMarker(WorkspaceCase):
    def test_the_marker_and_requests_log_exist_before_the_transport_is_built(self):
        seen = {}

        def factory():
            seen["marker"] = self.ws.marker.is_file()
            seen["requests"] = (self.ws.batch_dir / cap.REQUESTS_NAME).is_file()
            seen["lines"] = (self.ws.batch_dir / cap.REQUESTS_NAME).read_bytes()
            return FakeTransport()

        code, _out, err = run_main(self.ws, ["--execute", "--confirm-batch", BATCH], factory)
        self.assertEqual(cap.EXIT_OK, code, err)
        self.assertEqual({"marker": True, "requests": True, "lines": b""}, seen)
        marker = json.loads(self.ws.marker.read_text())
        self.assertEqual((BATCH, fx.EXPECTED_COHORT_SHA256), (marker["batchId"], marker["cohortSha256"]))

    def test_the_marker_is_created_exclusively(self):
        files = cap.BatchFiles(self.ws.root)
        (self.ws.root / cap.CACHE_ROOT).mkdir(parents=True)
        files.create({"x": 1})
        files.close()
        with self.assertRaises(FileExistsError):
            cap.BatchFiles(self.ws.root).create({"x": 2})
        self.ws.batch_dir.rename(self.ws.batch_dir.with_name("moved"))
        self.ws.batch_dir.mkdir()
        cap._create_exclusive(self.ws.marker, b"{}")
        with self.assertRaises(FileExistsError):
            cap._create_exclusive(self.ws.marker, b"{}")

    def test_an_existing_marker_or_batch_directory_refuses_execution_with_no_socket(self):
        self.ws.batch_dir.mkdir(parents=True)
        self.ws.marker.write_text("{}")
        calls = []
        code, _out, err = run_main(self.ws, ["--execute", "--confirm-batch", BATCH], lambda: calls.append(1))
        self.assertEqual(cap.EXIT_REFUSED, code)
        self.assertIn("consumed", err)
        self.assertEqual([], calls)

    def test_a_failure_after_the_marker_consumes_the_execution(self):
        def broken():
            raise RuntimeError("the transport could not be built")

        code, _out, _err = run_main(self.ws, ["--execute", "--confirm-batch", BATCH], broken)
        self.assertEqual(cap.EXIT_FAILED, code)
        self.assertTrue(self.ws.marker.is_file())
        self.assertEqual(("INTERRUPTED", 0), (fx.batch_record(self.ws)["runState"], fx.batch_record(self.ws)["getAttempts"]))
        calls = []
        code, _out, err = run_main(self.ws, ["--execute", "--confirm-batch", BATCH], lambda: calls.append(1))
        self.assertEqual(cap.EXIT_REFUSED, code)
        self.assertEqual([], calls)

    def test_an_interruption_in_flight_consumes_the_execution_and_finalize_works_offline(self):
        transport = FakeTransport({COHORT[4]: KeyboardInterrupt()})
        code, _out, _err = self.execute(transport)
        self.assertEqual(cap.EXIT_FAILED, code)
        self.assertEqual(5, len(transport.calls))
        self.assertTrue(self.ws.marker.is_file())
        record = fx.batch_record(self.ws)
        self.assertEqual(("INTERRUPTED", "INTERRUPTED"), (record["runState"], record["stopReason"]))
        self.assertEqual(cap.EXIT_REFUSED, run_execute(self.ws, FakeTransport())[0])  # no resume, no second execution
        with mock.patch("socket.socket", side_effect=AssertionError("socket")):
            code, _out, err = self.finalize()
        self.assertEqual(cap.EXIT_OK, code, err)
        accounting = fx.meta(self.ws)["accounting"]
        self.assert_identity(accounting)
        self.assertEqual((4, 1, 28), (accounting["records_kept"], accounting["stopped"], accounting["skipped"]))
        line = fx.provenance_lines(self.ws)[-1]
        self.assertEqual(("INTERRUPTED", None, None), (line["outcome"], line["raw_body_sha256"], line["raw_body_byte_length"]))

    def test_an_interruption_between_requests_consumes_the_execution(self):
        clock = FakeClock()
        transport = FakeTransport(clock=clock)
        sleeps = []

        def sleeper(seconds):
            sleeps.append(seconds)
            if len(sleeps) == 3:
                raise KeyboardInterrupt()
            clock.t += seconds

        with mock.patch("sys.stdout", io.StringIO()), mock.patch("sys.stderr", io.StringIO()):
            code = cap.main(["--execute", "--confirm-batch", BATCH], repo_root=self.ws.root, transport_factory=lambda: transport,
                            clock=clock, sleeper=sleeper, now=fx.fake_now(clock), script_path=self.ws.script)
        self.assertEqual(cap.EXIT_FAILED, code)
        self.assertEqual(3, len(transport.calls))
        self.assertEqual(cap.EXIT_OK, self.finalize()[0])
        accounting = fx.meta(self.ws)["accounting"]
        self.assert_identity(accounting)
        self.assertEqual((3, 0, 30), (accounting["records_kept"], accounting["stopped"], accounting["skipped"]))
        self.assertEqual("INTERRUPTED", fx.meta(self.ws)["run"]["run_state"])

    def hard_kill(self, at_seq):
        """A run killed with no chance to write its outcome line or batch record: only the retained artifacts remain."""

        class HardKill(BaseException):
            pass

        (self.ws.root / cap.CACHE_ROOT).mkdir(parents=True)
        files = cap.BatchFiles(self.ws.root)
        files.create({"recordType": "crossref-doi-cohort-attempt-marker-v1", "batchId": BATCH, "createdAt": "2026-11-05T12:00:00Z",
                      "scriptSha256": "a" * 64, "transportSha256": "b" * 64, "cohortSha256": fx.EXPECTED_COHORT_SHA256})
        clock = FakeClock()
        transport = FakeTransport({COHORT[at_seq - 1]: HardKill()}, clock=clock)
        capture = cap.Capture(COHORT, transport, files, clock, clock.sleep, fx.fake_now(clock))
        with self.assertRaises(HardKill):
            capture.run()
        files.close()

    def test_finalize_after_a_hard_kill_uses_only_the_retained_artifacts(self):
        self.hard_kill(7)
        self.assertFalse((self.ws.batch_dir / cap.BATCH_RECORD_NAME).exists())
        code, out, err = self.finalize()
        self.assertEqual(cap.EXIT_OK, code, err)
        meta = fx.meta(self.ws)
        self.assert_identity(meta["accounting"])
        self.assertEqual((6, 1, 26), (meta["accounting"]["records_kept"], meta["accounting"]["stopped"], meta["accounting"]["skipped"]))
        self.assertEqual(("INTERRUPTED", False, None), (meta["run"]["run_state"], meta["run"]["cumulative_body_bytes_complete"], meta["batch_record_sha256"]))
        self.assertEqual(7, len(fx.provenance_lines(self.ws)))

    def test_finalize_tolerates_a_torn_last_log_line(self):
        self.hard_kill(3)
        with open(self.ws.batch_dir / cap.REQUESTS_NAME, "ab") as handle:
            handle.write(b'{"event":"outcome","seq":3,"doi"')
        self.assertEqual(cap.EXIT_OK, self.finalize()[0])
        self.assertEqual("INTERRUPTED", fx.provenance_lines(self.ws)[-1]["outcome"])


# ---------------------------------------------------------------------------------------------
# Finalization: tracked-output rule, sidecar budget, provenance lines (08 tracked-output rule)
# ---------------------------------------------------------------------------------------------


def big_item(doi, size):
    record = item(doi)
    record["title"] = ["x" * size]
    return record


class Finalization(WorkspaceCase):
    def run_with(self, answers):
        transport = FakeTransport(answers)
        code, _out, err = self.execute(transport)
        self.assertEqual(cap.EXIT_OK, code, err)
        code, out, err = self.finalize()
        self.assertEqual(cap.EXIT_OK, code, err)
        return out

    def test_a_full_run_writes_parts_provenance_and_meta_within_the_budgets(self):
        self.run_with({})
        files = self.ws.tracked_files()
        self.assertEqual(sorted([cap.META_REL, cap.PROVENANCE_REL, f"{cap.TRACKED_BASE}.part-01.jsonl"]), sorted(files))
        for data in files.values():
            self.assertLessEqual(len(data), 65536)
        self.assertLessEqual(len(files[cap.META_REL]) + len(files[cap.PROVENANCE_REL]), 49152)
        meta = fx.meta(self.ws)
        self.assertEqual(33, meta["accounting"]["records_kept"])
        part = files[f"{cap.TRACKED_BASE}.part-01.jsonl"].decode("utf-8").splitlines()
        lines = fx.provenance_lines(self.ws)
        self.assertEqual(COHORT, [line["doi"] for line in lines])
        for record_line, provenance in zip(part, lines):
            self.assertEqual(list(vm.CR_PROVENANCE_FIELDS), list(provenance))
            self.assertEqual(hashlib.sha256(record_line.encode("utf-8")).hexdigest(), provenance["kept_line_sha256"])
            record = json.loads(record_line)
            self.assertEqual(list(item(provenance["doi"])), list(record))  # source key order, no added field
            self.assertTrue(set(record) <= set(cap.SELECT))
        self.assertEqual("not requested", meta["field_presence"]["kept_records"]["not_requested"]["abstract"])
        self.assertNotIn("url", lines[0])

    def test_unexpected_keys_are_dropped_from_the_tracked_record_and_counted(self):
        doi = COHORT[0]
        self.run_with({doi: FakeResponse(200, envelope([item(doi, subject=["Computing"])]))})
        meta = fx.meta(self.ws)
        self.assertEqual(1, meta["field_presence"]["matching_responses"]["records_with_unexpected_top_level_keys"])
        self.assertEqual(0, meta["field_presence"]["kept_records"]["records_with_unexpected_top_level_keys"])
        first = (self.ws.root / f"{cap.TRACKED_BASE}.part-01.jsonl").read_text().splitlines()[0]
        self.assertNotIn("subject", json.loads(first))

    def test_a_record_over_the_part_cap_is_excluded_and_later_records_are_still_kept(self):
        doi = COHORT[2]
        self.run_with({doi: FakeResponse(200, envelope([big_item(doi, 70000)]))})
        meta = fx.meta(self.ws)
        self.assertEqual((32, 1, 0), (meta["accounting"]["records_kept"], meta["accounting"]["record_over_part_cap"], meta["accounting"]["tracked_cap_excluded"]))
        self.assertEqual("RECORD_OVER_PART_CAP", fx.provenance_lines(self.ws)[2]["outcome"])
        self.assertEqual({"doi": doi, "outcome": "RECORD_OVER_PART_CAP", "http_status": 200}, meta["not_covered"][0])
        self.assert_identity(meta["accounting"])

    def test_the_record_budget_excludes_the_overflowing_record_and_every_later_one(self):
        answers = {COHORT[index]: FakeResponse(200, envelope([big_item(COHORT[index], 40000)])) for index in range(3)}
        self.run_with(answers)
        meta = fx.meta(self.ws)
        self.assertEqual((2, 0, 31), (meta["accounting"]["records_kept"], meta["accounting"]["record_over_part_cap"], meta["accounting"]["tracked_cap_excluded"]))
        self.assertEqual(2, len(meta["parts"]))  # the second record did not fit the first part
        self.assertEqual(["RECORD_KEPT", "RECORD_KEPT"] + ["TRACKED_CAP_EXCLUDED"] * 31, [line["outcome"] for line in fx.provenance_lines(self.ws)])
        self.assertLessEqual(sum(part["bytes"] for part in meta["parts"]), 114688)
        self.assert_identity(meta["accounting"])

    def test_the_tracked_rule_closes_parts_and_never_exceeds_a_cap(self):
        # Line plus LF: 32769, 32769, 32769, 11, 65537, 65536, 21 bytes.
        lines = [(COHORT[index], b"y" * size) for index, size in enumerate((32768, 32768, 32768, 10, 65536, 65535, 20))]
        disposition, parts = cap.assign_tracked(lines)
        self.assertEqual([1, 1, 2], [len(part) for part in parts])  # each 32769-byte record closes the part before it
        self.assertTrue(all(sum(len(line) + 1 for line in part) <= 65536 for part in parts))
        self.assertEqual(98318, sum(len(line) + 1 for part in parts for line in part))
        self.assertEqual(["RECORD_KEPT"] * 4, [disposition[COHORT[index]] for index in range(4)])
        self.assertEqual("RECORD_OVER_PART_CAP", disposition[COHORT[4]])  # over 65,536 by itself; later records still considered
        self.assertEqual("TRACKED_CAP_EXCLUDED", disposition[COHORT[5]])  # 98318 + 65536 > 114688
        self.assertEqual("TRACKED_CAP_EXCLUDED", disposition[COHORT[6]])  # every later record, however small

    def test_the_worst_case_sidecar_fits_its_budget(self):
        longest_doi = max(COHORT, key=len)
        longest_outcome = max(vm.CR_PROVENANCE_OUTCOMES + ("SKIPPED",), key=len)
        line = cap.provenance_line(longest_doi, longest_outcome, 9999, "2026-11-05T12:00:00Z", "f" * 64, 262144, "e" * 64)
        provenance_bytes = 33 * (len(line) + 1)
        presence = cap.presence_counts([])

        def maximize(node):
            if isinstance(node, dict):
                return {key: maximize(value) for key, value in node.items()}
            return cap.MAX_COUNTER_VALUE if isinstance(node, int) else node

        presence = maximize(presence)
        run = {"run_state": "INTERRUPTED", "stop_reason": max(vm.CR_STOP_REASONS, key=len), "stop_doi": longest_doi, "get_attempts": 33,
               "cumulative_body_bytes": 4194304, "cumulative_body_bytes_complete": False, "started_at": "2026-11-05T12:00:00Z", "finished_at": "2026-11-05T12:00:00Z"}
        accounting = {key: 33 for key in vm.CR_ACCOUNTING_KEYS}
        accounting["total"] = 33
        parts = [{"path": f"{cap.TRACKED_BASE}.part-{index:02d}.jsonl", "sha256": "d" * 64, "bytes": 65536, "records": 33} for index in (1, 2, 3)]
        not_covered = [{"doi": longest_doi, "outcome": longest_outcome, "http_status": 9999} for _ in range(33)]
        hashes = {name: "c" * 64 for name in ("order", "policy", "script", "transport", "finalizer", "requests_jsonl", "marker", "batch_record")}
        meta = cap.build_meta(run, accounting, parts, {"path": cap.PROVENANCE_REL, "sha256": "b" * 64, "bytes": 65536, "lines": 33},
                              {"matching_responses": presence, "kept_records": presence}, not_covered, hashes)
        self.assertLessEqual(len(meta) + provenance_bytes, 49152, (len(meta), provenance_bytes))
        self.assertEqual(7, len(str(cap.MAX_COUNTER_VALUE)))

    def test_field_presence_counts_cover_the_listed_fields(self):
        items = [
            item("10.1/a", author=[
                {"given": "Zoë", "family": "Ng", "sequence": "first", "ORCID": "https://orcid.org/0000-0002-1825-0097", "authenticated-orcid": True,
                 "affiliation": [{"name": "U", "id": [{"id": "https://ror.org/x", "id-type": "ROR"}]}]},
                {"name": "A Consortium", "affiliation": []},
                {"given": "C", "family": "D", "ORCID": "http://orcid.org/0000-0002-1825-0097"},
            ], title=["One", "Two"], ISSN=["1", "2"]),
            item("10.1/b", **{"container-title": []}),
        ]
        counts = cap.presence_counts(items)
        self.assertEqual(2, counts["records"])
        self.assertEqual(1, counts["top_level_key_present"]["ISSN"])
        self.assertEqual(0, counts["top_level_key_present"]["ISBN"])
        self.assertEqual((1, 1, 1), (counts["title_multi_member"], counts["container_title_absent_or_blank"], counts["issn_multi_value"]))
        self.assertEqual((5, 1, 2), (counts["authors_total"], counts["author_organization_name"], counts["author_sequence_missing"]))
        self.assertEqual((2, 1, 1, 0, 1), (counts["author_orcid"], counts["author_orcid_https_form"], counts["author_orcid_http_form"],
                                           counts["author_orcid_other_form"], counts["author_authenticated_orcid"]))
        self.assertEqual((1, 1), (counts["affiliation_with_ror_id"], counts["author_non_ascii_name"]))
        self.assertEqual({name: "not requested" for name in cap.NOT_REQUESTED}, counts["not_requested"])

    def test_finalize_never_overwrites_and_refuses_without_a_marker(self):
        self.assertEqual(cap.EXIT_REFUSED, self.finalize()[0])  # nothing executed
        self.execute(FakeTransport())
        self.assertEqual(cap.EXIT_OK, self.finalize()[0])
        before = self.ws.tracked_files()
        code, _out, err = self.finalize()
        self.assertEqual(cap.EXIT_REFUSED, code)
        self.assertIn("nothing is overwritten", err)
        self.assertEqual(before, self.ws.tracked_files())

    def test_finalize_fails_closed_on_tampered_artifacts(self):
        self.execute(FakeTransport())
        body = self.ws.batch_dir / "05.body"
        body.write_bytes(body.read_bytes().replace(b"A test work title", b"B test work title"))
        code, _out, err = self.finalize()
        self.assertEqual(cap.EXIT_FAILED, code)
        self.assertIn("does not match its recorded length and sha256", err)
        self.assertEqual({}, self.ws.tracked_files())

    def test_finalize_fails_closed_when_the_log_disagrees_with_the_batch_record(self):
        self.execute(FakeTransport())
        log = self.ws.batch_dir / cap.REQUESTS_NAME
        log.write_bytes(log.read_bytes() + b"\n")
        code, _out, err = self.finalize()
        self.assertEqual(cap.EXIT_FAILED, code)
        self.assertEqual({}, self.ws.tracked_files())

    def test_finalize_fails_when_the_sidecar_would_exceed_its_budget(self):
        self.execute(FakeTransport())
        with mock.patch.object(cap, "SIDECAR_BUDGET", 100):
            code, _out, err = self.finalize()
        self.assertEqual(cap.EXIT_FAILED, code)
        self.assertIn("nothing is dropped", err)
        self.assertEqual({}, self.ws.tracked_files())

    def test_finalize_is_deterministic_for_the_same_artifacts(self):
        self.execute(FakeTransport())
        first = fx.final_for(self.ws)
        second = fx.final_for(self.ws)
        self.assertEqual((first["meta"], first["provenance"], first["parts"]), (second["meta"], second["provenance"], second["parts"]))


# ---------------------------------------------------------------------------------------------
# The transport module (no socket is ever opened)
# ---------------------------------------------------------------------------------------------


class Durability(WorkspaceCase):
    def test_every_log_line_body_and_record_is_fsynced(self):
        calls = []
        with mock.patch("os.fsync", side_effect=lambda descriptor: calls.append(descriptor)):
            self.execute(FakeTransport())
        # marker + 33 start + 33 outcome lines + 33 bodies + batch record
        self.assertEqual(1 + 33 + 33 + 33 + 1, len(calls))


class Transport(unittest.TestCase):
    def test_only_api_crossref_org_and_the_fixed_shape_are_allowed(self):
        self.assertEqual(("api.crossref.org",), transport_module.ALLOWED_HOSTS)
        for doi in COHORT:
            self.assertEqual("api.crossref.org", transport_module.split_url(cap.build_url(doi))[0])
        select = ",".join(cap.SELECT)
        for url in (
            f"https://api.openalex.org/works/doi:10.1/x?select=id",
            f"http://api.crossref.org/works?filter=doi:10.1007/x&rows=1&select={select}",
            f"https://api.crossref.org:8443/works?filter=doi:10.1007/x&rows=1&select={select}",
            f"https://api.crossref.org/works?filter=doi:10.1007/x&rows=1&select={select}&mailto=a",
            f"https://api.crossref.org/works?filter=doi:10.1007/x&rows=2&select={select}",
            f"https://api.crossref.org/members?filter=doi:10.1007/x&rows=1&select={select}",
        ):
            with self.subTest(url=url), self.assertRaises(transport_module.TransportRefused):
                transport_module.split_url(url)

    def test_refusals_happen_before_any_connection_object_exists(self):
        url = cap.build_url(COHORT[0])
        with mock.patch.object(transport_module.http.client, "HTTPSConnection", side_effect=AssertionError("connection")) as connection:
            for method, headers in (
                ("POST", cap.REQUEST_HEADERS),
                ("GET", dict(cap.REQUEST_HEADERS, Cookie="x")),
                ("GET", dict(cap.REQUEST_HEADERS, **{"Accept-Encoding": "gzip"})),
            ):
                with self.subTest(method=method, headers=headers), self.assertRaises(transport_module.TransportRefused):
                    transport_module.HttpsTransport().request(method, url, headers, 15.0, 30.0)
            with self.assertRaises(transport_module.TransportRefused):
                transport_module.HttpsTransport().request("GET", url, cap.REQUEST_HEADERS, float("inf"), 30.0)
        connection.assert_not_called()

    def test_reads_are_clamped_and_never_return_more_than_requested(self):
        class Underlying:
            def __init__(self, data):
                self.data, self.asked = data, []

            def read1(self, size):
                self.asked.append(size)
                return self.data

            def read(self, size):
                raise AssertionError("the transport reads with read1 only")

            def getheaders(self):
                return [("Content-Length", "5"), ("Content-Length", "6")]

            status = 200

        under = Underlying(b"z" * 70000)
        response = transport_module.HttpsResponse(mock.Mock(), under)
        self.assertEqual("5, 6", response.headers["content-length"])
        with self.assertRaises(transport_module.OversizedRead) as caught:
            response.read(100000)
        self.assertEqual([65536], under.asked)
        self.assertEqual(65536, len(caught.exception.partial))

    def test_an_incomplete_read_becomes_a_truncated_body_with_its_partial_bytes(self):
        class Underlying:
            status = 200

            def read1(self, size):
                raise transport_module.http.client.IncompleteRead(b"abc", 10)

            def getheaders(self):
                return []

        response = transport_module.HttpsResponse(mock.Mock(), Underlying())
        with self.assertRaises(transport_module.IncompleteBody) as caught:
            response.read(10)
        self.assertEqual(("incomplete", b"abc"), (caught.exception.kind, caught.exception.partial))
        self.assertEqual("TRUNCATED_BODY", cap._classify_error(caught.exception))

    def test_the_pilot_transport_is_unchanged_and_not_used(self):
        digest = hashlib.sha256((fx.REAL / "datasets/scripts/api_pilot_transport.py").read_bytes()).hexdigest()
        self.assertEqual("8a57d3a8f7ea94cc53bd9c9860284bd6c773094ad0e917eea4936842e1aa9ed8", digest)
        source = (fx.REAL / "datasets/scripts/capture_crossref_cohort.py").read_text(encoding="utf-8")
        self.assertNotIn("api_pilot_transport", source)
        self.assertIn("import crossref_cohort_transport", source)


if __name__ == "__main__":
    unittest.main()
