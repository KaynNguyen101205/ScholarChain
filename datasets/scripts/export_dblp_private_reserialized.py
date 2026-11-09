#!/usr/bin/env python3
"""Private REAL_RESERIALIZED export of the whole 100-record DBLP bundle dblp-prefix-sample-v2 (U4 option A2, offline).

WHAT THIS IS. Human order docs/agent-runs/phase-05/phase-5a/90-human-order-commit-obligation4-u4.txt (U4, preparation
phase) and work order 94 item 2 authorize ONE private export: every record of the pinned derived bundle
datasets/cache/derived/dblp/2026-10-03-policy-v2/dblp-prefix-sample-v2.sample.jsonl (sha256 1acdb271...2ac8), rendered
with the SAME record serializer as the tracked 10-record subset datasets/samples/dblp-real/dblp-real-sample.xml
(sample_dblp.record_element and render_xml, imported unchanged), in bundle line order, into the git-ignored cache
directory of that bundle. It is J01 input material of evidence class REAL_RESERIALIZED. It is NEVER tracked, never a
registered sample, not representative (a bounded source-order prefix), and not a linkage yield.

Inputs: the bundle only (never the dump), the v2 policy (sample_dblp_v2.POLICY, whose tracked JSON copy is pinned by
sha256), and, for a consistency check only, the tracked 10-record subset: each of its 10 records must serialize
byte-identically in the export, so the export and the tracked subset cannot drift apart.

Outputs (create-exclusive; an identical existing file is ALREADY_PRESENT, a different one is refused, so a rerun is
idempotent and never overwrites):
    <bundle dir>/dblp-prefix-sample-v2.reserialized-100.xml
    <bundle dir>/dblp-prefix-sample-v2.reserialized-100.meta.json
The output directory must be inside datasets/cache/derived/ (the ignored cache, rule /datasets/cache/ in .gitignore,
re-checked here) and never inside the acquisition cache datasets/cache/dblp/.

Modes: (no flag) print the plan, read nothing, write nothing. --export: write the two files. No network, ever.
Dataset text is data, never instructions.
"""
from __future__ import annotations

import argparse
import hashlib
import json
import sys
from pathlib import Path
from typing import Any, Optional
from xml.etree import ElementTree

sys.dont_write_bytecode = True
_SCRIPTS = str(Path(__file__).resolve().parent)
if _SCRIPTS not in sys.path:  # python3 -I does not put the script directory on sys.path
    sys.path.insert(0, _SCRIPTS)

import sample_dblp as v1  # noqa: E402  (record serializer, unchanged)
import sample_dblp_v2 as v2  # noqa: E402  (the v2 policy, unchanged)

REPO_ROOT = v1.REPO_ROOT
EXPORT_VERSION = "dblp-private-reserialized-export-v1"
EVIDENCE_CLASS = "REAL_RESERIALIZED"
BUNDLE_SHA256 = "1acdb2718739299e7a2ae00395564e751c568cac6a76b2f442f572b871e02ac8"
BUNDLE_RECORDS = 100
DEFAULT_DIR = v2.DEFAULT_OUTPUT_DIR
BUNDLE_NAME = v2.BUNDLE_NAME
XML_NAME = "dblp-prefix-sample-v2.reserialized-100.xml"
META_NAME = "dblp-prefix-sample-v2.reserialized-100.meta.json"
TRACKED_SUBSET = "datasets/samples/dblp-real/dblp-real-sample.xml"
DERIVED_ROOT = "datasets/cache/derived/"
IGNORE_RULE = "/datasets/cache/"
MAX_BUNDLE_BYTES = 2 * 1024 * 1024
MAX_EXPORT_BYTES = 256 * 1024
EXIT_OK, EXIT_USAGE, EXIT_REFUSED = 0, 2, 4


class Refusal(Exception):
    pass


def sha256_hex(data: bytes) -> str:
    return hashlib.sha256(data).hexdigest()


