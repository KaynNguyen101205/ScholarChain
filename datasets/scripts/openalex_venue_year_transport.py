"""The one real network transport for datasets/scripts/capture_openalex_venue_year.py (U4 option A2, openalex-venue-year).

Only capture_openalex_venue_year.build_real_transport() imports this module, and only after every execution gate has passed
and the stage's exclusive attempt marker has been created. Tests never call HttpsTransport.request with a reachable address.
It is a separate module from api_pilot_transport.py and crossref_cohort_transport.py and shares nothing with them, so those
stay byte-unchanged.

Properties, all fixed here and not configurable:
  - HTTPS on port 443 to exactly ONE host, api.openalex.org, with certificate and host name verification from
    ssl.create_default_context(). GET only.
  - The URL must match one of the fixed shapes below or the request is refused before any connection is opened:
      /sources?search=design%20automation%20(conference|workshop)&per_page=50                       (Stage R1, R2)
      /works?filter=primary_location.source.id:<S-ids>,publication_year:<years>&group_by=...&per_page=100&corpus=(core|all)
      /works?filter=primary_location.source.id:<S-ids>,publication_year:<year>&select=<names>[&sample=300&seed=20261108]
             &per_page=100&page=<1-3>&corpus=core                                                   (Stage F list)
      /works/W<digits>?select=<names>                                                                (Stage F single)
    No api_key, mailto, cursor or any other parameter can pass a shape, and no other path can. The seed is the policy's
    selection.seed (20261108), fixed here too; the validator binds the policy value to the same coded seed.
  - Only the headers Accept, Accept-Encoding and User-Agent may be supplied, and Accept-Encoding must be exactly "identity".
  - http.client never follows a redirect. A 3xx answer is returned as is and the caller records it as a stop.
  - No retry, no cookies, no credentials, no proxy handling beyond the platform default. A fresh connection per request.
  - The body is read only through read(n), where the CALLER chooses n before each read; an over-delivery is cut to n and
    raised as OversizedRead. Each read uses read1 (at most one receive), and the caller sets the socket timeout before each read.
  - One request deadline (the caller's deadline_seconds, 60 s in the policy) covers every phase after name resolution. The TCP
    connect and the TLS handshake run with the timeout min(connect timeout, deadline), and the deadline is checked again when
    they return. Every later send and receive (request line, status line, headers and body) goes through DeadlineSocket, which
    sets the socket timeout to min(read timeout, time left before the deadline) before each operation and raises TimeoutError
    once the deadline has passed. LIMIT: DNS resolution (getaddrinfo inside socket.create_connection) cannot be interrupted
    from Python and is bounded only by the platform resolver's own timeouts, not by this deadline; the deadline check after
    connect then stops the request if resolution used the whole budget.
  - Errors, by whether the request may have been sent. Before connection.request() starts to send: a refusal of the URL,
    method, headers or timeouts is TransportRefused (no connection opened); a DNS, TCP connect or TLS handshake failure
    re-raises the platform OSError unchanged (no request byte sent). From the first send on (sending the request, awaiting
    and reading the status line and headers): an http.client protocol error is TransportFailure, and any other OSError
    except a timeout (a reset, a broken pipe, a TLS record error) is RequestSentFailure, a TransportFailure, because the
    request may have reached the server and may have been billed. A TimeoutError (including the deadline) stays a
    TimeoutError in every phase. Body reads raise IncompleteBody or TransportFailure for protocol errors and pass socket
    errors and timeouts through unchanged.

"Body bytes" are application-level HTTP body bytes returned by read(n) calls, not TCP or TLS traffic.
"""
from __future__ import annotations

import http.client
import io
import re
import ssl
import time
from typing import Any, Callable, Mapping
from urllib.parse import urlsplit

