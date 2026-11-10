"""Work order 225 (human order 223 section 2): the venue-year capture and transport against a LOOPBACK TLS server.

WHAT THIS SHOWS, AND WHAT IT DOES NOT. Each case runs the actual capture and transport path (Capture.get or run_stage_r,
then HttpsTransport.request and HttpsResponse.read, over the real http.client and ssl modules and a real TCP and TLS
connection) against a scripted local server, and asserts the outcome, the failure class and phase, the framing headers and
both credit fields. The cases demonstrate how representative failures are handled and recorded. They do NOT reproduce the
cause of batch openalex-venue-year-2026-11-08-b1's R1 PROTOCOL_ERROR, which is unknown: no response from OpenAlex was
observed beyond the status and headers in the b1 log, and nothing here was derived from one.

NETWORK USE. Only 127.0.0.1: a server thread this module starts on an ephemeral port, which accepts exactly one connection
and is closed by the test, with fixed local timeouts (SERVER_TIMEOUT, CLIENT_*). No name is resolved and no other address
is contacted. The test-only seam is HttpsTransport's existing connection_class keyword, which build_real_transport() and the
command line never pass (test_the_seam_is_not_reachable_from_the_real_cli): LoopbackConnection checks that the transport
asked for api.openalex.org port 443 and connects to 127.0.0.1 instead, verifying the throwaway certificate with certificate
and host name checks. Like every test module, this one imports no network module: ssl, socket and http.client are reached
through the transport module, which alone may import them. It is the one test module that opens real sockets, so
test_cli_and_offline NetworkInspection exempts it, by name and alone, from its no-socket rule (record 241 finding 1, work
order 5A-DSE-A2-R1) and in exchange asserts on this file's syntax tree that LOOPBACK is the literal "127.0.0.1", that no
other address literal appears, and that every bind, listen address and connection target here is LOOPBACK.

PLATFORM-TIED CLASSES (record 241 finding 2). How a TCP reset, a TLS end without close_notify or an invalid TLS record
surfaces depends on the CPython and OpenSSL build. The cases that depend on it accept the documented classes (observed on
CPython 3.12.3 with OpenSSL 3.0.13, plus the documented alternative) and, on another build only, skip with the observed
class and the build named instead of failing. Outcome, phase and body bytes are asserted on every build.

CERTIFICATE. A throwaway self-signed certificate (subjectAltName IP 127.0.0.1, valid one day) is generated at test time by
the openssl command into a TemporaryDirectory and deleted with it. It is a test fixture, not a credential, and is never
printed. Without an openssl command the module is skipped, which unittest reports as skipped, never as passed.
"""
from __future__ import annotations

import _egress_guard  # noqa: F401  (first statement: the runtime egress guard, _egress_guard/__init__.py)
import ast
import contextlib
import copy
import inspect
import json
import shutil
import struct
import subprocess
import sys
import tempfile
import threading
import unittest
from pathlib import Path
from unittest import mock

import dataset_test_support as support  # noqa: F401  (puts datasets/scripts on sys.path)

import capture_openalex_venue_year as cap  # noqa: E402
import openalex_venue_year_transport as tr  # noqa: E402

# Reached through the transport, the one module allowed to import them (a test module imports no network module).
_ssl = tr.ssl
_http_client = tr.http.client
_socket = tr.http.client.socket

LOOPBACK = "127.0.0.1"
SERVER_TIMEOUT = 5.0  # every server-side wait and socket operation
CLIENT_CONNECT_TIMEOUT = 5.0
CLIENT_READ_TIMEOUT = 5.0
CLIENT_SHORT_READ_TIMEOUT = 0.5  # the body-read timeout case only
CLIENT_DEADLINE = 10.0
OPENSSL = shutil.which("openssl")
# The build the platform-tied classes were observed on (records 233 and 242): CPython 3.12 with OpenSSL 3.0.
DOCUMENTED_BUILD = "CPython 3.12 with OpenSSL 3.0"


def on_documented_build() -> bool:
    return sys.version_info[:2] == (3, 12) and tuple(_ssl.OPENSSL_VERSION_INFO[:2]) == (3, 0)


