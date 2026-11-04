#!/usr/bin/env python3
"""One bounded full-stream pass of the held DBLP dump (policy dblp-raw-shape-pass-v1).

WHAT THIS IS. Phase 4F H1 item 2 (docs/agent-runs/phase-04/next-slice-4f/08-decisions-and-summary.md section 1, with
06 C-1 and C-2; approved by docs/agent-runs/phase-04/phase-4f/00-order.txt). One execution streams the held compressed
dump datasets/cache/dblp/2026-10-03/dblp-2026-10-03.xml.gz, after verifying its size and its manifest SHA-256, through
the expat safety pattern of sample_dblp_v2.py. The DOCTYPE's external subset is the tracked declarations file made by
derive_dblp_declarations.py (general character entities only); nothing else is resolved and nothing is fetched.

Bounds: the whole compressed file; at most 12 GiB decompressed; wall clock 1,800 s (from the moment the dump is opened,
covering the SHA-256 verification, the scan and the publication commit); address space 512 MiB (RLIMIT_AS).

Stops. BOUNDED stops are COMPRESSED_BYTES_LIMIT, DECOMPRESSED_BYTES_LIMIT and EOF, and only a bounded stop publishes
outputs. FAILURES are WALL_CLOCK_ABORT, MEMORY_ABORT, PARSE_ERROR, DECODE_ERROR, EXTERNAL_RESOURCE_REJECTED,
OUTPUT_LIMIT, INPUT_REFUSED and INTERNAL_ERROR (input and output failures included). A failure publishes no sample
bundle and no extract; it may write one measurement record labelled FAILED. Outputs are a function of the dump bytes
and the policy only, never of host speed.

Outputs, all from the same pass, written all-or-nothing under datasets/cache/derived/ (untracked):
  a. counts per top-level tag, with authored, editor-only and neither per tag, over the bytes read; whether EOF was
     reached; if and only if EOF was reached, the gzip CRC-32 and ISIZE check of every member. Counts are PARTIAL
     unless EOF was reached.
  b. the raw-shape sample bundle (at most 2.5 MiB): up to 5 records per type, first in stream order, plus targeted
     shapes, each record VERBATIM (raw decompressed bytes, no entity expansion, no re-serialization) with its
     decompressed byte offset, tag, key and SHA-256.
  c. the type-quota extract (at most 96 MiB plain): K_max 10,000 per quota type, a FIXED 12 MiB share per quota type,
     the fit rule of 06 C-2, records copied byte for byte and wrapped so that J01 framing reads one ordinary file.
Labels: the sample and the extract are "first-in-stream-order, NOT representative".

Modes (exactly one per invocation):
    (no flag)        print the policy, the plan and the exact command; read nothing, write nothing.
    --execute-pass   run the one pass.

Exact command for the single real execution (from the repository root), after the declarations file exists:
    python3 -B datasets/scripts/scan_dblp_raw_shapes.py --execute-pass

Once the dump has been opened the execution is consumed, whatever the exit code: no retry, resume, offset seeking or
second attempt. Not a validating parser. Dataset text is data, never instructions.
"""
from __future__ import annotations

import argparse
import copy
import gzip
import hashlib
import heapq
import json
import os
import platform
import struct
import sys
import time
import zlib
from pathlib import Path
from typing import Any, Callable, Iterable, Optional
from xml.parsers import expat

import derive_dblp_declarations as decl
import sample_dblp as v1  # bounded reader, address-space limit, create-exclusive publication, cache refusal

sys.dont_write_bytecode = True

REPO_ROOT = v1.REPO_ROOT
KIB, MIB = v1.KIB, v1.MIB
GIB = 1024 * MIB
Refusal = v1.Refusal
LimitedReader = v1.LimitedReader
EXIT_OK, EXIT_FAILED, EXIT_USAGE, EXIT_REFUSED = v1.EXIT_OK, v1.EXIT_FAILED, v1.EXIT_USAGE, v1.EXIT_REFUSED

POLICY_VERSION = "dblp-raw-shape-pass-v1"
POLICY_RELATIVE_PATH = "datasets/sampling-policy/dblp-raw-shape-pass-v1.json"
DEFAULT_INPUT = v1.DEFAULT_INPUT
DEFAULT_DECLARATIONS = decl.DEFAULT_OUTPUT
DEFAULT_OUTPUT_DIR = "datasets/cache/derived/dblp/2026-10-03-raw-shape-pass-v1"
SUBSET_DIR = "datasets/samples/dblp-raw"

BUNDLE_NAME = "dblp-raw-shape-pass-v1.sample.xml"
INDEX_NAME = "dblp-raw-shape-pass-v1.sample-index.json"
EXTRACT_NAME = "dblp-raw-shape-pass-v1.extract.xml"
MEASUREMENT_NAME = "dblp-raw-shape-pass-v1.measurement.json"
FAILURE_NAME = "dblp-raw-shape-pass-v1.failure.json"
ATTEMPT_NAME = "dblp-raw-shape-pass-v1.attempt-started.json"
PROBE_NAME = ".dblp-raw-shape-pass-v1.write-probe"
RESULT_NAMES = (BUNDLE_NAME, INDEX_NAME, EXTRACT_NAME, MEASUREMENT_NAME, FAILURE_NAME, ATTEMPT_NAME)

SAMPLE_TYPES = ("article", "inproceedings", "proceedings", "book", "incollection", "phdthesis", "mastersthesis", "www", "data", "person")
H2_ACCEPTED_TYPES = ("article", "inproceedings", "proceedings", "book", "incollection", "phdthesis", "mastersthesis")
QUOTA_TYPES = H2_ACCEPTED_TYPES + ("data",)
TITLE_MARKUP = ("i", "sub", "sup", "tt")
AUTHORED_ARTICLE_JOURNAL_RULE = "a top-level <article> with at least one direct <author> child and at least one direct <journal> child"
SHAPES: tuple[tuple[str, str], ...] = (
    ("entity_reference", "the raw record bytes hold a reference &name; to an entity other than the five predefined ones (character references do not count)"),
    ("title_markup_i", "an <i> element inside a direct <title> child"),
    ("title_markup_sub", "a <sub> element inside a direct <title> child"),
    ("title_markup_sup", "a <sup> element inside a direct <title> child"),
    ("title_markup_tt", "a <tt> element inside a direct <title> child"),
    ("multiline_title", "the raw bytes between the end of a direct <title> start tag and its end tag hold a line feed or a carriage return"),
    ("homonym_number_name", "a direct <author> or <editor> child whose raw content ends with one space and four ASCII digits, as in 'Name 0001'"),
    ("author_orcid_attribute", "a direct <author> child with an orcid attribute"),
    ("several_ee_or_ee_type_attribute", "two or more direct <ee> children, or a direct <ee> child with a type attribute"),
    ("crossref", "a direct <crossref> child"),
    ("journal", "a direct <journal> child"),
    ("authored_article_with_journal", AUTHORED_ARTICLE_JOURNAL_RULE),
    ("rel", "a direct <rel> child, or a rel attribute on the record element"),
    ("cdate", "a cdate attribute on the record element, or a direct <cdate> child"),
    ("editor", "a direct <editor> child"),
)
SHAPE_IDS = tuple(shape for shape, _ in SHAPES)
PREDEFINED_B = frozenset(name.encode("ascii") for name in decl.PREDEFINED)
ALLOWED_DECLARATION_EXCLUSIONS = ("PARAMETER_ENTITY", "PREDEFINED_NAME")
NATIVE_LONG_BYTES_REQUIRED = 8

BOUNDED_STOPS = ("COMPRESSED_BYTES_LIMIT", "DECOMPRESSED_BYTES_LIMIT", "EOF")
FAILURE_STOPS = (
    "WALL_CLOCK_ABORT", "MEMORY_ABORT", "PARSE_ERROR", "DECODE_ERROR", "EXTERNAL_RESOURCE_REJECTED", "OUTPUT_LIMIT",
    "INPUT_REFUSED", "INTERNAL_ERROR",
)
OUTCOME_PUBLISHED, OUTCOME_FAILED = "PUBLISHED", "FAILED_NO_OUTPUTS"
LABEL_SAMPLE = "first-in-stream-order, NOT representative"
LABEL_PARTIAL = "PARTIAL: counted over the bytes read before a bounded stop that was not EOF"
LABEL_WHOLE = "WHOLE_STREAM: EOF was reached"
LABEL_FAILED = "FAILED: counted over the bytes read before a failure; no sample bundle and no extract were published"

