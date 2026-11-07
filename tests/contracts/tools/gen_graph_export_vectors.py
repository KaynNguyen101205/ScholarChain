#!/usr/bin/env python3
"""Independent contract vectors for graph-export-manifest-v1 and GraphExportCanonical
(test-engineer, work order 4J-B-TE-1).

Run from the repository root as:

    python3 -I -B tests/contracts/tools/gen_graph_export_vectors.py [--check]

Never import this file. Standard library only (collections, copy, hashlib, json, os, re, sys,
unicodedata). No network, no sbt, nothing under the module source trees: the module-tree path
prefix does not occur in this file.

Writes tests/contracts/src/test/resources/contracts/graph-export-vectors.independent.json, in the
shape of candidate-digest-vectors.independent.json (generator, command, workOrder, synthetic, rule,
vectors), plus the explicit assumptions this generator made beyond the text of phase-4j 12 s4.1.
With --check it regenerates in memory and exits 1 if the committed file differs. Exit 3 means a
self-check failed: every manifestValid text must pass, and every manifestRefused text must fail,
this file's own validator, which encodes the assumptions below.

Kinds:
  manifestValid    graph-export-manifest-v1 texts that decode, validate and re-encode byte for byte
  manifestRefused  texts that decode or validate to a Left (12 s4.1, 19 S-2)
  mask             the canonical function: maskLine, digest, digestPair and builder operations
                   (12 s4.2, 14 B-4, B-10)
  partition        year to label, label validity and label order

Inputs read by explicit path: tests/adversarial/hadoop/src/test/resources/expected/
graph-export.expected.json (test-engineer's frozen expected values; its row lines are proven
byte-exact by that tool's --format-proof).
"""
import collections
import copy
import hashlib
import json
import os
import re
import sys
import unicodedata

WORK_ORDER = "4J-B-TE-1"
GENERATOR = "tests/contracts/tools/gen_graph_export_vectors.py"
COMMAND = "python3 -I -B " + GENERATOR
OUT = "tests/contracts/src/test/resources/contracts/graph-export-vectors.independent.json"
EXPECTED = "tests/adversarial/hadoop/src/test/resources/expected/graph-export.expected.json"

SCHEMA = "graph-export-manifest-v1"
MASK_TOKEN = "MASKED-RUN-ID"
NULL_PARTITION = "__HIVE_DEFAULT_PARTITION__"
EMPTY_DIGEST = "sha256:e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855"
EXPORT_POLICY = "graph-export-v1"
UPSTREAM_POLICY = "dblp-slice-v2"
PRODUCING_COMMIT = "c356db28efa23894bf61fb4f7a0a6973a3db1968"
MIN_YEAR, MAX_YEAR = 1000, 9999
MAX_COUNT = 2 ** 53
TABLES = ["authorships", "pairs", "teams", "works"]
RECORD_SCHEMA = {"authorships": "authorship-v1", "pairs": "coauthor-pair-candidate-v1",
                 "teams": "publication-team-v1", "works": "work-v1"}
ROW_UNIT = {"authorships": "MENTION", "pairs": "MENTION_PAIR", "teams": "WORK", "works": "WORK"}
MASKED_PATHS = {"authorships": ["provenance.runId"], "pairs": ["provenance.runId"],
                "teams": ["provenance.runId"],
                "works": ["provenance.runId", "authors[*].provenance.runId"]}
EVIDENCE = ["REAL_RESERIALIZED", "SYNTHETIC", "REAL_RAW_EXTRACT"]
COUNT_NAMES = ["workNodeCount", "mentionNodeCount", "authoredEdgeCount", "mentionPairEdgeCount",
               "isolatedMentionCount", "zeroAuthorWorkCount"]
JOBS = ["DblpExtractJob", "PublicationTeamJob", "CoauthorPairExpansionJob"]
NON_IDENTITY_FIELDS = [
    {"paths": ["works:authors[*].rawName", "works:authors[*].normalizedName"],
     "label": "DBLP source text (homonym digits included) / its folding; provider assertion; "
              "not an identity; no match decision"},
    {"paths": ["works:authors[*].sourceAuthorIds"],
     "label": "DBLP-asserted ORCID from the orcid attribute; token check only; never a "
              "researcherId"},
    {"paths": ["works:authors[*].homonymSuffix"],
     "label": "always null under dblp-slice-v1/v2; not parsed"},
    {"paths": ["authorships:researcherId", "authorships:resolution", "authorships:confidence"],
     "label": "null, meaning \"not evaluated\""},
    {"paths": ["works:authors[*].mentionId", "authorships:mentionId", "teams:mentionIds[*]",
               "pairs:mentionIdA", "pairs:mentionIdB"],
     "label": "one occurrence (workId, position, rawName); never a person ID"},
]
CONTENT_KEYS = (["level", "source", "snapshot", "evidenceClass", "matchDecisions",
                 "upstreamPolicyVersion", "exportPolicyVersion", "partitionColumn",
                 "nullPartitionValue", "maskToken", "tables"] + COUNT_NAMES +
                ["nonIdentityFields"])
TABLE_KEYS = ["name", "recordSchemaVersion", "rowUnit", "rowCount", "maskedPaths",
              "maskedDigest", "partitions"]
RUN_KEYS = ["exportRunId", "producingCommit", "upstream", "exportJobCompletionSha256", "files",
            "provenance"]
UPSTREAM_KEYS = ["runId", "snapshot", "runCompletionSha256", "jobCompletionSha256s",
                 "runOutcomeSha256", "runManifestSha256"]
FILE_KEYS = ["table", "path", "bytes", "sha256"]
PROVENANCE_KEYS = ["schemaVersion", "producer", "sources", "sourcesPointer", "runId",
                   "policyVersion", "modelVersion", "promptVersion", "textHash"]

RUN_ID = re.compile(r"^run-[0-9a-f]{32}\Z")
DIGEST = re.compile(r"^sha256:[0-9a-f]{64}\Z")
COMMIT = re.compile(r"^[0-9a-f]{40}\Z")
LABEL = re.compile(r"^[0-9]{4}\Z")
PART = re.compile(r"^part-r-[0-9]{5}\Z")

