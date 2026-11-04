#!/usr/bin/env python3
"""Independent vectors for the journal-venue stable ID (test-engineer, work order 4F-T2).

Run as:  python3 -I -B tests/contracts/tools/gen_journal_venue_vectors.py [--check]

Never import this file: -B keeps the interpreter from writing __pycache__, and nothing imports it.
Standard library only (hashlib, json, os, sys). Build variant under test: contractTests, Scala 3,
against `core` only; core212 is not exercised by contractTests.

Every value below is derived from the frozen specification D1 as quoted in the work order, and from
nothing else. This script reads nothing from modules/core and shares no code with it. Rules:

    function  StableIds.venueIdFromJournalName(source, normalizedName)
    field(s)  = <UTF-8 byte length in decimal>:<UTF-8 bytes>,
    preimage  = field("scholarchain.venue-journal") field("v1") field(source.wire)
                field(normalizedName)
    id        = "scv1:" + first 32 lowercase hex characters of SHA-256(preimage)
    wires     DBLP for SourceType.Dblp, OPENALEX for SourceType.OpenAlex
    input     hashed as given, no folding of any kind
    Left      null, an unpaired surrogate, "" and whitespace-only input give a Left at path
              normalizedName, with no throw
    booktitle venueIdFromName keeps the same framing with tag "scholarchain.venue", unchanged

The collision probe reuses, unchanged, the inputs of the `venue-name` vector of the existing file
id-vectors.independent.json (written by gen_id_vectors.py, also test-engineer). This script reads
that file, recomputes its booktitle ID with the booktitle tag, and stops if the stored ID disagrees.

The output file is ASCII (non-ASCII is written as JSON escapes). Inputs of the Left cases are written
as space-separated UTF-16 code units in hex (the "units" encoding) so that unpaired surrogates survive
the file; a null "units" value means a null argument. With --check the script regenerates in memory
and exits 1 if the committed file differs.
"""
import hashlib
import json
import os
import sys

RES = os.path.normpath(os.path.join(
    os.path.dirname(os.path.abspath(__file__)),
    "..", "src", "test", "resources", "contracts",
))
OUT = "journal-venue-vectors.independent.json"
ID_VECTORS = "id-vectors.independent.json"

JOURNAL_TAG = "scholarchain.venue-journal"
BOOKTITLE_TAG = "scholarchain.venue"
SCHEME = "v1"
PREFIX = "scv1"
WIRES = {"Dblp": "DBLP", "OpenAlex": "OPENALEX"}


def field(s):
    b = s.encode("utf-8")
    return str(len(b)).encode("ascii") + b":" + b + b","


def preimage(tag, fields):
    return b"".join(field(x) for x in [tag, SCHEME] + list(fields))


def stable_id(tag, wire, name):
    pre = preimage(tag, [wire, name])
    digest = hashlib.sha256(pre).hexdigest()
    return pre, digest, PREFIX + ":" + digest[:32]


def journal_vector(name, purpose, wire, normalized_name):
    pre, digest, ident = stable_id(JOURNAL_TAG, wire, normalized_name)
    return {
        "name": name,
        "purpose": purpose,
        "inputs": {"source": wire, "normalizedName": normalized_name},
        "normalizedNameUtf8Hex": normalized_name.encode("utf-8").hex(),
        "tag": JOURNAL_TAG,
        "fields": [wire, normalized_name],
        "preimageHex": pre.hex(),
        "sha256": digest,
        "id": ident,
    }


def units(text):
    """UTF-16 code units in hex, space-separated; None stays None (a null argument)."""
    if text is None:
        return None
    raw = text.encode("utf-16-be", "surrogatepass")
    return " ".join("%04x" % int.from_bytes(raw[i:i + 2], "big") for i in range(0, len(raw), 2))


def load_booktitle_vector():
    with open(os.path.join(RES, ID_VECTORS), encoding="utf-8") as fh:
        doc = json.load(fh)
    found = [v for v in doc["vectors"] if v["name"] == "venue-name"]
    assert len(found) == 1, "venue-name vector must occur exactly once in " + ID_VECTORS
    v = found[0]
    assert v["tag"] == BOOKTITLE_TAG, v["tag"]
    wire, name = v["inputs"]["source"], v["inputs"]["normalizedName"]
    _, _, recomputed = stable_id(BOOKTITLE_TAG, wire, name)
    assert recomputed == v["id"], (recomputed, v["id"])
    return v


