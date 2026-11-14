"""Independent loopback tests of the openalex-venue-year transport and capture diagnostics and repairs (work order 5A-TE-14,
human order 223 section 2, record 233), updated for the bundled pre-b2 repair (work order 5A-TE-18, human order 276
section 2, record 293): the batch id now comes from the batch directory, every shape check uses fullmatch, and the raw
credit headers are copied into the log only in their numeric-token shape (record 242).

Derived from datasets/scripts/openalex_venue_year_transport.py, datasets/scripts/capture_openalex_venue_year.py and
datasets/schemas/api-capture.md, not from the owner's tests. Every connection goes to a TLS server on 127.0.0.1 (see
loopback_tls.py); no OpenAlex request, no external network, no AWS. Temporary files live only in TemporaryDirectory
objects created and removed by the tests. Run with:

    python3 -B -m unittest discover -s tests/datasets

What these tests do NOT show: the cause of the b1 R1 failure at OpenAlex (they reproduce a local signature that matches it),
behaviour on another CPython or OpenSSL build (reset and ragged-EOF classes are platform-bound), or any live billing.
"""
from __future__ import annotations

import copy
import gc
import hashlib
import json
import subprocess
import tempfile
import threading
import time
import unittest
import warnings
from pathlib import Path
from types import SimpleNamespace

from loopback_tls import (BODY, BODY_MARKER, HEADER_MARKER, REASON_MARKER, REPO_ROOT, RESPONSE_MARKERS, SCRIPTS,
                          LoopbackServer, TestPki, ensure_scripts_on_path, load_module_from_source,
                          loopback_connection_class, response_head)

ensure_scripts_on_path()
import capture_openalex_venue_year as CAPTURE  # noqa: E402
import finalize_openalex_venue_year as FINALIZE  # noqa: E402
import openalex_venue_year_transport as TRANSPORT  # noqa: E402

POLICY = json.loads((REPO_ROOT / "datasets" / "sampling-policy" / "openalex-venue-year-v1.json").read_bytes())
R1 = POLICY["requests"]["stage_r"][0]
NOW = "2026-11-09T00:00:00Z"
# The code that ran batch b1: original commit 4255f3b2, read at its sanitized image (record 902; sanitization/commit-map.tsv).
# Only the transport and capture sources are read there, never the policy file.
ORIGINAL_B1_COMMIT = "4255f3b2b1d05eb6d2823fd5bb9f0089e48197f3"
B1_COMMIT = "a38e09aff0eabb669ebe9fb359e32d0d32af6fd6"
B1_TRANSPORT_SHA256 = "ce080e8426eb3270e4c18d613e586a1fe0bfcb2bc3caf87be4841d8d9fdf6f74"
B1_CAPTURE_SHA256 = "72bdedad9afb5331fc0f103292ccbc77800a552923c2ed7fe26905d1512471e5"
CT = "application/json; charset=utf-8"
ABSENT = object()
NEW_LINE_FIELDS = {"framing_headers", "credits_header_observed", "failure_class", "failure_phase"}
NEW_REPORT_FIELDS = {"credits_header_observed_total", "stop_diagnostics"}
LONG_CT = "application/json; x=" + HEADER_MARKER * 20  # 280 header-token characters: over the 128-character limit
B1_BATCH_ID = "openalex-venue-year-2026-11-08-b1"
# Record 242 / 293 item 7: a credit header outside [0-9A-Za-z .,+-]{0,32} is logged as "unrecognized". A trailing tab is
# outside that shape but still an unsigned integer once stripped, so the log and the credit stop disagree on purpose.
CREDITS_WITH_TAB = "10\t"
REMAINING_WITH_TAB = "990\t"
CREDITS_WITH_MARKER = "10; " + HEADER_MARKER * 3


def test_policy(read_timeout: float = 5.0, deadline: float = 10.0) -> dict:
    policy = copy.deepcopy(POLICY)
    policy["bounds"].update(connect_timeout_seconds=5.0, read_timeout_seconds=read_timeout, request_deadline_seconds=deadline)
    return policy


# ----------------------------------------------------------------------------------------------------------------------
# Server scripts. Each runs after the TLS handshake and after the whole request was read.
# ----------------------------------------------------------------------------------------------------------------------


def _finish(conn, state, notify=True):
    if notify:
        conn.close_notify()
    state["client_closed"] = conn.wait_client_close()


def s_close_split(conn, state):  # Repair A: "Connection: close", body in a later record than the headers
    conn.send(response_head(framing={"Content-Length": len(BODY)}))
    time.sleep(0.3)
    conn.send(BODY)
    _finish(conn, state)


def s_close_same_record(conn, state):  # control: headers and body in one record, so the body is buffered with them
    conn.send(response_head(framing={"Content-Length": len(BODY)}) + BODY)
    _finish(conn, state)


def s_keepalive_split(conn, state):  # no "Connection: close": http.client does not hand the socket to the response
    conn.send(response_head(framing={"Content-Length": len(BODY)}, connection_close=False))
    time.sleep(0.3)
    conn.send(BODY)
    _finish(conn, state)


def s_cl_truncated_notify(conn, state):  # Repair B: 20 of 200 stated bytes, then close_notify
    conn.send(response_head(framing={"Content-Length": 200}))
    time.sleep(0.2)
    conn.send(BODY[:20])
    time.sleep(0.1)
    _finish(conn, state)


def s_cl_truncated_keepalive(conn, state):  # Repair B without "Connection: close", so b1's socket stays usable
    conn.send(response_head(framing={"Content-Length": 200}, connection_close=False))
    time.sleep(0.2)
    conn.send(BODY[:20])
    time.sleep(0.1)
    _finish(conn, state)


def s_cl_truncated_ragged(conn, state):  # Repair B: 20 of 200 stated bytes, then a TCP close without close_notify
    conn.send(response_head(framing={"Content-Length": 200}))
    time.sleep(0.2)
    conn.send(BODY[:20])
    time.sleep(0.1)
    conn.close()


