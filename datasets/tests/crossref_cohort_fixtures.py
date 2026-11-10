"""Shared fakes and workspaces for the Phase 4G Crossref DOI-cohort tests. No socket, no real cache, no network.

A workspace is a temporary repository root holding copies of exactly the tracked files the capture script reads. Every response
is built in memory by a fake transport. Nothing here reads or writes the repository's own datasets/cache.
"""
from __future__ import annotations

import _egress_guard  # noqa: F401  (first statement: the runtime egress guard, _egress_guard/__init__.py)
import copy
import hashlib
import json
import shutil
import tempfile
from datetime import datetime, timedelta, timezone
from pathlib import Path
from unittest import mock

import dataset_test_support as support
import yaml
from dataset_test_support import vm

import capture_crossref_cohort as cap
import crossref_cohort_transport as transport_module

REAL = support.REPO_ROOT
BATCH = cap.BATCH_ID
COHORT = list(cap.COHORT)
# 06 section 3, transcribed independently of the script (the list the A1 test must derive).
EXPECTED_COHORT_TEXT = """10.1007/0-387-23483-7
10.1007/978-0-387-31439-6
10.1007/978-0-387-31439-6_100117
10.1007/978-0-387-31439-6_100189
10.1007/978-0-387-31439-6_100229
10.1007/978-0-387-31439-6_559
10.1007/978-1-4419-5906-5
10.1007/978-1-4419-5906-5_423
10.1007/978-1-4419-5906-5_48
10.1007/978-1-4614-7320-6
10.1007/978-1-4614-8495-0
10.1007/978-1-4899-7687-1_100239
10.1007/978-3-319-20883-1
10.1007/978-3-319-24499-0
10.1007/978-3-642-05085-5
10.1007/978-3-642-31674-6_1
10.1007/978-3-642-31674-6_12
10.1007/978-3-642-31674-6_19
10.1007/978-3-642-31674-6_20
10.1007/978-981-19-9601-6
10.1109/igarss.2002.1026518
10.1109/igarss.2007.4422913
10.1109/igarss.2017.8127922
10.1145/1065579.1065685
10.1145/154630.154641
10.3217/4pk9w-pc814
10.3233/ssw200006-mono
10.3390/s18020464
10.4108/icst.valuetools.2014.258172
10.5281/zenodo.17393835
10.5281/zenodo.17893153
10.5281/zenodo.18005929
10.5281/zenodo.18610844
"""
EXPECTED_COHORT_SHA256 = "98fda0e0f12e77678493131d1eb8e46d794d8a93684f643da7af26308270e673"
COPIED = (
    "datasets/dataset-manifest.yaml",
    "datasets/samples/dblp-raw/dblp-raw-subset-v1.part-01.xml",
    "datasets/samples/dblp-real/dblp-real-sample.xml",
    cap.POLICY_PATH,
    cap.ORDER_PATH,
    cap.HUMAN_ORDER["path"],
    cap.AUTHORITY["path"],
    ".gitignore",
    "datasets/scripts/capture_crossref_cohort.py",
    "datasets/scripts/crossref_cohort_transport.py",
)
NETWORK_TARGETS = (
    "socket.socket.connect",
    "socket.socket.connect_ex",
    "socket.create_connection",
    "socket.getaddrinfo",
    "socket.gethostbyname",
    "ssl.SSLContext.wrap_socket",
    "http.client.HTTPConnection.connect",
    "http.client.HTTPSConnection.connect",
    "http.client.HTTPConnection.request",
)


def start_network_guard() -> list:
    """Fail-hard mocks: any real connection or name resolution raises AssertionError."""

    def boom(*args, **kwargs):
        raise AssertionError("a real network operation was attempted in a test")

    patchers = [mock.patch(target, side_effect=boom) for target in NETWORK_TARGETS]
    for patcher in patchers:
        patcher.start()
    return patchers


def stop_network_guard(patchers: list) -> None:
    for patcher in reversed(patchers):
        patcher.stop()
    patchers.clear()


