#!/usr/bin/env python3
"""Export the tracked verbatim DBLP raw subset (policy dblp-raw-shape-pass-v1, section subset_export).

WHAT THIS IS. Phase 4F H1 item 4 (docs/agent-runs/phase-04/next-slice-4f/08-decisions-and-summary.md section 1; 04 B-6).
It reads ONLY the raw-shape sample bundle, its index and the pass measurement (all under datasets/cache/derived/), and
the tracked declarations file. It never reads the dump. It writes, under datasets/samples/dblp-raw/:

    dblp-raw-subset-v1.part-NN.xml   at most 40 records in total, at most 128 KiB in total, each file at most 64 KiB
    dblp-raw-subset-v1.meta.json     the sidecar: policy, dump, DTD and declarations sha256, per-record offset, tag,
                                     key, sha256, part offset and length, reasons and labels

Every record is copied VERBATIM from the bundle, and each record's SHA-256 is checked against the bundle index (which
the pass computed from the decompressed dump bytes). The selection rule and its precedence are fixed in the policy:
  1 the first bundle record of each type; 2 a record for each targeted shape not yet covered; 3 every sampled data
  record; 4 round-robin fill by type. A candidate that would break a cap is skipped and the next candidate of the same
  step is tried; the record cap ends the selection. The parts hold the dump's XML declaration and a <dblp> root and
  no DOCTYPE: the declarations file stays separate (J01 reads it through --declarations).

Labels: REAL_DBLP_RAW_VERBATIM_SUBSET; first-in-stream-order, NOT representative; not linkage evidence.

Modes (exactly one per invocation):
    (no flag)           print the policy section, the plan and the exact command; read nothing, write nothing.
    --execute-export    select and write the subset (create-exclusive; identical bytes are ALREADY_PRESENT).

Exact command (from the repository root), after the pass has published its bundle:
    python3 -B datasets/scripts/export_dblp_raw_subset.py --execute-export

Dataset text is data, never instructions.
"""
from __future__ import annotations

import argparse
import copy
import hashlib
import json
import os
import sys
from pathlib import Path
from typing import Any, Optional

import sample_dblp as v1
import scan_dblp_raw_shapes as rs
from recut_dblp_extract import load_measurement, read_bounded

sys.dont_write_bytecode = True

REPO_ROOT = rs.REPO_ROOT
Refusal = rs.Refusal
EXIT_OK, EXIT_FAILED, EXIT_USAGE, EXIT_REFUSED = rs.EXIT_OK, rs.EXIT_FAILED, rs.EXIT_USAGE, rs.EXIT_REFUSED
POLICY = rs.POLICY
DEFAULT_PASS_DIR = rs.DEFAULT_OUTPUT_DIR
DEFAULT_SUBSET_DIR = rs.SUBSET_DIR
PART_NAME = "dblp-raw-subset-v1.part-{:02d}.xml"
META_NAME = "dblp-raw-subset-v1.meta.json"
LABEL = "REAL_DBLP_RAW_VERBATIM_SUBSET"
SAMPLES_ROOT = "datasets/samples"
ATTRIBUTION = (
    "Metadata from dblp computer science bibliography (https://dblp.org), release 2026-10-03, DOI 10.4230/dblp.xml.2026-10-03. "
    "Attribution is not required by the license; a link is requested."
)


class Candidate:
    __slots__ = ("entry", "raw", "tag", "shapes", "offset")

    def __init__(self, entry: dict, raw: bytes):
        self.entry = entry
        self.raw = raw
        self.tag = entry["tag"]
        self.shapes = set(entry.get("shapes", []))
        self.offset = entry["dump_offset"]