def s_chunked_complete(conn, state):
    conn.send(response_head(framing={"Transfer-Encoding": "chunked"}))
    time.sleep(0.2)
    half = len(BODY) // 2
    conn.send(b"%x\r\n" % half + BODY[:half] + b"\r\n")
    time.sleep(0.1)
    conn.send(b"%x\r\n" % (len(BODY) - half) + BODY[half:] + b"\r\n0\r\n\r\n")
    _finish(conn, state)


def s_chunked_truncated(conn, state):  # a 200-byte chunk announced, 20 bytes sent, then close_notify
    conn.send(response_head(framing={"Transfer-Encoding": "chunked"}))
    time.sleep(0.2)
    conn.send(b"c8\r\n" + BODY[:20])
    time.sleep(0.1)
    _finish(conn, state)


def s_reset_after_headers(conn, state):
    conn.send(response_head(framing={"Content-Length": 200}))
    time.sleep(0.3)
    conn.reset()


def s_tls_garbage_after_headers(conn, state):  # an application-data record that cannot decrypt
    conn.send(response_head(framing={"Content-Length": 200}))
    time.sleep(0.3)
    conn.raw(b"\x17\x03\x03\x00\x20" + bytes(range(32)))
    state["client_closed"] = conn.wait_client_close()


def s_body_stall(conn, state):  # 10 of 200 bytes, then silence until the client gives up
    conn.send(response_head(framing={"Content-Length": 200}))
    time.sleep(0.1)
    conn.send(BODY[:10])
    state["client_closed"] = conn.wait_client_close()


def s_reset_before_status(conn, state):
    conn.reset()


def s_close_before_status(conn, state):
    _finish(conn, state)


def s_tls_garbage_before_status(conn, state):
    conn.raw(b"\x17\x03\x03\x00\x20" + bytes(range(32)))
    state["client_closed"] = conn.wait_client_close()


def s_header_stall(conn, state):
    state["client_closed"] = conn.wait_client_close()


def s_bad_status_line(conn, state):
    conn.send(("HTTP/1.1 2x0 " + REASON_MARKER + "\r\n\r\n").encode("ascii"))
    _finish(conn, state)


def s_credit_headers_with_tab(conn, state):  # record 242: both credit headers outside the logged shape, both parsable
    conn.send(response_head(framing={"Content-Length": len(BODY)}, credits=CREDITS_WITH_TAB, remaining=REMAINING_WITH_TAB) + BODY)
    _finish(conn, state)


def s_credit_header_with_marker(conn, state):  # record 242: response text in the credit header is never copied
    conn.send(response_head(framing={"Content-Length": len(BODY)}, credits=CREDITS_WITH_MARKER) + BODY)
    _finish(conn, state)


def s_long_content_type(conn, state):
    conn.send(response_head(framing={"Content-Length": len(BODY)}, content_type=LONG_CT))
    time.sleep(0.1)
    conn.send(BODY)
    _finish(conn, state)


DEADLINE_FLAG = threading.Event()


def s_deadline_in_body(conn, state):  # the transport clock jumps past the deadline after the headers were read
    conn.send(response_head(framing={"Content-Length": 200}))
    time.sleep(0.4)
    DEADLINE_FLAG.set()
    conn.send(BODY[:1])
    state["client_closed"] = conn.wait_client_close()


def jumping_clock():
    return time.monotonic() + (1e6 if DEADLINE_FLAG.is_set() else 0.0)


# ----------------------------------------------------------------------------------------------------------------------
# Scenarios: the server script, client settings and the expected request line (ABSENT means the key must not exist).
# ----------------------------------------------------------------------------------------------------------------------

FRAMING_CL = {"content-length": str(len(BODY)), "content-type": CT}
FRAMING_CL200 = {"content-length": "200", "content-type": CT}
FRAMING_TE = {"transfer-encoding": "chunked", "content-type": CT}


def ok(framing):
    return {"outcome": "HTTP_200", "http_status": 200, "failure_class": ABSENT, "failure_phase": ABSENT, "framing_headers": framing,
            "credits_header_observed": 10, "credits_used": 10, "raw_body_byte_length": len(BODY),
            "credits_used_header": "10", "remaining_header": "990"}


def failed(outcome, classes, phase, framing, observed, length, status=200):
    headers_arrived = framing is not ABSENT  # record 242: the conforming credit headers are logged as sent
    return {"outcome": outcome, "http_status": status, "failure_class": set(classes), "failure_phase": phase,
            "framing_headers": framing, "credits_header_observed": observed, "credits_used": ABSENT,
            "raw_body_byte_length": length, "credits_used_header": "10" if headers_arrived else ABSENT,
            "remaining_header": "990" if headers_arrived else ABSENT}


