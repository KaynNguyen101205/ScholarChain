"""Shared fakes and workspaces for the Phase 4I ORCID works-pilot tests. No socket, no real cache, no network.

No ORCID-shaped literal appears in this file: synthetic iDs are built at run time from the 0000-0000-0000-00xx block with a
computed mod 11-2 check character. The two cohort iDs are recomputed in memory from the tracked samples and are never printed
(assertions on them use assertTrue/assertFalse so a failure message cannot echo them).

Body shapes follow the official ORCID v3.0 JSON read sample record-full-3.0.json and the XSDs (phase-4i/06 Q5): works container
keys last-modified-date, group, path; group keys last-modified-date, external-ids, work-summary; work-summary keys put-code,
created-date, last-modified-date, source, title, external-ids, type, visibility, path, display-index; source with the unused choice
branch null. Every value here is synthetic.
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

import capture_orcid_works_pilot as cap
import select_orcid_works_cohort as selector

REAL = support.REPO_ROOT
BATCH = cap.BATCH_ID
# The tracked order is ISSUED and cites the human's decision record (D-5c retention source).
DECISION_RECORD = "docs/agent-runs/phase-04/phase-4i/11-human-decision-record.md"

COPIED = (
    "datasets/dataset-manifest.yaml",
    ".gitignore",
    cap.POLICY_PATH,
    cap.ORDER_PATH,
    cap.HUMAN_ORDER["path"],
    cap.AUTHORITY["path"],
    cap.ER_POLICY["path"],
    DECISION_RECORD,
    "datasets/scripts/capture_orcid_works_pilot.py",
    "datasets/scripts/orcid_works_transport.py",
    "datasets/scripts/orcid_works_body.py",
    "datasets/scripts/select_orcid_works_cohort.py",
) + tuple(pin.path for pin in selector.INPUTS)

NETWORK_TARGETS = (
    "socket.socket",
    "socket.create_connection",
    "socket.getaddrinfo",
    "socket.gethostbyname",
    "ssl.SSLContext.wrap_socket",
    "http.client.HTTPConnection.connect",
    "http.client.HTTPSConnection.connect",
    "http.client.HTTPConnection.request",
)


def start_network_guard() -> list:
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


def synthetic_id(digit: int) -> str:
    """A checksum-valid iD in the 0000-0000-0000-00xx block, built at run time."""
    base = "00000000000000" + str(digit)
    check = selector.check_character(base)
    digits = base + check
    return "-".join(digits[i:i + 4] for i in range(0, 16, 4))


_SELECTION = None


def cohort() -> selector.Selection:
    """The real cohort, recomputed once from the tracked samples. Members stay in memory only."""
    global _SELECTION
    if _SELECTION is None:
        _SELECTION = selector.select(REAL)
    return _SELECTION


# ---------------------------------------------------------------------------------------------
# Documented-shape works bodies (synthetic values)
# ---------------------------------------------------------------------------------------------


def external_id(value: str, relationship="self", id_type="doi", normalized: bool = True) -> dict:
    item = {"external-id-type": id_type, "external-id-value": value}
    item["external-id-normalized"] = {"value": value.lower(), "transient": True} if normalized else None
    item["external-id-normalized-error"] = None
    item["external-id-url"] = {"value": "https://doi.org/" + value} if id_type == "doi" else None
    if relationship is not None:
        item["external-id-relationship"] = relationship
    return item


def client_source(record_holder: str) -> dict:
    """The official JSON sample's source shape: a client source, source-orcid null, the holder as assertion origin."""
    return {
        "source-orcid": None,
        "source-client-id": {"uri": "https://orcid.org/client/APP-SYNTHETIC0000000", "path": "APP-SYNTHETIC0000000", "host": "orcid.org"},
        "source-name": {"value": "Synthetic client"},
        "assertion-origin-orcid": {"uri": "https://orcid.org/" + record_holder, "path": record_holder, "host": "orcid.org"},
        "assertion-origin-client-id": None,
        "assertion-origin-name": {"value": "Synthetic holder"},
    }


def holder_source(record_holder: str) -> dict:
    """The official XML sample's source shape: the record holder is the source; no assertion-origin members."""
    return {
        "source-orcid": {"uri": "https://orcid.org/" + record_holder, "path": record_holder, "host": "orcid.org"},
        "source-client-id": None,
        "source-name": {"value": "Synthetic holder"},
        "assertion-origin-orcid": None,
        "assertion-origin-client-id": None,
        "assertion-origin-name": None,
    }


