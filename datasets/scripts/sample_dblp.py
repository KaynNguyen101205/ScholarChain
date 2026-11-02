#!/usr/bin/env python3
"""Bounded offline prefix sampler for the held DBLP dump (policy dblp-prefix-sample-v1).

WHAT THIS IS. A deterministic sampler that streams a bounded source-order PREFIX of the already held
compressed DBLP dump, selects at most 50 records per stratum, and writes a private derived sample bundle
plus a measurement record. The selection is from a bounded prefix. It is NOT a representative
statistical estimate of the full corpus, and no corpus-wide count or DOI coverage may be inferred.

WHAT THIS IS NOT. It is not an acquisition tool. It never opens a network connection, it does not reuse or
reopen the consumed acquisition authorization, and it does not make any acquisition route READY. Running
it with no flag prints the policy and does nothing else.

Modes (exactly one per invocation):
    (no flag)           print the policy and plan; read nothing, write nothing.
    --execute-sampling  scan the held dump prefix once and write the derived bundle and measurement.
    --export-subset     read ONLY the derived bundle (never the dump) and write the small tracked real
                        subset under datasets/samples/dblp-real/.

Limits are DELIVERED-BYTE and LIMIT ENFORCEMENT inside this process (reads are clamped before they are
issued, outputs are size-checked before they are written). They are not physical disk-I/O limits. The
operating system and the gzip library may buffer internally within the clamped reads.

Parser choice: the standard library expat binding (xml.parsers.expat), fed in chunks. Reasons: it is
already installed, non-validating, streaming, gives exact control over the bytes delivered to the parser,
lets the external DTD subset be supplied from one held local file through ExternalEntityRefHandler (so no
resolver can reach anything else), expands the DTD's character entities, and lets this code stop between
feeds without a final parse (a deliberate bounded stop leaves no parse error). It is NOT a validating
parser: the DTD is used to resolve entities only. No regular expressions are used to parse XML.

Rules recorded in the policy (and echoed in every output):
  * DOI-URL rule: a record has a DOI URL when at least one direct <ee> child has text that starts with the
    exact, case-sensitive string "https://doi.org/" followed by at least one more character. No trimming,
    no lowercasing, no DOI lookup, no DOI extraction.
  * Title rule: the title is the concatenation of ALL character data inside <title> in document order.
    Inline markup (<i>, <sub>, <sup>, <tt>) is stripped and no whitespace is added, so H<sub>2</sub>O
    becomes "H2O". Markup is not preserved.
  * Byline rule: every <author> element, in order, with its exact text and its orcid attribute when present.
    A byline is never truncated. A record whose byline cannot be kept whole is skipped with a counted reason.
  * Rank: sha256 over a length-prefixed framing, see rank_digest().
  * Per-record bounds: 64 KiB of raw record content (UTF-8 bytes of element names, attribute names and
    values, and character data), 200 authors, 2000 elements, depth 16.
"""
from __future__ import annotations

import argparse
import bisect
import copy
import gzip
import hashlib
import json
import os
import platform
import struct
import sys
import time
import zlib
from pathlib import Path
from typing import Any, Callable, Optional
from xml.etree import ElementTree
from xml.parsers import expat

try:  # not available on every platform; execution refuses without it
    import resource
except ImportError:  # pragma: no cover
    resource = None  # type: ignore[assignment]

sys.dont_write_bytecode = True

REPO_ROOT = Path(__file__).resolve().parents[2]
MIB = 1024 * 1024
KIB = 1024

POLICY_VERSION = "dblp-prefix-sample-v1"
RELEASE = "2026-10-03"
KINDS = ("article", "inproceedings")
STATE_PRESENT = "doi_url_present"
STATE_ABSENT = "doi_url_absent"
STRATA = tuple(f"{kind}/{state}" for kind in KINDS for state in (STATE_PRESENT, STATE_ABSENT))

POLICY_RELATIVE_PATH = "datasets/sampling-policy/dblp-prefix-sample-v1.json"
DEFAULT_INPUT = "datasets/cache/dblp/2026-10-03/dblp-2026-10-03.xml.gz"
DEFAULT_DTD = "datasets/cache/dblp/2026-10-03/dblp-2023-06-28.dtd"
DEFAULT_OUTPUT_DIR = "datasets/cache/derived/dblp/2026-10-03"
ACQUISITION_CACHE_DIR = "datasets/cache/dblp"  # refused as an output location, whole directory
DEFAULT_SUBSET_DIR = "datasets/samples/dblp-real"

