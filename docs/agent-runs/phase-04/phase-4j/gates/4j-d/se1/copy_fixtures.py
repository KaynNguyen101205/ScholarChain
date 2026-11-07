#!/usr/bin/env python3
# 4J-D-SE-1 fixture copy (spark-engineer). Standard library only. Run from the repository root as
#   python3 -I -B modules/spark/target/4j-d/copy_fixtures.py
# It copies ONLY the closed file set of 14 B-7 (c) from the two pinned pre-repair 4J-C runs:
# the part files listed in each run's graph-export-manifest.json run.files, plus that manifest.
# It writes fixture-provenance.json, verifies exact membership, source-to-copy byte equality against
# both the source and the fixture-runs.sha256 inventory, and the absence of absolute paths, then
# writes modules/spark/target/4j-d/fixture-copy.sha256. Any failure exits 1 before or after copying;
# it never deletes anything.
import hashlib
import json
import os
import re
import shutil
import sys

ROOT = os.getcwd()
INVENTORY = "docs/agent-runs/phase-04/phase-4j/gates/4j-c/fixture-runs.sha256"
INVENTORY_SHA = "aac6e022f516fec0e41aeb2d8fc6deb36e35e25441729e687fab7327cfba2358"
HANDOFF = "docs/agent-runs/phase-04/phase-4j/26-4j-c-review-and-handoff.md"
HANDOFF_PACKAGE = "docs/agent-runs/phase-04/phase-4j/gates/4j-c/handoff-package.sha256"
ORDER = "docs/agent-runs/phase-04/phase-4j/27-order-4j-d.txt"
COMMIT = "c356db28efa23894bf61fb4f7a0a6973a3db1968"
OUT = "modules/spark/target/4j-d/fixture-copy.sha256"

RUNS = [
    {
        "name": "S2",
        "src": "modules/hadoop/target/4j/fixture-runs/s2/export/snapshot=2026-10-03/"
        "run=run-0000000000000000000000004a020e01/GraphCandidateExportJob/output",
        "dest": "modules/spark/src/test/resources/graph-export",
        "sampleId": "dblp-real-prefix-subset-v2",
        "input": "datasets/samples/dblp-real/dblp-real-sample.xml",
        "declarations": None,
        "evidenceClass": "REAL_RESERIALIZED",
        "snapshot": "2026-10-03",
        "upstreamRunId": "run-0000000000000000000000004a020d01",
        "exportRunId": "run-0000000000000000000000004a020e01",
        "orcidIds": 1,
    },
    {
        "name": "S1",
        "src": "modules/hadoop/target/4j/fixture-runs/s1/export/snapshot=2026-10-03-raw-s1/"
        "run=run-0000000000000000000000004a010e01/GraphCandidateExportJob/output",
        "dest": "modules/spark/src/test/resources/graph-export-s1",
        "sampleId": "dblp-raw-verbatim-subset-v1",
        "input": "datasets/samples/dblp-raw/dblp-raw-subset-v1.part-01.xml",
        "declarations": "datasets/samples/dblp-raw/dblp-2023-06-28.char-entities.dtd",
        "evidenceClass": "REAL_RAW_EXTRACT",
        "snapshot": "2026-10-03-raw-s1",
        "upstreamRunId": "run-0000000000000000000000004a010d01",
        "exportRunId": "run-0000000000000000000000004a010e01",
        "orcidIds": 13,
    },
]

ABS_TEXT = re.compile(
    r"(^|[^A-Za-z0-9._:/-])/(home|tmp|Users|mnt|usr|var|opt|root|etc|private|proc|srv)/"
    r"|file:/|[A-Za-z]:\\\\|\.\./"
)


def fail(msg):
    print("FAIL: " + msg)
    sys.exit(1)


def sha(path):
    h = hashlib.sha256()
    with open(path, "rb") as f:
        for chunk in iter(lambda: f.read(1 << 16), b""):
            h.update(chunk)
    return h.hexdigest()


def strings(node):
    if isinstance(node, str):
        yield node
    elif isinstance(node, list):
        for x in node:
            yield from strings(x)
    elif isinstance(node, dict):
        for k, v in node.items():
            yield k
            yield from strings(v)


def absolute_problem(text, values):
    m = ABS_TEXT.search(text)
    if m:
        return "text matches an absolute-path pattern: " + repr(m.group(0))
    for s in values:
        if s.startswith("/") or s.startswith("~") or s.startswith("file:") or re.match(r"^[A-Za-z]:[\\/]", s):
            return "a JSON string is an absolute path: " + repr(s[:80])
    return None


