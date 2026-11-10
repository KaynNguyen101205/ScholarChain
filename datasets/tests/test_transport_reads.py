"""Phase 3D repair: the REAL HttpsResponse and HttpsTransport classes, tested offline with mocks.

No socket is opened and no connection is made. http.client.HTTPSConnection and ssl are replaced by
mocks, and socket creation and TLS wrapping are patched to raise, so any accidental network use
fails the test loudly. This module imports no network module itself: the classes under test are
reached through the transport module.
"""
import _egress_guard  # noqa: F401  (first statement: the runtime egress guard, _egress_guard/__init__.py)
import io
import tempfile
import unittest
from datetime import datetime, timedelta, timezone
from pathlib import Path
from unittest import mock

import dataset_test_support as support

import acquire_dblp as acquire
import dblp_http_transport as transport_module
from test_acquire_dblp import ORDER_REL, EVIDENCE_REL, Env, FAKE_ETAG, md5, sidecar

IncompleteRead = transport_module.http.client.IncompleteRead


def boom(*args, **kwargs):
    raise AssertionError("a test attempted network access")


class NoNetwork(unittest.TestCase):
    def setUp(self):
        for target in ("socket.socket", "socket.create_connection", "socket.getaddrinfo", "ssl.SSLContext.wrap_socket"):
            patcher = mock.patch(target, side_effect=boom)
            patcher.start()
            self.addCleanup(patcher.stop)


class ScriptedHttpResponse:
    """Stands in for http.client.HTTPResponse: read(amt) over fixed bytes, then an optional failure."""

    def __init__(self, data=b"", status=200, headers=(), fail=None, piece=None):
        self._buffer = io.BytesIO(data)
        self.status = status
        self._headers = list(headers)
        self._fail = fail
        self._piece = piece
        self.read_calls = []

    def getheaders(self):
        return self._headers

    def read(self, amt=None):
        self.read_calls.append(amt)
        wanted = amt if self._piece is None else min(amt, self._piece)
        data = self._buffer.read(wanted)
        if not data and self._fail is not None:
            raise self._fail
        return data


def wrap(response, method="GET"):
    connection = mock.Mock()
    return transport_module.HttpsResponse(connection, response, method), connection


class WrapperReads(NoNetwork):
    def test_reads_are_bounded_by_the_requested_size(self):
        raw = ScriptedHttpResponse(b"a" * 100)
        response, _ = wrap(raw)
        self.assertEqual(b"a" * 10, response.read(10))
        self.assertEqual([10], raw.read_calls)

    def test_a_large_request_is_capped_at_the_maximum_read(self):
        raw = ScriptedHttpResponse(b"")
        response, _ = wrap(raw)
        response.read(10**9)
        self.assertEqual([transport_module.MAX_READ_BYTES], raw.read_calls)

    def test_an_invalid_size_is_refused_before_any_read(self):
        raw = ScriptedHttpResponse(b"abc")
        response, _ = wrap(raw)
        for bad in (0, -1, None, True, 1.5, "5"):
            with self.subTest(size=bad):
                with self.assertRaises(ValueError):
                    response.read(bad)
        self.assertEqual([], raw.read_calls)

    def test_head_never_reads_the_body(self):
        raw = ScriptedHttpResponse(b"must not be read")
        response, _ = wrap(raw, "HEAD")
        self.assertEqual(b"", response.read(10))
        self.assertEqual([], raw.read_calls)

    def test_end_of_body_is_an_empty_read(self):
        raw = ScriptedHttpResponse(b"xy")
        response, _ = wrap(raw)
        self.assertEqual(b"xy", response.read(5))
        self.assertEqual(b"", response.read(5))

    def test_an_underlying_read_that_returns_too_much_carries_only_the_asked_bytes(self):
        raw = mock.Mock()
        raw.status = 200
        raw.getheaders.return_value = []
        raw.read.return_value = b"z" * 20
        response, _ = wrap(raw)
        with self.assertRaises(transport_module.OversizedRead) as caught:
            response.read(8)
        self.assertEqual(b"z" * 8, caught.exception.partial)

    def test_incomplete_read_passes_through_with_its_partial_bytes(self):
        raw = ScriptedHttpResponse(b"", fail=IncompleteRead(b"part", 10))
        response, _ = wrap(raw)
        with self.assertRaises(IncompleteRead) as caught:
            response.read(10)
        self.assertEqual(b"part", caught.exception.partial)

    def test_close_closes_the_connection(self):
        response, connection = wrap(ScriptedHttpResponse())
        response.close()
        connection.close.assert_called_once_with()

    def test_the_wrapper_has_no_iterator_interface_left(self):
        self.assertFalse(hasattr(transport_module.HttpsResponse, "body"))


