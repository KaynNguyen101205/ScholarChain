"""The one real network transport for datasets/scripts/capture_orcid_works_pilot.py (Phase 4I, ORCID works pilot). HUMAN-RUN ONLY.

Only capture_orcid_works_pilot.build_real_transport() imports this module, and only after every pre-flight gate has passed and the
exclusive attempt marker exists. Tests never call HttpsTransport.request: they use fake transports and a fail-hard network guard.
It shares nothing with the other transports, which stay byte-unchanged.

Fixed properties (not configurable):
  - HTTPS on port 443 to exactly ONE host, pub.orcid.org, with certificate and host-name verification from
    ssl.create_default_context(). GET only. No credentials, no cookies, no proxy handling beyond the platform default.
  - The URL must match https://pub.orcid.org/v3.0/<iD>/works exactly (the human's route selection, phase-4i/07-order-3.txt and
    08), or the request is refused BEFORE any name resolution. No other route can pass, so there is no silent route switch.
  - Only the headers Accept, Accept-Encoding and User-Agent may be supplied; Accept must be application/vnd.orcid+json and
    Accept-Encoding must be identity.
  - http.client never follows a redirect; a 3xx is returned as is and the caller stops on it (HTTP_STATUS_STOP).
  - One fresh connection per request, closed after the body is read or abandoned. No retry.
  - The body is read only through read(n), where the CALLER chooses n before each read; at most one receive per call; an
    over-delivery is cut to n and raised as OversizedRead.

Attempt boundary (07 section E-C C.1): a request is ATTEMPTED once DNS resolution of the host or a TCP connect has started. This
module sets progress["connect_started"] = True immediately before calling getaddrinfo, so the caller can tell a refusal or an
interruption before the connection attempt (SKIPPED) from one after it (STOPPED). A refusal raised before that point carries
attempted = False.

Connect-stage outcomes (07 section E-C C.2 group 1), raised as ConnectStageError with .outcome:
  DNS_FAILED (getaddrinfo failed), CONNECT_TIMEOUT (the TCP connect timed out), CONNECT_FAILED (the TCP connect failed, or the
  TLS handshake failed for a reason other than certificate verification), TLS_VERIFY_FAILED (certificate or host-name
  verification failed).
Overall deadline (review 4I-I2 F2): request() takes deadline_seconds, the per-request budget (60 s), and measures it from the
attempt boundary on its own monotonic clock. Before the body:
  - after name resolution, a spent budget is CONNECT_TIMEOUT and no connect is started;
  - each TCP connect attempt uses min(connect timeout, remaining) and the loop stops when the budget is spent (CONNECT_TIMEOUT);
  - the TLS handshake uses min(connect timeout, remaining);
  - before the request is sent and again before getresponse, the socket timeout is min(read timeout, remaining); a spent budget
    raises TimeoutError, which the caller records as TIMEOUT.
The caller keeps enforcing the same budget for every body read.
Remaining known limits:
  - getaddrinfo has no timeout parameter, so name resolution itself is not bounded by the budget; the budget is checked as soon
    as it returns.
  - Per-receive header phase: while the request is sent and the status line and headers are read, the socket timeout bounds
    each receive (min(30 s, remaining) set before each phase), not the header phase as a whole, so a server that trickles header
    bytes can extend that phase. The caller checks the 60 s budget as soon as the response headers are returned (TIMEOUT), and
    every body read is bounded by the remaining budget.

Meaning of "body bytes": application-level HTTP body bytes returned by read(n) calls, not TCP or TLS traffic.
"""
from __future__ import annotations

import http.client
import re
import socket
import ssl
import time
from typing import Any, Callable, Mapping, MutableMapping, Optional

ALLOWED_HOST = "pub.orcid.org"
PORT = 443
# Used with fullmatch only (review 4I-I2 F11): $ would accept a final newline.
URL_SHAPE = re.compile(r"https://pub\.orcid\.org(/v3\.0/[0-9]{4}-[0-9]{4}-[0-9]{4}-[0-9]{3}[0-9X]/works)")
DEFAULT_DEADLINE_SECONDS = 60.0
MAX_READ_BYTES = 65536
ALLOWED_REQUEST_HEADERS = ("Accept", "Accept-Encoding", "User-Agent")
REQUIRED_ACCEPT = "application/vnd.orcid+json"
REQUIRED_ACCEPT_ENCODING = "identity"


class TransportRefused(OSError):
    """Raised before any name resolution or connection: nothing was attempted."""

    kind = "refused"
    attempted = False


class ConnectStageError(OSError):
    """A connect-stage failure after the attempt began. `.outcome` is one of the four group 1 outcomes."""

    kind = "connect"
    attempted = True

    def __init__(self, outcome: str, message: str):
        super().__init__(message)
        self.outcome = outcome


class TransportFailure(OSError):
    """An http.client protocol error after the connection was made. `.partial` holds any bytes it carried."""

    kind = "protocol"
    attempted = True

    def __init__(self, message: str, partial: bytes = b""):
        super().__init__(message)
        self.partial = partial


class IncompleteBody(TransportFailure):
    """The body ended before its declared length (http.client.IncompleteRead)."""

    kind = "incomplete"


class OversizedRead(OSError):
    """The underlying read returned more than requested. `.partial` holds the first `size` bytes only."""

    kind = "oversized"
    attempted = True

    def __init__(self, partial: bytes):
        super().__init__("the underlying read returned more bytes than requested")
        self.partial = partial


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