def issued_manifest() -> dict:
    """The tracked manifest returned in memory to its A1 state: the crossref-doi-cohort batch ISSUED (no execution, no batch
    record) and no Crossref DOI-cohort sample registered. Since A4 the tracked batch is EXECUTED and consumed, so a fake-transport
    execution in a workspace needs this pre-execution state. It is a test fixture only and is never written to the repository."""
    doc = support.real_manifest()
    for batch in doc[vm.API_BATCH_KEY]:
        if batch.get("batch_kind") == vm.CR_BATCH_KIND:
            batch["batch_state"] = "ISSUED"
            batch.pop("execution", None)
            batch.pop("batch_record", None)
    doc["real_samples"] = [item for item in doc["real_samples"] if item.get("sample_kind") != vm.CR_SAMPLE_KIND]
    return doc


def dump_manifest(doc: dict) -> str:
    return yaml.safe_dump(doc, sort_keys=False, allow_unicode=True, width=100000)


class Workspace:
    """A temporary repository root with copies of the files the capture script reads. Removed by close().

    The manifest copy is the ISSUED state (issued_manifest), so that a fake execution can run; every other file is copied as is.
    """

    def __init__(self):
        self.root = Path(tempfile.mkdtemp(prefix="crossref-cohort-test-"))
        for rel in COPIED:
            target = self.root / rel
            target.parent.mkdir(parents=True, exist_ok=True)
            shutil.copyfile(REAL / rel, target)
        (self.root / "datasets/dataset-manifest.yaml").write_text(dump_manifest(issued_manifest()), encoding="utf-8")
        self.script = self.root / "datasets/scripts/capture_crossref_cohort.py"
        self.batch_dir = self.root / cap.BATCH_DIR_REL
        self.marker = self.batch_dir / cap.MARKER_NAME
        self.tracked_dir = self.root / cap.TRACKED_DIR_REL

    def close(self) -> None:
        shutil.rmtree(self.root, ignore_errors=True)

    def edit_manifest(self, mutate) -> None:
        path = self.root / "datasets/dataset-manifest.yaml"
        doc = vm.load_yaml_strict(path.read_text(encoding="utf-8"))
        mutate(doc)
        path.write_text(dump_manifest(doc), encoding="utf-8")

    def files_outside_cache(self) -> dict:
        return {
            p.relative_to(self.root).as_posix(): p.read_bytes()
            for p in sorted(self.root.rglob("*"))
            if p.is_file() and not p.relative_to(self.root).as_posix().startswith("datasets/cache/")
        }

    def tracked_files(self) -> dict:
        if not self.tracked_dir.is_dir():
            return {}
        return {p.relative_to(self.root).as_posix(): p.read_bytes() for p in sorted(self.tracked_dir.iterdir())}


class FakeClock:
    def __init__(self, start: float = 1000.0):
        self.t = start
        self.sleeps: list[float] = []

    def __call__(self) -> float:
        return self.t

    def sleep(self, seconds: float) -> None:
        self.sleeps.append(seconds)
        self.t += seconds


def fake_now(clock: FakeClock):
    base = datetime(2026, 11, 5, 12, 0, 0, tzinfo=timezone.utc)
    return lambda: base + timedelta(seconds=clock.t - 1000.0)


class FakeResponse:
    """A response whose read(n) records every requested n. Options model the byte-allowance and error cases."""

    def __init__(self, status=200, body=b"", headers=None, content_length=True, over_deliver=False, fail_after=None, fail_with=None, chunk=None):
        self.status = status
        self._buf = body
        self.headers = {k.lower(): v for k, v in (headers or {}).items()}
        if content_length is True and "content-length" not in self.headers:
            self.headers["content-length"] = str(len(body))
        elif isinstance(content_length, int) and not isinstance(content_length, bool):
            self.headers["content-length"] = str(content_length)
        self.over = over_deliver
        self.fail_after = fail_after
        self.fail_with = fail_with
        self.chunk = chunk
        self.reads: list[int] = []
        self.returned: list[int] = []
        self.delivered = 0
        self.closed = False

    def read(self, size):
        self.reads.append(size)
        if self.fail_after is not None and self.delivered + size > self.fail_after:
            partial = self._buf[: self.fail_after - self.delivered]
            self._buf = self._buf[len(partial):]
            self.delivered += len(partial)
            exc = self.fail_with if self.fail_with is not None else OSError("connection reset")
            if hasattr(exc, "partial") or isinstance(exc, OSError):
                try:
                    exc.partial = partial
                except AttributeError:
                    pass
            raise exc
        if self.over:
            data, self._buf = self._buf[: size + 7], self._buf[size + 7:]
        else:
            take = size if self.chunk is None else min(size, self.chunk)
            data, self._buf = self._buf[:take], self._buf[take:]
        self.delivered += len(data)
        self.returned.append(len(data))
        return data

    def close(self):
        self.closed = True


