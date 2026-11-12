#!/usr/bin/env python3
"""Independent expected decisions for match-scoring-v1, compared with domain-engineer's vectors.

Owner: test-engineer, work order 5A-TE-SCORE (record 668) items 1, 3 and 4. Standard library only:

    python3 -I -B -m unittest discover -s tests/matching -t tests/matching -v

The reference (ms_reference.py) is written from the policy text. The domain vectors file
modules/core/src/test/resources/matching/match-scoring-vectors.synthetic.json is read only, as the
thing under comparison; its generator is never read or imported. Every disagreement fails a test.
"""

import hashlib
import itertools
import json
import os
import sys
import unittest

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, HERE)

import ms_reference as R  # noqa: E402
from ms_reference import MB, ML, MR, NA, P, build, decide  # noqa: E402

ROOT = os.path.abspath(os.path.join(HERE, "..", ".."))
VECTORS = os.path.join(ROOT, "modules", "core", "src", "test", "resources", "matching",
                       "match-scoring-vectors.synthetic.json")
MS_FILE = os.path.join(ROOT, "modules", "entity-resolution", "policy", "match-scoring-v1.md")
LA_FILE = os.path.join(ROOT, "modules", "entity-resolution", "policy", "llm-adjudication-v1.md")
# Accepted bytes (human order record 728; work order 5A-TE-ACC-PINS, record 732).
MS_SHA = "447f264a731075634741b746cd26b10f26cd97710511db639cb043db08905594"
LA_SHA = "a7f31b037c5fe96e4798c7983b257147c08ab363cd08763604d8b57411e93662"
# DRAFT bytes this reference was written from (commit b72fb18c). Historical; kept for the diff proof.
MS_DRAFT_SHA = "2fd7c47806f628e62ad8cbaed6c40e12433e9f202ef7a887ea6a0402e9a0b585"
LA_DRAFT_SHA = "8cb4affa117658d4d4e13f49fb59ff3920f2b55e17b010c233933b69e4041c50"
DRAFT_LINES = os.path.join(HERE, "fixtures", "policy-draft-status-lines-v1.json")
LA_PIN_TOKEN = b"PENDING-LA-ACCEPTANCE"


def sha_file(path):
    with open(path, "rb") as fh:
        return hashlib.sha256(fh.read()).hexdigest()


def load_vectors():
    with open(VECTORS, "rb") as fh:
        return json.loads(fh.read().decode("utf-8"))


def feats_from_vectors(rows):
    return [(r[0], r[1], r[2]) for r in rows]


# ----------------------------------------------------------------------------------------------
# E1 to E16 (MS section 11), each with every feature the example states.

EX = {
    "E1": ("WORK", {"exactId.doiShared": P(1), "exactId.doiDisjoint": P(0), "title.tokensEqual": P(1),
                    "title.tokenInter": P(6), "title.tokenUnion": P(6), "year.distance": P(0),
                    "authors.firstFamilyEqual": P(1), "authors.keyInter": P(3), "authors.keyUnion": P(3),
                    "authors.countLeft": P(3), "authors.countRight": P(3)}),
    "E2": ("WORK", {"exactId.doiShared": P(1), "exactId.doiDisjoint": P(0), "title.tokensEqual": P(0),
                    "title.tokenInter": P(1), "title.tokenUnion": P(9), "year.distance": P(4),
                    "authors.firstFamilyEqual": P(1), "authors.keyInter": P(3), "authors.keyUnion": P(3),
                    "authors.countLeft": P(3), "authors.countRight": P(3)}),
    "E3": ("WORK", {"exactId.doiDisjoint": P(1), "exactId.doiShared": P(0), "title.tokensEqual": P(1),
                    "title.tokenInter": P(7), "title.tokenUnion": P(7), "year.distance": P(1),
                    "authors.firstFamilyEqual": P(1), "authors.keyInter": P(3), "authors.keyUnion": P(3),
                    "authors.countLeft": P(3), "authors.countRight": P(3)}),
    "E4": ("WORK", {"exactId.doiShared": MR, "exactId.doiDisjoint": MR, "title.tokensEqual": P(1),
                    "title.tokenInter": P(5), "title.tokenUnion": P(5), "year.distance": P(0),
                    "authors.firstFamilyEqual": P(1), "authors.keyInter": P(4), "authors.keyUnion": P(4),
                    "authors.countLeft": P(4), "authors.countRight": P(4)}),
    "E5": ("WORK", {"title.tokensEqual": P(1), "title.tokenInter": P(5), "title.tokenUnion": P(5),
                    "year.distance": P(0), "authors.firstFamilyEqual": P(0), "authors.keyInter": P(1),
                    "authors.keyUnion": P(6), "authors.countLeft": P(2), "authors.countRight": P(6)}),
    "E6": ("MENTION", {"exactId.orcidShared": MB, "exactId.orcidDisjoint": MB, "work.exactIdShared": P(1),
                       "position.left": P(2), "position.right": P(2), "teamSize.left": P(5),
                       "teamSize.right": P(5), "name.familyEqual": P(1), "name.foldedEqual": P(0),
                       "name.initialsCompatible": P(1), "name.firstGivenEqual": NA}),
    "E7": ("MENTION", {"work.exactIdShared": MB, "work.titleTokenInter": P(2), "work.titleTokenUnion": P(11),
                       "work.yearDistance": P(2), "name.familyEqual": P(1), "name.firstGivenEqual": P(1),
                       "name.initialsCompatible": P(1), "name.foldedEqual": P(1),
                       "coauthor.keyInter": P(2), "coauthor.keyUnion": P(5)}),
    "E8": ("MENTION", {"work.exactIdShared": P(0), "work.titleTokenInter": P(9), "work.titleTokenUnion": P(9),
                       "work.yearDistance": P(0), "name.familyEqual": P(1), "name.firstGivenEqual": P(1),
                       "name.initialsCompatible": P(1), "name.foldedEqual": P(1),
                       "coauthor.keyInter": P(0), "coauthor.keyUnion": P(6)}),
    "E9": ("MENTION", {"work.exactIdShared": P(1), "position.left": P(0), "position.right": P(3),
                       "name.familyEqual": P(0), "name.foldedEqual": P(0), "name.familyEditDistance": P(5)}),
    "E10": ("MENTION", {"exactId.orcidShared": P(1), "exactId.orcidDisjoint": P(0), "name.familyEqual": P(0),
                        "name.foldedEqual": P(0), "name.familyEditDistance": P(4), "work.exactIdShared": P(1),
                        "position.left": P(1), "position.right": P(1)}),
    "E11": ("WORK", {"title.tokensEqual": P(1), "title.tokenInter": P(3), "title.tokenUnion": P(3),
                     "year.distance": ML, "authors.countLeft": P(0), "authors.countRight": P(0),
                     "authors.firstFamilyEqual": MB, "authors.keyInter": P(0), "authors.keyUnion": P(0)}),
    "E12": ("MENTION", {"work.exactIdShared": P(1), "position.left": P(1), "position.right": P(3),
                        "name.familyEqual": P(1), "name.foldedEqual": P(1), "name.firstGivenEqual": P(1),
                        "name.initialsCompatible": P(1)}),
    "E13": ("WORK", {"title.tokensEqual": P(1), "title.tokenInter": P(5), "title.tokenUnion": P(5),
                     "year.distance": MB, "authors.firstFamilyEqual": ML, "authors.keyInter": P(2),
                     "authors.keyUnion": P(3), "authors.countLeft": P(3), "authors.countRight": P(3)}),
    "E14": ("WORK", {"title.tokensEqual": P(0), "title.tokenInter": P(9), "title.tokenUnion": P(10),
                     "year.distance": P(1), "authors.firstFamilyEqual": P(0), "authors.keyInter": P(4),
                     "authors.keyUnion": P(5), "authors.countLeft": P(5), "authors.countRight": P(5)}),
    "E15": ("WORK", {"exactId.conflictsLeft": P(1), "title.tokensEqual": P(0), "title.tokenInter": P(7),
                     "title.tokenUnion": P(10), "year.distance": P(0), "authors.firstFamilyEqual": P(1),
                     "authors.keyInter": P(1), "authors.keyUnion": P(4), "authors.countLeft": P(3),
                     "authors.countRight": P(3)}),
    "E16": ("MENTION", {"exactId.conflictsRight": P(2), "work.exactIdShared": P(0), "name.familyEqual": P(0),
                        "name.foldedEqual": P(0), "name.familyEditDistance": P(6), "name.initialsCompatible": P(1),
                        "coauthor.keyInter": P(0), "coauthor.keyUnion": P(5)}),
}

