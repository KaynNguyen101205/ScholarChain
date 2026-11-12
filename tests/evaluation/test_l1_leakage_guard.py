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

Never opened. Symbolic links (their link text is checked for the gold-directory name, the target is
not read) and files ending in .csv or .zip (their names are checked only).
"""

import fnmatch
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


def evaluate(entries):
    """entries: iterable of (rel, kind, payload); kind is 'text' (payload str), 'link' (payload
    link text) or 'unopened' (payload None). Returns (violations, allowed_doc_hits, stats)."""
    violations, allowed, stats = [], [], {"text": 0, "link": 0, "unopened": 0, "excluded": 0}
    for rel, kind, payload in entries:
        if is_excluded(rel):
            stats["excluded"] += 1
            continue
        stats[kind] += 1
        hits = scan_name(rel)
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
        for rel, _no, rule, _line in self.allowed:
            by_file.setdefault(rel, {}).setdefault(rule, 0)
            by_file[rel][rule] += 1
        sys.stderr.write("[L1] allowed policy-document hits (listed, not failing): %d\n" % len(self.allowed))
        for rel in sorted(by_file):
            sys.stderr.write(
                "[L1]   %s %s\n" % (rel, ", ".join("%s=%d" % kv for kv in sorted(by_file[rel].items())))
            )
        self.assertGreater(s["text"], 100, "scan reached too few files; scope roots missing?")

    def test_no_label_reference_outside_evaluation_tool(self):
        assert_clean(self.violations)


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


if __name__ == "__main__":
    unittest.main()
