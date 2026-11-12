#!/usr/bin/env python3
"""Independent reference of match-scoring-v1 (MS) and the llm-adjudication-v1 (LA) keys.

Owner: test-engineer (work order 5A-TE-SCORE, record 668; check-3 flag-pair refusal added by work
order 5A-TE-SCORE-2, record 692). Python 3 standard library only.

Written from the policy text alone:
  modules/entity-resolution/policy/match-scoring-v1.md     DRAFT sha256 2fd7c478...b585
  modules/entity-resolution/policy/llm-adjudication-v1.md  DRAFT sha256 8cb4affa...0c50
  modules/entity-resolution/policy/candidate-features-v1.md (catalog, allowed statuses)
  modules/core/src/main/scala/scholarchain/domain/IdHash.scala (the framing it documents only)

It does NOT import, read or copy domain-engineer's generator
(modules/core/tools/gen_match_scoring_vectors.py) or the Scala scorer. Section numbers in the
comments are MS sections unless they say LA.

SYNTHETIC/OFFLINE: the only adjudicator modelled as authorized is the offline stub (LA section 5).
The live verdict rows of MS section 5.4 are modelled so that the mapping can be checked; nothing
here calls a model.
"""

import hashlib
import json
import math
from decimal import Decimal, getcontext
from fractions import Fraction

getcontext().prec = 60

POLICY = "match-scoring-v1"
THRESHOLD_SET = "match-thresholds-v1"
SUPPORTED_BLOCKING = "blocking-key-v1"
SUPPORTED_FEATURES = "candidate-features-v1"
T_A, T_L, T_R, G_S = 38, 9, -9, 10

LA_POLICY = "llm-adjudication-v1"
STUB_MODEL = "llm-offline-stub-v1"
STUB_PROMPT = "llm-offline-stub-noprompt-v1"

KIND_TOKEN = {"WORK": "WORK_WORK", "MENTION": "MENTION_MENTION"}
STATUSES = ("PRESENT", "MISSING_LEFT", "MISSING_RIGHT", "MISSING_BOTH", "NOT_APPLICABLE")
MISS = ("MISSING_LEFT", "MISSING_RIGHT", "MISSING_BOTH")

# candidate-features-v1 sections 3 and 4: (name, kind, allowed statuses), in catalog order.
_P = ("PRESENT",)
_M = MISS + ("PRESENT",)
_NA = ("NOT_APPLICABLE",)
_NAM = ("NOT_APPLICABLE",) + MISS + ("PRESENT",)
MENTION_CATALOG = (
    ("affiliation.institutionInter", "COUNT", _NA),
    ("coauthor.keyInter", "COUNT", _M),
    ("coauthor.keyUnion", "COUNT", _M),
    ("exactId.conflictsLeft", "COUNT", _P),
    ("exactId.conflictsRight", "COUNT", _P),
    ("exactId.orcidDisjoint", "FLAG", _M),
    ("exactId.orcidShared", "FLAG", _M),
    ("name.familyEditDistance", "DISTANCE", _NAM),
    ("name.familyEqual", "FLAG", _M),
    ("name.firstGivenEqual", "FLAG", _NAM),
    ("name.foldedEqual", "FLAG", _P),
    ("name.initialsCompatible", "FLAG", _M),
    ("name.tokenInter", "COUNT", _P),
    ("name.tokenUnion", "COUNT", _P),
    ("position.left", "COUNT", _P),
    ("position.right", "COUNT", _P),
    ("teamSize.left", "COUNT", _P),
    ("teamSize.right", "COUNT", _P),
    ("work.exactIdShared", "FLAG", _M),
    ("work.titleTokenInter", "COUNT", _P),
    ("work.titleTokenUnion", "COUNT", _P),
    ("work.yearDistance", "DISTANCE", _M),
)
WORK_CATALOG = (
    ("authors.countLeft", "COUNT", _P),
    ("authors.countRight", "COUNT", _P),
    ("authors.firstFamilyEqual", "FLAG", _M),
    ("authors.keyInter", "COUNT", _P),
    ("authors.keyUnion", "COUNT", _P),
    ("authors.positionalFamilyEqualCount", "COUNT", _P),
    ("exactId.conflictsLeft", "COUNT", _P),
    ("exactId.conflictsRight", "COUNT", _P),
    ("exactId.doiDisjoint", "FLAG", _M),
    ("exactId.doiShared", "FLAG", _M),
    ("title.foldedEqual", "FLAG", _P),
    ("title.tokenCountLeft", "COUNT", _P),
    ("title.tokenCountRight", "COUNT", _P),
    ("title.tokenInter", "COUNT", _P),
    ("title.tokenUnion", "COUNT", _P),
    ("title.tokensEqual", "FLAG", _P),
    ("venue.equal", "FLAG", _NA),
    ("year.distance", "DISTANCE", _M),
)
CATALOG = {"WORK": WORK_CATALOG, "MENTION": MENTION_CATALOG}