# (W, rule list, outcome, path, score) as section 11 states them.
EX_EXPECT = {
    "E1": (80, ["X-W-DOI-SHARED"], "ACCEPTED", "EXACT_ID", "0.9961"),
    "E2": (-30, ["X-W-DOI-SHARED-UNCORROBORATED"], "CONFLICT", "EXACT_ID", None),
    "E3": (73, ["X-W-DOI-DISJOINT-CONTRADICTED"], "CONFLICT", "EXACT_ID", None),
    "E4": (80, ["D-W-TITLE-YEAR-AUTHORS"], "ACCEPTED", "DETERMINISTIC_BIBLIOGRAPHIC", "0.9961"),
    "E5": (10, ["P-LLM-BAND", "L-ROUTED", "L-STUB-ABSTAIN"], "UNRESOLVED", "LLM_ADJUDICATED", None),
    "E6": (42, ["D-M-SAME-WORK-SLOT-NAME"], "ACCEPTED", "DETERMINISTIC_BIBLIOGRAPHIC", "0.9484"),
    "E7": (43, ["P-ACCEPT"], "ACCEPTED", "PROBABILISTIC", "0.9517"),
    "E8": (20, ["P-LLM-BAND", "L-ROUTED", "L-STUB-ABSTAIN"], "UNRESOLVED", "LLM_ADJUDICATED", None),
    "E9": (-15, ["P-REJECT"], "REJECTED", "PROBABILISTIC", "0.2612"),
    "E10": (0, ["X-M-ORCID-SHARED-NAME-INCOMPATIBLE"], "CONFLICT", "EXACT_ID", None),
    "E11": (40, ["P-SINGLE-GROUP-GUARD", "L-ROUTED", "L-STUB-ABSTAIN"], "UNRESOLVED", "LLM_ADJUDICATED", None),
    "E12": (40, ["P-SAME-WORK-POSITION-GUARD", "L-ROUTED", "L-STUB-ABSTAIN"], "UNRESOLVED", "LLM_ADJUDICATED", None),
    "E13": (50, ["P-SINGLE-GROUP-GUARD", "L-ROUTED", "L-STUB-ABSTAIN"], "UNRESOLVED", "LLM_ADJUDICATED", None),
    "E14": (43, ["P-ACCEPT"], "ACCEPTED", "PROBABILISTIC", "0.9517"),
    "E15": (35, ["P-LLM-BAND", "L-ROUTED", "L-STUB-ABSTAIN"], "UNRESOLVED", "LLM_ADJUDICATED", None),
    "E16": (-35, ["P-REJECT"], "REJECTED", "PROBABILISTIC", "0.0812"),
}

STUB_TAIL = ["LLM_ROUTED", "LLM_OFFLINE_STUB_ABSTAIN", "SYNTHETIC_OFFLINE_ADJUDICATION"]
# Complete reasonCodes lists stated in section 11 (E4, E5, E13, E15, E16).
EX_CODES = {
    "E4": ["TITLE_TOKENS_EQUAL", "YEAR_DIST_0", "FIRST_FAMILY_EQUAL", "AUTHOR_J_GE_80", "TEAM_SIZE_EQUAL",
           "DOI_ABSENT", "TITLE_YEAR_AUTHORS_EXACT", "POINTS=80"],
    "E5": ["TITLE_TOKENS_EQUAL", "YEAR_DIST_0", "FIRST_FAMILY_DIFFERENT", "AUTHOR_J_LT_20", "TEAM_SIZE_FAR",
           "DOI_ABSENT"] + STUB_TAIL + ["POINTS=10"],
    "E13": ["TITLE_TOKENS_EQUAL", "YEAR_ABSENT", "FIRST_FAMILY_ABSENT", "AUTHOR_J_GE_50", "TEAM_SIZE_EQUAL",
            "DOI_ABSENT", "SINGLE_GROUP_EVIDENCE"] + STUB_TAIL + ["POINTS=50"],
    "E15": ["TITLE_J_GE_70", "YEAR_DIST_0", "FIRST_FAMILY_EQUAL", "AUTHOR_J_GE_20", "TEAM_SIZE_EQUAL",
            "DOI_ABSENT", "SIDE_ID_CONFLICT"] + STUB_TAIL + ["POINTS=35"],
    "E16": ["FAMILY_DIFFERENT", "DIFFERENT_OR_UNKNOWN_WORK", "COAUTHOR_NONE_OF_MANY", "ORCID_ABSENT",
            "SIDE_ID_CONFLICT", "POINTS=-35"],
}


class PolicyPins(unittest.TestCase):
    """The live policy files are the accepted bytes, and those differ from the DRAFT bytes that this
    reference was written from only on the Status row (LA, MS) and on MS's LA pin (line 9).

    The proof rebuilds the DRAFT bytes from the live accepted bytes: each changed line is put back
    (the Status rows from fixtures/policy-draft-status-lines-v1.json, copied from git show b72fb18c;
    MS line 9 by putting the placeholder token back in place of LA's accepted hash), and the result
    must hash to the DRAFT SHA-256. Any other changed byte makes that hash differ."""

    STATUS_ACCEPTED = b"| Status | **ACCEPTED.**"
    STATUS_DRAFT = b"| Status | **DRAFT. Not accepted.**"

    @staticmethod
    def read(path):
        with open(path, "rb") as fh:
            return fh.read()

    def draft_lines(self, name, draft_sha):
        with open(DRAFT_LINES, "rb") as fh:
            entry = json.loads(fh.read().decode("utf-8"))["files"][name]
        self.assertEqual(draft_sha, entry["draftSha256"])
        return {int(k): v.encode("utf-8") for k, v in entry["lines"].items()}

    def put_back_status(self, lines, drafts):
        self.assertEqual({7}, set(drafts))
        self.assertTrue(lines[6].startswith(self.STATUS_ACCEPTED), lines[6][:60])
        self.assertTrue(drafts[7].startswith(self.STATUS_DRAFT), drafts[7][:60])
        self.assertEqual(1, sum(1 for l in lines if l.startswith(b"| Status |")))
        self.assertNotEqual(drafts[7], lines[6])
        lines[6] = drafts[7]

    def test_live_policy_bytes_are_the_accepted_bytes(self):
        self.assertEqual(MS_SHA, sha_file(MS_FILE))
        self.assertEqual(LA_SHA, sha_file(LA_FILE))

    def test_la_accepted_bytes_differ_from_draft_only_on_the_status_row(self):
        lines = self.read(LA_FILE).split(b"\n")
        self.put_back_status(lines, self.draft_lines("llm-adjudication-v1.md", LA_DRAFT_SHA))
        self.assertEqual(LA_DRAFT_SHA, hashlib.sha256(b"\n".join(lines)).hexdigest())

    def test_ms_accepted_bytes_differ_from_draft_only_on_the_status_row_and_the_la_pin(self):
        data = self.read(MS_FILE)
        self.assertNotIn(LA_PIN_TOKEN, data)
        self.assertEqual(1, data.count(LA_SHA.encode("ascii")))
        lines = data.split(b"\n")
        self.assertTrue(lines[8].startswith(b"| Inputs, pinned |"), lines[8][:60])
        self.assertIn(b"`llm-adjudication-v1.md` (LA): accepted SHA-256 `" + LA_SHA.encode("ascii") + b"`", lines[8])
        lines[8] = lines[8].replace(LA_SHA.encode("ascii"), LA_PIN_TOKEN)
        self.put_back_status(lines, self.draft_lines("match-scoring-v1.md", MS_DRAFT_SHA))
        self.assertEqual(MS_DRAFT_SHA, hashlib.sha256(b"\n".join(lines)).hexdigest())


class WorkedExamples(unittest.TestCase):
    def test_e1_to_e16(self):
        for name, (kind, ov) in EX.items():
            with self.subTest(example=name):
                d = decide(build(kind, ov))
                w, rules, outcome, path, score = EX_EXPECT[name]
                self.assertEqual(w, d["W"])
                self.assertEqual(rules, d["rulesFired"])
                self.assertEqual(outcome, d["outcome"])
                self.assertEqual(path, d["matchPath"])
                self.assertEqual(score, d["score"])
                self.assertEqual("POINTS=%d" % w, d["reasonCodes"][-1])
                if name in EX_CODES:
                    self.assertEqual(EX_CODES[name], d["reasonCodes"])
                self.assertEqual(d["side"], "SIDE_ID_CONFLICT" in d["reasonCodes"])

    def test_e13_and_e14_supporting_groups(self):
        d13 = decide(build(*EX["E13"]))
        self.assertEqual([("TITLE", 40, True), ("YEAR", 0, False), ("AUTHORS", 10, False)], d13["groups"])
        d14 = decide(build(*EX["E14"]))
        self.assertEqual([("TITLE", 30, True), ("YEAR", 3, False), ("AUTHORS", 10, True)], d14["groups"])

    def test_r4_counterfactual_folded_equal_one(self):
        # MS section 11 R4 paragraph: with foldedEqual = 1, E16 -> band, E10 -> X-M-ORCID-SHARED, E9 -> guard.
        k, ov = EX["E16"]
        d = decide(build(k, dict(ov, **{"name.foldedEqual": P(1)})))
        self.assertEqual((20, "P-LLM-BAND"), (d["W"], d["rulesFired"][0]))
        k, ov = EX["E10"]
        d = decide(build(k, dict(ov, **{"name.foldedEqual": P(1)})))
        self.assertEqual((55, ["X-M-ORCID-SHARED"], "ACCEPTED"), (d["W"], d["rulesFired"], d["outcome"]))
        k, ov = EX["E9"]
        d = decide(build(k, dict(ov, **{"name.foldedEqual": P(1)})))
        self.assertEqual((40, "P-SAME-WORK-POSITION-GUARD"), (d["W"], d["rulesFired"][0]))

    def test_section_6_score_values(self):
        for w, text in [(38, "0.933"), (37, "0.9286"), (9, "0.6511"), (8, "0.6352"), (-9, "0.3489"),
                        (-8, "0.3648"), (80, "0.9961"), (50, "0.9697"), (43, "0.9517"), (42, "0.9484"),
                        (10, "0.6667"), (-15, "0.2612"), (-35, "0.0812")]:
            self.assertEqual(text, R.score_text(w), w)


# ----------------------------------------------------------------------------------------------
# Lattices (MS section 6 item 2)