ASSUMPTIONS = [
    ("A-1", "The manifest is one JSON object with exactly schemaVersion, content and run, in "
            "that order. A valid text is the compact rendering (no whitespace, keys in the order "
            "below, raw UTF-8, integers as bare numbers); decode then encode must reproduce it "
            "byte for byte (canonical: true). Key order alone is never a refusal reason."),
    ("A-2", "content holds, in order: level, source, snapshot, evidenceClass, matchDecisions, "
            "upstreamPolicyVersion, exportPolicyVersion, partitionColumn, nullPartitionValue, "
            "maskToken, tables, then the six 12 s3.2 counts as DIRECT content fields (no wrapper "
            "object) in the order workNodeCount, mentionNodeCount, authoredEdgeCount, "
            "mentionPairEdgeCount, isolatedMentionCount, zeroAuthorWorkCount, then "
            "nonIdentityFields. The 12 s3.2 duplicates row is not a manifest field."),
    ("A-3", "level MENTION, source DBLP, matchDecisions NONE, partitionColumn year, "
            "nullPartitionValue __HIVE_DEFAULT_PARTITION__ and maskToken MASKED-RUN-ID are pinned "
            "constants: any other value is refused. evidenceClass is exactly one of "
            "REAL_RESERIALIZED, SYNTHETIC, REAL_RAW_EXTRACT. snapshot, upstreamPolicyVersion and "
            "exportPolicyVersion are strings; no vector varies them except the snapshot "
            "agreement of A-10."),
    ("A-4", "Each tables entry holds, in order: name, recordSchemaVersion, rowUnit, rowCount, "
            "maskedPaths, maskedDigest, partitions. tables is exactly authorships, pairs, teams, "
            "works in that order, with the pinned schema, rowUnit and maskedPaths; works' "
            "maskedPaths are [provenance.runId, authors[*].provenance.runId] in that order (12 "
            "s4.2 text order)."),
    ("A-5", "Each partitions entry is {value, rowCount}. value is the bare label: four ASCII "
            "digits within 1000..9999, or __HIVE_DEFAULT_PARTITION__; never the directory form "
            "year=YYYY. Partitions are strictly ascending by unsigned UTF-8 (a repeat is "
            "refused), so the null token sorts last. Every partition rowCount is at least 1 "
            "(non-empty partitions only)."),
    ("A-6", "works and teams have identical partition lists (values and rowCounts). The "
            "partition values of authorships and of pairs are each a subset of works'."),
    ("A-7", "Manifest-internal count identities (14 B-15): workNodeCount = works.rowCount = "
            "teams.rowCount; mentionNodeCount = authoredEdgeCount = authorships.rowCount; "
            "mentionPairEdgeCount = pairs.rowCount; each table's partition rowCounts sum to its "
            "rowCount. isolatedMentionCount and zeroAuthorWorkCount obey the count rule only: no "
            "vector asserts a relation for them."),
    ("A-8", "The count rule (19 S-2): every rowCount, partition rowCount, files[].bytes and "
            "12 s3.2 count is a JSON integer n with 0 <= n <= 2^53. 1.5, a string, null, a "
            "boolean, -1 and 2^53+1 are refused. Every validator sum is exact; the wrapped sum of "
            "2,048 partitions at 2^53 plus one at 5 (2^64+5, which wraps to 5 in a Long) is "
            "refused, never accepted."),
    ("A-9", "nonIdentityFields is an array of {paths, label} objects and is a pinned constant "
            "(the value in every manifestValid text). Labels are 12 s3.3 verbatim without "
            "backticks; rawName and normalizedName share one entry because 12 s3.3 gives them one "
            "label. The mentionId entry lists the five places a mention ID occurs; 12 s3.3 names "
            "only 'mentionId', so that path list is test-engineer's reading."),
    ("A-10", "run holds, in order: exportRunId, producingCommit, upstream, "
             "exportJobCompletionSha256, files, provenance. producingCommit is 40 lowercase hex. "
             "upstream holds, in order: runId, snapshot, runCompletionSha256, "
             "jobCompletionSha256s, runOutcomeSha256, runManifestSha256, and upstream.snapshot "
             "must equal content.snapshot. jobCompletionSha256s is an object keyed by job name, "
             "exactly DblpExtractJob, PublicationTeamJob, CoauthorPairExpansionJob in that "
             "order."),
    ("A-11", "Every digest field (maskedDigest, files[].sha256, exportJobCompletionSha256 and "
             "the upstream digests) is sha256: + 64 lowercase hex."),
    ("A-12", "A RunId is run- + 32 lowercase hex (exportRunId, upstream.runId, "
             "provenance.runId)."),
    ("A-13", "Each files entry holds, in order: table, path, bytes, sha256. path is "
             "<table>/year=<value>/part-r-<5 digits>, relative to the export root, where <table> "
             "equals the entry's table and <value> is a listed partition of that table. A leading "
             "/, a .. segment, a repeated path, a file under an unlisted partition, a mismatched "
             "table and a listed partition with no file are refused. Valid texts list files in "
             "ascending path order; unsorted files are not asserted either way."),
    ("A-14", "run.provenance is the provenance-v1 field set (schemaVersion, producer, sources, "
             "sourcesPointer, runId, policyVersion, modelVersion, promptVersion, textHash) with "
             "producer GraphCandidateExportJob, sources [], sourcesPointer upstream-dblp-run, "
             "runId = exportRunId, policyVersion = exportPolicyVersion, and the last three null."),
    ("A-15", "An empty table has rowCount 0, partitions [] and maskedDigest equal to the "
             "empty-content digest; rowCount 0 with any partition, or with any other digest, is "
             "refused."),
    ("A-16", "mask/builder: the streaming builder takes already-masked canonical lines in the "
             "given order; a line equal to its predecessor is accepted (duplicates kept), a line "
             "below it in unsigned UTF-8 is refused. mask/digest: the function masks each row, "
             "sorts by unsigned UTF-8 and digests; its input order does not matter."),
    ("A-17", "The run sections of manifestValid texts are illustrative only: each partition has "
             "one file part-r-00000 whose bytes and sha256 are those of the sorted unmasked "
             "partition content, and every completion digest is the SHA-256 of a fixed label. "
             "They predict no real J09 file."),
    ("A-18", "mask/maskLine Left cases are asserted as Left only; which step fails (codec decode, "
             "canonical re-encode, path resolution or the RunId check) is not asserted."),
]


# ---- helpers ---------------------------------------------------------------------------------------


class SelfCheckError(Exception):
    pass


def check(cond, msg):
    if not cond:
        raise SelfCheckError(msg)


def u8(s):
    return s.encode("utf-8")


def sort_u8(xs):
    return sorted(xs, key=u8)


def sha(b):
    return "sha256:" + hashlib.sha256(b).hexdigest()


def jdump(obj):
    return json.dumps(obj, separators=(",", ":"), ensure_ascii=False)


def read(path):
    with open(os.path.join(os.getcwd(), path), "rb") as fh:
        return fh.read()


def OD(*kv):
    return collections.OrderedDict(kv)


# ---- the independent mask oracle (tree walk; 12 s4.2, 14 B-4) --------------------------------------


class MaskLeft(Exception):
    pass


def mask_path(node, steps):
    step, rest = steps[0], steps[1:]
    if step.endswith("[*]"):
        name = step[:-3]
        if not isinstance(node, dict) or not isinstance(node.get(name), list):
            raise MaskLeft(name + " is not an array")
        for el in node[name]:
            mask_path(el, rest)
        return
    if not isinstance(node, dict) or step not in node:
        raise MaskLeft(step + " does not resolve")
    if not rest:
        if not isinstance(node[step], str) or not RUN_ID.match(node[step]):
            raise MaskLeft(step + " is not a RunId")
        node[step] = MASK_TOKEN
        return
    mask_path(node[step], rest)


def mask_line(table, line):
    try:
        tree = json.loads(line)
    except ValueError:
        raise MaskLeft("not JSON")
    if not isinstance(tree, dict) or jdump(tree) != line:
        raise MaskLeft("not canonical")
    if tree.get("schemaVersion") != RECORD_SCHEMA[table]:
        raise MaskLeft("wrong record schema")
    for p in MASKED_PATHS[table]:
        mask_path(tree, p.split("."))
    return jdump(tree)


def content_bytes(masked):
    return b"".join(u8(x) + b"\n" for x in sort_u8(masked))


def table_digest(table, lines):
    return sha(content_bytes([mask_line(table, x) for x in lines]))


def builder(lines):
    for a, b in zip(lines, lines[1:]):
        if u8(b) < u8(a):
            return None
    return sha(b"".join(u8(x) + b"\n" for x in lines))


# ---- a minimal work-v1 renderer for zero-author vector rows (same layout as the proven rows) -------


def fold(s):
    return unicodedata.normalize("NFC", unicodedata.normalize("NFC", s).strip().lower())


def provenance(producer, key, snapshot, run_id, policy):
    return OD(("schemaVersion", "provenance-v1"), ("producer", producer),
              ("sources", [OD(("sourceType", "DBLP"), ("snapshot", snapshot),
                              ("recordId", key))]),
              ("sourcesPointer", None), ("runId", run_id), ("policyVersion", policy),
              ("modelVersion", None), ("promptVersion", None), ("textHash", None))


def zero_author_work(key, title, year, snapshot, run_id):
    return jdump(OD(("schemaVersion", "work-v1"), ("workId", "dblp:" + key), ("source", "DBLP"),
                    ("sourceRecordId", key), ("title", title), ("normalizedTitle", fold(title)),
                    ("year", year), ("venueId", None), ("doi", None), ("arxivId", None),
                    ("recordType", "inproceedings"), ("sourceUrls", []), ("authors", []),
                    ("abstractTextRef", None),
                    ("provenance", provenance("DblpExtractJob", key, snapshot, run_id,
                                              UPSTREAM_POLICY))))


def retree(line, edit):
    t = json.loads(line, object_pairs_hook=collections.OrderedDict)
    edit(t)
    return jdump(t)


# ---- the independent validator (encodes A-1 to A-15) ----------------------------------------------


def is_count(v):
    return isinstance(v, int) and not isinstance(v, bool) and 0 <= v <= MAX_COUNT


def label_ok(v):
    return isinstance(v, str) and (v == NULL_PARTITION or
                                   (LABEL.match(v) is not None and MIN_YEAR <= int(v) <= MAX_YEAR))