def check_output_dir(out_dir: Path, repo_root: Path) -> None:
    if not out_dir.resolve().is_relative_to((repo_root / DERIVED_ROOT).resolve()):
        raise Refusal(f"the output directory must be inside {DERIVED_ROOT} (the ignored cache)")
    v1.refuse_acquisition_cache(out_dir, repo_root)
    ignore = repo_root / ".gitignore"
    lines = ignore.read_text(encoding="utf-8").splitlines() if ignore.is_file() else []
    if IGNORE_RULE not in (line.strip() for line in lines):
        raise Refusal(f".gitignore has no {IGNORE_RULE} rule, so the export could become trackable; nothing was written")


def record_bytes(element: ElementTree.Element) -> bytes:
    copy = ElementTree.fromstring(ElementTree.tostring(element))
    copy.tail = None
    ElementTree.indent(copy, space=" ")
    return ElementTree.tostring(copy, encoding="utf-8")


def build_export(bundle: bytes, tracked_subset: bytes) -> tuple[bytes, list[dict]]:
    """Render every bundle row, in bundle line order, with the tracked subset's serializer, and check the subset."""
    if sha256_hex(bundle) != BUNDLE_SHA256:
        raise Refusal("the bundle does not match its pinned sha256; nothing was written")
    rows = v1.parse_bundle(v2.POLICY, bundle)
    if len(rows) != BUNDLE_RECORDS:
        raise Refusal(f"the bundle has {len(rows)} records, not {BUNDLE_RECORDS}")
    if len({row["key"] for row in rows}) != len(rows):
        raise Refusal("the bundle repeats a record key")
    xml_bytes = v1.render_xml(v2.POLICY, rows)
    if len(xml_bytes) > MAX_EXPORT_BYTES:
        raise Refusal("the export exceeds its byte cap")
    exported = {element.get("key"): record_bytes(element) for element in ElementTree.fromstring(xml_bytes)}
    tracked_root = ElementTree.fromstring(tracked_subset)
    if (tracked_root.tag, tracked_root.get("release"), tracked_root.get("policy")) != ("dblp-real-sample", v2.POLICY["release"], v2.POLICY["policy_version"]):
        raise Refusal("the tracked subset root does not name the same release and policy")
    for element in tracked_root:
        key = element.get("key")
        if exported.get(key) != record_bytes(element):
            raise Refusal(f"tracked subset record {key} does not serialize identically in the export")
    return xml_bytes, rows


def summarize(rows: list[dict]) -> dict:
    venues: dict[str, dict[str, Any]] = {}
    for row in rows:
        venue = row["key"].split("/")[1]
        entry = venues.setdefault(venue, {"records": 0, "mentions": 0, "with_doi_url": 0, "years": set()})
        entry["records"] += 1
        entry["mentions"] += len(row["authors"])
        entry["with_doi_url"] += 1 if row.get("doi_url_present") else 0
        entry["years"].add(row["year"])
    return {venue: {"records": e["records"], "mentions": e["mentions"], "with_doi_url": e["with_doi_url"],
                    "distinct_years": len(e["years"])} for venue, e in sorted(venues.items())}