ALLOWED_HOSTS = ("api.openalex.org",)
PORT = 443
_S_IDS = r"S[0-9]{1,12}(?:\|S[0-9]{1,12}){0,19}"
_YEARS = r"[0-9]{4}(?:\|[0-9]{4}){0,99}"
_SELECT = r"[a-z_]+(?:,[a-z_]+){0,19}"
SEED = "20261108"  # policy selection.seed; the only seed a sample URL may carry
URL_SHAPES = (
    re.compile(r"^https://api\.openalex\.org(/sources\?search=design%20automation%20(?:conference|workshop)&per_page=50)$"),
    re.compile(r"^https://api\.openalex\.org(/works\?filter=primary_location\.source\.id:" + _S_IDS + r",publication_year:" + _YEARS
               + r"&group_by=primary_location\.source\.id,publication_year&per_page=100&corpus=(?:core|all))$"),
    re.compile(r"^https://api\.openalex\.org(/works\?filter=primary_location\.source\.id:" + _S_IDS + r",publication_year:[0-9]{4}"
               + r"&select=" + _SELECT + r"(?:&sample=300&seed=" + SEED + r")?&per_page=100&page=[1-3]&corpus=core)$"),
    re.compile(r"^https://api\.openalex\.org(/works/W[0-9]{1,12}\?select=" + _SELECT + r")$"),
)
MAX_READ_BYTES = 65536
ALLOWED_REQUEST_HEADERS = ("Accept", "Accept-Encoding", "User-Agent")
REQUIRED_ACCEPT_ENCODING = "identity"
FORBIDDEN_QUERY_WORDS = ("api_key", "mailto", "cursor", "email")


class TransportRefused(OSError):
    """Raised before any connection is opened."""

    kind = "refused"


class TransportFailure(OSError):
    """An http.client protocol error, wrapped so callers need only catch OSError. `.partial` holds any bytes it carried."""

    kind = "protocol"

    def __init__(self, message: str, partial: bytes = b""):
        super().__init__(message)
        self.partial = partial


class RequestSentFailure(TransportFailure):
    """A socket error other than a timeout (OSError: a reset, a broken pipe, a TLS record error) raised after the request
    started to be sent, while sending it or awaiting and reading the status line and headers. The request may have reached
    the server and may have been billed. The message is the original exception type name. Its kind stays "protocol"."""


class IncompleteBody(TransportFailure):
    kind = "incomplete"


class OversizedRead(OSError):
    kind = "oversized"

    def __init__(self, partial: bytes):
        super().__init__("the underlying read returned more bytes than requested")
        self.partial = partial


class _DeadlineReader(io.RawIOBase):
    """The raw stream behind DeadlineSocket.makefile: every receive goes through DeadlineSocket.recv_into."""

    def __init__(self, owner: "DeadlineSocket"):
        super().__init__()
        self._owner = owner

    def readable(self) -> bool:
        return True

    def readinto(self, buffer) -> int:
        return self._owner.recv_into(buffer)


class DeadlineSocket:
    """Wraps the connected socket so that one absolute deadline bounds every send and receive after connect."""

    def __init__(self, sock: Any, deadline_at: float, read_timeout: float, clock: Callable[[], float]):
        self._sock = sock
        self._deadline_at = deadline_at
        self._read_timeout = read_timeout
        self._clock = clock

    def _timeout(self) -> float:
        left = self._deadline_at - self._clock()
        if left <= 0:
            raise TimeoutError("request deadline")
        return min(self._read_timeout, left)

    def settimeout(self, seconds: float) -> None:
        """The caller's per-receive timeout; the deadline still caps it before each operation."""
        self._read_timeout = seconds

    def sendall(self, data: bytes) -> None:
        self._sock.settimeout(self._timeout())
        self._sock.sendall(data)

    def recv_into(self, buffer) -> int:
        self._sock.settimeout(self._timeout())
        return self._sock.recv_into(buffer)

    def makefile(self, mode: str = "rb", *args: Any, **kwargs: Any) -> io.BufferedReader:
        if mode != "rb":
            raise ValueError("only a binary read stream is provided")
        return io.BufferedReader(_DeadlineReader(self))

    def close(self) -> None:
        self._sock.close()


