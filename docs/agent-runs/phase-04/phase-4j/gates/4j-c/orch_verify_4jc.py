"""Orchestrator's independent check of the 4J-C pinned fixture runs against the frozen 4J-B oracle.

Reads only explicit paths: the frozen expected file and the two pinned run trees under
modules/hadoop/target/4j/fixture-runs/{s2,s1}/. Writes nothing except stdout.
"""
import hashlib
import json
import os
import sys

ROOT = "/home/namkhanh/ScholarChain"
EXPECTED = os.path.join(ROOT, "tests/adversarial/hadoop/src/test/resources/expected/graph-export.expected.json")
EXPECTED_SHA = "9a3ddcf66d6abe01e8986222c608a4a6144aebe4e7805a0d026642a69e6090d4"
RUNS = {"S2": "s2", "S1": "s1"}
TABLES = ["authorships", "pairs", "teams", "works"]
UPSTREAM = {
    "works": ("DblpExtractJob", "works"),
    "teams": ("PublicationTeamJob", "teams"),
    "authorships": ("PublicationTeamJob", "authorships"),
    "pairs": ("CoauthorPairExpansionJob", "pairs"),
}

problems = []


def sha(b):
    return hashlib.sha256(b).hexdigest()


def lines_of(data):
    if not data:
        return []
    if not data.endswith(b"\n"):
        problems.append("a file does not end with LF")
    return data.split(b"\n")[:-1]


raw = open(EXPECTED, "rb").read()
if sha(raw) != EXPECTED_SHA:
    print("FROZEN EXPECTED FILE HASH MISMATCH")
    sys.exit(2)
expected = {i["name"]: i for i in json.loads(raw)["inputs"]}

for name, sub in RUNS.items():
    exp = expected[name]
    snap = exp["snapshot"]
    up_id = exp["pinnedRunIds"]["upstreamRunId"]
    ex_id = exp["pinnedRunIds"]["exportRunId"]
    base = os.path.join(ROOT, "modules/hadoop/target/4j/fixture-runs", sub)
    export_root = os.path.join(base, "export", "snapshot=" + snap, "run=" + ex_id, "GraphCandidateExportJob", "output")
    up_run = os.path.join(base, "dblp", "snapshot=" + snap, "run=" + up_id)
    manifest_bytes = open(os.path.join(export_root, "graph-export-manifest.json"), "rb").read()
    manifest = json.loads(manifest_bytes)
    print("%s manifest sha256:%s" % (name, sha(manifest_bytes)))

    # content equals the frozen predicted content (parsed equality).
    if manifest["content"] != json.loads(exp["manifestContent"]["text"]):
        problems.append(name + ": manifest content differs from frozen manifestContent")
    # counts equal frozen counts.
    for k, v in exp["counts"].items():
        if manifest["content"].get(k) != v:
            problems.append("%s: count %s = %r, frozen %r" % (name, k, manifest["content"].get(k), v))
    if manifest["run"]["exportRunId"] != ex_id or manifest["run"]["upstream"]["runId"] != up_id:
        problems.append(name + ": run ids differ from pinned")

    # files: order, existence, bytes, sha256.
    files = manifest["run"]["files"]
    paths = [f["path"] for f in files]
    if paths != sorted(paths, key=lambda p: p.encode("utf-8")) or len(set(paths)) != len(paths):
        problems.append(name + ": files not strictly ascending by unsigned UTF-8")
    by_part = {}
    for f in files:
        data = open(os.path.join(export_root, f["path"]), "rb").read()
        if len(data) != f["bytes"] or "sha256:" + sha(data) != f["sha256"]:
            problems.append("%s: %s bytes/sha mismatch" % (name, f["path"]))
        table, ydir = f["path"].split("/")[0], f["path"].split("/")[1]
        by_part.setdefault((table, ydir[len("year="):]), []).extend(lines_of(data))

    # per table / partition: exact line multisets against the frozen predicted lines.
    exp_tables = {t["name"]: t for t in exp["tables"]}
    export_table_lines = {}
    for t in TABLES:
        et = exp_tables[t]
        got_parts = sorted(v for (tb, v) in by_part if tb == t)
        exp_parts = sorted(p["value"] for p in et["partitions"])
        if got_parts != exp_parts:
            problems.append("%s %s: partitions %s != frozen %s" % (name, t, got_parts, exp_parts))
        all_lines = []
        for p in et["partitions"]:
            got = sorted(by_part.get((t, p["value"]), []))
            want = sorted(l.encode("utf-8") for l in p["lines"])
            if got != want:
                problems.append("%s %s %s: line multiset differs" % (name, t, p["value"]))
            if len(got) != p["rowCount"]:
                problems.append("%s %s %s: rowCount" % (name, t, p["value"]))
            all_lines.extend(got)
        if len(all_lines) != et["rowCount"]:
            problems.append("%s %s: table rowCount" % (name, t))
        export_table_lines[t] = sorted(all_lines)
        print("  %-11s rows %4d partitions %2d" % (t, len(all_lines), len(et["partitions"])))

    # byte preservation: exported lines == upstream lines (multisets), per table.
    for t, (job, out) in UPSTREAM.items():
        d = os.path.join(up_run, job, "output", out)
        up_lines = []
        for fn in sorted(os.listdir(d)):
            if fn.startswith("part-"):
                up_lines.extend(lines_of(open(os.path.join(d, fn), "rb").read()))
        if sorted(up_lines) != export_table_lines[t]:
            problems.append("%s %s: exported lines differ from upstream lines" % (name, t))
        print("  byte-preserved %-11s %4d upstream lines" % (t, len(up_lines)))

if problems:
    print("PROBLEMS (%d):" % len(problems))
    for p in problems:
        print("  " + p)
    sys.exit(1)
print("ALL CHECKS PASSED")
