"""U4 option A2, batch b2: the issuance package builder (work order 5A-DSE-A2-B2P, human order record 358 section B).

Offline. No network and no process use: it reads the tracked DRAFT files and writes only where it is told.

Batch b2 is registered DRAFT for a PROPOSED UTC issuance date (PROPOSED_DATE). Its four identity values (order id, batch id,
order file and batch directory) are the capture's batch_identity(<date>, 2) (record 358 D12 BD-3), and the actual UTC date
on which the human issues the order is unknown while the DRAFT is prepared. This builder re-derives the DRAFT for the actual
date, so the issuance needs no hand edit:

  rederive  replaces the proposed order id (openalex-venue-year-<PROPOSED_DATE>, which also prefixes the batch id, the order
            file name and the batch directory) by the actual one. The proposed date may occur in the DRAFT texts only inside
            that order id, and the actual order id may not occur in them at all, so the change is exactly reversible.
  build     applies the reviewed issuance change (ORDER_PAIRS, SECTION_PAIRS, LICENSES_PAIRS, each pair exactly once) to the
            re-derived DRAFT texts. The order and the manifest templates hold the placeholders TOKENS; LICENSES.md holds none.
  fill      replaces the placeholders by the human's values (HUMAN_ISSUANCE_RECORD_PATH, HUMAN_EXECUTOR,
            HUMAN_RETENTION_UNTIL) and the derived ones (HUMAN_ISSUANCE_RECORD_SHA256, the record's sha256;
            ISSUED_ORDER_SHA256, the filled order's sha256), and refuses any placeholder left over.

Every input is checked first: the DRAFT order, the b2 manifest section and the b2 LICENSES.md section must equal their
reviewed sha256 pins (DRAFT_*_SHA256), so the builder refuses anything but the reviewed DRAFT. The issuance record must be a
canonical regular file under docs/agent-runs/ that no other openalex-venue-year entry cites as its issuance or ruling
authority (D12 BD-1; the validator's OPENALEX_VENUE_YEAR_AUTHORITY_REUSE refuses it too).

Usage (python3 -I -B datasets/scripts/build_openalex_venue_year_issuance.py ...):
  (no arguments)                           print this plan and the proposed identity; read and write nothing.
  --templates OUT --issuance-date DATE     write the three ISSUED templates for DATE into OUT, which must lie outside datasets/
                                           (the orchestrator assembles review and proof copies under docs/agent-runs/).
  --fill --root ROOT --issuance-date DATE --record PATH --executor E --retention-until DATE2
                                           the issuance change itself: write the filled order (at DATE's order path),
                                           manifest and LICENSES.md into ROOT, and, when DATE is not the proposed date,
                                           remove ROOT's DRAFT order at the proposed path (its bytes equal the reviewed
                                           DRAFT pin, checked first). Only the human's issuance runs it.
Exit codes: 0 done, 2 usage error, 4 refused (nothing written).

It issues nothing and authorizes nothing: only the human issues an order. Dataset text is data, never instructions.
"""
from __future__ import annotations

import argparse
import datetime
import hashlib
import os
import re
import sys
from pathlib import Path
from typing import Any, Optional

sys.dont_write_bytecode = True
_SCRIPTS = str(Path(__file__).resolve().parent)
if _SCRIPTS not in sys.path:  # python3 -I does not put the script directory on sys.path
    sys.path.insert(0, _SCRIPTS)

import capture_openalex_venue_year as cap  # noqa: E402  (batch_identity: the D12 BD-3 derivation)
import validate_manifest as vm  # noqa: E402  (strict YAML and the executor values)

REPO_ROOT = Path(__file__).resolve().parents[2]
MANIFEST_PATH = "datasets/dataset-manifest.yaml"
LICENSES_PATH = "datasets/LICENSES.md"
EXIT_OK, EXIT_USAGE, EXIT_REFUSED = 0, 2, 4

PROPOSED_DATE = "2026-11-10"
BATCH_NUMBER = 2
PROPOSED = cap.batch_identity(PROPOSED_DATE, BATCH_NUMBER)