def work_summary(record_holder: str, ids: list, put_code: int = 1, source: dict = None, visibility: str = "public") -> dict:
    return {
        "put-code": put_code,
        "created-date": {"value": 1559917017189},
        "last-modified-date": {"value": 1559917017189},
        "source": source if source is not None else client_source(record_holder),
        "title": {"title": {"value": "Synthetic work"}, "subtitle": None, "translated-title": None},
        "external-ids": {"external-id": ids},
        "url": None,
        "type": "journal-article",
        "publication-date": {"year": {"value": "2020"}, "month": None, "day": None},
        "journal-title": None,
        "visibility": visibility,
        "path": f"/{record_holder}/work/{put_code}",
        "display-index": "1",
    }


def group(summaries: list, group_ids: list = None) -> dict:
    return {"last-modified-date": {"value": 1559917017189}, "external-ids": {"external-id": group_ids or []}, "work-summary": summaries}


def works(record_holder: str, groups: list = None, **extra) -> dict:
    document = {"last-modified-date": {"value": 1559917017189}, "group": groups or [], "path": f"/{record_holder}/works"}
    document.update(extra)
    return document


def encode(document) -> bytes:
    return json.dumps(document).encode("utf-8")


# ---------------------------------------------------------------------------------------------
# Fake transport and clock
# ---------------------------------------------------------------------------------------------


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
    def __init__(self, status=200, body=b"", content_type="application/vnd.orcid+json;charset=UTF-8", headers=None,
                 content_length=True, read_error=None, chunk=None):
        self.status = status
        self._buf = body
        self.headers = {} if content_type is None else {"content-type": content_type}
        self.headers.update({k.lower(): v for k, v in (headers or {}).items()})
        if content_length is True:
            self.headers.setdefault("content-length", str(len(body)))
        elif isinstance(content_length, (int, str)) and not isinstance(content_length, bool):
            self.headers["content-length"] = str(content_length)
        self.read_error = read_error
        self.chunk = chunk
        self.reads: list[int] = []
        self.closed = False

    def set_read_timeout(self, seconds):
        self.last_timeout = seconds

    def read(self, size):
        self.reads.append(size)
        if self.read_error is not None:
            raise self.read_error
        take = size if self.chunk is None else min(size, self.chunk)
        data, self._buf = self._buf[:take], self._buf[take:]
        return data

    def close(self):
        self.closed = True


class FakeTransport:
    """Answers request k (0-based) from answers[k]: a FakeResponse, a callable taking the requested iD, or an exception.

    `before_connect` (an exception) is raised BEFORE progress["connect_started"] is set, modelling a pre-connect event."""

    def __init__(self, answers=None, before_connect=None, clock=None):
        self.answers = list(answers or [])
        self.before_connect = before_connect
        self.clock = clock
        self.calls: list[dict] = []

    def request(self, method, url, headers, connect_timeout, read_timeout, progress=None, deadline_seconds=None):
        index = len(self.calls)
        requested = url.rsplit("/", 2)[-2]
        self.calls.append({"method": method, "headers": dict(headers), "connect": connect_timeout, "read": read_timeout,
                           "deadline": deadline_seconds, "requested": requested, "url": url, "at": self.clock() if self.clock else None})
        if self.before_connect is not None:
            raise self.before_connect
        if progress is not None:
            progress["connect_started"] = True
        answer = self.answers[index] if index < len(self.answers) else None
        if answer is None:
            answer = ok_response
        if callable(answer) and not isinstance(answer, FakeResponse):
            answer = answer(requested)
        if isinstance(answer, BaseException):
            raise answer
        return answer


def ok_response(requested: str, document_factory=None) -> FakeResponse:
    document = document_factory(requested) if document_factory else works(requested, [group([work_summary(requested, [external_id("10.5555/synthetic.1")])])])
    return FakeResponse(200, encode(document))


# ---------------------------------------------------------------------------------------------
# Workspaces
# ---------------------------------------------------------------------------------------------


def dump_yaml(doc) -> str:
    return yaml.safe_dump(doc, sort_keys=False, allow_unicode=True, width=100000)


def _sha(data: bytes) -> str:
    return hashlib.sha256(data).hexdigest()


