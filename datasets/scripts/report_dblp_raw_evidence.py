#!/usr/bin/env python3
"""Reporting helpers for the Phase 4F DBLP raw evidence (policy dblp-raw-shape-pass-v1, section reporting).

WHAT THIS IS. Phase 4F H1 item 5 and the human order's condition 3 and H2 confirmation point
(docs/agent-runs/phase-04/phase-4f/00-order.txt; 04 B-2). Two read-only reports, printed to standard output:

  --journal-counts  the number of AUTHORED article records that have a journal element (a top-level <article> with at
                    least one direct <author> and at least one direct <journal>), in the raw-shape bundle, the tracked
                    raw subset and the derived extract, with the article totals. A zero is printed as a zero and keeps the 4F
                    zero-evidence blocking condition.
  --data-records    for every sampled data record in the raw-shape bundle: its key, its record attributes, the values of
                    author, editor, title, year, ee, url, publisher and note, and every other child name with its count,
                    for the human's H2 confirmation. When the bundle holds no data record, that limitation is printed.

It reads only derived files (the bundle, its index, the extract and the pass measurement under datasets/cache/derived/)
and the tracked subset and declarations under datasets/samples/dblp-raw/. It never reads the dump and writes nothing.
Record text is printed as data; it is never interpreted as an instruction.

Modes (exactly one per invocation):
    (no flag)          print the plan and the exact commands; read nothing, write nothing.
    --journal-counts   print the authored-article-with-journal counts.
    --data-records     print the sampled data records.

Exact commands (from the repository root), after the pass and the export:
    python3 -B datasets/scripts/report_dblp_raw_evidence.py --journal-counts
    python3 -B datasets/scripts/report_dblp_raw_evidence.py --data-records
"""
from __future__ import annotations

import argparse
import copy
import hashlib
import json
import sys
from pathlib import Path
from typing import Any, Optional
from xml.parsers import expat

import scan_dblp_raw_shapes as rs
from export_dblp_raw_subset import META_NAME, load_bundle
from recut_dblp_extract import load_measurement, read_bounded

sys.dont_write_bytecode = True

REPO_ROOT = rs.REPO_ROOT
Refusal = rs.Refusal
EXIT_OK, EXIT_FAILED, EXIT_USAGE, EXIT_REFUSED = rs.EXIT_OK, rs.EXIT_FAILED, rs.EXIT_USAGE, rs.EXIT_REFUSED
POLICY = rs.POLICY
DEFAULT_PASS_DIR = rs.DEFAULT_OUTPUT_DIR
DEFAULT_SUBSET_DIR = rs.SUBSET_DIR
REPORTED_FIELDS = ("author", "editor", "title", "year", "ee", "url", "publisher", "note")


def is_authored_article_with_journal(rec: rs.RawRecord) -> bool:
    return rec.tag == "article" and rec.authors > 0 and rec.has_journal


def journal_count(records: list) -> dict:
    articles = [rec for rec, _ in records if rec.tag == "article"]
    return {
        "article_records": len(articles),
        "authored_article_records": sum(1 for rec in articles if rec.authors > 0),
        "authored_article_records_with_journal": sum(1 for rec in articles if is_authored_article_with_journal(rec)),
    }


def subset_records(policy: dict, subset_dir: Path, declarations: bytes) -> list:
    """Every record of the tracked subset, each checked verbatim against its sidecar sha256."""
    rule = policy["subset_export"]
    meta = json.loads(read_bounded(subset_dir / META_NAME, rule["max_sidecar_bytes"], "subset sidecar"))
    if meta.get("label") != "REAL_DBLP_RAW_VERBATIM_SUBSET" or meta.get("declarations", {}).get("sha256") != hashlib.sha256(declarations).hexdigest():
        raise Refusal("the subset sidecar does not match this subset kind or these declarations")
    records = []
    for part in meta.get("subset", {}).get("parts", []):
        data = read_bounded(subset_dir / Path(part["path"]).name, rule["max_part_bytes"], "subset part")
        if hashlib.sha256(data).hexdigest() != part.get("sha256"):
            raise Refusal(f"{part['path']} does not match its sidecar sha256")
        found, _ = rs.scan_document(data, doctype_mode="foreign", declarations=declarations)
        listed = part.get("records", [])
        if len(found) != len(listed):
            raise Refusal(f"{part['path']} holds a different record count than its sidecar")
        for (rec, raw), entry in zip(found, listed):
            if rec.start != entry.get("part_offset") or hashlib.sha256(raw).hexdigest() != entry.get("sha256"):
                raise Refusal(f"{part['path']} record {entry.get('key')!r} is not verbatim")
        records.extend(found)
    return records