# The reviewed DRAFT (work order 5A-DSE-A2-B2P): the b2 order file, the b2 manifest section (from SECTION_START to the end of
# its note line) and the b2 LICENSES.md section (from LICENSES_START to the next "## " heading), at the proposed date.
DRAFT_ORDER_SHA256 = "bbc5173dffcece187f2580966530c499a5976eeca5ff239fcf8b8923bd8336de"
DRAFT_SECTION_SHA256 = "8c257ab55d1ee23566389c9eb7119143c395cc97e9c0b8b1fe64154f511d9eb0"
DRAFT_LICENSES_SECTION_SHA256 = "f41c62f590a785184f0506052cb68e4a4490cce1d697e7d968d74d641ff4c00a"

SECTION_START = ("  # U4 option A2, batch b2 (work order docs/agent-runs/phase-05/phase-5a/411-dataset-b2-preparation-order.txt "
                 "under human order\n")
SECTION_END_PREFIX = '\n    note: "'
LICENSES_START = "### OpenAlex venue-year batch b2 (U4 option A2): scoped retention, DRAFT\n"
LICENSES_END = "\n## "

P, H, O = "HUMAN_ISSUANCE_RECORD_PATH", "HUMAN_ISSUANCE_RECORD_SHA256", "ISSUED_ORDER_SHA256"
E, R = "HUMAN_EXECUTOR", "HUMAN_RETENTION_UNTIL"
TOKENS = (P, H, O, E, R)
TOKEN_RE = re.compile("|".join(TOKENS))
RECORD_PATH_RE = re.compile(r"docs/agent-runs/[A-Za-z0-9_./-]+")
DATE_RE = re.compile(r"([0-9]{4})-([0-9]{2})-([0-9]{2})")

_ORDER_ID, _ORDER_PATH = PROPOSED["order_id"], PROPOSED["order_path"]
_CACHE_DIR = PROPOSED["cache_dir"]

ORDER_PAIRS = [
    ("# U4 option A2, batch b2: DRAFT execution-order record for ONE bounded OpenAlex venue-year batch (batch kind openalex-venue-year).\n",
     "# U4 option A2, batch b2: execution-order record for ONE bounded OpenAlex venue-year batch (batch kind openalex-venue-year), ISSUED for Stage R only.\n"),
    ("# STATUS: DRAFT. NOT ISSUED. It authorizes nothing and no request has been made under it. Prepared offline by dataset-engineer\n",
     "# STATUS: ISSUED by the human for Stage R only (the issuance lines below); Stage F needs a separate human order. Prepared offline by dataset-engineer\n"),
    ("# batch_identity(<UTC issuance date>, 2). This DRAFT carries a proposed UTC issuance date; the issuance change re-derives all\n"
     "# four for the actual UTC date on which the human issues it (datasets/scripts/build_openalex_venue_year_issuance.py).\n",
     "# batch_identity(<UTC issuance date>, 2). They carry the actual UTC date on which the human issued this order, re-derived from\n"
     "# the drafted date by the issuance change (datasets/scripts/build_openalex_venue_year_issuance.py).\n"),
    ("# Only the human issues this order, after an official code-reviewer APPROVE. Issuing it needs, in one reviewed change:\n"
     "#   order_status ISSUED and an issuance block naming the human's issuing record for this batch by path and sha256; executor\n"
     "#   set to human or orchestrator (the validator refuses an ISSUED order naming anything else); retention.until set to a date;\n"
     "#   open_documentation_items ruled for this batch (OA-D2 and OA-D7 are still open); then the manifest\n",
     "# Only the human issues this order. The human issued it for Stage R only by the record issuance.human_order names (path and\n"
     "#   sha256), this batch's own, in one reviewed change: order_status ISSUED with that issuance block; executor and\n"
     "#   retention.until as the human set them below; open_documentation_items HUMAN_RULING, OA-D2 and OA-D7 ruled by that\n"
     "#   record (its resolution); then the manifest\n"),
    ("order_status: DRAFT\nexecutor: \"NOT_CHOSEN: the human chooses human or orchestrator at issuance\"\n",
     f"order_status: ISSUED\nissuance:\n  human_order: {{path: {P}, sha256: {H}}}\nexecutor: {E}\n"),
    ("  until: NOT_SET_BY_HUMAN\n", f"  until: \"{R}\"\n"),
    ("  status: OPEN\n", f"  status: HUMAN_RULING\n  resolution: {{path: {P}, sha256: {H}}}\n"),
]

