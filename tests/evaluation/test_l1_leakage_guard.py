#!/usr/bin/env python3
"""L1 leakage guard for er-evaluation-v1 (EV section 13), work order 5A-TE-EVAL item 1.

Owner: test-engineer. Python 3 standard library only. Run with:

    python3 -I -B -m unittest discover -s tests/evaluation -t tests/evaluation -v

(from the repository root, or pass absolute paths).

What it checks. No file outside the evaluation tool may hold a reference that could read
evaluation labels. Two rule sets run:

* WORK-ORDER set (order 603 item 1), over every regular file, tracked, untracked or
  ignored, under modules/**, prompts/** and tests/**:
    WO-GOLD     the gold-directory name (the private gold root's directory name);
    WO-RETURN   a human return-file name of the form *human-reviewed*.csv, in text, or as a file name;
    WO-HEADER   the return-file header candidate_id,label,id_conflict,evidence_note (quotes and
                spaces between the four names tolerated, so a split string list also matches);
    WO-EVALPKG  an import or use of the scholarchain.evaluation package (dotted or slashed form,
                _root_ form, chained package clause, relative import).
* EV-13 set (EV section 13 row L1), over modules/core, modules/hadoop, modules/spark and prompts/**:
    EV-COLUMN   the return-file column names id_conflict and evidence_note as whole words;
    EV-LABEL    the label token UNCERTAIN as a whole word (SAME and DIFFERENT are ordinary words and
                appear in benign tool output, so they are not used);
    EV-READER   the evaluation tool's reader classes ReturnFile, PathGuard, EvaluationCli.

Exclusions. Any directory named target or __pycache__; directories named evaluation under
modules/entity-resolution/src/ (the evaluation tool, main and test); this file. Nothing else is
excluded: an evaluation directory in any other module is scanned.

Allowed with listing. modules/entity-resolution/policy/** is the entity-resolution policy
specification. EV section 13 lets modules/entity-resolution/** name the return-file format, and
a policy document cannot execute, so its hits are listed in the output and do not fail.

Freeze-manifest tool sources (work order 5A-TE-F1F2, record 756, F-1). EV section 8 item 4 requires
the freeze manifest to record "the SHA-256 ... of each evaluation tool source file", so a committed
manifest names every tool source path, which WO-EVALPKG matches. Exactly those references are
allowed with listing, and nothing else in the file. The binding is structural: a file directly
under modules/entity-resolution/evaluation/freeze/ named *.json is parsed with a position-tracking
JSON reader; it must be one JSON object with no duplicate key anywhere and a schemaVersion of the
form er-evaluation-freeze-vN. Only the string tokens at code.toolSources[i].path whose decoded
value has the exact form modules/entity-resolution/src/main/scala/scholarchain/evaluation/<Name>.scala
(Name an identifier), written without escapes, and whose own hits are WO-EVALPKG only, are blanked;
the file is then scanned as usual, so every other hit in it (another WO-EVALPKG form or location,
WO-GOLD, WO-RETURN, WO-HEADER, and the EV-13 set if in scope) still fails. A line hit of any rule
other than WO-EVALPKG that the blanking removed also fails. An unparseable or non-conforming file
gets no allowance at all.

Never opened. Symbolic links (their link text is checked for the gold-directory name, the target is
not read) and files ending in .csv or .zip (their names are checked only).
"""

import fnmatch
import json
import json.decoder
import os
import re
import sys
import unittest