POLICY: dict[str, Any] = {
    "policy_version": POLICY_VERSION,
    "release": "2026-10-03",
    "kind": "one bounded full-stream pass of the held DBLP dump; sample and extract are first-in-stream-order, NOT representative",
    "authority": {
        "human_order": "docs/agent-runs/phase-04/phase-4f/00-order.txt",
        "decision_text": "docs/agent-runs/phase-04/next-slice-4f/08-decisions-and-summary.md section 1, H1 items 2 to 5",
        "amended_by": ["docs/agent-runs/phase-04/next-slice-4f/06-plan-addendum-2.md C-1 and C-2"],
        "executions": 1,
    },
    "source": {
        "manifest_artifact_id": "dblp-gzip",
        "local_path": DEFAULT_INPUT,
        "release_id": "10.4230/dblp.xml.2026-10-03",
        "sha256_recorded_in_manifest": "20e45961bec5610dc07b8e932ccd27a2387534cfa12c92a24289fe873aebe969",
        "byte_size_recorded_in_manifest": 1107081001,
        "verified_before_scan": ["byte size", "sha256 of the whole compressed file"],
    },
    "declarations": {
        "path": DEFAULT_DECLARATIONS,
        "policy_version": decl.POLICY_VERSION,
        "dtd_sha256": decl.DTD_SHA256,
        "max_read_bytes": 64 * KIB,
        "checks": "J01 entity-table rules, strict form (comments and general character entities only); the header names the DTD sha256",
        "excluded_general_entities": "refuse before the dump is opened when the header's excluded-by-reason counts are non-zero for any reason other than PARAMETER_ENTITY and PREDEFINED_NAME, or are missing",
        "allowed_exclusion_reasons": list(ALLOWED_DECLARATION_EXCLUSIONS),
        "role": "the external subset of the dump's DOCTYPE, and the internal subset of the extract's DOCTYPE",
    },
    "xml": {
        "parser": "xml.parsers.expat, non-validating, fed in chunks",
        "root_element": "dblp",
        "accepted_doctype_system_ids": ["dblp.dtd", "dblp-2023-06-28.dtd"],
        "internal_subset_allowed_in_dump": False,
        "external_resources": "only the tracked declarations file, as the external subset; every other reference is rejected; no network",
        "entity_declarations_accepted": "internal general entities only; a parameter, external or unparsed entity declaration is rejected",
    },
    "bounds": {
        "whole_compressed_file": True,
        "max_compressed_bytes": 1107081001,
        "max_decompressed_bytes": 12 * GIB,
        "wall_clock_seconds": 1800,
        "wall_clock_scope": "from opening the dump: sha256 verification, scan and publication commit",
        "address_space_bytes": 512 * MIB,
        "read_chunk_bytes": 64 * KIB,
        "hash_chunk_bytes": MIB,
        "max_buffered_record_bytes": 12 * MIB,
        "oversize_tail_keep_bytes": 64 * KIB,
        "max_measurement_bytes": MIB,
        "native_long_bytes_required": NATIVE_LONG_BYTES_REQUIRED,
        "native_long_note": "expat byte offsets above 4 GiB need a 64-bit C long (LP64); the pass refuses before the dump is opened otherwise; checked as struct.calcsize('l'), the size of a native C long",
    },
    "stopping_rule": {
        "bounded_stops": list(BOUNDED_STOPS),
        "failure_stops": list(FAILURE_STOPS),
        "bounded_stops_publish": True,
        "failure_publishes": "no sample bundle and no extract; at most one measurement record labelled FAILED",
        "compressed_limit_note": "the compressed bound is the whole file, so a stop with every compressed byte delivered is classified by the decompressor: EOF or DECODE_ERROR",
        "reproducibility": "outputs are a function of the dump bytes and this policy only",
        "incomplete_record": "a record cut off by a bounded stop is not completed, not counted and not retained",
    },
    "counts": {
        "per_tag": "completed top-level records per tag, split into authored (at least one direct <author>), editor_only (no direct <author>, at least one direct <editor>) and neither",
        "authored_article_with_journal": AUTHORED_ARTICLE_JOURNAL_RULE,
        "shape_records": "completed records exhibiting each targeted shape",
        "scope_label": {"eof": LABEL_WHOLE, "not_eof": LABEL_PARTIAL, "failed": LABEL_FAILED},
        "gzip_check": "performed only when EOF is reached: Python's gzip module verifies the CRC-32 and ISIZE trailer of every member as its end is read, and reports EOF only after the last member; a trailer failure in any member is MEMBER_CHECK_FAILED, EOF is then not reached, and the stop is DECODE_ERROR",
    },
    "sample": {
        "label": LABEL_SAMPLE,
        "types": list(SAMPLE_TYPES),
        "per_type_quota": 5,
        "targeted_shapes": [{"id": shape, "rule": rule} for shape, rule in SHAPES],
        "per_shape_quota": 3,
        "admission": "in stream order, a completed record is offered when its type slot or one of its shape slots is open; if admitted it fills its open type slot and every open shape slot it exhibits",
        "max_record_bytes": 64 * KIB,
        "record_bytes_budget": 2621440 - 256 * KIB - KIB,
        "record_bytes_accounting": "record bytes plus one LF separator",
        "not_admitted": "a record above max_record_bytes or one that does not fit the remaining record budget is skipped and counted, and its slots stay open",
        "max_bundle_bytes": 2621440,
        "bundle_files": [BUNDLE_NAME, INDEX_NAME],
        "bundle_form": "the dump's XML declaration, then <dblp>, then each record verbatim followed by LF, then </dblp>; no DOCTYPE (the declarations stay separate)",
        "verbatim": "raw decompressed bytes from the start of the start tag to the end of the end tag; no entity expansion, no re-serialization",
        "per_record": ["dump_offset (decompressed byte offset)", "tag", "key", "sha256 of the record bytes", "reasons"],
    },
    "extract": {
        "label": LABEL_SAMPLE,
        "quota_types": list(QUOTA_TYPES),
        "provisional_types": ["data"],
        "k_max": 10000,
        "share_bytes": 12 * MIB,
        "share_accounting": "record bytes plus one LF separator",
        "fit_rule": "within its share a type takes records in stream order; its first record that does not fit the remaining share closes that type only; later records of a closed type, or of a type at k_max, are skipped and counted",
        "max_extract_bytes": 96 * MIB,
        "max_extract_bytes_scope": "the whole file, wrapper included; checked before writing, and exceeding it is OUTPUT_LIMIT",
        "order": "stream order, by decompressed byte offset",
        "wrapper": "the dump's XML declaration verbatim, LF, '<!DOCTYPE dblp [' LF, the declarations file bytes, ']>' LF, '<dblp>' LF, each record verbatim followed by LF, '</dblp>' LF",
        "copy": "byte for byte",
    },
    "recut": {
        "reads": "only the derived extract and the pass measurement, never the dump",
        "selection": "the first k records of each selected type, in extract order",
        "k_range": [1, 10000],
        "default_types": list(H2_ACCEPTED_TYPES),
        "allowed_types": list(QUOTA_TYPES),
        "type_rule": "the types H2 finally accepts; data only if H2 is re-issued to accept it",
        "max_output_bytes": 30 * MIB,
        "over_limit": "refuse; never truncate",
        "wrapper": "the extract's prolog through the <dblp> start tag, copied byte for byte, LF, the selected records verbatim each followed by LF, '</dblp>' LF",
    },
    "subset_export": {
        "reads": "only the raw-shape bundle, its index, the pass measurement and the declarations file",
        "location": SUBSET_DIR,
        "max_records": 40,
        "max_total_bytes": 128 * KIB,
        "max_part_bytes": 64 * KIB,
        "max_sidecar_bytes": 64 * KIB,
        "samples_tree_max_total_bytes": 512 * KIB,
        "selection_steps": [
            "1 types: for each type in sample-type order, the first bundle record of that type (stream order)",
            "2 shapes: for each targeted shape in policy order not yet covered by a chosen record, the first bundle record exhibiting it",
            "3 data: every bundle record of type data, in stream order",
            "4 fill: rounds 2 to 5; in each round, for each type in sample-type order, that type's next bundle record",
        ],
        "precedence": "earlier steps win; within a step the stated order wins; a candidate that would break a cap is skipped and the next candidate of the same step is tried; the record cap ends the selection",
        "part_packing": "chosen records in stream order, packed in that order into parts; a new part starts when the next record would push the current part above max_part_bytes",
        "part_form": "the dump's XML declaration, LF, <dblp>, LF, records verbatim each followed by LF, </dblp>, LF; the declarations file is separate",
        "sidecar": "policy, dump, DTD and declarations sha256, per-record dump offset, tag, key, sha256, part offset and length, reasons, labels",
    },
    "reporting": {
        "authored_article_with_journal": AUTHORED_ARTICLE_JOURNAL_RULE,
        "data_records": "for every data record in the bundle: key, record attributes, the values of author, editor, title, year, ee, url, publisher and note, and every other child name with its count",
        "writes": "nothing",
    },
    "outputs": {
        "default_output_dir": DEFAULT_OUTPUT_DIR,
        "files": list(RESULT_NAMES),
        "publication": "all-or-nothing: every output is staged create-exclusive, then hard-linked to its final name, measurement last; on any failure this execution's staged and linked files are removed and only the failure record is written",
        "refused_locations": ["datasets/cache/dblp (the acquisition cache)"],
        "existing_result": "any existing result, failure record or attempt marker refuses the execution",
        "attempt_marker": "a create-exclusive attempt-started record written immediately before the dump is opened, after every pre-open refusal check; it is never removed and it is recorded in the measurement",
    },
}