def this_build() -> str:
    return f"CPython {sys.version.split()[0]} with {_ssl.OPENSSL_VERSION}"

POLICY = json.loads((support.REPO_ROOT / cap.POLICY_PATH).read_text(encoding="utf-8"))
R1_NAME = POLICY["requests"]["stage_r"][0]["name"]
R1_TEMPLATE = POLICY["requests"]["stage_r"][0]["template"]
R1_URL = cap.stage_r_urls(POLICY, ["S0"])[0][1]
BODY = json.dumps({"meta": {"count": 1}, "results": [{"id": "https://openalex.org/S9000000001",
                                                      "display_name": "Design Automation Conference", "type": "conference"}]}).encode()


def headers(framing: bytes) -> bytes:
    """An HTTP 200 status line and headers stating 10 credits, with the given framing header lines."""
    return (b"HTTP/1.1 200 OK\r\nContent-Type: application/json\r\n" + framing
            + b"X-RateLimit-Credits-Used: 10\r\nX-RateLimit-Remaining: 990\r\nConnection: close\r\n\r\n")


def content_length(n: int) -> bytes:
    return headers(b"Content-Length: %d\r\n" % n)


CHUNKED = headers(b"Transfer-Encoding: chunked\r\n")


def chunk(data: bytes) -> bytes:
    return b"%x\r\n" % len(data) + data + b"\r\n"


def reset(tls) -> None:
    """Close with SO_LINGER 0: the kernel sends a TCP reset, and no TLS close_notify is sent."""
    tls.setsockopt(_socket.SOL_SOCKET, _socket.SO_LINGER, struct.pack("ii", 1, 0))
    _socket.socket.close(tls)


class LoopbackTlsServer:
    """One TLS connection on 127.0.0.1. After reading the request head it runs `script(server, tls)`."""

    def __init__(self, certificate: Path, private_key: Path, script):
        self.context = _ssl.SSLContext(_ssl.PROTOCOL_TLS_SERVER)
        self.context.load_cert_chain(str(certificate), str(private_key))
        self.listener = _socket.create_server((LOOPBACK, 0))
        self.listener.settimeout(SERVER_TIMEOUT)
        self.port = self.listener.getsockname()[1]
        self.script = script
        self.headers_received = threading.Event()  # set by SignallingTransport once request() returned
        self.release = threading.Event()  # set by stop()
        self.request = b""
        self.errors: list[str] = []
        self.thread = threading.Thread(target=self.serve, daemon=True)
        self.thread.start()

    def serve(self) -> None:
        tls = None
        try:
            raw, peer = self.listener.accept()
            if peer[0] != LOOPBACK:
                raise AssertionError("a connection from outside the loopback address")
            raw.settimeout(SERVER_TIMEOUT)
            tls = self.context.wrap_socket(raw, server_side=True)
            while b"\r\n\r\n" not in self.request and len(self.request) < 65536:
                data = tls.recv(4096)
                if not data:
                    break
                self.request += data
            self.script(self, tls)
        except Exception as exc:  # noqa: BLE001 - recorded and asserted empty by every test
            self.errors.append(type(exc).__name__)
        finally:
            if tls is not None:
                with contextlib.suppress(OSError):
                    tls.close()
            self.listener.close()

    def wait_headers_received(self) -> None:
        if not self.headers_received.wait(SERVER_TIMEOUT):
            raise AssertionError("the client never returned from request()")

    def stop(self) -> None:
        self.release.set()
        self.thread.join(SERVER_TIMEOUT + 1.0)


class SignallingTransport:
    """Delegates every call to the real HttpsTransport and sets the server's headers_received once request() returned
    (status line and headers parsed), so a scripted failure can follow the headers deterministically."""

    def __init__(self, transport: tr.HttpsTransport, server: LoopbackTlsServer):
        self.transport = transport
        self.server = server

    def request(self, *args, **kwargs):
        response = self.transport.request(*args, **kwargs)
        self.server.headers_received.set()
        return response


