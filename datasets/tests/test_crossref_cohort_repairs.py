"""Phase 4G A1 repair (order phase-4g/05, review phase-4g/04 findings F1-F5), with fake transports only (no socket, no real cache).

F1  an outcome that stores no body carries null body fields, an interruption while closing still records the outcome, and
    --finalize works after a failed body store or fsync (200 and 404), an interrupted close, an outcome line never written,
    and an empty or cut-short batch-record.json: the identity is 33 and the 20 earlier records are kept.
F2  before every read the socket timeout is min(30 s, the remaining deadline), and the transport makes one receive per read.
F3  the spacing clock is read after the start-event fsync, immediately before the request.
F4  a 404 body that parses as JSON is checked for forbidden keys; a non-JSON 404 body is kept as before.
F5  HttpsTransport.request against a mocked HTTPSConnection.
"""
import _egress_guard  # noqa: F401  (first statement: the runtime egress guard, _egress_guard/__init__.py)
import json
import os
import unittest
from pathlib import Path
from unittest import mock

import crossref_cohort_fixtures as fx
from crossref_cohort_fixtures import BATCH, COHORT, FakeClock, FakeResponse, FakeTransport, Workspace, envelope, item, run_execute, run_finalize
from dataset_test_support import vm

import capture_crossref_cohort as cap
import crossref_cohort_transport as transport_module

_PATCHERS: list = []
SEQ = 21  # the failing request: the 20 earlier ones are records
HAS_PROC_FD = Path("/proc/self/fd").is_dir()


def setUpModule():
    _PATCHERS.extend(fx.start_network_guard())


def tearDownModule():
    fx.stop_network_guard(_PATCHERS)


def _fd_path(descriptor):
    try:
        return os.readlink(f"/proc/self/fd/{descriptor}")
    except OSError:
        return ""


class Case(unittest.TestCase):
    def setUp(self):
        self.ws = Workspace()
        self.addCleanup(self.ws.close)
        fsync = mock.patch("os.fsync", lambda descriptor: None)
        fsync.start()
        self.addCleanup(fsync.stop)

    def outcome_line(self, seq):
        return [line for line in fx.requests_lines(self.ws) if line["event"] == "outcome" and line["seq"] == seq]

    def finalize_and_check(self, kept=20, stopped=1):
        code, _out, err = run_finalize(self.ws)
        self.assertEqual(cap.EXIT_OK, code, err)
        meta = fx.meta(self.ws)
        accounting = meta["accounting"]
        self.assertEqual(33, sum(accounting[key] for key in vm.CR_ACCOUNTING_KEYS))
        self.assertEqual((kept, stopped, 33 - kept - stopped), (accounting["records_kept"], accounting["stopped"], accounting["skipped"]))
        self.assertEqual(COHORT[:kept], [line["doi"] for line in fx.provenance_lines(self.ws) if line["outcome"] == "RECORD_KEPT"])
        return meta


# ---------------------------------------------------------------------------------------------
# F1
# ---------------------------------------------------------------------------------------------


def _answers(status):
    if status == 404:
        return {COHORT[SEQ - 1]: FakeResponse(404, b"Resource not found.")}
    return {}