def main():
    if sha(INVENTORY) != INVENTORY_SHA:
        fail("inventory pin mismatch")
    inventory = {}
    with open(INVENTORY, encoding="utf-8") as f:
        for line in f:
            digest, path = line.rstrip("\n").split("  ", 1)
            inventory[path] = digest
    if len(inventory) != 96:
        fail("inventory has %d entries, not 96" % len(inventory))

    out_lines = []
    used_inventory = set()
    for run in RUNS:
        src, dest = run["src"], run["dest"]
        manifest_src = src + "/graph-export-manifest.json"
        with open(manifest_src, "rb") as f:
            manifest_bytes = f.read()
        manifest = json.loads(manifest_bytes.decode("utf-8"))
        if manifest["run"]["exportRunId"] != run["exportRunId"]:
            fail(run["name"] + ": exportRunId differs")
        if manifest["run"]["upstream"]["runId"] != run["upstreamRunId"]:
            fail(run["name"] + ": upstream runId differs")
        if manifest["content"]["snapshot"] != run["snapshot"]:
            fail(run["name"] + ": snapshot differs")
        if manifest["content"]["evidenceClass"] != run["evidenceClass"]:
            fail(run["name"] + ": evidence class differs")
        if manifest["run"]["producingCommit"] != COMMIT:
            fail(run["name"] + ": producing commit differs")
        listed = [f["path"] for f in manifest["run"]["files"]]
        if len(listed) != len(set(listed)):
            fail(run["name"] + ": repeated listed path")
        to_copy = listed + ["graph-export-manifest.json"]

        # Every source file must be in the inventory and match it, before anything is copied.
        for rel in to_copy:
            if rel.startswith("/") or ".." in rel.split("/"):
                fail(run["name"] + ": unsafe listed path " + rel)
            key = src + "/" + rel
            if key not in inventory:
                fail(run["name"] + ": not in the inventory: " + key)
            if sha(key) != inventory[key]:
                fail(run["name"] + ": source differs from the inventory: " + key)
            used_inventory.add(key)
        for f in manifest["run"]["files"]:
            p = src + "/" + f["path"]
            if os.path.getsize(p) != f["bytes"] or "sha256:" + sha(p) != f["sha256"]:
                fail(run["name"] + ": source differs from its manifest entry: " + f["path"])

        if os.path.exists(dest):
            fail(dest + " already exists; this script never overwrites or deletes")
        for rel in to_copy:
            target = dest + "/" + rel
            os.makedirs(os.path.dirname(target), exist_ok=True)
            shutil.copyfile(src + "/" + rel, target)  # content only, no metadata, no .crc

        # Provenance sidecar: repository-relative paths only.
        source = {
            "sampleId": run["sampleId"],
            "path": run["input"],
            "bytes": os.path.getsize(run["input"]),
            "sha256": "sha256:" + sha(run["input"]),
        }
        decl = None
        if run["declarations"]:
            decl = {
                "path": run["declarations"],
                "bytes": os.path.getsize(run["declarations"]),
                "sha256": "sha256:" + sha(run["declarations"]),
            }
        orcids = set()
        works_rows = 0
        for f in manifest["run"]["files"]:
            if f["table"] != "works":
                continue
            with open(src + "/" + f["path"], encoding="utf-8") as fh:
                for line in fh:
                    works_rows += 1
                    for a in json.loads(line)["authors"]:
                        for i in a["sourceAuthorIds"]:
                            orcids.add((a["mentionId"], i))
        if len(orcids) != run["orcidIds"]:
            fail("%s: %d DBLP-asserted ORCID assertions, expected %d" % (run["name"], len(orcids), run["orcidIds"]))
        provenance = {
            "kind": "graph-export-fixture-provenance",
            "fixture": run["name"],
            "fixtureRoot": dest,
            "writtenBy": "spark-engineer",
            "workOrder": "4J-D-SE-1",
            "authority": {"path": ORDER, "sha256": "sha256:" + sha(ORDER)},
            "source": source,
            "declarations": decl,
            "evidenceClass": run["evidenceClass"],
            "snapshot": run["snapshot"],
            "level": "MENTION",
            "upstreamRunId": run["upstreamRunId"],
            "exportRunId": run["exportRunId"],
            "upstreamPolicyVersion": manifest["content"]["upstreamPolicyVersion"],
            "exportPolicyVersion": manifest["content"]["exportPolicyVersion"],
            "producingCommit": COMMIT,
            "producingTree": "The pinned run was produced on an uncommitted working tree based on commit "
            + COMMIT
            + ", by the pre-repair 4J-C J09 code (GraphCandidateExportJob as pinned in "
            "docs/agent-runs/phase-04/phase-4j/gates/4j-c/delta-4j-c.sha256). It was not regenerated. "
            "The 4J-C repair did not touch the success path; that the repaired code would write "
            "byte-identical files is inferred, not observed (26 section 3.5).",
            "sourceExportRoot": src,
            "graphExportManifestSha256": "sha256:" + hashlib.sha256(manifest_bytes).hexdigest(),
            "fixtureRuns": {"path": INVENTORY, "sha256": "sha256:" + INVENTORY_SHA, "entries": 96},
            "handoff": {
                "path": HANDOFF,
                "sha256": "sha256:" + sha(HANDOFF),
                "package": {"path": HANDOFF_PACKAGE, "sha256": "sha256:" + sha(HANDOFF_PACKAGE)},
            },
            "copied": {
                "rule": "14 B-7 (c): the part files listed in graph-export-manifest.json run.files, "
                "at their relative paths, and graph-export-manifest.json itself, byte for byte",
                "partFiles": len(listed),
            },
            "excluded": [
                "run-manifest.json",
                "run-outcome.json",
                "job-completion.json",
                "_SUCCESS",
                ".crc sidecars",
                "_*.tmp",
                "_*.revoked",
                "the upstream dblp run tree",
                "hadoop-tmp",
            ],
            "retention": "Human decision H-A (docs/agent-runs/phase-04/phase-4j/18-order-4j-b.txt): these two "
            "fixtures only may retain the full reviewed work-v1 fields of the tracked DBLP sample (titles, "
            "normalized titles, DOIs, source URLs, venue IDs, record types, author names and DBLP-asserted "
            "ORCID iDs), with the existing row bytes and source attribution preserved.",
            "orcidAttribution": "DBLP-asserted ORCID iDs are provider assertions in works.authors[].sourceAuthorIds, "
            "attributed by each row's provenance to its DBLP source record. They are never a researcherId, and no "
            "match decision was made. Mention-author assertions in this fixture: %d." % len(orcids),
            "graphSemantics": "Human decision H-B: mention level only. Each author occurrence is a separate mention "
            "node; the mention-pair graph is a disjoint union of per-work cliques. Researcher identity is deferred.",
        }
        text = json.dumps(provenance, indent=2, ensure_ascii=False) + "\n"
        with open(dest + "/fixture-provenance.json", "w", encoding="utf-8", newline="\n") as f:
            f.write(text)

        # Exact destination membership (walking only this fixture directory).
        expected = set(to_copy) | {"fixture-provenance.json"}
        present = set()
        for dirpath, dirnames, filenames in os.walk(dest):
            for n in filenames:
                present.add(os.path.relpath(os.path.join(dirpath, n), dest).replace(os.sep, "/"))
        if present != expected:
            fail(run["name"] + ": membership differs: extra %s missing %s" % (sorted(present - expected), sorted(expected - present)))

        # Byte equality: copy == source == inventory.
        for rel in to_copy:
            c = sha(dest + "/" + rel)
            if c != sha(src + "/" + rel) or c != inventory[src + "/" + rel]:
                fail(run["name"] + ": copy differs: " + rel)

        # No absolute path anywhere: text level and JSON string level, every file.
        for rel in sorted(expected):
            with open(dest + "/" + rel, encoding="utf-8") as fh:
                body = fh.read()
            values = []
            if rel.endswith(".json"):
                values = list(strings(json.loads(body)))
            else:
                for line in body.split("\n"):
                    if line:
                        values.extend(strings(json.loads(line)))
            problem = absolute_problem(body, values)
            if problem:
                fail(run["name"] + ": " + rel + ": " + problem)

        for rel in sorted(expected):
            out_lines.append(sha(dest + "/" + rel) + "  " + dest + "/" + rel)
        print("%s: copied %d part files + manifest; membership %d files exact; works rows %d; ORCID assertions %d; no absolute path"
              % (run["name"], len(listed), len(expected), works_rows, len(orcids)))

    if len(used_inventory) != 96:
        fail("only %d of 96 inventory entries were matched by the two closed sets" % len(used_inventory))
    with open(OUT, "w", encoding="utf-8", newline="\n") as f:
        f.write("\n".join(out_lines) + "\n")
    print("inventory entries matched by the closed sets: %d of 96" % len(used_inventory))
    print("wrote " + OUT + " (%d entries)" % len(out_lines))


if __name__ == "__main__":
    main()