WORK_TITLE = [
    ("TITLE_NO_TOKENS", 0, {"title.tokensEqual": P(1), "title.tokenInter": P(0), "title.tokenUnion": P(0)}),
    ("TITLE_TOKENS_EQUAL", 40, {"title.tokensEqual": P(1), "title.tokenInter": P(3), "title.tokenUnion": P(3)}),
    ("TITLE_TOKENS_EQUAL_SHORT", 10, {"title.tokensEqual": P(1), "title.tokenInter": P(2), "title.tokenUnion": P(2)}),
    ("TITLE_J_GE_90", 30, {"title.tokenInter": P(9), "title.tokenUnion": P(10)}),
    ("TITLE_J_GE_70", 15, {"title.tokenInter": P(7), "title.tokenUnion": P(10)}),
    ("TITLE_J_GE_50", 0, {"title.tokenInter": P(5), "title.tokenUnion": P(10)}),
    ("TITLE_J_GE_30", -20, {"title.tokenInter": P(3), "title.tokenUnion": P(10)}),
    ("TITLE_J_LT_30", -40, {"title.tokenInter": P(2), "title.tokenUnion": P(7)}),
]
WORK_YEAR = [
    ("YEAR_ABSENT", 0, {"year.distance": MR}),
    ("YEAR_DIST_0", 10, {"year.distance": P(0)}),
    ("YEAR_DIST_1", 3, {"year.distance": P(1)}),
    ("YEAR_DIST_2", -5, {"year.distance": P(2)}),
    ("YEAR_DIST_GE_3", -20, {"year.distance": P(7)}),
]
WORK_FIRST = [
    ("FIRST_FAMILY_EQUAL", 10, {"authors.firstFamilyEqual": P(1)}),
    ("FIRST_FAMILY_DIFFERENT", -10, {"authors.firstFamilyEqual": P(0)}),
    ("FIRST_FAMILY_ABSENT", 0, {"authors.firstFamilyEqual": ML}),
]
WORK_KEYS = [
    ("AUTHOR_KEYS_NONE", 0, {"authors.keyInter": P(0), "authors.keyUnion": P(0)}),
    ("AUTHOR_J_GE_80", 15, {"authors.keyInter": P(4), "authors.keyUnion": P(5)}),
    ("AUTHOR_J_GE_50", 5, {"authors.keyInter": P(1), "authors.keyUnion": P(2)}),
    ("AUTHOR_J_GE_20", -5, {"authors.keyInter": P(1), "authors.keyUnion": P(5)}),
    ("AUTHOR_J_LT_20", -20, {"authors.keyInter": P(1), "authors.keyUnion": P(6)}),
]
WORK_TEAM = [
    ("TEAM_SIZE_UNKNOWN", 0, {"authors.countLeft": P(5), "authors.countRight": P(0)}),
    ("TEAM_SIZE_EQUAL", 5, {"authors.countLeft": P(5), "authors.countRight": P(5)}),
    ("TEAM_SIZE_NEAR", 0, {"authors.countLeft": P(5), "authors.countRight": P(3)}),
    ("TEAM_SIZE_FAR", -10, {"authors.countLeft": P(2), "authors.countRight": P(5)}),
]


def work_cells():
    for parts in itertools.product(WORK_TITLE, WORK_YEAR, WORK_FIRST, WORK_KEYS, WORK_TEAM):
        ov = {}
        for _, _, o in parts:
            ov.update(o)
        yield tuple(p[0] for p in parts), tuple(p[1] for p in parts), ov


def section6_work_accepts(t, y, a, a_supports):
    """MS section 6 item 2, the WORK table, transcribed cell by cell."""
    table = {
        "TITLE_TOKENS_EQUAL": {"YEAR_DIST_0": lambda: a >= -12, "YEAR_ABSENT": lambda: a_supports,
                               "YEAR_DIST_1": lambda: a_supports, "YEAR_DIST_2": lambda: a_supports,
                               "YEAR_DIST_GE_3": lambda: a_supports and a >= 18},
        "TITLE_J_GE_90": {"YEAR_DIST_0": lambda: a >= -2, "YEAR_ABSENT": lambda: a_supports,
                          "YEAR_DIST_1": lambda: a_supports, "YEAR_DIST_2": lambda: a_supports and a >= 13,
                          "YEAR_DIST_GE_3": lambda: a_supports and a >= 28},
        "TITLE_J_GE_70": {"YEAR_DIST_0": lambda: a >= 13, "YEAR_ABSENT": lambda: a_supports and a >= 23,
                          "YEAR_DIST_1": lambda: a_supports and a >= 20, "YEAR_DIST_2": lambda: a_supports and a >= 28,
                          "YEAR_DIST_GE_3": lambda: False},
        "TITLE_TOKENS_EQUAL_SHORT": {"YEAR_DIST_0": lambda: a >= 18, "YEAR_ABSENT": lambda: a_supports and a >= 28,
                                     "YEAR_DIST_1": lambda: a_supports and a >= 25,
                                     "YEAR_DIST_2": lambda: False, "YEAR_DIST_GE_3": lambda: False},
    }
    if t in table:
        return table[t][y]()
    if t in ("TITLE_NO_TOKENS", "TITLE_J_GE_50"):
        return y == "YEAR_DIST_0" and a == 30
    return False


NAME_ROWS = [
    ("FAMILY_ABSENT", {"name.familyEqual": ML, "name.familyEditDistance": ML, "name.initialsCompatible": P(1),
                       "name.firstGivenEqual": P(1)}),
    ("FAMILY_EQUAL_GIVEN_DIFFERENT", {"name.familyEqual": P(1), "name.firstGivenEqual": P(0),
                                      "name.initialsCompatible": P(0)}),
    ("FAMILY_EQUAL_INITIALS_INCOMPATIBLE", {"name.familyEqual": P(1), "name.firstGivenEqual": NA,
                                            "name.initialsCompatible": P(0)}),
    ("NAME_FOLDED_EQUAL", {"name.familyEqual": P(1), "name.firstGivenEqual": P(1), "name.initialsCompatible": P(1),
                           "name.foldedEqual": P(1)}),
    ("FAMILY_AND_GIVEN_EQUAL", {"name.familyEqual": P(1), "name.firstGivenEqual": P(1),
                                "name.initialsCompatible": P(1)}),
    ("FAMILY_EQUAL_INITIALS_COMPATIBLE", {"name.familyEqual": P(1), "name.firstGivenEqual": NA,
                                          "name.initialsCompatible": P(1)}),
    ("FAMILY_EQUAL_ONLY", {"name.familyEqual": P(1), "name.firstGivenEqual": MR, "name.initialsCompatible": MR}),
    ("FAMILY_EDIT_1", {"name.familyEqual": P(0), "name.familyEditDistance": P(1), "name.initialsCompatible": MB}),
    ("FAMILY_DIFFERENT", {"name.familyEqual": P(0), "name.familyEditDistance": P(2), "name.initialsCompatible": P(1)}),
]
NAME_W = {"FAMILY_ABSENT": 0, "FAMILY_EQUAL_GIVEN_DIFFERENT": -25, "FAMILY_EQUAL_INITIALS_INCOMPATIBLE": -25,
          "NAME_FOLDED_EQUAL": 25, "FAMILY_AND_GIVEN_EQUAL": 25, "FAMILY_EQUAL_INITIALS_COMPATIBLE": 12,
          "FAMILY_EQUAL_ONLY": 5, "FAMILY_EDIT_1": 5, "FAMILY_DIFFERENT": -30}
CONTEXTS = [
    (("DIFFERENT_OR_UNKNOWN_WORK",), {"work.exactIdShared": P(0), "work.titleTokenInter": P(10),
                                      "work.titleTokenUnion": P(10), "work.yearDistance": P(0)}),
    (("SAME_WORK_DOI", "SAME_POSITION"), {"work.exactIdShared": P(1), "position.left": P(2), "position.right": P(2)}),
    (("SAME_WORK_DOI", "DIFFERENT_POSITION"), {"work.exactIdShared": P(1), "position.left": P(2),
                                               "position.right": P(0)}),
    (("SAME_WORK_TITLE", "SAME_POSITION"), {"work.exactIdShared": ML, "work.titleTokenInter": P(9),
                                            "work.titleTokenUnion": P(10), "work.yearDistance": P(1)}),
    (("SAME_WORK_TITLE", "DIFFERENT_POSITION"), {"work.exactIdShared": MR, "work.titleTokenInter": P(3),
                                                 "work.titleTokenUnion": P(3), "work.yearDistance": P(0),
                                                 "position.right": P(4)}),
]
COAUTHORS = [
    ("COAUTHOR_ABSENT", {"coauthor.keyInter": MR, "coauthor.keyUnion": MR}),
    ("COAUTHOR_GE_3", {"coauthor.keyInter": P(5), "coauthor.keyUnion": P(9)}),
    ("COAUTHOR_2", {"coauthor.keyInter": P(2), "coauthor.keyUnion": P(2)}),
    ("COAUTHOR_1", {"coauthor.keyInter": P(1), "coauthor.keyUnion": P(8)}),
    ("COAUTHOR_NONE_OF_MANY", {"coauthor.keyInter": P(0), "coauthor.keyUnion": P(4)}),
    ("COAUTHOR_NONE", {"coauthor.keyInter": P(0), "coauthor.keyUnion": P(3)}),
]


def mention_cells():
    for (n, nov), (ctx, cov) in itertools.product(NAME_ROWS, CONTEXTS):
        coauthor_rows = COAUTHORS if ctx[0] == "DIFFERENT_OR_UNKNOWN_WORK" else [
            # S != none: a strong coauthor overlap must be ignored (subsumed).
            ("COAUTHOR_SUBSUMED", {"coauthor.keyInter": P(4), "coauthor.keyUnion": P(4)})]
        for co, coov in coauthor_rows:
            ov = {}
            ov.update(nov)
            ov.update(cov)
            ov.update(coov)
            yield (n, ctx, co), ov