# ----------------------------------------------------------------------------------------------------------
# Record scanner: expat wiring, a bounded raw-byte buffer and verbatim record boundaries
# ----------------------------------------------------------------------------------------------------------


class _BoundedStop(Exception):
    def __init__(self, reason: str):
        super().__init__(reason)
        self.reason = reason


class _Abort(Exception):
    def __init__(self, reason: str, detail: str = ""):
        super().__init__(f"{reason}: {detail}")
        self.reason = reason
        self.detail = detail


class RawRecord:
    __slots__ = ("tag", "key", "attrs", "start", "end", "children", "authors", "editors", "has_journal", "ee", "shapes", "title_start", "oversize")

    def __init__(self, tag: str, attrs: dict, start: int):
        self.tag = tag
        self.key = attrs.get("key")
        self.attrs = dict(attrs)
        self.start = start
        self.end = -1
        self.children = 0
        self.authors = 0
        self.editors = 0
        self.has_journal = False
        self.ee = 0
        self.shapes: set[str] = set()
        self.title_start = -1
        self.oversize = False
        if "cdate" in attrs:
            self.shapes.add("cdate")
        if "rel" in attrs:
            self.shapes.add("rel")


def start_tag_end(buf: Any, i: int) -> int:
    """Index of the '>' that closes the start tag beginning at buf[i] ('<'). Quote-aware; '<' never occurs in a value."""
    pos = i + 1
    while True:
        gt = buf.find(b">", pos)
        if gt < 0:
            raise _Abort("INTERNAL_ERROR", "a start tag is not buffered")
        first = -1
        for quote in (b'"', b"'"):
            q = buf.find(quote, pos, gt)
            if q >= 0 and (first < 0 or q < first):
                first = q
        if first < 0:
            return gt
        close = buf.find(buf[first:first + 1], first + 1)
        if close < 0:
            raise _Abort("INTERNAL_ERROR", "an attribute value is not buffered")
        pos = close + 1


def has_entity_reference(buf: Any, start: int, end: int) -> bool:
    pos = buf.find(b"&", start, end)
    while pos >= 0:
        if pos + 1 < end and buf[pos + 1] != 0x23:  # not '#'
            semi = buf.find(b";", pos + 1, min(end, pos + 256))
            if semi > pos + 1 and bytes(buf[pos + 1:semi]) not in PREDEFINED_B:
                return True
        pos = buf.find(b"&", pos + 1, end)
    return False