class BodyStoreFailures(Case):
    def run_failing_store(self, status, error):
        original = cap.BatchFiles.store_body

        def store_body(files, seq, body):
            if seq == SEQ:
                raise error
            return original(files, seq, body)

        with mock.patch.object(cap.BatchFiles, "store_body", store_body):
            code, _out, _err = run_execute(self.ws, FakeTransport(_answers(status)))
        return code

    def run_failing_fsync(self, status, error):
        def fsync(descriptor):
            if _fd_path(descriptor).endswith(f"/{SEQ:02d}.body"):
                raise error

        with mock.patch("os.fsync", fsync):
            code, _out, _err = run_execute(self.ws, FakeTransport(_answers(status)))
        return code

    def check(self, code, expected_outcome, expected_state):
        self.assertEqual(cap.EXIT_FAILED, code)
        line = self.outcome_line(SEQ)[0]
        self.assertEqual((expected_outcome, None, None, None), (line["outcome"], line["bodyFile"], line["rawBodySha256"], line["rawBodyByteLength"]))
        self.assertGreater(line["bodyBytesCounted"], 0)  # the bytes received are still counted
        record = fx.batch_record(self.ws)
        self.assertEqual(expected_state, record["runState"])
        self.assertGreaterEqual(record["cumulativeBodyBytes"], line["bodyBytesCounted"])
        meta = self.finalize_and_check()
        last = fx.provenance_lines(self.ws)[-1]
        self.assertEqual((expected_outcome, None, None), (last["outcome"], last["raw_body_sha256"], last["raw_body_byte_length"]))
        self.assertEqual(record["cumulativeBodyBytes"], meta["run"]["cumulative_body_bytes"])

    def test_keyboard_interrupt_from_store_body_for_200_and_404(self):
        for status in (200, 404):
            with self.subTest(status=status):
                self.ws.close()
                self.ws = Workspace()
                self.check(self.run_failing_store(status, KeyboardInterrupt()), "INTERRUPTED", "INTERRUPTED")

    def test_os_error_from_store_body_for_200_and_404(self):
        for status in (200, 404):
            with self.subTest(status=status):
                self.ws.close()
                self.ws = Workspace()
                self.check(self.run_failing_store(status, OSError(28, "No space left on device")), "INTERNAL_ERROR", "STOPPED")

    @unittest.skipUnless(HAS_PROC_FD, "needs /proc/self/fd to recognise the body file descriptor")
    def test_keyboard_interrupt_from_the_body_fsync_for_200_and_404(self):
        for status in (200, 404):
            with self.subTest(status=status):
                self.ws.close()
                self.ws = Workspace()
                self.check(self.run_failing_fsync(status, KeyboardInterrupt()), "INTERRUPTED", "INTERRUPTED")
                self.assertTrue((self.ws.batch_dir / f"{SEQ:02d}.body").exists())  # the partial file is left, unused and unnamed

    @unittest.skipUnless(HAS_PROC_FD, "needs /proc/self/fd to recognise the body file descriptor")
    def test_os_error_from_the_body_fsync_for_200_and_404(self):
        for status in (200, 404):
            with self.subTest(status=status):
                self.ws.close()
                self.ws = Workspace()
                self.check(self.run_failing_fsync(status, OSError(5, "Input/output error")), "INTERNAL_ERROR", "STOPPED")


class Interruptions(Case):
    def test_an_interrupt_in_response_close_still_records_the_outcome(self):
        class ClosingInterrupt(FakeResponse):
            def close(inner):
                raise KeyboardInterrupt()

        doi = COHORT[SEQ - 1]
        transport = FakeTransport({doi: ClosingInterrupt(200, envelope([item(doi)]))})
        code, _out, _err = run_execute(self.ws, transport)
        self.assertEqual(cap.EXIT_FAILED, code)
        self.assertEqual(SEQ, len(transport.calls))
        line = self.outcome_line(SEQ)[0]
        self.assertEqual("OK_RECORDED", line["outcome"])
        self.assertIn("interrupted while closing the response", line["detail"])
        self.assertIsNotNone(line["rawBodySha256"])  # the body was stored before the interruption
        self.assertEqual("INTERRUPTED", fx.batch_record(self.ws)["runState"])
        meta = self.finalize_and_check(kept=SEQ, stopped=0)
        self.assertEqual("INTERRUPTED", meta["run"]["run_state"])

    def test_an_outcome_line_that_was_never_written_is_an_interrupted_stop(self):
        original = cap.BatchFiles.emit

        def emit(files, record):
            if record.get("event") == "outcome" and record.get("seq") == SEQ:
                raise KeyboardInterrupt()
            return original(files, record)

        with mock.patch.object(cap.BatchFiles, "emit", emit):
            code, _out, _err = run_execute(self.ws, FakeTransport())
        self.assertEqual(cap.EXIT_FAILED, code)
        self.assertEqual([], self.outcome_line(SEQ))
        record = fx.batch_record(self.ws)
        self.assertEqual(("INTERRUPTED", SEQ), (record["runState"], record["getAttempts"]))
        meta = self.finalize_and_check()
        self.assertGreater(record["cumulativeBodyBytes"], sum(line["bodyBytesCounted"] for line in fx.requests_lines(self.ws) if line["event"] == "outcome"))
        self.assertEqual((record["cumulativeBodyBytes"], True), (meta["run"]["cumulative_body_bytes"], meta["run"]["cumulative_body_bytes_complete"]))
        self.assertEqual(("INTERRUPTED", None, None), tuple(fx.provenance_lines(self.ws)[-1][key] for key in ("outcome", "raw_body_sha256", "raw_body_byte_length")))

    def interrupted_run(self):
        transport = FakeTransport({COHORT[SEQ - 1]: KeyboardInterrupt()})
        self.assertEqual(cap.EXIT_FAILED, run_execute(self.ws, transport)[0])

    def test_an_empty_batch_record_is_derived_from_the_log(self):
        self.interrupted_run()
        (self.ws.batch_dir / cap.BATCH_RECORD_NAME).write_bytes(b"")
        meta = self.finalize_and_check()
        self.assertEqual(("INTERRUPTED", "EMPTY", None), (meta["run"]["run_state"], meta["run"]["batch_record_state"], meta["batch_record_sha256"]))
        self.assertIsNone(cap.registration(fx.final_for(self.ws))["batch_record"])

    def test_a_batch_record_cut_short_is_derived_from_the_log(self):
        self.interrupted_run()
        path = self.ws.batch_dir / cap.BATCH_RECORD_NAME
        path.write_bytes(path.read_bytes()[:40])
        meta = self.finalize_and_check()
        self.assertEqual("UNPARSEABLE", meta["run"]["batch_record_state"])

    def test_a_missing_batch_record_after_a_complete_log_is_still_interrupted(self):
        run_execute(self.ws, FakeTransport({COHORT[SEQ - 1]: FakeResponse(429, b"")}))
        (self.ws.batch_dir / cap.BATCH_RECORD_NAME).rename(self.ws.batch_dir / "moved-aside.json")
        meta = self.finalize_and_check()
        self.assertEqual(("INTERRUPTED", "INTERRUPTED", "HTTP_STATUS_STOP", "ABSENT"),
                         (meta["run"]["run_state"], meta["run"]["stop_reason"], meta["run"]["log_stop_reason"], meta["run"]["batch_record_state"]))

    def test_the_registered_state_of_an_interrupted_run_validates(self):
        self.interrupted_run()
        (self.ws.batch_dir / cap.BATCH_RECORD_NAME).write_bytes(b"")
        self.assertEqual(cap.EXIT_OK, run_finalize(self.ws)[0])
        doc, samples = fx.registered_document(self.ws)
        self.assertNotIn("batch_record", next(b for b in doc[vm.API_BATCH_KEY] if b.get("id") == BATCH))
        self.assertEqual([], [str(issue) for issue in fx.support.validate(doc, samples).issues])