# Appendix A and B, closed.
RULE_IDS = frozenset(
    """X-W-DOI-SHARED-SIDE-CONFLICT X-W-DOI-SHARED-UNCORROBORATED X-W-DOI-SHARED
    X-W-DOI-DISJOINT-CONTRADICTED X-W-DOI-DISJOINT X-M-ORCID-SHARED-SIDE-CONFLICT
    X-M-ORCID-SHARED-NAME-INCOMPATIBLE X-M-ORCID-SHARED-NAME-UNCOMPARABLE X-M-ORCID-SHARED
    X-M-ORCID-DISJOINT-CONTRADICTED X-M-ORCID-DISJOINT D-W-TITLE-YEAR-AUTHORS
    D-M-SAME-WORK-SLOT-NAME P-ACCEPT P-REJECT P-SINGLE-GROUP-GUARD P-SIDE-CONFLICT-GUARD
    P-SAME-WORK-POSITION-GUARD P-LLM-BAND P-UNRESOLVED-BAND L-ROUTED L-STUB-ABSTAIN L-ABSTAIN
    L-REJECT L-ACCEPT-HELD L-OUTPUT-INVALID L-NOT-ADJUDICATED""".split()
)
GROUP_CODES = frozenset(
    """TITLE_NO_TOKENS TITLE_TOKENS_EQUAL TITLE_TOKENS_EQUAL_SHORT TITLE_J_GE_90 TITLE_J_GE_70
    TITLE_J_GE_50 TITLE_J_GE_30 TITLE_J_LT_30 YEAR_ABSENT YEAR_DIST_0 YEAR_DIST_1 YEAR_DIST_2
    YEAR_DIST_GE_3 FIRST_FAMILY_EQUAL FIRST_FAMILY_DIFFERENT FIRST_FAMILY_ABSENT AUTHOR_KEYS_NONE
    AUTHOR_J_GE_80 AUTHOR_J_GE_50 AUTHOR_J_GE_20 AUTHOR_J_LT_20 TEAM_SIZE_UNKNOWN TEAM_SIZE_EQUAL
    TEAM_SIZE_NEAR TEAM_SIZE_FAR FAMILY_ABSENT FAMILY_EQUAL_GIVEN_DIFFERENT
    FAMILY_EQUAL_INITIALS_INCOMPATIBLE NAME_FOLDED_EQUAL FAMILY_AND_GIVEN_EQUAL
    FAMILY_EQUAL_INITIALS_COMPATIBLE FAMILY_EQUAL_ONLY FAMILY_EDIT_1 FAMILY_DIFFERENT SAME_WORK_DOI
    SAME_WORK_TITLE SAME_POSITION DIFFERENT_POSITION DIFFERENT_OR_UNKNOWN_WORK COAUTHOR_SUBSUMED
    COAUTHOR_ABSENT COAUTHOR_GE_3 COAUTHOR_2 COAUTHOR_1 COAUTHOR_NONE_OF_MANY COAUTHOR_NONE""".split()
)
TIER_CODES = frozenset(
    """DOI_SHARED DOI_DISJOINT DOI_ABSENT ORCID_SHARED ORCID_DISJOINT ORCID_ABSENT SIDE_ID_CONFLICT
    ID_SAME_EVIDENCE_DIFFERENT ID_DIFFERENT_EVIDENCE_SAME NAME_NOT_COMPARABLE
    TITLE_YEAR_AUTHORS_EXACT SAME_WORK_SAME_SLOT_NAME SINGLE_GROUP_EVIDENCE SAME_WORK_POSITION_GUARD
    EVIDENCE_NEAR_NEUTRAL""".split()
)
LLM_CODES = frozenset(
    """LLM_ROUTED LLM_ABSTAIN LLM_OFFLINE_STUB_ABSTAIN SYNTHETIC_OFFLINE_ADJUDICATION LLM_REJECT
    LLM_ACCEPT_HELD LLM_OUTPUT_INVALID LLM_NOT_ADJUDICATED""".split()
)
REASON_CODES = GROUP_CODES | TIER_CODES | LLM_CODES

# Section 5.1, named agreement rows per group.
NAMED_ROWS = {
    "TITLE": {"TITLE_TOKENS_EQUAL", "TITLE_TOKENS_EQUAL_SHORT", "TITLE_J_GE_90", "TITLE_J_GE_70"},
    "YEAR": {"YEAR_DIST_0"},
    "AUTHORS": {"FIRST_FAMILY_EQUAL", "AUTHOR_J_GE_80"},
    "NAME": {"NAME_FOLDED_EQUAL", "FAMILY_AND_GIVEN_EQUAL", "FAMILY_EQUAL_INITIALS_COMPATIBLE"},
    "WORK_CONTEXT": {"SAME_WORK_DOI", "SAME_WORK_TITLE"},
    "COAUTHOR": {"COAUTHOR_GE_3", "COAUTHOR_2", "COAUTHOR_1"},
}