def loopback_connection_class(port: int, certificate: Path, seen: list):
    """The test-only seam: an http.client.HTTPSConnection to 127.0.0.1:port that trusts only the throwaway certificate."""
    test_context = _ssl.create_default_context(cafile=str(certificate))  # certificate required, host name checked

    class LoopbackConnection(_http_client.HTTPSConnection):
        def __init__(self, host, port_, timeout, context):
            seen.append((host, port_, timeout, context.verify_mode == _ssl.CERT_REQUIRED and context.check_hostname))
            if (host, port_) != ("api.openalex.org", 443):
                raise AssertionError("the transport asked for another host")
            super().__init__(LOOPBACK, port, timeout=timeout, context=test_context)

    return LoopbackConnection


# --- scripts (server side) ---------------------------------------------------------------------------------------------


def complete_content_length(server, tls):
    tls.sendall(content_length(len(BODY)) + BODY)
    server.release.wait(SERVER_TIMEOUT)


def complete_chunked(server, tls):
    tls.sendall(CHUNKED + chunk(BODY[:17]) + chunk(BODY[17:]) + b"0\r\n\r\n")
    server.release.wait(SERVER_TIMEOUT)


def truncated_with_close_notify(server, tls):
    """20 of the stated bytes, then a clean TLS shutdown (close_notify) and the end of the stream."""
    tls.sendall(content_length(len(BODY)) + BODY[:20])
    with contextlib.suppress(OSError):  # the client may close before acknowledging the close_notify
        tls.unwrap()


def chunked_then_tls_end_without_close_notify(server, tls):
    """Chunked headers, no chunk, then the TCP stream ends without a TLS close_notify."""
    tls.sendall(CHUNKED)
    tls.shutdown(_socket.SHUT_RDWR)  # SSLSocket.shutdown drops the TLS layer first: no close_notify is sent


def reset_after_headers(server, tls):
    tls.sendall(content_length(len(BODY)))
    server.wait_headers_received()
    reset(tls)


def tls_record_error_after_headers(server, tls):
    """After the headers, bytes that are not a valid TLS record for this session, written under the TLS layer."""
    tls.sendall(content_length(len(BODY)))
    server.wait_headers_received()
    _socket.socket.sendall(tls, b"\x17\x03\x03\x00\x20" + b"\x00" * 32)
    server.release.wait(SERVER_TIMEOUT)


def stall_in_body(server, tls):
    tls.sendall(content_length(len(BODY)) + BODY[:10])
    server.release.wait(SERVER_TIMEOUT)


def reset_before_headers(server, tls):
    reset(tls)


def headers_then_body(server, tls):
    tls.sendall(content_length(len(BODY)))
    server.wait_headers_received()
    tls.sendall(BODY)
    server.release.wait(SERVER_TIMEOUT)


LARGE = json.dumps({"meta": {"count": 0}, "results": [], "padding": "x" * 300000}).encode()  # about 300 KB, many receives


def large_chunked_body(server, tls):
    tls.sendall(CHUNKED)
    server.wait_headers_received()
    for start in range(0, len(LARGE), 7000):
        tls.sendall(chunk(LARGE[start:start + 7000]))
    tls.sendall(b"0\r\n\r\n")
    server.release.wait(SERVER_TIMEOUT)