class FakeTransport:
    """Answers each request from `answers` by DOI: a FakeResponse, a factory returning one, or an exception to raise."""

    def __init__(self, answers=None, default=None, clock=None, on_request=None):
        self.answers = dict(answers or {})
        self.default = default
        self.clock = clock
        self.on_request = on_request
        self.calls: list[dict] = []
        self.responses: list = []

    def request(self, method, url, headers, connect_timeout, read_timeout):
        doi = url.split("filter=doi:", 1)[1].split("&", 1)[0]
        self.calls.append({
            "method": method, "url": url, "headers": dict(headers), "connect": connect_timeout, "read": read_timeout,
            "doi": doi, "at": self.clock() if self.clock else None,
        })
        if self.on_request:
            self.on_request(self, doi)
        answer = self.answers.get(doi, self.default)
        if callable(answer) and not isinstance(answer, FakeResponse):
            answer = answer(doi)
        if isinstance(answer, BaseException):
            raise answer
        if answer is None:
            answer = ok_response(doi)
        self.responses.append(answer)
        return answer


def item(doi, **extra):
    record = {
        "indexed": {"date-parts": [[2026, 10, 28]], "date-time": "2026-10-28T16:55:21Z", "timestamp": 1793206521000},
        "publisher": "Example Publisher",
        "DOI": doi,
        "type": "book-chapter",
        "created": {"date-parts": [[2022, 8, 23]], "date-time": "2022-08-23T23:19:29Z", "timestamp": 1661296769000},
        "title": ["A test work title"],
        "prefix": doi.split("/", 1)[0],
        "author": [
            {"given": "Ana", "family": "Lima", "sequence": "first", "affiliation": [{"name": "A University"}]},
            {"given": "Bo", "family": "Chen", "sequence": "additional", "affiliation": []},
        ],
        "member": "297",
        "container-title": ["A test container"],
        "issued": {"date-parts": [[2022]]},
    }
    record.update(extra)
    return record


def envelope(items, pad_to=None, **overrides):
    doc = {
        "status": "ok",
        "message-type": "work-list",
        "message-version": "1.0.0",
        "message": {"facets": {}, "total-results": len(items), "items": items, "items-per-page": 1, "query": {"start-index": 0, "search-terms": None}},
    }
    doc.update(overrides)
    body = json.dumps(doc).encode("utf-8")
    if pad_to is not None:
        if len(body) > pad_to:
            raise ValueError("the envelope is already larger than the padding target")
        body = body[:-1] + b" " * (pad_to - len(body)) + b"}"
    return body


def ok_response(doi, **kwargs):
    return FakeResponse(200, envelope([item(doi)]), **kwargs)


def run_execute(ws: Workspace, transport: FakeTransport, clock: FakeClock = None, argv=None):
    clock = clock or transport.clock or FakeClock()
    transport.clock = transport.clock or clock
    out, err = _Capture(), _Capture()
    with mock.patch("sys.stdout", out), mock.patch("sys.stderr", err):
        code = cap.main(
            argv or ["--execute", "--confirm-batch", BATCH],
            repo_root=ws.root,
            transport_factory=lambda: transport,
            clock=clock,
            sleeper=clock.sleep,
            now=fake_now(clock),
            script_path=ws.script,
        )
    return code, out.text, err.text


def run_main(ws: Workspace, argv, transport_factory=None):
    clock = FakeClock()
    out, err = _Capture(), _Capture()
    with mock.patch("sys.stdout", out), mock.patch("sys.stderr", err):
        code = cap.main(argv, repo_root=ws.root, transport_factory=transport_factory, clock=clock, sleeper=clock.sleep, now=fake_now(clock), script_path=ws.script)
    return code, out.text, err.text


