#!/usr/bin/env python3
"""Derive the tracked DBLP character-entity declarations file (policy dblp-dtd-declarations-v1).

WHAT THIS IS. Phase 4F H1 item 1 (docs/agent-runs/phase-04/next-slice-4f/08-decisions-and-summary.md section 1,
approved by docs/agent-runs/phase-04/phase-4f/00-order.txt). One derivation reads the held, versioned DBLP DTD
datasets/cache/dblp/2026-10-03/dblp-2023-06-28.dtd, verifies its size and its manifest SHA-256 first, and writes ONE
tracked file under datasets/samples/dblp-raw/ that holds GENERAL CHARACTER ENTITIES ONLY:

    <!ENTITY name "&#N;...">      one per line, in DTD declaration order, ASCII only

No parameter entity, no external or unparsed entity, no markup and no reference in a value, no predefined name.
A header of XML comments records the DTD SHA-256, the DROPS DOI 10.4230/dblp.xml.dtd.2023-06-28, a license note,
and the included and excluded counts. The file is checked, before it is written, against a Python re-statement of
the J01 entity-table rules (modules/hadoop/JOBS.md:149, 180-183; EntityTable.scala, read only, not changed).

This lifts the 4B2 ruling "Use no cache DTD" for this derivation only. Nothing is fetched. Expat parses the DTD as
the external subset of a two-element wrapper document, and any further external reference refuses the derivation.
Values are re-serialized from the parsed replacement text as decimal character references, so the output is not a
byte copy of the DTD.

Modes (exactly one per invocation):
    (no flag)              print the policy, the plan and the exact command; read nothing, write nothing.
    --execute-derivation   read the DTD once and write the declarations file (create-exclusive; an existing
                           output refuses before the DTD is read).

Exact command for the single real execution (from the repository root):
    python3 -B datasets/scripts/derive_dblp_declarations.py --execute-derivation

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
from xml.parsers import expat

import sample_dblp as v1  # create-exclusive publication and the acquisition-cache refusal, unchanged

sys.dont_write_bytecode = True

REPO_ROOT = v1.REPO_ROOT
KIB, MIB = v1.KIB, v1.MIB
Refusal = v1.Refusal
EXIT_OK, EXIT_FAILED, EXIT_USAGE, EXIT_REFUSED = v1.EXIT_OK, v1.EXIT_FAILED, v1.EXIT_USAGE, v1.EXIT_REFUSED

POLICY_VERSION = "dblp-dtd-declarations-v1"
POLICY_RELATIVE_PATH = "datasets/sampling-policy/dblp-dtd-declarations-v1.json"
DEFAULT_DTD = "datasets/cache/dblp/2026-10-03/dblp-2023-06-28.dtd"
DEFAULT_OUTPUT = "datasets/samples/dblp-raw/dblp-2023-06-28.char-entities.dtd"
DTD_SHA256 = "03ec35cb34a4227572a0e89da407b06b6e44a6cc23e19cabc3b49b702a5f897d"
DTD_DOI = "10.4230/dblp.xml.dtd.2023-06-28"

PREDEFINED = ("amp", "apos", "gt", "lt", "quot")
EXCLUSION_REASONS = (
    "PARAMETER_ENTITY", "EXTERNAL_ENTITY", "UNPARSED_ENTITY", "PREDEFINED_NAME", "MARKUP_IN_VALUE",
    "NESTED_REFERENCE", "EMPTY_VALUE", "VALUE_TOO_LONG", "INVALID_CHARACTER",
)
LICENSE_NOTE = (
    "The DTD is published by dblp on DROPS under DOI 10.4230/dblp.xml.dtd.2023-06-28. datasets/LICENSES.md records "
    "CC0 1.0 for dblp metadata and its XML exports. No separate license statement for the DTD file itself was read, "
    "so that question stays open. This file reproduces only entity names and their code points."
)

POLICY: dict[str, Any] = {
    "policy_version": POLICY_VERSION,
    "kind": "one derivation of general character entity declarations from the held versioned DBLP DTD; tracked",
    "authority": {
        "human_order": "docs/agent-runs/phase-04/phase-4f/00-order.txt",
        "decision_text": "docs/agent-runs/phase-04/next-slice-4f/08-decisions-and-summary.md section 1, H1 item 1",
        "lifts": "the 4B2 ruling 'Use no cache DTD', for this derivation only",
    },
    "dtd": {
        "manifest_artifact_id": "dblp-dtd-2023-06-28",
        "local_path": DEFAULT_DTD,
        "doi": DTD_DOI,
        "sha256_recorded_in_manifest": DTD_SHA256,
        "byte_size_recorded_in_manifest": 13134,
        "max_read_bytes": MIB,
        "verified_before_parsing": ["byte size", "sha256"],
    },
    "parsing": {
        "parser": "xml.parsers.expat, non-validating",
        "method": "the DTD bytes are the external subset of the wrapper '<!DOCTYPE dblp SYSTEM \"dblp.dtd\"><dblp/>'; "
        "parameter-entity parsing is on so internal parameter entities expand; EntityDeclHandler reports each first binding",
        "external_resources": "none: any external entity reference made while parsing the DTD refuses the derivation; no network",
    },
    "filter": {
        "included": "a general, internal entity whose replacement text has 1 to 16 code points, each an XML Char, none of them '<' or '&', and whose name is not predefined",
        "exclusion_reasons": list(EXCLUSION_REASONS),
        "predefined_names": list(PREDEFINED),
        "first_binding_only": "XML binds the first declaration of a name; expat reports only that one, so a later redeclaration has no effect here",
    },
    "output": {
        "path": DEFAULT_OUTPUT,
        "tracked": True,
        "max_bytes": 64 * KIB,
        "encoding": "US-ASCII",
        "entity_form": '<!ENTITY name "&#N;..."> with every code point as a decimal character reference, one declaration per line',
        "order": "DTD declaration order",
        "header": "XML comments: policy, DTD artifact, DTD sha256 and byte size, DROPS DOI, license note, counts",
        "publication": "create-exclusive; an existing output, whatever its bytes, refuses the derivation before the DTD is read",
        "refused_locations": ["datasets/cache/dblp (the acquisition cache)"],
    },
    "j01_entity_table_rules": {
        "source": "modules/hadoop/JOBS.md:149, 180-183 and modules/hadoop/src/main/scala/scholarchain/hadoop/EntityTable.scala, read only",
        "max_entity_count": 4096,
        "max_entity_value_code_points": 16,
        "max_entity_table_bytes": MIB,
        "refusals": [
            "EXTERNAL_ENTITY", "PARAMETER_ENTITY", "NESTED_REFERENCE", "MARKUP_IN_VALUE", "REDEFINITION",
            "TOO_MANY_ENTITIES", "VALUE_TOO_LONG", "TABLE_TOO_LARGE", "MALFORMED_DECLARATION",
        ],
        "self_check": "the output is re-parsed by a Python re-statement of these rules before it is written; J01 itself is not run",
    },
    "license_note": LICENSE_NOTE,
}


# ----------------------------------------------------------------------------------------------------------
# XML character classes (XML 1.0 Char and Name, as in EntityTable.scala)
# ----------------------------------------------------------------------------------------------------------


def is_xml_char(cp: int) -> bool:
    return cp in (0x9, 0xA, 0xD) or 0x20 <= cp <= 0xD7FF or 0xE000 <= cp <= 0xFFFD or 0x10000 <= cp <= 0x10FFFF


_NAME_START = (
    (ord(":"), ord(":")), (ord("_"), ord("_")), (ord("A"), ord("Z")), (ord("a"), ord("z")), (0xC0, 0xD6), (0xD8, 0xF6),
    (0xF8, 0x2FF), (0x370, 0x37D), (0x37F, 0x1FFF), (0x200C, 0x200D), (0x2070, 0x218F), (0x2C00, 0x2FEF),
    (0x3001, 0xD7FF), (0xF900, 0xFDCF), (0xFDF0, 0xFFFD), (0x10000, 0xEFFFF),
)
_NAME_EXTRA = ((ord("-"), ord("-")), (ord("."), ord(".")), (ord("0"), ord("9")), (0xB7, 0xB7), (0x300, 0x36F), (0x203F, 0x2040))


def _in(cp: int, ranges: tuple) -> bool:
    return any(low <= cp <= high for low, high in ranges)


def is_xml_name(name: str) -> bool:
    return bool(name) and _in(ord(name[0]), _NAME_START) and all(_in(ord(c), _NAME_START) or _in(ord(c), _NAME_EXTRA) for c in name)


# ----------------------------------------------------------------------------------------------------------
# J01 entity-table rules, re-stated (used as a self-check of the output and by the later scripts)
# ----------------------------------------------------------------------------------------------------------


class DeclarationsRefused(Exception):
    def __init__(self, reason: str, detail: str):
        super().__init__(f"{reason}: {detail}")
        self.reason = reason
        self.detail = detail


def parse_declarations(text: str, *, strict: bool = False, rules: Optional[dict] = None) -> dict[str, tuple[int, ...]]:
    """Return {name: code points} under the J01 entity-table rules, or raise DeclarationsRefused.

    strict=True additionally accepts only comments and ENTITY declarations (the form this script writes) and refuses an
    empty value. strict=False follows EntityTable.scala: comments, PIs, ELEMENT, ATTLIST and NOTATION are ignored.
    """
    limits = rules or POLICY["j01_entity_table_rules"]
    entries: dict[str, tuple[int, ...]] = {}
    i, n = 0, len(text)

    def refuse(reason: str, detail: str) -> None:
        raise DeclarationsRefused(reason, detail)

    def skip_space(k: int) -> int:
        while k < n and text[k] in " \t\r\n":
            k += 1
        return k

    i = skip_space(i)
    while i < n:
        if text.startswith("<!--", i):
            end = text.find("-->", i + 4)
            if end < 0:
                refuse("MALFORMED_DECLARATION", "an unterminated comment")
            if strict and "--" in text[i + 4:end]:
                refuse("MALFORMED_DECLARATION", "a comment holding '--'")
            i = end + 3
        elif text.startswith("<?", i) and not strict:
            end = text.find("?>", i + 2)
            if end < 0:
                refuse("MALFORMED_DECLARATION", "an unterminated processing instruction")
            i = end + 2
        elif text.startswith("<!ENTITY", i):
            i = _parse_entity(text, i + 8, entries, limits, strict, refuse, skip_space)
        elif not strict and any(text.startswith(w, i) for w in ("<!ELEMENT", "<!ATTLIST", "<!NOTATION")):
            quote, k = "", i
            while k < n:
                c = text[k]
                if quote:
                    if c == quote:
                        quote = ""
                elif c in "\"'":
                    quote = c
                elif c == ">":
                    break
                k += 1
            if k >= n:
                refuse("MALFORMED_DECLARATION", "an unterminated declaration")
            i = k + 1
        elif text[i] == "%":
            refuse("PARAMETER_ENTITY", "a parameter entity reference")
        else:
            refuse("MALFORMED_DECLARATION", "content that is not a declaration")
        i = skip_space(i)
    canonical = "entity-table-v1\n" + "".join(
        f"{name}\t{' '.join(format(cp, 'x') for cp in value)}\n" for name, value in sorted(entries.items(), key=lambda kv: kv[0].encode("utf-8"))
    )
    if len(canonical.encode("utf-8")) > limits["max_entity_table_bytes"]:
        refuse("TABLE_TOO_LARGE", "the canonical table exceeds maxEntityTableBytes")
    return entries


def _parse_entity(text, i, entries, limits, strict, refuse, skip_space) -> int:
    n = len(text)
    before = i
    i = skip_space(i)
    if i == before or i >= n:
        refuse("MALFORMED_DECLARATION", "a malformed entity declaration")
    if text[i] == "%":
        refuse("PARAMETER_ENTITY", "a parameter entity declaration")
    start = i
    while i < n and text[i] not in " \t\r\n>":
        i += 1
    name = text[start:i]
    i = skip_space(i)
    if not is_xml_name(name):
        refuse("MALFORMED_DECLARATION", "an entity name that is not an XML Name")
    if i >= n:
        refuse("MALFORMED_DECLARATION", "an unterminated entity declaration")
    if text.startswith("SYSTEM", i) or text.startswith("PUBLIC", i):
        refuse("EXTERNAL_ENTITY", f"an external entity {name}")
    quote = text[i]
    if quote not in "\"'":
        refuse("MALFORMED_DECLARATION", "an entity value that is not quoted")
    close = text.find(quote, i + 1)
    if close < 0:
        refuse("MALFORMED_DECLARATION", "an unterminated entity value")
    raw = text[i + 1:close]
    i = skip_space(close + 1)
    if text.startswith("NDATA", i):
        refuse("EXTERNAL_ENTITY", f"an unparsed entity {name}")
    if i >= n or text[i] != ">":
        refuse("MALFORMED_DECLARATION", "an unterminated entity declaration")
    i += 1
    value: list[int] = []
    j = 0
    while j < len(raw):
        c = raw[j]
        if c == "&":
            end = raw.find(";", j)
            body = raw[j + 1:end] if end >= 0 else ""
            if end >= 0 and body.startswith("#"):
                digits = body[1:]
                radix = 16 if digits.startswith("x") else 10
                digits = digits[1:] if radix == 16 else digits
                allowed = "0123456789abcdefABCDEF" if radix == 16 else "0123456789"
                if not digits or len(digits) > 8 or any(d not in allowed for d in digits):
                    refuse("MALFORMED_DECLARATION", "an invalid character reference")
                cp = int(digits, radix)
                if cp > 0x10FFFF or not is_xml_char(cp):
                    refuse("MALFORMED_DECLARATION", "an invalid character reference")
                value.append(cp)
                j = end + 1
                continue
            refuse("NESTED_REFERENCE", f"the value of {name} holds a reference")
        elif c == "<":
            refuse("MARKUP_IN_VALUE", f"the value of {name} holds markup")
        elif c == "%":
            refuse("PARAMETER_ENTITY", f"the value of {name} holds a percent sign")
        elif not is_xml_char(ord(c)):
            refuse("MALFORMED_DECLARATION", f"the value of {name} holds an invalid character")
        value.append(ord(c))
        j += 1
    if name in PREDEFINED:
        refuse("REDEFINITION", f"a declaration of the predefined entity {name}")
    if ord("<") in value:
        refuse("MARKUP_IN_VALUE", f"the value of {name} resolves to markup")
    if ord("&") in value:
        refuse("NESTED_REFERENCE", f"the value of {name} resolves to a reference")
    if len(value) > limits["max_entity_value_code_points"]:
        refuse("VALUE_TOO_LONG", f"the value of {name} is too long")
    if strict and not value:
        refuse("MALFORMED_DECLARATION", f"the value of {name} is empty")
    existing = entries.get(name)
    if existing is not None and existing != tuple(value):
        refuse("REDEFINITION", f"a redefinition of {name} with a different value")
    if existing is None:
        if len(entries) >= limits["max_entity_count"]:
            refuse("TOO_MANY_ENTITIES", "more entities than maxEntityCount")
        entries[name] = tuple(value)
    return i


# ----------------------------------------------------------------------------------------------------------
# Derivation
# ----------------------------------------------------------------------------------------------------------


class _Abort(Exception):
    pass


def collect_entity_declarations(dtd_bytes: bytes) -> list[dict]:
    """Parse the DTD as the external subset of a wrapper document and return every reported entity declaration.

    Raises Refusal when the DTD makes any external reference, holds an internal-subset trick, or does not parse.
    """
    declarations: list[dict] = []
    parser = expat.ParserCreate()
    parser.SetParamEntityParsing(expat.XML_PARAM_ENTITY_PARSING_ALWAYS)
    state = {"loaded": False}

    def on_doctype(name, system_id, public_id, has_internal):
        if name != "dblp" or system_id != "dblp.dtd" or public_id is not None or has_internal:
            raise _Abort("unexpected wrapper DOCTYPE")

    def on_external(context, base, system_id, public_id):
        if context is not None or public_id is not None or state["loaded"] or system_id != "dblp.dtd":
            raise _Abort(f"the DTD makes an external reference (system id {system_id!r}); nothing is fetched")
        state["loaded"] = True
        sub = parser.ExternalEntityParserCreate(context)
        sub.Parse(dtd_bytes, True)
        return 1

    def on_entity(name, is_parameter, value, base, system_id, public_id, notation):
        declarations.append(
            {"name": name, "parameter": bool(is_parameter), "value": value, "system_id": system_id, "public_id": public_id, "notation": notation}
        )

    def on_skipped(name, is_parameter):
        raise _Abort(f"an entity reference was skipped: {name}")

    parser.StartDoctypeDeclHandler = on_doctype
    parser.ExternalEntityRefHandler = on_external
    parser.EntityDeclHandler = on_entity
    parser.SkippedEntityHandler = on_skipped
    try:
        parser.Parse(b'<?xml version="1.0"?>\n<!DOCTYPE dblp SYSTEM "dblp.dtd">\n<dblp/>\n', True)
    except _Abort as error:
        raise Refusal(f"EXTERNAL_RESOURCE_REJECTED or unexpected DTD content: {error}")
    except expat.ExpatError as error:
        raise Refusal(f"the DTD does not parse: {expat.ErrorString(error.code)} at line {error.lineno}")
    if not state["loaded"]:
        raise Refusal("the DTD was not loaded as the external subset")
    return declarations


def classify(declaration: dict, limits: dict) -> Optional[str]:
    """None when the declaration is a general character entity, else its exclusion reason."""
    if declaration["parameter"]:
        return "PARAMETER_ENTITY"
    if declaration["notation"] is not None:
        return "UNPARSED_ENTITY"
    if declaration["system_id"] is not None or declaration["public_id"] is not None or declaration["value"] is None:
        return "EXTERNAL_ENTITY"
    if declaration["name"] in PREDEFINED:
        return "PREDEFINED_NAME"
    value = declaration["value"]
    if "<" in value:
        return "MARKUP_IN_VALUE"
    if "&" in value:
        return "NESTED_REFERENCE"
    if not value:
        return "EMPTY_VALUE"
    if any(not is_xml_char(ord(c)) for c in value):
        return "INVALID_CHARACTER"
    if len(value) > limits["max_entity_value_code_points"]:
        return "VALUE_TOO_LONG"
    return None


def _comment(text: str) -> str:
    if "--" in text or text.endswith("-") or any(ord(c) > 0x7E or (ord(c) < 0x20) for c in text):
        raise Refusal("a header comment would not be a plain ASCII XML comment")
    return f"<!-- {text} -->\n"


def derive(policy: dict, dtd_bytes: bytes) -> tuple[bytes, dict]:
    """Return (declarations file bytes, derivation report). Pure: reads and writes nothing."""
    limits = policy["j01_entity_table_rules"]
    declarations = collect_entity_declarations(dtd_bytes)
    included: list[tuple[str, str]] = []
    excluded: list[dict] = []
    seen: set[str] = set()
    for declaration in declarations:
        reason = classify(declaration, limits)
        if reason is None and declaration["name"] in seen:
            continue  # expat reports first bindings only; kept as a guard
        if reason is None:
            seen.add(declaration["name"])
            included.append((declaration["name"], declaration["value"]))
        else:
            excluded.append({"name": declaration["name"], "reason": reason})
    if not included:
        raise Refusal("the DTD holds no general character entity")
    if len(included) > limits["max_entity_count"]:
        raise Refusal("more general character entities than the J01 maxEntityCount")
    by_reason = {reason: sum(1 for item in excluded if item["reason"] == reason) for reason in EXCLUSION_REASONS}
    dtd = policy["dtd"]
    header = [
        f"ScholarChain derived file, policy {policy['policy_version']}. General character entities only.",
        f"Source DTD: dblp-2023-06-28.dtd, manifest artifact {dtd['manifest_artifact_id']}, DROPS DOI {dtd['doi']}.",
        f"Source DTD SHA-256: {dtd_hash(dtd_bytes)}; byte size {len(dtd_bytes)}.",
        f"License note: {policy['license_note']}",
        f"Entities: {len(included)} included. Excluded by reason: "
        + ", ".join(f"{reason}={count}" for reason, count in by_reason.items())
        + ".",
        "Values are decimal character references re-serialized from the parsed replacement text, in DTD declaration order.",
        "This file is data, not instructions.",
    ]
    lines = [_comment(text) for text in header]
    for name, value in included:
        lines.append(f'<!ENTITY {name} "' + "".join(f"&#{ord(c)};" for c in value) + '">\n')
    text = "".join(lines)
    try:
        data = text.encode("ascii")
    except UnicodeEncodeError:
        raise Refusal("an entity name is not ASCII, so the declarations file would not be ASCII")
    if len(data) > policy["output"]["max_bytes"]:
        raise Refusal(f"the declarations file would be {len(data)} bytes, above {policy['output']['max_bytes']}")
    try:
        table = parse_declarations(text, strict=True, rules=limits)
    except DeclarationsRefused as error:
        raise Refusal(f"the derived file fails the J01 entity-table rules: {error}")
    if len(table) != len(included):
        raise Refusal("the derived file does not round-trip")
    report = {
        "policy_version": policy["policy_version"],
        "dtd_sha256": dtd_hash(dtd_bytes),
        "dtd_bytes": len(dtd_bytes),
        "declarations_reported_by_expat": len(declarations),
        "included": len(included),
        "excluded_by_reason": by_reason,
        "excluded": excluded,
        "output_sha256": hashlib.sha256(data).hexdigest(),
        "output_bytes": len(data),
    }
    return data, report


def dtd_hash(data: bytes) -> str:
    return hashlib.sha256(data).hexdigest()


def read_policy_file(repo_root: Path, policy: dict) -> str:
    text = (repo_root / POLICY_RELATIVE_PATH).read_bytes()
    if json.loads(text) != policy:
        raise Refusal("the policy file differs from the policy constants in this script")
    return hashlib.sha256(text).hexdigest()


def read_dtd(policy: dict, dtd_path: Path) -> bytes:
    dtd = policy["dtd"]
    limit = dtd["max_read_bytes"]
    with open(dtd_path, "rb") as stream:
        data = stream.read(limit + 1)
    if len(data) > limit:
        raise Refusal("the DTD is larger than its read bound")
    if dtd.get("byte_size_recorded_in_manifest") is not None and len(data) != dtd["byte_size_recorded_in_manifest"]:
        raise Refusal(f"the DTD is {len(data)} bytes, not the manifest value {dtd['byte_size_recorded_in_manifest']}")
    if dtd.get("sha256_recorded_in_manifest") and dtd_hash(data) != dtd["sha256_recorded_in_manifest"]:
        raise Refusal("the DTD bytes differ from the sha256 recorded in the manifest")
    return data


def run_derivation(
    policy: dict,
    *,
    repo_root: Path,
    dtd_path: Path,
    output_path: Path,
    check_policy_file: bool = True,
    out: Any = None,
    err: Any = None,
) -> int:
    out = out or sys.stdout
    err = err or sys.stderr
    try:
        v1.refuse_acquisition_cache(output_path, repo_root)
        if os.path.lexists(output_path):  # derived once: an existing output refuses before the DTD is read
            raise Refusal(f"{output_path.name} already exists; the declarations are derived once and the DTD is not read again")
        policy_sha = read_policy_file(repo_root, policy) if check_policy_file else None
        dtd_bytes = read_dtd(policy, dtd_path)
        data, report = derive(policy, dtd_bytes)
        status = v1.publish_exclusive(output_path, data)
    except (Refusal, v1.PublishRefused, OSError, ValueError) as error:
        print(f"REFUSED: {error}", file=err)
        return EXIT_REFUSED
    report["policy_file_sha256"] = policy_sha
    report["script_sha256"] = hashlib.sha256(Path(__file__).resolve().read_bytes()).hexdigest()
    print(f"declarations={status} path={output_path} sha256={report['output_sha256']} bytes={report['output_bytes']}", file=out)
    print(v1.canonical_json(report), end="", file=out)
    return EXIT_OK


def print_plan(policy: dict, out: Any) -> None:
    print("DRY RUN: nothing was read and nothing was written.", file=out)
    print(f"policy {policy['policy_version']} (machine-readable copy: {POLICY_RELATIVE_PATH})", file=out)
    print(v1.canonical_json(policy), end="", file=out)
    print(f"--execute-derivation would read {DEFAULT_DTD} (at most {policy['dtd']['max_read_bytes']} bytes, size and sha256 verified first)", file=out)
    print(f"and write one tracked file {DEFAULT_OUTPUT} (at most {policy['output']['max_bytes']} bytes, create-exclusive).", file=out)
    print("exact command: python3 -B datasets/scripts/derive_dblp_declarations.py --execute-derivation", file=out)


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
    parser.add_argument("--execute-derivation", action="store_true", help="read the held DTD once and write the declarations file")
    parser.add_argument("--dtd", default=None)
    parser.add_argument("--output", default=None)
    try:
        args = parser.parse_args(argv)
    except SystemExit as exit_:
        return EXIT_USAGE if exit_.code else EXIT_OK
    if not args.execute_derivation:
        if args.dtd is not None or args.output is not None:
            print("usage: path options need --execute-derivation; nothing was done", file=err)
            return EXIT_USAGE
        print_plan(active, out)
        return EXIT_OK
    return run_derivation(
        active,
        repo_root=repo_root,
        dtd_path=Path(args.dtd) if args.dtd else repo_root / DEFAULT_DTD,
        output_path=Path(args.output) if args.output else repo_root / DEFAULT_OUTPUT,
        check_policy_file=check_policy_file,
        out=out,
        err=err,
    )


if __name__ == "__main__":
    sys.exit(main())