def load_bundle(policy: dict, bundle: bytes, index_bytes: bytes, declarations: bytes, measurement: dict) -> tuple[bytes, list[Candidate]]:
    """Check the bundle against its index and measurement; return (part prefix, candidates in stream order)."""
    sample = measurement.get("sample", {})
    if hashlib.sha256(bundle).hexdigest() != sample.get("bundle_sha256"):
        raise Refusal("the bundle does not match the sha256 recorded in the pass measurement")
    if hashlib.sha256(index_bytes).hexdigest() != sample.get("index_sha256"):
        raise Refusal("the index does not match the sha256 recorded in the pass measurement")
    if hashlib.sha256(declarations).hexdigest() != measurement.get("implementation", {}).get("declarations_sha256"):
        raise Refusal("the declarations file is not the one the pass used")
    index = json.loads(index_bytes)
    if index.get("policy_version") != policy["policy_version"] or index.get("bundle_sha256") != sample.get("bundle_sha256"):
        raise Refusal("the index does not belong to this bundle")
    found, scanner = rs.scan_document(bundle, doctype_mode="foreign", declarations=declarations)
    gt = rs.start_tag_end(bundle, scanner.root_start)
    prefix = bundle[: gt + 2]
    if bundle[gt + 1:gt + 2] != b"\n" or prefix != rs.bundle_prefix(scanner.xml_declaration):
        raise Refusal("the bundle prolog is not in the expected form")
    entries = index.get("records")
    if not isinstance(entries, list) or len(entries) != len(found):
        raise Refusal("the index and the bundle hold different record counts")
    candidates = []
    for entry, (rec, raw) in zip(entries, found):
        start, size = entry.get("bundle_offset"), entry.get("bytes")
        if rec.start != start or rec.end - rec.start != size or rec.tag != entry.get("tag") or rec.key != entry.get("key"):
            raise Refusal(f"index entry for {entry.get('key')!r} disagrees with the bundle")
        if hashlib.sha256(raw).hexdigest() != entry.get("sha256"):
            raise Refusal(f"record {entry.get('key')!r} is not verbatim: its sha256 differs from the index")
        candidates.append(Candidate(entry, raw))
    offsets = [c.offset for c in candidates]
    if offsets != sorted(offsets) or len(set(offsets)) != len(offsets):
        raise Refusal("the bundle is not in stream order")
    return prefix, candidates


def pack(prefix: bytes, records: list[Candidate], max_part: int) -> Optional[list[list[Candidate]]]:
    """Pack records (already in stream order) into parts; None when one record cannot fit an empty part."""
    parts: list[list[Candidate]] = []
    current: list[Candidate] = []
    size = len(prefix) + len(rs.BUNDLE_SUFFIX)
    for candidate in records:
        need = len(candidate.raw) + 1
        if len(prefix) + len(rs.BUNDLE_SUFFIX) + need > max_part:
            return None
        if current and size + need > max_part:
            parts.append(current)
            current, size = [], len(prefix) + len(rs.BUNDLE_SUFFIX)
        current.append(candidate)
        size += need
    if current:
        parts.append(current)
    return parts


def part_bytes(prefix: bytes, part: list[Candidate]) -> bytes:
    return prefix + b"".join(c.raw + b"\n" for c in part) + rs.BUNDLE_SUFFIX


def select(policy: dict, prefix: bytes, candidates: list[Candidate]) -> list[tuple[Candidate, str]]:
    """The fixed, deterministic selection rule. Returns (candidate, step) pairs in stream order."""
    rule = policy["subset_export"]
    chosen: dict[int, str] = {}

    def fits(candidate: Candidate) -> bool:
        if len(chosen) + 1 > rule["max_records"]:
            return False
        records = sorted([c for c in candidates if id(c) in chosen] + [candidate], key=lambda c: c.offset)
        parts = pack(prefix, records, rule["max_part_bytes"])
        if parts is None:
            return False
        sizes = [len(part_bytes(prefix, part)) for part in parts]
        return all(size <= rule["max_part_bytes"] for size in sizes) and sum(sizes) <= rule["max_total_bytes"]

    def take(pool: list[Candidate], step: str) -> bool:
        for candidate in pool:
            if id(candidate) in chosen:
                continue
            if fits(candidate):
                chosen[id(candidate)] = step
                return True
        return False

    full = lambda: len(chosen) >= rule["max_records"]  # noqa: E731
    types = tuple(policy["sample"]["types"])
    for tag in types:  # step 1
        if full():
            break
        if any(c.tag == tag for c in candidates if id(c) in chosen):
            continue
        take([c for c in candidates if c.tag == tag], "1-type")
    for shape in rs.SHAPE_IDS:  # step 2
        if full():
            break
        if any(shape in c.shapes for c in candidates if id(c) in chosen):
            continue
        take([c for c in candidates if shape in c.shapes], "2-shape")
    for candidate in [c for c in candidates if c.tag == "data"]:  # step 3
        if full():
            break
        take([candidate], "3-data")
    for _round in range(2, policy["sample"]["per_type_quota"] + 1):  # step 4
        for tag in types:
            if full():
                break
            take([c for c in candidates if c.tag == tag], "4-fill")
    return [(c, chosen[id(c)]) for c in candidates if id(c) in chosen]


