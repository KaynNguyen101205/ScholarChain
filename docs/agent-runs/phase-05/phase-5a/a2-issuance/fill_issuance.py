"""Scratch fill step (work order 5A-DSE-8, git-ignored): place the prepared ISSUED files with the placeholders filled.

Usage: python3 -I -B fill_issuance.py <issuance dir> <target repo root> <issuance record path, repo-relative under docs/agent-runs/>
1. H = sha256 of <target root>/<record path>.
2. ISSUED order = template with HUMAN_ISSUANCE_RECORD_PATH -> record path and HUMAN_ISSUANCE_RECORD_SHA256 -> H.
3. O = sha256 of the filled ISSUED order.
4. ISSUED manifest = template with the same two values and ISSUED_ORDER_SHA256 -> O.
5. LICENSES.md = the template unchanged (it holds no placeholder).
Each file is written to its tracked path under <target root>, and its sha256 is printed.
"""
import hashlib
import re
import sys
from pathlib import Path

SRC, ROOT, RECORD = Path(sys.argv[1]), Path(sys.argv[2]), sys.argv[3]
assert re.fullmatch(r"docs/agent-runs/[A-Za-z0-9_./-]+", RECORD) and ".." not in RECORD.split("/"), "record path form"
H = hashlib.sha256((ROOT / RECORD).read_bytes()).hexdigest()


def fill(text, extra=()):
    for token, value in (("HUMAN_ISSUANCE_RECORD_PATH", RECORD), ("HUMAN_ISSUANCE_RECORD_SHA256", H)) + tuple(extra):
        text = text.replace(token, value)
    assert not re.search(r"HUMAN_ISSUANCE_RECORD_(PATH|SHA256)|ISSUED_ORDER_SHA256", text), "placeholder left"
    return text.encode("utf-8")


order = fill((SRC / "openalex-venue-year-2026-11-08.ISSUED.yaml").read_text(encoding="utf-8"))
O = hashlib.sha256(order).hexdigest()
manifest = fill((SRC / "dataset-manifest.ISSUED.yaml").read_text(encoding="utf-8"), (("ISSUED_ORDER_SHA256", O),))
licenses = (SRC / "LICENSES.ISSUED.md").read_bytes()
print(f"record {RECORD} sha256 {H}")
for rel, data in (("datasets/acquisition-orders/openalex-venue-year-2026-11-08.yaml", order),
                  ("datasets/dataset-manifest.yaml", manifest), ("datasets/LICENSES.md", licenses)):
    (ROOT / rel).write_bytes(data)
    print(f"{hashlib.sha256(data).hexdigest()}  {rel}")
