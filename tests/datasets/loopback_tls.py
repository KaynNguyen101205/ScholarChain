"""Loopback-only TLS test server and seams for the openalex-venue-year transport (work order 5A-TE-14).

Everything here binds 127.0.0.1 on an ephemeral port. No name is resolved and no external address is ever contacted: the
connection class handed to the transport refuses any address other than ("api.openalex.org", 443) and then connects to the
loopback port instead, while the TLS layer still verifies the server certificate and the host name api.openalex.org
against a throwaway test CA generated with the openssl CLI inside a TemporaryDirectory.

The server drives TLS through ssl.MemoryBIO, so a test decides exactly which bytes go out in which TLS record and when:
headers and body in separate records, a close_notify or a bare TCP close, a TCP reset (SO_LINGER 0), or raw bytes that are
not a valid TLS record.
"""
from __future__ import annotations

import http.client
import importlib.util
import shutil
import socket
import ssl
import struct
import subprocess
import sys
import tempfile
import threading
import time
from pathlib import Path
from typing import Callable, Optional

sys.dont_write_bytecode = True

REPO_ROOT = Path(__file__).resolve().parents[2]
SCRIPTS = REPO_ROOT / "datasets" / "scripts"
OPENALEX_HOST = "api.openalex.org"
LOOPBACK = "127.0.0.1"
SERVER_TIMEOUT = 5.0

# Markers that exist only in server responses. None of them may appear in a request log or a stage report.
BODY_MARKER = "BODYMARK-q7Zt3"
HEADER_MARKER = "HDRMARK-v9Kp2"
REASON_MARKER = "REASONMARK-x4Wn8"
RESPONSE_MARKERS = (BODY_MARKER, HEADER_MARKER, REASON_MARKER)
BODY = ('{"meta":{"count":0,"probe":"' + BODY_MARKER + '"},"results":[],"padding":"' + "p" * 120 + '"}').encode("ascii")


def ensure_scripts_on_path() -> None:
    if str(SCRIPTS) not in sys.path:
        sys.path.insert(0, str(SCRIPTS))


def load_module_from_source(name: str, source: str, directory: Path):
    """Write `source` to directory/<name>.py and import it under `name` (never a name the real scripts use)."""
    path = directory / f"{name}.py"
    path.write_text(source, encoding="utf-8")
    spec = importlib.util.spec_from_file_location(name, path)
    module = importlib.util.module_from_spec(spec)
    sys.modules[name] = module
    try:
        spec.loader.exec_module(module)
    finally:
        # The capture module inserts its own directory into sys.path; never leave a temporary directory there.
        while str(directory) in sys.path:
            sys.path.remove(str(directory))
    return module


class TestPki:
    """A throwaway CA and a leaf certificate for api.openalex.org, made with the openssl CLI in a TemporaryDirectory.
    The private-key files are only handed to ssl.SSLContext.load_cert_chain; nothing reads or prints them."""

    def __init__(self) -> None:
        if shutil.which("openssl") is None:
            raise RuntimeError("the openssl CLI is required for the loopback TLS tests")
        self._tmp = tempfile.TemporaryDirectory(prefix="te14-pki-")
        d = Path(self._tmp.name)
        self.ca_cert = d / "ca-cert.pem"
        self.leaf_cert = d / "leaf-cert.pem"
        self._ca_secret = d / "ca-secret.pem"
        self._leaf_secret = d / "leaf-secret.pem"
        (d / "leaf.ext").write_text("basicConstraints=CA:FALSE\nkeyUsage=critical,digitalSignature\n"
                                    "extendedKeyUsage=serverAuth\nsubjectAltName=DNS:api.openalex.org\n"
                                    "subjectKeyIdentifier=hash\nauthorityKeyIdentifier=keyid\n", encoding="ascii")

        def run(*args: str) -> None:
            subprocess.run(["openssl", *args], check=True, stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL, timeout=60)

        run("req", "-x509", "-newkey", "ec", "-pkeyopt", "ec_paramgen_curve:prime256v1", "-nodes", "-days", "2",
            "-subj", "/CN=te14 loopback test CA", "-keyout", str(self._ca_secret), "-out", str(self.ca_cert),
            "-addext", "basicConstraints=critical,CA:TRUE", "-addext", "keyUsage=critical,keyCertSign,cRLSign")
        run("req", "-newkey", "ec", "-pkeyopt", "ec_paramgen_curve:prime256v1", "-nodes", "-subj", "/CN=api.openalex.org",
            "-keyout", str(self._leaf_secret), "-out", str(d / "leaf.csr"))
        run("x509", "-req", "-in", str(d / "leaf.csr"), "-CA", str(self.ca_cert), "-CAkey", str(self._ca_secret),
            "-CAcreateserial", "-days", "2", "-extfile", str(d / "leaf.ext"), "-out", str(self.leaf_cert))
        self.server_context = ssl.SSLContext(ssl.PROTOCOL_TLS_SERVER)
        self.server_context.load_cert_chain(str(self.leaf_cert), str(self._leaf_secret))

    def cleanup(self) -> None:
        self._tmp.cleanup()