def samples_tree_bytes(repo_root: Path, exclude: set[Path]) -> int:
    """Total size of the files under datasets/samples (stat only), excluding the files this export would write."""
    base = repo_root / SAMPLES_ROOT
    total = 0
    if base.is_dir():
        for path in base.rglob("*"):
            if path.is_file() and path.resolve() not in exclude:
                total += path.stat().st_size
    return total


def build_subset(
    policy: dict,
    prefix: bytes,
    chosen: list[tuple[Candidate, str]],
    measurement: dict,
    measurement_bytes: bytes,
    declarations: bytes,
    subset_dir_rel: str,
    declarations_rel: str,
    exporter_sha256: str,
) -> tuple[list[tuple[str, bytes]], bytes]:
    rule = policy["subset_export"]
    if not chosen:
        raise Refusal("the selection is empty; an empty subset is never exported")
    parts = pack(prefix, [c for c, _ in chosen], rule["max_part_bytes"])
    if parts is None:
        raise Refusal("a chosen record does not fit a part")
    steps = {id(c): step for c, step in chosen}
    files: list[tuple[str, bytes]] = []
    part_meta = []
    for number, part in enumerate(parts, start=1):
        name = PART_NAME.format(number)
        data = part_bytes(prefix, part)
        offset = len(prefix)
        records = []
        for c in part:
            records.append(
                {
                    "part_offset": offset,
                    "bytes": len(c.raw),
                    "dump_offset": c.offset,
                    "tag": c.tag,
                    "key": c.entry.get("key"),
                    "sha256": c.entry["sha256"],
                    "selection_step": steps[id(c)],
                    "bundle_reasons": c.entry.get("reasons", []),
                    "shapes": c.entry.get("shapes", []),
                    "author_count": c.entry.get("author_count"),
                    "editor_count": c.entry.get("editor_count"),
                    "has_journal": c.entry.get("has_journal"),
                }
            )
            offset += len(c.raw) + 1
        files.append((name, data))
        part_meta.append({"path": f"{subset_dir_rel}/{name}", "sha256": hashlib.sha256(data).hexdigest(), "bytes": len(data), "records": records})
    total = sum(len(data) for _, data in files)
    count = sum(len(part) for part in parts)
    if count > rule["max_records"] or total > rule["max_total_bytes"] or any(len(data) > rule["max_part_bytes"] for _, data in files):
        raise Refusal("the subset exceeds a record or byte cap")
    implementation = measurement.get("implementation", {})
    source = policy["source"]
    found_types = sorted({c.tag for c, _ in chosen})
    covered_shapes = [shape for shape in rs.SHAPE_IDS if any(shape in c.shapes for c, _ in chosen)]
    meta = {
        "schema": "dblp-raw-subset-meta-v1",
        "label": LABEL,
        "synthetic": False,
        "representative": False,
        "counts_as_real_linkage": False,
        "sample_label": rs.LABEL_SAMPLE,
        "distinct_from": "datasets/samples/fixtures (synthetic) and datasets/samples/dblp-real (re-serialized)",
        "license": {"spdx": "CC0-1.0", "name": "CC0 1.0 Universal Public Domain Dedication", "basis": "datasets/LICENSES.md (DBLP section)"},
        "attribution": ATTRIBUTION,
        "source": {
            "release": policy["release"],
            "manifest_artifact_id": source["manifest_artifact_id"],
            "release_id": source["release_id"],
            "sha256_recorded_in_manifest": source["sha256_recorded_in_manifest"],
            "dump_sha256_verified_by_pass": measurement.get("dump_sha256", {}).get("matched"),
        },
        "dtd": {"manifest_artifact_id": "dblp-dtd-2023-06-28", "doi": rs.decl.DTD_DOI, "sha256": policy["declarations"]["dtd_sha256"]},
        "declarations": {"path": declarations_rel, "sha256": hashlib.sha256(declarations).hexdigest(), "bytes": len(declarations), "policy_version": policy["declarations"]["policy_version"]},
        "pass": {
            "policy_version": policy["policy_version"],
            "measurement_sha256": hashlib.sha256(measurement_bytes).hexdigest(),
            "bundle_sha256": measurement.get("sample", {}).get("bundle_sha256"),
            "index_sha256": measurement.get("sample", {}).get("index_sha256"),
            "stop_reason": measurement.get("stop_reason"),
            "eof_reached": measurement.get("eof_reached"),
            "scanner_sha256": implementation.get("script_sha256"),
        },
        "selection_policy": {"policy_version": policy["policy_version"], "subset_export": rule},
        "implementation": {"exporter_sha256": exporter_sha256},
        "coverage": {"types": found_types, "shapes": covered_shapes, "data_records": sum(1 for c, _ in chosen if c.tag == "data")},
        "subset": {"records": count, "bytes": total, "parts": part_meta},
        "handling": {
            "verbatim": "Each record is the exact decompressed byte sequence from the dump, from the start of its start tag to the end of its end tag. No entity is expanded, no markup is stripped and nothing is re-serialized.",
            "wrapper": "Each part holds the dump's XML declaration, a <dblp> root and the records, each followed by one LF. There is no DOCTYPE: the entity declarations are in the separate declarations file.",
            "offsets": "dump_offset is the decompressed byte offset of the record's start tag in the dump; part_offset is its byte offset in its part file.",
        },
    }
    meta_bytes = v1.canonical_json(meta).encode("utf-8")
    if len(meta_bytes) > rule["max_sidecar_bytes"]:
        raise Refusal("the sidecar exceeds its byte cap")
    return files, meta_bytes