def strict_loads(text):
    def hook(pairs):
        keys = [k for k, _ in pairs]
        if len(keys) != len(set(keys)):
            raise ValueError("duplicate key")
        return collections.OrderedDict(pairs)

    def no_const(c):
        raise ValueError("non-finite number " + c)
    return json.loads(text, object_pairs_hook=hook, parse_constant=no_const)


def validate(text):
    """A list of violations; empty means valid."""
    v = []
    try:
        m = strict_loads(text)
    except ValueError as e:
        return ["parse: " + str(e)]

    def keys(obj, want, where):
        if not isinstance(obj, dict):
            v.append(where + ": not an object")
            return False
        if set(obj) != set(want):
            v.append(where + ": fields %s" % sorted(set(obj) ^ set(want)))
            return False
        return True

    def count(x, where):
        if not is_count(x):
            v.append(where + ": count rule")

    def digest(x, where):
        if not isinstance(x, str) or not DIGEST.match(x):
            v.append(where + ": malformed digest")

    def runid(x, where):
        if not isinstance(x, str) or not RUN_ID.match(x):
            v.append(where + ": malformed RunId")

    if not keys(m, ["schemaVersion", "content", "run"], "manifest"):
        return v
    if m["schemaVersion"] != SCHEMA:
        v.append("unsupported schemaVersion")
    c, r = m["content"], m["run"]
    if not keys(c, CONTENT_KEYS, "content") or not keys(r, RUN_KEYS, "run"):
        return v
    pinned = {"level": "MENTION", "source": "DBLP", "matchDecisions": "NONE",
              "partitionColumn": "year", "nullPartitionValue": NULL_PARTITION,
              "maskToken": MASK_TOKEN}
    for k, want in pinned.items():
        if c[k] != want:
            v.append("content." + k + " is not " + want)
    if c["evidenceClass"] not in EVIDENCE:
        v.append("evidenceClass outside the three")
    for k in ("snapshot", "upstreamPolicyVersion", "exportPolicyVersion"):
        if not isinstance(c[k], str) or not c[k]:
            v.append("content." + k + " is not a non-empty string")
    if c["nonIdentityFields"] != NON_IDENTITY_FIELDS:
        v.append("nonIdentityFields differ from the pinned constant")
    for k in COUNT_NAMES:
        count(c[k], "content." + k)
    tabs = c["tables"]
    by = {}
    if not isinstance(tabs, list) or [t.get("name") if isinstance(t, dict) else None
                                      for t in tabs] != TABLES:
        v.append("table set or order is not authorships, pairs, teams, works")
    if isinstance(tabs, list):
        for i, t in enumerate(tabs):
            w = "tables[%d]" % i
            if not keys(t, TABLE_KEYS, w):
                continue
            name = t["name"]
            if name not in TABLES:
                continue
            by.setdefault(name, t)
            if t["recordSchemaVersion"] != RECORD_SCHEMA[name]:
                v.append(w + ": recordSchemaVersion")
            if t["rowUnit"] != ROW_UNIT[name]:
                v.append(w + ": rowUnit")
            if t["maskedPaths"] != MASKED_PATHS[name]:
                v.append(w + ": maskedPaths")
            count(t["rowCount"], w + ".rowCount")
            digest(t["maskedDigest"], w + ".maskedDigest")
            ps = t["partitions"]
            if not isinstance(ps, list):
                v.append(w + ": partitions not an array")
                continue
            total, labels = 0, []
            for j, p in enumerate(ps):
                pw = w + ".partitions[%d]" % j
                if not keys(p, ["value", "rowCount"], pw):
                    continue
                if not label_ok(p["value"]):
                    v.append(pw + ": bad partition label")
                count(p["rowCount"], pw + ".rowCount")
                if is_count(p["rowCount"]):
                    if p["rowCount"] == 0:
                        v.append(pw + ": empty partition listed")
                    total += p["rowCount"]          # Python integers are exact: no wrap
                if isinstance(p["value"], str):
                    labels.append(p["value"])
            if any(u8(b) <= u8(a) for a, b in zip(labels, labels[1:])):
                v.append(w + ": partitions not strictly ascending")
            if is_count(t["rowCount"]) and total != t["rowCount"]:
                v.append(w + ": partition counts sum to %d, not rowCount" % total)
            if t["rowCount"] == 0 and (ps != [] or t["maskedDigest"] != EMPTY_DIGEST):
                v.append(w + ": empty table not in the empty form")
    if set(by) == set(TABLES):
        def plist(n):
            return [(p.get("value"), p.get("rowCount")) for p in by[n]["partitions"]
                    if isinstance(p, dict)]
        if plist("works") != plist("teams"):
            v.append("works and teams partition lists differ")
        wv = {x for x, _ in plist("works")}
        for n in ("authorships", "pairs"):
            if not {x for x, _ in plist(n)} <= wv:
                v.append(n + " partitions not a subset of works'")
        rc = {n: by[n]["rowCount"] for n in TABLES}
        if not (c["workNodeCount"] == rc["works"] == rc["teams"]):
            v.append("workNodeCount, works and teams rowCounts differ")
        if not (c["mentionNodeCount"] == c["authoredEdgeCount"] == rc["authorships"]):
            v.append("mentionNodeCount, authoredEdgeCount and authorships rowCount differ")
        if c["mentionPairEdgeCount"] != rc["pairs"]:
            v.append("mentionPairEdgeCount differs from pairs rowCount")
    # run
    runid(r["exportRunId"], "run.exportRunId")
    if not isinstance(r["producingCommit"], str) or not COMMIT.match(r["producingCommit"]):
        v.append("run.producingCommit malformed")
    up = r["upstream"]
    if keys(up, UPSTREAM_KEYS, "run.upstream"):
        runid(up["runId"], "run.upstream.runId")
        if up["snapshot"] != c["snapshot"]:
            v.append("run.upstream.snapshot differs from content.snapshot")
        for k in ("runCompletionSha256", "runOutcomeSha256", "runManifestSha256"):
            digest(up[k], "run.upstream." + k)
        if keys(up["jobCompletionSha256s"], JOBS, "run.upstream.jobCompletionSha256s"):
            for k in JOBS:
                digest(up["jobCompletionSha256s"][k], "run.upstream.jobCompletionSha256s." + k)
    digest(r["exportJobCompletionSha256"], "run.exportJobCompletionSha256")
    pv = r["provenance"]
    if keys(pv, PROVENANCE_KEYS, "run.provenance"):
        want = OD(("schemaVersion", "provenance-v1"), ("producer", "GraphCandidateExportJob"),
                  ("sources", []), ("sourcesPointer", "upstream-dblp-run"),
                  ("runId", r["exportRunId"]), ("policyVersion", c["exportPolicyVersion"]),
                  ("modelVersion", None), ("promptVersion", None), ("textHash", None))
        for k in PROVENANCE_KEYS:
            if pv[k] != want[k]:
                v.append("run.provenance." + k + " does not agree with run")
    files = r["files"]
    if not isinstance(files, list):
        v.append("run.files not an array")
        return v
    seen, covered = set(), set()
    listed = {(n, p["value"]) for n in by for p in by[n]["partitions"]
              if isinstance(p, dict) and isinstance(p.get("value"), str)}
    for i, f in enumerate(files):
        w = "run.files[%d]" % i
        if not keys(f, FILE_KEYS, w):
            continue
        count(f["bytes"], w + ".bytes")
        digest(f["sha256"], w + ".sha256")
        path = f["path"]
        if not isinstance(path, str) or path.startswith("/") or ".." in path.split("/") \
                or "\\" in path:
            v.append(w + ": path not relative and normalized")
            continue
        if path in seen:
            v.append(w + ": path listed twice")
        seen.add(path)
        segs = path.split("/")
        if len(segs) != 3 or segs[0] != f["table"] or f["table"] not in TABLES or \
                not segs[1].startswith("year=") or not PART.match(segs[2]):
            v.append(w + ": path does not match <table>/year=<value>/part-r-NNNNN")
            continue
        key = (f["table"], segs[1][len("year="):])
        if key not in listed:
            v.append(w + ": file under an unlisted partition")
        covered.add(key)
    if listed - covered:
        v.append("a listed partition has no file")
    return v


