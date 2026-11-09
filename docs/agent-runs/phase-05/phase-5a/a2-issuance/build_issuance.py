"""Scratch builder (work order 5A-DSE-8, git-ignored): derive the prepared ISSUED files from the tracked DRAFT files.

Every replacement is an exact string that must occur exactly once. Placeholders (human inputs): HUMAN_ISSUANCE_RECORD_PATH,
HUMAN_ISSUANCE_RECORD_SHA256. Derived token (manifest only): ISSUED_ORDER_SHA256 = sha256 of the filled ISSUED order.
Usage: python3 -I -B build_issuance.py <repo root> <output dir>
"""
import hashlib
import sys
from pathlib import Path

ROOT, OUT = Path(sys.argv[1]), Path(sys.argv[2])
P, H, O = "HUMAN_ISSUANCE_RECORD_PATH", "HUMAN_ISSUANCE_RECORD_SHA256", "ISSUED_ORDER_SHA256"
DRAFT_ORDER_SHA = "dda08b497e11f583805cafe72c4e5b78cfb667fd733169c588df929390ab2ddf"
DRAFT_LICENSES_SHA = "5e4e86f676f57abd775f259e64ae9d9e31c3ecc09016c14e9685aaf1bc505256"

ORDER = [
    ("# U4 option A2: DRAFT execution-order record for ONE bounded OpenAlex venue-year batch (batch kind openalex-venue-year).\n",
     "# U4 option A2: execution-order record for ONE bounded OpenAlex venue-year batch (batch kind openalex-venue-year), ISSUED for Stage R only.\n"),
    ("# STATUS: DRAFT. NOT ISSUED. It authorizes nothing and no request has been made under it. Prepared offline by dataset-engineer\n",
     "# STATUS: ISSUED by the human for Stage R only (lines 15 to 19); Stage F needs a separate human order. Prepared offline by dataset-engineer\n"),
    ("# Only the human issues this order, after an official code-reviewer APPROVE. Issuing it needs, in one reviewed change:\n"
     "#   order_status ISSUED and an issuance block naming the human's issuing order by path and sha256; executor set to human or\n"
     "#   orchestrator (the validator refuses an ISSUED order naming anything else); retention.until set to a date; open_documentation_items ruled (OA-D2 and OA-D7 are still open); then the manifest\n",
     "# Only the human issues this order. The human issued it for Stage R only by the record issuance.human_order names (path and\n"
     "#   sha256), in one reviewed change: order_status ISSUED with that issuance block; executor orchestrator; retention.until\n"
     "#   2026-11-26; open_documentation_items HUMAN_RULING, OA-D2 and OA-D7 ruled by that record (its resolution); then the manifest\n"),
    ("order_status: DRAFT\nexecutor: \"NOT_CHOSEN: the human chooses human or orchestrator at issuance\"\n",
     f"order_status: ISSUED\nissuance:\n  human_order: {{path: {P}, sha256: {H}}}\nexecutor: orchestrator\n"),
    ("  until: NOT_SET_BY_HUMAN\n", "  until: \"2026-11-26\"\n"),
    ("  status: OPEN\n", f"  status: HUMAN_RULING\n  resolution: {{path: {P}, sha256: {H}}}\n"),
]