def section6_mention_accepts(n, ctx, co):
    strong = n in ("NAME_FOLDED_EQUAL", "FAMILY_AND_GIVEN_EQUAL")
    if ctx == ("DIFFERENT_OR_UNKNOWN_WORK",):
        return strong and co in ("COAUTHOR_2", "COAUTHOR_GE_3")
    if ctx == ("SAME_WORK_DOI", "SAME_POSITION"):
        return strong or n == "FAMILY_EQUAL_INITIALS_COMPATIBLE"
    if ctx == ("SAME_WORK_TITLE", "SAME_POSITION"):
        return strong
    return False


class Lattices(unittest.TestCase):
    def test_work_lattice_2400_cells_198_accepts_equal_to_section_6(self):
        cells = accepts = 0
        disagreements = []
        for names, weights, ov in work_cells():
            cells += 1
            d = decide(build("WORK", ov))
            self.assertIn(d["tier"], (3, 4), names)
            self.assertEqual(list(names), d["reasonCodes"][:5], names)
            self.assertEqual("DOI_ABSENT", d["reasonCodes"][5])
            self.assertEqual(sum(weights), d["W"], names)
            a = sum(weights[2:])
            a_sup = (names[2] == "FIRST_FAMILY_EQUAL" or names[3] == "AUTHOR_J_GE_80") and a >= 10
            self.assertEqual(a_sup, d["groups"][2][2], names)
            acc = d["outcome"] == "ACCEPTED"
            accepts += acc
            if acc:
                self.assertEqual(["P-ACCEPT"], d["rulesFired"])
            if acc != section6_work_accepts(names[0], names[1], a, a_sup):
                disagreements.append(names)
        self.assertEqual([], disagreements)
        self.assertEqual(2400, cells)
        self.assertEqual(198, accepts)

    def test_work_lattice_r1_rule_gives_exactly_5_more_cells(self):
        # MS 6 item 2: against R1 (group sum >= 10 alone) exactly 5 cells were removed, all with
        # FIRST_FAMILY_ABSENT, AUTHOR_J_GE_50, TEAM_SIZE_EQUAL, no equal year and TITLE +40 or +30.
        removed = []
        for names, weights, ov in work_cells():
            groups = list(zip(("TITLE", "YEAR", "AUTHORS"), (weights[0], weights[1], sum(weights[2:]))))
            r1_support = sum(1 for _, s in groups if s >= 10)
            w = sum(weights)
            r1_accept = w >= R.T_A and r1_support >= 2
            d = decide(build("WORK", ov))
            if r1_accept and d["outcome"] != "ACCEPTED":
                removed.append((names, w))
            self.assertFalse(d["outcome"] == "ACCEPTED" and not r1_accept, names)
        self.assertEqual(5, len(removed))
        self.assertEqual(sorted([53, 50, 45, 43, 40]), sorted(w for _, w in removed))
        for names, _ in removed:
            self.assertEqual(("FIRST_FAMILY_ABSENT", "AUTHOR_J_GE_50", "TEAM_SIZE_EQUAL"), names[2:])
            self.assertIn(names[0], ("TITLE_TOKENS_EQUAL", "TITLE_J_GE_90"))
            self.assertNotEqual("YEAR_DIST_0", names[1])

    def test_work_authors_sum_set(self):
        sums = sorted({sum(w[2:]) for _, w, _ in work_cells()})
        self.assertEqual([-40, -30, -25, -20, -15, -10, -5, 0, 5, 10, 15, 20, 25, 30], sums)

    def test_mention_lattice_90_cells_9_accepts_equal_to_section_6(self):
        cells = accepts = 0
        disagreements = []
        for (n, ctx, co), ov in mention_cells():
            cells += 1
            d = decide(build("MENTION", ov))
            self.assertIn(d["tier"], (3, 4))
            self.assertEqual([n] + list(ctx) + [co], d["reasonCodes"][:len(ctx) + 2])
            acc = d["outcome"] == "ACCEPTED"
            accepts += acc
            if acc != section6_mention_accepts(n, ctx, co):
                disagreements.append((n, ctx, co, d["W"], d["rulesFired"]))
            if ctx[-1] == "DIFFERENT_POSITION" and d["W"] >= R.T_A:
                self.assertEqual("P-SAME-WORK-POSITION-GUARD", d["rulesFired"][0])
        self.assertEqual([], disagreements)
        self.assertEqual(90, cells)
        self.assertEqual(9, accepts)

    def test_mention_w_range_and_section_6_accept_w_values(self):
        ws = [decide(build("MENTION", ov))["W"] for _, ov in mention_cells()]
        self.assertEqual((-35, 55), (min(ws), max(ws)))
        accepted = sorted({decide(build("MENTION", ov))["W"] for _, ov in mention_cells()
                           if decide(build("MENTION", ov))["outcome"] == "ACCEPTED"})
        self.assertEqual([42, 43, 50, 55], accepted)


# ----------------------------------------------------------------------------------------------
# Boundaries T_A, T_L, T_R