SCENARIOS = {
    "close_split": dict(script=s_close_split, expect=ok(FRAMING_CL)),
    "close_same_record": dict(script=s_close_same_record, expect=ok(FRAMING_CL)),
    "keepalive_split": dict(script=s_keepalive_split, expect=ok(FRAMING_CL)),
    "cl_truncated_notify": dict(script=s_cl_truncated_notify,
                                expect=failed("PROTOCOL_ERROR", ["IncompleteBody"], "body", FRAMING_CL200, 10, 20)),
    "cl_truncated_keepalive": dict(script=s_cl_truncated_keepalive,
                                   expect=failed("PROTOCOL_ERROR", ["IncompleteBody"], "body", FRAMING_CL200, 10, 20)),
    "cl_truncated_ragged": dict(script=s_cl_truncated_ragged,
                                expect=failed("PROTOCOL_ERROR", ["IncompleteBody"], "body", FRAMING_CL200, 10, 20)),
    "chunked_complete": dict(script=s_chunked_complete, expect=ok(FRAMING_TE)),
    "chunked_truncated": dict(script=s_chunked_truncated,
                              expect=failed("PROTOCOL_ERROR", ["IncompleteRead"], "body", FRAMING_TE, 10, 20)),
    # api-capture.md LIMIT: on CPython 3.12.3 / OpenSSL 3.0.13 a reset reads as an end of stream; a platform that surfaces
    # the reset itself would give ConnectionResetError. Both are a body-phase PROTOCOL_ERROR.
    "reset_after_headers": dict(script=s_reset_after_headers,
                                expect=failed("PROTOCOL_ERROR", ["IncompleteBody", "ConnectionResetError"], "body",
                                              FRAMING_CL200, 10, 0)),
    "tls_garbage_after_headers": dict(script=s_tls_garbage_after_headers,
                                      expect=failed("PROTOCOL_ERROR", ["SSLError"], "body", FRAMING_CL200, 10, 0)),
    "body_stall": dict(script=s_body_stall, read_timeout=0.5,
                       expect=failed("TIMEOUT", ["TimeoutError"], "body", FRAMING_CL200, 10, 10)),
    "deadline_in_body": dict(script=s_deadline_in_body, clock=jumping_clock,
                             expect=failed("TIMEOUT", ["RequestDeadline"], "body", FRAMING_CL200, 10, 1)),
    "reset_before_status": dict(script=s_reset_before_status,
                                expect=failed("PROTOCOL_ERROR", ["RemoteDisconnected", "ConnectionResetError"], "headers",
                                              ABSENT, ABSENT, 0, status=None)),
    "close_before_status": dict(script=s_close_before_status,
                                expect=failed("PROTOCOL_ERROR", ["RemoteDisconnected"], "headers", ABSENT, ABSENT, 0, status=None)),
    "tls_garbage_before_status": dict(script=s_tls_garbage_before_status,
                                      expect=failed("PROTOCOL_ERROR", ["SSLError"], "headers", ABSENT, ABSENT, 0, status=None)),
    "header_stall": dict(script=s_header_stall, read_timeout=0.5,
                         expect=failed("TIMEOUT", ["TimeoutError"], "headers", ABSENT, ABSENT, 0, status=None)),
    "bad_status_line": dict(script=s_bad_status_line,
                            expect=failed("PROTOCOL_ERROR", ["BadStatusLine"], "headers", ABSENT, ABSENT, 0, status=None)),
    # Record 242: the log holds "unrecognized" for both headers, while the credit stops read the raw values, which strip to
    # unsigned integers, so the answer is accepted and its 10 credits are counted.
    "credit_headers_with_tab": dict(script=s_credit_headers_with_tab,
                                    expect=dict(ok(FRAMING_CL), credits_used_header="unrecognized", remaining_header="unrecognized")),
    # Record 242: a credit header with response text is logged as "unrecognized" (the marker never reaches the log) and the
    # raw value, not an unsigned integer, stops the stage exactly as before the repair.
    "credit_header_with_marker": dict(script=s_credit_header_with_marker,
                                      expect={"outcome": "CREDIT_HEADER_UNPARSABLE", "http_status": 200, "failure_class": ABSENT,
                                              "failure_phase": ABSENT, "framing_headers": FRAMING_CL, "credits_header_observed": None,
                                              "credits_used": None, "raw_body_byte_length": len(BODY),
                                              "credits_used_header": "unrecognized", "remaining_header": "990"}),
    "long_content_type": dict(script=s_long_content_type,
                              expect=ok({"content-length": str(len(BODY)), "content-type": "unrecognized"})),
    "untrusted_certificate": dict(script=None, trust=False,
                                  expect={"outcome": "CONNECT_FAILED", "http_status": None, "failure_class": ABSENT,
                                          "failure_phase": ABSENT, "framing_headers": ABSENT, "credits_header_observed": ABSENT,
                                          "credits_used": ABSENT, "raw_body_byte_length": 0}),
}


def run_get(pki, name, *, transport_module=TRANSPORT, capture_module=CAPTURE):
    """One capture.get() for R1 against the loopback server running scenario `name`. Returns everything a test checks."""
    spec = SCENARIOS[name]
    DEADLINE_FLAG.clear()
    server = LoopbackServer(pki, spec["script"] or (lambda conn, state: None))
    seen: list = []
    kwargs = {"connection_class": loopback_connection_class(server.port, pki.ca_cert if spec.get("trust", True) else None, seen)}
    if spec.get("clock"):
        kwargs["clock"] = spec["clock"]
    transport = transport_module.HttpsTransport(**kwargs)
    with tempfile.TemporaryDirectory(prefix="te14-batch-") as tmp:
        policy = test_policy(read_timeout=spec.get("read_timeout", 5.0))
        capture = capture_module.Capture(policy, Path(tmp), "R", transport, now=lambda: NOW)
        capture.begin()
        stop = None
        with warnings.catch_warnings(record=True) as caught:
            warnings.simplefilter("always", ResourceWarning)
            try:
                capture.get("R1", R1["template"], R1["template"], R1["credits"], 12)
            except capture_module.Stop as exc:
                stop = exc
            state = server.join()
            gc.collect()
        log_text = (Path(tmp) / "stage-r" / CAPTURE.REQUESTS).read_text(encoding="utf-8")
        entries = [json.loads(line) for line in log_text.splitlines() if line.strip()]
        bodies = {p.name: p.read_bytes() for p in (Path(tmp) / "stage-r").glob("*.body")}
    DEADLINE_FLAG.clear()
    return SimpleNamespace(stop=stop, entries=entries, log_text=log_text, state=state, seen=seen, bodies=bodies,
                           capture=capture, warnings=[str(w.message) for w in caught if issubclass(w.category, ResourceWarning)])


def mismatches(result, expect) -> list[str]:
    problems = []
    if len(result.entries) != 1:
        return [f"{len(result.entries)} log lines, expected 1"]
    entry = result.entries[0]
    expected_stop = None if expect["outcome"] == "HTTP_200" else expect["outcome"]
    actual_stop = result.stop.outcome if result.stop is not None else None
    if actual_stop != expected_stop:
        problems.append(f"Stop {actual_stop!r} != {expected_stop!r}")
    for key, want in expect.items():
        if want is ABSENT:
            if key in entry:
                problems.append(f"{key} present ({entry[key]!r}), expected absent")
        elif key not in entry:
            problems.append(f"{key} absent, expected {want!r}")
        elif isinstance(want, set):
            if entry[key] not in want:
                problems.append(f"{key} {entry[key]!r} not in {sorted(want)}")
        elif entry[key] != want:
            problems.append(f"{key} {entry[key]!r} != {want!r}")
    for marker in RESPONSE_MARKERS:
        if marker in result.log_text:
            problems.append(f"response text {marker} appears in the request log")
    return problems