class RecordScanner:
    """Turns expat events into completed top-level records with exact raw-byte boundaries.

    doctype_mode:
      "dump"      <!DOCTYPE dblp SYSTEM "dblp.dtd">, no internal subset; the declarations are its external subset.
      "internal"  <!DOCTYPE dblp [ ... ]> with no external identifier; nothing external is resolved.
      "foreign"   no DOCTYPE; the declarations are supplied through expat's UseForeignDTD.
    """

    def __init__(
        self,
        *,
        doctype_mode: str,
        declarations: Optional[bytes],
        on_record: Callable[[RawRecord, "RecordScanner"], None],
        root: str = "dblp",
        accepted_system_ids: Iterable[str] = ("dblp.dtd", "dblp-2023-06-28.dtd"),
        max_buffered: int = 12 * MIB,
        tail_keep: int = 64 * KIB,
    ):
        if doctype_mode not in ("dump", "internal", "foreign"):
            raise ValueError(doctype_mode)
        self.mode = doctype_mode
        self.declarations = declarations
        self.on_record = on_record
        self.root = root
        self.accepted = set(accepted_system_ids)
        self.max_buffered = max_buffered
        self.tail_keep = tail_keep
        self.parser = expat.ParserCreate()
        self.buf = bytearray()
        self.base = 0
        self.fed = 0
        self.depth = 0
        self.rec: Optional[RawRecord] = None
        self.in_title = False
        self.last_end = 0
        self.root_seen = False
        self.root_start = -1
        self.root_closed = False
        self.xml_declaration: Optional[bytes] = None
        self.declared_encoding: Optional[str] = None
        self.doctype_system_id: Optional[str] = None
        self.doctype_seen = False
        self.loaded = False
        p = self.parser
        p.SetParamEntityParsing(expat.XML_PARAM_ENTITY_PARSING_ALWAYS if doctype_mode != "internal" else expat.XML_PARAM_ENTITY_PARSING_NEVER)
        if doctype_mode == "foreign":
            p.UseForeignDTD(True)
        p.XmlDeclHandler = self._on_xml_decl
        p.StartDoctypeDeclHandler = self._on_doctype
        p.ExternalEntityRefHandler = self._on_external
        p.EntityDeclHandler = self._on_entity_decl
        p.SkippedEntityHandler = self._on_skipped
        p.StartElementHandler = self._on_start
        p.EndElementHandler = self._on_end

    # --- positions
    def local(self, index: int) -> Optional[int]:
        i = index - self.base
        return i if 0 <= i <= len(self.buf) else None

    def raw(self, start: int, end: int) -> Optional[bytes]:
        s, e = self.local(start), self.local(end)
        if s is None or e is None:
            return None
        return bytes(self.buf[s:e])

    # --- feeding
    def feed(self, data: bytes, final: bool = False) -> None:
        if data:
            self.buf += data
            self.fed += len(data)
        self.parser.Parse(data, final)
        self._trim()

    def _trim(self) -> None:
        rec = self.rec
        if rec is not None:
            keep = rec.start
            if not rec.oversize and self.fed - keep > self.max_buffered:
                rec.oversize = True
            if rec.oversize:
                keep = max(keep, self.fed - self.tail_keep)
        else:
            keep = self.last_end
        if keep > self.base:
            del self.buf[: keep - self.base]
            self.base = keep

    # --- prolog, DOCTYPE and entities
    def _on_xml_decl(self, version: Any, encoding: Optional[str], standalone: int) -> None:
        if self.loaded or self.xml_declaration is not None or self.root_seen:
            return
        self.declared_encoding = encoding
        if self.parser.CurrentByteIndex == 0 and self.base == 0 and self.buf.startswith(b"<?xml"):
            end = self.buf.find(b"?>")
            if end > 0:
                self.xml_declaration = bytes(self.buf[: end + 2])

    def _on_doctype(self, name: str, system_id: Optional[str], public_id: Optional[str], has_internal: int) -> None:
        if self.doctype_seen or name != self.root:
            raise _Abort("EXTERNAL_RESOURCE_REJECTED", "unexpected DOCTYPE")
        self.doctype_seen = True
        if self.mode == "dump":
            if has_internal:
                raise _Abort("EXTERNAL_RESOURCE_REJECTED", "an internal DTD subset is not accepted in the dump")
            if public_id is not None or system_id not in self.accepted:
                raise _Abort("EXTERNAL_RESOURCE_REJECTED", "the DOCTYPE reference is not the expected local DTD name")
            self.doctype_system_id = system_id
        elif self.mode == "internal":
            if system_id is not None or public_id is not None or not has_internal:
                raise _Abort("EXTERNAL_RESOURCE_REJECTED", "the DOCTYPE must be an internal subset without an external identifier")
        else:
            raise _Abort("EXTERNAL_RESOURCE_REJECTED", "a DOCTYPE is not accepted in this file")

    def _on_external(self, context: Optional[str], base: Optional[str], system_id: Optional[str], public_id: Optional[str]) -> int:
        allowed = False  # "internal" mode resolves nothing; a public identifier is never resolved
        if self.mode == "dump":
            allowed = context is None and public_id is None and not self.loaded and system_id == self.doctype_system_id and system_id is not None
        elif self.mode == "foreign":
            allowed = context is None and public_id is None and system_id is None and not self.loaded
        if not allowed or self.declarations is None:
            raise _Abort("EXTERNAL_RESOURCE_REJECTED", "external resource reference rejected")
        self.loaded = True  # set first, so a nested reference is rejected
        sub = self.parser.ExternalEntityParserCreate(context)
        sub.Parse(self.declarations, True)
        return 1

    def _on_entity_decl(self, name, is_parameter, value, base, system_id, public_id, notation) -> None:
        if is_parameter or value is None or system_id is not None or public_id is not None or notation is not None:
            raise _Abort("EXTERNAL_RESOURCE_REJECTED", f"entity declaration {name!r} is not an internal general entity")
        if "<" in value or "&" in value:
            raise _Abort("EXTERNAL_RESOURCE_REJECTED", f"entity {name!r} holds markup or a reference")

    def _on_skipped(self, name: str, is_parameter: int) -> None:
        raise _Abort("PARSE_ERROR", f"entity reference {name!r} is not declared")

    # --- elements
    def _on_start(self, name: str, attrs: dict) -> None:
        self.depth += 1
        d = self.depth
        if d == 2:
            self.rec = RawRecord(name, attrs, self.parser.CurrentByteIndex)
            self.in_title = False
            return
        if d == 1:
            if name != self.root or self.root_seen:
                raise _Abort("PARSE_ERROR", "unexpected root element")
            self.root_seen = True
            self.root_start = self.parser.CurrentByteIndex
            return
        rec = self.rec
        if rec is None:
            return
        rec.children += 1
        if d == 3:
            if name == "author":
                rec.authors += 1
                if "orcid" in attrs:
                    rec.shapes.add("author_orcid_attribute")
            elif name == "editor":
                rec.editors += 1
                rec.shapes.add("editor")
            elif name == "title":
                rec.title_start = self.parser.CurrentByteIndex
                self.in_title = True
            elif name == "ee":
                rec.ee += 1
                if "type" in attrs:
                    rec.shapes.add("several_ee_or_ee_type_attribute")
            elif name == "journal":
                rec.has_journal = True
                rec.shapes.add("journal")
            elif name in ("crossref", "rel", "cdate"):
                rec.shapes.add(name)
        elif self.in_title and name in TITLE_MARKUP:
            rec.shapes.add("title_markup_" + name)

    def _on_end(self, name: str) -> None:
        d = self.depth
        self.depth -= 1
        if d == 3:
            rec = self.rec
            if rec is None:
                return
            index = self.parser.CurrentByteIndex
            if name == "title" and self.in_title:
                self.in_title = False
                ts, e = self.local(rec.title_start), self.local(index)
                if ts is not None and e is not None:
                    gt = start_tag_end(self.buf, ts)
                    if self.buf[gt - 1] != 0x2F and gt < e:  # not <title/>
                        if self.buf.find(b"\n", gt, e) >= 0 or self.buf.find(b"\r", gt, e) >= 0:
                            rec.shapes.add("multiline_title")
            elif name in ("author", "editor"):
                e = self.local(index)
                if e is not None and e >= 5:
                    tail = self.buf[e - 5:e]
                    if tail[0] == 0x20 and tail[1:].isdigit():
                        rec.shapes.add("homonym_number_name")
        elif d == 2:
            rec = self.rec
            self.rec = None
            self.in_title = False
            if rec is None:
                return
            rec.end = self._record_end(rec, self.parser.CurrentByteIndex)
            self.last_end = rec.end
            if rec.ee >= 2:
                rec.shapes.add("several_ee_or_ee_type_attribute")
            if rec.tag == "article" and rec.authors > 0 and rec.has_journal:
                rec.shapes.add("authored_article_with_journal")
            s, e = self.local(rec.start), self.local(rec.end)
            if not rec.oversize and s is not None and e is not None and has_entity_reference(self.buf, s, e):
                rec.shapes.add("entity_reference")
            self.on_record(rec, self)
        elif d == 1:
            self.root_closed = True

    def _record_end(self, rec: RawRecord, index: int) -> int:
        """Global offset just past the record: past '/>' for an empty element, else past the end tag's '>'."""
        if rec.children == 0:
            s = self.local(rec.start)
            if s is not None:
                gt = start_tag_end(self.buf, s)
                if self.buf[gt - 1] == 0x2F:  # '/>'
                    end = self.base + gt + 1
                    if end != index:
                        raise _Abort("INTERNAL_ERROR", "empty-element boundary disagrees with the parser position")
                    return end
        e = self.local(index)
        if e is None or self.buf[e:e + 2] != b"</":
            raise _Abort("INTERNAL_ERROR", "an end tag is not buffered")
        gt = self.buf.find(b">", e)
        if gt < 0:
            raise _Abort("INTERNAL_ERROR", "an end tag is not complete")
        return self.base + gt + 1


def scan_document(data: bytes, *, doctype_mode: str, declarations: Optional[bytes]) -> tuple[list[tuple[RawRecord, bytes]], RecordScanner]:
    """Parse one in-memory document and return every completed top-level record with its verbatim bytes."""
    found: list[tuple[RawRecord, bytes]] = []

    def keep(rec: RawRecord, scanner: RecordScanner) -> None:
        raw = scanner.raw(rec.start, rec.end)
        if raw is None:
            raise _Abort("INTERNAL_ERROR", "record bytes are not buffered")
        found.append((rec, raw))

    scanner = RecordScanner(doctype_mode=doctype_mode, declarations=declarations, on_record=keep, max_buffered=len(data) + 1)
    try:
        scanner.feed(data, final=True)
    except _Abort as abort:
        raise Refusal(f"{abort.reason}: {abort.detail}")
    except expat.ExpatError as error:
        raise Refusal(f"PARSE_ERROR: {expat.ErrorString(error.code)} at line {error.lineno}")
    if not scanner.root_closed:
        raise Refusal("PARSE_ERROR: the root element is not closed")
    return found, scanner


# ----------------------------------------------------------------------------------------------------------
# The pass sink: counts, the raw-shape sample and the type-quota extract
# ----------------------------------------------------------------------------------------------------------