class Boundaries(unittest.TestCase):
    def test_tier3_boundaries_on_w(self):
        cases = [
            (38, 2, False, False, "P-ACCEPT"), (37, 2, False, False, "P-LLM-BAND"),
            (38, 1, False, False, "P-SINGLE-GROUP-GUARD"), (37, 1, False, False, "P-LLM-BAND"),
            (38, 3, True, False, "P-SIDE-CONFLICT-GUARD"), (38, 3, False, True, "P-SAME-WORK-POSITION-GUARD"),
            (38, 1, True, True, "P-SINGLE-GROUP-GUARD"), (38, 2, True, True, "P-SIDE-CONFLICT-GUARD"),
            (9, 3, False, False, "P-LLM-BAND"), (8, 3, False, False, "P-UNRESOLVED-BAND"),
            (-8, 0, False, False, "P-UNRESOLVED-BAND"), (-9, 0, False, False, "P-REJECT"),
            (-9, 3, True, True, "P-REJECT"), (0, 0, True, False, "P-UNRESOLVED-BAND"),
        ]
        for w, sup, side, swp, rule in cases:
            self.assertEqual(rule, R.tier3(w, sup, side, swp)[0], (w, sup, side, swp))
        for w in range(-100, 81):
            for sup in range(4):
                for side in (False, True):
                    for swp in (False, True):
                        R.tier3(w, sup, side, swp)  # decides every W

    def test_reachable_boundaries_through_features(self):
        # Every W reachable by a lattice cell, per kind: which of 37/38, 8/9, -8/-9 features can hit.
        work_ws = {sum(w) for _, w, _ in work_cells()}
        mention_ws = {decide(build("MENTION", ov))["W"] for _, ov in mention_cells()}
        self.assertEqual({38, 8}, work_ws & {37, 38, 8, 9, -8, -9})
        self.assertEqual({37}, mention_ws & {37, 38, 8, 9, -8, -9})

    def test_work_boundary_pairs_through_features(self):
        # W = 38 with two supporting groups: P-ACCEPT. W = 38 with one: guard. W = 8: unresolved.
        acc = decide(build("WORK", {"title.tokenInter": P(7), "title.tokenUnion": P(10), "year.distance": P(1),
                                    "authors.firstFamilyEqual": P(1), "authors.keyInter": P(1),
                                    "authors.keyUnion": P(2), "authors.countLeft": P(3),
                                    "authors.countRight": P(3)}))
        self.assertEqual((38, ["P-ACCEPT"], "0.933"), (acc["W"], acc["rulesFired"], acc["score"]))
        g = decide(build("WORK", {"title.tokensEqual": P(1), "title.tokenInter": P(3), "title.tokenUnion": P(3),
                                  "year.distance": P(1), "authors.keyInter": P(1), "authors.keyUnion": P(5),
                                  "authors.countLeft": P(3), "authors.countRight": P(4)}))
        self.assertEqual((38, "P-SINGLE-GROUP-GUARD"), (g["W"], g["rulesFired"][0]))
        u = decide(build("WORK", {"title.tokenInter": P(5), "title.tokenUnion": P(10), "year.distance": P(1),
                                  "authors.keyInter": P(1), "authors.keyUnion": P(2), "authors.countLeft": P(3),
                                  "authors.countRight": P(4)}))
        self.assertEqual((8, ["P-UNRESOLVED-BAND"], None), (u["W"], u["rulesFired"], u["score"]))
        self.assertEqual("EVIDENCE_NEAR_NEUTRAL", u["reasonCodes"][-2])

    def test_tier1_corroboration_boundaries_on_w(self):
        # W = -9 and W = 9 are not reachable through features of either kind, so the operators of
        # the tier-1 corroboration clauses are checked at W level.
        f = R.Feats([("exactId.doiShared", "PRESENT", 1), ("exactId.doiDisjoint", "PRESENT", 0)])
        g = [("TITLE", -20, [], False)]
        self.assertEqual("X-W-DOI-SHARED-UNCORROBORATED", R.tier1_work(f, g, -9, False)[0])
        self.assertEqual("X-W-DOI-SHARED", R.tier1_work(f, g, -8, False)[0])
        self.assertEqual("X-W-DOI-SHARED-UNCORROBORATED", R.tier1_work(f, [("TITLE", -40, [], False)], 80, False)[0])
        f = R.Feats([("exactId.doiShared", "PRESENT", 0), ("exactId.doiDisjoint", "PRESENT", 1)])
        self.assertEqual("X-W-DOI-DISJOINT-CONTRADICTED", R.tier1_work(f, g, 9, False)[0])
        self.assertEqual("X-W-DOI-DISJOINT", R.tier1_work(f, g, 8, False)[0])
        m = R.Feats([("exactId.orcidShared", "PRESENT", 1), ("exactId.orcidDisjoint", "PRESENT", 0)])
        self.assertEqual("X-M-ORCID-SHARED-NAME-INCOMPATIBLE", R.tier1_mention(m, [("NAME", 5, [], False)], -9, False)[0])
        self.assertEqual("X-M-ORCID-SHARED", R.tier1_mention(m, [("NAME", 5, [], False)], -8, False)[0])
        self.assertEqual("X-M-ORCID-SHARED-NAME-INCOMPATIBLE", R.tier1_mention(m, [("NAME", -25, [], False)], 30, False)[0])
        self.assertEqual("X-M-ORCID-SHARED", R.tier1_mention(m, [("NAME", -24, [], False)], 30, False)[0])
        m = R.Feats([("exactId.orcidShared", "PRESENT", 0), ("exactId.orcidDisjoint", "PRESENT", 1)])
        self.assertEqual("X-M-ORCID-DISJOINT-CONTRADICTED", R.tier1_mention(m, [("NAME", 5, [], False)], 9, False)[0])
        self.assertEqual("X-M-ORCID-DISJOINT", R.tier1_mention(m, [("NAME", 5, [], False)], 8, False)[0])

    def test_tier2_mention_refuses_incompatible_initials_and_given(self):
        same_slot = {"work.exactIdShared": P(1), "position.left": P(1), "position.right": P(1),
                     "teamSize.left": P(4), "teamSize.right": P(4), "name.familyEqual": P(1),
                     "name.foldedEqual": P(0)}
        d = decide(build("MENTION", dict(same_slot, **{"name.firstGivenEqual": P(1), "name.initialsCompatible": P(0)})))
        self.assertEqual((5, ["P-UNRESOLVED-BAND"]), (d["W"], d["rulesFired"]))
        self.assertEqual("FAMILY_EQUAL_INITIALS_INCOMPATIBLE", d["reasonCodes"][0])
        d = decide(build("MENTION", dict(same_slot, **{"name.firstGivenEqual": P(0), "name.initialsCompatible": P(1)})))
        self.assertEqual((5, ["P-UNRESOLVED-BAND"]), (d["W"], d["rulesFired"]))
        d = decide(build("MENTION", dict(same_slot, **{"name.firstGivenEqual": MB, "name.initialsCompatible": MB})))
        self.assertEqual("P-LLM-BAND", d["rulesFired"][0], "no name agreement at all: tier 2 needs one")
        d = decide(build("MENTION", dict(same_slot, **{"name.firstGivenEqual": NA, "name.initialsCompatible": P(1)})))
        self.assertEqual(["D-M-SAME-WORK-SLOT-NAME"], d["rulesFired"])
        for k, v in (("teamSize.right", P(5)), ("position.right", P(2)), ("work.exactIdShared", ML),
                     ("exactId.conflictsLeft", P(1)), ("name.familyEqual", P(0))):
            d = decide(build("MENTION", dict(same_slot, **{"name.firstGivenEqual": P(1),
                                                          "name.initialsCompatible": P(1), k: v})))
            self.assertNotEqual(2, d["tier"], k)

    def test_tier2_work_conditions(self):
        base = {"title.tokensEqual": P(1), "title.tokenInter": P(4), "title.tokenUnion": P(4), "year.distance": P(1),
                "authors.firstFamilyEqual": P(1), "authors.countLeft": P(2), "authors.countRight": P(2)}
        self.assertEqual(["D-W-TITLE-YEAR-AUTHORS"], decide(build("WORK", base))["rulesFired"])
        for k, v in (("title.tokenUnion", P(3)), ("year.distance", P(2)), ("year.distance", MB),
                     ("authors.firstFamilyEqual", MR), ("authors.countRight", P(3)), ("exactId.conflictsRight", P(1)),
                     ("title.tokensEqual", P(0))):
            self.assertNotEqual(2, decide(build("WORK", dict(base, **{k: v})))["tier"], (k, v))

    def test_mention_37_is_band(self):
        d = decide(build("MENTION", {"name.familyEqual": P(1), "name.initialsCompatible": P(1),
                                     "coauthor.keyInter": P(3), "coauthor.keyUnion": P(3)}))
        self.assertEqual((37, ["P-LLM-BAND", "L-ROUTED", "L-STUB-ABSTAIN"]), (d["W"], d["rulesFired"]))

    def test_j_ratio_boundaries_integer_exact(self):
        f = R.Feats([("i", "PRESENT", 9), ("u", "PRESENT", 10)])
        self.assertTrue(f.j_ge("i", "u", 9, 10))
        f = R.Feats([("i", "PRESENT", 8), ("u", "PRESENT", 9)])
        self.assertFalse(f.j_ge("i", "u", 9, 10))
        f = R.Feats([("i", "PRESENT", 0), ("u", "PRESENT", 0)])
        self.assertFalse(f.j_ge("i", "u", 0, 10))  # union 0: every J test is false
        f = R.Feats([("i", "PRESENT", 2 ** 62), ("u", "PRESENT", 2 ** 62 + 1)])
        self.assertTrue(f.j_ge("i", "u", 9, 10))


# ----------------------------------------------------------------------------------------------
# Left precedence (section 9)


class LeftPrecedence(unittest.TestCase):
    def test_order(self):
        good = build("WORK", {})
        bad = dict(good, features=good["features"][:-1])
        with self.assertRaises(R.Left) as c:
            decide(dict(bad, featureSetVersion="candidate-features-v2"), ("blocking-key-v1", "candidate-features-v1"))
        self.assertEqual("CANDIDATE_LABEL_MISMATCH", c.exception.code)
        with self.assertRaises(R.Left) as c:  # mismatch wins even when Dc's own pair is unsupported
            decide(dict(bad, blockingPolicyVersion="blocking-key-v2"), ("blocking-key-v9", "candidate-features-v1"))
        self.assertEqual("CANDIDATE_LABEL_MISMATCH", c.exception.code)
        with self.assertRaises(R.Left) as c:
            decide(dict(bad, featureSetVersion="candidate-features-v2"), ("blocking-key-v1", "candidate-features-v2"))
        self.assertEqual("UNSUPPORTED_FEATURE_SET", c.exception.code)
        with self.assertRaises(R.Left) as c:
            decide(bad)
        self.assertEqual("INVALID_FEATURE_LIST", c.exception.code)
        pos = build("MENTION", {"position.left": ML})
        with self.assertRaises(R.Left) as c:
            decide(pos)
        self.assertEqual("INVALID_FEATURE_LIST", c.exception.code)
        for name in ("authors.countLeft", "exactId.conflictsRight", "title.tokenUnion"):
            with self.assertRaises(R.Left):
                decide(build("WORK", {name: MB}))
        with self.assertRaises(R.Left):
            decide(build("WORK", {"title.tokensEqual": P(2)}))  # FLAG outside {0, 1}


# ----------------------------------------------------------------------------------------------
# Check 3, the exact-ID flag pair (work order 5A-TE-SCORE-2, record 692; MS section 9 item 3;
# candidate-features-v1 section 3 entries 6-7 and section 4 entries 9-10; record 685 finding 1).
# Supersedes record 676 D3: both flags PRESENT 0 is a refusal, not DOI_ABSENT.

FLAG_STATES = [("P0", P(0)), ("P1", P(1)), ("ML", ML), ("MR", MR), ("MB", MB)]
ADMITTED_PAIRS = {("P1", "P0"), ("P0", "P1"), ("ML", "ML"), ("MR", "MR"), ("MB", "MB")}  # (Shared, Disjoint)


def pair_grid():
    """All 25 ordered (Shared, Disjoint) settings of one kind's exact-ID pair."""
    for (sn, sv), (dn, dv) in itertools.product(FLAG_STATES, FLAG_STATES):
        yield (sn, dn), sv, dv


def pair_override(kind, sv, dv):
    shared, disjoint = R.EXACT_ID_PAIR[kind]
    return {shared: sv, disjoint: dv}


def refusal_code(cand, dc_labels=None, adjudicator="stub"):
    try:
        decide(cand, dc_labels, adjudicator)
    except R.Left as e:
        return e.code
    return None