def git_show(path: str) -> str:
    out = subprocess.run(["git", "-C", str(REPO_ROOT), "show", f"{B1_COMMIT}:{path}"], check=True, capture_output=True, timeout=60)
    return out.stdout.decode("utf-8")


class LoopbackCase(unittest.TestCase):
    pki: TestPki

    @classmethod
    def setUpClass(cls):
        cls.pki = TestPki()

    @classmethod
    def tearDownClass(cls):
        cls.pki.cleanup()

    def check(self, name, **modules):
        result = run_get(self.pki, name, **modules)
        self.assertEqual(mismatches(result, SCENARIOS[name]["expect"]), [], f"scenario {name}")
        return result


# ----------------------------------------------------------------------------------------------------------------------
# (1) The current transport and capture against every scenario
# ----------------------------------------------------------------------------------------------------------------------


class CurrentTransportScenarios(LoopbackCase):
    def test_close_split_repair_a_reads_the_whole_body(self):
        result = self.check("close_split")
        self.assertEqual(list(result.bodies.values()), [BODY])
        self.assertTrue(result.state["client_closed"], "the client must close the socket after the answer")
        self.assertEqual(result.warnings, [], "no socket may be left for the garbage collector")

    def test_request_is_the_fixed_keyless_get_with_verification_on(self):
        result = self.check("close_split")
        head = result.state["request"].split(b"\r\n\r\n", 1)[0].decode("ascii").split("\r\n")
        self.assertEqual(head[0], "GET /sources?search=design%20automation%20conference&per_page=50 HTTP/1.1")
        headers = {line.split(":", 1)[0].lower(): line.split(":", 1)[1].strip() for line in head[1:]}
        self.assertEqual(headers["host"], "api.openalex.org")
        self.assertEqual(headers["connection"], "close")
        self.assertEqual(headers["accept-encoding"], "identity")
        self.assertEqual(set(headers), {"host", "connection", "accept-encoding", "accept", "user-agent"})
        self.assertEqual(result.seen[0]["host"], "api.openalex.org")
        self.assertEqual(result.seen[0]["port"], 443)
        self.assertTrue(result.seen[0]["check_hostname"])
        import ssl
        self.assertEqual(result.seen[0]["verify_mode"], ssl.CERT_REQUIRED)

    def test_close_same_record(self):
        self.check("close_same_record")

    def test_keepalive_split(self):
        result = self.check("keepalive_split")
        self.assertTrue(result.state["client_closed"])
        self.assertEqual(result.warnings, [])

    def test_content_length_truncated_with_close_notify_repair_b(self):
        result = self.check("cl_truncated_notify")
        self.assertEqual(list(result.bodies.values()), [BODY[:20]], "bytes read before the failure are retained")

    def test_content_length_truncated_keepalive_repair_b(self):
        self.check("cl_truncated_keepalive")

    def test_content_length_truncated_without_close_notify_repair_b(self):
        self.check("cl_truncated_ragged")

    def test_chunked_complete(self):
        result = self.check("chunked_complete")
        self.assertEqual(list(result.bodies.values()), [BODY])

    def test_chunked_truncated(self):
        self.check("chunked_truncated")

    def test_reset_after_headers(self):
        result = self.check("reset_after_headers")
        print(f"\n[te14] reset_after_headers failure_class observed: {result.entries[0]['failure_class']}")

    def test_tls_failure_after_headers(self):
        self.check("tls_garbage_after_headers")

    def test_body_stall_is_timeout_not_protocol_error(self):
        result = self.check("body_stall")
        self.assertEqual(result.warnings, [])

    def test_spent_deadline_in_body_is_request_deadline(self):
        self.check("deadline_in_body")

    def test_reset_before_status_line(self):
        result = self.check("reset_before_status")
        print(f"\n[te14] reset_before_status failure_class observed: {result.entries[0]['failure_class']}")

    def test_close_before_status_line(self):
        self.check("close_before_status")

    def test_tls_failure_before_status_line(self):
        self.check("tls_garbage_before_status")

    def test_header_stall(self):
        self.check("header_stall")

    def test_bad_status_line_text_never_logged(self):
        result = self.check("bad_status_line")
        self.assertNotIn(REASON_MARKER, json.dumps(result.capture.stop_diagnostics))

    def test_long_framing_value_recorded_as_unrecognized_and_not_copied(self):
        self.check("long_content_type")

    def test_credit_headers_outside_the_shape_are_logged_unrecognized_and_still_counted(self):
        result = self.check("credit_headers_with_tab")
        self.assertIsNone(result.stop)
        self.assertEqual(result.capture.credits_spent, 10, "the stop and the accounting read the raw header, not the log value")

    def test_credit_header_with_response_text_is_not_copied_and_stops_as_before(self):
        result = self.check("credit_header_with_marker")
        self.assertEqual(result.capture.credits_spent, 0)

    def test_untrusted_certificate_is_connect_failed_without_diagnostics(self):
        result = self.check("untrusted_certificate")
        self.assertIsNone(result.capture.stop_diagnostics)

    def test_stop_diagnostics_follow_the_line(self):
        for name in ("cl_truncated_notify", "reset_before_status", "body_stall"):
            with self.subTest(name=name):
                result = self.check(name)
                entry = result.entries[0]
                want = {"seq": 1, "outcome": entry["outcome"], "failure_class": entry["failure_class"],
                        "failure_phase": entry["failure_phase"]}
                if "framing_headers" in entry:
                    want["framing_headers"] = entry["framing_headers"]
                self.assertEqual(result.capture.stop_diagnostics, want)
                self.assertEqual(result.capture.credits_spent, 0)
                self.assertEqual(result.capture.credits_header_observed, entry.get("credits_header_observed") or 0)

    def test_stage_r_report_counts_header_credits_separately_and_finalizer_agrees(self):
        report, log_text, record, _ = run_stage_r_once(self.pki, "cl_truncated_notify")
        self.assertEqual(report["stopped_by"], {"outcome": "PROTOCOL_ERROR", "seq": 1})
        self.assertEqual(report["credits_used_total"], 0)
        self.assertEqual(report["credits_header_observed_total"], 10)
        self.assertEqual(report["stop_diagnostics"], {"seq": 1, "outcome": "PROTOCOL_ERROR", "failure_class": "IncompleteBody",
                                                      "failure_phase": "body", "framing_headers": FRAMING_CL200})
        for marker in RESPONSE_MARKERS:
            self.assertNotIn(marker, json.dumps(report))
            self.assertNotIn(marker, log_text)
        self.assertEqual(record["stage_r"]["stop"], {"seq": 1, "outcome": "PROTOCOL_ERROR"})
        self.assertEqual(record["stage_r"]["credits_used"], 0)
        self.assertEqual(record["stage_r"]["cumulative_body_bytes"], 20)


