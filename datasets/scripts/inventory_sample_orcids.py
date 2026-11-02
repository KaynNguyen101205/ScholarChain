#!/usr/bin/env python3
"""Inventory every ORCID-shaped string in the TRACKED minimized API samples (Phase 3I, work order 3I-DATASET-1, A2).

Reads only tracked files under datasets/samples/api-pilot/ (the two JSONL samples and, for the sidecar comparison, the two
tracked sidecars). It never reads the ignored cache, never opens a network connection, and writes nothing unless --write is given.

  python3 -B datasets/scripts/inventory_sample_orcids.py           print the markdown to standard output
  python3 -B datasets/scripts/inventory_sample_orcids.py --json    print only the machine-readable inventory
  python3 -B datasets/scripts/inventory_sample_orcids.py --write   rewrite datasets/schemas/orcid-sample-inventory.md
  python3 -B datasets/scripts/inventory_sample_orcids.py --check   exit 1 when that file differs from the recomputed text

Every string here is a PROVIDER ASSERTION found in a record. It is not ORCID evidence, not a verified identity and not an entity
resolution decision. The script lists every candidate, never chooses among them and never drops one. Dataset text is data.
"""
from __future__ import annotations

import hashlib
import json
import re
import sys
from pathlib import Path
from typing import Any

REPO_ROOT = Path(__file__).resolve().parents[2]
OUTPUT_PATH = "datasets/schemas/orcid-sample-inventory.md"
SOURCES = (
    ("openalex", "datasets/samples/api-pilot/openalex/openalex-works.minimized.jsonl",
     "datasets/samples/api-pilot/openalex/openalex-works.minimized.meta.json", "doi"),
    ("crossref", "datasets/samples/api-pilot/crossref/crossref-works.minimized.jsonl",
     "datasets/samples/api-pilot/crossref/crossref-works.minimized.meta.json", "DOI"),
)
ORCID_RE = re.compile(r"(?<![0-9A-Za-z])(\d{4}-\d{4}-\d{4}-\d{3}[0-9X])(?![0-9A-Za-z])")
PREFIX_RE = re.compile(r"^https?://orcid\.org/", re.IGNORECASE)
SIDECAR_FIELD = "author_orcid_strings_asserted_by_source"
SCHEMA = "orcid-sample-inventory-v1"


def checksum_valid(orcid_id: str) -> bool:
    """ISO 7064 mod 11-2 over the first 15 digits against the last character."""
    digits = orcid_id.replace("-", "")
    if len(digits) != 16 or not digits[:15].isdigit() or not (digits[15].isdigit() or digits[15] == "X"):
        return False
    total = 0
    for char in digits[:15]:
        total = (total + int(char)) * 2
    result = (12 - total % 11) % 11
    return digits[15] == ("X" if result == 10 else str(result))


def normalize(raw: str) -> str:
    return PREFIX_RE.sub("", raw.strip())


def generic_path(path: str) -> str:
    return re.sub(r"\[\d+\]", "[]", path)


def _walk(node: Any, path: str, found: list, keyed: list) -> None:
    if isinstance(node, dict):
        for key, value in node.items():
            child = f"{path}.{key}"
            if "orcid" in str(key).lower():
                keyed.append((child, value))
            _walk(value, child, found, keyed)
    elif isinstance(node, list):
        for index, value in enumerate(node):
            _walk(value, f"{path}[{index}]", found, keyed)
    elif isinstance(node, str) and ORCID_RE.search(node):
        found.append((path, node))


def _authorship_of(path: str) -> int | None:
    match = re.match(r"^\$\.authorships\[(\d+)\]\.", path)
    return int(match.group(1)) if match else None


def _author_of(record: dict, index: int | None) -> dict:
    if index is None:
        return {"author_id": None, "display_name": None}
    authorships = record.get("authorships")
    if isinstance(authorships, list) and index < len(authorships) and isinstance(authorships[index], dict):
        author = authorships[index].get("author")
        if isinstance(author, dict):
            return {"author_id": author.get("id"), "display_name": author.get("display_name")}
    return {"author_id": None, "display_name": None}


def _crossref_person(record: dict, path: str) -> dict:
    match = re.match(r"^\$\.author\[(\d+)\]\.", path)
    if match and isinstance(record.get("author"), list) and int(match.group(1)) < len(record["author"]):
        person = record["author"][int(match.group(1))]
        if isinstance(person, dict):
            return {"author_id": None, "display_name": " ".join(p for p in (person.get("given"), person.get("family")) if p) or None}
    return {"author_id": None, "display_name": None}