# ---------------------------------------------------------------------------------------------
# F2
# ---------------------------------------------------------------------------------------------


class Deadline(Case):
    def test_a_slow_drip_never_reads_past_the_deadline(self):
        clock = FakeClock()

        class Drip(FakeResponse):
            """A socket that sends 10 bytes every 25 s: a read waits min(25 s, its timeout) and times out when 25 s is longer."""

            def __init__(inner, *args, **kwargs):
                super().__init__(*args, **kwargs)
                inner.timeouts = []
                inner.timeout = None

            def set_read_timeout(inner, seconds):
                inner.timeouts.append((seconds, clock.t))
                inner.timeout = seconds

            def read(inner, size):
                if inner.timeout < 25.0:
                    clock.t += inner.timeout
                    raise TimeoutError("timed out")
                clock.t += 25.0
                return FakeResponse.read(inner, min(size, 10))

        doi = COHORT[0]
        response = Drip(200, envelope([item(doi)]))
        transport = FakeTransport({doi: response}, clock=clock)
        run_execute(self.ws, transport, clock)
        started = transport.calls[0]["at"]
        line = self.outcome_line(1)[0]
        self.assertEqual("TIMEOUT", line["outcome"])
        self.assertLessEqual(clock.t - started, cap.REQUEST_DEADLINE_SECONDS + 1e-9)
        for seconds, at in response.timeouts:
            self.assertAlmostEqual(min(cap.READ_TIMEOUT_SECONDS, cap.REQUEST_DEADLINE_SECONDS - (at - started)), seconds)
        self.assertEqual(30.0, response.timeouts[0][0])
        self.assertLess(response.timeouts[-1][0], 30.0)
        self.assertIsNone(line["rawBodySha256"])

    def test_the_transport_sets_the_socket_timeout_and_makes_one_receive_per_read(self):
        sock = mock.Mock()
        under = mock.Mock(status=200)
        under.getheaders.return_value = []
        under.read1.return_value = b"abc"
        under.read.side_effect = AssertionError("a buffered read can loop over many receives")
        response = transport_module.HttpsResponse(mock.Mock(sock=None), under, sock)
        response.set_read_timeout(12.5)
        sock.settimeout.assert_called_once_with(12.5)
        self.assertEqual(b"abc", response.read(100))
        under.read1.assert_called_once_with(100)
        for bad in (0, -1, float("inf"), "5"):
            with self.subTest(bad=bad), self.assertRaises(ValueError):
                response.set_read_timeout(bad)


