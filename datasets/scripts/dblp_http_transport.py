"""The one real network transport for datasets/scripts/acquire_dblp.py.

Only acquire_dblp.build_real_transport() imports this module, and only after every execution
gate has passed. Tests never construct HttpsTransport and never call it.

Properties, all fixed here and not configurable:
  - HTTPS to drops.dagstuhl.de on port 443 only, with certificate and host name verification
    from ssl.create_default_context().
  - http.client never follows a redirect. A 3xx answer is returned as is, and the caller rejects it.
  - No retry, no resume, no proxy handling beyond the platform default, no cookies.
  - A fresh connection per request, closed after the body is read or abandoned.
  - The body is read only through read(n), where the CALLER chooses n before each read. This
    module never reads on its own, never reads more than n, and never reads for HEAD.

Meaning of "body bytes": the limits in acquire_dblp.py count application-level HTTP body bytes
returned by read(n) calls. They do not count TCP or TLS wire traffic, request or response headers,
chunked-encoding framing, or any transport-layer overhead, and the request asks for identity
encoding so no decompression is involved.
"""
from __future__ import annotations

import http.client
import re
import ssl

ALLOWED_HOST = "drops.dagstuhl.de"
PATH_RE = re.compile(r"^/storage/artifacts/dblp/xml/[0-9]{4}/[A-Za-z0-9_.-]+$")
URL_PREFIX = f"https://{ALLOWED_HOST}"
MAX_READ_BYTES = 65536  # upper bound on any single read request, whatever the caller asks


class TransportRefused(Exception):
    """Raised before any connection is opened."""


class OversizedRead(Exception):
    """The underlying read returned more than requested. `.partial` holds the first `size` bytes."""

    def __init__(self, partial: bytes):
        super().__init__("the underlying read returned more bytes than requested")
        self.partial = partial


class HttpsResponse:
    def __init__(self, connection: http.client.HTTPSConnection, response: http.client.HTTPResponse, method: str):
        self._connection = connection
        self._response = response
        self._method = method
        self.status = int(response.status)
        self.headers = {name.lower(): value for name, value in response.getheaders()}

    def read(self, size: int) -> bytes:
        """Return at most `size` body bytes. b"" means end of body. A HEAD response has no body.

        The size is validated and capped here, and the underlying read is asked for exactly that
        many bytes at most. An exception from the underlying read (for example
        http.client.IncompleteRead, which carries .partial) is passed through unchanged so the
        caller can account for the partial bytes.
        """
        if type(size) is not int or size <= 0:
            raise ValueError("read size must be a positive integer")
        if self._method == "HEAD":
            return b""
        size = min(size, MAX_READ_BYTES)
        data = self._response.read(size)
        if len(data) > size:
            raise OversizedRead(bytes(data[:size]))
        return data

    def close(self) -> None:
        self._connection.close()


class HttpsTransport:
    is_real_network_transport = True

    def request(self, method: str, url: str, timeout: float) -> HttpsResponse:
        if method not in ("HEAD", "GET"):
            raise TransportRefused("only HEAD and GET are allowed")
        if not url.startswith(URL_PREFIX):
            raise TransportRefused("host is not drops.dagstuhl.de over https")
        path = url[len(URL_PREFIX):]
        if not PATH_RE.match(path):
            raise TransportRefused("path is outside the fixed DROPS artifact area")
        context = ssl.create_default_context()
        if context.verify_mode != ssl.CERT_REQUIRED or not context.check_hostname:
            raise TransportRefused("certificate verification is not enabled")
        connection = http.client.HTTPSConnection(ALLOWED_HOST, 443, timeout=timeout, context=context)
        try:
            connection.request(
                method,
                path,
                headers={
                    "Host": ALLOWED_HOST,
                    "Accept-Encoding": "identity",
                    "Connection": "close",
                    "User-Agent": "ScholarChain-dataset-acquire/1",
                },
            )
            response = connection.getresponse()
        except BaseException:
            connection.close()
            raise
        return HttpsResponse(connection, response, method)