def run_export(
    policy: dict,
    *,
    repo_root: Path,
    pass_dir: Path,
    declarations_path: Path,
    subset_dir: Path,
    check_policy_file: bool = True,
    out: Any = None,
    err: Any = None,
) -> int:
    out = out or sys.stdout
    err = err or sys.stderr
    rule = policy["subset_export"]
    try:
        v1.refuse_acquisition_cache(subset_dir, repo_root)
        if check_policy_file:
            rs.read_policy_file(repo_root, policy)
        measurement_bytes = read_bounded(pass_dir / rs.MEASUREMENT_NAME, policy["bounds"]["max_measurement_bytes"], "pass measurement")
        measurement = load_measurement(policy, measurement_bytes)
        bundle = read_bounded(pass_dir / rs.BUNDLE_NAME, policy["sample"]["max_bundle_bytes"], "bundle")
        index_bytes = read_bounded(pass_dir / rs.INDEX_NAME, policy["sample"]["max_bundle_bytes"], "bundle index")
        declarations = rs.read_declarations(policy, declarations_path)
        prefix, candidates = load_bundle(policy, bundle, index_bytes, declarations, measurement)
        chosen = select(policy, prefix, candidates)
        try:
            subset_rel = subset_dir.resolve().relative_to(repo_root.resolve()).as_posix()
            declarations_rel = declarations_path.resolve().relative_to(repo_root.resolve()).as_posix()
        except ValueError:
            raise Refusal("the subset directory and the declarations file must be inside the repository root")
        exporter = hashlib.sha256(Path(__file__).resolve().read_bytes()).hexdigest()
        files, meta_bytes = build_subset(policy, prefix, chosen, measurement, measurement_bytes, declarations, subset_rel, declarations_rel, exporter)
        targets = [subset_dir / name for name, _ in files] + [subset_dir / META_NAME]
        new_bytes = sum(len(data) for _, data in files) + len(meta_bytes)
        tree = samples_tree_bytes(repo_root, {t.resolve() for t in targets})
        if tree + new_bytes > rule["samples_tree_max_total_bytes"]:
            raise Refusal(f"datasets/samples would hold {tree + new_bytes} bytes, above {rule['samples_tree_max_total_bytes']}")
        for target, data in zip(targets, [data for _, data in files] + [meta_bytes]):
            if os.path.lexists(target) and target.read_bytes() != data:
                raise Refusal(f"{target.name} already exists with different bytes; it is never overwritten")
        statuses = [v1.publish_exclusive(target, data) for target, data in zip(targets, [data for _, data in files] + [meta_bytes])]
    except (Refusal, v1.PublishRefused, OSError, ValueError) as error:
        print(f"REFUSED: {error}", file=err)
        return EXIT_REFUSED
    print(f"subset records={len(chosen)} parts={len(files)} bytes={sum(len(d) for _, d in files)} statuses={','.join(statuses)}", file=out)
    for name, data in files:
        print(f"{name} sha256={hashlib.sha256(data).hexdigest()} bytes={len(data)}", file=out)
    print(f"{META_NAME} sha256={hashlib.sha256(meta_bytes).hexdigest()} bytes={len(meta_bytes)}", file=out)
    return EXIT_OK