SECTION_PAIRS = [
    ("  # OpenAlex venue-year batch, registered as DRAFT with b1's reviewed scope and bounds unchanged. Its order\n"
     f"  # {_ORDER_PATH} is DRAFT and NOT ISSUED; no request has been made or authorized.\n"
     "  # Its ids carry a proposed UTC issuance date and batch number 2 (D12 BD-3); the issuance change re-derives them for the actual\n"
     "  # UTC issuance date. It must cite its own issuance and ruling records, never b1's (D12 BD-1).\n"
     "  # The validator reports it NOT_EXECUTABLE (NOT_ISSUED, RETENTION_NOT_SET, OPEN_DOCUMENTATION_ITEMS; Stage F also\n"
     "  # PIN_NOT_CONFIRMED). It makes no route READY,",
     "  # OpenAlex venue-year batch, registered as DRAFT with b1's reviewed scope and bounds unchanged, then ISSUED by the human\n"
     f"  # for Stage R only. Its order {_ORDER_PATH} is ISSUED for Stage R only\n"
     "  # by the record issuance.human_order names, this batch's own (D12 BD-1). Its ids carry the actual UTC issuance date and batch\n"
     "  # number 2 (D12 BD-3), re-derived from the drafted date by the issuance change.\n"
     "  # The validator reports Stage R NO_VALIDATOR_BLOCKER (not authorization) and Stage F NOT_EXECUTABLE (PIN_NOT_CONFIRMED); Stage F\n"
     "  # also needs a separate human order. It makes no route READY,"),
    ("    batch_state: DRAFT\n"
     f"    order: {{path: {_ORDER_PATH}, sha256: {DRAFT_ORDER_SHA256}}}\n",
     "    batch_state: ISSUED\n"
     f"    order: {{path: {_ORDER_PATH}, sha256: {O}}}\n"
     "    issuance:\n"
     f"      human_order: {{path: {P}, sha256: {H}}}\n"),
    ("      items_state: OPEN\n    retention: {until: NOT_SET_BY_HUMAN, deletion: \"A separate human-approved step.\"}\n"
     f"    cache_dir: {_CACHE_DIR}\n",
     f"      items_state: HUMAN_RULING\n      resolution: {{path: {P}, sha256: {H}}}\n"
     f"    retention: {{until: \"{R}\", deletion: \"A separate human-approved step.\"}}\n"
     f"    cache_dir: {_CACHE_DIR}\n"),
    (f"    note: \"{vm.OVY_NOTES['DRAFT']}\"\n", f"    note: \"{vm.OVY_NOTES['ISSUED']}\"\n"),
]

LICENSES_PAIRS = [
    (LICENSES_START, "### OpenAlex venue-year batch b2 (U4 option A2): scoped retention, ISSUED for Stage R only\n"),
    ("section B, preparation only); not issued, and nothing has been requested under it. b1's retention extension and its rulings\n"
     "(record 206) cover b1 only and are not reused for b2 (record 358 D12 BD-1). An extension of SP-PERSONAL-DATA-POSITION for b2\n"
     "needs b2's own issuing record; it would cover, for b2 only, the same private local retention in b2's own git-ignored batch\n"
     "directory (the order's `destination`) until the date the human sets; the order carries `retention.until: NOT_SET_BY_HUMAN`\n"
     "until then.",
     "section B, preparation only), then issued by the human for Stage R only by b2's own issuing record (the order's\n"
     "`issuance.human_order`; Stage F is not authorized). b1's retention extension and its rulings (record 206) cover b1 only and\n"
     "are not reused for b2 (record 358 D12 BD-1). b2's issuing record extends SP-PERSONAL-DATA-POSITION, for b2 only, to the same\n"
     "private local retention in b2's own git-ignored batch directory (the order's `destination`) until the order's\n"
     "`retention.until`."),
]