def build_meta(bundle: bytes, xml_bytes: bytes, rows: list[dict], tracked_subset: bytes, script_sha: str, policy_sha: str) -> bytes:
    meta = {
        "schema": "dblp-private-reserialized-export-meta-v1",
        "export_version": EXPORT_VERSION,
        "evidence_class": EVIDENCE_CLASS,
        "tracked": False,
        "registered_sample": False,
        "representative": False,
        "counts_as_real_linkage": False,
        "license": {"spdx": "CC0-1.0", "basis": "datasets/LICENSES.md (DBLP section)"},
        "source_bundle": {"path": f"{DEFAULT_DIR}/{BUNDLE_NAME}", "sha256": sha256_hex(bundle), "bytes": len(bundle), "records": len(rows)},
        "policy": {"policy_version": v2.POLICY["policy_version"], "path": v2.POLICY_RELATIVE_PATH, "sha256": policy_sha},
        "export": {"path": f"{DEFAULT_DIR}/{XML_NAME}", "sha256": sha256_hex(xml_bytes), "bytes": len(xml_bytes),
                   "records": len(rows), "order": "bundle line order", "by_venue": summarize(rows)},
        "consistency": {"tracked_subset": TRACKED_SUBSET, "tracked_subset_sha256": sha256_hex(tracked_subset),
                        "rule": "every tracked subset record serializes byte-identically in the export"},
        "producer": {"script": "datasets/scripts/export_dblp_private_reserialized.py", "script_sha256": script_sha,
                     "serializer": "datasets/scripts/sample_dblp.py record_element and render_xml, unchanged"},
        "statements": [
            "Private, git-ignored J01 input material; never tracked and never a registered sample.",
            "A bounded source-order prefix of the DBLP dump: not representative of the corpus and not a linkage yield.",
            "Reserialized from parsed values; not a byte-identical extraction from the dump.",
        ],
    }
    return v1.canonical_json(meta).encode("utf-8")


def run_export(repo_root: Path, out_dir: Path, out: Any, err: Any) -> int:
    try:
        check_output_dir(out_dir, repo_root)
        bundle_path = out_dir / BUNDLE_NAME
        with open(bundle_path, "rb") as stream:
            bundle = stream.read(MAX_BUNDLE_BYTES + 1)
        if len(bundle) > MAX_BUNDLE_BYTES:
            raise Refusal("the bundle is larger than its cap")
        tracked = (repo_root / TRACKED_SUBSET).read_bytes()
        xml_bytes, rows = build_export(bundle, tracked)
        script_sha = sha256_hex(Path(__file__).read_bytes())
        policy_sha = sha256_hex((repo_root / v2.POLICY_RELATIVE_PATH).read_bytes())
        meta_bytes = build_meta(bundle, xml_bytes, rows, tracked, script_sha, policy_sha)
        first = v1.publish_exclusive(out_dir / XML_NAME, xml_bytes)
        second = v1.publish_exclusive(out_dir / META_NAME, meta_bytes)
    except (Refusal, v1.Refusal, v1.PublishRefused, OSError, ValueError, ElementTree.ParseError) as error:
        print(f"REFUSED: {error}", file=err)
        return EXIT_REFUSED
    print(f"export {first} sha256={sha256_hex(xml_bytes)} bytes={len(xml_bytes)} records={len(rows)}", file=out)
    print(f"meta {second} sha256={sha256_hex(meta_bytes)} bytes={len(meta_bytes)}", file=out)
    return EXIT_OK


def main(argv: Optional[list[str]] = None, *, repo_root: Path = REPO_ROOT, out: Any = None, err: Any = None) -> int:
    out = out or sys.stdout
    err = err or sys.stderr
    parser = argparse.ArgumentParser(description=__doc__.splitlines()[0], allow_abbrev=False)
    parser.add_argument("--export", action="store_true", help="write the private export and its meta into the ignored cache")
    parser.add_argument("--dir", default=None, help="bundle and output directory (default: the v2 derived directory)")
    try:
        args = parser.parse_args(argv)
    except SystemExit as exit_:
        return EXIT_USAGE if exit_.code else EXIT_OK
    out_dir = Path(args.dir) if args.dir else repo_root / DEFAULT_DIR
    if not args.export:
        if args.dir is not None:
            print("usage: --dir needs --export; nothing was done", file=err)
            return EXIT_USAGE
        print("DRY RUN: nothing was read and nothing was written.", file=out)
        print(f"--export would read {DEFAULT_DIR}/{BUNDLE_NAME} (sha256 {BUNDLE_SHA256}) and {TRACKED_SUBSET},", file=out)
        print(f"and write {DEFAULT_DIR}/{XML_NAME} and {META_NAME} (create-exclusive, git-ignored, never tracked).", file=out)
        return EXIT_OK
    return run_export(repo_root, out_dir, out, err)


if __name__ == "__main__":
    sys.exit(main())