def print_plan(policy: dict, out: Any) -> None:
    print("DRY RUN: nothing was read and nothing was written.", file=out)
    print(f"policy {policy['policy_version']} section subset_export (machine-readable copy: {rs.POLICY_RELATIVE_PATH})", file=out)
    print(v1.canonical_json(policy["subset_export"]), end="", file=out)
    print(f"--execute-export would read only {DEFAULT_PASS_DIR}/{{{rs.BUNDLE_NAME}, {rs.INDEX_NAME}, {rs.MEASUREMENT_NAME}}} and {rs.DEFAULT_DECLARATIONS},", file=out)
    print(f"and write {PART_NAME.format(1)} (and further parts) and {META_NAME} under {DEFAULT_SUBSET_DIR}/", file=out)
    print("exact command: python3 -B datasets/scripts/export_dblp_raw_subset.py --execute-export", file=out)


def main(
    argv: Optional[list[str]] = None,
    *,
    repo_root: Path = REPO_ROOT,
    policy: Optional[dict] = None,
    check_policy_file: bool = True,
    out: Any = None,
    err: Any = None,
) -> int:
    out = out or sys.stdout
    err = err or sys.stderr
    active = policy if policy is not None else copy.deepcopy(POLICY)
    parser = argparse.ArgumentParser(description=__doc__.splitlines()[0], allow_abbrev=False)
    parser.add_argument("--execute-export", action="store_true", help="select and write the tracked raw subset")
    parser.add_argument("--pass-dir", default=None)
    parser.add_argument("--declarations", default=None)
    parser.add_argument("--subset-dir", default=None)
    try:
        args = parser.parse_args(argv)
    except SystemExit as exit_:
        return EXIT_USAGE if exit_.code else EXIT_OK
    if not args.execute_export:
        if any(v is not None for v in (args.pass_dir, args.declarations, args.subset_dir)):
            print("usage: path options need --execute-export; nothing was done", file=err)
            return EXIT_USAGE
        print_plan(active, out)
        return EXIT_OK
    return run_export(
        active,
        repo_root=repo_root,
        pass_dir=Path(args.pass_dir) if args.pass_dir else repo_root / DEFAULT_PASS_DIR,
        declarations_path=Path(args.declarations) if args.declarations else repo_root / rs.DEFAULT_DECLARATIONS,
        subset_dir=Path(args.subset_dir) if args.subset_dir else repo_root / DEFAULT_SUBSET_DIR,
        check_policy_file=check_policy_file,
        out=out,
        err=err,
    )


if __name__ == "__main__":
    sys.exit(main())