def run_finalize(ws: Workspace):
    return run_main(ws, ["--finalize", "--confirm-batch", BATCH])


class _Capture:
    def __init__(self):
        self.parts: list[str] = []

    def write(self, text):
        self.parts.append(text)
        return len(text)

    def flush(self):
        pass

    @property
    def text(self) -> str:
        return "".join(self.parts)


def requests_lines(ws: Workspace) -> list[dict]:
    return [json.loads(line) for line in (ws.batch_dir / cap.REQUESTS_NAME).read_text(encoding="ascii").splitlines() if line]


def provenance_lines(ws: Workspace) -> list[dict]:
    return [json.loads(line) for line in (ws.root / cap.PROVENANCE_REL).read_text(encoding="utf-8").splitlines()]


def meta(ws: Workspace) -> dict:
    return json.loads((ws.root / cap.META_REL).read_text(encoding="utf-8"))


def batch_record(ws: Workspace) -> dict:
    return json.loads((ws.batch_dir / cap.BATCH_RECORD_NAME).read_text(encoding="utf-8"))


def gates_for(ws: Workspace) -> dict:
    return cap.evaluate_offline_gates(ws.root, ws.script)


def final_for(ws: Workspace) -> dict:
    gates = gates_for(ws)
    return cap.compute_final(ws.root, gates, gates["hashes"]["script"])


def sha(data: bytes) -> str:
    return hashlib.sha256(data).hexdigest()


# ---------------------------------------------------------------------------------------------
# Registration of a finalized workspace in an in-memory manifest (the A4 step, for validator tests only)
# ---------------------------------------------------------------------------------------------


def registered_document(ws: Workspace) -> tuple[dict, dict]:
    """A copy of the tracked manifest with the batch EXECUTED and the finalized parts registered, plus the sample map."""
    final = final_for(ws)
    values = cap.registration(final)
    doc = issued_manifest()
    batch = next(b for b in doc[vm.API_BATCH_KEY] if b.get("id") == BATCH)
    batch["batch_state"] = "EXECUTED"
    batch["execution"] = copy.deepcopy(values["execution"])
    if values["batch_record"]:
        batch["batch_record"] = dict(values["batch_record"])
    review = copy.deepcopy(next(s for s in doc["real_samples"] if s["sample_id"] == "api-pilot-crossref-minimized-2026-11-02-b1")["redistribution_review"])
    for entry in values["real_samples"]:
        entry = copy.deepcopy(entry)
        entry["description"] = "Test registration of a finalized fake-transport batch."
        entry["redistribution_review"] = copy.deepcopy(review)
        doc["real_samples"].append(entry)
    samples = {path: data for path, data in support.samples().items() if not path.startswith(vm.CR_SAMPLES_PREFIX)}
    samples.update(ws.tracked_files())
    return doc, samples


def resync(doc: dict, samples: dict) -> None:
    """After a test edits a tracked file: recompute every recorded hash and size, so only the rule under test can fire."""
    entries = [s for s in doc["real_samples"] if s.get("sample_kind") == vm.CR_SAMPLE_KIND]
    if not entries:
        return
    meta_path, provenance_path = entries[0]["sidecar_path"], entries[0]["provenance_path"]
    if meta_path in samples:
        meta_doc = json.loads(samples[meta_path].decode("utf-8"))
        if provenance_path in samples:
            data = samples[provenance_path]
            meta_doc["provenance_file"].update(sha256=sha(data), bytes=len(data), lines=len(data.splitlines()))
        for part in meta_doc.get("parts", []):
            if part["path"] in samples:
                data = samples[part["path"]]
                part.update(sha256=sha(data), bytes=len(data), records=len(data.splitlines()))
        samples[meta_path] = json.dumps(meta_doc, sort_keys=True, separators=(",", ":")).encode("ascii") + b"\n"
    for entry in entries:
        provenance = entry["provenance"]
        data = samples.get(entry["path"])
        if data is not None:
            provenance.update(part_sha256=sha(data), part_bytes=len(data), part_records=len(data.splitlines()))
        if meta_path in samples:
            provenance["sidecar_sha256"] = sha(samples[meta_path])
        if provenance_path in samples:
            provenance["provenance_sha256"] = sha(samples[provenance_path])