POLICY: dict[str, Any] = {
    "policy_version": POLICY_VERSION,
    "release": RELEASE,
    "kind": "bounded source-order prefix sample, NOT a representative estimate of the full corpus",
    "source": {
        "manifest_artifact_id": "dblp-gzip",
        "local_path": DEFAULT_INPUT,
        "sha256_recorded_in_manifest": "20e45961bec5610dc07b8e932ccd27a2387534cfa12c92a24289fe873aebe969",
        "byte_size_recorded_in_manifest": 1107081001,
        "sha256_reverified_by_sampling": False,
    },
    "dtd": {
        "manifest_artifact_id": "dblp-dtd-2023-06-28",
        "local_path": DEFAULT_DTD,
        "sha256_recorded_in_manifest": "03ec35cb34a4227572a0e89da407b06b6e44a6cc23e19cabc3b49b702a5f897d",
        "byte_size_recorded_in_manifest": 13134,
        "max_read_bytes": MIB,
        "accepted_doctype_system_ids": ["dblp.dtd", "dblp-2023-06-28.dtd"],
        "validation": "none: expat is non-validating and the DTD only supplies character entities",
    },
    "xml": {
        "root_element": "dblp",
        "internal_subset_allowed": False,
        "external_resources": "only the held DTD file; everything else is rejected; no network",
    },
    "bounds": {
        "max_completed_records": 20000,
        "max_compressed_bytes": 16 * MIB,
        "max_decompressed_bytes": 64 * MIB,
        "wall_clock_seconds": 120,
        "address_space_bytes": 512 * MIB,
        "max_selected_records": 200,
        "max_bundle_bytes": 2560 * KIB,
        "tracked_subset_max_records": 20,
        "tracked_subset_max_bytes": 64 * KIB,
        "tracked_subset_sidecar_max_bytes": 16 * KIB,
        "read_chunk_bytes": 64 * KIB,
    },
    "record_bounds": {
        "max_record_bytes": 64 * KIB,
        "max_authors": 200,
        "max_record_elements": 2000,
        "max_xml_depth": 16,
    },
    "selection": {
        "eligible_kinds": list(KINDS),
        "strata": list(STRATA),
        "per_stratum_quota": 50,
        "doi_url_prefix": "https://doi.org/",
        "doi_url_rule": "a direct <ee> child whose text starts with the case-sensitive prefix and has at least one more character; no trimming, no lookup",
        "rank_framing": "sha256(be32(len(u8(policy_version))) + u8(policy_version) + be32(len(u8(release))) + u8(release) + be32(len(u8(key))) + u8(key)); ascending by digest bytes",
        "tie_break": "ascending UTF-8 bytes of the DBLP key",
        "redistribution": "none: an underfilled stratum stays underfilled and is reported",
        "title_rule": "all character data inside <title> concatenated in document order; inline markup stripped, nothing added",
        "byline_rule": "all <author> elements in order with exact text and orcid attribute; never truncated",
        "skip_reasons": [
            "RECORD_BYTES_LIMIT", "TOO_MANY_ELEMENTS", "DEPTH_LIMIT", "NO_KEY", "TOO_MANY_AUTHORS",
            "NO_AUTHORS", "EMPTY_AUTHOR_NAME", "DUPLICATE_KEY",
        ],
    },
    "export": {"per_stratum": 5, "order": "round-robin by rank position across strata, a record is added only if it fits the count and byte caps"},
}

SUCCESS_STOPS = ("RECORD_LIMIT", "COMPRESSED_BYTES_LIMIT", "DECOMPRESSED_BYTES_LIMIT", "EOF")
FAILURE_STOPS = (
    "PARSE_ERROR", "DECODE_ERROR", "WALL_CLOCK_ABORT", "MEMORY_ABORT", "EXTERNAL_RESOURCE_REJECTED", "OUTPUT_LIMIT",
)
EXIT_OK, EXIT_FAILED, EXIT_USAGE, EXIT_REFUSED = 0, 1, 2, 3

BUNDLE_NAME = "dblp-prefix-sample-v1.sample.jsonl"
MEASUREMENT_NAME = "dblp-prefix-sample-v1.measurement.json"
FAILURE_NAME = "dblp-prefix-sample-v1.failure.json"
SUBSET_XML_NAME = "dblp-real-sample.xml"
SUBSET_META_NAME = "dblp-real-sample.meta.json"
FIELDS = ("author", "title", "year", "journal", "booktitle", "ee")


def canonical_json(value: Any, indent: Optional[int] = 2) -> str:
    return json.dumps(value, sort_keys=True, indent=indent, ensure_ascii=False) + "\n"


def sha256_hex(data: bytes) -> str:
    return hashlib.sha256(data).hexdigest()


def rank_digest(policy_version: str, release: str, key: str) -> bytes:
    """Unambiguous framing: each part is a big-endian 32-bit byte length followed by its UTF-8 bytes."""
    hasher = hashlib.sha256()
    for part in (policy_version, release, key):
        raw = part.encode("utf-8")
        hasher.update(struct.pack(">I", len(raw)))
        hasher.update(raw)
    return hasher.digest()


# ----------------------------------------------------------------------------------------------------------
# Bounded reads
# ----------------------------------------------------------------------------------------------------------


class LimitedReader:
    """Wrap a binary stream so no read ever delivers more than the remaining allowance.

    The request passed to the wrapped stream is clamped BEFORE the read. After exhaustion the wrapped
    stream is not touched again and reads return b"" with `exhausted` set. `prefer_read1` asks the wrapped
    stream for a single partial read when it offers one, so a short stream never blocks on a full buffer.
    """

    def __init__(self, source: Any, limit: int, prefer_read1: bool = False):
        self._source = source
        self.limit = limit
        self.delivered = 0
        self.exhausted = False
        self.peak_request = 0
        self._prefer_read1 = prefer_read1

    def remaining(self) -> int:
        return self.limit - self.delivered

    def read(self, size: Optional[int] = -1) -> bytes:
        remaining = self.remaining()
        if remaining <= 0:
            self.exhausted = True
            return b""
        wanted = remaining if size is None or size < 0 else min(size, remaining)
        if wanted == 0:
            return b""
        self.peak_request = max(self.peak_request, wanted)
        method = getattr(self._source, "read1", None) if self._prefer_read1 else None
        data = (method or self._source.read)(wanted)
        if len(data) > wanted:  # a wrapped stream broke its contract; never pass the excess on
            raise RuntimeError("wrapped stream delivered more than the clamped request")
        self.delivered += len(data)
        return data

    def readable(self) -> bool:
        return True

    def seekable(self) -> bool:
        return False

    def close(self) -> None:  # the owner closes the real file
        return None


# ----------------------------------------------------------------------------------------------------------
# Scan
# ----------------------------------------------------------------------------------------------------------


class _BoundedStop(Exception):
    def __init__(self, reason: str):
        super().__init__(reason)
        self.reason = reason


class _Abort(Exception):
    def __init__(self, reason: str, detail: str = ""):
        super().__init__(reason)
        self.reason = reason
        self.detail = detail


class Refusal(Exception):
    """A precondition failed before any input byte was read."""


class _Record:
    __slots__ = ("tag", "key", "bytes", "elements", "flag", "author_count", "authors", "values", "ee")

    def __init__(self, tag: str, key: Optional[str]):
        self.tag = tag
        self.key = key
        self.bytes = len(tag) + (len(key.encode("utf-8")) if key else 0)
        self.elements = 1
        self.flag: Optional[str] = None
        self.author_count = 0
        self.authors: list[dict[str, str]] = []
        self.values: dict[str, str] = {}
        self.ee: list[str] = []