class PassSink:
    def __init__(self, policy: dict):
        sample, extract = policy["sample"], policy["extract"]
        self.sample_types = tuple(sample["types"])
        self.type_quota = sample["per_type_quota"]
        self.shape_quota = sample["per_shape_quota"]
        self.sample_max_record = sample["max_record_bytes"]
        self.sample_budget = sample["record_bytes_budget"]
        self.quota_types = tuple(extract["quota_types"])
        self.k_max = extract["k_max"]
        self.share = extract["share_bytes"]
        # counts
        self.total = 0
        self.by_tag: dict[str, dict[str, int]] = {}
        self.authored_article_with_journal = 0
        self.shape_records = {shape: 0 for shape in SHAPE_IDS}
        self.oversize_records = 0
        # sample
        self.sample: list[dict] = []
        self.sample_type_count = {t: 0 for t in self.sample_types}
        self.sample_shape_count = {shape: 0 for shape in SHAPE_IDS}
        self.sample_bytes = 0
        self.sample_skipped = {"RECORD_TOO_LARGE": 0, "BUNDLE_BUDGET": 0}
        # extract
        self.extract: dict[str, list[tuple[int, bytes]]] = {t: [] for t in self.quota_types}
        self.share_used = {t: 0 for t in self.quota_types}
        self.status = {t: "OPEN" for t in self.quota_types}
        self.closed_by: dict[str, dict] = {}
        self.skipped_after_close = {t: 0 for t in self.quota_types}
        self.skipped_after_k_max = {t: 0 for t in self.quota_types}

    def __call__(self, rec: RawRecord, scanner: RecordScanner) -> None:
        tag = rec.tag
        self.total += 1
        counts = self.by_tag.setdefault(tag, {"records": 0, "authored": 0, "editor_only": 0, "neither": 0})
        counts["records"] += 1
        if rec.authors:
            counts["authored"] += 1
        elif rec.editors:
            counts["editor_only"] += 1
        else:
            counts["neither"] += 1
        if tag == "article" and rec.authors and rec.has_journal:
            self.authored_article_with_journal += 1
        for shape in rec.shapes:
            self.shape_records[shape] += 1
        if rec.oversize:
            self.oversize_records += 1
        size = rec.end - rec.start
        type_open = tag in self.sample_type_count and self.sample_type_count[tag] < self.type_quota
        open_shapes = [shape for shape in SHAPE_IDS if shape in rec.shapes and self.sample_shape_count[shape] < self.shape_quota]
        want_sample = type_open or bool(open_shapes)
        want_extract = tag in self.status and self.status[tag] == "OPEN"
        if tag in self.status and not want_extract:
            if self.status[tag] == "CLOSED_BY_FIT":
                self.skipped_after_close[tag] += 1
            else:
                self.skipped_after_k_max[tag] += 1
        if not (want_sample or want_extract):
            return
        raw = None if rec.oversize else scanner.raw(rec.start, rec.end)
        if want_sample:
            if raw is None or len(raw) > self.sample_max_record:
                self.sample_skipped["RECORD_TOO_LARGE"] += 1
            elif self.sample_bytes + len(raw) + 1 > self.sample_budget:
                self.sample_skipped["BUNDLE_BUDGET"] += 1
            else:
                reasons = []
                if type_open:
                    self.sample_type_count[tag] += 1
                    reasons.append(f"type:{tag}")
                for shape in open_shapes:
                    self.sample_shape_count[shape] += 1
                    reasons.append(f"shape:{shape}")
                self.sample_bytes += len(raw) + 1
                self.sample.append({"rec": rec, "raw": raw, "reasons": reasons})
        if want_extract:
            need = size + 1
            if raw is None or self.share_used[tag] + need > self.share:
                self.status[tag] = "CLOSED_BY_FIT"
                self.closed_by[tag] = {
                    "dump_offset": rec.start,
                    "record_bytes": size,
                    "share_used_bytes": self.share_used[tag],
                    "records_before_close": len(self.extract[tag]),
                    "key": rec.key,
                }
            else:
                self.extract[tag].append((rec.start, raw))
                self.share_used[tag] += need
                if len(self.extract[tag]) >= self.k_max:
                    self.status[tag] = "FULL_K_MAX"


# ----------------------------------------------------------------------------------------------------------
# The stream
# ----------------------------------------------------------------------------------------------------------


class ScanOutcome:
    def __init__(self) -> None:
        self.stop_reason = ""
        self.detail = ""
        self.scanner: Optional[RecordScanner] = None
        self.sink: Optional[PassSink] = None
        self.compressed_delivered = 0
        self.decompressed_delivered = 0
        self.input_size: Optional[int] = None
        self.observed_sha256: Optional[str] = None
        self.sha256_matched = False
        self.hash_seconds = 0.0
        self.duration = 0.0
        self.eof_reached = False
        self.gzip_check = "NOT_PERFORMED_EOF_NOT_REACHED"

    @property
    def ok(self) -> bool:
        return self.stop_reason in BOUNDED_STOPS


def _check_clock(clock: Callable[[], float], start: float, limit: float) -> None:
    if clock() - start > limit:
        raise _Abort("WALL_CLOCK_ABORT", f"more than {limit} seconds elapsed")


def run_stream(
    policy: dict,
    gz_path: Path,
    declarations: bytes,
    *,
    clock: Callable[[], float] = time.monotonic,
    start: Optional[float] = None,
    opener: Callable[..., Any] = open,
) -> ScanOutcome:
    """Verify the dump, then stream it once. Failing to open raises Refusal; anything after the open is a stop reason."""
    outcome = ScanOutcome()
    bounds, source = policy["bounds"], policy["source"]
    start = clock() if start is None else start
    sink = PassSink(policy)
    scanner = RecordScanner(
        doctype_mode="dump",
        declarations=declarations,
        on_record=sink,
        root=policy["xml"]["root_element"],
        accepted_system_ids=policy["xml"]["accepted_doctype_system_ids"],
        max_buffered=bounds["max_buffered_record_bytes"],
        tail_keep=bounds["oversize_tail_keep_bytes"],
    )
    outcome.scanner, outcome.sink = scanner, sink
    comp: Optional[LimitedReader] = None
    dec: Optional[LimitedReader] = None
    try:
        handle = opener(gz_path, "rb")
    except OSError as error:
        raise Refusal(f"the input could not be opened: {error}")
    wall = bounds["wall_clock_seconds"]
    try:
        try:
            outcome.input_size = os.fstat(handle.fileno()).st_size
        except (AttributeError, OSError, ValueError):
            outcome.input_size = None
        expected_size = source.get("byte_size_recorded_in_manifest")
        if outcome.input_size is None:
            raise Refusal("the input size could not be observed")
        if expected_size is not None and outcome.input_size != expected_size:
            raise Refusal(f"input size {outcome.input_size} differs from the manifest value {expected_size}")
        # 1. the manifest sha256 of the whole compressed file, before any byte is parsed
        hasher = hashlib.sha256()
        hash_limit = LimitedReader(handle, outcome.input_size)
        hash_start = clock()
        while True:
            _check_clock(clock, start, wall)
            block = hash_limit.read(bounds["hash_chunk_bytes"])
            if not block:
                break
            hasher.update(block)
        outcome.hash_seconds = clock() - hash_start
        outcome.observed_sha256 = hasher.hexdigest()
        if hash_limit.delivered != outcome.input_size:
            raise Refusal("the input ended before its observed size while hashing")
        expected_sha = source.get("sha256_recorded_in_manifest")
        if expected_sha and outcome.observed_sha256 != expected_sha:
            raise Refusal("the input sha256 differs from the manifest value")
        outcome.sha256_matched = bool(expected_sha)
        handle.seek(0)
        # 2. the stream
        comp = LimitedReader(handle, bounds["max_compressed_bytes"])
        gz = gzip.GzipFile(fileobj=comp, mode="rb")  # type: ignore[call-overload]
        dec = LimitedReader(gz, bounds["max_decompressed_bytes"], prefer_read1=True)
        chunk = bounds["read_chunk_bytes"]

        def compressed_bound_hit() -> bool:
            return comp.exhausted and comp.delivered < outcome.input_size

        while True:
            _check_clock(clock, start, wall)
            if dec.remaining() <= 0:
                raise _BoundedStop("DECOMPRESSED_BYTES_LIMIT")
            try:
                data = dec.read(chunk)
            except gzip.BadGzipFile as error:
                if compressed_bound_hit():
                    raise _BoundedStop("COMPRESSED_BYTES_LIMIT")
                text = str(error)
                if "CRC check failed" in text or "Incorrect length" in text:
                    outcome.gzip_check = "MEMBER_CHECK_FAILED"
                raise _Abort("DECODE_ERROR", f"BadGzipFile: {text}"[:300])
            except (EOFError, OSError, zlib.error) as error:
                if compressed_bound_hit():
                    raise _BoundedStop("COMPRESSED_BYTES_LIMIT")
                raise _Abort("DECODE_ERROR", type(error).__name__)
            if not data:
                if compressed_bound_hit():
                    raise _BoundedStop("COMPRESSED_BYTES_LIMIT")
                scanner.feed(b"", final=True)
                outcome.eof_reached = True
                outcome.gzip_check = "PASSED"
                raise _BoundedStop("EOF")
            scanner.feed(data)
    except _BoundedStop as stop:
        outcome.stop_reason = stop.reason
    except _Abort as abort:
        outcome.stop_reason, outcome.detail = abort.reason, abort.detail
    except expat.ExpatError as error:
        outcome.stop_reason, outcome.detail = "PARSE_ERROR", f"{expat.ErrorString(error.code)} at line {error.lineno}"
    except MemoryError:
        outcome.stop_reason, outcome.detail = "MEMORY_ABORT", "MemoryError"
    except Refusal as refusal:  # after the open: the execution is consumed, so it is a recorded failure
        outcome.stop_reason, outcome.detail = "INPUT_REFUSED", str(refusal)
    except Exception as error:  # never a traceback after the dump was opened
        outcome.stop_reason, outcome.detail = "INTERNAL_ERROR", f"{type(error).__name__}: {error}"[:300]
    finally:
        if hasattr(handle, "close"):
            handle.close()
    if outcome.stop_reason == "EOF" and not scanner.root_closed:
        outcome.stop_reason, outcome.detail = "PARSE_ERROR", "EOF before the root element closed"
        outcome.eof_reached = False
    outcome.compressed_delivered = comp.delivered if comp else 0
    outcome.decompressed_delivered = dec.delivered if dec else 0
    outcome.duration = clock() - start
    return outcome