# ---- manifest construction ------------------------------------------------------------------------


def label_digest(label):
    return sha(u8("illustrative " + label))


def build_manifest(snapshot, evidence, export_run, upstream_run, tables, counts):
    """tables: name -> (rowCount, maskedDigest, [(value, rowCount, fileBytes, fileSha)])."""
    tabs, files = [], []
    for n in TABLES:
        rc, md, parts = tables[n]
        tabs.append(OD(("name", n), ("recordSchemaVersion", RECORD_SCHEMA[n]),
                       ("rowUnit", ROW_UNIT[n]), ("rowCount", rc),
                       ("maskedPaths", MASKED_PATHS[n]), ("maskedDigest", md),
                       ("partitions", [OD(("value", val), ("rowCount", prc))
                                       for val, prc, _, _ in parts])))
        for val, _, fb, fs in parts:
            files.append(OD(("table", n), ("path", n + "/year=" + val + "/part-r-00000"),
                            ("bytes", fb), ("sha256", fs)))
    content = OD(("level", "MENTION"), ("source", "DBLP"), ("snapshot", snapshot),
                 ("evidenceClass", evidence), ("matchDecisions", "NONE"),
                 ("upstreamPolicyVersion", UPSTREAM_POLICY),
                 ("exportPolicyVersion", EXPORT_POLICY), ("partitionColumn", "year"),
                 ("nullPartitionValue", NULL_PARTITION), ("maskToken", MASK_TOKEN),
                 ("tables", tabs))
    for k in COUNT_NAMES:
        content[k] = counts[k]
    content["nonIdentityFields"] = copy.deepcopy(NON_IDENTITY_FIELDS)
    run = OD(("exportRunId", export_run), ("producingCommit", PRODUCING_COMMIT),
             ("upstream", OD(("runId", upstream_run), ("snapshot", snapshot),
                             ("runCompletionSha256", label_digest("run-completion.json")),
                             ("jobCompletionSha256s", OD(*[(j, label_digest(j + "/job-completion"
                                                                            ".json"))
                                                           for j in JOBS])),
                             ("runOutcomeSha256", label_digest("run-outcome.json")),
                             ("runManifestSha256", label_digest("run-manifest.json")))),
             ("exportJobCompletionSha256", label_digest("GraphCandidateExportJob/"
                                                        "job-completion.json")),
             ("files", sorted(files, key=lambda f: u8(f["path"]))),
             ("provenance", OD(("schemaVersion", "provenance-v1"),
                               ("producer", "GraphCandidateExportJob"), ("sources", []),
                               ("sourcesPointer", "upstream-dblp-run"), ("runId", export_run),
                               ("policyVersion", EXPORT_POLICY), ("modelVersion", None),
                               ("promptVersion", None), ("textHash", None))))
    return OD(("schemaVersion", SCHEMA), ("content", content), ("run", run))


def from_expected(inp):
    tables = {}
    for t in inp["tables"]:
        parts = [(p["value"], p["rowCount"], len(content_bytes(p["lines"])), p["unmaskedDigest"])
                 for p in t["partitions"]]
        tables[t["name"]] = (t["rowCount"], t["maskedDigest"], parts)
    ids = inp["pinnedRunIds"]
    return build_manifest(inp["snapshot"], inp["evidenceClass"], ids["exportRunId"],
                          ids["upstreamRunId"], tables, inp["counts"])


def from_rows(snapshot, evidence, export_run, upstream_run, rows):
    """rows: table -> [(label, line)]."""
    tables = {}
    for n in TABLES:
        labels = sort_u8({lab for lab, _ in rows[n]})
        parts = []
        for lab in labels:
            ls = [x for l2, x in rows[n] if l2 == lab]
            parts.append((lab, len(ls), len(content_bytes(ls)), sha(content_bytes(ls))))
        tables[n] = (len(rows[n]), table_digest(n, [x for _, x in rows[n]]), parts)
    degree = collections.Counter()
    for _, x in rows["pairs"]:
        p = json.loads(x)
        degree[p["mentionIdA"]] += 1
        degree[p["mentionIdB"]] += 1
    mids = [json.loads(x)["mentionId"] for _, x in rows["authorships"]]
    with_m = {json.loads(x)["workId"] for _, x in rows["authorships"]}
    counts = {"workNodeCount": len(rows["works"]), "mentionNodeCount": len(mids),
              "authoredEdgeCount": len(mids), "mentionPairEdgeCount": len(rows["pairs"]),
              "isolatedMentionCount": sum(1 for x in mids if degree[x] == 0),
              "zeroAuthorWorkCount": sum(1 for _, x in rows["works"]
                                         if json.loads(x)["workId"] not in with_m)}
    return build_manifest(snapshot, evidence, export_run, upstream_run, tables, counts)


def rows_of(inp, keep=None):
    out = {n: [] for n in TABLES}
    for t in inp["tables"]:
        for p in t["partitions"]:
            for x in p["lines"]:
                if keep is None or json.loads(x)["workId"] in keep:
                    out[t["name"]].append((p["value"], x))
    return out


def tables_of(m):
    return {t["name"]: t for t in m["content"]["tables"]}


def relabel(m, old, new):
    """Rename partition value old to new in every table and file, re-sorting both lists."""
    for t in m["content"]["tables"]:
        for p in t["partitions"]:
            if p["value"] == old:
                p["value"] = new
        t["partitions"].sort(key=lambda p: u8(p["value"]))
    for f in m["run"]["files"]:
        f["path"] = f["path"].replace("/year=" + old + "/", "/year=" + new + "/")
    m["run"]["files"].sort(key=lambda f: u8(f["path"]))
    return m


def wrapped_manifest():
    """19 S-2 / F6: works and teams with 2,049 partitions, 2,048 at 2^53 and one at 5; rowCount 5.
    In 64-bit two's complement, 2048 * 2^53 = 2^64 wraps to 0, so a wrapping sum would read 5."""
    parts = [("%04d" % (1000 + i), MAX_COUNT, 1, label_digest("wrap %d" % i))
             for i in range(2048)] + [("3048", 5, 1, label_digest("wrap 2048"))]
    check(len(parts) == 2049 and sum(p[1] for p in parts) == 2 ** 64 + 5, "wrap arithmetic")
    check((sum(p[1] for p in parts) & (2 ** 64 - 1)) == 5, "the Long sum wraps to 5")
    tables = {"works": (5, label_digest("wrap works"), parts),
              "teams": (5, label_digest("wrap teams"), parts),
              "authorships": (0, EMPTY_DIGEST, []), "pairs": (0, EMPTY_DIGEST, [])}
    counts = {"workNodeCount": 5, "mentionNodeCount": 0, "authoredEdgeCount": 0,
              "mentionPairEdgeCount": 0, "isolatedMentionCount": 0, "zeroAuthorWorkCount": 5}
    return build_manifest("graph-export-vectors", "SYNTHETIC",
                          "run-0000000000000000000000004a0c0e01",
                          "run-0000000000000000000000004a0c0d01", tables, counts)


# ---- vectors --------------------------------------------------------------------------------------