# Section 5.4: adjudicator result -> (outcome, matchPath, tier-4 codes, rule IDs after tier 3).
ADJ_ROWS = {
    "stub": ("UNRESOLVED", "LLM_ADJUDICATED",
             ["LLM_ROUTED", "LLM_OFFLINE_STUB_ABSTAIN", "SYNTHETIC_OFFLINE_ADJUDICATION"],
             ["L-ROUTED", "L-STUB-ABSTAIN"]),
    "ABSTAIN": ("UNRESOLVED", "LLM_ADJUDICATED", ["LLM_ROUTED", "LLM_ABSTAIN"], ["L-ROUTED", "L-ABSTAIN"]),
    "REJECT": ("REJECTED", "LLM_ADJUDICATED", ["LLM_ROUTED", "LLM_REJECT"], ["L-ROUTED", "L-REJECT"]),
    "ACCEPT": ("UNRESOLVED", "LLM_ADJUDICATED", ["LLM_ROUTED", "LLM_ACCEPT_HELD"], ["L-ROUTED", "L-ACCEPT-HELD"]),
    "INVALID": ("UNRESOLVED", "LLM_ADJUDICATED", ["LLM_ROUTED", "LLM_OUTPUT_INVALID"], ["L-ROUTED", "L-OUTPUT-INVALID"]),
    "none": ("UNRESOLVED", "PROBABILISTIC", ["LLM_NOT_ADJUDICATED"], ["L-NOT-ADJUDICATED"]),
}
BAND_RULES = ("P-SINGLE-GROUP-GUARD", "P-SIDE-CONFLICT-GUARD", "P-SAME-WORK-POSITION-GUARD", "P-LLM-BAND")


class Left(Exception):
    """A refusal of the scoring function (section 9): never a decision."""

    def __init__(self, code):
        super().__init__(code)
        self.code = code


# ----------------------------------------------------------------------------------------------
# Feature access (section 0.1)


class Feats:
    def __init__(self, features):
        self.m = {}
        for name, status, value in features:
            self.m[name] = (status, value)

    def present(self, name):
        s = self.m.get(name)
        return s is not None and s[0] == "PRESENT"

    def val(self, name):
        return self.m[name][1] if self.present(name) else None

    def eq(self, name, v):
        return self.present(name) and self.m[name][1] == v

    def not_eq(self, name, v):
        return not self.eq(name, v)

    def le(self, name, v):
        return self.present(name) and self.m[name][1] <= v

    def ge(self, name, v):
        return self.present(name) and self.m[name][1] >= v

    def j_ge(self, inter, union, a, b):
        """J(inter, union) >= a/b: union > 0 and b*inter >= a*union; false when absent."""
        if not (self.present(inter) and self.present(union)):
            return False
        i, u = self.m[inter][1], self.m[union][1]
        return u > 0 and b * i >= a * u


# candidate-features-v1 section 3 entries 6-7 (MENTION) and section 4 entries 9-10 (WORK): the
# second flag is defined "as entry 6/9", from the same inputs with the same MISSING-by-side rule, so
# the two flags of a kind always share one status, and when both are PRESENT exactly one is 1
# (Shared + Disjoint = 1). MS section 9 item 3 makes any other pair INVALID_FEATURE_LIST (record 685
# finding 1; work order 5A-TE-SCORE-2, record 692). This supersedes record 676 D3 (0/0 -> DOI_ABSENT).
EXACT_ID_PAIR = {
    "WORK": ("exactId.doiShared", "exactId.doiDisjoint"),
    "MENTION": ("exactId.orcidShared", "exactId.orcidDisjoint"),
}


def flag_pair_consistent(kind, features):
    """True when the exact-ID flag pair of the kind is one the catalog can produce: equal status,
    and, when both are PRESENT, values summing to 1. The list must hold each flag exactly once."""
    shared_name, disjoint_name = EXACT_ID_PAIR[kind]
    shared = [(s, v) for n, s, v in features if n == shared_name]
    disjoint = [(s, v) for n, s, v in features if n == disjoint_name]
    if len(shared) != 1 or len(disjoint) != 1:
        return False
    (ss, sv), (ds, dv) = shared[0], disjoint[0]
    if ss != ds:
        return False
    if ss == "PRESENT":
        return sv in (0, 1) and dv in (0, 1) and sv + dv == 1
    return True


def validate_features(kind, features):
    """True when the list is one candidate-features-v1 allows for the kind: entry-level validity
    (validate_entries) and a catalog-consistent exact-ID flag pair (flag_pair_consistent)."""
    return validate_entries(kind, features) and flag_pair_consistent(kind, features)


def validate_entries(kind, features):
    """True when the list is exactly the catalog of the kind, in order, with allowed statuses."""
    cat = CATALOG[kind]
    if len(features) != len(cat):
        return False
    for (name, status, value), (cname, ckind, allowed) in zip(features, cat):
        if name != cname or status not in allowed:
            return False
        if status == "PRESENT":
            if not isinstance(value, int) or isinstance(value, bool) or value < 0 or value > 2 ** 63 - 1:
                return False
            if ckind == "FLAG" and value not in (0, 1):
                return False
        elif value is not None:
            return False
    return True


# ----------------------------------------------------------------------------------------------
# Groups (sections 3.3 and 4.3). Each returns (sum, [codes], supports).


def _supports(group, codes, total):
    return bool(NAMED_ROWS[group] & set(codes)) and total >= G_S