class Collector:
    """Receives expat events, keeps bounded per-record state, and holds counters plus the top-K per stratum."""

    def __init__(self, policy: dict, dtd_bytes: bytes, clock: Callable[[], float], start: float):
        self.policy = policy
        self.dtd_bytes = dtd_bytes
        self.clock = clock
        self.start = start
        sel, rb, bd = policy["selection"], policy["record_bounds"], policy["bounds"]
        self.kinds = tuple(sel["eligible_kinds"])
        self.prefix = sel["doi_url_prefix"]
        self.quota = sel["per_stratum_quota"]
        self.max_record_bytes = rb["max_record_bytes"]
        self.max_authors = rb["max_authors"]
        self.max_elements = rb["max_record_elements"]
        self.max_depth = rb["max_xml_depth"]
        self.max_records = bd["max_completed_records"]
        self.wall = bd["wall_clock_seconds"]
        self.root = policy["xml"]["root_element"]
        self.accepted_dtd_ids = set(policy["dtd"]["accepted_doctype_system_ids"])
        self.parser: Any = None
        self.depth = 0
        self.rec: Optional[_Record] = None
        self.field: Optional[str] = None
        self.field_attrs: dict[str, str] = {}
        self.buf: list[str] = []
        self.doctype_system_id: Optional[str] = None
        self.dtd_loaded = False
        # counters
        self.scanned_total = 0
        self.by_tag: dict[str, int] = {}
        self.kind_scanned: dict[str, int] = {}
        self.skipped: dict[str, int] = {}
        self.candidates: dict[str, int] = {s: 0 for s in sel["strata"]}
        self.mentions: dict[str, int] = {k: 0 for k in self.kinds}
        self.pairs: dict[str, int] = {k: 0 for k in self.kinds}
        self.max_authors_seen = 0
        self.seen_keys: set[str] = set()
        self.ranked: dict[str, list[tuple[bytes, bytes]]] = {s: [] for s in sel["strata"]}
        self.kept: dict[tuple[str, bytes], dict] = {}

    # --- wiring
    def attach(self, parser: Any) -> None:
        self.parser = parser
        parser.buffer_text = True
        parser.SetParamEntityParsing(expat.XML_PARAM_ENTITY_PARSING_ALWAYS)
        parser.StartDoctypeDeclHandler = self.on_doctype
        parser.ExternalEntityRefHandler = self.on_external
        parser.SkippedEntityHandler = self.on_skipped
        parser.StartElementHandler = self.on_start
        parser.EndElementHandler = self.on_end
        parser.CharacterDataHandler = self.on_chars

    def check_clock(self) -> None:
        if self.clock() - self.start > self.wall:
            raise _Abort("WALL_CLOCK_ABORT", f"more than {self.wall} seconds elapsed")

    # --- DTD and external resources
    def on_doctype(self, name: str, system_id: Optional[str], public_id: Optional[str], has_internal: int) -> None:
        if name != self.root:
            raise _Abort("EXTERNAL_RESOURCE_REJECTED", "unexpected DOCTYPE name")
        if has_internal:
            raise _Abort("EXTERNAL_RESOURCE_REJECTED", "internal DTD subset is not accepted")
        if public_id is not None or system_id not in self.accepted_dtd_ids:
            raise _Abort("EXTERNAL_RESOURCE_REJECTED", "DOCTYPE reference is not the expected local DTD name")
        self.doctype_system_id = system_id

    def on_external(self, context: Optional[str], base: Optional[str], system_id: Optional[str], public_id: Optional[str]) -> int:
        # Only the single external DTD subset (context None) named by the accepted DOCTYPE is resolved, and
        # it is resolved to the held bytes. Any external general entity or second request is rejected.
        if context is not None or public_id is not None or self.dtd_loaded or system_id != self.doctype_system_id:
            raise _Abort("EXTERNAL_RESOURCE_REJECTED", "external resource reference rejected")
        self.dtd_loaded = True  # set first, so a nested reference from inside the DTD is rejected
        sub = self.parser.ExternalEntityParserCreate(context)
        sub.Parse(self.dtd_bytes, True)
        return 1

    def on_skipped(self, name: str, is_param: int) -> None:
        raise _Abort("PARSE_ERROR", "entity reference skipped because it is not defined")

    # --- tree events
    def on_start(self, name: str, attrs: dict) -> None:
        self.depth += 1
        depth = self.depth
        if depth == 1:
            if name != self.root:
                raise _Abort("PARSE_ERROR", "unexpected root element")
            return
        if depth == 2:
            self.rec = _Record(name, attrs.get("key")) if name in self.kinds else None
            return
        rec = self.rec
        if rec is None:
            return
        if name == "author" and depth == 3:
            rec.author_count += 1  # counted even when buffering has stopped
        if rec.flag is not None:
            return
        rec.elements += 1
        rec.bytes += len(name) + sum(len(k.encode("utf-8")) + len(v.encode("utf-8")) for k, v in attrs.items())
        if rec.elements > self.max_elements:
            self._flag(rec, "TOO_MANY_ELEMENTS")
        elif rec.bytes > self.max_record_bytes:
            self._flag(rec, "RECORD_BYTES_LIMIT")
        elif depth > self.max_depth:
            self._flag(rec, "DEPTH_LIMIT")
        elif depth == 3 and name in FIELDS:
            self.field = name
            self.field_attrs = attrs
            self.buf = []

    def _flag(self, rec: _Record, reason: str) -> None:
        rec.flag = reason
        rec.authors, rec.values, rec.ee = [], {}, []  # drop buffered content; the record will be skipped
        self.field = None
        self.buf = []

    def on_chars(self, data: str) -> None:
        rec = self.rec
        if rec is None or rec.flag is not None:
            return
        rec.bytes += len(data.encode("utf-8"))
        if rec.bytes > self.max_record_bytes:
            self._flag(rec, "RECORD_BYTES_LIMIT")
        elif self.field is not None:
            self.buf.append(data)

    def on_end(self, name: str) -> None:
        depth = self.depth
        self.depth -= 1
        rec = self.rec
        if depth == 3 and rec is not None and rec.flag is None and self.field == name:
            text = "".join(self.buf)
            if name == "author":
                author = {"name": text}
                if "orcid" in self.field_attrs:
                    author["orcid"] = self.field_attrs["orcid"]
                rec.authors.append(author)
            elif name == "ee":
                rec.ee.append(text)
            else:
                rec.values.setdefault(name, text)
            self.field, self.buf, self.field_attrs = None, [], {}
        elif depth == 2:
            self.rec = None
            self._finish(rec, name)
            self.check_clock()
            if self.scanned_total >= self.max_records:
                raise _BoundedStop("RECORD_LIMIT")

    # --- record bookkeeping
    def _skip(self, reason: str) -> None:
        self.skipped[reason] = self.skipped.get(reason, 0) + 1

    def _finish(self, rec: Optional[_Record], tag: str) -> None:
        self.scanned_total += 1
        self.by_tag[tag] = self.by_tag.get(tag, 0) + 1
        if rec is None:
            return
        self.kind_scanned[tag] = self.kind_scanned.get(tag, 0) + 1
        if rec.author_count > self.max_authors:  # most specific reason first; a byline is never cut to fit
            return self._skip("TOO_MANY_AUTHORS")
        if rec.flag is not None:
            return self._skip(rec.flag)
        if not rec.key:
            return self._skip("NO_KEY")
        if not rec.authors:
            return self._skip("NO_AUTHORS")
        if any(not a["name"].strip() for a in rec.authors):
            return self._skip("EMPTY_AUTHOR_NAME")
        if rec.key in self.seen_keys:
            return self._skip("DUPLICATE_KEY")
        self.seen_keys.add(rec.key)
        has_doi = any(e.startswith(self.prefix) and len(e) > len(self.prefix) for e in rec.ee)
        stratum = f"{tag}/{STATE_PRESENT if has_doi else STATE_ABSENT}"
        count = len(rec.authors)
        self.candidates[stratum] += 1
        self.mentions[tag] += count
        self.pairs[tag] += count * (count - 1) // 2  # arithmetic only; pairs are never materialized
        self.max_authors_seen = max(self.max_authors_seen, count)
        self._offer(stratum, rec, has_doi)

    def _offer(self, stratum: str, rec: _Record, has_doi: bool) -> None:
        assert rec.key is not None
        digest = rank_digest(self.policy["policy_version"], self.policy["release"], rec.key)
        item = (digest, rec.key.encode("utf-8"))
        slot = self.ranked[stratum]
        if len(slot) >= self.quota and item >= slot[-1]:
            return
        bisect.insort(slot, item)
        self.kept[(stratum, item[1])] = {
            "authors": rec.authors,
            "booktitle": rec.values.get("booktitle"),
            "doi_url_present": has_doi,
            "ee": rec.ee,
            "journal": rec.values.get("journal"),
            "key": rec.key,
            "kind": rec.tag,
            "rank": digest.hex(),
            "stratum": stratum,
            "title": rec.values.get("title"),
            "year": rec.values.get("year"),
        }
        if len(slot) > self.quota:
            _, dropped = slot.pop()
            del self.kept[(stratum, dropped)]

    def selected(self) -> list[dict]:
        rows: list[dict] = []
        for stratum in self.policy["selection"]["strata"]:
            for position, (_, key_bytes) in enumerate(self.ranked[stratum], start=1):
                row = dict(self.kept[(stratum, key_bytes)])
                row["rank_position"] = position
                rows.append(row)
        return rows