def manifest_vectors(exp):
    inputs = {i["name"]: i for i in exp["inputs"]}
    valid = []
    for name in ("S2", "S1", "SYNTHETIC", "SEED"):
        m = from_expected(inputs[name])
        check(jdump(m["content"]) == inputs[name]["manifestContent"]["text"],
              name + ": content differs from the expected file's manifestContent")
        valid.append(("valid-" + name.lower(), "the " + name + " export of graph-export.expected"
                      ".json (12 s7.1); run section illustrative (A-17)", m))
    s2 = inputs["S2"]
    solo = {w["workId"] for w in s2["mentionIdsPerWork"] if w["teamSize"] == 1}
    ids = s2["pinnedRunIds"]
    zero_pairs = from_rows(s2["snapshot"], "REAL_RESERIALIZED", ids["exportRunId"],
                           ids["upstreamRunId"], rows_of(s2, solo))
    check(tables_of(zero_pairs)["pairs"]["rowCount"] == 0, "zero-pairs export has pairs")
    valid.append(("valid-zero-pairs", "the five solo S2 works: pairs is an empty table (rowCount "
                  "0, partitions [], empty-content digest), 14 B-2.3 Controls", zero_pairs))
    empty = from_rows("graph-export-vectors", "SYNTHETIC", "run-0000000000000000000000004a0c0e02",
                      "run-0000000000000000000000004a0c0d02", {n: [] for n in TABLES})
    valid.append(("valid-zero-works", "an upstream with zero works: every table empty, files [] "
                  "(14 B-2.3 Controls)", empty))
    syn = from_expected(inputs["SYNTHETIC"])
    bounds = relabel(relabel(copy.deepcopy(syn), "2001", "1000"), "2003", "9999")
    valid.append(("valid-year-bounds", "the synthetic export with 2001 relabelled 1000 and 2003 "
                  "relabelled 9999, the contract year bounds", bounds))
    top = build_manifest("graph-export-vectors", "REAL_RAW_EXTRACT",
                         "run-0000000000000000000000004a0c0e03",
                         "run-0000000000000000000000004a0c0d03",
                         {"works": (MAX_COUNT, label_digest("top works"),
                                    [("2001", MAX_COUNT, MAX_COUNT, label_digest("top w"))]),
                          "teams": (MAX_COUNT, label_digest("top teams"),
                                    [("2001", MAX_COUNT, MAX_COUNT, label_digest("top t"))]),
                          "authorships": (0, EMPTY_DIGEST, []), "pairs": (0, EMPTY_DIGEST, [])},
                         {"workNodeCount": MAX_COUNT, "mentionNodeCount": 0,
                          "authoredEdgeCount": 0, "mentionPairEdgeCount": 0,
                          "isolatedMentionCount": 0, "zeroAuthorWorkCount": MAX_COUNT})
    valid.append(("valid-count-at-2^53", "every count, partition count and file bytes at exactly "
                  "2^53 = 9007199254740992 (19 S-2 count rule, inclusive)", top))

    base = syn
    refused = []

    def mut(name, rule, f, text_edit=None):
        m = copy.deepcopy(base)
        if f is not None:
            f(m)
        text = jdump(m)
        if text_edit is not None:
            text = text_edit(text)
        refused.append((name, rule, text))

    C = lambda m: m["content"]                                         # noqa: E731
    R = lambda m: m["run"]                                             # noqa: E731
    T = lambda m, n: tables_of(m)[n]                                   # noqa: E731

    def setk(get, k, val):
        return lambda m: get(m).__setitem__(k, val)

    def delk(get, k):
        return lambda m: get(m).pop(k)

    mut("schema-version-unknown", "unsupported schemaVersion",
        setk(lambda m: m, "schemaVersion", "graph-export-manifest-v2"))
    mut("schema-version-missing", "missing field", delk(lambda m: m, "schemaVersion"))
    mut("missing-content-maskToken", "missing field", delk(C, "maskToken"))
    mut("missing-content-zeroAuthorWorkCount", "missing field", delk(C, "zeroAuthorWorkCount"))
    mut("missing-run-producingCommit", "missing field", delk(R, "producingCommit"))
    mut("missing-table-maskedDigest", "missing field", delk(lambda m: T(m, "works"),
                                                            "maskedDigest"))
    mut("missing-upstream-runManifestSha256", "missing field",
        delk(lambda m: R(m)["upstream"], "runManifestSha256"))
    mut("missing-partition-rowCount", "missing field",
        delk(lambda m: T(m, "pairs")["partitions"][0], "rowCount"))
    mut("extra-top-level-field", "extra field", setk(lambda m: m, "extra", 1))
    mut("extra-content-researcherCount", "extra field", setk(C, "researcherCount", 0))
    mut("extra-table-field", "extra field", setk(lambda m: T(m, "teams"), "bytes", 1))
    mut("extra-partition-field", "extra field",
        setk(lambda m: T(m, "works")["partitions"][0], "directory", "year=2001"))
    mut("extra-file-field", "extra field", setk(lambda m: R(m)["files"][0], "mtime", 0))
    mut("extra-upstream-field", "extra field",
        setk(lambda m: R(m)["upstream"], "evidenceClass", "SYNTHETIC"))
    mut("duplicate-key-content-level", "duplicate key", None,
        lambda t: t.replace('"level":"MENTION",', '"level":"MENTION","level":"MENTION",', 1))
    mut("count-negative", "count rule: negative", setk(C, "isolatedMentionCount", -1))
    mut("count-non-integer", "count rule: not an integer", setk(C, "isolatedMentionCount", 1.5))
    mut("count-string", "count rule: a string", setk(C, "isolatedMentionCount", "2"))
    mut("count-null", "count rule: null", setk(C, "zeroAuthorWorkCount", None))
    mut("count-boolean", "count rule: a boolean", setk(C, "zeroAuthorWorkCount", True))
    mut("count-above-2^53", "count rule: 2^53 + 1", setk(C, "isolatedMentionCount",
                                                         MAX_COUNT + 1))

    def neg_partition(m):
        ps = T(m, "pairs")["partitions"]                  # 2002:2, 2003:3, null:66 -> sum kept
        ps[0]["rowCount"], ps[1]["rowCount"] = -1, 6
    mut("partition-count-negative", "count rule on a partition rowCount; the sum still holds",
        neg_partition)
    mut("files-bytes-negative", "count rule on files[].bytes (19 S-2)",
        setk(lambda m: R(m)["files"][0], "bytes", -1))
    mut("files-bytes-above-2^53", "count rule on files[].bytes",
        setk(lambda m: R(m)["files"][0], "bytes", MAX_COUNT + 1))

    def sum_off(m):
        T(m, "pairs")["partitions"][-1]["rowCount"] = 65
    mut("partition-sum-mismatch", "pairs partitions sum to 70, rowCount 71", sum_off)
    refused.append(("partition-sum-wrapped", "19 S-2 / F6: works and teams list 2,049 "
                    "partitions, 2,048 at 2^53 and one at 5, with rowCount 5; the exact sum is "
                    "2^64 + 5, which a wrapping Long sum reads as 5", jdump(wrapped_manifest())))
    mut("identity-mentionPairEdgeCount", "mentionPairEdgeCount differs from pairs.rowCount",
        setk(C, "mentionPairEdgeCount", 70))
    mut("identity-authoredEdgeCount", "authoredEdgeCount differs from mentionNodeCount",
        setk(C, "authoredEdgeCount", 20))
    mut("identity-workNodeCount", "workNodeCount differs from works and teams rowCount",
        setk(C, "workNodeCount", 9))

    def dup_table(m):
        tabs = C(m)["tables"]
        tabs[2] = copy.deepcopy(tabs[1])                  # authorships, pairs, pairs, works
    mut("table-duplicate", "a duplicate table (pairs twice, teams absent)", dup_table)

    def unknown_table(m):
        T(m, "teams")["name"] = "mentions"
    mut("table-unknown", "an unknown table name (mentions is not exported)", unknown_table)

    def missing_table(m):
        C(m)["tables"] = [t for t in C(m)["tables"] if t["name"] != "pairs"]
    mut("table-missing", "the table set lacks pairs", missing_table)

    def unsorted_tables(m):
        tabs = C(m)["tables"]
        tabs[0], tabs[1] = tabs[1], tabs[0]
    mut("table-unsorted", "tables not in the order authorships, pairs, teams, works",
        unsorted_tables)
    mut("table-record-schema", "works recordSchemaVersion is not work-v1",
        setk(lambda m: T(m, "works"), "recordSchemaVersion", "work-v2"))
    mut("table-row-unit", "pairs rowUnit is not MENTION_PAIR",
        setk(lambda m: T(m, "pairs"), "rowUnit", "MENTION"))
    mut("table-masked-paths", "works maskedPaths lack authors[*].provenance.runId",
        setk(lambda m: T(m, "works"), "maskedPaths", ["provenance.runId"]))

    def dup_partition(m):
        for n in ("works", "teams"):                      # 2001:2 -> 2001:1, 2001:1
            ps = T(m, n)["partitions"]
            ps[0]["rowCount"] = 1
            ps.insert(1, OD(("value", "2001"), ("rowCount", 1)))
    mut("partition-duplicate", "a repeated partition value in works and teams (sums kept)",
        dup_partition)

    def unsorted_partitions(m):
        for n in ("works", "teams"):
            ps = T(m, n)["partitions"]
            ps[0], ps[1] = ps[1], ps[0]
    mut("partition-unsorted", "works and teams partitions not ascending", unsorted_partitions)

    def null_first(m):
        for n in TABLES:
            ps = T(m, n)["partitions"]
            ps.insert(0, ps.pop())
    mut("partition-null-first", "the null token placed first; ascending unsigned UTF-8 puts it "
        "last", null_first)
    for bad, why in [("year=2001", "the directory form, not the bare label"),
                     ("999", "three digits"), ("0999", "four digits below 1000"),
                     ("10000", "five digits"), ("2001 ", "a trailing space"), ("", "empty"),
                     ("__hive_default_partition__", "the null token in lower case"),
                     ("null", "the word null"),
                     ("２００１", "fullwidth digits"),
                     ("+201", "a sign")]:
        mut("partition-label-" + (bad.encode("unicode_escape").decode("ascii")
                                  .replace("\\", "") or "empty").replace(" ", "space"),
            "bad partition label: " + why,
            lambda m, bad=bad: relabel(m, "2001", bad))

    def zero_partition(m):
        for n in ("works", "teams"):
            T(m, n)["partitions"].insert(3, OD(("value", "2004"), ("rowCount", 0)))
            R(m)["files"].append(OD(("table", n), ("path", n + "/year=2004/part-r-00000"),
                                    ("bytes", 0), ("sha256", EMPTY_DIGEST)))
        R(m)["files"].sort(key=lambda f: u8(f["path"]))
    mut("partition-zero-rowCount", "an empty partition listed in works and teams (with a "
        "0-byte file)", zero_partition)

    def teams_differ(m):
        ps = T(m, "teams")["partitions"]                  # 2001:2, 2002:2 -> 2001:1, 2002:3
        ps[0]["rowCount"], ps[1]["rowCount"] = 1, 3
    mut("partition-works-teams-differ", "works and teams partition lists differ (sums equal)",
        teams_differ)
    for n in ("authorships", "pairs"):
        def not_subset(m, n=n):
            for p in T(m, n)["partitions"]:
                if p["value"] == "2003":
                    p["value"] = "2004"
            for f in R(m)["files"]:
                if f["table"] == n:
                    f["path"] = f["path"].replace("/year=2003/", "/year=2004/")
            R(m)["files"].sort(key=lambda f: u8(f["path"]))
        mut("partition-not-subset-" + n, n + " lists 2004, which works does not", not_subset)
    zp = copy.deepcopy(zero_pairs)

    def zp_mut(name, rule, f):
        m = copy.deepcopy(zp)
        f(m)
        refused.append((name, rule, jdump(m)))
    zp_mut("empty-table-nonempty-digest", "pairs has rowCount 0 but not the empty-content digest",
           lambda m: T(m, "pairs").__setitem__("maskedDigest", T(m, "works")["maskedDigest"]))

    def empty_with_partition(m):
        T(m, "pairs")["partitions"].append(OD(("value", "1973"), ("rowCount", 0)))
        R(m)["files"].append(OD(("table", "pairs"), ("path", "pairs/year=1973/part-r-00000"),
                                ("bytes", 0), ("sha256", EMPTY_DIGEST)))
        R(m)["files"].sort(key=lambda f: u8(f["path"]))
    zp_mut("empty-table-with-partition", "pairs has rowCount 0 and a listed partition",
           empty_with_partition)
    for k, val in [("level", "RESEARCHER"), ("source", "OPENALEX"), ("matchDecisions", "EXACT"),
                   ("partitionColumn", "publicationYear"), ("nullPartitionValue", "null"),
                   ("maskToken", "MASKED")]:
        mut("content-" + k + "-not-pinned", "content." + k + " is a pinned constant",
            setk(C, k, val))
    for val in ("REAL_API_SAMPLE", "synthetic", "REAL_DERIVED"):
        mut("evidence-class-" + val, "evidenceClass outside the three", setk(C, "evidenceClass",
                                                                             val))
    good = T(base, "works")["maskedDigest"]
    for name, val in [("uppercase", "sha256:" + good[7:].upper()), ("no-prefix", good[7:]),
                      ("short", good[:-1]), ("sha1-prefix", "sha1:" + good[7:]),
                      ("long", good + "0")]:
        mut("digest-masked-" + name, "maskedDigest malformed",
            setk(lambda m: T(m, "works"), "maskedDigest", val))
    mut("digest-file-malformed", "files[].sha256 malformed",
        setk(lambda m: R(m)["files"][0], "sha256", good[7:]))
    mut("digest-run-completion-malformed", "upstream.runCompletionSha256 malformed",
        setk(lambda m: R(m)["upstream"], "runCompletionSha256", "sha256:abc"))
    mut("digest-job-completion-malformed", "a jobCompletionSha256s value malformed",
        setk(lambda m: R(m)["upstream"]["jobCompletionSha256s"], "PublicationTeamJob",
             good.upper()))
    mut("digest-export-job-completion-malformed", "exportJobCompletionSha256 malformed",
        setk(R, "exportJobCompletionSha256", ""))
    mut("job-completions-missing-j08", "jobCompletionSha256s lacks CoauthorPairExpansionJob",
        delk(lambda m: R(m)["upstream"]["jobCompletionSha256s"], "CoauthorPairExpansionJob"))
    mut("job-completions-extra-job", "jobCompletionSha256s names a fourth job",
        setk(lambda m: R(m)["upstream"]["jobCompletionSha256s"], "GraphCandidateExportJob",
             good))
    exp_run = R(base)["exportRunId"]
    for name, val in [("uppercase", "run-" + exp_run[4:].upper()), ("short", exp_run[:-1]),
                      ("underscore", "run_" + exp_run[4:]), ("no-prefix", exp_run[4:]),
                      ("masked-token", MASK_TOKEN)]:
        def bad_export(m, val=val):
            R(m)["exportRunId"] = val
            R(m)["provenance"]["runId"] = val
        mut("runid-export-" + name, "exportRunId malformed (provenance.runId kept equal)",
            bad_export)
    mut("runid-upstream-malformed", "upstream.runId malformed",
        setk(lambda m: R(m)["upstream"], "runId", "run-XYZ"))
    mut("commit-malformed", "producingCommit is not 40 lowercase hex",
        setk(R, "producingCommit", "HEAD"))
    mut("upstream-snapshot-differs", "upstream.snapshot differs from content.snapshot",
        setk(lambda m: R(m)["upstream"], "snapshot", "graph-export-synthetic-other"))
    other = "run-0000000000000000000000004a0a0e02"
    for k, val, why in [("runId", other, "provenance.runId differs from exportRunId"),
                        ("policyVersion", "graph-export-v2",
                         "provenance.policyVersion differs from exportPolicyVersion"),
                        ("producer", "DblpExtractJob", "provenance.producer"),
                        ("sourcesPointer", "upstream", "provenance.sourcesPointer"),
                        ("sources", [OD(("sourceType", "DBLP"), ("snapshot",
                                                                 "graph-export-synthetic"),
                                        ("recordId", "x"))], "provenance.sources not []"),
                        ("schemaVersion", "provenance-v2", "provenance.schemaVersion")]:
        mut("provenance-" + k, why, setk(lambda m: R(m)["provenance"], k, val))
    mut("non-identity-fields-altered", "nonIdentityFields differs from the pinned constant (A-9)",
        lambda m: C(m)["nonIdentityFields"].pop())
    for name, f in [
        ("absolute", lambda fl: fl.__setitem__("path", "/tmp/export/" + fl["path"])),
        ("dotdot", lambda fl: fl.__setitem__("path", fl["path"].replace(
            "/part-r-00001", "/../year=2001/part-r-00001"))),
        ("backslash", lambda fl: fl.__setitem__("path", fl["path"].replace("/", "\\"))),
        ("not-a-part-file", lambda fl: fl.__setitem__("path", fl["path"].replace(
            "part-r-00001", "_SUCCESS"))),
        ("table-mismatch", lambda fl: fl.__setitem__("table", "teams")),
        ("unknown-table", lambda fl: (fl.__setitem__("table", "venues"),
                                      fl.__setitem__("path", fl["path"].replace(
                                          "authorships/", "venues/")))),
    ]:
        def bad_file(m, f=f):
            files = R(m)["files"]
            extra = copy.deepcopy(files[0])               # authorships/year=2001/part-r-00000
            extra["path"] = extra["path"].replace("part-r-00000", "part-r-00001")
            f(extra)
            files.append(extra)
        mut("files-path-" + name, "files[] path rule: " + name.replace("-", " "), bad_file)

    def dup_file(m):
        R(m)["files"].insert(1, copy.deepcopy(R(m)["files"][0]))
    mut("files-duplicate-path", "a files[] path listed twice", dup_file)

    def unlisted(m):
        R(m)["files"].append(OD(("table", "works"), ("path", "works/year=2004/part-r-00000"),
                                ("bytes", 1), ("sha256", good)))
        R(m)["files"].sort(key=lambda f: u8(f["path"]))
    mut("files-unlisted-partition", "a file under a partition the table does not list",
        unlisted)

    def uncovered(m):
        R(m)["files"] = [f for f in R(m)["files"]
                         if f["path"] != "pairs/year=2002/part-r-00000"]
    mut("files-partition-without-file", "a listed partition (pairs 2002) has no file",
        uncovered)

    vectors = []
    for name, why, m in valid:
        text = jdump(m)
        problems = validate(text)
        check(not problems, name + " fails the oracle: " + "; ".join(problems))
        check(strict_loads(text) == m and jdump(strict_loads(text)) == text,
              name + " does not round-trip")
        vectors.append(OD(("name", name), ("kind", "manifestValid"), ("case", why),
                          ("canonical", True), ("sha256", sha(u8(text))), ("text", text)))
    names = set()
    for name, rule, text in refused:
        check(name not in names, "repeated vector name " + name)
        names.add(name)
        problems = validate(text)
        check(problems, name + " passes the oracle but must be refused")
        vectors.append(OD(("name", name), ("kind", "manifestRefused"), ("rule", rule),
                          ("oracleViolations", problems[:3]), ("text", text)))
    return vectors