class FlagPairRefusal(unittest.TestCase):
    def test_pair_names_are_the_catalog_flag_entries_of_each_kind(self):
        names = {k: [n for n, ck, _ in R.CATALOG[k] if n.startswith("exactId.") and ck == "FLAG"] for k in R.CATALOG}
        self.assertEqual(["exactId.doiDisjoint", "exactId.doiShared"], names["WORK"])
        self.assertEqual(["exactId.orcidDisjoint", "exactId.orcidShared"], names["MENTION"])
        self.assertEqual(set(names["WORK"]), set(R.EXACT_ID_PAIR["WORK"]))
        self.assertEqual(set(names["MENTION"]), set(R.EXACT_ID_PAIR["MENTION"]))

    def test_grid_admits_exactly_the_five_catalog_pairs_in_both_kinds(self):
        for kind in ("WORK", "MENTION"):
            admitted, refused = set(), set()
            for key, sv, dv in pair_grid():
                code = refusal_code(build(kind, pair_override(kind, sv, dv)))
                self.assertIn(code, (None, "INVALID_FEATURE_LIST"), (kind, key))
                (admitted if code is None else refused).add(key)
            self.assertEqual(ADMITTED_PAIRS, admitted, kind)
            self.assertEqual(20, len(refused), kind)

    def test_every_refused_pair_refuses_on_every_lattice_cell_with_and_without_side_conflict(self):
        counts = {"WORK": 0, "MENTION": 0}
        bases = {"WORK": [ov for _, _, ov in work_cells()], "MENTION": [ov for _, ov in mention_cells()]}
        for kind, cells in bases.items():
            for key, sv, dv in pair_grid():
                if key in ADMITTED_PAIRS:
                    continue
                for ov in cells:
                    for side in ({}, {"exactId.conflictsLeft": P(1)}):
                        cand = build(kind, dict(ov, **side, **pair_override(kind, sv, dv)))
                        self.assertEqual("INVALID_FEATURE_LIST", refusal_code(cand), (kind, key, ov, side))
                        counts[kind] += 1
        self.assertEqual({"WORK": 20 * 2400 * 2, "MENTION": 20 * 90 * 2}, counts)

    def test_zero_zero_and_one_one_are_refused_in_both_kinds(self):
        # D3 superseded: P0/P0 was DOI_ABSENT (or ORCID_ABSENT); P1/P1 was a shared-ID tier-1 decision.
        for name in ("E1", "E2", "E3", "E4", "E5", "E11", "E13", "E14", "E15"):
            kind, ov = EX[name]
            for sv, dv in ((P(0), P(0)), (P(1), P(1))):
                self.assertEqual("INVALID_FEATURE_LIST", refusal_code(build(kind, dict(ov, **pair_override(kind, sv, dv)))),
                                 (name, sv, dv))
        for name in ("E6", "E7", "E8", "E9", "E10", "E12", "E16"):
            kind, ov = EX[name]
            for sv, dv in ((P(0), P(0)), (P(1), P(1))):
                self.assertEqual("INVALID_FEATURE_LIST", refusal_code(build(kind, dict(ov, **pair_override(kind, sv, dv)))),
                                 (name, sv, dv))

    def test_mixed_status_pairs_that_would_be_accepted_are_refused(self):
        # Record 685 finding 1: PRESENT 0 with MISSING_* passed tier 1 as DOI_ABSENT/ORCID_ABSENT and
        # could be ACCEPTED in tier 2 or 3. Each base below is ACCEPTED under its catalog pair.
        bases = [("E4", "D-W-TITLE-YEAR-AUTHORS"), ("E14", "P-ACCEPT"), ("E6", "D-M-SAME-WORK-SLOT-NAME"),
                 ("E7", "P-ACCEPT")]
        n = 0
        for name, rule in bases:
            kind, ov = EX[name]
            ok = decide(build(kind, ov))
            self.assertEqual(("ACCEPTED", [rule]), (ok["outcome"], ok["rulesFired"]), name)
            for miss in (ML, MR, MB):
                for v in (P(0), P(1)):
                    for sv, dv in ((v, miss), (miss, v)):
                        cand = build(kind, dict(ov, **pair_override(kind, sv, dv)))
                        self.assertEqual("INVALID_FEATURE_LIST", refusal_code(cand), (name, sv, dv))
                        n += 1
        self.assertEqual(4 * 3 * 2 * 2, n)

    def test_unequal_missing_statuses_are_refused_in_both_kinds(self):
        n = 0
        for kind in ("WORK", "MENTION"):
            for a, b in itertools.permutations((ML, MR, MB), 2):
                self.assertEqual("INVALID_FEATURE_LIST", refusal_code(build(kind, pair_override(kind, a, b))),
                                 (kind, a, b))
                n += 1
        self.assertEqual(12, n)

    def test_equal_missing_statuses_and_complements_are_admitted_with_their_tier1_codes(self):
        expect = {
            "WORK": {("P1", "P0"): "DOI_SHARED", ("P0", "P1"): "DOI_DISJOINT", ("ML", "ML"): "DOI_ABSENT",
                     ("MR", "MR"): "DOI_ABSENT", ("MB", "MB"): "DOI_ABSENT"},
            "MENTION": {("P1", "P0"): "ORCID_SHARED", ("P0", "P1"): "ORCID_DISJOINT", ("ML", "ML"): "ORCID_ABSENT",
                        ("MR", "MR"): "ORCID_ABSENT", ("MB", "MB"): "ORCID_ABSENT"},
        }
        part2 = {"WORK": 5, "MENTION": None}
        for kind in ("WORK", "MENTION"):
            for key, sv, dv in pair_grid():
                if key not in ADMITTED_PAIRS:
                    continue
                d = decide(build(kind, pair_override(kind, sv, dv)))
                code = expect[kind][key]
                self.assertEqual(1, d["reasonCodes"].count(code), (kind, key))
                if part2[kind] is not None:
                    self.assertEqual(code, d["reasonCodes"][part2[kind]], (kind, key))

    def test_refusal_follows_the_two_label_checks(self):
        for kind in ("WORK", "MENTION"):
            for key, sv, dv in pair_grid():
                if key in ADMITTED_PAIRS:
                    continue
                cand = build(kind, pair_override(kind, sv, dv))
                self.assertEqual("CANDIDATE_LABEL_MISMATCH",
                                 refusal_code(cand, ("blocking-key-v1", "candidate-features-v2")), (kind, key))
                self.assertEqual("CANDIDATE_LABEL_MISMATCH",
                                 refusal_code(cand, ("blocking-key-v2", "candidate-features-v1")), (kind, key))
                v2 = dict(cand, featureSetVersion="candidate-features-v2")
                self.assertEqual("UNSUPPORTED_FEATURE_SET",
                                 refusal_code(v2, ("blocking-key-v1", "candidate-features-v2")), (kind, key))
                self.assertEqual("INVALID_FEATURE_LIST", refusal_code(cand), (kind, key))
                # With an entry-level fault as well, still exactly the one check-3 code.
                bad = dict(cand, features=cand["features"][:-1])
                self.assertEqual("INVALID_FEATURE_LIST", refusal_code(bad), (kind, key))

    def test_refusal_is_before_any_tier_and_any_adjudicator(self):
        # E5 (WORK) and E8 (MENTION) are band pairs; a refused pair never reaches the band, whatever
        # the adjudicator would say.
        for name in ("E5", "E8"):
            kind, ov = EX[name]
            self.assertEqual(4, decide(build(kind, ov))["tier"])
            for adj in ("stub", "ABSTAIN", "REJECT", "ACCEPT", "INVALID", "none"):
                for sv, dv in ((P(0), P(0)), (P(1), P(1)), (P(0), MB), (ML, MR)):
                    cand = build(kind, dict(ov, **pair_override(kind, sv, dv)))
                    self.assertEqual("INVALID_FEATURE_LIST", refusal_code(cand, adjudicator=adj), (name, adj, sv, dv))

    def test_pair_check_is_kind_specific_and_reads_only_the_two_flags(self):
        # MENTION work.exactIdShared is a single flag, not a pair: any allowed status is admitted.
        for st in (P(0), P(1), ML, MR, MB):
            self.assertIsNone(refusal_code(build("MENTION", {"work.exactIdShared": st})), st)
        # A list missing one flag of the pair, or with a duplicated flag, is not a consistent pair.
        good = build("WORK", {})["features"]
        self.assertTrue(R.flag_pair_consistent("WORK", good))
        no_shared = [f for f in good if f[0] != "exactId.doiShared"]
        self.assertFalse(R.flag_pair_consistent("WORK", no_shared))
        dup = good + [("exactId.doiShared", "MISSING_BOTH", None)]
        self.assertFalse(R.flag_pair_consistent("WORK", dup))
        self.assertTrue(R.validate_entries("WORK", build("WORK", pair_override("WORK", P(0), P(0)))["features"]))
        self.assertFalse(R.validate_features("WORK", build("WORK", pair_override("WORK", P(0), P(0)))["features"]))

    def test_every_generated_case_and_example_uses_a_catalog_pair(self):
        for name, (kind, ov) in EX.items():
            self.assertTrue(R.flag_pair_consistent(kind, build(kind, ov)["features"]), name)
        for _, _, ov in work_cells():
            self.assertTrue(R.flag_pair_consistent("WORK", build("WORK", ov)["features"]))
        for _, ov in mention_cells():
            self.assertTrue(R.flag_pair_consistent("MENTION", build("MENTION", ov)["features"]))


class IndependentFixtureIsFresh(unittest.TestCase):
    """The staged Scala spec reads fixtures/match-scoring-v1-decisions.independent.json; it must be
    exactly what the reference writes now (regenerate with tools/write_expected_decisions.py)."""

    def test_expected_decisions_fixture_equals_the_reference_output(self):
        import importlib.util

        path = os.path.join(HERE, "tools", "write_expected_decisions.py")
        spec = importlib.util.spec_from_file_location("write_expected_decisions_under_test", path)
        mod = importlib.util.module_from_spec(spec)
        spec.loader.exec_module(mod)
        want = mod.data()
        with open(mod.TARGET, "rb") as fh:
            self.assertEqual(want, fh.read(), "regenerate with tests/matching/tools/write_expected_decisions.py")
        doc = json.loads(want)
        self.assertEqual((19500, 810, 16), (len(doc["work"]["cases"]), len(doc["mention"]["cases"]),
                                            len(doc["examples"])))
        for key, bases in (("work", 2160), ("mention", 86)):
            r = doc["refusals"][key]
            self.assertEqual(bases, r["baseCount"], key)
            self.assertEqual(20, len(r["pairs"]), key)
            self.assertEqual({"INVALID_FEATURE_LIST"}, {p["code"] for p in r["pairs"]}, key)
            self.assertEqual({"CANDIDATE_LABEL_MISMATCH"}, {p["labelMismatchCode"] for p in r["pairs"]}, key)
            self.assertEqual(bases, sum(1 for c in doc[key]["cases"] if c["o"] == "ACCEPTED"), key)
        for key, kind in (("work", "WORK"), ("mention", "MENTION")):
            for v in doc[key]["variants"]:
                shared, disjoint = R.EXACT_ID_PAIR[kind]
                st = v["set"]
                self.assertEqual(shared in st, disjoint in st, v["name"])  # both flags or neither


