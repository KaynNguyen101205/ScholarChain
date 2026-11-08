"""4K-POST-DSE-8 step 4: ONE-OFF harness. Runs the REAL capture CLI with --execute --confirm-batch against the REAL tree, with every
network and write path failing hard and counted, to show offline that a second execution is refused by the gates.

Guards (installed before the CLI is loaded):
  - network: socket.socket, socket.create_connection, socket.getaddrinfo, socket.gethostbyname, socket.socketpair, ssl.SSLContext,
    ssl.create_default_context, http.client.HTTPConnection.connect, http.client.HTTPSConnection.connect -> raise, counted;
  - writes: os.mkdir, os.makedirs, os.open with O_CREAT, builtins/io.open in a write mode -> raise, counted;
  - the transport factory: capture_orcid_works_pilot.build_real_transport (what the CLI's execute() reaches) -> raise, counted;
  - cache-gate probe: every os.path.lexists / os.lstat / os.stat / Path.exists call naming datasets/cache is recorded (the cache gate
    only does lexists and symlink checks; the CLI's own copy of cache_gate_problems cannot be patched through runpy).
The four private files are hashed by explicit path before and after. Nothing else under datasets/cache is listed or opened.
Prints exit code, stderr text (reasons only; the CLI prints no iD), counts and hashes.
"""
from __future__ import annotations

import builtins
import contextlib
import hashlib
import http.client
import io
import os
import runpy
import socket
import ssl
import sys
from pathlib import Path

REPO = Path("/home/namkhanh/ScholarChain")
SCRIPT = REPO / "datasets/scripts/capture_orcid_anchor_batch.py"
BATCH = "orcid-works-anchor-2026-11-06-b1"
BATCH_DIR = REPO / "datasets/cache/orcid" / BATCH
PRIVATE = [BATCH_DIR / name for name in ("batch-record.json", "requests.jsonl", "attempt-started.json", "record-01.body")]
sys.path.insert(0, str(REPO / "datasets/scripts"))


def hashes() -> dict:
    return {p.name: hashlib.sha256(p.read_bytes()).hexdigest() for p in PRIVATE}


before = hashes()
counts = {"network": 0, "mkdir": 0, "open_creat": 0, "open_write": 0, "transport_factory": 0}
cache_probes: list[str] = []


def blocked(kind):
    def raiser(*_a, **_k):
        counts[kind] += 1
        raise RuntimeError(f"HARNESS: {kind} attempted")
    return raiser


for owner, name in ((socket, "socket"), (socket, "create_connection"), (socket, "getaddrinfo"), (socket, "gethostbyname"),
                    (socket, "socketpair"), (ssl, "SSLContext"), (ssl, "create_default_context"),
                    (http.client.HTTPConnection, "connect"), (http.client.HTTPSConnection, "connect")):
    setattr(owner, name, blocked("network"))
os.mkdir = blocked("mkdir")
os.makedirs = blocked("mkdir")
_real_os_open = os.open


def guarded_os_open(path, flags, *args, **kwargs):
    if flags & os.O_CREAT:
        counts["open_creat"] += 1
        raise RuntimeError("HARNESS: O_CREAT attempted")
    return _real_os_open(path, flags, *args, **kwargs)


os.open = guarded_os_open
_real_open = builtins.open


def guarded_open(file, mode="r", *args, **kwargs):
    if any(flag in str(mode) for flag in ("w", "a", "x", "+")):
        counts["open_write"] += 1
        raise RuntimeError("HARNESS: write open attempted")
    return _real_open(file, mode, *args, **kwargs)


builtins.open = guarded_open
io.open = guarded_open


def probe(real):
    def inner(path, *args, **kwargs):
        text = os.fsdecode(path) if isinstance(path, (str, bytes, os.PathLike)) else ""
        if "datasets/cache" in text:
            cache_probes.append(f"{real.__name__}:{os.path.relpath(text, REPO)}")
        return real(path, *args, **kwargs)
    inner.__name__ = real.__name__
    return inner


os.path.lexists = probe(os.path.lexists)
os.lstat = probe(os.lstat)
os.stat = probe(os.stat)
_real_path_exists = Path.exists
Path.exists = lambda self, *a, **k: (cache_probes.append(f"Path.exists:{os.path.relpath(self, REPO)}") if "datasets/cache" in str(self) else None) or _real_path_exists(self, *a, **k)

import capture_orcid_works_pilot as pilot  # noqa: E402  (shared module: the CLI's execute() reaches pilot.build_real_transport)

pilot.build_real_transport = blocked("transport_factory")

out, err = io.StringIO(), io.StringIO()
sys.argv = [str(SCRIPT), "--execute", "--confirm-batch", BATCH]
code = None
with contextlib.redirect_stdout(out), contextlib.redirect_stderr(err):
    try:
        runpy.run_path(str(SCRIPT), run_name="__main__")
    except SystemExit as exc:
        code = exc.code

probes_during_run = list(cache_probes)
builtins.open = _real_open
io.open = _real_open
os.open = _real_os_open
after = hashes()
cache_probes = probes_during_run
print(f"exit code: {code}")
print(f"stdout bytes: {len(out.getvalue())}")
print("stderr:")
print(err.getvalue().rstrip("\n"))
first = err.getvalue().split("\n")[0]
print(f"pre-marker form (first stderr line exact): {first == 'REFUSED: the execution is not started. No marker was created, no name was resolved, no socket was opened.'}")
print(f"counts: {counts}")
print(f"datasets/cache probes during the run: {len(cache_probes)} {cache_probes}")
for name in before:
    print(f"private {name}: before {before[name]} after {after[name]} {'UNCHANGED' if before[name] == after[name] else 'CHANGED'}")
reasons = [line[4:] for line in err.getvalue().split("\n") if line.startswith("  - ")]
gate = []
if any(r.startswith("the manifest batch is EXECUTED or CONSUMED") for r in reasons):
    gate.append("manifest gate (manifest_problems: the batch entry is EXECUTED/CONSUMED)")
if any(r.startswith("validator verdict:") for r in reasons):
    gate.append("validator-verdict gate (decision 3(i): NOT_EXECUTABLE, blocker CONSUMED)")
if any("batch directory already exists" in r for r in reasons):
    gate.append("cache gate")
print(f"refused by: {gate}")
ok = (code == 4 and first.startswith("REFUSED: the execution is not started.") and not out.getvalue() and all(v == 0 for v in counts.values())
      and before == after and not any("batch directory already exists" in r for r in reasons) and not cache_probes)
print(f"RESULT: {'PASS' if ok else 'FAIL'}")
sys.exit(0 if ok else 1)