# ----------------------------------------------------------------------------------------------------------
# Outputs
# ----------------------------------------------------------------------------------------------------------


def sha256_hex(data: bytes) -> str:
    return hashlib.sha256(data).hexdigest()


def bundle_prefix(xml_declaration: Optional[bytes]) -> bytes:
    return (xml_declaration + b"\n" if xml_declaration else b"") + b"<dblp>\n"


BUNDLE_SUFFIX = b"</dblp>\n"


def extract_prefix(xml_declaration: Optional[bytes], declarations: bytes) -> bytes:
    return (xml_declaration + b"\n" if xml_declaration else b"") + b"<!DOCTYPE dblp [\n" + declarations + b"]>\n<dblp>\n"


def build_bundle(sink: PassSink, scanner: RecordScanner) -> tuple[bytes, list[dict]]:
    parts = [bundle_prefix(scanner.xml_declaration)]
    offset = len(parts[0])
    index = []
    for item in sink.sample:
        rec, raw = item["rec"], item["raw"]
        index.append(
            {
                "bundle_offset": offset,
                "bytes": len(raw),
                "dump_offset": rec.start,
                "tag": rec.tag,
                "key": rec.key,
                "attributes": dict(sorted(rec.attrs.items())),
                "sha256": sha256_hex(raw),
                "reasons": item["reasons"],
                "shapes": sorted(rec.shapes, key=SHAPE_IDS.index),
                "author_count": rec.authors,
                "editor_count": rec.editors,
                "has_journal": rec.has_journal,
            }
        )
        parts.append(raw)
        parts.append(b"\n")
        offset += len(raw) + 1
    parts.append(BUNDLE_SUFFIX)
    return b"".join(parts), index


def extract_records(sink: PassSink) -> Iterable[tuple[int, bytes]]:
    return heapq.merge(*(sink.extract[t] for t in sink.quota_types), key=lambda item: item[0])


def extract_size(sink: PassSink, prefix: bytes) -> int:
    return len(prefix) + sum(len(raw) + 1 for t in sink.quota_types for _, raw in sink.extract[t]) + len(BUNDLE_SUFFIX)


def counts_record(policy: dict, outcome: ScanOutcome) -> dict:
    sink = outcome.sink
    assert sink is not None
    scope = LABEL_WHOLE if outcome.eof_reached else (LABEL_PARTIAL if outcome.ok else LABEL_FAILED)
    return {
        "scope": scope,
        "completed_top_level_records": sink.total,
        "by_tag": {tag: sink.by_tag[tag] for tag in sorted(sink.by_tag)},
        "authored_article_with_journal": sink.authored_article_with_journal,
        "authored_article_with_journal_rule": AUTHORED_ARTICLE_JOURNAL_RULE,
        "shape_records": dict(sink.shape_records),
        "records_over_buffer_bound": sink.oversize_records,
    }


def extract_summary(policy: dict, sink: PassSink) -> dict:
    return {
        t: {
            "records": len(sink.extract[t]),
            "share_used_bytes": sink.share_used[t],
            "status": sink.status[t],
            "closed_by": sink.closed_by.get(t),
            "skipped_after_close": sink.skipped_after_close[t],
            "skipped_after_k_max": sink.skipped_after_k_max[t],
        }
        for t in sink.quota_types
    }


def measurement_base(policy: dict, outcome: ScanOutcome) -> dict:
    scanner, sink = outcome.scanner, outcome.sink
    assert scanner is not None and sink is not None
    shapes_status = {}
    for shape in SHAPE_IDS:
        in_stream = sink.shape_records[shape]
        shapes_status[shape] = {
            "records_in_bytes_read": in_stream,
            "in_sample": sink.sample_shape_count[shape],
            "status": "FOUND" if in_stream else ("NOT_FOUND_IN_WHOLE_STREAM" if outcome.eof_reached else "NOT_FOUND_IN_BYTES_READ (not evidence of absence)"),
        }
    try:
        peak = v1.resource.getrusage(v1.resource.RUSAGE_SELF).ru_maxrss if v1.resource else None
    except (AttributeError, OSError, ValueError):
        peak = None
    return {
        "schema": "dblp-raw-shape-pass-measurement-v1",
        "policy_version": policy["policy_version"],
        "release": policy["release"],
        "stop_reason": outcome.stop_reason,
        "stop_detail": outcome.detail,
        "stop_kind": "BOUNDED" if outcome.ok else "FAILURE",
        "eof_reached": outcome.eof_reached,
        "gzip_whole_stream_check": {
            "performed": outcome.eof_reached and outcome.gzip_check == "PASSED",
            "result": outcome.gzip_check,
            "method": policy["counts"]["gzip_check"],
        },
        "dump_sha256": {
            "expected": policy["source"]["sha256_recorded_in_manifest"],
            "observed": outcome.observed_sha256,
            "matched": outcome.sha256_matched,
        },
        "bytes": {
            "input_file_size_observed": outcome.input_size,
            "compressed_delivered_by_wrapped_reads": outcome.compressed_delivered,
            "decompressed_delivered_to_parser": outcome.decompressed_delivered,
        },
        "seconds": {"total": round(outcome.duration, 3), "sha256_verification": round(outcome.hash_seconds, 3)},
        "peak_rss_kib": peak,
        "xml": {
            "declaration": scanner.xml_declaration.decode("ascii", "replace") if scanner.xml_declaration else None,
            "declared_encoding": scanner.declared_encoding,
            "doctype_system_id": scanner.doctype_system_id,
            "declarations_loaded": scanner.loaded,
        },
        "counts": counts_record(policy, outcome),
        "shapes": shapes_status,
        "sample": {
            "label": LABEL_SAMPLE,
            "records": len(sink.sample),
            "per_type": dict(sink.sample_type_count),
            "per_shape": dict(sink.sample_shape_count),
            "skipped": dict(sink.sample_skipped),
            "data_records": sum(1 for item in sink.sample if item["rec"].tag == "data"),
            "authored_article_with_journal": sum(1 for item in sink.sample if "authored_article_with_journal" in item["rec"].shapes),
        },
        "extract": {"label": LABEL_SAMPLE, "per_type": extract_summary(policy, sink)},
    }


class OutputLimitError(Exception):
    pass


def implementation_identity(policy_sha: Optional[str], declarations: bytes, script: Path) -> dict:
    return {
        "script_sha256": sha256_hex(script.read_bytes()),
        "policy_file_sha256": policy_sha,
        "declarations_sha256": sha256_hex(declarations),
        "imported_sample_dblp_py_sha256": sha256_hex(Path(v1.__file__).read_bytes()),
        "imported_derive_dblp_declarations_py_sha256": sha256_hex(Path(decl.__file__).read_bytes()),
        "python": sys.version.split()[0],
        "python_implementation": platform.python_implementation(),
        "parser": "xml.parsers.expat (pyexpat)",
        "parser_library_version": expat.EXPAT_VERSION,
        "platform": platform.platform(),
    }