def work_groups(f):
    # TITLE
    if f.eq("title.tokenUnion", 0):
        t = (0, "TITLE_NO_TOKENS")
    elif f.eq("title.tokensEqual", 1) and f.ge("title.tokenUnion", 3):
        t = (40, "TITLE_TOKENS_EQUAL")
    elif f.eq("title.tokensEqual", 1):
        t = (10, "TITLE_TOKENS_EQUAL_SHORT")
    elif f.j_ge("title.tokenInter", "title.tokenUnion", 9, 10):
        t = (30, "TITLE_J_GE_90")
    elif f.j_ge("title.tokenInter", "title.tokenUnion", 7, 10):
        t = (15, "TITLE_J_GE_70")
    elif f.j_ge("title.tokenInter", "title.tokenUnion", 5, 10):
        t = (0, "TITLE_J_GE_50")
    elif f.j_ge("title.tokenInter", "title.tokenUnion", 3, 10):
        t = (-20, "TITLE_J_GE_30")
    else:
        t = (-40, "TITLE_J_LT_30")
    # YEAR
    if not f.present("year.distance"):
        y = (0, "YEAR_ABSENT")
    elif f.eq("year.distance", 0):
        y = (10, "YEAR_DIST_0")
    elif f.eq("year.distance", 1):
        y = (3, "YEAR_DIST_1")
    elif f.eq("year.distance", 2):
        y = (-5, "YEAR_DIST_2")
    else:
        y = (-20, "YEAR_DIST_GE_3")
    # AUTHORS: first author, author keys, team size
    if f.eq("authors.firstFamilyEqual", 1):
        a1 = (10, "FIRST_FAMILY_EQUAL")
    elif f.eq("authors.firstFamilyEqual", 0):
        a1 = (-10, "FIRST_FAMILY_DIFFERENT")
    else:
        a1 = (0, "FIRST_FAMILY_ABSENT")
    if f.eq("authors.keyUnion", 0):
        a2 = (0, "AUTHOR_KEYS_NONE")
    elif f.j_ge("authors.keyInter", "authors.keyUnion", 8, 10):
        a2 = (15, "AUTHOR_J_GE_80")
    elif f.j_ge("authors.keyInter", "authors.keyUnion", 5, 10):
        a2 = (5, "AUTHOR_J_GE_50")
    elif f.j_ge("authors.keyInter", "authors.keyUnion", 2, 10):
        a2 = (-5, "AUTHOR_J_GE_20")
    else:
        a2 = (-20, "AUTHOR_J_LT_20")
    cl, cr = f.val("authors.countLeft"), f.val("authors.countRight")
    if cl == 0 or cr == 0:
        a3 = (0, "TEAM_SIZE_UNKNOWN")
    else:
        d = abs(cl - cr)
        if d == 0:
            a3 = (5, "TEAM_SIZE_EQUAL")
        elif d <= 2:
            a3 = (0, "TEAM_SIZE_NEAR")
        else:
            a3 = (-10, "TEAM_SIZE_FAR")
    a_sum = a1[0] + a2[0] + a3[0]
    a_codes = [a1[1], a2[1], a3[1]]
    groups = [
        ("TITLE", t[0], [t[1]]),
        ("YEAR", y[0], [y[1]]),
        ("AUTHORS", a_sum, a_codes),
    ]
    return [(g, s, c, _supports(g, c, s)) for g, s, c in groups], None


def same_work_evidence(f):
    """Section 4.3: S in {'DOI', 'TITLE', None}."""
    if f.eq("work.exactIdShared", 1):
        return "DOI"
    if (
        f.not_eq("work.exactIdShared", 0)
        and f.j_ge("work.titleTokenInter", "work.titleTokenUnion", 9, 10)
        and f.ge("work.titleTokenUnion", 3)
        and f.le("work.yearDistance", 1)
    ):
        return "TITLE"
    return None


def positions_equal(f):
    return f.present("position.left") and f.present("position.right") and f.val("position.left") == f.val("position.right")


def positions_differ(f):
    return f.present("position.left") and f.present("position.right") and f.val("position.left") != f.val("position.right")


def mention_groups(f):
    if not f.present("name.familyEqual"):
        n = (0, "FAMILY_ABSENT")
    elif f.eq("name.familyEqual", 1) and f.eq("name.firstGivenEqual", 0):
        n = (-25, "FAMILY_EQUAL_GIVEN_DIFFERENT")
    elif f.eq("name.familyEqual", 1) and f.eq("name.initialsCompatible", 0):
        n = (-25, "FAMILY_EQUAL_INITIALS_INCOMPATIBLE")
    elif f.eq("name.foldedEqual", 1):
        n = (25, "NAME_FOLDED_EQUAL")
    elif f.eq("name.familyEqual", 1) and f.eq("name.firstGivenEqual", 1):
        n = (25, "FAMILY_AND_GIVEN_EQUAL")
    elif f.eq("name.familyEqual", 1) and f.eq("name.initialsCompatible", 1):
        n = (12, "FAMILY_EQUAL_INITIALS_COMPATIBLE")
    elif f.eq("name.familyEqual", 1):
        n = (5, "FAMILY_EQUAL_ONLY")
    elif (
        f.eq("name.familyEqual", 0)
        and f.le("name.familyEditDistance", 1)
        and f.not_eq("name.initialsCompatible", 0)
    ):
        n = (5, "FAMILY_EDIT_1")
    else:
        n = (-30, "FAMILY_DIFFERENT")
    s = same_work_evidence(f)
    if s is None:
        wc = (0, ["DIFFERENT_OR_UNKNOWN_WORK"])
    else:
        base = (20, "SAME_WORK_DOI") if s == "DOI" else (15, "SAME_WORK_TITLE")
        if positions_equal(f):
            wc = (base[0] + 10, [base[1], "SAME_POSITION"])
        else:
            wc = (base[0] - 5, [base[1], "DIFFERENT_POSITION"])
    if s is not None:
        co = (0, "COAUTHOR_SUBSUMED")
    elif not f.present("coauthor.keyInter"):
        co = (0, "COAUTHOR_ABSENT")
    elif f.ge("coauthor.keyInter", 3):
        co = (25, "COAUTHOR_GE_3")
    elif f.eq("coauthor.keyInter", 2):
        co = (18, "COAUTHOR_2")
    elif f.eq("coauthor.keyInter", 1):
        co = (10, "COAUTHOR_1")
    elif f.eq("coauthor.keyInter", 0) and f.ge("coauthor.keyUnion", 4):
        co = (-5, "COAUTHOR_NONE_OF_MANY")
    else:
        co = (0, "COAUTHOR_NONE")
    groups = [
        ("NAME", n[0], [n[1]]),
        ("WORK_CONTEXT", wc[0], wc[1]),
        ("COAUTHOR", co[0], [co[1]]),
    ]
    return [(g, sm, c, _supports(g, c, sm)) for g, sm, c in groups], s