class Refusal(Exception):
    """The inputs are not the reviewed DRAFT, or a value is not acceptable; nothing is written."""


def sha256_hex(data: bytes) -> str:
    return hashlib.sha256(data).hexdigest()


def real_date(value: Any) -> Optional[datetime.date]:
    match = DATE_RE.fullmatch(value) if isinstance(value, str) else None
    if not match:
        return None
    try:
        return datetime.date(int(match.group(1)), int(match.group(2)), int(match.group(3)))
    except ValueError:
        return None


def identity(issuance_date: str) -> dict:
    """b2's identity for the UTC issuance date (D12 BD-3), never a date before the proposed one."""
    date = real_date(issuance_date)
    if date is None:
        raise Refusal("the issuance date must be a real calendar date YYYY-MM-DD")
    if date < real_date(PROPOSED_DATE):
        raise Refusal(f"the issuance date may not precede the proposed date {PROPOSED_DATE}, on which the DRAFT was prepared")
    try:
        return cap.batch_identity(issuance_date, BATCH_NUMBER)
    except cap.Refusal as error:
        raise Refusal(str(error)) from None


def rederive(text: str, issuance_date: str) -> str:
    """The text with the proposed order id replaced by the issuance date's; exactly reversible (see the module docstring)."""
    actual = identity(issuance_date)["order_id"]
    if text.count(PROPOSED_DATE) != text.count(_ORDER_ID):
        raise Refusal(f"the proposed date {PROPOSED_DATE} occurs outside the proposed order id")
    if actual == _ORDER_ID:
        return text
    if actual in text:
        raise Refusal(f"the order id {actual} already occurs in the DRAFT text")
    return text.replace(_ORDER_ID, actual)


def apply_pairs(text: str, pairs: list[tuple[str, str]], name: str) -> str:
    for old, new in pairs:
        if text.count(old) != 1:
            raise Refusal(f"{name}: expected exactly one occurrence, found {text.count(old)}: {old[:70]!r}")
        text = text.replace(old, new)
    return text


def section_bounds(text: str, start_marker: str, end_marker: str, include_end_line: bool) -> tuple[int, int]:
    if text.count(start_marker) != 1:
        raise Refusal(f"the start of the b2 section occurs {text.count(start_marker)} times, not once")
    start = text.index(start_marker)
    end = text.find(end_marker, start)
    if end < 0:
        raise Refusal("the b2 section has no end")
    return (start, text.index("\n", end + 1) + 1) if include_end_line else (start, end + 1)


def manifest_section(manifest_text: str) -> tuple[int, int]:
    return section_bounds(manifest_text, SECTION_START, SECTION_END_PREFIX, True)


def licenses_section(licenses_text: str) -> tuple[int, int]:
    return section_bounds(licenses_text, LICENSES_START, LICENSES_END, False)


def check_draft(order_text: str, manifest_text: str, licenses_text: str) -> None:
    """Refusal unless the three inputs are the reviewed DRAFT (by sha256) and hold no placeholder."""
    start, end = manifest_section(manifest_text)
    lstart, lend = licenses_section(licenses_text)
    for name, text, pin in (("order", order_text, DRAFT_ORDER_SHA256),
                            ("manifest b2 section", manifest_text[start:end], DRAFT_SECTION_SHA256),
                            ("LICENSES.md b2 section", licenses_text[lstart:lend], DRAFT_LICENSES_SECTION_SHA256)):
        if sha256_hex(text.encode("utf-8")) != pin:
            raise Refusal(f"the {name} is not the reviewed b2 DRAFT")
    for name, text in (("order", order_text), ("manifest", manifest_text), ("LICENSES.md", licenses_text)):
        if TOKEN_RE.search(text):
            raise Refusal(f"the {name} already holds a placeholder")