class HttpsResponse:
    def __init__(self, connection: http.client.HTTPSConnection, response: http.client.HTTPResponse, sock=None):
        self._connection = connection
        self._response = response
        self._sock = sock
        self.status = int(response.status)
        headers: dict[str, str] = {}
        for name, value in response.getheaders():
            lowered = name.lower()
            headers[lowered] = value if lowered not in headers else headers[lowered] + ", " + value
        self.headers = headers

    def set_read_timeout(self, seconds: float) -> None:
        if not (isinstance(seconds, (int, float)) and 0 < seconds < float("inf")):
            raise ValueError("the read timeout must be finite and positive")
        if self._sock is not None:
            self._sock.settimeout(seconds)

    def read(self, size: int) -> bytes:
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
    """Return (host, path-and-query) for an allowed URL shape, or raise TransportRefused."""
    if not isinstance(url, str):
        raise TransportRefused("the URL is not a string")
    lowered = url.lower()
    if any(word in lowered for word in FORBIDDEN_QUERY_WORDS):
        raise TransportRefused("a key, contact address or cursor parameter is never sent")
    for shape in URL_SHAPES:
        match = shape.match(url)
        if match:
            host = urlsplit(url).hostname
            if host not in ALLOWED_HOSTS:
                raise TransportRefused("host is not allowed")
            return host, match.group(1)
    raise TransportRefused("URL is outside the fixed openalex-venue-year shapes over https")


class HttpsTransport:
    is_real_network_transport = True

    def __init__(self, *, clock: Callable[[], float] = time.monotonic, connection_class: Any = http.client.HTTPSConnection):
        """build_real_transport() uses the defaults. Tests inject a fake clock and a fake connection class, never a socket."""
        self._clock = clock
        self._connection_class = connection_class

    def request(self, method: str, url: str, headers: Mapping[str, str], connect_timeout: float, read_timeout: float,
                deadline_seconds: float) -> HttpsResponse:
        if method != "GET":
            raise TransportRefused("only GET is allowed")
        host, path = split_url(url)
        if set(headers) - set(ALLOWED_REQUEST_HEADERS):
            raise TransportRefused("a request header outside the fixed set was supplied")
        if headers.get("Accept-Encoding") != REQUIRED_ACCEPT_ENCODING:
            raise TransportRefused("Accept-Encoding must be identity")
        for timeout in (connect_timeout, read_timeout, deadline_seconds):
            if not (isinstance(timeout, (int, float)) and 0 < timeout < float("inf")):
                raise TransportRefused("timeouts and the deadline must be finite and positive")
        context = ssl.create_default_context()
        if context.verify_mode != ssl.CERT_REQUIRED or not context.check_hostname:
            raise TransportRefused("certificate verification is not enabled")
        deadline_at = self._clock() + deadline_seconds
        connection = self._connection_class(host, PORT, timeout=min(connect_timeout, deadline_seconds), context=context)
        sock = None
        sending = False  # True from the first send on: from then the request may have reached the server
        try:
            connection.connect()  # DNS, TCP and TLS; see the module docstring for the DNS limit
            if self._clock() >= deadline_at:
                raise TimeoutError("request deadline reached during connect")
            sock = DeadlineSocket(connection.sock, deadline_at, read_timeout, self._clock)
            connection.sock = sock
            send = dict(headers)
            send["Host"] = host
            send["Connection"] = "close"
            sending = True
            connection.request("GET", path, headers=send)
            response = connection.getresponse()
        except http.client.HTTPException as exc:
            connection.close()
            raise TransportFailure(type(exc).__name__) from exc
        except TimeoutError:
            connection.close()
            raise
        except OSError as exc:
            connection.close()
            if sending:
                raise RequestSentFailure(type(exc).__name__) from exc
            raise  # DNS, TCP connect or TLS handshake: no request byte was sent
        except BaseException:
            connection.close()
            raise
        return HttpsResponse(connection, response, sock)