# ----------------------------------------------------------------------------------------------
# Tiers


def side_conflict(f):
    return (f.val("exactId.conflictsLeft") or 0) > 0 or (f.val("exactId.conflictsRight") or 0) > 0


def tier1_work(f, groups, w, side):
    title = groups[0][1]
    if f.eq("exactId.doiShared", 1):
        if side:
            return "X-W-DOI-SHARED-SIDE-CONFLICT", "CONFLICT", ["DOI_SHARED", "SIDE_ID_CONFLICT"]
        if title == -40 or w <= T_R:
            return "X-W-DOI-SHARED-UNCORROBORATED", "CONFLICT", ["DOI_SHARED", "ID_SAME_EVIDENCE_DIFFERENT"]
        return "X-W-DOI-SHARED", "ACCEPTED", ["DOI_SHARED"]
    if f.eq("exactId.doiDisjoint", 1):
        if w >= T_L:
            return "X-W-DOI-DISJOINT-CONTRADICTED", "CONFLICT", ["DOI_DISJOINT", "ID_DIFFERENT_EVIDENCE_SAME"]
        return "X-W-DOI-DISJOINT", "REJECTED", ["DOI_DISJOINT"]
    return None, None, ["DOI_ABSENT"]


def tier1_mention(f, groups, w, side):
    name = groups[0][1]
    if f.eq("exactId.orcidShared", 1):
        if side:
            return "X-M-ORCID-SHARED-SIDE-CONFLICT", "CONFLICT", ["ORCID_SHARED", "SIDE_ID_CONFLICT"]
        if name <= -25 or w <= T_R:
            return "X-M-ORCID-SHARED-NAME-INCOMPATIBLE", "CONFLICT", ["ORCID_SHARED", "ID_SAME_EVIDENCE_DIFFERENT"]
        if name == 0:
            return "X-M-ORCID-SHARED-NAME-UNCOMPARABLE", "UNRESOLVED", ["ORCID_SHARED", "NAME_NOT_COMPARABLE"]
        return "X-M-ORCID-SHARED", "ACCEPTED", ["ORCID_SHARED"]
    if f.eq("exactId.orcidDisjoint", 1):
        if w >= T_L:
            return "X-M-ORCID-DISJOINT-CONTRADICTED", "CONFLICT", ["ORCID_DISJOINT", "ID_DIFFERENT_EVIDENCE_SAME"]
        return "X-M-ORCID-DISJOINT", "REJECTED", ["ORCID_DISJOINT"]
    return None, None, ["ORCID_ABSENT"]


def tier2_work(f, side):
    ok = (
        f.eq("title.tokensEqual", 1)
        and f.ge("title.tokenUnion", 4)
        and f.le("year.distance", 1)
        and f.eq("authors.firstFamilyEqual", 1)
        and f.present("authors.countLeft")
        and f.present("authors.countRight")
        and f.val("authors.countLeft") == f.val("authors.countRight")
        and not side
    )
    return ("D-W-TITLE-YEAR-AUTHORS", "TITLE_YEAR_AUTHORS_EXACT") if ok else None


def tier2_mention(f, side):
    ok = (
        f.eq("work.exactIdShared", 1)
        and not side
        and positions_equal(f)
        and f.present("teamSize.left")
        and f.present("teamSize.right")
        and f.val("teamSize.left") == f.val("teamSize.right")
        and f.eq("name.familyEqual", 1)
        and f.not_eq("name.firstGivenEqual", 0)
        and f.not_eq("name.initialsCompatible", 0)
        and (f.eq("name.foldedEqual", 1) or f.eq("name.firstGivenEqual", 1) or f.eq("name.initialsCompatible", 1))
    )
    return ("D-M-SAME-WORK-SLOT-NAME", "SAME_WORK_SAME_SLOT_NAME") if ok else None


