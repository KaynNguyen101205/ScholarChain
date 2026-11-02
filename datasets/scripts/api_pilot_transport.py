"""The one real network transport for datasets/scripts/capture_api_pilot.py (Phase 3H API pilot).

Only capture_api_pilot.build_real_transport() imports this module, and only after every execution
gate has passed. Tests never construct HttpsTransport and never call it. It follows the design of
dblp_http_transport.py but is a separate module with its own fixed hosts, so nothing here changes
the DBLP transport.

Properties, all fixed here and not configurable:
  - HTTPS on port 443 to exactly two hosts, api.openalex.org and api.crossref.org, with certificate
    and host name verification from ssl.create_default_context(). GET only.
  - The URL shape must match one of two fixed endpoint patterns (OpenAlex work lookup by DOI,
    Crossref works filtered by DOI) or the request is refused before any connection is opened.
  - http.client never follows a redirect. A 3xx answer is returned as is and the caller records it
    as a provider-stopping outcome.
  - No retry, no proxy handling beyond the platform default, no cookies, no credentials. A fresh
    connection per request, closed after the body is read or abandoned.
  - The connect timeout and the read timeout are both finite and are passed in by the caller.
  - The body is read only through read(n), where the CALLER chooses n before each read. This module
    never reads on its own and never reads more than n.

Meaning of "body bytes": the limits enforced by the caller count application-level HTTP body bytes
returned by read(n) calls. They do not count TCP or TLS wire traffic, request or response headers,
chunked-encoding framing or any transport-layer overhead. The request asks for identity encoding
so no decompression is involved.
"""
from __future__ import annotations

import http.client
import re
import ssl
from typing import Mapping
from urllib.parse import urlsplit

ALLOWED_HOSTS = ("api.openalex.org", "api.crossref.org")
URL_SHAPES = (
    re.compile(r"^https://api\.openalex\.org(/works/doi:10\.[0-9]{4,9}/[A-Za-z0-9%._~()/-]+\?select=[A-Za-z_,]+)$"),
    re.compile(r"^https://api\.crossref\.org(/works\?filter=doi:10\.[0-9]{4,9}/[A-Za-z0-9%._~()/-]+&rows=1&select=[A-Za-z,-]+)$"),
)
MAX_READ_BYTES = 65536  # upper bound on any single read request, whatever the caller asks
ALLOWED_REQUEST_HEADERS = ("Accept", "Accept-Encoding", "User-Agent")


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

        An exception from the underlying read (for example http.client.IncompleteRead, which
        carries .partial, or a timeout) is passed through unchanged so the caller can account for it.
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


def split_url(url: str) -> tuple[str, str]:
    """Return (host, path-and-query) for an allowed URL, or raise TransportRefused."""
    if not isinstance(url, str):
        raise TransportRefused("the URL is not a string")
    for shape in URL_SHAPES:
        match = shape.match(url)
        if match:
            host = urlsplit(url).hostname
            if host not in ALLOWED_HOSTS:
                raise TransportRefused("host is not allowed")
            return host, match.group(1)
    raise TransportRefused("URL is outside the two fixed endpoint patterns over https")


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
        for timeout in (connect_timeout, read_timeout):
            if not (isinstance(timeout, (int, float)) and 0 < timeout < float("inf")):
                raise TransportRefused("timeouts must be finite and positive")
        context = ssl.create_default_context()
        if context.verify_mode != ssl.CERT_REQUIRED or not context.check_hostname:
            raise TransportRefused("certificate verification is not enabled")
        connection = http.client.HTTPSConnection(host, 443, timeout=connect_timeout, context=context)
        try:
            connection.connect()
            if connection.sock is not None:
                connection.sock.settimeout(read_timeout)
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
        return HttpsResponse(connection, response)