def run_stage_r_once(pki, name, *, transport_module=TRANSPORT, capture_module=CAPTURE, batch_name="te18-batch"):
    """run_stage_r with R1 answered by scenario `name` (the stage stops at R1), then the CURRENT finalizer over the batch.
    The batch directory is <temporary directory>/<batch_name>; the capture is given no batch id (work order 5A-TE-18), so the
    current capture names the batch after its directory. Returns the report, the log, the batch record and the marker."""
    spec = SCENARIOS[name]
    server = LoopbackServer(pki, spec["script"])
    transport = transport_module.HttpsTransport(connection_class=loopback_connection_class(server.port, pki.ca_cert, []))
    with tempfile.TemporaryDirectory(prefix="te14-stage-") as tmp:
        batch_dir = Path(tmp) / batch_name
        policy = test_policy(read_timeout=spec.get("read_timeout", 5.0))
        capture = capture_module.Capture(policy, batch_dir, "R", transport, now=lambda: NOW)
        report = capture_module.run_stage_r(policy, capture)
        server.join()
        log_text = (batch_dir / "stage-r" / CAPTURE.REQUESTS).read_text(encoding="utf-8")
        on_disk = json.loads((batch_dir / "stage-r" / CAPTURE.STAGE_R_REPORT).read_bytes())
        if on_disk != report:
            raise AssertionError("the written Stage R report differs from the returned one")
        marker = json.loads((batch_dir / "stage-r" / CAPTURE.MARKER).read_bytes())
        record = FINALIZE.finalize(batch_dir, policy)
    return report, log_text, record, marker


# ----------------------------------------------------------------------------------------------------------------------
# (2) The b1 transport (ce080e84...) fails the Repair-A case; the repaired one passes
# (3) Historical fields keep their meaning; a b1 log and report still parse with the current readers
# ----------------------------------------------------------------------------------------------------------------------


