"""The one real network transport for datasets/scripts/capture_crossref_cohort.py (Phase 4G, Crossref DOI cohort, H-CR-1..9).

Only capture_crossref_cohort.build_real_transport() imports this module, and only after every execution gate has passed and
the exclusive attempt marker has been created. Tests never call HttpsTransport.request with a reachable address. It is a
separate module from api_pilot_transport.py (which allows two hosts) and shares nothing with it, so the pilot transport stays
byte-unchanged.

Properties, all fixed here and not configurable:
  - HTTPS on port 443 to exactly ONE host, api.crossref.org (ALLOWED_HOSTS), with certificate and host name verification from
    ssl.create_default_context(). GET only.
  - The URL must match the single fixed Crossref works-by-DOI shape (filter=doi:<DOI>&rows=1&select=<names>) or the request is
    refused before any connection is opened. No mailto parameter and no other parameter can pass the shape.
  - Only the headers Accept, Accept-Encoding and User-Agent may be supplied, and Accept-Encoding must be exactly "identity", so
    no compressed body is requested and nothing is decompressed.
  - http.client never follows a redirect. A 3xx answer is returned as is and the caller records it as a stopping outcome.
  - No retry, no cookies, no credentials, no proxy handling beyond the platform default. A fresh connection per request, closed
    after the body is read or abandoned.
  - The connect timeout and the read timeout are finite and are passed in by the caller.
  - The body is read only through read(n), where the CALLER chooses n before each read. This module never reads on its own and
    never returns more than n bytes: an underlying over-delivery is cut to n and raised as OversizedRead.
  - Each read(n) uses http.client's read1, which makes at most one receive on the socket, and the caller sets the socket
    timeout before each read (set_read_timeout), so one read can never outlast the caller's remaining per-request deadline.

Meaning of "body bytes": the limits enforced by the caller count application-level HTTP body bytes returned by read(n) calls.
They do not count TCP or TLS wire traffic, response headers, chunked-encoding framing or transport-layer buffering. http.client
reads the socket through a buffered reader, and TLS decrypts whole records, so the platform may hold socket bytes it has not
returned. Those bytes are never returned to the caller, never stored and never parsed; this is the stated limit of
application-level accounting.
"""
from __future__ import annotations

import http.client
import re
import ssl
from typing import Mapping
from urllib.parse import urlsplit

ALLOWED_HOSTS = ("api.crossref.org",)
PORT = 443
URL_SHAPE = re.compile(r"^https://api\.crossref\.org(/works\?filter=doi:10\.[0-9]{4,9}/[A-Za-z0-9%._~()/-]+&rows=1&select=[A-Za-z,-]+)$")
MAX_READ_BYTES = 65536  # upper bound on any single read request, whatever the caller asks
ALLOWED_REQUEST_HEADERS = ("Accept", "Accept-Encoding", "User-Agent")
REQUIRED_ACCEPT_ENCODING = "identity"


class TransportRefused(OSError):
    """Raised before any connection is opened."""

    kind = "refused"


class TransportFailure(OSError):
    """An http.client protocol error, wrapped so callers need only catch OSError. `.partial` holds any bytes it carried."""

    kind = "protocol"

    def __init__(self, message: str, partial: bytes = b""):
        super().__init__(message)
        self.partial = partial


class IncompleteBody(TransportFailure):
    """The body ended before its declared length (http.client.IncompleteRead). `.partial` holds the bytes it carried."""

    kind = "incomplete"


class OversizedRead(OSError):
    """The underlying read returned more than requested. `.partial` holds the first `size` bytes only."""

    kind = "oversized"

    def __init__(self, partial: bytes):
        super().__init__("the underlying read returned more bytes than requested")
        self.partial = partial


class HttpsResponse:
    def __init__(self, connection: http.client.HTTPSConnection, response: http.client.HTTPResponse, sock=None):
        self._connection = connection
        self._response = response
        self._sock = sock  # kept here: http.client drops connection.sock after a Connection: close response
        self.status = int(response.status)
        headers: dict[str, str] = {}
        for name, value in response.getheaders():
            lowered = name.lower()
            # A repeated header is joined, so a duplicated Content-Length can never be read as one clean value.
            headers[lowered] = value if lowered not in headers else headers[lowered] + ", " + value
        self.headers = headers

    def set_read_timeout(self, seconds: float) -> None:
        """Set the socket timeout for the next read. The caller passes min(read timeout, remaining deadline)."""
        if not (isinstance(seconds, (int, float)) and 0 < seconds < float("inf")):
            raise ValueError("the read timeout must be finite and positive")
        if self._sock is not None:
            self._sock.settimeout(seconds)

    def read(self, size: int) -> bytes:
        """Return at most `size` body bytes, with at most one receive. b"" means end of body (or, before a declared length, a
        premature end that the caller records as a truncated body)."""
        if type(size) is not int or size <= 0:
            raise ValueError("read size must be a positive integer")
        size = min(size, MAX_READ_BYTES)
        try:
            data = self._response.read1(size)
        except http.client.IncompleteRead as exc:
            raise IncompleteBody("IncompleteRead", bytes(exc.partial or b"")[:size]) from exc
        except http.client.HTTPException as exc:
            raise TransportFailure(type(exc).__name__, bytes(getattr(exc, "partial", b"") or b"")[:size]) from exc
        if len(data) > size:
            raise OversizedRead(bytes(data[:size]))
        return data

    def close(self) -> None:
        self._connection.close()


def split_url(url: str) -> tuple[str, str]:
    """Return (host, path-and-query) for the allowed URL shape, or raise TransportRefused."""
    if not isinstance(url, str):
        raise TransportRefused("the URL is not a string")
    match = URL_SHAPE.match(url)
    if not match:
        raise TransportRefused("URL is outside the fixed Crossref works-by-DOI pattern over https")
    host = urlsplit(url).hostname
    if host not in ALLOWED_HOSTS:
        raise TransportRefused("host is not allowed")
    return host, match.group(1)


class HttpsTransport:
    is_real_network_transport = True

    def request(
        self,
        method: str,
        url: str,
        headers: Mapping[str, str],
        connect_timeout: float,
        read_timeout: float,
    ) -> HttpsResponse:
        if method != "GET":
            raise TransportRefused("only GET is allowed")
        host, path = split_url(url)
        if set(headers) - set(ALLOWED_REQUEST_HEADERS):
            raise TransportRefused("a request header outside the fixed set was supplied")
        if headers.get("Accept-Encoding") != REQUIRED_ACCEPT_ENCODING:
            raise TransportRefused("Accept-Encoding must be identity")
        for timeout in (connect_timeout, read_timeout):
            if not (isinstance(timeout, (int, float)) and 0 < timeout < float("inf")):
                raise TransportRefused("timeouts must be finite and positive")
        context = ssl.create_default_context()
        if context.verify_mode != ssl.CERT_REQUIRED or not context.check_hostname:
            raise TransportRefused("certificate verification is not enabled")
        connection = http.client.HTTPSConnection(host, PORT, timeout=connect_timeout, context=context)
        sock = None
        try:
            connection.connect()
            sock = connection.sock
            if sock is not None:
                sock.settimeout(read_timeout)
            send = dict(headers)
            send["Host"] = host
            send["Connection"] = "close"
            connection.request("GET", path, headers=send)
            response = connection.getresponse()
        except http.client.HTTPException as exc:
            connection.close()
            raise TransportFailure(type(exc).__name__) from exc
        except BaseException:
            connection.close()
            raise
        return HttpsResponse(connection, response, sock)