# ---------------------------------------------------------------------------------------------
# F3
# ---------------------------------------------------------------------------------------------


class Spacing(Case):
    @unittest.skipUnless(HAS_PROC_FD, "needs /proc/self/fd to recognise the request log descriptor")
    def test_a_slow_start_event_fsync_cannot_shorten_the_gap_between_requests(self):
        clock = FakeClock()
        log_fsyncs = []

        def fsync(descriptor):
            if _fd_path(descriptor).endswith("/" + cap.REQUESTS_NAME):
                log_fsyncs.append(clock.t)
                if len(log_fsyncs) in (1, 7):  # the start events of requests 1 and 4 (log fsyncs 1 and 7) are slow; the others are instant
                    clock.t += 4.0

        transport = FakeTransport(clock=clock)
        with mock.patch("os.fsync", fsync):
            code, _out, err = run_execute(self.ws, transport, clock)
        self.assertEqual(cap.EXIT_OK, code, err)
        starts = [call["at"] for call in transport.calls]
        self.assertEqual(33, len(starts))
        gaps = [later - earlier for earlier, later in zip(starts, starts[1:])]
        self.assertGreaterEqual(min(gaps), 5.0, gaps[:4])

    def test_the_clock_is_read_after_the_start_event(self):
        order = []
        clock = FakeClock()
        original = cap.BatchFiles.emit

        def emit(files, record):
            order.append(("emit", record["event"]))
            return original(files, record)

        class Tracking(FakeClock):
            def __call__(inner):
                order.append(("clock",))
                return clock.t

        tracking = Tracking()
        transport = FakeTransport({}, clock=clock, on_request=lambda t, doi: order.append(("request",)))
        with mock.patch.object(cap.BatchFiles, "emit", emit), mock.patch("sys.stdout"), mock.patch("sys.stderr"):
            cap.main(["--execute", "--confirm-batch", BATCH], repo_root=self.ws.root, transport_factory=lambda: transport,
                     clock=tracking, sleeper=clock.sleep, now=fx.fake_now(clock), script_path=self.ws.script)
        first_request = order.index(("request",))
        self.assertEqual([("emit", "start"), ("clock",), ("request",)], order[first_request - 2:first_request + 1])


# ---------------------------------------------------------------------------------------------
# F4
# ---------------------------------------------------------------------------------------------


class NotFoundBodies(Case):
    def one(self, body):
        doi = COHORT[0]
        run_execute(self.ws, FakeTransport({doi: FakeResponse(404, body)}))
        return self.outcome_line(1)[0]

    def test_a_json_404_body_with_a_forbidden_key_stops_and_is_not_stored(self):
        for body in (b'{"status":"error","message":{"abstract":"x"}}', b'{"license":[],"status":"error"}', b'[{"reference":[]}]'):
            with self.subTest(body=body):
                self.ws.close()
                self.ws = Workspace()
                line = self.one(body)
                self.assertEqual(("FORBIDDEN_KEY", 404, None, None, None), (line["outcome"], line["httpStatus"], line["bodyFile"], line["rawBodySha256"], line["rawBodyByteLength"]))
                self.assertFalse((self.ws.batch_dir / "01.body").exists())
                self.assertEqual("STOPPED", fx.batch_record(self.ws)["runState"])
                code, out, err = run_finalize(self.ws)
                self.assertEqual(cap.EXIT_OK, code, err)
                self.assertIn('"stopped":1', out)

    def test_a_clean_json_or_non_json_404_body_is_kept_as_before(self):
        for body in (b'{"status":"error","message":"Resource not found."}', b"Resource not found.", b"\xff\xfe", b""):
            with self.subTest(body=body):
                self.ws.close()
                self.ws = Workspace()
                line = self.one(body)
                self.assertEqual(("NOT_FOUND", "01.body"), (line["outcome"], line["bodyFile"]))
                self.assertEqual(body, (self.ws.batch_dir / "01.body").read_bytes())
                self.assertEqual(33, len([l for l in fx.requests_lines(self.ws) if l["event"] == "outcome"]))
                self.assertEqual(cap.EXIT_OK, run_finalize(self.ws)[0])
                self.assertEqual("NOT_FOUND", fx.provenance_lines(self.ws)[0]["outcome"])

    def test_finalize_re_inspects_a_stored_404_body(self):
        self.one(b"Resource not found.")
        body = self.ws.batch_dir / "01.body"
        tampered = b'{"abstract":"x"}'
        body.write_bytes(tampered)
        log = self.ws.batch_dir / cap.REQUESTS_NAME
        text = log.read_text()
        line = self.outcome_line(1)[0]
        text = text.replace(line["rawBodySha256"], fx.sha(tampered)).replace(f'"rawBodyByteLength":{line["rawBodyByteLength"]}', f'"rawBodyByteLength":{len(tampered)}')
        (self.ws.batch_dir / cap.BATCH_RECORD_NAME).write_bytes(b"")
        log.write_text(text)
        code, _out, err = run_finalize(self.ws)
        self.assertEqual(cap.EXIT_FAILED, code)
        self.assertIn("does not re-inspect as NOT_FOUND", err)