class B1Comparison(LoopbackCase):
    @classmethod
    def setUpClass(cls):
        super().setUpClass()
        cls._tmp = tempfile.TemporaryDirectory(prefix="te14-b1-")
        transport_source = git_show("datasets/scripts/openalex_venue_year_transport.py")
        capture_source = git_show("datasets/scripts/capture_openalex_venue_year.py")
        cls.transport_sha = hashlib.sha256(transport_source.encode("utf-8")).hexdigest()
        cls.capture_sha = hashlib.sha256(capture_source.encode("utf-8")).hexdigest()
        cls.b1_transport = load_module_from_source("te14_b1_transport", transport_source, Path(cls._tmp.name))
        cls.b1_capture = load_module_from_source("te14_b1_capture", capture_source, Path(cls._tmp.name))

    @classmethod
    def tearDownClass(cls):
        cls._tmp.cleanup()
        super().tearDownClass()

    def test_b1_sources_are_the_pinned_ones(self):
        self.assertEqual(self.transport_sha, B1_TRANSPORT_SHA256)
        self.assertEqual(self.capture_sha, B1_CAPTURE_SHA256)

    def test_b1_transport_fails_the_repair_a_case_and_current_passes(self):
        b1 = run_get(self.pki, "close_split", transport_module=self.b1_transport)
        entry = b1.entries[0]
        self.assertEqual(b1.stop.outcome, "PROTOCOL_ERROR")
        self.assertEqual(entry["http_status"], 200)
        self.assertEqual(entry["raw_body_byte_length"], 0)
        # What the new diagnostics would have shown for b1 R1 (record 233): class OSError, phase body, 10 header credits
        # observed and none accounted.
        self.assertEqual(entry["failure_class"], "OSError")
        self.assertEqual(entry["failure_phase"], "body")
        self.assertEqual(entry["credits_header_observed"], 10)
        self.assertNotIn("credits_used", entry)
        current = run_get(self.pki, "close_split")
        self.assertEqual(mismatches(current, SCENARIOS["close_split"]["expect"]), [])

    def test_b1_transport_controls_keepalive_and_same_record_pass(self):
        for name in ("keepalive_split", "close_same_record"):
            with self.subTest(name=name):
                result = run_get(self.pki, name, transport_module=self.b1_transport)
                self.assertEqual(mismatches(result, SCENARIOS[name]["expect"]), [])

    def test_b1_transport_truncated_content_length_was_returned_as_complete(self):
        # Keep-alive, so the b1 socket-lifetime defect does not mask it (with "Connection: close" b1 fails earlier, EBADF).
        result = run_get(self.pki, "cl_truncated_keepalive", transport_module=self.b1_transport)
        self.assertIsNone(result.stop, "b1 accepted the short body at the GET level (it failed later as MALFORMED_JSON)")
        self.assertEqual(result.entries[0]["outcome"], "HTTP_200")
        self.assertEqual(result.entries[0]["raw_body_byte_length"], 20)
        current = run_get(self.pki, "cl_truncated_keepalive")
        self.assertEqual(mismatches(current, SCENARIOS["cl_truncated_keepalive"]["expect"]), [])

    def test_b1_line_fields_keep_their_values_in_current_lines(self):
        for name in ("close_split", "cl_truncated_notify", "chunked_truncated", "reset_before_status", "body_stall",
                     "untrusted_certificate"):
            with self.subTest(name=name):
                old = run_get(self.pki, name, capture_module=self.b1_capture).entries
                new = run_get(self.pki, name).entries
                self.assertEqual(len(old), 1)
                self.assertEqual(len(new), 1)
                old_line, new_line = old[0], new[0]
                self.assertLessEqual(set(old_line), set(new_line))
                self.assertLessEqual(set(new_line) - set(old_line), NEW_LINE_FIELDS)
                for key in old_line:
                    self.assertEqual(new_line[key], old_line[key], f"{name}: {key} changed meaning")

    def test_b1_stage_r_report_and_log_parse_with_the_current_finalizer(self):
        """Work order 5A-TE-18 update. Both runs use a batch directory named after b1's batch id. What this proves: a b1-code
        Stage R report and log parse under the current finalizer with identical accounting, and when the current capture
        runs in b1's directory every b1 report field, batch_id included, keeps its value; only the two diagnostic fields
        are added. The batch_id now comes from the batch directory (see the next test), no longer from a b1 constant."""
        old_report, old_log, old_record, old_marker = run_stage_r_once(self.pki, "close_split", transport_module=self.b1_transport,
                                                                       capture_module=self.b1_capture, batch_name=B1_BATCH_ID)
        self.assertEqual(old_report["batch_id"], B1_BATCH_ID)
        self.assertEqual(old_marker["batch_id"], B1_BATCH_ID)
        self.assertEqual(old_record["batch_id"], B1_BATCH_ID, "the current finalizer takes the batch id from the b1 marker")
        self.assertEqual(old_report["stopped_by"], {"outcome": "PROTOCOL_ERROR", "seq": 1})
        self.assertNotIn("credits_header_observed_total", old_report)
        self.assertFalse(NEW_LINE_FIELDS & set(json.loads(old_log.splitlines()[0])), "a b1 line has none of the new fields")
        self.assertEqual(old_record["stage_r"]["attempted"], 1)
        self.assertEqual(old_record["stage_r"]["accepted"], 0)
        self.assertEqual(old_record["stage_r"]["stopped"], 1)
        self.assertEqual(old_record["stage_r"]["stop"], {"seq": 1, "outcome": "PROTOCOL_ERROR"})
        self.assertEqual(old_record["stage_r"]["credits_used"], 0)
        self.assertEqual(old_record["stage_r"]["cumulative_body_bytes"], 0)
        self.assertEqual(old_record["stage_r_stopped_by"], old_report["stopped_by"])
        # The same b1 transport under the current capture: every b1 report field keeps its value; only the new ones are added.
        new_report, _, new_record, new_marker = run_stage_r_once(self.pki, "close_split", transport_module=self.b1_transport,
                                                                 batch_name=B1_BATCH_ID)
        self.assertEqual(new_marker["batch_id"], B1_BATCH_ID)
        self.assertEqual(new_record["batch_id"], B1_BATCH_ID)
        self.assertLessEqual(set(old_report), set(new_report))
        self.assertEqual(set(new_report) - set(old_report), NEW_REPORT_FIELDS)
        for key in old_report:
            self.assertEqual(new_report[key], old_report[key], f"report {key} changed meaning")
        self.assertEqual(new_report["credits_header_observed_total"], 10)
        self.assertEqual(new_report["stop_diagnostics"]["failure_class"], "OSError")
        for key in ("attempted", "accepted", "stopped", "stop", "credits_used", "cumulative_body_bytes"):
            self.assertEqual(new_record["stage_r"][key], old_record["stage_r"][key])

    def test_batch_id_comes_from_the_batch_directory_not_from_b1(self):
        """Work order 5A-TE-18 (record 293 item 6). In a directory named after another batch, the b1 capture still wrote b1's
        hard-coded id into its marker and report; the current capture writes the directory's batch id into both, and the
        finalizer names the batch record after it. A batch id that is not the directory's name is refused."""
        other = "openalex-venue-year-2099-01-01-b3"
        old_report, _, old_record, old_marker = run_stage_r_once(self.pki, "close_split", transport_module=self.b1_transport,
                                                                 capture_module=self.b1_capture, batch_name=other)
        self.assertEqual((old_report["batch_id"], old_marker["batch_id"], old_record["batch_id"]), (B1_BATCH_ID,) * 3)
        new_report, _, new_record, new_marker = run_stage_r_once(self.pki, "close_split", transport_module=self.b1_transport,
                                                                 batch_name=other)
        self.assertEqual((new_report["batch_id"], new_marker["batch_id"], new_record["batch_id"]), (other,) * 3)
        with tempfile.TemporaryDirectory(prefix="te18-dir-") as tmp:
            with self.assertRaises(CAPTURE.Refusal):
                CAPTURE.Capture(test_policy(), Path(tmp) / other, "R", None, batch_id=B1_BATCH_ID)
            self.assertEqual(list(Path(tmp).iterdir()), [], "a refused batch id creates nothing")


# ----------------------------------------------------------------------------------------------------------------------
# Transport-level lifetime: the socket closes when the response's reader closes, as socket.makefile does
# ----------------------------------------------------------------------------------------------------------------------


def read_to_end_then_inspect(pki, transport_module):
    server = LoopbackServer(pki, s_close_split)
    transport = transport_module.HttpsTransport(connection_class=loopback_connection_class(server.port, pki.ca_cert, []))
    response = transport.request("GET", R1["template"], dict(CAPTURE.HEADERS), 5.0, 5.0, 10.0)
    try:
        body = b""
        while True:
            chunk = response.read(65536)
            if not chunk:
                break
            body += chunk
        closed_before_close = response._sock._sock_closed  # white-box: the documented lifetime, before close()
    finally:
        response.close()
    closed_after_close = response._sock._sock_closed
    server.join()
    return body, closed_before_close, closed_after_close


class SocketLifetime(LoopbackCase):
    def test_socket_released_when_http_client_closes_the_reader(self):
        body, before, after = read_to_end_then_inspect(self.pki, TRANSPORT)
        self.assertEqual(body, BODY)
        self.assertTrue(before, "after a complete Connection: close answer the reader is closed, so the socket must be")
        self.assertTrue(after)


# ----------------------------------------------------------------------------------------------------------------------
# (4) Mutation evidence: each repair and each diagnostic, mutated in a temporary copy, is caught by a scenario above
# ----------------------------------------------------------------------------------------------------------------------