def read_policy_file(repo_root: Path, policy: dict) -> str:
    text = (repo_root / POLICY_RELATIVE_PATH).read_bytes()
    if json.loads(text) != policy:
        raise Refusal("the policy file differs from the policy constants in this script")
    return sha256_hex(text)


def read_declarations(policy: dict, path: Path) -> bytes:
    limit = policy["declarations"]["max_read_bytes"]
    with open(path, "rb") as stream:
        data = stream.read(limit + 1)
    if len(data) > limit:
        raise Refusal("the declarations file is larger than its read bound")
    try:
        text = data.decode("ascii")
    except UnicodeDecodeError:
        raise Refusal("the declarations file is not ASCII")
    try:
        decl.parse_declarations(text, strict=True)
    except decl.DeclarationsRefused as error:
        raise Refusal(f"the declarations file fails the J01 entity-table rules: {error}")
    expected = policy["declarations"].get("dtd_sha256")
    if expected and f"Source DTD SHA-256: {expected};" not in text:
        raise Refusal("the declarations file header does not name the expected DTD sha256")
    excluded = declarations_exclusions(text)
    blocking = {reason: count for reason, count in excluded.items() if count and reason not in ALLOWED_DECLARATION_EXCLUSIONS}
    if blocking:
        raise Refusal(
            "the declarations derivation excluded general entities that the dump could use ("
            + ", ".join(f"{reason}={count}" for reason, count in blocking.items())
            + "); the dump is not opened"
        )
    return data


def declarations_exclusions(text: str) -> dict[str, int]:
    """The excluded-by-reason counts recorded in the declarations header; every reason must be present exactly once."""
    marker = "Excluded by reason: "
    lines = [line for line in text.splitlines() if line.startswith("<!-- Entities: ") and marker in line]
    if len(lines) != 1:
        raise Refusal("the declarations header does not record its excluded-by-reason counts")
    body = lines[0].split(marker, 1)[1]
    if not body.endswith(". -->"):
        raise Refusal("the declarations header's excluded-by-reason counts are malformed")
    counts: dict[str, int] = {}
    for item in body[: -len(". -->")].split(", "):
        reason, _, value = item.partition("=")
        if reason not in decl.EXCLUSION_REASONS or reason in counts or not value.isdigit():
            raise Refusal("the declarations header's excluded-by-reason counts are malformed")
        counts[reason] = int(value)
    if set(counts) != set(decl.EXCLUSION_REASONS):
        raise Refusal("the declarations header does not record every exclusion reason")
    return counts


def native_long_bytes() -> int:
    """Size of a native C long: struct's native 'l' code is a C long, as ctypes.c_long is."""
    return struct.calcsize("l")


def write_attempt_marker(output_dir: Path, policy: dict) -> dict:
    """Create-exclusive attempt-started record, written immediately before the dump is opened. Never removed."""
    record = {
        "schema": "dblp-raw-shape-pass-attempt-v1",
        "policy_version": policy["policy_version"],
        "started_at_utc": time.strftime("%Y-%m-%dT%H:%M:%SZ", time.gmtime()),
        "meaning": "the one execution started: the dump is opened next; whatever happens after, this execution is consumed",
    }
    data = v1.canonical_json(record).encode("utf-8")
    descriptor = os.open(output_dir / ATTEMPT_NAME, os.O_WRONLY | os.O_CREAT | os.O_EXCL, 0o600)
    try:
        _write_all(descriptor, [data])
        os.fsync(descriptor)
    finally:
        os.close(descriptor)
    return {"path": ATTEMPT_NAME, "sha256": sha256_hex(data), "started_at_utc": record["started_at_utc"]}


def ensure_output_dir(output_dir: Path) -> None:
    """Create the output directory and prove it is writable BEFORE the dump is opened, leaving no probe behind."""
    output_dir.mkdir(parents=True, exist_ok=True)
    probe = output_dir / PROBE_NAME
    descriptor = os.open(probe, os.O_WRONLY | os.O_CREAT | os.O_EXCL, 0o600)
    try:
        os.write(descriptor, b"x")
    finally:
        os.close(descriptor)
        probe.unlink()


def _write_all(descriptor: int, chunks: Iterable[bytes]) -> tuple[str, int]:
    hasher = hashlib.sha256()
    size = 0
    for chunk in chunks:
        view = memoryview(chunk)
        while view:
            written = os.write(descriptor, view)
            view = view[written:]
        hasher.update(chunk)
        size += len(chunk)
    return hasher.hexdigest(), size


class Publication:
    """All-or-nothing publication: stage create-exclusive, then link to final names, measurement last."""

    def __init__(self, output_dir: Path):
        self.output_dir = output_dir
        self.staged: list[tuple[Path, Path]] = []
        self.linked: list[Path] = []

    def stage(self, name: str, chunks: Iterable[bytes]) -> tuple[str, int]:
        final = self.output_dir / name
        if os.path.lexists(final):
            raise v1.PublishRefused(f"{name} already exists; it is never overwritten")
        partial = self.output_dir / f".{name}.partial"
        descriptor = os.open(partial, os.O_WRONLY | os.O_CREAT | os.O_EXCL, 0o600)
        self.staged.append((partial, final))
        try:
            digest = _write_all(descriptor, chunks)
            os.fsync(descriptor)
        finally:
            os.close(descriptor)
        return digest

    def commit(self) -> None:
        for partial, final in self.staged:
            os.link(partial, final)  # fails if the final name exists
            self.linked.append(final)
        for partial, _ in self.staged:
            try:
                partial.unlink()
            except OSError:
                pass

    def rollback(self) -> None:
        for final in self.linked:
            try:
                final.unlink()
            except OSError:
                pass
        for partial, _ in self.staged:
            try:
                partial.unlink()
            except OSError:
                pass
        self.linked, self.staged = [], []