class TransportRequest(NoNetwork):
    URL = "https://drops.dagstuhl.de/storage/artifacts/dblp/xml/2026/dblp-2026-10-03.xml.gz"

    def request(self, method, raw):
        connection = mock.Mock()
        connection.getresponse.return_value = raw
        with mock.patch.object(transport_module.http.client, "HTTPSConnection", return_value=connection) as factory:
            with mock.patch.object(transport_module.ssl, "create_default_context") as context:
                context.return_value.verify_mode = transport_module.ssl.CERT_REQUIRED
                context.return_value.check_hostname = True
                response = transport_module.HttpsTransport().request(method, self.URL, 5.0)
        return response, connection, factory

    def test_request_builds_one_verified_connection_and_reads_no_body(self):
        raw = ScriptedHttpResponse(b"body", headers=[("Content-Length", "4")])
        response, connection, factory = self.request("GET", raw)
        factory.assert_called_once()
        self.assertEqual(("drops.dagstuhl.de", 443), factory.call_args.args)
        connection.request.assert_called_once()
        self.assertEqual([], raw.read_calls)
        self.assertEqual({"content-length": "4"}, response.headers)

    def test_a_head_request_never_reads_even_when_read_is_called(self):
        raw = ScriptedHttpResponse(b"body")
        response, _, _ = self.request("HEAD", raw)
        response.read(100)
        self.assertEqual([], raw.read_calls)

    def test_refused_requests_open_no_connection(self):
        with mock.patch.object(transport_module.http.client, "HTTPSConnection") as factory:
            for method, url in (("POST", self.URL), ("GET", "http://drops.dagstuhl.de/x"), ("GET", "https://evil.invalid/x"), ("GET", "https://drops.dagstuhl.de/other")):
                with self.subTest(method=method, url=url):
                    with self.assertRaises(transport_module.TransportRefused):
                        transport_module.HttpsTransport().request(method, url, 5.0)
        factory.assert_not_called()