def main():
    booktitle = load_booktitle_vector()
    bt_wire = booktitle["inputs"]["source"]
    bt_name = booktitle["inputs"]["normalizedName"]

    plain = "journal of contract studies"
    vectors = [
        journal_vector("journal-plain-dblp", "plain", "DBLP", plain),
        journal_vector("journal-plain-openalex", "source-differs", "OPENALEX", plain),
        journal_vector("journal-collision-probe-booktitle-inputs", "collision-probe", bt_wire,
                       bt_name),
        journal_vector("journal-multibyte-openalex", "multibyte", "OPENALEX",
                       "tạp chí khoa học 学報 \U0001f600"),
        journal_vector("journal-framing-colon-comma", "framing", "DBLP",
                       "acta: series a, part 2:3,"),
        journal_vector("journal-framing-embedded-fields", "framing", "DBLP",
                       "2:v1,4:DBLP,1:x,"),
        journal_vector("journal-case-not-folded", "case", "DBLP", "Journal Of Contract Studies"),
        journal_vector("journal-padding-hashed-as-given", "as-given", "DBLP", " " + plain + " "),
    ]

    by = {v["name"]: v for v in vectors}
    ids = [v["id"] for v in vectors]
    assert len(set(ids)) == len(ids), "journal IDs must be pairwise distinct"
    probe = by["journal-collision-probe-booktitle-inputs"]
    assert probe["id"] != booktitle["id"]
    assert by["journal-plain-dblp"]["id"] != by["journal-plain-openalex"]["id"]
    assert by["journal-plain-dblp"]["id"] != by["journal-case-not-folded"]["id"]
    # the multibyte name holds a supplementary code point, so UTF-16 and UTF-8 lengths differ
    mb = by["journal-multibyte-openalex"]["inputs"]["normalizedName"]
    assert len(mb.encode("utf-8")) != len(mb.encode("utf-16-le")) // 2
    assert all(len(i) == len(PREFIX) + 1 + 32 for i in ids)

    hostile = [
        ("null", None),
        ("empty", ""),
        ("space", " "),
        ("tab", "\t"),
        ("newline", "\n"),
        ("mixed-ascii-whitespace", " \t\r\n "),
        ("lone-high-surrogate", "\ud800"),
        ("lone-low-surrogate", "\udc00"),
        ("high-surrogate-inside-name", "journal \udbff of contracts"),
        ("low-surrogate-at-end", "journal of contracts\udfff"),
        ("reversed-surrogate-pair", "\udc00\ud800"),
    ]
    lefts = []
    for wire in ["DBLP", "OPENALEX"]:
        for label, text in hostile:
            lefts.append({"name": label + "-" + wire.lower(), "source": wire, "units": units(text),
                          "path": "normalizedName"})

    doc = {
        "generator": "tests/contracts/tools/gen_journal_venue_vectors.py",
        "workOrder": "4F-T2",
        "buildVariant": "contractTests (Scala 3) against core only",
        "function": "scholarchain.domain.StableIds.venueIdFromJournalName",
        "framing": "preimage = field(tag) field(\"v1\") field(source.wire) field(normalizedName);"
                   " field(s) = <utf8 length>:<utf8>, ; id = \"scv1:\" + first 32 hex of"
                   " sha256(preimage)",
        "journalTag": JOURNAL_TAG,
        "booktitleTag": BOOKTITLE_TAG,
        "sourceWires": WIRES,
        "synthetic": True,
        "booktitleReference": {
            "file": ID_VECTORS,
            "name": booktitle["name"],
            "inputs": booktitle["inputs"],
            "id": booktitle["id"],
        },
        "vectors": vectors,
        "lefts": lefts,
    }
    return json.dumps(doc, indent=1, ensure_ascii=True) + "\n"


if __name__ == "__main__":
    text = main()
    path = os.path.join(RES, OUT)
    if "--check" in sys.argv:
        try:
            with open(path, encoding="utf-8") as fh:
                committed = fh.read()
        except FileNotFoundError:
            sys.stderr.write("missing: " + OUT + "\n")
            sys.exit(1)
        if committed != text:
            sys.stderr.write("differs from regeneration: " + OUT + "\n")
            sys.exit(1)
        print("identical (1 file)")
    else:
        with open(path, "w", encoding="utf-8", newline="\n") as fh:
            fh.write(text)
        print("wrote " + path)