MANIFEST = [
    ("  # venue-year batch of the new batch kind openalex-venue-year, registered as DRAFT. Its order\n"
     "  # datasets/acquisition-orders/openalex-venue-year-2026-11-08.yaml is DRAFT and NOT ISSUED; no request has been made or authorized.\n"
     "  # The validator reports it NOT_EXECUTABLE (NOT_ISSUED, RETENTION_NOT_SET, OPEN_DOCUMENTATION_ITEMS; Stage F also\n"
     "  # PIN_NOT_CONFIRMED). It makes no route READY, clears no readiness blocker (OpenAlex stays BLOCKED), and is not counted in\n",
     "  # venue-year batch of the new batch kind openalex-venue-year, registered as DRAFT and then ISSUED by the human for Stage R only. Its order\n"
     "  # datasets/acquisition-orders/openalex-venue-year-2026-11-08.yaml is ISSUED for Stage R only by the record issuance.human_order names.\n"
     "  # The validator reports Stage R NO_VALIDATOR_BLOCKER (not authorization) and Stage F NOT_EXECUTABLE (PIN_NOT_CONFIRMED); Stage F\n"
     "  # also needs a separate human order. It makes no route READY, clears no readiness blocker (OpenAlex stays BLOCKED), and is not counted in\n"),
    ("    batch_state: DRAFT\n"
     f"    order: {{path: datasets/acquisition-orders/openalex-venue-year-2026-11-08.yaml, sha256: {DRAFT_ORDER_SHA}}}\n",
     "    batch_state: ISSUED\n"
     f"    order: {{path: datasets/acquisition-orders/openalex-venue-year-2026-11-08.yaml, sha256: {O}}}\n"
     "    issuance:\n"
     f"      human_order: {{path: {P}, sha256: {H}}}\n"),
    ("      items_state: OPEN\n    retention: {until: NOT_SET_BY_HUMAN, deletion: \"A separate human-approved step.\"}\n"
     "    cache_dir: datasets/cache/openalex/openalex-venue-year-2026-11-08-b1/\n",
     f"      items_state: HUMAN_RULING\n      resolution: {{path: {P}, sha256: {H}}}\n"
     "    retention: {until: \"2026-11-26\", deletion: \"A separate human-approved step.\"}\n"
     "    cache_dir: datasets/cache/openalex/openalex-venue-year-2026-11-08-b1/\n"),
    ("    note: \"DRAFT: the order is not issued, and no request has been made or authorized. Not executable. Separate from every earlier batch, whose rules are unchanged.\"\n",
     "    note: \"ISSUED by the human: each stage runs at most once, and Stage F needs the confirmed source pin. Separate from every earlier batch, whose rules are unchanged.\"\n"),
]

LICENSES = [
    ("### OpenAlex venue-year batch (U4 option A2): scoped retention, DRAFT\n",
     "### OpenAlex venue-year batch (U4 option A2): scoped retention, ISSUED for Stage R only\n"),
    ("Prepared under human order `docs/agent-runs/phase-05/phase-5a/90-human-order-commit-obligation4-u4.txt` (U4, preparation\n"
     "phase); not issued, and nothing has been requested. If the human issues the order, its text (record 80 section 3, A2 item 3)\n",
     "Prepared under human order `docs/agent-runs/phase-05/phase-5a/90-human-order-commit-obligation4-u4.txt` (U4, preparation\n"
     "phase); issued by the human for Stage R only, with retention.until 2026-11-26 (the order's issuance.human_order names the issuing record; Stage F is not authorized). Its text (record 80 section 3, A2 item 3)\n"),
]


def apply(text, pairs, name):
    for old, new in pairs:
        count = text.count(old)
        if count != 1:
            raise SystemExit(f"{name}: expected exactly one occurrence, found {count}: {old[:80]!r}")
        text = text.replace(old, new)
    return text


def sha(data):
    return hashlib.sha256(data).hexdigest()


order_src = (ROOT / "datasets/acquisition-orders/openalex-venue-year-2026-11-08.yaml").read_bytes()
licenses_src = (ROOT / "datasets/LICENSES.md").read_bytes()
manifest_src = (ROOT / "datasets/dataset-manifest.yaml").read_bytes()
assert sha(order_src) == DRAFT_ORDER_SHA, "tracked order is not the reviewed DRAFT"
assert sha(licenses_src) == DRAFT_LICENSES_SHA, "tracked LICENSES.md is not the reviewed file"
for src, name in ((order_src, "order"), (licenses_src, "licenses"), (manifest_src, "manifest")):
    for token in (P, H, O):
        assert token.encode() not in src, f"{name} already holds {token}"

OUT.mkdir(parents=True, exist_ok=True)
outputs = {
    "openalex-venue-year-2026-11-08.ISSUED.yaml": apply(order_src.decode("utf-8"), ORDER, "order"),
    "dataset-manifest.ISSUED.yaml": apply(manifest_src.decode("utf-8"), MANIFEST, "manifest"),
    "LICENSES.ISSUED.md": apply(licenses_src.decode("utf-8"), LICENSES, "licenses"),
}
for name, text in outputs.items():
    (OUT / name).write_bytes(text.encode("utf-8"))
    print(f"{sha(text.encode('utf-8'))}  {name}  placeholders P={text.count(P)} H={text.count(H)} O={text.count(O)}")
print(f"source manifest sha256 {sha(manifest_src)}")