def mask_vectors(exp):
    syn = [i for i in exp["inputs"] if i["name"] == "SYNTHETIC"][0]
    up = syn["pinnedRunIds"]["upstreamRunId"]
    alt = syn["pinnedRunIds"]["alternateUpstreamRunId"]
    tab = {t["name"]: t for t in syn["tables"]}

    def lines(n, part=None):
        return [x for p in tab[n]["partitions"] if part is None or p["value"] == part
                for x in p["lines"]]

    def work(suffix):
        return [x for x in lines("works") if json.loads(x)["workId"] ==
                "dblp:graph-export/synthetic/" + suffix][0]

    def set_runs(line, rid):
        def ed(t):
            t["provenance"]["runId"] = rid
            for a in t.get("authors", []):
                a["provenance"]["runId"] = rid
        return retree(line, ed)

    out = []

    def mask_line_vec(name, case, table, line, left=False):
        try:
            got = mask_line(table, line)
            check(not left, name + ": expected a Left")
            out.append(OD(("name", name), ("kind", "mask"), ("operation", "maskLine"),
                          ("case", case), ("table", table), ("input", line),
                          ("result", "Right"), ("masked", got),
                          ("maskedCount", got.count('"' + MASK_TOKEN + '"'))))
        except MaskLeft as e:
            check(left, name + ": unexpected Left " + str(e))
            out.append(OD(("name", name), ("kind", "mask"), ("operation", "maskLine"),
                          ("case", case), ("table", table), ("input", line),
                          ("result", "Left")))

    def digest_vec(name, case, table, inp):
        masked = [mask_line(table, x) for x in inp]
        cb = content_bytes(masked)
        out.append(OD(("name", name), ("kind", "mask"), ("operation", "digest"), ("case", case),
                      ("table", table), ("input", inp), ("result", "Right"),
                      ("sortedMasked", sort_u8(masked)), ("contentBytes", len(cb)),
                      ("digest", sha(cb))))
        return sha(cb)

    def pair_vec(name, case, table, a, b, equal):
        da, db = table_digest(table, a), table_digest(table, b)
        check((da == db) == equal, name + ": digest relation")
        check(content_bytes(a) != content_bytes(b), name + ": inputs equal before masking")
        out.append(OD(("name", name), ("kind", "mask"), ("operation", "digestPair"),
                      ("case", case), ("table", table), ("inputA", a), ("inputB", b),
                      ("digestA", da), ("digestB", db), ("digestsEqual", equal)))

    for n in TABLES:
        out.append(OD(("name", "empty-table-" + n), ("kind", "mask"), ("operation", "digest"),
                      ("case", "an empty table is the empty byte string"), ("table", n),
                      ("input", []), ("result", "Right"), ("sortedMasked", []),
                      ("contentBytes", 0), ("digest", EMPTY_DIGEST)))
        check(table_digest(n, []) == EMPTY_DIGEST, "empty digest")
    w03, w00 = work("w03"), work("w00")
    mask_line_vec("mask-works-authors-star", "authors[*].provenance.runId: w03 has 3 authors, so "
                  "4 masks", "works", w03)
    mask_line_vec("mask-works-zero-author", "14 B-4: authors [] matches vacuously; only the "
                  "top-level provenance.runId is masked", "works", w00)
    for n in ("authorships", "teams", "pairs"):
        mask_line_vec("mask-" + n, "provenance.runId", n, lines(n, "2003")[0])
    rid_title = zero_author_work("graph-export/vectors/runid-title",
                                 "run-0123456789abcdef0123456789abcdef", 2001,
                                 "graph-export-vectors", up)
    mask_line_vec("mask-runid-shaped-outside-m-kept", "a RunId-shaped title lies outside M and "
                  "is kept verbatim; only provenance.runId is replaced", "works", rid_title)

    def drop_author_runid(t):
        del t["authors"][1]["provenance"]["runId"]
    mask_line_vec("mask-left-author-missing-runid", "14 B-4: an element missing "
                  "provenance.runId is a Left", "works", retree(w03, drop_author_runid), True)
    mask_line_vec("mask-left-runid-not-runid", "a terminal that is not a RunId is a Left",
                  "authorships", set_runs(lines("authorships", "2003")[0], "run-XYZ"), True)
    mask_line_vec("mask-left-already-masked", "MASKED-RUN-ID is deliberately not a RunId, so an "
                  "already-masked row is a Left", "teams",
                  mask_line("teams", lines("teams", "2003")[0]), True)
    mask_line_vec("mask-left-non-canonical", "a non-canonical line (a space after a colon) is a "
                  "Left", "authorships",
                  lines("authorships", "2003")[0].replace('"position":', '"position": ', 1), True)
    mask_line_vec("mask-left-wrong-table", "a pairs row offered as a works row is a Left",
                  "works", lines("pairs", "2003")[0], True)

    def drop_authors(t):
        del t["authors"]
    mask_line_vec("mask-left-authors-absent", "14 B-4: the array a of a[*] must exist", "works",
                  retree(w00, drop_authors), True)

    pair_vec("digest-inside-m-equal-authorships", "lines differing only inside M (upstream "
             "RunId) give equal digests", "authorships", lines("authorships", "2003"),
             [set_runs(x, alt) for x in lines("authorships", "2003")], True)
    pair_vec("digest-inside-m-equal-works", "works lines differing only in provenance.runId and "
             "authors[*].provenance.runId give equal digests", "works", lines("works", "2001") + lines("works", "2003"),
             [set_runs(x, alt) for x in lines("works", "2001") + lines("works", "2003")], True)

    def other_snapshot(t):
        t["provenance"]["sources"][0]["snapshot"] = "graph-export-synthetic-b"
    pair_vec("digest-outside-m-differs-snapshot", "lines differing outside M "
             "(provenance.sources[0].snapshot) give different digests", "pairs", lines("pairs", "2003"),
             [retree(x, other_snapshot) for x in lines("pairs", "2003")], False)

    def other_policy(t):
        t["provenance"]["policyVersion"] = "dblp-slice-v1"
    pair_vec("digest-outside-m-differs-policy", "lines differing outside M "
             "(provenance.policyVersion) give different digests", "teams", lines("teams", "2002"),
             [retree(x, other_policy) for x in lines("teams", "2002")], False)
    dup = lines("authorships", "2001")[0]
    d = digest_vec("digest-duplicates-kept", "duplicate lines are kept: the content holds the "
                   "masked line twice", "authorships", [dup, dup])
    check(d == sha(2 * (u8(mask_line("authorships", dup)) + b"\n")), "duplicates digest")
    unsorted = list(reversed(sort_u8(lines("pairs", "2003"))))
    digest_vec("digest-input-order-irrelevant", "the digest function sorts; reversed input gives "
               "the frozen per-partition digest of synthetic pairs year=2003", "pairs", unsorted)
    check(table_digest("pairs", unsorted) == [p["maskedDigest"] for p in tab["pairs"]["partitions"]
                                               if p["value"] == "2003"][0], "pairs digest")

    # 14 B-10: the UTF-8 versus UTF-16 sort trap, U+FF21 against U+1D504.
    a = zero_author_work("graph-export/vectors/sort-trap", "Sort Trap Ａ", 2002,
                         "graph-export-vectors", up)
    b = zero_author_work("graph-export/vectors/sort-trap", "Sort Trap \U0001d504", 2002,
                         "graph-export-vectors", up)
    ma, mb = mask_line("works", a), mask_line("works", b)
    check(u8(ma) < u8(mb), "U+FF21 sorts first in UTF-8")
    check(ma.encode("utf-16-be") > mb.encode("utf-16-be"), "U+1D504 sorts first in UTF-16")
    d_ok = digest_vec("digest-sort-trap-utf8", "14 B-10: rows differ only at U+FF21 versus "
                      "U+1D504; unsigned UTF-8 puts U+FF21 (EF BC A1) before U+1D504 (F0 9D 94 "
                      "84), UTF-16 code units the reverse", "works", [b, a])
    wrong = sha(u8(mb) + b"\n" + u8(ma) + b"\n")
    check(wrong != d_ok, "the trap decides the digest")
    out[-1]["utf16OrderDigestMustNotEqual"] = wrong
    for name, ls, ok in [("builder-sorted-with-duplicates", [ma, ma, mb], True),
                         ("builder-sort-trap-utf8-order", [ma, mb], True),
                         ("builder-sort-trap-utf16-order-refused", [mb, ma], False),
                         ("builder-unsorted-refused", [mask_line("pairs", x) for x in
                                                       reversed(sort_u8(lines("pairs", "2003")))],
                          False),
                         ("builder-empty", [], True)]:
        got = builder(ls)
        check((got is not None) == ok, name + ": builder")
        v = OD(("name", name), ("kind", "mask"), ("operation", "builder"),
               ("case", "A-16: masked canonical lines in the given order; non-decreasing "
                        "unsigned UTF-8 accepted, a decrease refused"),
               ("input", ls), ("result", "Right" if ok else "Left"))
        if ok:
            v["digest"] = got
        out.append(v)
    return out