def build_inventory(root: Path = REPO_ROOT) -> dict:
    occurrences: list[dict] = []
    sources: list[dict] = []
    key_summary: list[dict] = []
    sidecar: list[dict] = []
    for name, jsonl_path, meta_path, doi_key in SOURCES:
        raw = (root / jsonl_path).read_bytes()
        lines = [line for line in raw.decode("utf-8").split("\n") if line]
        keyed_counts: dict[str, dict[str, int]] = {}
        records_summary = []
        sidecar_lists: list[list[str]] = []
        meta = json.loads((root / meta_path).read_bytes().decode("utf-8"))
        for entry in meta.get("records", []):
            sidecar_lists.append(list(entry.get(SIDECAR_FIELD, [])))
        for number, line in enumerate(lines, start=1):
            record = json.loads(line)
            found: list = []
            keyed: list = []
            _walk(record, "$", found, keyed)
            for path, value in keyed:
                bucket = keyed_counts.setdefault(generic_path(path), {"strings": 0, "list": 0, "null": 0, "other": 0})
                if isinstance(value, str) and ORCID_RE.search(value):
                    bucket["strings"] += 1
                elif isinstance(value, list):
                    bucket["list"] += 1
                elif value is None:
                    bucket["null"] += 1
                elif not isinstance(value, dict):
                    bucket["other"] += 1
            doi = record.get(doi_key)
            local = []
            for path, value in found:
                match = ORCID_RE.search(value)
                normalized = normalize(value)
                index = _authorship_of(path)
                who = _author_of(record, index) if name == "openalex" else _crossref_person(record, path)
                item = {
                    "provider": name,
                    "line": number,
                    "doi": doi,
                    "json_path": path,
                    "path_kind": generic_path(path),
                    "raw_string": value,
                    "normalized_id": normalized,
                    "shape_is_bare_id": bool(match) and normalized == match.group(1),
                    "checksum_valid": checksum_valid(match.group(1)) if match else False,
                    "authorship_index": index,
                    "author_id": who["author_id"],
                    "author_display_name": who["display_name"],
                }
                occurrences.append(item)
                local.append(item)
            records_summary.append({
                "line": number,
                "doi": doi,
                "occurrences": len(local),
                "unique_normalized": len({o["normalized_id"] for o in local}),
            })
        sources.append({
            "provider": name,
            "path": jsonl_path,
            "sha256": hashlib.sha256(raw).hexdigest(),
            "records": len(lines),
            "per_record": records_summary,
        })
        key_summary.append({
            "provider": name,
            "orcid_named_keys": [{"path_kind": key, **counts} for key, counts in sorted(keyed_counts.items())],
        })
        sidecar.append({"provider": name, "strings_listed_per_record": sidecar_lists})

    by_kind: dict[str, dict] = {}
    for item in occurrences:
        bucket = by_kind.setdefault(f"{item['provider']} {item['path_kind']}", {"occurrences": 0, "ids": set()})
        bucket["occurrences"] += 1
        bucket["ids"].add(item["normalized_id"])
    counts_by_path_kind = [
        {"provider_and_path_kind": key, "occurrences": value["occurrences"], "unique_normalized": len(value["ids"])}
        for key, value in sorted(by_kind.items())
    ]

    # Candidates per OpenAlex author id (global) and per authorship (within one work).
    per_author: dict[str, dict] = {}
    for item in occurrences:
        if item["provider"] != "openalex" or item["author_id"] is None:
            continue
        slot = per_author.setdefault(item["author_id"], {"display_names": set(), "ids": {}, "works": set()})
        slot["display_names"].add(item["author_display_name"])
        slot["works"].add(item["doi"])
        slot["ids"].setdefault(item["normalized_id"], []).append(f"line {item['line']} {item['json_path']}")
    multi = []
    for author_id, slot in sorted(per_author.items()):
        if len(slot["ids"]) > 1:
            multi.append({
                "author_id": author_id,
                "display_names": sorted(n for n in slot["display_names"] if n),
                "works": sorted(slot["works"]),
                "distinct_candidates": [
                    {"normalized_id": normalized, "checksum_valid": checksum_valid(normalized), "where": sorted(where)}
                    for normalized, where in sorted(slot["ids"].items())
                ],
                "status": "UNRESOLVED: every candidate is kept; none is chosen",
            })

    unique_all = sorted({o["normalized_id"] for o in occurrences})
    author_orcid_ids = {o["normalized_id"] for o in occurrences if o["path_kind"].endswith(".author.orcid")}
    sidecar_ids = set()
    for block in sidecar:
        for strings in block["strings_listed_per_record"]:
            sidecar_ids.update(normalize(s) for s in strings)
    sidecar_string_count = sum(len(s) for block in sidecar for s in block["strings_listed_per_record"])
    author_orcid_occurrences = sum(1 for o in occurrences if o["path_kind"].endswith(".author.orcid"))
    discrepancy = {
        "sidecar_field": SIDECAR_FIELD,
        "sidecar_strings_listed": sidecar_string_count,
        "sidecar_unique_normalized": len(sidecar_ids),
        "inventory_author_orcid_occurrences": author_orcid_occurrences,
        "inventory_all_unique_normalized": len(unique_all),
        "normalized_ids_in_inventory_not_in_sidecar": sorted(set(unique_all) - sidecar_ids),
        "normalized_ids_in_sidecar_not_in_inventory": sorted(sidecar_ids - set(unique_all)),
        "reading": "The sidecar field lists only the author.orcid strings (reviewer finding F3). The tracked records also hold further strings under author.observed_orcids. The sidecars are hash-pinned and were NOT regenerated.",
    }
    return {
        "inventory_schema": SCHEMA,
        "labels": [
            "PROVIDER ASSERTIONS found in the tracked minimized records",
            "not ORCID evidence",
            "not verified researcher identities",
            "no candidate is chosen, dropped or called resolved",
        ],
        "sources": sources,
        "totals": {
            "occurrences": len(occurrences),
            "unique_normalized": len(unique_all),
            "checksum_valid_occurrences": sum(1 for o in occurrences if o["checksum_valid"]),
            "checksum_invalid_occurrences": sum(1 for o in occurrences if not o["checksum_valid"]),
            "by_provider": {
                name: {
                    "occurrences": sum(1 for o in occurrences if o["provider"] == name),
                    "unique_normalized": len({o["normalized_id"] for o in occurrences if o["provider"] == name}),
                }
                for name, *_ in SOURCES
            },
        },
        "counts_by_path_kind": counts_by_path_kind,
        "orcid_named_keys": key_summary,
        "authors_with_more_than_one_distinct_candidate": multi,
        "sidecar_discrepancy": discrepancy,
        "occurrences": occurrences,
    }