class Workspace:
    """A temporary repository root holding copies of exactly the tracked files the scripts read. Removed by close()."""

    def __init__(self, issued: bool = True, tracked: bool = False):
        """The tracked manifest entry is EXECUTED and CONSUMED (4I post-run). tracked=True keeps that state as copied.

        Otherwise the entry is returned to its pre-run ISSUED state in this workspace only, so a fake execution can run (the
        Crossref cohort fixtures do the same), and issued=False reverts it further to PREPARED. The real cache is never read.
        """
        assert issued or not tracked, "tracked=True keeps the copied state, so issued=False cannot apply"
        self.root = Path(tempfile.mkdtemp(prefix="orcid-works-test-"))
        for rel in COPIED:
            target = self.root / rel
            target.parent.mkdir(parents=True, exist_ok=True)
            shutil.copyfile(REAL / rel, target)
        self.script = self.root / "datasets/scripts/capture_orcid_works_pilot.py"
        self.batch_dir = self.root / cap.BATCH_DIR_REL
        if tracked:
            return
        self.reissue()
        if not issued:
            self.unissue()

    def close(self) -> None:
        shutil.rmtree(self.root, ignore_errors=True)

    def read_yaml(self, rel: str):
        return vm.load_yaml_strict((self.root / rel).read_text(encoding="utf-8"))

    def write_yaml(self, rel: str, doc) -> None:
        (self.root / rel).write_text(dump_yaml(doc), encoding="utf-8")

    def edit_order(self, mutate) -> None:
        doc = self.read_yaml(cap.ORDER_PATH)
        mutate(doc)
        self.write_yaml(cap.ORDER_PATH, doc)
        self.pin_order()

    def pin_order(self) -> None:
        order_sha = _sha((self.root / cap.ORDER_PATH).read_bytes())
        self.edit_manifest(lambda doc: self.batch_entry(doc)["order"].__setitem__("sha256", order_sha))

    def edit_manifest(self, mutate) -> None:
        doc = self.read_yaml("datasets/dataset-manifest.yaml")
        mutate(doc)
        self.write_yaml("datasets/dataset-manifest.yaml", doc)

    @staticmethod
    def batch_entry(doc) -> dict:
        return next(item for item in doc[vm.API_BATCH_KEY] if item.get("id") == BATCH)

    def reissue(self) -> None:
        """The pre-run ISSUED state of the manifest entry, in this workspace only: no execution, batch record, deletion or G2 status."""

        def entry_issued(doc):
            entry = self.batch_entry(doc)
            entry["batch_state"] = "ISSUED"
            entry["note"] = vm.OW_NOTES["ISSUED"]
            for key in ("execution", "batch_record", "deletion", "g2_status"):
                entry.pop(key, None)

        self.edit_manifest(entry_issued)

    def unissue(self) -> None:
        """The pre-issuance PREPARED state, in this workspace only: order PREPARED with null retention, manifest entry PREPARED."""

        def set_prepared(doc):
            doc["order_status"] = "PREPARED"
            doc.pop("issuance", None)
            for key in ("period", "deletion_trigger", "decided_by", "decision_record"):
                doc["retention"][key] = None

        def entry_prepared(doc):
            entry = self.batch_entry(doc)
            entry["batch_state"] = "PREPARED"
            entry["note"] = vm.OW_NOTES["PREPARED"]

        self.edit_manifest(entry_prepared)
        self.edit_order(set_prepared)

    def non_body_files(self) -> dict:
        if not self.batch_dir.is_dir():
            return {}
        return {p.name: p.read_bytes() for p in self.batch_dir.iterdir() if not p.name.endswith(".body")}

    def all_names(self) -> list[str]:
        return [p.relative_to(self.root).as_posix() for p in self.root.rglob("*")]


def run_capture(ws: Workspace, transport: FakeTransport, clock: FakeClock = None, argv=None):
    import contextlib
    import io

    clock = clock or transport.clock or FakeClock()
    out, err = io.StringIO(), io.StringIO()
    with contextlib.redirect_stdout(out), contextlib.redirect_stderr(err):
        code = cap.main(argv or ["--execute", "--confirm-batch", BATCH], repo_root=ws.root, transport_factory=lambda: transport,
                        clock=clock, sleeper=clock.sleep, now=fake_now(clock), script_path=ws.script)
    return code, out.getvalue(), err.getvalue()


def batch_record(ws: Workspace) -> dict:
    return json.loads((ws.batch_dir / cap.BATCH_RECORD_NAME).read_text(encoding="utf-8"))


def requests_events(ws: Workspace) -> list[dict]:
    return [json.loads(line) for line in (ws.batch_dir / cap.REQUESTS_NAME).read_text(encoding="utf-8").splitlines()]


def deep(obj):
    return copy.deepcopy(obj)