class ScanOutcome:
    def __init__(self) -> None:
        self.stop_reason = ""
        self.detail = ""
        self.collector: Optional[Collector] = None
        self.compressed_delivered = 0
        self.decompressed_delivered = 0
        self.duration = 0.0
        self.input_size: Optional[int] = None

    @property
    def ok(self) -> bool:
        return self.stop_reason in SUCCESS_STOPS


def scan_prefix(
    policy: dict,
    gz_path: Path,
    dtd_bytes: bytes,
    *,
    clock: Callable[[], float] = time.monotonic,
    opener: Callable[..., Any] = open,
) -> ScanOutcome:
    """Stream the bounded prefix. Never raises for a bound, a parse error, or an abort: it returns the reason."""
    outcome = ScanOutcome()
    bounds = policy["bounds"]
    start = clock()
    collector = Collector(policy, dtd_bytes, clock, start)
    outcome.collector = collector
    comp: Optional[LimitedReader] = None
    dec: Optional[LimitedReader] = None
    handle = None
    try:
        handle = opener(gz_path, "rb")
        expected_size = policy["source"].get("byte_size_recorded_in_manifest")
        try:
            outcome.input_size = os.fstat(handle.fileno()).st_size
        except (AttributeError, OSError, ValueError):
            outcome.input_size = None
        if expected_size is not None and outcome.input_size is not None:
            if outcome.input_size != expected_size:
                raise Refusal(f"input size {outcome.input_size} differs from the manifest value {expected_size}")
        comp = LimitedReader(handle, bounds["max_compressed_bytes"])
        gz = gzip.GzipFile(fileobj=comp, mode="rb")  # type: ignore[call-overload]
        dec = LimitedReader(gz, bounds["max_decompressed_bytes"], prefer_read1=True)
        parser = expat.ParserCreate()
        collector.attach(parser)
        chunk = bounds["read_chunk_bytes"]
        while True:
            collector.check_clock()
            if dec.remaining() <= 0:
                raise _BoundedStop("DECOMPRESSED_BYTES_LIMIT")
            try:
                data = dec.read(chunk)
            except (EOFError, OSError, zlib.error) as error:
                if comp.exhausted:
                    raise _BoundedStop("COMPRESSED_BYTES_LIMIT")
                raise _Abort("DECODE_ERROR", type(error).__name__)
            if not data:
                if comp.exhausted:
                    raise _BoundedStop("COMPRESSED_BYTES_LIMIT")
                parser.Parse(b"", True)
                raise _BoundedStop("EOF")
            parser.Parse(data, False)
    except _BoundedStop as stop:
        outcome.stop_reason = stop.reason
    except _Abort as abort:
        outcome.stop_reason, outcome.detail = abort.reason, abort.detail
    except expat.ExpatError as error:
        outcome.stop_reason, outcome.detail = "PARSE_ERROR", f"{expat.ErrorString(error.code)} at line {error.lineno}"
    except MemoryError:
        outcome.stop_reason, outcome.detail = "MEMORY_ABORT", "MemoryError"
    finally:
        if handle is not None and hasattr(handle, "close"):
            handle.close()
    outcome.compressed_delivered = comp.delivered if comp else 0
    outcome.decompressed_delivered = dec.delivered if dec else 0
    outcome.duration = clock() - start
    return outcome