T = "transport"
C = "capture"
MUTANTS = [
    # Repair A (socket lifetime)
    ("A1 DeadlineSocket.close closes at once (the b1 behaviour)", T,
     "        self._close_requested = True\n        if self._readers <= 0:\n            self.abort()",
     "        self._close_requested = True\n        self.abort()", "close_split"),
    ("A2 makefile does not count its reader", T, "        self._readers += 1\n", "", "close_split"),
    ("A3 closing the reader does not release the socket", T, "            self._owner._release_reader()\n",
     "            pass\n", "lifetime"),
    # Repair B (short Content-Length body)
    ("B1 a short Content-Length body is returned as complete", T,
     '        if not data and getattr(self._response, "length", None):', "        if False:", "cl_truncated_notify"),
    ("B2 the ragged-close variant of B1", T,
     '        if not data and getattr(self._response, "length", None):', "        if False:", "cl_truncated_ragged"),
    ("B3 the keep-alive variant of B1", T,
     '        if not data and getattr(self._response, "length", None):', "        if False:", "cl_truncated_keepalive"),
    # Diagnostics in the transport
    ("D1 no 'headers' phase", T, '            phase = "headers"\n', "", "reset_before_status"),
    ("D2 spent deadline raised as a plain TimeoutError", T, '            raise RequestDeadline("request deadline")\n',
     '            raise TimeoutError("request deadline")\n', "deadline_in_body"),
    ("D3 IncompleteRead not named as original_class", T,
     'raise IncompleteBody("IncompleteRead", bytes(exc.partial or b"")[:size], original_class=type(exc).__name__)',
     'raise IncompleteBody("IncompleteRead", bytes(exc.partial or b"")[:size])', "chunked_truncated"),
    ("D4 RequestSentFailure without original_class", T,
     "raise RequestSentFailure(type(exc).__name__, original_class=type(exc).__name__, failure_phase=phase)",
     "raise RequestSentFailure(type(exc).__name__, failure_phase=phase)", "tls_garbage_before_status"),
    # Diagnostics in the capture
    ("C1 failure_class ignores original_class", C,
     "    name = original if isinstance(original, str) else type(exc).__name__",
     "    name = type(exc).__name__", "chunked_truncated"),
    ("C2 credits_header_observed not recorded at header time", C,
     '            entry["credits_header_observed"] = observed_header_credits(headers)\n',
     '            entry["credits_header_observed"] = None\n', "cl_truncated_notify"),
    ("C3 framing_headers not recorded", C, '            entry["framing_headers"] = framing_headers(headers)\n', "",
     "cl_truncated_notify"),
    ("C4 body-phase PROTOCOL_ERROR without phase", C,
     '                    self.diagnose(entry, "PROTOCOL_ERROR", exc, "body")',
     '                    self.diagnose(entry, "PROTOCOL_ERROR", exc, None)', "cl_truncated_notify"),
    ("C5 body read timeout recorded as PROTOCOL_ERROR", C,
     "                except TimeoutError as exc:\n                    self.diagnose(entry, \"TIMEOUT\", exc, \"body\")",
     "                except ZeroDivisionError as exc:\n                    self.diagnose(entry, \"TIMEOUT\", exc, \"body\")",
     "body_stall"),
    ("C6 header credits not summed into credits_header_observed_total", C,
     '                self.credits_header_observed += entry["credits_header_observed"]\n', "                pass\n", "stage"),
    # Work order 5A-TE-18: the pattern now ends '{0,128}")' because it is applied with fullmatch (record 241 finding 4).
    ("C7 framing value length limit widened", C, '{0,128}")', '{0,1024}")', "long_content_type"),
    ("C8 framing value checked with match, so a 128-character prefix passes", C, "_FRAMING_VALUE_RE.fullmatch(headers[name])",
     "_FRAMING_VALUE_RE.match(headers[name])", "long_content_type"),
    # Record 242 (record 293 item 7): the credit headers in the log, and the stops that must still read the raw headers
    ("C9 raw credit header copied into the log unchecked", C,
     "    return value if _CREDIT_VALUE_RE.fullmatch(value) else UNRECOGNIZED\n", "    return value\n", "credit_header_with_marker"),
    ("C10 credit header shape checked with match, which accepts every value", C,
     "    return value if _CREDIT_VALUE_RE.fullmatch(value) else UNRECOGNIZED\n",
     "    return value if _CREDIT_VALUE_RE.match(value) else UNRECOGNIZED\n", "credit_header_with_marker"),
    ("C11 the credit stop reads the logged value instead of the raw header", C,
     "    header = headers.get(CREDIT_HEADER)\n    if header is not None:\n        if not _UINT_RE",
     "    header = logged_credit_header(headers, CREDIT_HEADER)\n    if header is not None:\n        if not _UINT_RE",
     "credit_headers_with_tab"),
    ("C12 the remaining-credit stop reads the logged value instead of the raw header", C,
     "            remaining = headers.get(REMAINING_HEADER)\n",
     "            remaining = logged_credit_header(headers, REMAINING_HEADER)\n", "credit_headers_with_tab"),
]

# Belt-and-braces closes that no loopback scenario can distinguish on CPython 3.12: http.client closes the response reader
# on every failure inside getresponse(), and HttpsResponse.close() closes the response before the connection, so the
# DeadlineSocket is already released when these explicit abort() calls run. They are reported, not asserted killed.
EQUIVALENT_MUTANTS = [
    ("A4 a failure inside request() does not abort the socket", T,
     "            connection.close()\n            if sock is not None:\n                sock.abort()\n\n        try:",
     "            connection.close()\n\n        try:", "header_stall"),
    ("A5 HttpsResponse.close does not abort the socket", T,
     "            self._connection.close()\n            if self._sock is not None:\n                self._sock.abort()",
     "            self._connection.close()", "keepalive_split"),
]