def partition_vectors():
    out = []
    for year, label in [(2017, "2017"), (None, NULL_PARTITION), (1000, "1000"), (9999, "9999"),
                        (999, None), (10000, None), (0, None), (-2017, None)]:
        v = OD(("name", "year-" + ("null" if year is None else str(year))), ("kind", "partition"),
               ("operation", "yearToLabel"), ("year", year))
        if label is None:
            v["result"] = "Left"
        else:
            v["result"] = "Right"
            v["label"] = label
            v["directory"] = "year=" + label
        out.append(v)
    for label, ok in [("2017", True), ("1000", True), ("9999", True), (NULL_PARTITION, True),
                      ("0999", False), ("999", False), ("10000", False), ("year=2017", False),
                      ("2017 ", False), (" 2017", False), ("", False), ("null", False),
                      ("__hive_default_partition__", False), ("+201", False), ("-201", False),
                      ("２０１７", False), ("٢٠١٧", False)]:
        check(label_ok(label) == ok, "label oracle " + repr(label))
        out.append(OD(("name", "label-" + (label.encode("unicode_escape").decode("ascii")
                                           .replace("\\", "").replace(" ", "space") or "empty")),
                      ("kind", "partition"), ("operation", "labelValid"), ("label", label),
                      ("valid", ok)))
    inp = [NULL_PARTITION, "2017", "1999", "1000", "9999"]
    out.append(OD(("name", "label-order"), ("kind", "partition"), ("operation", "labelOrder"),
                  ("case", "ascending by unsigned UTF-8: the null token sorts last"),
                  ("input", inp), ("sorted", sort_u8(inp))))
    return out