def tier3(w, supporting, side, same_work_pos_case):
    """Section 5.1, table order. Returns (rule, kind, part4code) with kind ACCEPT/REJECT/BAND/UNRESOLVED."""
    if w >= T_A and supporting >= 2 and not side and not same_work_pos_case:
        return "P-ACCEPT", "ACCEPT", None
    if w <= T_R:
        return "P-REJECT", "REJECT", None
    if w >= T_A and supporting < 2:
        return "P-SINGLE-GROUP-GUARD", "BAND", "SINGLE_GROUP_EVIDENCE"
    if w >= T_A and side:
        return "P-SIDE-CONFLICT-GUARD", "BAND", None
    if w >= T_A and same_work_pos_case:
        return "P-SAME-WORK-POSITION-GUARD", "BAND", "SAME_WORK_POSITION_GUARD"
    if T_L <= w < T_A:
        return "P-LLM-BAND", "BAND", None
    if T_R < w < T_L:
        return "P-UNRESOLVED-BAND", "UNRESOLVED", "EVIDENCE_NEAR_NEUTRAL"
    raise AssertionError("tier 3 must decide every W")  # pragma: no cover


# ----------------------------------------------------------------------------------------------
# Score (section 5.2)


def score_float(w):
    """The binary64 formula. Python's math.pow is the platform libm pow, not StrictMath, so the
    exact check score_exact() is used to show the rounding never sits near a tie."""
    x = 1.0 / (1.0 + math.pow(2.0, -w / 10.0))
    return math.floor(x * 10000.0 + 0.5) / 10000.0


def score_exact_units(w):
    """round4 on the exact real value, as an integer number of 1/10000, with the distance of
    x*10000 from the nearest .5 tie (to show binary64 cannot flip it)."""
    p = Decimal(2) ** (Decimal(-w) / Decimal(10))
    x = Decimal(1) / (Decimal(1) + p)
    y = x * 10000
    k = int((y + Decimal("0.5")).to_integral_value(rounding="ROUND_FLOOR"))
    frac = y - int(y.to_integral_value(rounding="ROUND_FLOOR"))
    return k, abs(frac - Decimal("0.5"))


def score_text(w):
    """Shortest decimal text of k/10000 (Java Double.toString and Python repr agree on these
    four-decimal values in (0.001, 1))."""
    k, _ = score_exact_units(w)
    v = k / 10000.0
    return repr(v)


# ----------------------------------------------------------------------------------------------
# Decision


def decide(cand, dc_labels=None, adjudicator="stub"):
    """Decide one candidate. `cand` is a dict with kind ('WORK'|'MENTION'), blockingPolicyVersion,
    featureSetVersion, features [(name, status, value)], and optional ids. `dc_labels` is Dc's
    (blocking, featureSet) pair (defaults to the candidate's). `adjudicator` is 'stub' or a live
    verdict 'ABSTAIN'/'REJECT'/'ACCEPT'/'INVALID', or 'none' (not adjudicated). Raises Left."""
    kind = cand["kind"]
    cb, cf = cand["blockingPolicyVersion"], cand["featureSetVersion"]
    db, df = dc_labels if dc_labels is not None else (cb, cf)
    if (cb, cf) != (db, df):
        raise Left("CANDIDATE_LABEL_MISMATCH")
    if (db, df) != (SUPPORTED_BLOCKING, SUPPORTED_FEATURES):
        raise Left("UNSUPPORTED_FEATURE_SET")
    if not validate_features(kind, cand["features"]):  # check 3, incl. the exact-ID flag pair
        raise Left("INVALID_FEATURE_LIST")
    f = Feats(cand["features"])
    side = side_conflict(f)
    if kind == "WORK":
        groups, s = work_groups(f)
    else:
        groups, s = mention_groups(f)
    w = sum(g[1] for g in groups)
    supporting = sum(1 for g in groups if g[3])
    part1 = [c for g in groups for c in g[2]]

    rule1, outcome1, part2 = (tier1_work if kind == "WORK" else tier1_mention)(f, groups, w, side)
    if side and part2[-1] != "SIDE_ID_CONFLICT":
        part2 = part2 + ["SIDE_ID_CONFLICT"]
    part3, part4, part5 = [], [], []
    adjudicated_verdict = None
    adjudicator_invoked = False
    if rule1 is not None:
        tier, rules, outcome, path = 1, [rule1], outcome1, "EXACT_ID"
    else:
        t2 = (tier2_work if kind == "WORK" else tier2_mention)(f, side)
        if t2 is not None:
            tier, rules, outcome, path = 2, [t2[0]], "ACCEPTED", "DETERMINISTIC_BIBLIOGRAPHIC"
            part3 = [t2[1]]
        else:
            tier = 3
            swp = kind == "MENTION" and s is not None and positions_differ(f)
            rule3, k3, code4 = tier3(w, supporting, side, swp)
            rules = [rule3]
            if code4:
                part4 = [code4]
            if k3 == "ACCEPT":
                outcome, path = "ACCEPTED", "PROBABILISTIC"
            elif k3 == "REJECT":
                outcome, path = "REJECTED", "PROBABILISTIC"
            elif k3 == "UNRESOLVED":
                outcome, path = "UNRESOLVED", "PROBABILISTIC"
            else:
                tier = 4
                outcome, path, part5, more = ADJ_ROWS[adjudicator]
                part5 = list(part5)
                rules = rules + list(more)
                if adjudicator != "none":
                    adjudicator_invoked = True
                    adjudicated_verdict = "ABSTAIN" if adjudicator == "stub" else adjudicator
    codes = part1 + part2 + part3 + part4 + part5 + ["POINTS=" + str(w)]
    score = score_text(w) if outcome in ("ACCEPTED", "REJECTED") else None
    return {
        "kind": kind,
        "outcome": outcome,
        "matchPath": path,
        "rulesFired": rules,
        "reasonCodes": codes,
        "W": w,
        "score": score,
        "tier": tier,
        "groups": [(g[0], g[1], g[3]) for g in groups],
        "supporting": supporting,
        "S": s,
        "side": side,
        "adjudicatorInvoked": adjudicator_invoked,
        "verdictToken": adjudicated_verdict,
    }