@unittest.skipIf(OPENSSL is None, "no openssl command to generate the throwaway loopback certificate")
class LoopbackTlsTests(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.certs = tempfile.TemporaryDirectory()
        cls.certificate = Path(cls.certs.name) / "loopback-certificate.pem"
        cls.private_key = Path(cls.certs.name) / "loopback-throwaway-private.pem"
        subprocess.run([OPENSSL, "req", "-x509", "-newkey", "ec", "-pkeyopt", "ec_paramgen_curve:prime256v1", "-nodes",
                        "-keyout", str(cls.private_key), "-out", str(cls.certificate), "-days", "1",
                        "-subj", "/CN=scholarchain-loopback-test", "-addext", "subjectAltName=IP:127.0.0.1", "-batch"],
                       check=True, capture_output=True, timeout=60)

    @classmethod
    def tearDownClass(cls):
        cls.certs.cleanup()

    def setUp(self):
        self.tmp = tempfile.TemporaryDirectory()
        self.addCleanup(self.tmp.cleanup)
        self.seen: list = []

    def start(self, script, read_timeout=CLIENT_READ_TIMEOUT):
        """The server, and a capture whose transport is the real HttpsTransport behind the test-only connection seam."""
        server = LoopbackTlsServer(self.certificate, self.private_key, script)
        self.addCleanup(server.stop)
        policy = copy.deepcopy(POLICY)
        policy["bounds"].update(connect_timeout_seconds=CLIENT_CONNECT_TIMEOUT, read_timeout_seconds=read_timeout,
                                request_deadline_seconds=CLIENT_DEADLINE)
        transport = SignallingTransport(tr.HttpsTransport(connection_class=loopback_connection_class(server.port, self.certificate, self.seen)), server)
        self.runs = getattr(self, "runs", 0) + 1  # a fresh batch directory per run: a started stage is consumed
        capture = cap.Capture(policy, Path(self.tmp.name) / f"run-{self.runs}" / "batch", "R", transport, sleep=lambda seconds: None,
                              now=lambda: "2026-01-01T00:00:00Z")
        return server, policy, capture

    def log(self, capture):
        return [json.loads(line) for line in (capture.dir / cap.REQUESTS).read_text().splitlines()]

    def finish(self, server):
        server.stop()
        self.assertFalse(server.thread.is_alive())
        self.assertEqual([], server.errors)
        head = server.request.decode("ascii")
        self.assertTrue(head.startswith("GET /sources?search=design%20automation%20conference&per_page=50 HTTP/1.1\r\n"))
        self.assertIn("\r\nHost: api.openalex.org\r\n", head)
        self.assertIn("\r\nAccept-Encoding: identity\r\n", head)
        self.assertEqual([("api.openalex.org", 443, CLIENT_CONNECT_TIMEOUT, True)], self.seen)
        self.seen.clear()  # one connection per run

    def complete(self, script, framing):
        server, _, capture = self.start(script)
        capture.begin()
        received_headers, received = capture.get(R1_NAME, R1_URL, R1_TEMPLATE, 10, 12)
        self.finish(server)
        self.assertEqual(BODY, received)
        [entry] = self.log(capture)
        self.assertEqual(("HTTP_200", 200, len(BODY), 10, 10, "header"),
                         (entry["outcome"], entry["http_status"], entry["raw_body_byte_length"], entry["credits_used"],
                          entry["credits_header_observed"], entry["credits_source"]))
        self.assertEqual(framing, entry["framing_headers"])
        self.assertFalse({"failure_class", "failure_phase"} & set(entry))
        self.assertEqual((10, 10, None), (capture.credits_spent, capture.credits_header_observed, capture.stop_diagnostics))

    def stopped(self, script, outcome, klass, phase, body_bytes, framing, read_timeout=CLIENT_READ_TIMEOUT, platform_tied=False):
        """Stage R over the loopback server: R1 fails, the stage stops and writes its report. klass is the class, or for a
        platform-tied case the tuple of documented classes: any of them passes; another class fails on the documented
        build and skips, naming it and this build, on any other build. Everything else is asserted on every build."""
        server, policy, capture = self.start(script, read_timeout)
        report = cap.run_stage_r(policy, capture)
        self.finish(server)
        self.assertEqual({"outcome": outcome, "seq": 1}, report["stopped_by"])  # unchanged shape
        [entry] = self.log(capture)
        self.assertEqual((outcome, phase, body_bytes), (entry["outcome"], entry["failure_phase"], entry["raw_body_byte_length"]))
        documented = (klass,) if isinstance(klass, str) else tuple(klass)
        observed = entry["failure_class"]
        if observed not in documented:
            if platform_tied and not on_documented_build():
                self.skipTest(f"platform-tied failure class: {observed} on {this_build()}; the documented classes {list(documented)} "
                              f"were observed on {DOCUMENTED_BUILD} (record 241 finding 2)")
            self.fail(f"failure class {observed} is not one of the documented {list(documented)} on {this_build()}")
        klass = observed
        expected = {"seq": 1, "outcome": outcome, "failure_class": klass, "failure_phase": phase}
        if framing is None:  # no headers arrived
            self.assertIsNone(entry["http_status"])
            self.assertFalse({"framing_headers", "credits_header_observed", "credits_used_header"} & set(entry))
            self.assertEqual((0, 0), (report["credits_used_total"], report["credits_header_observed_total"]))
        else:
            self.assertEqual((200, "10", 10), (entry["http_status"], entry["credits_used_header"], entry["credits_header_observed"]))
            self.assertEqual(framing, entry["framing_headers"])
            self.assertNotIn("credits_used", entry)  # no completed body read: nothing accounted
            self.assertEqual((0, 10), (report["credits_used_total"], report["credits_header_observed_total"]))
            expected["framing_headers"] = framing
        self.assertEqual(expected, report["stop_diagnostics"])
        self.assertEqual(1, report["get_attempts"])
        return entry

    # --- complete answers -------------------------------------------------------------------------------------------

    def test_complete_content_length_answer(self):
        self.complete(complete_content_length, {"content-length": str(len(BODY)), "content-type": "application/json"})

    def test_complete_chunked_answer(self):
        self.complete(complete_chunked, {"content-type": "application/json", "transfer-encoding": "chunked"})

    # --- failures after the headers ---------------------------------------------------------------------------------

    def test_truncated_content_length_body_with_close_notify(self):
        """Before work order 225 this read as a complete 20-byte body (http.client returns b"" at the early end)."""
        self.stopped(truncated_with_close_notify, "PROTOCOL_ERROR", "IncompleteBody", "body", 20,
                     {"content-length": str(len(BODY)), "content-type": "application/json"})

    def test_chunked_headers_then_tls_end_without_close_notify(self):
        """The ssl module reports a TLS end without close_notify as the end of the stream (suppress_ragged_eofs), so
        http.client raises IncompleteRead before the first chunk: no body byte, after headers stating 10 credits."""
        self.stopped(chunked_then_tls_end_without_close_notify, "PROTOCOL_ERROR", ("IncompleteRead", "SSLEOFError"), "body", 0,
                     {"content-type": "application/json", "transfer-encoding": "chunked"}, platform_tied=True)

    def test_connection_reset_after_headers(self):
        """Observed on CPython 3.12 with OpenSSL 3 (25 of 25 repeated runs in work order 225): SSL_read_ex reports the TCP
        reset as an EOF and suppress_ragged_eofs turns it into the end of the stream, so the record is a Content-Length body
        that ended early (IncompleteBody), not ConnectionResetError. A reset and a TLS end without close_notify look alike.
        Platform-tied: ConnectionResetError is the documented alternative (record 242)."""
        self.stopped(reset_after_headers, "PROTOCOL_ERROR", ("IncompleteBody", "ConnectionResetError"), "body", 0,
                     {"content-length": str(len(BODY)), "content-type": "application/json"}, platform_tied=True)

    def test_tls_record_error_after_headers(self):
        """Platform-tied: the class an invalid TLS record raises comes from the ssl module's OpenSSL build."""
        self.stopped(tls_record_error_after_headers, "PROTOCOL_ERROR", ("SSLError",), "body", 0,
                     {"content-length": str(len(BODY)), "content-type": "application/json"}, platform_tied=True)

    def test_body_read_timeout(self):
        self.stopped(stall_in_body, "TIMEOUT", "TimeoutError", "body", 10,
                     {"content-length": str(len(BODY)), "content-type": "application/json"}, read_timeout=CLIENT_SHORT_READ_TIMEOUT)

    def test_a_platform_tied_mismatch_skips_only_off_the_documented_build(self):
        """Record 241 finding 2: an undocumented class skips (never passes) on another build, and fails on the documented
        build or for a case that is not platform-tied."""
        framing = {"content-length": str(len(BODY)), "content-type": "application/json"}
        module = sys.modules[__name__]
        with mock.patch.object(module, "on_documented_build", return_value=False):
            with self.assertRaisesRegex(unittest.SkipTest, r"platform-tied failure class: \w+ on CPython .* \(record 241 finding 2\)"):
                self.stopped(tls_record_error_after_headers, "PROTOCOL_ERROR", ("NotTheObservedClass",), "body", 0, framing, platform_tied=True)
            with self.assertRaises(self.failureException):
                self.stopped(tls_record_error_after_headers, "PROTOCOL_ERROR", ("NotTheObservedClass",), "body", 0, framing)
        with mock.patch.object(module, "on_documented_build", return_value=True):
            with self.assertRaises(self.failureException):
                self.stopped(tls_record_error_after_headers, "PROTOCOL_ERROR", ("NotTheObservedClass",), "body", 0, framing, platform_tied=True)

    # --- a failure before the headers, for the phase contrast -------------------------------------------------------

    def test_connection_reset_before_the_status_line(self):
        """As above, the reset reads as an end of stream: http.client raises RemoteDisconnected for the missing status line.
        Platform-tied: ConnectionResetError (wrapped by RequestSentFailure) is the documented alternative."""
        self.stopped(reset_before_headers, "PROTOCOL_ERROR", ("RemoteDisconnected", "ConnectionResetError"), "headers", 0, None,
                     platform_tied=True)

    # --- the socket-lifetime repair -----------------------------------------------------------------------------------

    def test_a_body_that_arrives_after_the_headers_is_read(self):
        """The answer closes the connection ("Connection: close"), and the body is sent only after the client returned
        from request(), so no body byte was buffered with the headers. The transport that ran batch b1 failed here with
        OSError EBADF after 0 body bytes (PROTOCOL_ERROR), because it closed the socket when http.client handed it to the
        response; this case and the next are the regression tests for the repair."""
        self.complete(headers_then_body, {"content-length": str(len(BODY)), "content-type": "application/json"})

    def test_a_large_body_over_many_receives_is_read(self):
        server, _, capture = self.start(large_chunked_body)
        capture.begin()
        _, received = capture.get(R1_NAME, R1_URL, R1_TEMPLATE, 10, 12)
        self.finish(server)
        self.assertEqual(LARGE, received)
        [entry] = self.log(capture)
        self.assertEqual(("HTTP_200", len(LARGE), 10, 10), (entry["outcome"], entry["raw_body_byte_length"], entry["credits_used"],
                                                           entry["credits_header_observed"]))
        self.assertEqual({"content-type": "application/json", "transfer-encoding": "chunked"}, entry["framing_headers"])


class SeamTests(unittest.TestCase):
    def test_the_seam_is_not_reachable_from_the_real_cli(self):
        """build_real_transport() constructs HttpsTransport with no argument, main() offers no option that could pass one, and
        the transport's default connection class is http.client.HTTPSConnection to api.openalex.org port 443. Work order
        5A-DSE-A2-R1 added --batch-id, which selects the manifest entry and batch directory only: it reaches neither the
        transport nor its connection class."""
        tree = ast.parse(inspect.getsource(cap.build_real_transport))
        calls = [node for node in ast.walk(tree) if isinstance(node, ast.Call) and getattr(node.func, "attr", "") == "HttpsTransport"]
        self.assertEqual(1, len(calls))
        self.assertEqual(([], []), (calls[0].args, calls[0].keywords))
        main_tree = ast.parse(inspect.getsource(cap.main))
        options = [node.args[0].value for node in ast.walk(main_tree)
                   if isinstance(node, ast.Call) and getattr(node.func, "attr", "") == "add_argument"]
        self.assertEqual(["--stage-r", "--stage-f", "--execute", "--confirmation", "--batch-id"], options)
        builds = [node for node in ast.walk(main_tree) if isinstance(node, ast.Call) and getattr(node.func, "id", "") == "build_real_transport"]
        self.assertEqual([([], [])], [(node.args, node.keywords) for node in builds])
        self.assertIs(_http_client.HTTPSConnection, inspect.signature(tr.HttpsTransport).parameters["connection_class"].default)
        self.assertEqual((("api.openalex.org",), 443), (tr.ALLOWED_HOSTS, tr.PORT))


if __name__ == "__main__":
    unittest.main()