ROOT = os.path.abspath(os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", ".."))
SELF_REL = "tests/evaluation/test_l1_leakage_guard.py"
SCAN_ROOTS = ("modules", "prompts", "tests")
EV_SCOPE = ("modules/core/", "modules/hadoop/", "modules/spark/", "prompts/")
ER_SRC = "modules/entity-resolution/src/"
POLICY_DOCS = "modules/entity-resolution/policy/"
PRUNE_NAMES = ("target", "__pycache__")
NEVER_OPEN_SUFFIXES = (".csv", ".zip")

# Built by concatenation so the literal does not appear contiguously in this file's text.
GOLD_NAME = "scholarchain" + "-er-gold"

WO_RULES = (
    ("WO-GOLD", re.compile(re.escape(GOLD_NAME), re.I)),
    ("WO-RETURN", re.compile(r"human[-_ ]?reviewed[^\n]*?\.csv\b|\.csv\b[^\n]*?human[-_ ]?reviewed", re.I)),
    (
        "WO-HEADER",
        re.compile(
            r"candidate_id[\"'`\s]*,[\"'`\s]*label[\"'`\s]*,[\"'`\s]*id_conflict"
            r"[\"'`\s]*,[\"'`\s]*evidence_note",
            re.I,
        ),
    ),
    ("WO-EVALPKG", re.compile(r"\bscholarchain\s*[./]\s*evaluation\b")),
    ("WO-EVALPKG", re.compile(r"^\s*package\s+evaluation\b")),
    ("WO-EVALPKG", re.compile(r"\b(?:import|export)\s+(?:_root_\s*\.\s*)?evaluation\s*\.")),
)
EV_RULES = (
    ("EV-COLUMN", re.compile(r"\b(?:id_conflict|evidence_note)\b")),
    ("EV-LABEL", re.compile(r"\bUNCERTAIN\b")),
    ("EV-READER", re.compile(r"\b(?:ReturnFile|PathGuard|EvaluationCli)\b")),
)
RETURN_NAME_GLOB = "*human-reviewed*.csv"

FREEZE_DIR = "modules/entity-resolution/evaluation/freeze/"
FREEZE_FILE_RX = re.compile(re.escape(FREEZE_DIR) + r"[^/]+\.json")
FREEZE_SCHEMA_RX = re.compile(r"er-evaluation-freeze-v[0-9]+")
TOOL_SOURCE_RX = re.compile(
    re.escape("modules/entity-resolution/src/main/scala/scholarchain/evaluation/") + r"[A-Za-z_][A-Za-z0-9_]*\.scala"
)
TOOL_SOURCE_JSON_PATH = ("code", "toolSources", int, "path")


def is_excluded(rel):
    """True when rel (a POSIX path relative to ROOT) is outside the guard's scope."""
    parts = rel.split("/")
    if any(p in PRUNE_NAMES for p in parts[:-1]):
        return True
    if rel.startswith(ER_SRC) and "evaluation" in parts[3:-1]:
        return True
    return rel == SELF_REL


def in_ev_scope(rel):
    return rel.startswith(EV_SCOPE)


def is_policy_doc(rel):
    return rel.startswith(POLICY_DOCS)


def scan_text(rel, text):
    """Return a list of (rel, line_no, rule_id, line) hits for one file's text."""
    hits = []
    rules = WO_RULES + (EV_RULES if in_ev_scope(rel) else ())
    for no, line in enumerate(text.splitlines(), 1):
        for rule_id, rx in rules:
            if rx.search(line):
                hits.append((rel, no, rule_id, line.strip()[:160]))
    return hits


def scan_name(rel):
    name = rel.rsplit("/", 1)[-1]
    if fnmatch.fnmatch(name.lower(), RETURN_NAME_GLOB):
        return [(rel, 0, "WO-RETURN", "file name matches " + RETURN_NAME_GLOB)]
    return []


class _JsonShapeError(ValueError):
    pass


_JSON_WS = " \t\n\r"
_JSON_NUMBER = re.compile(r"-?(?:0|[1-9][0-9]*)(?:\.[0-9]+)?(?:[eE][-+]?[0-9]+)?")


def parse_json_spans(text):
    """Strict position-tracking JSON reader. Returns (value, spans) where spans lists, for every
    string VALUE (not key), (json_path, start, end, decoded); json_path is a tuple of keys and list
    indices, and text[start:end] is the token including its quotes. Raises _JsonShapeError on any
    syntax error, trailing content or duplicate key."""
    spans = []

    def ws(i):
        while i < len(text) and text[i] in _JSON_WS:
            i += 1
        return i

    def string(i):
        if i >= len(text) or text[i] != '"':
            raise _JsonShapeError("string expected at %d" % i)
        try:
            return json.decoder.scanstring(text, i + 1, True)
        except ValueError as e:
            raise _JsonShapeError(str(e))

    def value(i, path):
        i = ws(i)
        if i >= len(text):
            raise _JsonShapeError("value expected at end")
        c = text[i]
        if c == "{":
            obj, i = {}, ws(i + 1)
            if i < len(text) and text[i] == "}":
                return obj, i + 1
            while True:
                key, i = string(ws(i))
                if key in obj:
                    raise _JsonShapeError("duplicate key %r" % key)
                i = ws(i)
                if i >= len(text) or text[i] != ":":
                    raise _JsonShapeError("':' expected at %d" % i)
                obj[key], i = value(i + 1, path + (key,))
                i = ws(i)
                if i < len(text) and text[i] == ",":
                    i += 1
                    continue
                if i < len(text) and text[i] == "}":
                    return obj, i + 1
                raise _JsonShapeError("',' or '}' expected at %d" % i)
        if c == "[":
            arr, i = [], ws(i + 1)
            if i < len(text) and text[i] == "]":
                return arr, i + 1
            while True:
                v, i = value(i, path + (len(arr),))
                arr.append(v)
                i = ws(i)
                if i < len(text) and text[i] == ",":
                    i += 1
                    continue
                if i < len(text) and text[i] == "]":
                    return arr, i + 1
                raise _JsonShapeError("',' or ']' expected at %d" % i)
        if c == '"':
            s, end = string(i)
            spans.append((path, i, end, s))
            return s, end
        for lit, v in (("true", True), ("false", False), ("null", None)):
            if text.startswith(lit, i):
                return v, i + len(lit)
        m = _JSON_NUMBER.match(text, i)
        if m:
            return json.loads(m.group(0)), m.end()
        raise _JsonShapeError("unexpected %r at %d" % (c, i))

    val, end = value(0, ())
    if ws(end) != len(text):
        raise _JsonShapeError("trailing content at %d" % ws(end))
    if val != json.loads(text):
        raise _JsonShapeError("reader disagrees with json.loads")
    return val, spans


def _path_matches(path, pattern):
    if len(path) != len(pattern):
        return False
    for p, q in zip(path, pattern):
        if q is int:
            if type(p) is not int:
                return False
        elif p != q:
            return False
    return True


def freeze_tool_source_spans(rel, text):
    """The (start, end, decoded) spans of the allowed tool-source path tokens of a freeze
    manifest, or [] when rel/text is not a conforming freeze manifest (then nothing is allowed)."""
    if not FREEZE_FILE_RX.fullmatch(rel):
        return []
    try:
        doc, spans = parse_json_spans(text)
    except (_JsonShapeError, ValueError, RecursionError):
        return []
    if not isinstance(doc, dict) or not FREEZE_SCHEMA_RX.fullmatch(str(doc.get("schemaVersion"))):
        return []
    out = []
    for path, start, end, decoded in spans:
        if not _path_matches(path, TOOL_SOURCE_JSON_PATH):
            continue
        if not TOOL_SOURCE_RX.fullmatch(decoded) or text[start:end] != '"' + decoded + '"':
            continue
        own = {h[2] for h in scan_text(rel, decoded)}
        if own != {"WO-EVALPKG"}:
            continue
        out.append((start, end, decoded))
    return out


def scan_freeze_manifest(rel, text):
    """Returns (violations, allowed) for one freeze-manifest candidate's text."""
    spans = freeze_tool_source_spans(rel, text)
    if not spans:
        return scan_text(rel, text), []
    chars = list(text)
    for start, end, _d in spans:
        chars[start:end] = " " * (end - start)
    masked = "".join(chars)
    violations = scan_text(rel, masked)
    orig_lines, masked_lines = text.splitlines(), masked.splitlines()
    rules = WO_RULES + (EV_RULES if in_ev_scope(rel) else ())
    for no, (o, m) in enumerate(zip(orig_lines, masked_lines), 1):
        if o == m:
            continue
        lost = {r for r, rx in rules if rx.search(o)} - {r for r, rx in rules if rx.search(m)} - {"WO-EVALPKG"}
        for r in sorted(lost):
            violations.append((rel, no, r, o.strip()[:160]))
    allowed = []
    for start, _end, decoded in spans:
        no = len((text[:start] + "x").splitlines())
        allowed.append((rel, no, "WO-EVALPKG", "code.toolSources[].path " + decoded))
    return violations, allowed


def is_freeze_allowance(hit):
    return hit[0].startswith(FREEZE_DIR) and hit[2] == "WO-EVALPKG" and hit[3].startswith("code.toolSources[].path ")


def evaluate(entries):
    """entries: iterable of (rel, kind, payload); kind is 'text' (payload str), 'link' (payload
    link text) or 'unopened' (payload None). Returns (violations, allowed_hits, stats); allowed_hits
    holds policy-document hits and freeze-manifest tool-source hits (is_freeze_allowance)."""
    violations, allowed, stats = [], [], {"text": 0, "link": 0, "unopened": 0, "excluded": 0}
    for rel, kind, payload in entries:
        if is_excluded(rel):
            stats["excluded"] += 1
            continue
        stats[kind] += 1
        hits = scan_name(rel)
        if kind == "text" and FREEZE_FILE_RX.fullmatch(rel):
            v, a = scan_freeze_manifest(rel, payload)
            violations.extend(hits + v)
            allowed.extend(a)
            continue
        if kind == "text":
            hits += scan_text(rel, payload)
        elif kind == "link" and GOLD_NAME in payload.lower():
            hits.append((rel, 0, "WO-GOLD", "symbolic link text names the gold directory"))
        (allowed if is_policy_doc(rel) else violations).extend(hits)
    return violations, allowed, stats


def assert_clean(violations):
    if violations:
        lines = ["%s:%d: %s: %s" % h for h in violations]
        raise AssertionError(
            "L1 leakage guard: %d reference(s) that could read evaluation labels:\n  " % len(violations)
            + "\n  ".join(lines)
        )


def iter_tree(root=ROOT):
    """Walk the scan roots without following links. Yields (rel, kind, payload)."""
    for top in SCAN_ROOTS:
        base = os.path.join(root, top)
        if not os.path.isdir(base):
            continue
        for dirpath, dirnames, filenames in os.walk(base, followlinks=False):
            rel_dir = os.path.relpath(dirpath, root).replace(os.sep, "/")
            keep = []
            for d in sorted(dirnames):
                full = os.path.join(dirpath, d)
                rel = rel_dir + "/" + d
                if os.path.islink(full):
                    yield rel, "link", os.readlink(full)
                elif d in PRUNE_NAMES or (rel.startswith(ER_SRC) and d == "evaluation"):
                    continue
                else:
                    keep.append(d)
            dirnames[:] = keep
            for f in sorted(filenames):
                full = os.path.join(dirpath, f)
                rel = rel_dir + "/" + f
                if os.path.islink(full):
                    yield rel, "link", os.readlink(full)
                elif f.lower().endswith(NEVER_OPEN_SUFFIXES):
                    yield rel, "unopened", None
                elif os.path.isfile(full):
                    with open(full, "rb") as fh:
                        yield rel, "text", fh.read().decode("latin-1")


class TreeScan(unittest.TestCase):
    """Today's tree."""

    @classmethod
    def setUpClass(cls):
        cls.violations, cls.allowed, cls.stats = evaluate(iter_tree())

    def test_report_scope(self):
        s = self.stats
        sys.stderr.write(
            "\n[L1] scanned text files %d, links %d (not followed), unopened .csv/.zip %d\n"
            % (s["text"], s["link"], s["unopened"])
        )
        sys.stderr.write("[L1] violations %d\n" % len(self.violations))
        for h in self.violations:
            sys.stderr.write("[L1]   %s:%d %s: %s\n" % h)
        by_file = {}
        policy = [h for h in self.allowed if not is_freeze_allowance(h)]
        freeze = [h for h in self.allowed if is_freeze_allowance(h)]
        for rel, _no, rule, _line in policy:
            by_file.setdefault(rel, {}).setdefault(rule, 0)
            by_file[rel][rule] += 1
        sys.stderr.write("[L1] allowed policy-document hits (listed, not failing): %d\n" % len(policy))
        for rel in sorted(by_file):
            sys.stderr.write(
                "[L1]   %s %s\n" % (rel, ", ".join("%s=%d" % kv for kv in sorted(by_file[rel].items())))
            )
        sys.stderr.write(
            "[L1] allowed freeze-manifest tool-source hits (EV 8 item 4; listed, not failing): %d\n" % len(freeze)
        )
        for h in freeze:
            sys.stderr.write("[L1]   %s:%d %s: %s\n" % h)
        self.assertGreater(s["text"], 100, "scan reached too few files; scope roots missing?")

    def test_no_label_reference_outside_evaluation_tool(self):
        assert_clean(self.violations)

    def test_committed_freeze_manifest_tool_sources_are_the_allowed_hits(self):
        """F-1 positive control on the real file: every allowed freeze hit is one of its
        code.toolSources[].path values, each listed once, and they are all of them (18 at freeze
        er-evaluation-freeze-v1, SHA-256 2ccedbb5...)."""
        rel = FREEZE_DIR + "er-evaluation-freeze-v1.json"
        full = os.path.join(ROOT, rel)
        if not os.path.isfile(full):
            self.skipTest("no committed freeze manifest at " + rel)
        with open(full, "r", encoding="latin-1") as fh:
            doc = json.load(fh)
        expected = sorted(e["path"] for e in doc["code"]["toolSources"])
        self.assertEqual(len(expected), 18)
        got = sorted(h[3][len("code.toolSources[].path "):] for h in self.allowed
                     if is_freeze_allowance(h) and h[0] == rel)
        self.assertEqual(got, expected)
        self.assertEqual([h for h in self.violations if h[0].startswith(FREEZE_DIR)], [])


class GuardBites(unittest.TestCase):
    """In-memory planted lines. No repository file is edited."""

    BENIGN = "object Fine { val x = 1 }\n"

    def _violations(self, rel, text):
        return evaluate([(rel, "text", text)])[0]

    def _assert_bites(self, rel, text, rule):
        v = self._violations(rel, text)
        self.assertTrue(any(h[0] == rel and h[2] == rule for h in v), "expected %s at %s, got %r" % (rule, rel, v))
        with self.assertRaises(AssertionError) as cm:
            assert_clean(v)
        self.assertIn(rel, str(cm.exception))

    def _assert_quiet(self, rel, text):
        self.assertEqual(self._violations(rel, text), [])

    def test_gold_path(self):
        self._assert_bites(
            "modules/hadoop/src/main/scala/scholarchain/hadoop/Planted.scala",
            'val p = "/home/user/' + GOLD_NAME.upper() + '/b2"\n',
            "WO-GOLD",
        )

    def test_gold_symlink_text(self):
        v = evaluate([("tests/x/link", "link", "/home/user/" + GOLD_NAME + "/b2")])[0]
        self.assertEqual([h[2] for h in v], ["WO-GOLD"])

    def test_return_file_name_in_text(self):
        self._assert_bites("prompts/adjudication/planted.md", "read ScholarChain-24-Human-Reviewed.csv\n", "WO-RETURN")
        self._assert_bites("modules/storage/src/main/scala/P.scala", 'glob("*.csv").filter(_.contains("human-reviewed"))\n', "WO-RETURN")

    def test_return_file_name_as_file_name(self):
        v = evaluate([("tests/datasets/x-human-reviewed.csv", "unopened", None)])[0]
        self.assertEqual([h[2] for h in v], ["WO-RETURN"])

    def test_header(self):
        hdr = ",".join(["candidate_id", "label", "id_conflict", "evidence_note"])
        self._assert_bites("tests/contracts/src/test/scala/P.scala", 'val h = "' + hdr + '"\n', "WO-HEADER")
        split = 'Seq("candidate_id", "label", "id_conflict", "evidence_note")\n'
        self._assert_bites("modules/rag/src/main/scala/P.scala", split, "WO-HEADER")

    def test_evaluation_package_forms(self):
        rel = "modules/spark/src/main/scala/scholarchain/spark/P.scala"
        for line in (
            "import scholarchain.evaluation.ReturnFile\n",
            "val m = _root_.scholarchain.evaluation.Metrics\n",
            "export scholarchain . evaluation.*\n",
            'Class.forName("scholarchain.evaluation.Runner")\n',
            "resource scholarchain/evaluation/Report.class\n",
            "package scholarchain\npackage evaluation\n",
            "package scholarchain\nimport evaluation.Join\n",
        ):
            self._assert_bites(rel, line, "WO-EVALPKG")

    def test_evaluation_dir_in_other_module_is_scanned(self):
        self._assert_bites(
            "modules/hadoop/src/main/scala/scholarchain/evaluation/X.scala",
            "package scholarchain.evaluation\n",
            "WO-EVALPKG",
        )

    def test_non_evaluation_package_in_entity_resolution_is_scanned(self):
        self._assert_bites(
            "modules/entity-resolution/src/main/scala/scholarchain/calibration/X.scala",
            "import scholarchain.evaluation.Join\n",
            "WO-EVALPKG",
        )

    def test_ev_scope_tokens(self):
        self._assert_bites("modules/core/src/main/scala/scholarchain/domain/P.scala", "case class R(id_conflict: String)\n", "EV-COLUMN")
        self._assert_bites("modules/hadoop/src/main/scala/P.scala", "val n = row.evidence_note\n", "EV-COLUMN")
        self._assert_bites("modules/spark/src/main/scala/P.scala", "enum Label { case SAME, DIFFERENT, UNCERTAIN }\n", "EV-LABEL")
        self._assert_bites("prompts/adjudication/p.md", "Use ReturnFile to read the answers.\n", "EV-READER")

    def test_ev_tokens_only_in_ev_scope(self):
        self._assert_quiet("modules/storage/src/main/scala/P.scala", "val UNCERTAIN = 0 // id_conflict\n")

    def test_exclusions(self):
        hdr = ",".join(["candidate_id", "label", "id_conflict", "evidence_note"])
        planted = "import scholarchain.evaluation.X\n" + hdr + "\n" + GOLD_NAME + "\n"
        for rel in (
            "modules/entity-resolution/src/main/scala/scholarchain/evaluation/ReturnFile.scala",
            "modules/entity-resolution/src/test/scala/scholarchain/evaluation/ReturnFileSpec.scala",
            "modules/hadoop/target/scala-3/x.scala",
            "tests/contracts/target/x.txt",
            SELF_REL,
        ):
            self._assert_quiet(rel, planted)

    def test_policy_docs_are_listed_not_failed(self):
        v, allowed, _ = evaluate([(POLICY_DOCS + "x.md", "text", "file ScholarChain-24-human-reviewed.csv\n")])
        self.assertEqual(v, [])
        self.assertEqual([h[2] for h in allowed], ["WO-RETURN"])

    def test_known_benign_text_is_quiet(self):
        for rel, text in (
            ("modules/core/src/main/scala/P.scala", "case SIDE_ID_CONFLICT => x // ID_SAME_EVIDENCE_DIFFERENT\n"),
            ("tests/datasets/t.py", "that a human-reviewed rollback of the tracked state\n"),
            ("modules/hadoop/src/main/scala/P.scala", "package scholarchain.hadoop\nimport scholarchain.evaluations2.X\n"),
            ("tests/x.py", "orcid_conflicts = []\n"),
        ):
            self._assert_quiet(rel, text)

    def test_benign_file_passes(self):
        self._assert_quiet("modules/core/src/main/scala/P.scala", self.BENIGN)


# The 18 tool source names of freeze er-evaluation-freeze-v1 (record 753), for in-memory manifests.
TOOL_NAMES = (
    "AttemptLog", "Basics", "ClusterLevel", "Decisions", "ErrorAnalysis", "Evaluation", "FreezeManifest", "Join",
    "Metrics", "PathGuard", "PreLabel", "Report", "ReturnFile", "Runner", "Sensitivity", "Session",
    "SyntheticFixtures", "SyntheticTree",
)
TOOL_PREFIX = "modules/entity-resolution/src/main/scala/scholarchain/" + "evaluation/"


def tool_path(name):
    return TOOL_PREFIX + name + ".scala"


def manifest(tool_paths=None, scorer_paths=(), statement="The orchestrator verified the trees.", extra=None,
             indent=2):
    """An in-memory freeze manifest shaped like the committed one."""
    doc = {
        "schemaVersion": "er-evaluation-freeze-v1",
        "code": {
            "commit": "0" * 40,
            "cleanTreeStatement": statement,
            "scorerSources": [{"path": p, "sha256": "a" * 64} for p in scorer_paths],
            "toolSources": [{"path": p, "sha256": "b" * 64}
                            for p in (tool_paths if tool_paths is not None else [tool_path(n) for n in TOOL_NAMES])],
        },
    }
    if extra:
        extra(doc)
    return json.dumps(doc, indent=indent, ensure_ascii=False) + "\n"


class FreezeManifestBinding(unittest.TestCase):
    """F-1 (work order 5A-TE-F1F2): only code.toolSources[].path tool-source references of a freeze
    manifest are allowed. In-memory; no repository file is edited."""

    REL = FREEZE_DIR + "er-evaluation-freeze-v1.json"

    def _eval(self, text, rel=None):
        v, allowed, _ = evaluate([(rel or self.REL, "text", text)])
        return v, allowed

    def _assert_detected(self, text, rule, rel=None, allowed_count=None):
        v, allowed = self._eval(text, rel)
        self.assertTrue(any(h[2] == rule for h in v), "expected %s, got violations %r" % (rule, v))
        with self.assertRaises(AssertionError):
            assert_clean(v)
        if allowed_count is not None:
            self.assertEqual(len(allowed), allowed_count, allowed)
        return v, allowed

    # -- positive controls

    def test_the_18_tool_sources_are_allowed_and_listed(self):
        v, allowed = self._eval(manifest())
        self.assertEqual(v, [])
        self.assertEqual(len(allowed), 18)
        self.assertTrue(all(is_freeze_allowance(h) for h in allowed))
        self.assertEqual(sorted(h[3].split(" ", 1)[1] for h in allowed), sorted(tool_path(n) for n in TOOL_NAMES))
        lines = manifest().splitlines()
        for rel, no, rule, _ in allowed:
            self.assertEqual((rel, rule), (self.REL, "WO-EVALPKG"))
            self.assertIn(TOOL_PREFIX, lines[no - 1], "listed line number does not hold the path")

    def test_without_the_allowance_the_same_manifest_would_fail(self):
        """The rule still bites on the same bytes outside the freeze directory (control for the control)."""
        v, allowed = self._eval(manifest(), rel="modules/entity-resolution/evaluation/x.json")
        self.assertEqual(len([h for h in v if h[2] == "WO-EVALPKG"]), 18)
        self.assertEqual(allowed, [])

    def test_compact_one_line_manifest_is_allowed(self):
        v, allowed = self._eval(manifest(indent=None))
        self.assertEqual(v, [])
        self.assertEqual(len(allowed), 18)

    # -- negative controls: prohibited references in a freeze manifest are still detected

    def test_import_form_in_a_statement_member(self):
        for stmt in ("import scholarchain.evaluation.ReturnFile", "val r = _root_.scholarchain.evaluation.Runner",
                     'Class.forName("scholarchain.evaluation.Runner")', "export scholarchain . evaluation.*"):
            v, allowed = self._assert_detected(manifest(statement=stmt), "WO-EVALPKG", allowed_count=18)
            self.assertEqual(len(v), 1, (stmt, v))

    def test_tool_source_path_outside_code_tool_sources(self):
        p = tool_path("ReturnFile")
        cases = (
            manifest(scorer_paths=[p]),
            manifest(statement=p),
            manifest(statement="see " + p + " for the reader"),
            manifest(extra=lambda d: d.__setitem__("toolSources", [{"path": p}])),
            manifest(extra=lambda d: d["code"]["toolSources"][0].__setitem__("note", p)),
            manifest(extra=lambda d: d["code"]["toolSources"][0].__setitem__("sha256", p)),
            manifest(extra=lambda d: d["code"].__setitem__("toolSources", d["code"]["toolSources"] + [[p]])),
            manifest(extra=lambda d: d["code"].__setitem__("toolSources", d["code"]["toolSources"] + [p])),
            manifest(extra=lambda d: d["code"]["toolSources"][0].__setitem__("path", {"path": p})),
            manifest(extra=lambda d: d.__setitem__("p", {"code": {"toolSources": [{"path": p}]}})),
        )
        for text in cases:
            v, allowed = self._assert_detected(text, "WO-EVALPKG")
            self.assertEqual(len(v), 1, v)

    def test_right_prefix_but_not_a_scala_file_of_that_package(self):
        bad = (
            TOOL_PREFIX + "Runner.class",
            TOOL_PREFIX + "Runner.scala.bak",
            TOOL_PREFIX + "Runner.scalax",
            TOOL_PREFIX + "sub/Runner.scala",
            TOOL_PREFIX + "../Runner.scala",
            TOOL_PREFIX + ".scala",
            TOOL_PREFIX + "Run-ner.scala",
            TOOL_PREFIX + "Runner.scala ",
            " " + TOOL_PREFIX + "Runner.scala",
            "./" + TOOL_PREFIX + "Runner.scala",
            TOOL_PREFIX,
            TOOL_PREFIX.replace("src/main", "src/test") + "RunnerSpec.scala",
            TOOL_PREFIX.replace("entity-resolution", "hadoop") + "Runner.scala",
            "scholarchain.evaluation.Runner",
            "/home/x/ScholarChain/" + TOOL_PREFIX + "Runner.scala",
        )
        for p in bad:
            v, allowed = self._assert_detected(manifest(tool_paths=[tool_path("Join"), p]), "WO-EVALPKG",
                                               allowed_count=1)
            self.assertEqual(len(v), 1, (p, v))

    def test_escaped_spelling_of_an_allowed_path_is_not_allowed(self):
        """The decoded value has the allowed form, but the token is not written verbatim."""
        text = manifest(tool_paths=[tool_path("Join")]).replace("evaluation/Join.scala", "evaluation/Join.\\u0073cala")
        self.assertIn("\\u0073", text)
        self.assertEqual(json.loads(text)["code"]["toolSources"][0]["path"], tool_path("Join"))
        self._assert_detected(text, "WO-EVALPKG", allowed_count=0)

    def test_extra_reference_on_the_same_line_as_an_allowed_path(self):
        text = manifest(indent=None, statement="import scholarchain.evaluation.Join")
        self._assert_detected(text, "WO-EVALPKG", allowed_count=18)

    def test_gold_directory_name(self):
        for stmt in ("/home/user/" + GOLD_NAME + "/b2", GOLD_NAME.upper()):
            self._assert_detected(manifest(statement=stmt), "WO-GOLD", allowed_count=18)
        self._assert_detected(manifest(tool_paths=[tool_path("Join"), "/home/u/" + GOLD_NAME + "/b2/Join.scala"]),
                              "WO-GOLD", allowed_count=1)

    def test_return_file_header(self):
        hdr = ",".join(["candidate_id", "label", "id_conflict", "evidence_note"])
        self._assert_detected(manifest(statement="header " + hdr), "WO-HEADER", allowed_count=18)
        split = manifest(extra=lambda d: d.__setitem__("columns", ["candidate_id", "label", "id_conflict",
                                                                   "evidence_note"]), indent=None)
        self._assert_detected(split, "WO-HEADER", allowed_count=18)

    def test_return_file_name(self):
        self._assert_detected(manifest(statement="read ScholarChain-24-human-reviewed.csv"), "WO-RETURN",
                              allowed_count=18)

    def test_hit_of_another_rule_spanning_an_allowed_path_still_fails(self):
        """A WO-RETURN match whose span crosses the blanked tool-source tokens is not lost."""
        text = manifest(indent=None, statement="human-reviewed",
                        extra=lambda d: d.__setitem__("tail", "x.csv"))
        i, j, k = text.index("human-reviewed"), text.index(TOOL_PREFIX), text.index("x.csv")
        self.assertLess(i, j)
        self.assertLess(j, k)
        self.assertEqual(text.count("\n"), 1)
        self._assert_detected(text, "WO-RETURN", allowed_count=18)

    def _assert_only_lost_branch_reports(self, text, rule, line_no, allowed_count):
        """Precondition: the masked text alone has no `rule` hit, so only the `lost` re-report in
        scan_freeze_manifest can report it. Then: exactly one `rule` violation, on line_no, carrying
        the original (unmasked) line, while the allowance is still listed."""
        spans = freeze_tool_source_spans(self.REL, text)
        self.assertEqual(len(spans), allowed_count, spans)
        chars = list(text)
        for start, end, _d in spans:
            chars[start:end] = " " * (end - start)
        masked = "".join(chars)
        self.assertEqual([h for h in scan_text(self.REL, masked) if h[2] == rule], [],
                         "precondition: the masked scan must not see %s by itself" % rule)
        self.assertTrue(any(h[2] == rule for h in scan_text(self.REL, text)),
                        "precondition: the unmasked text must hold a %s hit" % rule)
        v, allowed = self._assert_detected(text, rule, allowed_count=allowed_count)
        hits = [h for h in v if h[2] == rule]
        self.assertEqual(len(hits), 1, v)
        self.assertEqual(hits[0][:3], (self.REL, line_no, rule))
        self.assertEqual(hits[0][3], text.splitlines()[line_no - 1].strip()[:160])
        self.assertEqual([h for h in v if h[2] != rule], [], v)

    def test_hit_lost_by_masking_an_allowed_path_is_re_reported(self):
        """A-1 (record 760, work order 5A-TE-A1): an allowed tool-source path token that itself holds
        part of a non-WO-EVALPKG match. `human_reviewed` is a valid identifier, so
        .../evaluation/human_reviewed.scala is allowed and its own hits are WO-EVALPKG only; with an
        x.csv on the same line the original line matches WO-RETURN, and blanking the token removes
        the match. Only the `lost` re-report keeps it a violation."""
        hr = tool_path("human_reviewed")
        self.assertEqual({h[2] for h in scan_text(self.REL, hr)}, {"WO-EVALPKG"})
        # Token before the .csv (first WO-RETURN alternative), compact one-line manifest.
        after = manifest(tool_paths=[tool_path("Join"), hr], indent=None,
                         extra=lambda d: d.__setitem__("tail", "x.csv"))
        self.assertLess(after.index(hr), after.index("x.csv"))
        self.assertEqual(after.count("\n"), 1)
        self._assert_only_lost_branch_reports(after, "WO-RETURN", 1, 2)
        # .csv before the token (second WO-RETURN alternative).
        before = manifest(tool_paths=[tool_path("Join"), hr], indent=None, statement="x.csv")
        self.assertLess(before.index("x.csv"), before.index(hr))
        self._assert_only_lost_branch_reports(before, "WO-RETURN", 1, 2)
        # Pretty-printed manifest with the token and an x.csv member joined on one later line, so the
        # re-report must carry that line's number, not line 1.
        pretty = manifest(tool_paths=[tool_path("Join"), hr],
                          extra=lambda d: d["code"]["toolSources"][1].__setitem__("sha256", "x.csv"))
        sep = '",\n' + " " * 8 + '"sha256": "x.csv"'
        self.assertEqual(pretty.count(hr + sep), 1)
        pretty = pretty.replace(hr + sep, hr + '", "sha256": "x.csv"')
        self.assertEqual(json.loads(pretty)["code"]["toolSources"][1], {"path": hr, "sha256": "x.csv"})
        line_no = next(n for n, line in enumerate(pretty.splitlines(), 1) if hr in line)
        self.assertGreater(line_no, 1)
        self._assert_only_lost_branch_reports(pretty, "WO-RETURN", line_no, 2)

    def test_non_conforming_files_get_no_allowance(self):
        good = manifest()
        for rel, text in (
            (FREEZE_DIR + "sub/er-evaluation-freeze-v1.json", good),
            (FREEZE_DIR + "er-evaluation-freeze-v1.txt", good),
            ("modules/hadoop/evaluation/freeze/er-evaluation-freeze-v1.json", good),
            ("modules/entity-resolution/evaluation/freezer/er-evaluation-freeze-v1.json", good),
            (self.REL, good.replace('"er-evaluation-freeze-v1"', '"er-evaluation-report-v1"')),
            (self.REL, good.replace('"schemaVersion": "er-evaluation-freeze-v1",', "")),
            (self.REL, good + "x"),
            (self.REL, good.rstrip() + ",{}"),
            (self.REL, good.rstrip()[:-1]),
            (self.REL, "[" + good + "]"),
            (self.REL, good.replace('"commit"', '"code": {}, "commit"', 1).replace(
                '"schemaVersion"', '"code": {"toolSources": []}, "schemaVersion"', 1)),
        ):
            v, allowed = self._eval(text, rel=rel)
            self.assertEqual(allowed, [], rel)
            self.assertGreaterEqual(len([h for h in v if h[2] == "WO-EVALPKG"]), 18, rel)

    def test_duplicate_key_gets_no_allowance(self):
        text = manifest(tool_paths=[tool_path("Join")]).replace(
            '"path": "%s"' % tool_path("Join"), '"path": "%s", "path": "x"' % tool_path("Join"))
        self._assert_detected(text, "WO-EVALPKG", allowed_count=0)

    def test_ev13_set_still_applies_where_in_scope(self):
        """EV-13 is out of scope for modules/entity-resolution; the shared scanner still reports it in a
        conforming JSON file in scope, so the freeze path adds no EV-13 exemption."""
        v = evaluate([("modules/core/x.json", "text", manifest(statement="UNCERTAIN id_conflict"))])[0]
        self.assertTrue({"EV-LABEL", "EV-COLUMN"} <= {h[2] for h in v}, v)
        v, allowed = self._eval(manifest(statement="UNCERTAIN id_conflict ReturnFile"))
        self.assertEqual((v, len(allowed)), ([], 18))

    def test_parser_matches_json_loads_and_records_value_paths(self):
        text = manifest()
        doc, spans = parse_json_spans(text)
        self.assertEqual(doc, json.loads(text))
        tool = [s for s in spans if _path_matches(s[0], TOOL_SOURCE_JSON_PATH)]
        self.assertEqual(len(tool), 18)
        for _p, start, end, decoded in tool:
            self.assertEqual(text[start:end], '"' + decoded + '"')
        for bad in ('{"a": 1,}', '{"a": 01}', '{"a": tru}', '{"a": 1} 2', '{"a": NaN}', '{"a": "\x01"}'):
            with self.assertRaises(ValueError, msg=bad):
                parse_json_spans(bad)


if __name__ == "__main__":
    unittest.main()