class RealWrapperThroughTheDownloader(NoNetwork):
    """The acquisition layer driven by the real HttpsResponse over scripted mock http responses."""

    def make(self, env, gz_raw, **override):
        head = lambda size, etag=None: (lambda: wrap(ScriptedHttpResponse(b"", headers=[("Content-Length", str(size))] + ([("ETag", etag)] if etag else [])), "HEAD")[0])
        u, n = env.urls, env.names
        sc_gz, sc_dtd = sidecar(env.gz, n["gzip"]), sidecar(env.dtd, n["dtd-2023-06-28"])
        raws = {}

        def mk(key, data, etag=None, length=True, **kw):
            headers = ([("Content-Length", str(len(data) if length is True else length))] if length is not False else []) + ([("ETag", etag)] if etag else [])
            raws[key] = ScriptedHttpResponse(data, headers=headers, **kw)
            return lambda: wrap(raws[key])[0]

        table = {
            ("HEAD", u["gzip-md5-sidecar"]): head(len(sc_gz)),
            ("HEAD", u["dtd-md5-sidecar"]): head(len(sc_dtd)),
            ("GET", u["gzip-md5-sidecar"]): mk("sc_gz", sc_gz),
            ("GET", u["dtd-md5-sidecar"]): mk("sc_dtd", sc_dtd),
            ("HEAD", u["gzip"]): head(len(env.gz), FAKE_ETAG),
            ("HEAD", u["dtd-2023-06-28"]): head(len(env.dtd), '"d"'),
            ("GET", u["dtd-2023-06-28"]): mk("dtd", env.dtd, '"d"'),
            ("GET", u["gzip"]): gz_raw(mk, raws),
        }

        class Served:
            calls = []

            def request(self, method, url, timeout):
                Served.calls.append((method, url))
                return table[(method, url)]()

        return Served(), raws

    def run_with(self, gz_factory, max_bytes=5_000_000):
        env = Env(self)
        transport, raws = self.make(env, gz_factory)
        order = acquire.WorkOrder("t", 4, 4, max_bytes, EVIDENCE_REL, "0" * 64)
        record = env.acquisition(transport, order).run()
        return env, record, raws

    def test_a_clean_run_reads_nothing_after_exhaustion_and_never_reads_for_head(self):
        env, record, raws = self.run_with(lambda mk, raws: mk("gz", env_bytes(self), FAKE_ETAG, piece=700))
        self.assertEqual("COMPLETE", record["status"])
        gz = raws["gz"]
        self.assertTrue(all(call <= len(env.gz) for call in gz.read_calls))
        left = len(env.gz)
        for call in gz.read_calls:
            self.assertEqual(left, call)
            left -= min(call, 700)
        self.assertEqual(0, left)  # the last read exhausted the allowance, and no read followed
        self.assertEqual(len(env.gz), record["requests"][-1]["body_bytes_received"])
        self.assertEqual(8, len(record["requests"]))

    def test_an_oversized_response_is_cut_at_the_cap(self):
        env, record, raws = self.run_with(lambda mk, raws: mk("gz", env_bytes(self) + b"\0" * 5000, FAKE_ETAG, length=False, piece=1000))
        self.assertEqual("OBJECT_CAP_REACHED", record["failure"]["code"])
        gz = raws["gz"]
        self.assertEqual(len(env.gz), record["requests"][-1]["body_bytes_received"])
        self.assertEqual(len(env.gz), gz._buffer.tell())
        self.assertLessEqual(max(gz.read_calls), len(env.gz))

    def test_an_oversized_response_with_the_right_declared_length_still_cannot_exceed_the_cap(self):
        env, record, raws = self.run_with(lambda mk, raws: mk("gz", env_bytes(self) + b"\0" * 5000, FAKE_ETAG, length=len(env_bytes(self)), piece=1000))
        gz = raws["gz"]
        self.assertEqual("COMPLETE", record["status"])
        self.assertEqual(len(env.gz), gz._buffer.tell())  # surplus bytes were never requested

    def test_a_short_read_is_incomplete_and_kept(self):
        env, record, raws = self.run_with(lambda mk, raws: mk("gz", env_bytes(self)[:3000], FAKE_ETAG, length=False, piece=1000))
        self.assertEqual("INCOMPLETE_BODY", record["failure"]["code"])
        self.assertEqual(3000, record["requests"][-1]["body_bytes_received"])
        self.assertEqual(env_bytes(self)[:3000], (env.dest / (env.names["gzip"] + ".part")).read_bytes())

    def test_incomplete_read_partial_bytes_are_counted_and_written(self):
        data = env_bytes(self)
        env, record, raws = self.run_with(lambda mk, raws: mk("gz", data[:2000], FAKE_ETAG, length=False, piece=1000, fail=IncompleteRead(data[2000:2300], 3000)))
        self.assertEqual("TRANSPORT_ERROR_MID_BODY", record["failure"]["code"])
        self.assertEqual(2300, record["requests"][-1]["body_bytes_received"])
        self.assertEqual(2300, record["budget"]["body_bytes_received"] - sum(r["body_bytes_received"] for r in record["requests"][:-1]))
        self.assertEqual(data[:2300], (env.dest / (env.names["gzip"] + ".part")).read_bytes())
        self.assertNotIn(env.names["gzip"], env.listing())

    def test_head_requests_perform_no_body_read_in_a_full_run(self):
        env = Env(self)
        heads = []
        transport, raws = self.make(env, lambda mk, raws: mk("gz", env.gz, FAKE_ETAG))
        original = transport.request

        def spy(method, url, timeout):
            response = original(method, url, timeout)
            if method == "HEAD":
                heads.append(response)
            return response

        transport.request = spy
        record = env.acquisition(transport).run()
        self.assertEqual("COMPLETE", record["status"])
        self.assertEqual(4, len(heads))
        self.assertTrue(all(response._method == "HEAD" for response in heads))


def env_bytes(test):
    from test_acquire_dblp import FAKE_GZ

    return FAKE_GZ


if __name__ == "__main__":
    unittest.main()