# ----------------------------------------------------------------------------------------------------------
# Outputs
# ----------------------------------------------------------------------------------------------------------


class PublishRefused(Exception):
    pass


class OutputLimitError(Exception):
    pass


def publish_exclusive(path: Path, data: bytes) -> str:
    """Create-exclusive write. Returns CREATED or ALREADY_PRESENT; a different existing file is refused."""
    path.parent.mkdir(parents=True, exist_ok=True)
    try:
        descriptor = os.open(path, os.O_WRONLY | os.O_CREAT | os.O_EXCL, 0o600)
    except FileExistsError:
        if path.read_bytes() == data:
            return "ALREADY_PRESENT"
        raise PublishRefused(f"{path.name} already exists with different bytes; it is never overwritten")
    try:
        with os.fdopen(descriptor, "wb") as stream:
            stream.write(data)
    except BaseException:
        try:
            path.unlink()
        except OSError:
            pass
        raise
    return "CREATED"


def inside(path: Path, directory: Path) -> bool:
    return path.resolve().is_relative_to(directory.resolve())


def refuse_acquisition_cache(path: Path, repo_root: Path) -> None:
    if inside(path, repo_root / ACQUISITION_CACHE_DIR):
        raise Refusal(f"{path} is inside the acquisition cache {ACQUISITION_CACHE_DIR}; derived output is kept separate")


def pair_stats(rows: list[dict], kinds: tuple[str, ...]) -> dict:
    mentions = {k: 0 for k in kinds}
    pairs = {k: 0 for k in kinds}
    for row in rows:
        n = len(row["authors"])
        mentions[row["kind"]] += n
        pairs[row["kind"]] += n * (n - 1) // 2
    return {"author_mentions": mentions, "candidate_pairs": pairs}


def doi_share(with_doi: int, total: int) -> dict:
    return {"with_doi_url": with_doi, "total": total, "ratio": round(with_doi / total, 6) if total else None}


def build_bundle(policy: dict, rows: list[dict]) -> bytes:
    src, release, version = policy["source"], policy["release"], policy["policy_version"]
    lines = []
    for row in rows:
        record = {k: v for k, v in row.items() if v is not None}
        record["policy_version"] = version
        record["source"] = {
            "artifact_id": src["manifest_artifact_id"],
            "local_path": src["local_path"],
            "release": release,
            "sha256_recorded_in_manifest": src["sha256_recorded_in_manifest"],
        }
        lines.append(json.dumps(record, sort_keys=True, ensure_ascii=True, separators=(",", ":")))
    return ("\n".join(lines) + ("\n" if lines else "")).encode("utf-8")


def implementation_identity(policy_file_sha: str, sampler_path: Path) -> dict:
    return {
        "sampler_sha256": sha256_hex(sampler_path.read_bytes()),
        "policy_file_sha256": policy_file_sha,
        "python": sys.version.split()[0],
        "python_implementation": platform.python_implementation(),
        "parser": "xml.parsers.expat (pyexpat)",
        "parser_library_version": expat.EXPAT_VERSION,
        "platform": platform.platform(),
    }


UNMEASURED = [
    "full-corpus record count and DOI coverage",
    "actual cross-source linkage yield",
    "Hadoop, Spark and EMR parser compatibility",
    "full gzip integrity validation (this run reads a bounded prefix only and does not run gzip -t)",
]
CAVEATS = [
    "Selection is from a bounded source-order prefix, not a representative statistical estimate of the corpus.",
    "Author-mention counts and n*(n-1)/2 candidate pair counts are arithmetic over bylines; they are not canonical-researcher graph edges.",
    "Limits are delivered-byte and limit enforcement, not physical disk-I/O limits.",
]


def summarize(policy: dict, outcome: ScanOutcome, rows: list[dict]) -> dict:
    c = outcome.collector
    assert c is not None
    strata = {}
    for s in policy["selection"]["strata"]:
        selected = len(c.ranked[s])
        strata[s] = {
            "candidates": c.candidates[s],
            "selected": selected,
            "quota": c.quota,
            "underfilled": selected < c.quota,
        }
    prefix_doi = {}
    sample_doi = {}
    for kind in c.kinds:
        with_prefix = c.candidates[f"{kind}/{STATE_PRESENT}"]
        prefix_doi[kind] = doi_share(with_prefix, with_prefix + c.candidates[f"{kind}/{STATE_ABSENT}"])
        in_sample = [r for r in rows if r["kind"] == kind]
        sample_doi[kind] = doi_share(sum(1 for r in in_sample if r["doi_url_present"]), len(in_sample))
    total_prefix = sum(c.candidates[f"{k}/{STATE_PRESENT}"] for k in c.kinds)
    all_prefix = sum(c.candidates.values())
    return {
        "scanned_records": c.scanned_total,
        "scanned_by_tag": dict(sorted(c.by_tag.items())),
        "eligible_kind_records_scanned": dict(sorted(c.kind_scanned.items())),
        "eligible_candidates": all_prefix,
        "candidates_by_stratum": strata,
        "skipped_records_by_reason": dict(sorted(c.skipped.items())),
        "selected_total": len(rows),
        "doi_url_availability": {
            "scope_prefix": "candidates (eligible kind, passed all checks) in the scanned prefix; skipped records excluded",
            "prefix": prefix_doi,
            "prefix_all_kinds": doi_share(total_prefix, all_prefix),
            "selected_sample": sample_doi,
            "selected_sample_all_kinds": doi_share(
                sum(1 for r in rows if r["doi_url_present"]), len(rows)
            ),
        },
        "prefix_candidates_authorship": {
            **{"author_mentions": dict(c.mentions), "candidate_pairs": dict(c.pairs)},
            "max_authors_in_one_record": c.max_authors_seen,
        },
        "selected_sample_authorship": pair_stats(rows, c.kinds),
    }