# ---------------------------------------------------------------------------------------------
# F5
# ---------------------------------------------------------------------------------------------


class HttpsTransportRequest(unittest.TestCase):
    URL = cap.build_url(COHORT[0])
    PATH = "/works?filter=doi:" + COHORT[0] + "&rows=1&select=" + ",".join(cap.SELECT)

    def connection(self, status=200, headers=(("Content-Length", "3"),)):
        conn = mock.Mock()
        conn.sock = mock.Mock()
        underlying = mock.Mock(status=status)
        underlying.getheaders.return_value = list(headers)

        def getresponse():
            conn.sock_before_close = conn.sock
            conn.sock = None  # http.client drops the socket from a Connection: close connection
            return underlying

        conn.getresponse.side_effect = getresponse
        return conn, underlying

    def request(self, conn):
        with mock.patch.object(transport_module.http.client, "HTTPSConnection", return_value=conn) as factory:
            result = transport_module.HttpsTransport().request("GET", self.URL, dict(cap.REQUEST_HEADERS), 15.0, 30.0)
        return factory, result

    def test_the_request_pins_host_port_path_headers_and_timeouts(self):
        conn, underlying = self.connection()
        sock = conn.sock
        factory, response = self.request(conn)
        args, kwargs = factory.call_args
        self.assertEqual(("api.crossref.org", 443), args)
        self.assertEqual(15.0, kwargs["timeout"])
        context = kwargs["context"]
        self.assertTrue(context.check_hostname)
        self.assertEqual(2, int(context.verify_mode))  # ssl.CERT_REQUIRED
        conn.connect.assert_called_once_with()
        sock.settimeout.assert_called_once_with(30.0)
        conn.request.assert_called_once_with("GET", self.PATH, headers={
            "Accept": "application/json", "Accept-Encoding": "identity", "User-Agent": cap.REQUEST_HEADERS["User-Agent"],
            "Host": "api.crossref.org", "Connection": "close",
        })
        conn.getresponse.assert_called_once_with()
        self.assertEqual((200, {"content-length": "3"}), (response.status, response.headers))
        response.set_read_timeout(7.0)
        sock.settimeout.assert_called_with(7.0)  # the socket kept from before getresponse, not connection.sock
        conn.close.assert_not_called()

    def test_a_redirect_is_returned_as_is_and_never_followed(self):
        conn, _underlying = self.connection(status=301, headers=(("Location", "https://api.crossref.org/elsewhere"),))
        _factory, response = self.request(conn)
        self.assertEqual(301, response.status)
        self.assertEqual("https://api.crossref.org/elsewhere", response.headers["location"])
        self.assertEqual(1, conn.request.call_count)
        self.assertEqual(1, conn.getresponse.call_count)

    def test_the_connection_is_closed_on_every_error(self):
        cases = (
            ("connect", OSError("refused"), OSError),
            ("request", TimeoutError("timed out"), TimeoutError),
            ("getresponse", transport_module.http.client.BadStatusLine("x"), transport_module.TransportFailure),
            ("getresponse", KeyboardInterrupt(), KeyboardInterrupt),
        )
        for method, error, expected in cases:
            with self.subTest(method=method, error=type(error).__name__):
                conn, _underlying = self.connection()
                # The mock's method by name, without a computed getattr (work order 5A-DSE-A2-R2 NetworkInspection rule).
                {"connect": conn.connect, "request": conn.request, "getresponse": conn.getresponse}[method].side_effect = error
                with self.assertRaises(expected):
                    self.request(conn)
                conn.close.assert_called_once_with()

    def test_close_closes_the_connection(self):
        conn, _underlying = self.connection()
        _factory, response = self.request(conn)
        response.close()
        conn.close.assert_called_once_with()


if __name__ == "__main__":
    unittest.main()