class Mutation(LoopbackCase):
    def setUp(self):
        self._tmp = tempfile.TemporaryDirectory(prefix="te14-mut-")
        self.transport_source = (SCRIPTS / "openalex_venue_year_transport.py").read_text(encoding="utf-8")
        self.capture_source = (SCRIPTS / "capture_openalex_venue_year.py").read_text(encoding="utf-8")

    def tearDown(self):
        self._tmp.cleanup()

    def probe(self, scenario, transport_module, capture_module) -> list[str]:
        if scenario == "lifetime":
            body, before, _ = read_to_end_then_inspect(self.pki, transport_module)
            return [] if (body == BODY and before) else [f"lifetime: body ok {body == BODY}, released {before}"]
        if scenario == "stage":
            report, _, _, _ = run_stage_r_once(self.pki, "cl_truncated_notify", transport_module=transport_module,
                                               capture_module=capture_module)
            return [] if report["credits_header_observed_total"] == 10 else ["credits_header_observed_total != 10"]
        result = run_get(self.pki, scenario, transport_module=transport_module, capture_module=capture_module)
        problems = mismatches(result, SCENARIOS[scenario]["expect"])
        if result.warnings:
            problems.append(f"ResourceWarning: {result.warnings}")
        if result.state.get("client_closed") is False:
            problems.append("the client never closed the socket")
        return problems

    def test_unmutated_probes_pass(self):
        for scenario in sorted({m[4] for m in MUTANTS}):
            with self.subTest(scenario=scenario):
                self.assertEqual(self.probe(scenario, TRANSPORT, CAPTURE), [])

    def test_each_mutant_is_killed(self):
        survivors = []
        for index, (label, target, old, new, scenario) in enumerate(MUTANTS):
            source = self.transport_source if target == T else self.capture_source
            self.assertEqual(source.count(old), 1, f"mutant {label}: the mutated text must occur exactly once")
            mutated = source.replace(old, new)
            module = load_module_from_source(f"te14_mutant_{index}", mutated, Path(self._tmp.name))
            transport_module, capture_module = (module, CAPTURE) if target == T else (TRANSPORT, module)
            problems = self.probe(scenario, transport_module, capture_module)
            print(f"\n[te14] mutant {label}: {'KILLED' if problems else 'SURVIVED'} by {scenario}"
                  + (f" ({problems[0]})" if problems else ""))
            if not problems:
                survivors.append(label)
        self.assertEqual(survivors, [], "surviving mutants")

    def test_equivalent_mutants_are_reported(self):
        for index, (label, target, old, new, scenario) in enumerate(EQUIVALENT_MUTANTS):
            source = self.transport_source if target == T else self.capture_source
            self.assertEqual(source.count(old), 1, f"mutant {label}: the mutated text must occur exactly once")
            module = load_module_from_source(f"te14_equivalent_{index}", source.replace(old, new), Path(self._tmp.name))
            problems = self.probe(scenario, module, CAPTURE)
            print(f"\n[te14] equivalent-candidate mutant {label}: {'KILLED' if problems else 'SURVIVED'} by {scenario}")


class DiagnosticHelpers(unittest.TestCase):
    """The recording rules of api-capture.md for values no real exception or server produced in the scenarios above."""

    def test_logged_credit_header_shape(self):
        """Record 242 (record 293 item 7): copied only when the whole value fullmatches [0-9A-Za-z .,+-]{0,32}."""
        name = "x-ratelimit-credits-used"
        for value, want in (("10", "10"), ("1" * 32, "1" * 32), ("1" * 33, "unrecognized"), ("10\n", "unrecognized"),
                            ("10\t", "unrecognized"), ("10;x", "unrecognized"), ("1\u00e9", "unrecognized"), ("10, 10", "10, 10"),
                            ("", ""), ("ten", "ten"), (HEADER_MARKER, HEADER_MARKER), ('10"', "unrecognized")):
            with self.subTest(value=value):
                self.assertEqual(CAPTURE.logged_credit_header({name: value}, name), want)
        self.assertIsNone(CAPTURE.logged_credit_header({}, name))

    def test_framing_value_length_boundary(self):
        self.assertEqual(CAPTURE.framing_headers({"content-type": "a" * 128}), {"content-type": "a" * 128})
        self.assertEqual(CAPTURE.framing_headers({"content-type": "a" * 129}), {"content-type": "unrecognized"})

    def test_framing_value_outside_token_shape_and_non_framing_headers(self):
        headers = {"content-encoding": "gzipé", "transfer-encoding": "chunked\r\nx", "content-length": "",
                   "x-probe": HEADER_MARKER, "connection": "close"}
        self.assertEqual(CAPTURE.framing_headers(headers), {"content-encoding": "unrecognized", "transfer-encoding": "unrecognized",
                                                            "content-length": ""})

    def test_observed_header_credits(self):
        for value, want in (("10", 10), (" 7 ", 7), ("007", 7), ("999999999", 999999999), ("1000000000", None), ("-1", None),
                            ("1e3", None), ("", None), ("10, 10", None)):
            with self.subTest(value=value):
                self.assertEqual(CAPTURE.observed_header_credits({"x-ratelimit-credits-used": value}), want)
        self.assertIsNone(CAPTURE.observed_header_credits({}))

    def test_failure_class_is_a_sanitized_name_only(self):
        wrapped = TRANSPORT.TransportFailure("message " + BODY_MARKER, original_class="Bad Name " + BODY_MARKER)
        self.assertEqual(CAPTURE.failure_class(wrapped), "unrecognized")
        self.assertEqual(CAPTURE.failure_class(TRANSPORT.IncompleteBody("x")), "IncompleteBody")
        self.assertEqual(CAPTURE.failure_class(TRANSPORT.RequestDeadline("x")), "RequestDeadline")
        self.assertEqual(CAPTURE.failure_class(OSError(BODY_MARKER)), "OSError")
        self.assertEqual(CAPTURE.failure_class(TRANSPORT.TransportFailure("x", original_class="A" * 65)), "unrecognized")
        self.assertIsNone(CAPTURE.failure_class(None))

    def test_failure_phase_tokens(self):
        error = OSError("x")
        error.failure_phase = "parsing"
        self.assertIsNone(CAPTURE.failure_phase(error))
        self.assertEqual(CAPTURE.failure_phase(error, "body"), "body")
        error.failure_phase = "tls"
        self.assertEqual(CAPTURE.failure_phase(error, "body"), "tls")
        self.assertIsNone(CAPTURE.failure_phase(None, "nonsense"))


if __name__ == "__main__":
    unittest.main()
