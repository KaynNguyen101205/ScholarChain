"""The one real network transport for datasets/scripts/capture_orcid_csv.py (Phase 3I, ONE ORCID public CSV-search lookup).

Only capture_orcid_csv.build_real_transport() imports this module, and only after every execution gate has passed.
Tests never call HttpsTransport.request with a reachable address: they patch the connection class or use fake transports.
It is a separate module from api_pilot_transport.py and shares nothing with it.

Properties, all fixed here and not configurable:
  - HTTPS on port 443 to exactly ONE host, pub.orcid.org, with certificate and host name verification from
    ssl.create_default_context(). GET only.
  - The request target must equal the single fixed URL below, byte for byte. Any other URL, scheme, host, port, path, query
    or iD is refused before any connection is opened.
  - ONE request per transport object. A second call to request() is refused, whatever the first one returned.
  - http.client never follows a redirect: a 3xx answer is returned as is and the caller records it and stops.
  - No retry, no cookies, no credentials, no proxy handling beyond the platform default, a fresh connection that is closed after
    the body is read or abandoned.
  - The connect timeout and the read timeout are finite and are passed in by the caller.
  - The body is read only through read(n), where the CALLER chooses n before each read. This module never reads on its
    own and never reads more than n.

Meaning of "body bytes": the limits enforced by the caller count application-level HTTP body bytes returned by read(n) calls.
They do not count TCP or TLS wire traffic, headers, chunked-encoding framing or any transport-layer overhead. The request asks
for identity encoding, so no decompression is involved.
"""
from __future__ import annotations

import http.client
import ssl
from typing import Mapping

HOST = "pub.orcid.org"
PORT = 443
TARGET = "/v3.0/csv-search/?q=orcid:0000-0002-3950-3209&rows=1&fl=orcid,given-names,family-name"
URL = "https://" + HOST + TARGET
MAX_READ_BYTES = 65536  # upper bound on any single read request, whatever the caller asks
ALLOWED_REQUEST_HEADERS = ("Accept", "Accept-Encoding", "User-Agent")
ALLOWED_ACCEPT = "text/csv"


class TransportRefused(OSError):
    """Raised before any connection is opened. An OSError so the caller records it as a network failure."""


class TransportFailure(OSError):
    """An http.client protocol error, wrapped so callers need only catch OSError. `.partial` holds any bytes it carried."""

    def __init__(self, message: str, partial: bytes = b""):
        super().__init__(message)
        self.partial = partial


class OversizedRead(OSError):
    """The underlying read returned more than requested. `.partial` holds the first `size` bytes."""

    oversized = True

    def __init__(self, partial: bytes):
        super().__init__("the underlying read returned more bytes than requested")
        self.partial = partial


class HttpsResponse:
    def __init__(self, connection: http.client.HTTPSConnection, response: http.client.HTTPResponse):
        self._connection = connection
        self._response = response
        self.status = int(response.status)
        self.headers = {name.lower(): value for name, value in response.getheaders()}

    def read(self, size: int) -> bytes:
        """Return at most `size` body bytes. b"" means end of body.

        An exception from the underlying read (a timeout, for example) is passed through unchanged so the caller can account for it.
        """
        if type(size) is not int or size <= 0:
            raise ValueError("read size must be a positive integer")
        size = min(size, MAX_READ_BYTES)
        try:
            data = self._response.read(size)
        except http.client.HTTPException as exc:
            raise TransportFailure(type(exc).__name__, bytes(getattr(exc, "partial", b""))) from exc
        if len(data) > size:
            raise OversizedRead(bytes(data[:size]))
        return data

    def close(self) -> None:
        self._connection.close()


class HttpsTransport:
    is_real_network_transport = True

    def __init__(self) -> None:
        self._used = False

    def request(
        self,
        method: str,
        url: str,
        headers: Mapping[str, str],
        connect_timeout: float,
        read_timeout: float,
    ) -> HttpsResponse:
        if self._used:
            raise TransportRefused("this transport makes exactly one request")
        if method != "GET":
            raise TransportRefused("only GET is allowed")
        if url != URL:
            raise TransportRefused("the URL is not the single fixed ORCID CSV-search URL")
        if set(headers) - set(ALLOWED_REQUEST_HEADERS):
            raise TransportRefused("a request header outside the fixed set was supplied")
        if headers.get("Accept") != ALLOWED_ACCEPT or headers.get("Accept-Encoding") != "identity":
            raise TransportRefused("Accept must be text/csv and Accept-Encoding must be identity")
        for timeout in (connect_timeout, read_timeout):
            if not (isinstance(timeout, (int, float)) and not isinstance(timeout, bool) and 0 < timeout < float("inf")):
                raise TransportRefused("timeouts must be finite and positive")
        context = ssl.create_default_context()
        if context.verify_mode != ssl.CERT_REQUIRED or not context.check_hostname:
            raise TransportRefused("certificate verification is not enabled")
        self._used = True  # set before connecting: a failed attempt still counts as the one attempt
        connection = http.client.HTTPSConnection(HOST, PORT, timeout=connect_timeout, context=context)
        try:
            connection.connect()
            if connection.sock is not None:
                connection.sock.settimeout(read_timeout)
            send = dict(headers)
            send["Host"] = HOST
            send["Connection"] = "close"
            connection.request("GET", TARGET, headers=send)
            response = connection.getresponse()
        except http.client.HTTPException as exc:
            connection.close()
            raise TransportFailure(type(exc).__name__) from exc
        except BaseException:
            connection.close()
            raise
        return HttpsResponse(connection, response)