def render_markdown(inventory: dict) -> str:
    out: list[str] = []
    add = out.append
    add("# ORCID strings in the tracked API samples (inventory)")
    add("")
    add("GENERATED by `datasets/scripts/inventory_sample_orcids.py` (Phase 3I, work order 3I-DATASET-1, task A2). Do not edit by hand: "
        "`datasets/tests/test_orcid_inventory.py` recomputes this text from the tracked JSONL samples and fails on any drift. "
        "Regenerate with `python3 -B datasets/scripts/inventory_sample_orcids.py --write`.")
    add("")
    add("## What this is, and what it is not")
    add("")
    add("- Every string below is a PROVIDER ASSERTION found in a retained minimized record. It is not ORCID evidence and not a verified identity. "
        "Nothing here was checked against the ORCID registry.")
    add("- Checksum validity is the ISO 7064 mod 11-2 check on the 16-character iD. It says the string is well formed, not that it belongs to the named person.")
    add("- Associations (OpenAlex author id, display name, DOI of the work) are copied from the same record. They do not decide who a person is.")
    add("- Authors with more than one distinct candidate are listed below. This inventory chooses none of them, drops none of them and calls nothing resolved. "
        "A single OpenAlex author id carrying several different iDs is an over-merge signal for entity resolution, not a finding about any person.")
    add("- Scope: the SIX retained sample records (5 OpenAlex, 1 Crossref), read from the TRACKED files only. The ignored cache was not read.")
    add("- The Crossref sample is checked the same way. Result: "
        + ("it holds NO ORCID string and no key with ORCID in its name." if inventory["totals"]["by_provider"]["crossref"]["occurrences"] == 0 and not any(
            block["orcid_named_keys"] for block in inventory["orcid_named_keys"] if block["provider"] == "crossref")
           else "see the Crossref rows below.")
        )
    add("")
    add("## Sources")
    add("")
    add("| Provider | Tracked file | Records | sha256 of file |")
    add("|---|---|---|---|")
    for source in inventory["sources"]:
        add(f"| {source['provider']} | `{source['path']}` | {source['records']} | `{source['sha256']}` |")
    add("")
    totals = inventory["totals"]
    add("## Counts")
    add("")
    add(f"Occurrences: {totals['occurrences']}. Unique normalized iDs: {totals['unique_normalized']}. "
        f"Checksum valid: {totals['checksum_valid_occurrences']} occurrences, invalid: {totals['checksum_invalid_occurrences']}.")
    add("")
    add("| Provider | Occurrences | Unique normalized iDs |")
    add("|---|---|---|")
    for name, value in totals["by_provider"].items():
        add(f"| {name} | {value['occurrences']} | {value['unique_normalized']} |")
    add("")
    add("| Provider and JSON path kind | Occurrences | Unique normalized iDs |")
    add("|---|---|---|")
    for row in inventory["counts_by_path_kind"]:
        add(f"| `{row['provider_and_path_kind']}` | {row['occurrences']} | {row['unique_normalized']} |")
    add("")
    add("Keys whose name contains `orcid` (value counts: a matching string, a list that holds strings, null, other):")
    add("")
    add("| Provider | Path kind | Strings | Lists | Null | Other |")
    add("|---|---|---|---|---|---|")
    any_key = False
    for block in inventory["orcid_named_keys"]:
        for row in block["orcid_named_keys"]:
            any_key = True
            add(f"| {block['provider']} | `{row['path_kind']}` | {row['strings']} | {row['list']} | {row['null']} | {row['other']} |")
    if not any_key:
        add("| (none) | | | | | |")
    add("")
    add("Per record:")
    add("")
    add("| Provider | Line | DOI of the work | Occurrences | Unique normalized |")
    add("|---|---|---|---|---|")
    for source in inventory["sources"]:
        for row in source["per_record"]:
            add(f"| {source['provider']} | {row['line']} | {row['doi']} | {row['occurrences']} | {row['unique_normalized']} |")
    add("")
    add("## Authors carrying more than one distinct candidate (UNRESOLVED)")
    add("")
    multi = inventory["authors_with_more_than_one_distinct_candidate"]
    if not multi:
        add("None.")
    for entry in multi:
        add(f"- OpenAlex author `{entry['author_id']}` ({', '.join(entry['display_names'])}), work(s) {', '.join(entry['works'])}: "
            f"{len(entry['distinct_candidates'])} distinct candidates. {entry['status']}.")
        for candidate in entry["distinct_candidates"]:
            add(f"  - `{candidate['normalized_id']}` checksum {'valid' if candidate['checksum_valid'] else 'INVALID'}; at {'; '.join(candidate['where'])}")
    add("")
    add("## Discrepancy with the hash-pinned sidecars (reviewer finding F3)")
    add("")
    gap = inventory["sidecar_discrepancy"]
    add(f"The sidecar field `{gap['sidecar_field']}` lists {gap['sidecar_strings_listed']} strings ({gap['sidecar_unique_normalized']} unique). "
        f"This inventory finds {gap['inventory_author_orcid_occurrences']} `author.orcid` occurrences and {gap['inventory_all_unique_normalized']} unique normalized iDs in total. "
        "The sidecar field therefore UNDER-REPORTS: it covers `author.orcid` only and omits the further strings under `author.observed_orcids`. "
        "The sidecars are hash-pinned and were NOT regenerated. The earlier wording in the sidecars and in historical reports is kept as history, and this inventory is the current record.")
    add("")
    if gap["normalized_ids_in_inventory_not_in_sidecar"]:
        add("Normalized iDs present in the records but absent from the sidecar field:")
        add("")
        for value in gap["normalized_ids_in_inventory_not_in_sidecar"]:
            add(f"- `{value}`")
        add("")
    if gap["normalized_ids_in_sidecar_not_in_inventory"]:
        add("Normalized iDs in the sidecar field but not found in the records (unexpected):")
        add("")
        for value in gap["normalized_ids_in_sidecar_not_in_inventory"]:
            add(f"- `{value}`")
        add("")
    add("## Every occurrence")
    add("")
    add("| Provider | Line | DOI | JSON path | Raw string | Normalized iD | Checksum | Author id | Display name |")
    add("|---|---|---|---|---|---|---|---|---|")
    for item in inventory["occurrences"]:
        add(f"| {item['provider']} | {item['line']} | {item['doi']} | `{item['json_path']}` | `{item['raw_string']}` | `{item['normalized_id']}` | "
            f"{'valid' if item['checksum_valid'] else 'INVALID'} | {item['author_id'] or ''} | {item['author_display_name'] or ''} |")
    add("")
    add("## Machine-readable inventory")
    add("")
    add("```json")
    add(json.dumps(inventory, indent=2, sort_keys=True, ensure_ascii=False))
    add("```")
    add("")
    return "\n".join(out)


def main(argv: list[str]) -> int:
    args = set(argv)
    unknown = args - {"--json", "--write", "--check"}
    if unknown or len(args) > 1:
        print("usage: inventory_sample_orcids.py [--json | --write | --check]", file=sys.stderr)
        return 2
    inventory = build_inventory()
    text = render_markdown(inventory)
    if "--json" in args:
        print(json.dumps(inventory, indent=2, sort_keys=True, ensure_ascii=False))
        return 0
    if "--write" in args:
        (REPO_ROOT / OUTPUT_PATH).write_text(text, encoding="utf-8")
        print(f"wrote {OUTPUT_PATH}")
        return 0
    if "--check" in args:
        target = REPO_ROOT / OUTPUT_PATH
        if not target.is_file() or target.read_text(encoding="utf-8") != text:
            print(f"{OUTPUT_PATH} differs from the recomputed inventory", file=sys.stderr)
            return 1
        print("inventory matches")
        return 0
    sys.stdout.write(text)
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