class ServerTLS:
    """One accepted connection with TLS driven through memory BIOs."""

    def __init__(self, sock: socket.socket, context: ssl.SSLContext):
        self.sock = sock
        self.sock.settimeout(SERVER_TIMEOUT)
        self.incoming, self.outgoing = ssl.MemoryBIO(), ssl.MemoryBIO()
        self.tls = context.wrap_bio(self.incoming, self.outgoing, server_side=True)
        self.plain = b""

    def flush(self) -> None:
        data = self.outgoing.read()
        if data:
            self.sock.sendall(data)

    def _feed(self) -> bool:
        chunk = self.sock.recv(65536)
        if not chunk:
            self.incoming.write_eof()
            return False
        self.incoming.write(chunk)
        return True

    def handshake(self) -> None:
        while True:
            try:
                self.tls.do_handshake()
                break
            except ssl.SSLWantReadError:
                self.flush()
                if not self._feed():
                    raise ConnectionError("client closed during the handshake")
        self.flush()

    def read_request(self) -> bytes:
        while b"\r\n\r\n" not in self.plain:
            try:
                self.plain += self.tls.read(65536)
                continue
            except ssl.SSLWantReadError:
                pass
            self.flush()
            if not self._feed():
                raise ConnectionError("client closed before the request ended")
        return self.plain

    def send(self, data: bytes) -> None:
        """One TLS record per call (data stays below 16 KiB in these tests), flushed at once."""
        self.tls.write(data)
        self.flush()

    def raw(self, data: bytes) -> None:
        self.sock.sendall(data)

    def close_notify(self) -> None:
        try:
            self.tls.unwrap()
        except (ssl.SSLWantReadError, ssl.SSLError):
            pass
        self.flush()

    def wait_client_close(self, limit: float = SERVER_TIMEOUT) -> bool:
        """Reads the raw socket until the client closes it; True when an end of stream or reset was seen in time."""
        end = time.monotonic() + limit
        try:
            while time.monotonic() < end:
                self.sock.settimeout(max(0.05, end - time.monotonic()))
                if not self.sock.recv(65536):
                    return True
        except ConnectionResetError:
            return True
        except (socket.timeout, OSError):
            return False
        return False

    def reset(self) -> None:
        self.sock.setsockopt(socket.SOL_SOCKET, socket.SO_LINGER, struct.pack("ii", 1, 0))
        self.sock.close()

    def close(self) -> None:
        try:
            self.sock.close()
        except OSError:
            pass


class LoopbackServer:
    """Accepts exactly one connection on 127.0.0.1 and runs `script(conn, state)` on it in a thread."""

    def __init__(self, pki: TestPki, script: Callable[[ServerTLS, dict], None], handshake: bool = True):
        self.pki = pki
        self.script = script
        self.do_handshake = handshake
        self.state: dict = {"errors": [], "request": b"", "client_closed": None}
        self.listener = socket.socket(socket.AF_INET, socket.SOCK_STREAM)
        self.listener.bind((LOOPBACK, 0))
        self.listener.listen(1)
        self.listener.settimeout(SERVER_TIMEOUT)
        self.port = self.listener.getsockname()[1]
        self.thread = threading.Thread(target=self._serve, daemon=True)
        self.thread.start()

    def _serve(self) -> None:
        conn: Optional[ServerTLS] = None
        try:
            raw, _ = self.listener.accept()
            conn = ServerTLS(raw, self.pki.server_context)
            if self.do_handshake:
                conn.handshake()
                self.state["request"] = conn.read_request()
            self.script(conn, self.state)
        except BaseException as exc:  # noqa: BLE001 - recorded for the test, never raised in the thread
            self.state["errors"].append(type(exc).__name__)
        finally:
            if conn is not None:
                conn.close()
            self.listener.close()

    def join(self) -> dict:
        self.thread.join(SERVER_TIMEOUT * 3)
        if self.thread.is_alive():
            raise AssertionError("the loopback server thread did not finish")
        return self.state


def loopback_connection_class(port: int, ca_file: Optional[Path], seen: list):
    """An http.client.HTTPSConnection whose TCP connect goes to 127.0.0.1:<port> instead of resolving api.openalex.org.
    The TLS handshake, certificate chain check and host-name check against api.openalex.org are the real ones; the only
    change to the transport's default context is one added trust anchor (the test CA), unless ca_file is None."""

    class LoopbackHTTPSConnection(http.client.HTTPSConnection):
        def __init__(self, host, port_, *, timeout, context):
            if host != OPENALEX_HOST or port_ != 443:
                raise AssertionError(f"unexpected target {host}:{port_}")
            seen.append({"host": host, "port": port_, "verify_mode": context.verify_mode,
                         "check_hostname": context.check_hostname})
            if ca_file is not None:
                context.load_verify_locations(cafile=str(ca_file))
            super().__init__(host, port_, timeout=timeout, context=context)
            self._create_connection = self._loopback_connect

        def _loopback_connect(self, address, timeout=None, source_address=None, *args, **kwargs):
            if tuple(address) != (OPENALEX_HOST, 443):
                raise AssertionError(f"unexpected connect address {address!r}")
            return socket.create_connection((LOOPBACK, port), timeout)

    return LoopbackHTTPSConnection


def response_head(*, status_line: str = "HTTP/1.1 200 OK " + REASON_MARKER, framing: Optional[dict] = None,
                  connection_close: bool = True, credits: Optional[str] = "10", remaining: str = "990",
                  content_type: str = "application/json; charset=utf-8") -> bytes:
    lines = [status_line, "Content-Type: " + content_type]
    for name, value in (framing or {}).items():
        lines.append(f"{name}: {value}")
    if credits is not None:
        lines.append("X-RateLimit-Credits-Used: " + credits)
    lines.append("X-RateLimit-Remaining: " + remaining)
    lines.append("X-Probe: " + HEADER_MARKER)
    lines.append("Date: Mon, 09 Nov 2026 00:00:00 GMT")
    if connection_close:
        lines.append("Connection: close")
    return ("\r\n".join(lines) + "\r\n\r\n").encode("ascii")