def split_url(url: str) -> str:
    """Return the path for the one allowed URL shape, or raise TransportRefused."""
    if not isinstance(url, str):
        raise TransportRefused("the URL is not a string")
    match = URL_SHAPE.fullmatch(url)
    if not match:
        raise TransportRefused("the URL is outside https://pub.orcid.org/v3.0/<iD>/works")
    return match.group(1)


def _check_request(method: str, url: str, headers: Mapping[str, str], connect_timeout: float, read_timeout: float) -> str:
    if method != "GET":
        raise TransportRefused("only GET is allowed")
    path = split_url(url)
    if set(headers) - set(ALLOWED_REQUEST_HEADERS):
        raise TransportRefused("a request header outside the fixed set was supplied")
    if headers.get("Accept") != REQUIRED_ACCEPT:
        raise TransportRefused("Accept must be application/vnd.orcid+json")
    if headers.get("Accept-Encoding") != REQUIRED_ACCEPT_ENCODING:
        raise TransportRefused("Accept-Encoding must be identity")
    for timeout in (connect_timeout, read_timeout):
        if not (isinstance(timeout, (int, float)) and 0 < timeout < float("inf")):
            raise TransportRefused("timeouts must be finite and positive")
    return path


class HttpsTransport:
    is_real_network_transport = True

    def __init__(self, clock: Callable[[], float] = time.monotonic, socket_factory: Optional[Callable[..., Any]] = None,
                 context_factory: Callable[[], ssl.SSLContext] = ssl.create_default_context):
        # Injectable only so that tests can exercise the deadline logic with fakes; the defaults are the real ones.
        self._clock = clock
        self._socket_factory = socket_factory
        self._context_factory = context_factory

    def request(
        self,
        method: str,
        url: str,
        headers: Mapping[str, str],
        connect_timeout: float,
        read_timeout: float,
        progress: Optional[MutableMapping[str, bool]] = None,
        deadline_seconds: float = DEFAULT_DEADLINE_SECONDS,
    ) -> HttpsResponse:
        path = _check_request(method, url, headers, connect_timeout, read_timeout)
        if not (isinstance(deadline_seconds, (int, float)) and 0 < deadline_seconds < float("inf")):
            raise TransportRefused("the deadline must be finite and positive")
        context = self._context_factory()
        if context.verify_mode != ssl.CERT_REQUIRED or not context.check_hostname:
            raise TransportRefused("certificate verification is not enabled")
        started = self._clock()

        def remaining() -> float:
            return deadline_seconds - (self._clock() - started)

        if progress is not None:
            progress["connect_started"] = True  # the attempt boundary: DNS resolution starts now
        try:
            addresses = socket.getaddrinfo(ALLOWED_HOST, PORT, type=socket.SOCK_STREAM, proto=socket.IPPROTO_TCP)
        except OSError as exc:
            raise ConnectStageError("DNS_FAILED", f"name resolution failed: {type(exc).__name__}") from exc
        if remaining() <= 0:
            raise ConnectStageError("CONNECT_TIMEOUT", "the per-request deadline was spent during name resolution")
        make_socket = self._socket_factory or socket.socket
        raw = None
        last: Optional[ConnectStageError] = None
        for family, kind, proto, _canon, address in addresses:
            budget = remaining()
            if budget <= 0:
                last = ConnectStageError("CONNECT_TIMEOUT", "the per-request deadline was spent while connecting")
                break
            candidate = make_socket(family, kind, proto)
            candidate.settimeout(min(connect_timeout, budget))
            try:
                candidate.connect(address)
                raw = candidate
                break
            except socket.timeout:
                candidate.close()
                last = ConnectStageError("CONNECT_TIMEOUT", "the TCP connect timed out")
            except OSError as exc:
                candidate.close()
                last = ConnectStageError("CONNECT_FAILED", f"the TCP connect failed: {type(exc).__name__}")
        if raw is None:
            raise last or ConnectStageError("CONNECT_FAILED", "no address could be connected")
        budget = remaining()
        if budget <= 0:
            raw.close()
            raise ConnectStageError("CONNECT_TIMEOUT", "the per-request deadline was spent before the TLS handshake")
        raw.settimeout(min(connect_timeout, budget))
        try:
            tls = context.wrap_socket(raw, server_hostname=ALLOWED_HOST)
        except ssl.SSLCertVerificationError as exc:
            raw.close()
            raise ConnectStageError("TLS_VERIFY_FAILED", "certificate or host-name verification failed") from exc
        except socket.timeout as exc:
            raw.close()
            raise ConnectStageError("CONNECT_TIMEOUT", "the TLS handshake timed out") from exc
        except (ssl.SSLError, OSError) as exc:
            raw.close()
            raise ConnectStageError("CONNECT_FAILED", f"the TLS handshake failed: {type(exc).__name__}") from exc
        connection = http.client.HTTPSConnection(ALLOWED_HOST, PORT, timeout=read_timeout, context=context)
        connection.sock = tls  # already connected and verified; http.client does not connect again

        def bound_socket_timeout() -> None:
            budget = remaining()
            if budget <= 0:
                raise TimeoutError("the per-request deadline was spent before the response")
            tls.settimeout(min(read_timeout, budget))

        try:
            send = dict(headers)
            send["Host"] = ALLOWED_HOST
            send["Connection"] = "close"
            bound_socket_timeout()
            connection.request("GET", path, headers=send)
            bound_socket_timeout()
            response = connection.getresponse()
        except http.client.HTTPException as exc:
            connection.close()
            raise TransportFailure(type(exc).__name__) from exc
        except BaseException:
            connection.close()
            raise
        return HttpsResponse(connection, response, tls)