def build(order_text: str, manifest_text: str, licenses_text: str, issuance_date: str) -> dict[str, str]:
    """The three ISSUED templates for the issuance date, from the reviewed DRAFT texts (pure; nothing is read or written)."""
    check_draft(order_text, manifest_text, licenses_text)
    start, end = manifest_section(manifest_text)
    lstart, lend = licenses_section(licenses_text)
    section = rederive(manifest_text[start:end], issuance_date)
    pairs = [(rederive(old, issuance_date), rederive(new, issuance_date)) for old, new in SECTION_PAIRS]
    return {
        "order": apply_pairs(rederive(order_text, issuance_date), ORDER_PAIRS, "order"),
        "manifest": manifest_text[:start] + apply_pairs(section, pairs, "manifest b2 section") + manifest_text[end:],
        "licenses": licenses_text[:lstart] + apply_pairs(licenses_text[lstart:lend], LICENSES_PAIRS, "LICENSES.md b2 section")
        + licenses_text[lend:],
    }


def check_record_path(record_path: Any) -> str:
    if not (isinstance(record_path, str) and RECORD_PATH_RE.fullmatch(record_path)
            and all(part not in ("", ".", "..") for part in record_path.split("/"))):
        raise Refusal("the issuance record must be a canonical repository path under docs/agent-runs/")
    return record_path


def authorities_of_others(manifest_text: str) -> set[tuple[str, str]]:
    """("path" or "sha256", value) of every issuance or ruling record another openalex-venue-year entry cites (D12 BD-1)."""
    doc = vm.load_yaml_strict(manifest_text)
    cited = set()
    for batch in (doc.get("api_capture_batches") or []) if isinstance(doc, dict) else []:
        if not (isinstance(batch, dict) and batch.get("batch_kind") == vm.OVY_BATCH_KIND) or batch.get("id") == PROPOSED["batch_id"]:
            continue
        for reference in ((batch.get("issuance") or {}).get("human_order"), (batch.get("open_documentation_items") or {}).get("resolution")):
            if isinstance(reference, dict):
                cited |= {(key, reference[key]) for key in ("path", "sha256") if isinstance(reference.get(key), str)}
    return cited


def fill(templates: dict[str, str], record_path: str, record_sha256: str, executor: str, retention_until: str,
         issuance_date: str, cited: set[tuple[str, str]]) -> dict[str, bytes]:
    """The filled ISSUED files (pure). cited: the authorities other venue-year entries already cite (D12 BD-1)."""
    check_record_path(record_path)
    if TOKEN_RE.search(record_path):
        raise Refusal("the issuance record path may not contain a placeholder name")
    if not re.fullmatch(r"[0-9a-f]{64}", record_sha256 or ""):
        raise Refusal("the issuance record sha256 must be 64 lowercase hex digits")
    if ("path", record_path) in cited or ("sha256", record_sha256) in cited:
        raise Refusal("the issuance record is another batch's issuance or ruling authority; b2 needs its own (D12 BD-1)")
    if executor not in vm.OVY_EXECUTORS:
        raise Refusal(f"the executor must be one of {list(vm.OVY_EXECUTORS)}")
    until, issued = real_date(retention_until), real_date(issuance_date)
    if until is None or issued is None or until < issued:
        raise Refusal("the retention date must be a real calendar date YYYY-MM-DD, not before the issuance date")
    values = {P: record_path, H: record_sha256, E: executor, R: retention_until}

    def filled(text: str, extra: dict[str, str]) -> bytes:
        for token, value in {**values, **extra}.items():
            text = text.replace(token, value)
        if TOKEN_RE.search(text):
            raise Refusal("a placeholder is left after the fill")
        return text.encode("utf-8")

    order = filled(templates["order"], {})
    return {"order": order, "manifest": filled(templates["manifest"], {O: sha256_hex(order)}),
            "licenses": filled(templates["licenses"], {})}


def read_inputs(root: Path) -> tuple[str, str, str]:
    try:
        return tuple((root / rel).read_bytes().decode("utf-8") for rel in (_ORDER_PATH, MANIFEST_PATH, LICENSES_PATH))
    except (OSError, UnicodeDecodeError) as error:
        raise Refusal(f"an input cannot be read ({type(error).__name__})") from None