def run_pass(
    policy: dict,
    *,
    repo_root: Path,
    gz_path: Path,
    declarations_path: Path,
    output_dir: Path,
    clock: Callable[[], float] = time.monotonic,
    limiter: Callable[[int], Any] = v1.apply_address_space_limit,
    check_policy_file: bool = True,
    script_path: Optional[Path] = None,
    out: Any = None,
    err: Any = None,
) -> int:
    out = out or sys.stdout
    err = err or sys.stderr
    failure_path = output_dir / FAILURE_NAME
    try:
        v1.refuse_acquisition_cache(output_dir, repo_root)
        existing = [name for name in RESULT_NAMES if os.path.lexists(output_dir / name)]
        if existing:
            raise Refusal(f"a result record already exists ({', '.join(existing)}); the one execution is not repeated")
        limiter(policy["bounds"]["address_space_bytes"])
        policy_sha = read_policy_file(repo_root, policy) if check_policy_file else sha256_hex(v1.canonical_json(policy).encode())
        declarations = read_declarations(policy, declarations_path)
        if native_long_bytes() != policy["bounds"]["native_long_bytes_required"]:
            raise Refusal(f"a native C long is {native_long_bytes()} bytes, not {policy['bounds']['native_long_bytes_required']} (LP64); expat offsets above 4 GiB would not be exact; the dump is not opened")
        info = implementation_identity(policy_sha, declarations, script_path or Path(__file__).resolve())
        ensure_output_dir(output_dir)
        attempt = write_attempt_marker(output_dir, policy)  # the last step before the dump is opened
        start = clock()
        outcome = run_stream(policy, gz_path, declarations, clock=clock, start=start)
    except (Refusal, OSError, ValueError) as refusal:
        print(f"REFUSED: {refusal}", file=err)
        return EXIT_REFUSED

    def write_failure(reason: str, detail: str) -> int:
        try:
            record = measurement_base(policy, outcome)
        except Exception as error:  # the failure record must still be attempted
            record = {"schema": "dblp-raw-shape-pass-measurement-v1", "policy_version": policy["policy_version"], "measurement_error": f"{type(error).__name__}"}
        record.update(
            stop_reason=reason,
            stop_detail=detail,
            stop_kind="FAILURE",
            outcome=OUTCOME_FAILED,
            label=LABEL_FAILED,
            successful_outputs_published=False,
            implementation=info,
            attempt_marker=attempt,
            recorded_at_utc=time.strftime("%Y-%m-%dT%H:%M:%SZ", time.gmtime()),
        )
        if isinstance(record.get("counts"), dict):
            record["counts"]["scope"] = LABEL_FAILED
        try:
            v1.publish_exclusive(failure_path, v1.canonical_json(record).encode("utf-8"))
        except (v1.PublishRefused, OSError, MemoryError) as error:
            print(f"failure record not written: {error}", file=err)
        print(f"FAILED: stop_reason={reason} {detail}; the dump was opened, so this execution is consumed; no sample bundle and no extract were published", file=err)
        return EXIT_FAILED

    if not outcome.ok:
        return write_failure(outcome.stop_reason, outcome.detail)
    publication = Publication(output_dir)
    try:
        scanner, sink = outcome.scanner, outcome.sink
        assert scanner is not None and sink is not None
        sample_policy, extract_policy, bounds = policy["sample"], policy["extract"], policy["bounds"]
        bundle, index = build_bundle(sink, scanner)
        index_doc = {
            "schema": "dblp-raw-shape-sample-index-v1",
            "policy_version": policy["policy_version"],
            "label": LABEL_SAMPLE,
            "bundle": BUNDLE_NAME,
            "bundle_sha256": sha256_hex(bundle),
            "verbatim": sample_policy["verbatim"],
            "records": index,
        }
        index_bytes = v1.canonical_json(index_doc).encode("utf-8")
        if len(bundle) + len(index_bytes) > sample_policy["max_bundle_bytes"]:
            raise OutputLimitError(f"bundle {len(bundle)} + index {len(index_bytes)} exceeds {sample_policy['max_bundle_bytes']}")
        prefix = extract_prefix(scanner.xml_declaration, declarations)
        planned = extract_size(sink, prefix)
        if planned > extract_policy["max_extract_bytes"]:
            raise OutputLimitError(f"the extract would be {planned} bytes, above {extract_policy['max_extract_bytes']}")
        for t in sink.quota_types:
            if sink.share_used[t] > extract_policy["share_bytes"] or len(sink.extract[t]) > extract_policy["k_max"]:
                raise OutputLimitError(f"type {t} exceeds its share or k_max")
        bundle_sha, _ = publication.stage(BUNDLE_NAME, [bundle])
        index_sha, _ = publication.stage(INDEX_NAME, [index_bytes])
        extract_sha, extract_bytes = publication.stage(
            EXTRACT_NAME, _chain([prefix], ((raw + b"\n") for _, raw in extract_records(sink)), [BUNDLE_SUFFIX])
        )
        if extract_bytes != planned:
            raise OutputLimitError("the extract size differs from its plan")
        record = measurement_base(policy, outcome)
        record.update(outcome=OUTCOME_PUBLISHED, successful_outputs_published=True, implementation=info, attempt_marker=attempt)
        record["recorded_at_utc"] = time.strftime("%Y-%m-%dT%H:%M:%SZ", time.gmtime())
        record["sample"].update(
            {"bundle": BUNDLE_NAME, "bundle_sha256": bundle_sha, "bundle_bytes": len(bundle), "index": INDEX_NAME, "index_sha256": index_sha, "index_bytes": len(index_bytes)}
        )
        record["extract"].update(
            {"path": EXTRACT_NAME, "sha256": extract_sha, "bytes": extract_bytes, "records": sum(len(v) for v in sink.extract.values()), "prefix_bytes": len(prefix)}
        )
        measurement = v1.canonical_json(record).encode("utf-8")
        if len(measurement) > bounds["max_measurement_bytes"]:
            raise OutputLimitError("the measurement record exceeds its cap")
        publication.stage(MEASUREMENT_NAME, [measurement])
        _check_clock(clock, start, bounds["wall_clock_seconds"])  # the commit happens inside the wall clock
        publication.commit()
    except _Abort as abort:
        publication.rollback()
        return write_failure(abort.reason, abort.detail)
    except OutputLimitError as error:
        publication.rollback()
        return write_failure("OUTPUT_LIMIT", str(error))
    except MemoryError:
        publication.rollback()
        return write_failure("MEMORY_ABORT", "MemoryError during publication")
    except Exception as error:  # output failures included; never a traceback after the dump was opened
        publication.rollback()
        return write_failure("INTERNAL_ERROR", f"output failure: {type(error).__name__}: {error}"[:300])
    counts = record["counts"]
    print(f"outcome={OUTCOME_PUBLISHED} stop_reason={outcome.stop_reason} eof_reached={outcome.eof_reached} gzip_check={outcome.gzip_check}", file=out)
    print(f"counts scope: {counts['scope']}; completed_top_level_records={counts['completed_top_level_records']}", file=out)
    print(f"sample records={len(sink.sample)} sha256={bundle_sha}; extract records={record['extract']['records']} bytes={extract_bytes} sha256={extract_sha}", file=out)
    print(f"authored article records with a journal (bytes read): {counts['authored_article_with_journal']}", file=out)
    return EXIT_OK


def _chain(*iterables: Iterable[bytes]) -> Iterable[bytes]:
    for iterable in iterables:
        yield from iterable


# ----------------------------------------------------------------------------------------------------------
# CLI
# ----------------------------------------------------------------------------------------------------------


def print_plan(policy: dict, out: Any) -> None:
    print("DRY RUN: nothing was read and nothing was written.", file=out)
    print(f"policy {policy['policy_version']} (machine-readable copy: {POLICY_RELATIVE_PATH})", file=out)
    print(v1.canonical_json(policy), end="", file=out)
    print("The sample and the extract are first-in-stream-order, NOT representative. Counts are PARTIAL unless EOF is reached.", file=out)
    print(f"--execute-pass would read {DEFAULT_DECLARATIONS} and {DEFAULT_INPUT} (size and sha256 verified first),", file=out)
    print(f"and write {ATTEMPT_NAME} just before opening the dump, then {', '.join(RESULT_NAMES[:4])} (or only {FAILURE_NAME}) under {DEFAULT_OUTPUT_DIR}/", file=out)
    print("exact command: python3 -B datasets/scripts/scan_dblp_raw_shapes.py --execute-pass", file=out)


def main(
    argv: Optional[list[str]] = None,
    *,
    repo_root: Path = REPO_ROOT,
    policy: Optional[dict] = None,
    check_policy_file: bool = True,
    clock: Callable[[], float] = time.monotonic,
    limiter: Callable[[int], Any] = v1.apply_address_space_limit,
    out: Any = None,
    err: Any = None,
) -> int:
    out = out or sys.stdout
    err = err or sys.stderr
    active = policy if policy is not None else copy.deepcopy(POLICY)
    parser = argparse.ArgumentParser(description=__doc__.splitlines()[0], allow_abbrev=False)
    parser.add_argument("--execute-pass", action="store_true", help="run the one bounded full-stream pass")
    parser.add_argument("--input", default=None)
    parser.add_argument("--declarations", default=None)
    parser.add_argument("--output-dir", default=None)
    try:
        args = parser.parse_args(argv)
    except SystemExit as exit_:
        return EXIT_USAGE if exit_.code else EXIT_OK
    if not args.execute_pass:
        if any(v is not None for v in (args.input, args.declarations, args.output_dir)):
            print("usage: path options need --execute-pass; nothing was done", file=err)
            return EXIT_USAGE
        print_plan(active, out)
        return EXIT_OK
    return run_pass(
        active,
        repo_root=repo_root,
        gz_path=Path(args.input) if args.input else repo_root / DEFAULT_INPUT,
        declarations_path=Path(args.declarations) if args.declarations else repo_root / DEFAULT_DECLARATIONS,
        output_dir=Path(args.output_dir) if args.output_dir else repo_root / DEFAULT_OUTPUT_DIR,
        clock=clock,
        limiter=limiter,
        check_policy_file=check_policy_file,
        out=out,
        err=err,
    )


if __name__ == "__main__":
    sys.exit(main())