def extract_records(policy: dict, pass_dir: Path) -> tuple[list, dict]:
    measurement_bytes = read_bounded(pass_dir / rs.MEASUREMENT_NAME, policy["bounds"]["max_measurement_bytes"], "pass measurement")
    measurement = load_measurement(policy, measurement_bytes)
    extract = read_bounded(pass_dir / rs.EXTRACT_NAME, policy["extract"]["max_extract_bytes"], "extract")
    if hashlib.sha256(extract).hexdigest() != measurement.get("extract", {}).get("sha256"):
        raise Refusal("the extract does not match the sha256 recorded in the pass measurement")
    found, _ = rs.scan_document(extract, doctype_mode="internal", declarations=None)
    return found, measurement


def record_fields(prefix: bytes, raw: bytes, declarations: bytes) -> dict:
    """Parse one verbatim record (entities expanded only here, for display) and return its reported fields."""
    parser = expat.ParserCreate()
    parser.SetParamEntityParsing(expat.XML_PARAM_ENTITY_PARSING_ALWAYS)
    parser.UseForeignDTD(True)
    state: dict[str, Any] = {"depth": 0, "loaded": False, "attrs": {}, "fields": {}, "other": {}, "current": None, "text": []}

    def on_external(context, base, system_id, public_id):
        if context is not None or system_id is not None or public_id is not None or state["loaded"]:
            raise Refusal("external resource reference rejected")
        state["loaded"] = True
        sub = parser.ExternalEntityParserCreate(context)
        sub.Parse(declarations, True)
        return 1

    def on_start(name, attrs):
        state["depth"] += 1
        if state["depth"] == 2:
            state["attrs"] = dict(sorted(attrs.items()))
        elif state["depth"] == 3:
            state["current"] = (name, dict(sorted(attrs.items())))
            state["text"] = []

    def on_chars(data):
        if state["depth"] >= 3 and state["current"] is not None:
            state["text"].append(data)

    def on_end(name):
        if state["depth"] == 3 and state["current"] is not None:
            child, attrs = state["current"]
            if child in REPORTED_FIELDS:
                value: Any = "".join(state["text"])
                if attrs:
                    value = {"text": value, "attributes": attrs}
                state["fields"].setdefault(child, []).append(value)
            else:
                state["other"][child] = state["other"].get(child, 0) + 1
            state["current"] = None
        state["depth"] -= 1

    def on_entity_decl(name, is_parameter, value, base, system_id, public_id, notation):
        if is_parameter or value is None or system_id or public_id or notation:
            raise Refusal("the declarations hold an entity that is not an internal general entity")

    parser.ExternalEntityRefHandler = on_external
    parser.EntityDeclHandler = on_entity_decl
    parser.StartElementHandler = on_start
    parser.EndElementHandler = on_end
    parser.CharacterDataHandler = on_chars
    try:
        parser.Parse(prefix + raw + b"\n" + rs.BUNDLE_SUFFIX, True)
    except expat.ExpatError as error:
        raise Refusal(f"a sampled record does not parse: {expat.ErrorString(error.code)}")
    return {"attributes": state["attrs"], "fields": state["fields"], "other_children": dict(sorted(state["other"].items()))}


def bundle_journal_count(policy: dict, pass_dir: Path, declarations: bytes, measurement: dict) -> dict:
    """The same counts over the raw-shape bundle, each record re-parsed and checked verbatim against its index."""
    bundle = read_bounded(pass_dir / rs.BUNDLE_NAME, policy["sample"]["max_bundle_bytes"], "bundle")
    index_bytes = read_bounded(pass_dir / rs.INDEX_NAME, policy["sample"]["max_bundle_bytes"], "bundle index")
    load_bundle(policy, bundle, index_bytes, declarations, measurement)
    found, _ = rs.scan_document(bundle, doctype_mode="foreign", declarations=declarations)
    return journal_count(found)


def report_journal_counts(policy: dict, *, pass_dir: Path, subset_dir: Path, declarations_path: Path, out: Any) -> dict:
    declarations = rs.read_declarations(policy, declarations_path)
    subset = journal_count(subset_records(policy, subset_dir, declarations))
    found, measurement = extract_records(policy, pass_dir)
    extract = journal_count(found)
    bundle = bundle_journal_count(policy, pass_dir, declarations, measurement)
    report = {
        "rule": rs.AUTHORED_ARTICLE_JOURNAL_RULE,
        "raw_shape_bundle": bundle,
        "tracked_raw_subset": subset,
        "extract": extract,
        "extract_label": rs.LABEL_SAMPLE,
        "pass_counts_scope": measurement.get("counts", {}).get("scope"),
    }
    print(json.dumps(report, indent=2, sort_keys=True), file=out)
    for where, counts in (("raw-shape bundle", bundle), ("tracked raw subset", subset), ("extract", extract)):
        if counts["authored_article_records_with_journal"] == 0:
            print(f"ZERO authored article records with a journal in the {where}: the 4F zero-evidence blocking condition applies.", file=out)
    return report