# ----------------------------------------------------------------------------------------------
# R-G1: identifier conflicts never merge silently, in any tier; the LLM cannot accept.

ADJ = ("stub", "ABSTAIN", "REJECT", "ACCEPT", "INVALID", "none")


class IdentifierConflictsNeverSilent(unittest.TestCase):
    def test_work_side_conflict_or_disjoint_doi_never_accepted(self):
        n = 0
        # Catalog-consistent pairs only (record 692): (P(0), P(0)) is now an INVALID_FEATURE_LIST
        # refusal, tested in FlagPairRefusal.
        doi_states = [(MB, MB), (P(1), P(0)), (P(0), P(1)), (ML, ML), (MR, MR)]
        conflicts = [(0, 0), (1, 0), (0, 3)]
        for (names, weights, ov), (sh, dj), (cl, cr) in itertools.product(work_cells(), doi_states, conflicts):
            side = cl > 0 or cr > 0
            if not side and dj != P(1):
                continue
            ov2 = dict(ov, **{"exactId.doiShared": sh, "exactId.doiDisjoint": dj,
                              "exactId.conflictsLeft": P(cl), "exactId.conflictsRight": P(cr)})
            for adj in ADJ:
                d = decide(build("WORK", ov2), adjudicator=adj)
                n += 1
                self.assertNotEqual("ACCEPTED", d["outcome"], (names, sh, dj, cl, cr, adj))
                self.assertEqual(int(side), d["reasonCodes"].count("SIDE_ID_CONFLICT"))
                if dj == P(1) and sh != P(1):
                    self.assertEqual("EXACT_ID", d["matchPath"])
                    self.assertIn(d["rulesFired"][0], ("X-W-DOI-DISJOINT", "X-W-DOI-DISJOINT-CONTRADICTED"))
                    self.assertIn("DOI_DISJOINT", d["reasonCodes"])
                if side:
                    self._side_code_at_end_of_part2(d, ("DOI_SHARED", "DOI_DISJOINT", "DOI_ABSENT",
                                                        "ID_SAME_EVIDENCE_DIFFERENT", "ID_DIFFERENT_EVIDENCE_SAME"))
        self.assertGreater(n, 50000)

    def _side_code_at_end_of_part2(self, d, part2_codes):
        codes = d["reasonCodes"]
        i = codes.index("SIDE_ID_CONFLICT")
        self.assertIn(codes[i - 1], part2_codes, codes)
        after = codes[i + 1:-1]
        for c in after:
            self.assertNotIn(c, R.GROUP_CODES | set(part2_codes), codes)

    def test_mention_side_conflict_or_disjoint_orcid_never_accepted(self):
        orcid = [(MB, MB), (P(1), P(0)), (P(0), P(1)), (ML, ML)]
        conflicts = [(0, 0), (2, 0), (0, 1)]
        team = [(4, 5), (4, 4)]
        n = 0
        for ((key, ov), (sh, dj), (cl, cr), (tl, tr)) in itertools.product(mention_cells(), orcid, conflicts, team):
            side = cl > 0 or cr > 0
            if not side and dj != P(1):
                continue
            ov2 = dict(ov, **{"exactId.orcidShared": sh, "exactId.orcidDisjoint": dj,
                              "exactId.conflictsLeft": P(cl), "exactId.conflictsRight": P(cr),
                              "teamSize.left": P(tl), "teamSize.right": P(tr)})
            for adj in ADJ:
                d = decide(build("MENTION", ov2), adjudicator=adj)
                n += 1
                self.assertNotEqual("ACCEPTED", d["outcome"], (key, sh, dj, cl, cr, adj))
                self.assertEqual(int(side), d["reasonCodes"].count("SIDE_ID_CONFLICT"))
                self.assertNotEqual(2, d["tier"])
                if side:
                    self._side_code_at_end_of_part2(d, ("ORCID_SHARED", "ORCID_DISJOINT", "ORCID_ABSENT",
                                                        "ID_SAME_EVIDENCE_DIFFERENT", "ID_DIFFERENT_EVIDENCE_SAME"))
        self.assertGreater(n, 3000)

    def test_no_llm_output_makes_a_pair_accepted(self):
        for (names, weights, ov) in work_cells():
            for adj in ADJ:
                d = decide(build("WORK", ov), adjudicator=adj)
                if d["matchPath"] == "LLM_ADJUDICATED":
                    self.assertNotEqual("ACCEPTED", d["outcome"])
                    if d["outcome"] == "UNRESOLVED":
                        self.assertIsNone(d["score"])
                    if adj == "REJECT":
                        self.assertEqual("REJECTED", d["outcome"])
                if d["matchPath"] == "LLM_ADJUDICATED" and adj == "stub":
                    self.assertEqual(R.ADJ_ROWS["stub"][2], d["reasonCodes"][-4:-1])
                    self.assertEqual(["L-ROUTED", "L-STUB-ABSTAIN"], d["rulesFired"][1:])
                if adj == "none" and d["rulesFired"][0] in R.BAND_RULES:
                    self.assertEqual("PROBABILISTIC", d["matchPath"])
                    self.assertEqual(["LLM_NOT_ADJUDICATED"], d["reasonCodes"][-2:-1])
                    self.assertFalse(d["adjudicatorInvoked"])

    def test_closed_vocabularies_and_one_tier_rule(self):
        for _, _, ov in work_cells():
            d = decide(build("WORK", ov))
            self.assertTrue(set(d["rulesFired"]) <= R.RULE_IDS)
            self.assertTrue(set(d["reasonCodes"][:-1]) <= R.REASON_CODES)
            self.assertEqual(1, sum(1 for r in d["rulesFired"] if not r.startswith("L-")))
        for _, ov in mention_cells():
            d = decide(build("MENTION", ov))
            self.assertTrue(set(d["rulesFired"]) <= R.RULE_IDS)
            self.assertTrue(set(d["reasonCodes"][:-1]) <= R.REASON_CODES)

    def test_queue_reasons(self):
        self.assertEqual("IDENTIFIER_CONFLICT", R.queue_reason(decide(build(*EX["E10"]))))
        self.assertEqual("EVIDENCE_INSUFFICIENT", R.queue_reason(decide(build(*EX["E13"]))))
        unc = decide(build("MENTION", {"exactId.orcidShared": P(1), "exactId.orcidDisjoint": P(0),
                                       "name.familyEqual": MB, "name.familyEditDistance": MB}))
        self.assertEqual(["X-M-ORCID-SHARED-NAME-UNCOMPARABLE"], unc["rulesFired"])
        self.assertEqual("IDENTIFIER_NAME_NOT_COMPARABLE", R.queue_reason(unc))
        self.assertIsNone(R.queue_reason(decide(build(*EX["E1"]))))


# ----------------------------------------------------------------------------------------------
# Comparison with domain-engineer's vectors file