def document():
    exp = json.loads(read(EXPECTED).decode("utf-8"))
    vectors = manifest_vectors(exp) + mask_vectors(exp) + partition_vectors()
    names = [v["name"] for v in vectors]
    check(len(names) == len(set(names)), "vector names are unique")
    return OD(
        ("generator", GENERATOR),
        ("command", COMMAND),
        ("workOrder", WORK_ORDER),
        ("synthetic", True),
        ("authority", "phase-4j 12 s4.1, s4.2 as amended by 14 B-4, B-10; 17 s2 M2 (decode "
                      "includes the validator); 19 S-2 as corrected by 20"),
        ("rule", "mask: parse a canonical row line of the table, resolve every M path ([*] over "
                 "an empty array matches vacuously), require each terminal to be a RunId string "
                 "(run- + 32 lowercase hex), replace it with the JSON string MASKED-RUN-ID, render "
                 "compactly; never text substitution. digest: sha256: + 64 lowercase hex of the "
                 "masked lines sorted by unsigned UTF-8 bytes, each followed by LF, duplicates "
                 "kept; the empty table is the empty byte string"),
        ("emptyContentDigest", EMPTY_DIGEST),
        ("countRule", "JSON integer n, 0 <= n <= 2^53 = 9007199254740992; sums exact"),
        ("expectedSource", OD(("path", EXPECTED), ("sha256", sha(read(EXPECTED))))),
        ("assumptions", [OD(("id", k), ("text", t)) for k, t in ASSUMPTIONS]),
        ("counts", OD(*[(k, sum(1 for v in vectors if v["kind"] == k))
                        for k in ("manifestValid", "manifestRefused", "mask", "partition")])),
        ("vectors", vectors),
    )


# ---- rendering (as candidate_expected.py: scalar lists and small flat objects stay on a line) -----


def _flat(v):
    if isinstance(v, list):
        return all(not isinstance(x, (list, dict)) for x in v)
    if isinstance(v, dict):
        return all(not isinstance(x, (list, dict)) or (isinstance(x, list) and _flat(x))
                   for x in v.values()) and len(v) <= 8
    return True


def _enc(v, ind):
    if _flat(v):
        return json.dumps(v, ensure_ascii=True, separators=(", ", ": "))
    pad = " " * (ind + 1)
    if isinstance(v, list):
        return "[\n" + ",\n".join(pad + _enc(x, ind + 1) for x in v) + "\n" + " " * ind + "]"
    return "{\n" + ",\n".join(pad + json.dumps(k, ensure_ascii=True) + ": " + _enc(x, ind + 1)
                              for k, x in v.items()) + "\n" + " " * ind + "}"


def render(doc):
    text = _enc(doc, 0) + "\n"
    if json.loads(text) != json.loads(json.dumps(doc)):
        raise SelfCheckError("rendering does not round-trip")
    return text


if __name__ == "__main__":
    args = sys.argv[1:]
    if args not in ([], ["--check"]):
        sys.stderr.write("usage: " + COMMAND + " [--check]\n")
        sys.exit(2)
    try:
        doc = document()
        text = render(doc)
    except SelfCheckError as e:
        sys.stderr.write("SELF-CHECK FAILED: %s\n" % e)
        sys.exit(3)
    path = os.path.join(os.getcwd(), OUT)
    summary = ", ".join("%s %d" % kv for kv in doc["counts"].items())
    if args == ["--check"]:
        try:
            with open(path, encoding="ascii") as fh:
                same = fh.read() == text
        except FileNotFoundError:
            same = False
        if not same:
            sys.stderr.write("differs from regeneration: %s\n" % OUT)
            sys.exit(1)
        print("check: identical: %s (%d vectors: %s); every valid text passes and every refused "
              "text fails the independent validator" % (OUT, len(doc["vectors"]), summary))
    else:
        with open(path, "w", encoding="ascii", newline="\n") as fh:
            fh.write(text)
        print("wrote %s (%d vectors: %s)" % (OUT, len(doc["vectors"]), summary))