def queue_reason(decision):
    """Section 8: the closed queueReason, or None when the decision does not enter the queue."""
    if decision["outcome"] == "CONFLICT":
        return "IDENTIFIER_CONFLICT"
    if decision["outcome"] == "UNRESOLVED":
        if decision["rulesFired"][0] == "X-M-ORCID-SHARED-NAME-UNCOMPARABLE":
            return "IDENTIFIER_NAME_NOT_COMPARABLE"
        return "EVIDENCE_INSUFFICIENT"
    return None


# ----------------------------------------------------------------------------------------------
# Framing, digests and keys (MS 7.1, LA 4, MS 8)


def frame(value):
    b = value.encode("utf-8", "strict")
    return str(len(b)).encode("ascii") + b":" + b + b","


def preimage(tag, scheme, fields):
    return b"".join(frame(x) for x in [tag, scheme] + list(fields))


def sha256_hex(b):
    return hashlib.sha256(b).hexdigest()


def stable_id(prefix, tag, scheme, fields):
    return prefix + ":" + sha256_hex(preimage(tag, scheme, fields))[:32]


def _feature_fields(features):
    out = [str(len(features))]
    for name, status, value in features:
        out += [name, status, str(value) if status == "PRESENT" else ""]
    return out


def input_digest_preimage(blocking, feature_set, candidate_id, kind_token, left_id, right_id,
                          features, groups, conflicts, ref, verdict):
    fields = [POLICY, THRESHOLD_SET, blocking, feature_set, candidate_id, kind_token, left_id, right_id]
    fields += _feature_fields(features)
    fields += [str(len(groups))] + list(groups) + [str(len(conflicts))] + list(conflicts)
    fields += [ref or "", verdict or ""]
    return preimage("scholarchain.match-scoring-input", "v1", fields)


def input_digest(*args):
    return sha256_hex(input_digest_preimage(*args))


def la_input_preimage(candidate_id, kind_token, left_id, right_id, blocking, feature_set, features,
                      dblp_snapshot, openalex_snapshot, dblp_completion_sha, source_completion_sha):
    fields = [candidate_id, kind_token, left_id, right_id, blocking, feature_set]
    fields += _feature_fields(features)
    fields += [dblp_snapshot, openalex_snapshot, dblp_completion_sha, source_completion_sha]
    return preimage("scholarchain.llm-adjudication-input", "v1", fields)


def la_input_hash(*args):
    return sha256_hex(la_input_preimage(*args))


def la_cache_key(input_hash, prompt_version, prompt_sha256, model_version, policy_version=LA_POLICY):
    return sha256_hex(
        preimage(
            "scholarchain.llm-adjudication-cache",
            "v1",
            [input_hash, prompt_version, prompt_sha256 or "", model_version, policy_version],
        )
    )


def adjudication_ref(cache_key):
    return "adj1:" + cache_key[:32]


def review_item_id(decision_id):
    return stable_id("prq1", "scholarchain.pair-review-queue-item", "v1", [decision_id])


# ----------------------------------------------------------------------------------------------
# Wire forms written from LA section 2.3, 5 and MS section 8 (compact JSON, member order stated)


def _j(obj):
    return json.dumps(obj, separators=(",", ":"), ensure_ascii=False)


def provenance(producer, sources, run_id, policy_version, model_version, prompt_version):
    return {
        "schemaVersion": "provenance-v1",
        "producer": producer,
        "sources": sources,
        "sourcesPointer": None,
        "runId": run_id,
        "policyVersion": policy_version,
        "modelVersion": model_version,
        "promptVersion": prompt_version,
        "textHash": None,
    }


def stub_output_line(candidate_id, left_id, right_id):
    return _j(
        {
            "schemaVersion": "llm-adjudication-output-v1",
            "candidateId": candidate_id,
            "leftId": left_id,
            "rightId": right_id,
            "verdict": "ABSTAIN",
            "reasons": ["INSUFFICIENT_EVIDENCE"],
        }
    )


def stub_record_line(input_hash, candidate_id, sources, run_id):
    key = la_cache_key(input_hash, STUB_PROMPT, None, STUB_MODEL)
    return _j(
        {
            "schemaVersion": "llm-adjudication-record-v1",
            "cacheKey": key,
            "adjudicationRef": adjudication_ref(key),
            "inputHash": input_hash,
            "policyVersion": LA_POLICY,
            "promptVersion": STUB_PROMPT,
            "promptSha256": None,
            "modelVersion": STUB_MODEL,
            "candidateId": candidate_id,
            "requestTextSha256": None,
            "rawOutputSha256": None,
            "validation": "VALID",
            "verdict": "ABSTAIN",
            "reasons": ["INSUFFICIENT_EVIDENCE"],
            "evidenceClass": "SYNTHETIC_OFFLINE",
            "provenance": provenance("LlmOfflineStubAdjudicator", sources, run_id, LA_POLICY, STUB_MODEL, STUB_PROMPT),
        }
    )