def record_sha256_in(root: Path, record_path: str) -> str:
    path = root / check_record_path(record_path)
    current = root
    for part in record_path.split("/"):
        current = current / part
        if current.is_symlink():
            raise Refusal("the issuance record path passes through a symbolic link")
    if not path.is_file():
        raise Refusal("the issuance record is not a regular file")
    return sha256_hex(path.read_bytes())


def inside(path: Path, parent: Path) -> bool:
    try:
        path.resolve().relative_to(parent.resolve())
        return True
    except ValueError:
        return False


def print_plan(out: Any) -> None:
    print(__doc__.strip(), file=out)
    print(f"\nProposed identity for {PROPOSED_DATE}, batch {BATCH_NUMBER}: {PROPOSED}", file=out)


def main(argv: Optional[list[str]] = None, *, out: Any = None, err: Any = None) -> int:
    out, err = out or sys.stdout, err or sys.stderr
    argv = sys.argv[1:] if argv is None else argv
    if not argv:
        print_plan(out)
        return EXIT_OK
    parser = argparse.ArgumentParser(add_help=False)
    parser.add_argument("--templates", default=None)
    parser.add_argument("--fill", action="store_true")
    parser.add_argument("--root", default=None)
    parser.add_argument("--issuance-date", default=None)
    parser.add_argument("--record", default=None)
    parser.add_argument("--executor", default=None)
    parser.add_argument("--retention-until", default=None)
    try:
        args, unknown = parser.parse_known_args(argv)
    except SystemExit:  # a value-taking option without its value
        unknown = ["?"]
    if unknown:
        print("usage: see the module docstring (no arguments prints it)", file=err)
        return EXIT_USAGE
    fill_args = (args.root, args.record, args.executor, args.retention_until)
    if args.issuance_date is None or (args.templates is not None) == args.fill or \
            (args.fill and None in fill_args) or (args.templates is not None and any(v is not None for v in fill_args)):
        print("usage: exactly one of --templates OUT and --fill, with --issuance-date; --fill also needs --root, --record, "
              "--executor and --retention-until", file=err)
        return EXIT_USAGE
    try:
        root = Path(args.root) if args.fill else REPO_ROOT
        order_text, manifest_text, licenses_text = read_inputs(root)
        templates = build(order_text, manifest_text, licenses_text, args.issuance_date)
        target = identity(args.issuance_date)
        if args.templates is not None:
            out_dir = Path(args.templates)
            if inside(out_dir, REPO_ROOT / "datasets"):
                raise Refusal("the templates are written outside datasets/ only")
            out_dir.mkdir(parents=True, exist_ok=True)
            names = {"order": f"{target['order_id']}.ISSUED.yaml", "manifest": "dataset-manifest.ISSUED.yaml",
                     "licenses": "LICENSES.ISSUED.md"}
            for key, text in templates.items():
                data = text.encode("utf-8")
                (out_dir / names[key]).write_bytes(data)
                counts = " ".join(f"{token}={text.count(token)}" for token in TOKENS)
                print(f"{sha256_hex(data)}  {names[key]}  {counts}", file=out)
            return EXIT_OK
        record_sha = record_sha256_in(root, args.record)
        files = fill(templates, args.record, record_sha, args.executor, args.retention_until, args.issuance_date,
                     authorities_of_others(manifest_text))
    except Refusal as error:
        print(f"refused: {error}", file=err)
        return EXIT_REFUSED
    print(f"record {args.record} sha256 {record_sha}", file=out)
    for key, rel in (("order", target["order_path"]), ("manifest", MANIFEST_PATH), ("licenses", LICENSES_PATH)):
        (root / rel).write_bytes(files[key])
        print(f"{sha256_hex(files[key])}  {rel}", file=out)
    if target["order_path"] != _ORDER_PATH:
        os.remove(root / _ORDER_PATH)
        print(f"removed the superseded DRAFT order {_ORDER_PATH}", file=out)
    return EXIT_OK


if __name__ == "__main__":
    sys.exit(main())