def run_summary(policy: dict, outcome: ScanOutcome, rows: list[dict]) -> dict:
    return {
        "schema": "dblp-prefix-sample-measurement-v1",
        "policy_version": policy["policy_version"],
        "release": policy["release"],
        "policy": policy,
        "stop_reason": outcome.stop_reason,
        "stop_detail": outcome.detail,
        "bytes": {
            "compressed_delivered_by_wrapped_reads": outcome.compressed_delivered,
            "decompressed_delivered_to_parser": outcome.decompressed_delivered,
            "input_file_size_observed": outcome.input_size,
        },
        "duration_seconds": round(outcome.duration, 3),
        "results": summarize(policy, outcome, rows),
        "unmeasured": UNMEASURED,
        "caveats": CAVEATS,
    }


def apply_address_space_limit(limit: int, resource_module: Any = None) -> dict:
    module = resource_module if resource_module is not None else resource
    if module is None:
        raise Refusal("the resource module is unavailable, so the address-space limit cannot be applied")
    try:
        soft, hard = module.getrlimit(module.RLIMIT_AS)
        new_soft = limit if soft == module.RLIM_INFINITY or soft > limit else soft
        new_hard = limit if hard == module.RLIM_INFINITY or hard > limit else hard
        module.setrlimit(module.RLIMIT_AS, (new_soft, new_hard))
    except (ValueError, OSError) as error:
        raise Refusal(f"the address-space limit could not be applied: {error}")
    return {"soft": new_soft, "hard": new_hard}


def check_output_limits(policy: dict, bundle: bytes, measurement: bytes, selected: int) -> None:
    bd = policy["bounds"]
    if selected > bd["max_selected_records"]:
        raise OutputLimitError(f"{selected} selected records exceed {bd['max_selected_records']}")
    reserve = bd["tracked_subset_max_bytes"] + bd["tracked_subset_sidecar_max_bytes"]
    total = len(bundle) + len(measurement) + reserve
    if total > bd["max_bundle_bytes"]:
        raise OutputLimitError(
            f"bundle {len(bundle)} + measurement {len(measurement)} + tracked-subset reserve {reserve} = {total} exceeds {bd['max_bundle_bytes']}"
        )


def read_policy_file(repo_root: Path, policy: dict) -> str:
    text = (repo_root / POLICY_RELATIVE_PATH).read_bytes()
    if json.loads(text) != policy:
        raise Refusal("the policy file differs from the policy constants in the sampler")
    return sha256_hex(text)


def run_sampling(
    policy: dict,
    *,
    repo_root: Path,
    gz_path: Path,
    dtd_path: Path,
    output_dir: Path,
    clock: Callable[[], float] = time.monotonic,
    limiter: Callable[[int], Any] = apply_address_space_limit,
    check_policy_file: bool = True,
    sampler_path: Optional[Path] = None,
    out: Any = None,
    err: Any = None,
) -> int:
    out = out or sys.stdout
    err = err or sys.stderr
    bundle_path = output_dir / BUNDLE_NAME
    measurement_path = output_dir / MEASUREMENT_NAME
    failure_path = output_dir / FAILURE_NAME
    try:
        refuse_acquisition_cache(output_dir, repo_root)
        existing = [p.name for p in (bundle_path, measurement_path, failure_path) if os.path.lexists(p)]
        if existing:
            raise Refusal(f"a result record already exists ({', '.join(existing)}); not scanning again")
        limiter(policy["bounds"]["address_space_bytes"])  # at the start of execution, before any input is opened
        policy_sha = read_policy_file(repo_root, policy) if check_policy_file else sha256_hex(canonical_json(policy).encode())
        dtd_limit = policy["dtd"]["max_read_bytes"]
        with open(dtd_path, "rb") as stream:
            dtd_bytes = stream.read(dtd_limit + 1)
        if len(dtd_bytes) > dtd_limit:
            raise Refusal("the DTD file is larger than its read bound")
        expected = policy["dtd"].get("sha256_recorded_in_manifest")
        if expected and sha256_hex(dtd_bytes) != expected:
            raise Refusal("the DTD bytes differ from the sha256 recorded in the manifest")
        sampler = sampler_path or Path(__file__).resolve()
        identity = implementation_identity(policy_sha, sampler)
        outcome = scan_prefix(policy, gz_path, dtd_bytes, clock=clock)
    except (Refusal, OSError, ValueError) as refusal:
        print(f"REFUSED: {refusal}", file=err)
        return EXIT_REFUSED
    rows = outcome.collector.selected() if outcome.ok and outcome.collector else []
    record = run_summary(policy, outcome, rows)
    record["implementation"] = identity
    record["recorded_at_utc"] = time.strftime("%Y-%m-%dT%H:%M:%SZ", time.gmtime())

    def write_failure(reason: str, detail: str) -> int:
        record.update(stop_reason=reason, stop_detail=detail, successful_sample_published=False)
        record["results"]["selected_total"] = 0
        for stratum in record["results"]["candidates_by_stratum"].values():
            stratum.pop("selected", None)
            stratum.pop("underfilled", None)
        try:
            publish_exclusive(failure_path, canonical_json(record).encode("utf-8"))
        except (PublishRefused, OSError) as error:
            print(f"failure record not written: {error}", file=err)
        print(f"FAILED: stop_reason={reason} {detail}; no successful sample was published", file=err)
        return EXIT_FAILED

    if not outcome.ok:
        return write_failure(outcome.stop_reason, outcome.detail)
    bundle = build_bundle(policy, rows)
    record["successful_sample_published"] = True
    record["outputs"] = {
        "bundle": {"path": BUNDLE_NAME, "sha256": sha256_hex(bundle), "bytes": len(bundle), "records": len(rows)},
        "measurement": {"path": MEASUREMENT_NAME, "sha256": "not self-recorded: a file cannot contain its own hash"},
    }
    measurement = canonical_json(record).encode("utf-8")
    try:
        check_output_limits(policy, bundle, measurement, len(rows))  # before any write
        first = publish_exclusive(bundle_path, bundle)
        second = publish_exclusive(measurement_path, measurement)
    except OutputLimitError as error:
        return write_failure("OUTPUT_LIMIT", str(error))
    except (PublishRefused, OSError) as error:
        print(f"REFUSED: {error}", file=err)
        return EXIT_REFUSED
    print(f"stop_reason={outcome.stop_reason} bundle={first} measurement={second}", file=out)
    print(f"bundle sha256={sha256_hex(bundle)} bytes={len(bundle)} records={len(rows)}", file=out)
    return EXIT_OK