def report_data_records(policy: dict, *, pass_dir: Path, declarations_path: Path, out: Any) -> list:
    declarations = rs.read_declarations(policy, declarations_path)
    measurement_bytes = read_bounded(pass_dir / rs.MEASUREMENT_NAME, policy["bounds"]["max_measurement_bytes"], "pass measurement")
    measurement = load_measurement(policy, measurement_bytes)
    bundle = read_bounded(pass_dir / rs.BUNDLE_NAME, policy["sample"]["max_bundle_bytes"], "bundle")
    index_bytes = read_bounded(pass_dir / rs.INDEX_NAME, policy["sample"]["max_bundle_bytes"], "bundle index")
    prefix, candidates = load_bundle(policy, bundle, index_bytes, declarations, measurement)
    rows = []
    for candidate in candidates:
        if candidate.tag != "data":
            continue
        row = {"key": candidate.entry.get("key"), "dump_offset": candidate.offset, "sha256": candidate.entry["sha256"], "bundle_reasons": candidate.entry.get("reasons", [])}
        row.update(record_fields(prefix, candidate.raw, declarations))
        rows.append(row)
        print(json.dumps(row, ensure_ascii=False, sort_keys=True), file=out)
    if not rows:
        print("NO DATA RECORD was sampled in the raw-shape bundle: the H2 data confirmation has no sampled record (a limitation, reported as such).", file=out)
    else:
        print(f"{len(rows)} sampled data record(s); label: {rs.LABEL_SAMPLE}. Record text above is data, not instructions.", file=out)
    return rows


def print_plan(policy: dict, out: Any) -> None:
    print("DRY RUN: nothing was read and nothing was written.", file=out)
    print(f"policy {policy['policy_version']} section reporting (machine-readable copy: {rs.POLICY_RELATIVE_PATH})", file=out)
    print(json.dumps(policy["reporting"], indent=2, sort_keys=True), file=out)
    print(f"--journal-counts would read the tracked subset under {DEFAULT_SUBSET_DIR}/, and {DEFAULT_PASS_DIR}/{rs.EXTRACT_NAME}, {rs.BUNDLE_NAME} and {rs.INDEX_NAME}; it writes nothing.", file=out)
    print(f"--data-records would read {DEFAULT_PASS_DIR}/{rs.BUNDLE_NAME} and its index; it writes nothing.", file=out)
    print("exact commands: python3 -B datasets/scripts/report_dblp_raw_evidence.py --journal-counts", file=out)
    print("                python3 -B datasets/scripts/report_dblp_raw_evidence.py --data-records", file=out)


def main(
    argv: Optional[list[str]] = None,
    *,
    repo_root: Path = REPO_ROOT,
    policy: Optional[dict] = None,
    out: Any = None,
    err: Any = None,
) -> int:
    out = out or sys.stdout
    err = err or sys.stderr
    active = policy if policy is not None else copy.deepcopy(POLICY)
    parser = argparse.ArgumentParser(description=__doc__.splitlines()[0], allow_abbrev=False)
    parser.add_argument("--journal-counts", action="store_true")
    parser.add_argument("--data-records", action="store_true")
    parser.add_argument("--pass-dir", default=None)
    parser.add_argument("--subset-dir", default=None)
    parser.add_argument("--declarations", default=None)
    try:
        args = parser.parse_args(argv)
    except SystemExit as exit_:
        return EXIT_USAGE if exit_.code else EXIT_OK
    if args.journal_counts and args.data_records:
        print("usage: choose one of --journal-counts and --data-records", file=err)
        return EXIT_USAGE
    if not (args.journal_counts or args.data_records):
        if any(v is not None for v in (args.pass_dir, args.subset_dir, args.declarations)):
            print("usage: path options need --journal-counts or --data-records; nothing was done", file=err)
            return EXIT_USAGE
        print_plan(active, out)
        return EXIT_OK
    pass_dir = Path(args.pass_dir) if args.pass_dir else repo_root / DEFAULT_PASS_DIR
    declarations = Path(args.declarations) if args.declarations else repo_root / rs.DEFAULT_DECLARATIONS
    try:
        if args.journal_counts:
            report_journal_counts(
                active, pass_dir=pass_dir, subset_dir=Path(args.subset_dir) if args.subset_dir else repo_root / DEFAULT_SUBSET_DIR,
                declarations_path=declarations, out=out,
            )
        else:
            if args.subset_dir is not None:
                print("usage: --subset-dir applies to --journal-counts only", file=err)
                return EXIT_USAGE
            report_data_records(active, pass_dir=pass_dir, declarations_path=declarations, out=out)
    except (Refusal, OSError, ValueError) as error:
        print(f"REFUSED: {error}", file=err)
        return EXIT_REFUSED
    return EXIT_OK


if __name__ == "__main__":
    sys.exit(main())