def queue_item_line(decision_id, outcome, queue_reason_token, candidate_id, kind_token, left_id, right_id,
                    left_source, right_source, features, groups, conflicts, decision_run_id, queue_run_id):
    return _j(
        {
            "schemaVersion": "pair-review-queue-item-v1",
            "reviewItemId": review_item_id(decision_id),
            "kind": "PAIR_CONFLICT" if outcome == "CONFLICT" else "PAIR_UNRESOLVED",
            "queueReason": queue_reason_token,
            "decisionId": decision_id,
            "candidateId": candidate_id,
            "subjectKind": kind_token,
            "leftId": left_id,
            "rightId": right_id,
            "leftSource": left_source,
            "rightSource": right_source,
            "decisionPolicyVersion": POLICY,
            "thresholdSetVersion": THRESHOLD_SET,
            "features": [{"name": n, "status": s, "value": v} for n, s, v in features],
            "exactGroupIds": list(groups),
            "exactConflictIds": list(conflicts),
            "decisionRunId": decision_run_id,
            "provenance": provenance("PairReviewQueueJob", [left_source, right_source], queue_run_id, POLICY, None, None),
        }
    )


# ----------------------------------------------------------------------------------------------
# Builders for full-catalog synthetic candidates


WORK_DEFAULTS = {
    "authors.countLeft": ("PRESENT", 3),
    "authors.countRight": ("PRESENT", 3),
    "authors.firstFamilyEqual": ("MISSING_BOTH", None),
    "authors.keyInter": ("PRESENT", 0),
    "authors.keyUnion": ("PRESENT", 0),
    "authors.positionalFamilyEqualCount": ("PRESENT", 0),
    "exactId.conflictsLeft": ("PRESENT", 0),
    "exactId.conflictsRight": ("PRESENT", 0),
    "exactId.doiDisjoint": ("MISSING_BOTH", None),
    "exactId.doiShared": ("MISSING_BOTH", None),
    "title.foldedEqual": ("PRESENT", 0),
    "title.tokenCountLeft": ("PRESENT", 5),
    "title.tokenCountRight": ("PRESENT", 5),
    "title.tokenInter": ("PRESENT", 1),
    "title.tokenUnion": ("PRESENT", 10),
    "title.tokensEqual": ("PRESENT", 0),
    "venue.equal": ("NOT_APPLICABLE", None),
    "year.distance": ("MISSING_BOTH", None),
}
MENTION_DEFAULTS = {
    "affiliation.institutionInter": ("NOT_APPLICABLE", None),
    "coauthor.keyInter": ("MISSING_BOTH", None),
    "coauthor.keyUnion": ("MISSING_BOTH", None),
    "exactId.conflictsLeft": ("PRESENT", 0),
    "exactId.conflictsRight": ("PRESENT", 0),
    "exactId.orcidDisjoint": ("MISSING_BOTH", None),
    "exactId.orcidShared": ("MISSING_BOTH", None),
    "name.familyEditDistance": ("PRESENT", 0),
    "name.familyEqual": ("PRESENT", 1),
    "name.firstGivenEqual": ("NOT_APPLICABLE", None),
    "name.foldedEqual": ("PRESENT", 0),
    "name.initialsCompatible": ("MISSING_BOTH", None),
    "name.tokenInter": ("PRESENT", 1),
    "name.tokenUnion": ("PRESENT", 2),
    "position.left": ("PRESENT", 0),
    "position.right": ("PRESENT", 0),
    "teamSize.left": ("PRESENT", 4),
    "teamSize.right": ("PRESENT", 5),
    "work.exactIdShared": ("MISSING_BOTH", None),
    "work.titleTokenInter": ("PRESENT", 1),
    "work.titleTokenUnion": ("PRESENT", 10),
    "work.yearDistance": ("MISSING_BOTH", None),
}


def P(v):
    return ("PRESENT", v)


MB = ("MISSING_BOTH", None)
ML = ("MISSING_LEFT", None)
MR = ("MISSING_RIGHT", None)
NA = ("NOT_APPLICABLE", None)


def build(kind, overrides, **ids):
    base = dict(WORK_DEFAULTS if kind == "WORK" else MENTION_DEFAULTS)
    for k, v in overrides.items():
        if k not in base:
            raise KeyError(k)
        base[k] = v
    feats = [(name, base[name][0], base[name][1]) for name, _, _ in CATALOG[kind]]
    cand = {
        "kind": kind,
        "blockingPolicyVersion": SUPPORTED_BLOCKING,
        "featureSetVersion": SUPPORTED_FEATURES,
        "features": feats,
        "candidateId": "mc1:" + "0" * 29 + ("a01" if kind == "WORK" else "b02"),
        "leftId": "dblp:conf/synthetic/X" if kind == "WORK" else "mnt1:" + "1" * 32,
        "rightId": "openalex:W1" if kind == "WORK" else "mnt1:" + "2" * 32,
        "exactGroupIds": [],
        "exactConflictIds": [],
    }
    cand.update(ids)
    return cand