# ----------------------------------------------------------------------------------------------------------
# Export of the tracked real subset (reads only the derived bundle)
# ----------------------------------------------------------------------------------------------------------


def parse_bundle(policy: dict, data: bytes) -> list[dict]:
    rows = []
    strata = set(policy["selection"]["strata"])
    for number, line in enumerate(data.decode("utf-8").split("\n"), start=1):
        if line == "":
            continue
        row = json.loads(line)
        problems = []
        if row.get("policy_version") != policy["policy_version"]:
            problems.append("policy_version")
        if row.get("source", {}).get("release") != policy["release"]:
            problems.append("release")
        if row.get("stratum") not in strata or not str(row.get("stratum")).startswith(f"{row.get('kind')}/"):
            problems.append("stratum")
        key = row.get("key")
        if not isinstance(key, str) or not key:
            problems.append("key")
        elif row.get("rank") != rank_digest(policy["policy_version"], policy["release"], key).hex():
            problems.append("rank")
        if not row.get("authors"):
            problems.append("authors")
        if problems:
            raise Refusal(f"bundle line {number} is not valid for {policy['policy_version']}: {', '.join(problems)}")
        rows.append(row)
    return rows


def record_element(row: dict) -> ElementTree.Element:
    element = ElementTree.Element(row["kind"], {"key": row["key"]})
    for author in row["authors"]:
        attrs = {"orcid": author["orcid"]} if "orcid" in author else {}
        ElementTree.SubElement(element, "author", attrs).text = author["name"]
    for name in ("title", "year", "journal", "booktitle"):
        if row.get(name) is not None:
            ElementTree.SubElement(element, name).text = row[name]
    for link in row.get("ee", []):
        ElementTree.SubElement(element, "ee").text = link
    return element


def render_xml(policy: dict, rows: list[dict]) -> bytes:
    root = ElementTree.Element("dblp-real-sample", {"release": policy["release"], "policy": policy["policy_version"]})
    for row in rows:
        root.append(record_element(row))
    ElementTree.indent(root, space=" ")
    return ElementTree.tostring(root, encoding="utf-8", xml_declaration=True) + b"\n"


def choose_subset(policy: dict, rows: list[dict]) -> list[dict]:
    """Round-robin by rank position across strata (first N per stratum), added only while the caps hold."""
    bd, per = policy["bounds"], policy["export"]["per_stratum"]
    by_stratum = {s: [r for r in rows if r["stratum"] == s][:per] for s in policy["selection"]["strata"]}
    ordered = [by_stratum[s][i] for i in range(per) for s in policy["selection"]["strata"] if i < len(by_stratum[s])]
    chosen: list[dict] = []
    for row in ordered:
        if len(chosen) >= bd["tracked_subset_max_records"]:
            break
        if len(render_xml(policy, chosen + [row])) <= bd["tracked_subset_max_bytes"]:
            chosen.append(row)
    return chosen