class DomainVectors(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.v = load_vectors()
        i = cls.v["inputs"]
        cls.w = i["work"]
        cls.feats = {"work": feats_from_vectors(i["workFeatures"]), "mention": feats_from_vectors(i["mentionFeatures"])}

    def test_vector_file_shape_is_what_this_test_covers(self):
        self.assertEqual({"note", "inputs", "digests", "keys", "scores", "goldenLines"}, set(self.v))
        self.assertEqual(4, len(self.v["digests"]))
        self.assertEqual(2, len(self.v["keys"]))
        self.assertEqual(181, len(self.v["scores"]))
        self.assertEqual({"stubRecord", "stubOutput", "queueItem"}, set(self.v["goldenLines"]))

    def test_every_input_digest(self):
        for d in self.v["digests"]:
            with self.subTest(vector=d["name"]):
                pre = R.input_digest_preimage(self.w["blocking"], self.w["featureSet"], d["candidateId"], d["kind"],
                                              d["leftId"], d["rightId"], self.feats[d["features"]], d["groups"],
                                              d["conflicts"], d["ref"], d["verdict"])
                self.assertEqual(d["preimagePrefixHex"], pre[:120].hex())
                self.assertEqual(d["inputDigest"], hashlib.sha256(pre).hexdigest())
                self.assertTrue(pre.startswith(b"32:scholarchain.match-scoring-input,2:v1,16:match-scoring-v1,"
                                               b"19:match-thresholds-v1,"))
                token = d["kind"].encode()
                self.assertIn(b"," + str(len(token)).encode() + b":" + token + b",", pre)

    def _key_ids(self, name):
        # The keys vectors carry no IDs; the pair is the digests vector with the same feature set.
        d = next(x for x in self.v["digests"] if x["features"] == name)
        return d["candidateId"], d["kind"], d["leftId"], d["rightId"]

    def test_every_key_vector(self):
        for k in self.v["keys"]:
            with self.subTest(vector=k["name"]):
                cid, kind, l, r = self._key_ids(k["features"])
                pre = R.la_input_preimage(cid, kind, l, r, self.w["blocking"], self.w["featureSet"],
                                          self.feats[k["features"]], self.w["dblpSnapshot"],
                                          self.w["openalexSnapshot"], self.w["dblpSha"], self.w["sourceSha"])
                self.assertEqual(k["preimagePrefixHex"], pre[:80].hex())
                ih = hashlib.sha256(pre).hexdigest()
                self.assertEqual(k["inputHash"], ih)
                sk = R.la_cache_key(ih, R.STUB_PROMPT, None, R.STUB_MODEL)
                self.assertEqual(k["stubCacheKey"], sk)
                self.assertEqual(k["stubRef"], R.adjudication_ref(sk))
                # Live inputs are not in the vectors file; they are the literals of
                # MatchingContractsSpec ("synthetic-prompt-v0", "ef" * 32, "synthetic-model-v0").
                lk = R.la_cache_key(ih, "synthetic-prompt-v0", "ef" * 32, "synthetic-model-v0")
                self.assertEqual(k["liveCacheKey"], lk)
                self.assertEqual(k["liveRef"], R.adjudication_ref(lk))

    def test_all_181_score_texts(self):
        got = {s["w"]: s["text"] for s in self.v["scores"]}
        self.assertEqual(list(range(-100, 81)), sorted(got))
        diffs = [(w, got[w], R.score_text(w)) for w in range(-100, 81) if got[w] != R.score_text(w)]
        self.assertEqual([], diffs)

    def test_score_never_near_a_rounding_tie_and_binary64_agrees(self):
        for w in range(-100, 81):
            k, dist = R.score_exact_units(w)
            self.assertGreater(dist, 1e-6, w)
            self.assertEqual(k / 10000.0, R.score_float(w), w)
            self.assertTrue(0.0 < k / 10000.0 < 1.0)

    def test_golden_stub_output_line(self):
        d = self.v["digests"][0]
        self.assertEqual(self.v["goldenLines"]["stubOutput"],
                         R.stub_output_line(d["candidateId"], d["leftId"], d["rightId"]))

    def test_golden_stub_record_line(self):
        i = self.v["inputs"]
        k = next(x for x in self.v["keys"] if x["name"] == "work")
        cid = self._key_ids("work")[0]
        line = R.stub_record_line(k["inputHash"], cid, [i["dblpRef"], i["oaRef"]], i["decisionRunId"])
        self.assertEqual(self.v["goldenLines"]["stubRecord"], line)
        rec = json.loads(line)
        self.assertEqual("SYNTHETIC_OFFLINE", rec["evidenceClass"])
        self.assertEqual(("ABSTAIN", ["INSUFFICIENT_EVIDENCE"]), (rec["verdict"], rec["reasons"]))

    def test_golden_queue_item_line(self):
        g = json.loads(self.v["goldenLines"]["queueItem"])
        i = self.v["inputs"]
        feats = [(f["name"], f["status"], f["value"]) for f in g["features"]]
        self.assertTrue(R.validate_features("MENTION", feats))
        line = R.queue_item_line(g["decisionId"], "UNRESOLVED", "EVIDENCE_INSUFFICIENT", g["candidateId"],
                                 "MENTION_MENTION", g["leftId"], g["rightId"], i["dblpRef"], i["oaRef"], feats,
                                 [], [], i["decisionRunId"], i["queueRunId"])
        self.assertEqual(self.v["goldenLines"]["queueItem"], line)
        for banned in ("score", "matchPath", "rulesFired", "reasonCodes", "adjudicationRef", "outcome", "POINTS"):
            self.assertNotIn('"%s"' % banned, line)
        self.assertNotEqual(g["decisionRunId"], g["provenance"]["runId"])


# ----------------------------------------------------------------------------------------------
# Item 3: cache identity sensitivity


BASE = dict(cid="mc1:" + "0" * 29 + "a01", kind="WORK_WORK", left="dblp:conf/x/Y", right="openalex:W1",
            blocking="blocking-key-v1", fs="candidate-features-v1",
            feats=[("a.b", "PRESENT", 3), ("c.d", "MISSING_LEFT", None), ("e.f", "NOT_APPLICABLE", None)],
            ds="dblp-snap", os="oa-snap", dsha="sha256:" + "ab" * 32, ssha="sha256:" + "cd" * 32)


def ih(**kw):
    a = dict(BASE, **kw)
    return R.la_input_hash(a["cid"], a["kind"], a["left"], a["right"], a["blocking"], a["fs"], a["feats"],
                           a["ds"], a["os"], a["dsha"], a["ssha"])


class CacheIdentity(unittest.TestCase):
    def test_preimage_prefixes(self):
        pre = R.la_input_preimage("c", "MENTION_MENTION", "l", "r", "b", "f", [], "s1", "s2", "h1", "h2")
        self.assertTrue(pre.startswith(b"35:scholarchain.llm-adjudication-input,2:v1,1:c,15:MENTION_MENTION,"))
        self.assertTrue(R.preimage("scholarchain.llm-adjudication-cache", "v1", []).startswith(
            b"35:scholarchain.llm-adjudication-cache,2:v1,"))

    def test_every_input_hash_field_changes_the_key(self):
        base = ih()
        variants = {
            "candidateId": dict(cid="mc1:" + "0" * 29 + "a02"),
            "subjectKind": dict(kind="MENTION_MENTION"),
            "leftId": dict(left="dblp:conf/x/Z"),
            "rightId": dict(right="openalex:W2"),
            "blocking": dict(blocking="blocking-key-v2"),
            "featureSet": dict(fs="candidate-features-v2"),
            "featureName": dict(feats=[("a.x", "PRESENT", 3)] + BASE["feats"][1:]),
            "featureStatus": dict(feats=[BASE["feats"][0], ("c.d", "MISSING_RIGHT", None), BASE["feats"][2]]),
            "featureValue": dict(feats=[("a.b", "PRESENT", 4)] + BASE["feats"][1:]),
            "featureCount": dict(feats=BASE["feats"][:2]),
            "featureOrder": dict(feats=list(reversed(BASE["feats"]))),
            "dblpSnapshot": dict(ds="dblp-snap-2"),
            "openalexSnapshot": dict(os="oa-snap-2"),
            "dblpCompletion": dict(dsha="sha256:" + "ab" * 31 + "ac"),
            "sourceCompletion": dict(ssha="sha256:" + "cd" * 31 + "ce"),
            "snapshotsSwapped": dict(ds="oa-snap", os="dblp-snap"),
            "boundaryShift": dict(left="dblp:conf/x/Yo", right="penalex:W1"),
        }
        seen = {base}
        for name, kw in variants.items():
            h = ih(**kw)
            self.assertNotEqual(base, h, name)
            self.assertNotIn(h, seen, name)
            seen.add(h)

    def test_cache_key_fields_and_ref(self):
        h = ih()
        stub = R.la_cache_key(h, R.STUB_PROMPT, None, R.STUB_MODEL)
        keys = {
            "stub": stub,
            "inputHash": R.la_cache_key(ih(cid="other"), R.STUB_PROMPT, None, R.STUB_MODEL),
            "promptVersion": R.la_cache_key(h, "p2", None, R.STUB_MODEL),
            "promptSha": R.la_cache_key(h, R.STUB_PROMPT, "0" * 64, R.STUB_MODEL),
            "promptShaEdit": R.la_cache_key(h, R.STUB_PROMPT, "0" * 63 + "1", R.STUB_MODEL),
            "modelVersion": R.la_cache_key(h, R.STUB_PROMPT, None, "m2"),
            "policyVersion": R.la_cache_key(h, R.STUB_PROMPT, None, R.STUB_MODEL, "llm-adjudication-v2"),
            "promptShaPrefixed": R.la_cache_key(h, R.STUB_PROMPT, "sha256:" + "0" * 64, R.STUB_MODEL),
            "promptShaUpper": R.la_cache_key(h, R.STUB_PROMPT, "A" * 64, R.STUB_MODEL),
        }
        self.assertEqual(len(keys), len(set(keys.values())))
        self.assertNotEqual(R.la_cache_key(h, R.STUB_PROMPT, "a" * 64, R.STUB_MODEL),
                            R.la_cache_key(h, R.STUB_PROMPT, "A" * 64, R.STUB_MODEL))
        ref = R.adjudication_ref(stub)
        self.assertRegex(ref, r"^adj1:[0-9a-f]{32}$")
        self.assertEqual(stub[:32], ref[5:])

    def test_run_id_never_enters_keys_only_record_provenance(self):
        h = ih()
        src = [{"sourceType": "DBLP", "snapshot": "s", "recordId": "r"},
               {"sourceType": "OPENALEX", "snapshot": "t", "recordId": "W1"}]
        a = json.loads(R.stub_record_line(h, BASE["cid"], src, "run-" + "1" * 32))
        b = json.loads(R.stub_record_line(h, BASE["cid"], src, "run-" + "2" * 32))
        self.assertEqual(a["cacheKey"], b["cacheKey"])
        self.assertEqual(a["adjudicationRef"], b["adjudicationRef"])
        self.assertEqual(a["inputHash"], b["inputHash"])
        self.assertNotEqual(a["provenance"]["runId"], b["provenance"]["runId"])
        del a["provenance"]["runId"], b["provenance"]["runId"]
        self.assertEqual(a, b)

    def test_input_digest_field_sensitivity(self):
        args = ["blocking-key-v1", "candidate-features-v1", "mc1:x", "WORK_WORK", "l", "r",
                [("a", "PRESENT", 1)], ["g1"], ["c1"], "adj1:" + "0" * 32, "ABSTAIN"]
        base = R.input_digest(*args)
        seen = {base}
        for idx, alt in [(0, "blocking-key-v2"), (1, "candidate-features-v2"), (2, "mc1:y"),
                         (3, "MENTION_MENTION"), (3, "WORK"), (4, "l2"), (5, "r2"),
                         (6, [("a", "PRESENT", 2)]), (6, [("a", "MISSING_BOTH", None)]), (7, []),
                         (7, ["g2"]), (8, []), (8, ["c2"]), (9, None), (9, "adj1:" + "1" * 32),
                         (10, "INVALID"), (10, None), (7, ["c1"])]:
            a = list(args)
            a[idx] = alt
            if idx == 7 and alt == ["c1"]:
                a[8] = ["g1"]  # groups and conflicts swapped
            h = R.input_digest(*a)
            self.assertNotIn(h, seen, (idx, alt))
            seen.add(h)


if __name__ == "__main__":
    unittest.main()