def export_subset(policy: dict, *, repo_root: Path, bundle_path: Path, subset_dir: Path, out: Any = None, err: Any = None) -> int:
    out = out or sys.stdout
    err = err or sys.stderr
    try:
        refuse_acquisition_cache(subset_dir, repo_root)
        limit = policy["bounds"]["max_bundle_bytes"]
        with open(bundle_path, "rb") as stream:  # the derived bundle is the only input
            data = stream.read(limit + 1)
        if len(data) > limit:
            raise Refusal("the bundle is larger than the bundle cap")
        rows = parse_bundle(policy, data)
        chosen = choose_subset(policy, rows)
        xml_bytes = render_xml(policy, chosen)
        bd = policy["bounds"]
        if len(chosen) > bd["tracked_subset_max_records"] or len(xml_bytes) > bd["tracked_subset_max_bytes"]:
            raise Refusal("the subset exceeds its record or byte cap")
        src = policy["source"]
        meta = {
            "schema": "dblp-real-sample-meta-v1",
            "label": "REAL_DBLP_SUBSET",
            "synthetic": False,
            "distinct_from": "datasets/samples/fixtures (synthetic)",
            "license": {
                "spdx": "CC0-1.0",
                "name": "CC0 1.0 Universal Public Domain Dedication",
                "basis": "datasets/LICENSES.md (DBLP section)",
            },
            "attribution": "Metadata from dblp computer science bibliography (https://dblp.org), release 2026-10-03, DOI 10.4230/dblp.xml.2026-10-03. Attribution is not required by the license; a link is requested.",
            "source": {
                "release": policy["release"],
                "manifest_artifact_id": src["manifest_artifact_id"],
                "local_path": src["local_path"],
                "sha256_recorded_in_manifest": src["sha256_recorded_in_manifest"],
            },
            "selection_policy": {
                "policy_version": policy["policy_version"],
                "selection": policy["selection"],
                "export": policy["export"],
                "prefix_statement": "Records come from a bounded source-order prefix of the dump. They are not a representative statistical estimate of the corpus.",
            },
            "derived_bundle": {"sha256": sha256_hex(data), "bytes": len(data), "records_in_bundle": len(rows)},
            "sample": {
                "path": f"{DEFAULT_SUBSET_DIR}/{SUBSET_XML_NAME}",
                "sha256": sha256_hex(xml_bytes),
                "bytes": len(xml_bytes),
                "records": len(chosen),
                "record_index": [
                    {"key": r["key"], "stratum": r["stratum"], "rank": r["rank"], "rank_position": r["rank_position"]}
                    for r in chosen
                ],
            },
            "handling": {
                "reserialization": "Each record is rebuilt from parsed values and serialized by xml.etree.ElementTree as UTF-8 with indentation whitespace between elements. It is NOT a byte-identical extraction from the dump.",
                "entities": "Character entities were expanded by expat using the held DTD (for example &eacute; became the character) and are written as UTF-8 text or the five XML escapes.",
                "titles": "Title text is the concatenation of all character data inside <title>; inline markup (<i>, <sub>, <sup>, <tt>) is stripped.",
                "kept_fields": ["key attribute", "author (with orcid attribute when present)", "title", "year", "journal", "booktitle", "ee"],
                "dropped_fields": "all other DBLP fields and attributes, for example pages, volume, number, mdate, crossref",
                "dtd_validation": "not performed: expat is non-validating and the DTD was used only to resolve entities",
                "root_element": "dblp-real-sample is a wrapper chosen here; it is not a DBLP element",
            },
        }
        meta_bytes = canonical_json(meta).encode("utf-8")
        if len(meta_bytes) > bd["tracked_subset_sidecar_max_bytes"]:
            raise Refusal("the sidecar exceeds its byte cap")
        if len(data) + len(xml_bytes) + len(meta_bytes) > bd["max_bundle_bytes"]:
            raise Refusal("bundle plus tracked subset exceed the generated-bundle cap")
        first = publish_exclusive(subset_dir / SUBSET_XML_NAME, xml_bytes)
        second = publish_exclusive(subset_dir / SUBSET_META_NAME, meta_bytes)
    except (Refusal, PublishRefused, OSError, ValueError) as error:
        print(f"REFUSED: {error}", file=err)
        return EXIT_REFUSED
    print(f"subset records={len(chosen)} xml={first} meta={second} sha256={sha256_hex(xml_bytes)}", file=out)
    return EXIT_OK


# ----------------------------------------------------------------------------------------------------------
# CLI
# ----------------------------------------------------------------------------------------------------------


def print_plan(policy: dict, out: Any) -> None:
    print("DRY RUN: nothing was read and nothing was written.", file=out)
    print(f"policy {policy['policy_version']} (machine-readable copy: {POLICY_RELATIVE_PATH})", file=out)
    print(canonical_json(policy), end="", file=out)
    print("Selection is from a bounded source-order PREFIX, not a representative estimate of the corpus.", file=out)
    print(f"--execute-sampling would read {DEFAULT_INPUT} and {DEFAULT_DTD} and write under {DEFAULT_OUTPUT_DIR}/", file=out)
    print(f"--export-subset would read only the derived bundle and write under {DEFAULT_SUBSET_DIR}/", file=out)


def main(
    argv: Optional[list[str]] = None,
    *,
    repo_root: Path = REPO_ROOT,
    policy: Optional[dict] = None,
    check_policy_file: bool = True,
    clock: Callable[[], float] = time.monotonic,
    limiter: Callable[[int], Any] = apply_address_space_limit,
    out: Any = None,
    err: Any = None,
) -> int:
    out = out or sys.stdout
    err = err or sys.stderr
    active = policy if policy is not None else copy.deepcopy(POLICY)
    parser = argparse.ArgumentParser(description=__doc__.splitlines()[0], allow_abbrev=False)
    parser.add_argument("--execute-sampling", action="store_true", help="scan the held dump prefix once")
    parser.add_argument("--export-subset", action="store_true", help="export the tracked real subset from the derived bundle")
    parser.add_argument("--input", default=None)
    parser.add_argument("--dtd", default=None)
    parser.add_argument("--output-dir", default=None)
    parser.add_argument("--bundle", default=None)
    parser.add_argument("--subset-dir", default=None)
    try:
        args = parser.parse_args(argv)
    except SystemExit as exit_:
        return EXIT_USAGE if exit_.code else EXIT_OK
    if args.execute_sampling and args.export_subset:
        print("usage: choose one of --execute-sampling and --export-subset", file=err)
        return EXIT_USAGE
    if not args.execute_sampling and not args.export_subset:
        if any(v is not None for v in (args.input, args.dtd, args.output_dir, args.bundle, args.subset_dir)):
            print("usage: path options need --execute-sampling or --export-subset; nothing was done", file=err)
            return EXIT_USAGE
        print_plan(active, out)
        return EXIT_OK
    if args.execute_sampling:
        return run_sampling(
            active,
            repo_root=repo_root,
            gz_path=Path(args.input) if args.input else repo_root / DEFAULT_INPUT,
            dtd_path=Path(args.dtd) if args.dtd else repo_root / DEFAULT_DTD,
            output_dir=Path(args.output_dir) if args.output_dir else repo_root / DEFAULT_OUTPUT_DIR,
            clock=clock,
            limiter=limiter,
            check_policy_file=check_policy_file,
            out=out,
            err=err,
        )
    return export_subset(
        active,
        repo_root=repo_root,
        bundle_path=Path(args.bundle) if args.bundle else repo_root / DEFAULT_OUTPUT_DIR / BUNDLE_NAME,
        subset_dir=Path(args.subset_dir) if args.subset_dir else repo_root / DEFAULT_SUBSET_DIR,
        out=out,
        err=err,
    )


if __name__ == "__main__":
    sys.exit(main())
