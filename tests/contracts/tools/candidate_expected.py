#!/usr/bin/env python3
"""Independent expected values for blocking-key-v1 and candidate-features-v1.

Owner: test-engineer. Work order 4E-TEST-CONTRACTS-A (step 2b, part A, of
docs/agent-runs/phase-04/next-slice-4e/15). Standard library only. Never import this file.

Run as (from the repository root):

  python3 -I -B tests/contracts/tools/candidate_expected.py
      Write tests/contracts/src/test/resources/contracts/candidate-vectors.independent.json.
  python3 -I -B tests/contracts/tools/candidate_expected.py --check
      Regenerate in memory and exit 1 if the committed file differs (the "environment" block,
      which holds sys.version, is excluded from the comparison).
  python3 -I -B tests/contracts/tools/candidate_expected.py upstream \
      --dblp-run DIR --source-run DIR --identifier-run DIR [--out FILE] \
      [--max-keys-per-subject N --max-key-bytes N --max-context-keys N]
      Read committed J01, J02, J03 and J04 outputs and derive every subject's keys per family and
      level. Writes JSON to --out, or to stdout. Blocks, candidates, P2 overflow and counters are
      added at step 6 as new top-level members of this output; nothing in vector mode depends on
      upstream mode.

Step 6 modes (work order 4E-TEST-ADVERSARIAL-1; additive, no other mode's output changes):

  python3 -I -B tests/contracts/tools/candidate_expected.py digests [--check]
      Write (or, with --check, compare) tests/contracts/src/test/resources/contracts/
      candidate-digest-vectors.independent.json: independent memberDigest and blockDigest vectors.
  python3 -I -B tests/contracts/tools/candidate_expected.py run \
      --dblp-run DIR --source-run DIR --identifier-run DIR --config FILE \
      --max-keys-per-subject N --max-key-bytes N --max-inline-block-ids N \
      --max-pairs-total N --max-overflow-subjects N --max-oversize-keys N --label L [--out FILE]
      Derive every block, coverage line, candidate (features and IDs), link, overflow record and
      counter of a candidate run, and the outcome's P2 coverage report, from committed upstream
      run directories, a Hadoop configuration file and the run parameters.
  python3 -I -B tests/contracts/tools/candidate_expected.py compare \
      --expected FILE --candidate-run DIR [--runner-stdout FILE]
      Compare a finished candidate run directory (and LocalCandidateRunner's stdout, for the
      counters) with a run-mode expectation; print every difference; exit 1 if there is one.

Exit status: 0 success; 1 --check difference; 2 usage error or the policy documents are not the
frozen ones; 3 a generator self-check failed; 4 an upstream input failed an integrity check.

INDEPENDENCE. Written only from the frozen step 1 policy documents
  modules/entity-resolution/policy/blocking-key-v1.md      (sha256 3699513d...524ad)
  modules/entity-resolution/policy/candidate-features-v1.md (sha256 6069a14b...200ca)
(hashes from docs/agent-runs/phase-04/phase-4e/09-orchestrator-policy-acceptance.md), the 12 s4
ID preimage field order, the IdHash framing as documented at base (IdHash.scala Scaladoc and
modules/core/src/test/resources/domain/README.md at HEAD b3af390), and, for the upstream record
shapes, modules/hadoop/JOBS.md and the accepted (pre-4E) core goldens. No 4E core file was read.
The script refuses to run if either policy document differs from its frozen hash.

UNICODE. blocking-key-v1 s2 defines the policy by Unicode 13.0 (JDK 17). This interpreter's
unicodedata is recorded in the output. Every code point that this script classifies or normalizes
(every code point of every string given to bt or tokens, in input, NFD and NFC form and every
intermediate form, and every code point of every rootKeyText input) is recorded with its General
Category and the code points of the NFD of the one-code-point string. The comparing harness on
the JDK asserts every recorded value; nothing is filtered here.

Every input in vector mode is synthetic.
"""
import argparse
import hashlib
import json
import os
import sys
import unicodedata

HERE = os.path.dirname(os.path.abspath(__file__))
REPO = os.path.normpath(os.path.join(HERE, "..", "..", ".."))
RES = os.path.join(REPO, "tests", "contracts", "src", "test", "resources", "contracts")
OUT_NAME = "candidate-vectors.independent.json"
GENERATOR = "tests/contracts/tools/candidate_expected.py"

POLICY = "blocking-key-v1"
FEATURES = "candidate-features-v1"
FROZEN = {
    "modules/entity-resolution/policy/blocking-key-v1.md":
        "3699513d86b59a78b605ae6eec165abfd163099119e92b8c90a3384355b524ad",
    "modules/entity-resolution/policy/candidate-features-v1.md":
        "6069a14b01719c09ca5fcf83abf8c6420af2062f6a24033639a33e9f609200ca",
}

# ID framing. Field order from 12 s4 (12:137, 12:156). The mc1 tag is stated in
# next-slice-4e/04:78; the cbk1 tag is stated nowhere (open question OQ-1).
CBK1_TAG = "scholarchain.candidate-block"
MC1_TAG = "scholarchain.match-candidate"
MNT1_TAG = "scholarchain.author-mention"
SCHEME = "v1"


class SelfCheckError(Exception):
    pass


class IntegrityError(Exception):
    pass


def check(cond, msg):
    if not cond:
        raise SelfCheckError(msg)


def u8(s):
    return s.encode("utf-8")


def sort_u8(xs):
    return sorted(xs, key=u8)


def hexcp(cp):
    return "%04X" % cp


# ---------------------------------------------------------------- Unicode recording (BK s2)

class UnicodeLog:
    """Every code point classified or normalized, with the data used for it."""

    def __init__(self):
        self.table = {}
        self.stack = []

    def note(self, s):
        for ch in s:
            cp = ord(ch)
            if cp not in self.table:
                self.table[cp] = (unicodedata.category(ch),
                                  [ord(c) for c in unicodedata.normalize("NFD", ch)])
            for st in self.stack:
                st.add(cp)

    def push(self):
        self.stack.append(set())

    def pop(self):
        return [hexcp(cp) for cp in sorted(self.stack.pop())]

    def dump(self):
        return [{"cp": hexcp(cp), "gc": self.table[cp][0],
                 "nfd": [hexcp(x) for x in self.table[cp][1]]}
                for cp in sorted(self.table)]


U = UnicodeLog()

LETTER_GC = ("Lu", "Ll", "Lt", "Lm", "Lo")


def gc(ch):
    U.note(ch)
    return unicodedata.category(ch)


def char_class(ch):
    c = gc(ch)
    if c in LETTER_GC:
        return "letter"
    if c == "Nd":
        return "digit"
    return "separator"


def is_letter_or_digit(ch):
    return char_class(ch) != "separator"


def is_digit(ch):
    return char_class(ch) == "digit"


APOSTROPHES = ("'", "\u2019", "\u02bc")


def bt(s):
    """BK s2 blocking text transform. Records the input, its NFD and NFC, and every
    intermediate form, so the recorded set contains what the JDK harness derives."""
    U.note(s)
    U.note(unicodedata.normalize("NFD", s))
    U.note(unicodedata.normalize("NFC", s))
    a = "".join(ch for ch in s if ch not in APOSTROPHES)
    d = unicodedata.normalize("NFD", a)
    U.note(d)
    m = "".join(ch for ch in d if gc(ch) != "Mn")
    out = unicodedata.normalize("NFC", m)
    U.note(out)
    return out


def tokens(s):
    """BK s2: maximal non-empty runs of letter and digit code points in bt(s)."""
    out, cur = [], []
    for ch in bt(s):
        if is_letter_or_digit(ch):
            cur.append(ch)
        elif cur:
            out.append("".join(cur))
            cur = []
    if cur:
        out.append("".join(cur))
    return out


def name_tokens(x):
    """BK s3 step 2: tokens(x) without the all-digit tokens."""
    return [t for t in tokens(x) if not all(is_digit(c) for c in t)]


def analyze_name(n):
    """BK s3."""
    b = bt(n)
    commas = b.count(",")
    if commas == 1:
        fam_part, given_part = b.split(",")
        fam_tokens = name_tokens(fam_part)
        given = name_tokens(given_part)
        family = fam_tokens[-1] if fam_tokens else None
    else:
        whole = name_tokens(b)
        if whole:
            family, given = whole[-1], whole[:-1]
        else:
            family, given = None, []
    g1 = given[0] if given else None
    i1 = g1[0] if g1 is not None else None
    return {
        "bt": b,
        "commaCount": commas,
        "nameTokens": name_tokens(b),
        "family": family,
        "given": given,
        "g1": g1,
        "i1": i1,
        "initials": [g[0] for g in given],
    }


STOPWORDS = ["a", "an", "the", "of", "for", "and", "in", "on", "to", "with", "via", "by", "from",
             "at", "toward", "towards", "using"]


def analyze_title(t):
    """BK s4."""
    tt = tokens(t)
    sig = [x for x in tt if x not in STOPWORDS]
    return {
        "bt": bt(t),
        "titleTokens": tt,
        "significant": sig,
        "T": " ".join(tt) if tt else None,
        "S": " ".join(sig[:3]) if sig else None,
        "s1": sig[0] if sig else None,
        "TT": sort_u8(set(tt)),
    }


# ---------------------------------------------------------------- IDs (IdHash scheme v1)

def frame(s):
    b = u8(s)
    return str(len(b)).encode("ascii") + b":" + b + b","


def id_vector(name, prefix, tag, fields):
    pre = b"".join(frame(x) for x in [tag, SCHEME] + list(fields))
    h = hashlib.sha256(pre).hexdigest()
    return {"name": name, "prefix": prefix, "tag": tag, "schemeVersion": SCHEME,
            "fields": list(fields), "preimageHex": pre.hex(), "sha256": h,
            "id": prefix + ":" + h[:32]}


def mnt1(work_id, position, raw_name):
    return id_vector("", "mnt1", MNT1_TAG, [work_id, str(position), raw_name])["id"]


def cbk1_vector(name, kind, family, level, key_text):
    return id_vector(name, "cbk1", CBK1_TAG, [POLICY, kind, family, str(level), key_text])


def mc1_vector(name, kind, left_id, right_id, left_src, right_src):
    return id_vector(name, "mc1", MC1_TAG,
                     [kind, left_id, right_id, left_src["sourceType"], left_src["snapshot"],
                      right_src["sourceType"], right_src["snapshot"], POLICY, FEATURES])


# ---------------------------------------------------------------- corpus

DBLP_SNAP = "dblp-synthetic-4e-2026-11-04"
OA_SNAP = "openalex-synthetic-4e-2026-11-04"
WORK_NAMESPACES = ("doi", "openalex-work")


def src_ref(st, snap, rec):
    return {"sourceType": st, "snapshot": snap, "recordId": rec}


def same_src(a, b):
    return (a["sourceType"], a["snapshot"], a["recordId"]) == (
        b["sourceType"], b["snapshot"], b["recordId"])


def placeholder(prefix, *parts):
    return prefix + ":" + hashlib.sha256(u8("placeholder\u0000" + "\u0000".join(parts))).hexdigest()[:32]


class Corpus:
    """Policy-term inputs: works with inline authors (BK s1), J03 observations, J04 groups and
    conflicts. Group and conflict IDs here are placeholders: the policy reads them as opaque."""

    def __init__(self, name):
        self.name = name
        self.works = []
        self.obs = []
        self.groups = []
        self.conflicts = []
        self._works = None
        self._mentions = None

    def add_work(self, st, rec, title, year, names, raw=None):
        snap = DBLP_SNAP if st == "DBLP" else OA_SNAP
        wid = ("dblp:" if st == "DBLP" else "openalex:") + rec
        authors = []
        for i, n in enumerate(names):
            r = (raw or {}).get(i, n)
            authors.append({"mentionId": mnt1(wid, i, r), "position": i,
                             "normalizedName": n, "rawName": r})
        w = {"workId": wid, "source": src_ref(st, snap, rec), "normalizedTitle": title,
             "year": year, "authors": authors}
        self.works.append(w)
        self._works = None
        return w

    @staticmethod
    def m(w, pos):
        for a in w["authors"]:
            if a["position"] == pos:
                return a
        raise SelfCheckError("no author at position %d" % pos)

    def mid(self, w, pos):
        return self.m(w, pos)["mentionId"]

    def observe(self, ns, value, w, pos=None):
        if pos is None:
            kind, sid = "WORK", w["workId"]
        else:
            kind, sid = "MENTION", self.mid(w, pos)
        self.obs.append({"namespace": ns, "normalizedValue": value, "subjectKind": kind,
                         "subjectId": sid, "source": dict(w["source"])})

    def group(self, ns, value):
        gid = placeholder("eig1", self.name, ns, value)
        self.groups.append({"groupId": gid, "namespace": ns, "normalizedValue": value})
        return gid

    def conflict(self, kind, ns, src, subject_id=None, value=None, record_level=True,
                 oversize=False):
        rec = src["recordId"] if record_level else None
        cid = placeholder("exc1", self.name, kind, ns, src["sourceType"], src["snapshot"],
                          rec or "", subject_id or "", value or "")
        self.conflicts.append({"conflictId": cid, "kind": kind, "namespace": ns,
                               "sourceType": src["sourceType"], "snapshot": src["snapshot"],
                               "recordId": rec, "subjectId": subject_id,
                               "normalizedValue": value, "oversize": oversize})
        return cid

    def index(self):
        if self._works is None:
            self._works = {}
            self._mentions = {}
            for w in self.works:
                if w["workId"] in self._works:
                    raise IntegrityError("duplicate workId " + w["workId"])
                self._works[w["workId"]] = w
                for a in w["authors"]:
                    if a["mentionId"] in self._mentions:
                        raise IntegrityError("duplicate mentionId " + a["mentionId"])
                    self._mentions[a["mentionId"]] = (w, a)
            # BK s6: an observation belongs to its subject and the subject's source.
            for o in self.obs:
                if o["subjectKind"] == "WORK":
                    w = self._works.get(o["subjectId"])
                elif o["subjectKind"] == "MENTION":
                    hit = self._mentions.get(o["subjectId"])
                    w = hit[0] if hit else None
                else:
                    w = None
                if w is None:
                    raise IntegrityError("orphan observation " + json.dumps(o, sort_keys=True))
                if not same_src(w["source"], o["source"]):
                    raise IntegrityError("observation source differs from its subject's: "
                                         + json.dumps(o, sort_keys=True))
            self._obs_by = {}
            for o in self.obs:
                self._obs_by.setdefault((o["subjectKind"], o["subjectId"]), []).append(o)
        return self

    def work(self, wid):
        return self.index()._works[wid]

    def mention(self, mid):
        return self.index()._mentions[mid]

    def obs_of(self, kind, sid):
        return self.index()._obs_by.get((kind, sid), [])

    def subjects(self):
        out = []
        for w in self.works:
            out.append(("WORK", w["workId"]))
            for a in w["authors"]:
                out.append(("MENTION", a["mentionId"]))
        return out

    def subject_source(self, kind, sid):
        if kind == "WORK":
            return self.work(sid)["source"]
        return self.mention(sid)[0]["source"]

    def touch(self, kind, sid):
        """bt every string of the subject's work (a superset of what any key or feature reads)."""
        w = self.work(sid) if kind == "WORK" else self.mention(sid)[0]
        analyze_title(w["normalizedTitle"])
        for a in w["authors"]:
            analyze_name(a["normalizedName"])

    def to_json(self):
        return {"name": self.name, "works": self.works, "observations": self.obs,
                "groups": self.groups, "conflicts": self.conflicts}


# ---------------------------------------------------------------- BK s5, s6 values

def author_at(w, pos):
    for a in w["authors"]:
        if a["position"] == pos:
            return a
    return None


def first_family(w):
    a = author_at(w, 0)
    return analyze_name(a["normalizedName"])["family"] if a is not None else None


def year_text(w):
    return None if w["year"] is None else "%04d" % w["year"]


def co_families(w, m):
    fams = set()
    for a in w["authors"]:
        if a["position"] != m["position"]:
            f = analyze_name(a["normalizedName"])["family"]
            if f is not None:
                fams.add(f)
    return sort_u8(fams)


def ox(ctx, mid):
    return sort_u8({o["normalizedValue"] for o in ctx.obs_of("MENTION", mid)
                    if o["namespace"] == "orcid"})


def oa_author(ctx, mid):
    return sort_u8({o["normalizedValue"] for o in ctx.obs_of("MENTION", mid)
                    if o["namespace"] == "openalex-author"})


def pair_key(p):
    return (u8(p[0]), u8(p[1]))


def wv(ctx, wid):
    return sorted({(o["namespace"], o["normalizedValue"]) for o in ctx.obs_of("WORK", wid)
                   if o["namespace"] in WORK_NAMESPACES}, key=pair_key)


def dx(ctx, wid):
    return sort_u8({o["normalizedValue"] for o in ctx.obs_of("WORK", wid)
                    if o["namespace"] == "doi"})


# ---------------------------------------------------------------- BK s8 keys, s11 outcomes

FAMILIES = {"MENTION": ["R1", "RX", "RW"], "WORK": ["W1", "W2", "W3", "WX"]}
LAST = {"R1": 2, "W1": 2, "W2": 2, "W3": 1, "RX": 0, "RW": 0, "WX": 0}
TAGS = {("R1", 0): "R1", ("R1", 1): "R1F", ("R1", 2): "R1C", ("RX", 0): "RX", ("RW", 0): "RW",
        ("W1", 0): "W1", ("W1", 1): "W1Y", ("W1", 2): "W1YA", ("W2", 0): "W2",
        ("W2", 1): "W2A", ("W2", 2): "W2AY", ("W3", 0): "W3", ("W3", 1): "W3T",
        ("WX", 0): "WX"}


def opt(x):
    return "_" if x is None else x


def key_set(ctx, kind, sid, family, level):
    """K(subject, family, level), BK s8. Sorted under UnsignedUtf8."""
    K = []
    if kind == "MENTION":
        w, m = ctx.mention(sid)
        nm = analyze_name(m["normalizedName"])
        f = nm["family"]
        if family == "R1":
            if f is not None:
                if level == 0:
                    K = ["R1|%s|%s" % (f, opt(nm["i1"]))]
                elif level == 1:
                    K = ["R1F|%s|%s" % (f, opt(nm["g1"]))]
                elif level == 2:
                    K = ["R1C|%s|%s|%s" % (f, opt(nm["g1"]), c) for c in co_families(w, m)]
        elif family == "RX":
            K = ["RX|orcid|" + v for v in ox(ctx, sid)]
        elif family == "RW":
            if f is not None:
                K = ["RW|%s|%s|%s|%s" % (ns, f, opt(nm["i1"]), v)
                     for ns, v in wv(ctx, w["workId"])]
    else:
        w = ctx.work(sid)
        ta = analyze_title(w["normalizedTitle"])
        y, ff = year_text(w), first_family(w)
        if family == "W1":
            if ta["T"] is not None:
                K = [["W1|" + ta["T"],
                      "W1Y|%s|%s" % (ta["T"], opt(y)),
                      "W1YA|%s|%s|%s" % (ta["T"], opt(y), opt(ff))][level]]
        elif family == "W2":
            if ta["S"] is not None:
                K = [["W2|" + ta["S"],
                      "W2A|%s|%s" % (ta["S"], opt(ff)),
                      "W2AY|%s|%s|%s" % (ta["S"], opt(ff), opt(y))][level]]
        elif family == "W3":
            # Level 1 with FF or Y absent is unreachable and not stated by BK s8 (OQ-3):
            # treated as empty here, never as a key with a placeholder.
            if ff is not None and y is not None:
                if level == 0:
                    K = ["W3|%s|%s" % (ff, y)]
                elif ta["s1"] is not None:
                    K = ["W3T|%s|%s|%s" % (ff, y, ta["s1"])]
        elif family == "WX":
            K = ["WX|doi|" + v for v in dx(ctx, sid)]
    return sort_u8(set(K))


def outcome(family, level, K, p):
    """BK s11, in order. Returns (outcome, keyCount); (None, None) is membership."""
    if not K:
        return ("NO_KEY" if level == 0 else "NO_FALLBACK_KEY"), 0
    if family == "R1" and level == 2 and len(K) > p["blockingMaxContextKeysPerMention"]:
        return "CONTEXT_KEY_OVERFLOW", len(K)
    if family != "R1" and len(K) > p["maxKeysPerSubject"]:
        return "TOO_MANY_KEYS", len(K)
    if any(len(u8(k)) > p["maxKeyBytes"] for k in K):
        return "KEY_TOO_LONG", len(K)
    return None, None


def level_rows(ctx, kind, sid, p):
    rows = []
    for fam in FAMILIES[kind]:
        routable = True
        for level in range(LAST[fam] + 1):
            K = key_set(ctx, kind, sid, fam, level)
            for k in K:
                check("\u0000" not in k, "U+0000 in key " + repr(k))
            oc, kc = (None, None) if p is None else outcome(fam, level, K, p)
            row = {"family": fam, "level": level, "keys": K, "keyBytes": [len(u8(k)) for k in K]}
            if p is not None:
                row.update({"routable": routable, "membership": oc is None, "outcome": oc,
                            "keyCount": kc})
                routable = routable and oc is None
            rows.append(row)
    return rows


# ---------------------------------------------------------------- BK s10 rootKeyText

LAYOUTS = {
    ("R1", 0): ["TOKEN", "CP_"], ("R1", 1): ["TOKEN", "TOKEN_"],
    ("R1", 2): ["TOKEN", "TOKEN_", "TOKEN"],
    ("W1", 0): ["TLIST"], ("W1", 1): ["TLIST", "YEAR_"], ("W1", 2): ["TLIST", "YEAR_", "TOKEN_"],
    ("W2", 0): ["S"], ("W2", 1): ["S", "TOKEN_"], ("W2", 2): ["S", "TOKEN_", "YEAR_"],
    ("W3", 0): ["TOKEN", "YEAR"], ("W3", 1): ["TOKEN", "YEAR", "TOKEN"],
}


def is_token(c):
    ok = len(c) > 0
    for ch in c:  # classify every code point, never short-circuit (recording)
        ok = is_letter_or_digit(ch) and ok
    return ok


def is_tlist(c, max_tokens=None):
    parts = c.split(" ")
    ok = all([is_token(x) for x in parts])  # a list, so every part is classified
    if max_tokens is not None and len(parts) > max_tokens:
        ok = False
    return ok


def is_class(c, cls):
    if cls.endswith("_"):
        if c == "_":
            return True
        cls = cls[:-1]
    if cls == "TOKEN":
        return is_token(c)
    if cls == "TLIST":
        return is_tlist(c)
    if cls == "S":
        return is_tlist(c, 3)
    if cls == "CP":
        return len(c) == 1 and is_letter_or_digit(c)
    if cls == "YEAR":
        return len(c) == 4 and all("0" <= ch <= "9" for ch in c)
    raise SelfCheckError("unknown class " + cls)


def root_key_text(family, level, key_text):
    """BK s10. Returns (root or None, reason). The reason is informational only."""
    U.note(key_text)
    # Repair 4E-TEST-CONTRACTS-R1 D1: also the NFD and NFC forms of the input (a superset).
    U.note(unicodedata.normalize("NFD", key_text))
    U.note(unicodedata.normalize("NFC", key_text))
    for ch in key_text:
        gc(ch)
    if family not in LAST:
        return None, "family"
    if not (isinstance(level, int) and 0 <= level <= LAST[family]):
        return None, "level"
    if family in ("RX", "WX"):
        prefix = "RX|orcid|" if family == "RX" else "WX|doi|"
        if not key_text.startswith(prefix):
            return None, "prefix"
        if key_text[len(prefix):] == "":
            return None, "VALUE"
        return key_text, None
    if family == "RW":
        parts = key_text.split("|", 4)
        if len(parts) != 5:
            return None, "count"
        tag, ns, fam, cp, value = parts
        checks = [tag == "RW", ns in WORK_NAMESPACES, is_class(fam, "TOKEN"),
                  is_class(cp, "CP_"), value != ""]
        names = ["tag", "NS", "TOKEN", "CP-or-_", "VALUE"]
        for ok, nm in zip(checks, names):
            if not ok:
                return None, nm
        return key_text, None
    comps = key_text.split("|")  # Python keeps every empty component
    classes = LAYOUTS[(family, level)]
    if len(comps) != 1 + len(classes):
        return None, "count"
    results = [is_class(c, cls) for c, cls in zip(comps[1:], classes)]
    if comps[0] != TAGS[(family, level)]:
        return None, "tag"
    for ok, cls in zip(results, classes):
        if not ok:
            return None, cls
    if level == 0:
        return key_text, None
    if family == "R1":
        g = comps[2]
        return "R1|%s|%s" % (comps[1], "_" if g == "_" else g[0]), None
    if family in ("W1", "W2"):
        return "%s|%s" % (family, comps[1]), None
    return "W3|%s|%s" % (comps[1], comps[2]), None


# ---------------------------------------------------------------- CF features

KINDS = {"COUNT", "FLAG", "DISTANCE"}
ALL_MISSING = ["MISSING_LEFT", "MISSING_RIGHT", "MISSING_BOTH", "PRESENT"]
MENTION_CATALOG = [
    ("affiliation.institutionInter", "COUNT", ["NOT_APPLICABLE"]),
    ("coauthor.keyInter", "COUNT", ALL_MISSING),
    ("coauthor.keyUnion", "COUNT", ALL_MISSING),
    ("exactId.conflictsLeft", "COUNT", ["PRESENT"]),
    ("exactId.conflictsRight", "COUNT", ["PRESENT"]),
    ("exactId.orcidDisjoint", "FLAG", ALL_MISSING),
    ("exactId.orcidShared", "FLAG", ALL_MISSING),
    ("name.familyEditDistance", "DISTANCE", ["NOT_APPLICABLE"] + ALL_MISSING),
    ("name.familyEqual", "FLAG", ALL_MISSING),
    ("name.firstGivenEqual", "FLAG", ["NOT_APPLICABLE"] + ALL_MISSING),
    ("name.foldedEqual", "FLAG", ["PRESENT"]),
    ("name.initialsCompatible", "FLAG", ALL_MISSING),
    ("name.tokenInter", "COUNT", ["PRESENT"]),
    ("name.tokenUnion", "COUNT", ["PRESENT"]),
    ("position.left", "COUNT", ["PRESENT"]),
    ("position.right", "COUNT", ["PRESENT"]),
    ("teamSize.left", "COUNT", ["PRESENT"]),
    ("teamSize.right", "COUNT", ["PRESENT"]),
    ("work.exactIdShared", "FLAG", ALL_MISSING),
    ("work.titleTokenInter", "COUNT", ["PRESENT"]),
    ("work.titleTokenUnion", "COUNT", ["PRESENT"]),
    ("work.yearDistance", "DISTANCE", ALL_MISSING),
]
WORK_CATALOG = [
    ("authors.countLeft", "COUNT", ["PRESENT"]),
    ("authors.countRight", "COUNT", ["PRESENT"]),
    ("authors.firstFamilyEqual", "FLAG", ALL_MISSING),
    ("authors.keyInter", "COUNT", ["PRESENT"]),
    ("authors.keyUnion", "COUNT", ["PRESENT"]),
    ("authors.positionalFamilyEqualCount", "COUNT", ["PRESENT"]),
    ("exactId.conflictsLeft", "COUNT", ["PRESENT"]),
    ("exactId.conflictsRight", "COUNT", ["PRESENT"]),
    ("exactId.doiDisjoint", "FLAG", ALL_MISSING),
    ("exactId.doiShared", "FLAG", ALL_MISSING),
    ("title.foldedEqual", "FLAG", ["PRESENT"]),
    ("title.tokenCountLeft", "COUNT", ["PRESENT"]),
    ("title.tokenCountRight", "COUNT", ["PRESENT"]),
    ("title.tokenInter", "COUNT", ["PRESENT"]),
    ("title.tokenUnion", "COUNT", ["PRESENT"]),
    ("title.tokensEqual", "FLAG", ["PRESENT"]),
    ("venue.equal", "FLAG", ["NOT_APPLICABLE"]),
    ("year.distance", "DISTANCE", ALL_MISSING),
]
CATALOG = {"MENTION": MENTION_CATALOG, "WORK": WORK_CATALOG}
BANNED = ["score", "confidence", "probability", "decision", "accept", "reject", "threshold",
          "same", "identity", "resolved", "link"]


def author_key(n):
    nm = analyze_name(n)
    if nm["family"] is None:
        return None
    return nm["family"] + "|" + opt(nm["i1"])


def conflict_set(ctx, kind, sid):
    """CF s2.7: C(x)."""
    s = ctx.subject_source(kind, sid)
    mine = ctx.obs_of(kind, sid)
    out = set()
    for c in ctx.conflicts:
        k = c["kind"]
        if k == "MULTIPLE_VALUES_ON_SUBJECT":
            if c["subjectId"] == sid and (c["sourceType"], c["snapshot"], c["recordId"]) == (
                    s["sourceType"], s["snapshot"], s["recordId"]):
                out.add(c["conflictId"])
        elif k == "KEY_ON_MULTIPLE_RECORDS_OF_ONE_SNAPSHOT":
            if kind == "WORK" and any(
                    o["namespace"] == c["namespace"] and o["normalizedValue"] == c["normalizedValue"]
                    and o["source"]["sourceType"] == c["sourceType"]
                    and o["source"]["snapshot"] == c["snapshot"] for o in mine):
                out.add(c["conflictId"])
        elif k == "KEY_ON_MULTIPLE_SUBJECTS_OF_ONE_RECORD":
            if kind == "MENTION" and any(
                    o["namespace"] == c["namespace"] and o["normalizedValue"] == c["normalizedValue"]
                    and o["source"]["sourceType"] == c["sourceType"]
                    and o["source"]["snapshot"] == c["snapshot"]
                    and o["source"]["recordId"] == c["recordId"] for o in mine):
                out.add(c["conflictId"])
        else:
            raise SelfCheckError("unknown conflict kind " + k)
    return sort_u8(out)


def carried_values(ctx, kind, sid):
    """CF s6: CV(x)."""
    if kind == "WORK":
        return set(wv(ctx, sid))
    w, _ = ctx.mention(sid)
    cv = set(wv(ctx, w["workId"]))
    cv |= {("orcid", v) for v in ox(ctx, sid)}
    cv |= {("openalex-author", v) for v in oa_author(ctx, sid)}
    return cv


def lev(a, b):
    prev = list(range(len(b) + 1))
    for i, ca in enumerate(a, 1):
        cur = [i]
        for j, cb in enumerate(b, 1):
            cur.append(min(prev[j] + 1, cur[j - 1] + 1, prev[j - 1] + (ca != cb)))
        prev = cur
    return prev[-1]


def missing_status(absent_l, absent_r):
    if absent_l and absent_r:
        return "MISSING_BOTH"
    if absent_l:
        return "MISSING_LEFT"
    if absent_r:
        return "MISSING_RIGHT"
    return None


def feat(name, kind, status, value=None):
    return {"name": name, "kind": kind, "status": status,
            "value": value if status == "PRESENT" else None}


def mention_features(ctx, lid, rid):
    wl, ml = ctx.mention(lid)
    wr, mr = ctx.mention(rid)
    nl, nr = analyze_name(ml["normalizedName"]), analyze_name(mr["normalizedName"])
    tl, tr = analyze_title(wl["normalizedTitle"]), analyze_title(wr["normalizedTitle"])
    out = {}

    def put(name, status, value=None):
        out[name] = (status, value)

    put("affiliation.institutionInter", "NOT_APPLICABLE")
    others_l = [a for a in wl["authors"] if a["position"] != ml["position"]]
    others_r = [a for a in wr["authors"] if a["position"] != mr["position"]]
    ck_l = {k for k in (author_key(a["normalizedName"]) for a in others_l) if k is not None}
    ck_r = {k for k in (author_key(a["normalizedName"]) for a in others_r) if k is not None}
    ms = missing_status(not others_l, not others_r)
    put("coauthor.keyInter", ms or "PRESENT", len(ck_l & ck_r))
    put("coauthor.keyUnion", ms or "PRESENT", len(ck_l | ck_r))
    put("exactId.conflictsLeft", "PRESENT", len(conflict_set(ctx, "MENTION", lid)))
    put("exactId.conflictsRight", "PRESENT", len(conflict_set(ctx, "MENTION", rid)))
    ol, orr = set(ox(ctx, lid)), set(ox(ctx, rid))
    ms = missing_status(not ol, not orr)
    put("exactId.orcidDisjoint", ms or "PRESENT", 1 if not (ol & orr) else 0)
    put("exactId.orcidShared", ms or "PRESENT", 1 if (ol & orr) else 0)
    fl, fr = nl["family"], nr["family"]
    if (fl is not None and len(fl) > 128) or (fr is not None and len(fr) > 128):
        put("name.familyEditDistance", "NOT_APPLICABLE")
    else:
        ms = missing_status(fl is None, fr is None)
        put("name.familyEditDistance", ms or "PRESENT", None if ms else lev(fl, fr))
    ms = missing_status(fl is None, fr is None)
    put("name.familyEqual", ms or "PRESENT", None if ms else int(fl == fr))
    gl, gr = nl["g1"], nr["g1"]
    if (gl is not None and len(gl) == 1) or (gr is not None and len(gr) == 1):
        put("name.firstGivenEqual", "NOT_APPLICABLE")
    else:
        ms = missing_status(gl is None, gr is None)
        put("name.firstGivenEqual", ms or "PRESENT", None if ms else int(gl == gr))
    put("name.foldedEqual", "PRESENT", int(ml["normalizedName"] == mr["normalizedName"]))
    il, ir = nl["initials"], nr["initials"]
    ms = missing_status(not nl["given"], not nr["given"])
    compat = il[:len(ir)] == ir or ir[:len(il)] == il
    put("name.initialsCompatible", ms or "PRESENT", None if ms else int(compat))
    ntl, ntr = set(nl["nameTokens"]), set(nr["nameTokens"])
    put("name.tokenInter", "PRESENT", len(ntl & ntr))
    put("name.tokenUnion", "PRESENT", len(ntl | ntr))
    put("position.left", "PRESENT", ml["position"])
    put("position.right", "PRESENT", mr["position"])
    put("teamSize.left", "PRESENT", len(wl["authors"]))
    put("teamSize.right", "PRESENT", len(wr["authors"]))
    vl, vr = set(wv(ctx, wl["workId"])), set(wv(ctx, wr["workId"]))
    ms = missing_status(not vl, not vr)
    put("work.exactIdShared", ms or "PRESENT", None if ms else int(bool(vl & vr)))
    ttl, ttr = set(tl["TT"]), set(tr["TT"])
    put("work.titleTokenInter", "PRESENT", len(ttl & ttr))
    put("work.titleTokenUnion", "PRESENT", len(ttl | ttr))
    ms = missing_status(wl["year"] is None, wr["year"] is None)
    put("work.yearDistance", ms or "PRESENT", None if ms else abs(wl["year"] - wr["year"]))
    return out


def work_features(ctx, lid, rid):
    wl, wr = ctx.work(lid), ctx.work(rid)
    tl, tr = analyze_title(wl["normalizedTitle"]), analyze_title(wr["normalizedTitle"])
    out = {}

    def put(name, status, value=None):
        out[name] = (status, value)

    put("authors.countLeft", "PRESENT", len(wl["authors"]))
    put("authors.countRight", "PRESENT", len(wr["authors"]))
    fl, fr = first_family(wl), first_family(wr)
    ms = missing_status(fl is None, fr is None)
    put("authors.firstFamilyEqual", ms or "PRESENT", None if ms else int(fl == fr))
    akl = {k for k in (author_key(a["normalizedName"]) for a in wl["authors"]) if k is not None}
    akr = {k for k in (author_key(a["normalizedName"]) for a in wr["authors"]) if k is not None}
    put("authors.keyInter", "PRESENT", len(akl & akr))
    put("authors.keyUnion", "PRESENT", len(akl | akr))
    count = 0
    for p in range(min(len(wl["authors"]), len(wr["authors"]))):
        al, ar = author_at(wl, p), author_at(wr, p)
        if al is None or ar is None:
            continue
        a, b = analyze_name(al["normalizedName"])["family"], analyze_name(ar["normalizedName"])["family"]
        if a is not None and b is not None and a == b:
            count += 1
    put("authors.positionalFamilyEqualCount", "PRESENT", count)
    put("exactId.conflictsLeft", "PRESENT", len(conflict_set(ctx, "WORK", lid)))
    put("exactId.conflictsRight", "PRESENT", len(conflict_set(ctx, "WORK", rid)))
    dl, dr = set(dx(ctx, lid)), set(dx(ctx, rid))
    ms = missing_status(not dl, not dr)
    put("exactId.doiDisjoint", ms or "PRESENT", 1 if not (dl & dr) else 0)
    put("exactId.doiShared", ms or "PRESENT", 1 if (dl & dr) else 0)
    put("title.foldedEqual", "PRESENT", int(wl["normalizedTitle"] == wr["normalizedTitle"]))
    put("title.tokenCountLeft", "PRESENT", len(tl["TT"]))
    put("title.tokenCountRight", "PRESENT", len(tr["TT"]))
    ttl, ttr = set(tl["TT"]), set(tr["TT"])
    put("title.tokenInter", "PRESENT", len(ttl & ttr))
    put("title.tokenUnion", "PRESENT", len(ttl | ttr))
    put("title.tokensEqual", "PRESENT", int(tl["titleTokens"] == tr["titleTokens"]))
    put("venue.equal", "NOT_APPLICABLE")
    ms = missing_status(wl["year"] is None, wr["year"] is None)
    put("year.distance", ms or "PRESENT", None if ms else abs(wl["year"] - wr["year"]))
    return out


def features(ctx, kind, lid, rid):
    raw = mention_features(ctx, lid, rid) if kind == "MENTION" else work_features(ctx, lid, rid)
    out = []
    for name, k, allowed in CATALOG[kind]:
        status, value = raw[name]
        check(status in allowed, "%s status %s not allowed" % (name, status))
        if status == "PRESENT":
            check(isinstance(value, int) and value >= 0, name + " value")
            if k == "FLAG":
                check(value in (0, 1), name + " flag value")
        out.append(feat(name, k, status, value))
    check(len(raw) == len(CATALOG[kind]), "catalog size")
    return out


def order_pair(a, b):
    check(a != b, "self-pair")
    return (a, b) if u8(a) < u8(b) else (b, a)


def candidate_entry(ctx, name, kind, a, b, note=None):
    U.push()
    ctx.touch(kind, a)
    ctx.touch(kind, b)
    lid, rid = order_pair(a, b)
    ls, rs = ctx.subject_source(kind, lid), ctx.subject_source(kind, rid)
    check(ls["sourceType"] != rs["sourceType"], name + ": not cross-source (P1)")
    fs = features(ctx, kind, lid, rid)
    shared = carried_values(ctx, kind, lid) & carried_values(ctx, kind, rid)
    groups = sort_u8({g["groupId"] for g in ctx.groups
                      if (g["namespace"], g["normalizedValue"]) in shared})
    conflicts = sort_u8(set(conflict_set(ctx, kind, lid)) | set(conflict_set(ctx, kind, rid)))
    e = {"name": name, "corpus": ctx.name, "subjectKind": kind, "leftId": lid, "rightId": rid,
         "left": ls, "right": rs, "features": fs, "exactGroupIds": groups,
         "exactConflictIds": conflicts,
         "mc1": mc1_vector(name, kind, lid, rid, ls, rs)}
    if note:
        e["note"] = note
    e["codePoints"] = U.pop()
    return e


# ---------------------------------------------------------------- vector content

DEFAULT_PARAMS = {"maxKeysPerSubject": 16, "maxKeyBytes": 1024,
                  "blockingMaxContextKeysPerMention": 100}

TEXT_CASES = [
    ("apostrophe-u0027", "o'brien"),
    ("apostrophe-u2019", "o\u2019brien"),
    ("apostrophe-u02bc", "o\u02bcbrien"),
    ("precomposed-u-umlaut", "m\u00fcller"),
    ("decomposed-u-umlaut", "mu\u0308ller"),
    ("no-canonical-decomposition", "\u0142 \u00f8 \u00df \u0131"),
    ("spacing-mark-mc-devanagari", "\u0930\u093e\u092e"),
    ("superscript-two-no", "x\u00b2"),
    ("roman-numerals-nl", "\u2163 \u2173 x"),
    ("arabic-indic-digits-nd", "\u0660\u0660\u0660\u0661 a\u0660"),
    ("pipe-underscore-nul", "a|b_c\u0000d"),
    ("trailing-period", "graph databases."),
    ("cjk-no-space", "\u738b\u4f1f"),
    ("cyrillic", "\u0438\u0432\u0430\u043d \u043f\u0435\u0442\u0440\u043e\u0432"),
    ("supplementary-letter", "\U00020000bc smith"),
    ("angstrom-sign-singleton", "\u212b"),
    ("a-ring-precomposed", "\u00c5"),
    ("hangul-syllables", "\ud55c\uad6d\uc5b4"),
    ("hangul-conjoining-jamo", "\u1112\u1161\u11ab"),
    ("greek-tonos", "\u03ac\u03b8\u03b7\u03bd\u03b1"),
    ("titlecase-lt", "\u01c5emal"),
    ("modifier-letter-lm", "\u02b0a"),
    ("fullwidth-digits", "\uff11\uff12\uff13"),
    ("hyphenated", "mary-kate"),
    ("enclosing-mark-me", "a\u20ddb"),
    ("vulgar-fraction-no", "a\u00bdb"),
    ("empty", ""),
    ("only-separators", "???"),
    ("tab-nbsp", "a\tb\u00a0c"),
    ("zero-width-joiner-cf", "a\u200db"),
    ("ideographic-space", "\u738b\u3000\u4f1f"),
    ("composition-exclusion-u0958", "\u0958\u0916"),
    ("case-preserved", "ABC Def"),
    ("digits-only", "0001"),
    ("apostrophe-then-mark", "o'\u0301brien"),
    ("leading-combining-mark", "\u0301abc"),
    ("capital-i-dot-above", "\u0130stanbul"),
    ("vietnamese-stacked-marks", "nguy\u1ec5n"),
    ("arabic-harakat", "\u0645\u064f\u062d\u064e\u0645\u0651\u064e\u062f"),
    ("hebrew-niqqud", "\u05e9\u05b8\u05c1\u05dc\u05d5\u05b9\u05dd"),
    ("devanagari-digit", "\u096b\u096c"),
    ("comma-separated", "smith, john"),
]

NAME_CASES = [
    ("comma-apostrophe-hyphen", "o'brien, mary-kate"),
    ("comma-u2019", "o\u2019brien, mary"),
    ("no-comma-u02bc", "mary o\u02bcbrien"),
    ("precomposed", "j\u00fcrgen m\u00fcller"),
    ("decomposed", "ju\u0308rgen mu\u0308ller"),
    ("homonym-suffix-0001", "wei wang 0001"),
    ("superscript-two", "x\u00b2 y"),
    ("roman-numeral-after-family", "henry \u2173"),
    ("roman-numeral-only", "\u2173"),
    ("arabic-indic-digits", "a\u0660 \u0660\u0660\u0660\u0661"),
    ("arabic-indic-digits-only", "\u0660\u0660\u0660\u0661"),
    ("initials-only", "j. k."),
    ("digits-only-no-letter", "0001"),
    ("no-token", "--"),
    ("family-129-code-points", "jo " + "k" * 129),
    ("family-128-cyrillic", "jo " + "\u0436" * 128),
    ("cjk-no-space", "\u738b\u4f1f"),
    ("cjk-with-space", "\u674e \u5c0f\u9f99"),
    ("cyrillic", "\u0438\u0432\u0430\u043d \u043f\u0435\u0442\u0440\u043e\u0432"),
    ("pipe-underscore-nul", "a|b_c\u0000d"),
    ("comma-empty-given", "smith,"),
    ("comma-empty-family", ", john"),
    ("initial-dot", "j. smith"),
    ("two-commas", "smith, john, jr"),
    ("supplementary-g1", "\U00020000x li"),
    ("comma-diacritics", "m\u00fcller, j\u00fcrgen"),
    ("comma-no-space", "smith ,john"),
    ("comma-digit-family", "0001, john"),
    ("comma-digit-given", "smith, 0001"),
    ("multi-token-family", "de la cruz, maria"),
    ("empty", ""),
    ("hyphen-given", "anna-lena schmidt"),
    ("long-hispanic", "maria del carmen garc\u00eda l\u00f3pez"),
    ("devanagari-mc", "\u0930\u093e\u092e"),
    ("single-token", "zed"),
    ("hangul", "\uae40 \ubbfc\uc218"),
]

TITLE_CASES = [
    ("worked-example", "the art of computer programming"),
    ("stopwords-only", "of the and"),
    ("no-token", "???"),
    ("trailing-period", "graph databases."),
    ("generic", "preface"),
    ("repeated-token", "on the the road"),
    ("digit-token", "2 phase commit protocols for distributed systems"),
    ("uppercase-not-stopword", "The Art"),
    ("all-stopwords-long", "towards toward using via a an"),
    ("truncated", "a survey of graph data"),
    ("repeated-significant", "deep learning deep learning"),
    ("arabic-indic-digits", "\u0660\u0660\u0660\u0661 title"),
    ("pipe-underscore-nul", "x|y_z\u0000w"),
    ("empty", ""),
    ("precomposed-i-diaeresis", "na\u00efve bayes"),
    ("apostrophe-in-title", "syst\u00e8me d'information"),
    ("single-stopword", "on"),
    ("single-token", "graph"),
    ("exactly-three-significant", "graph neural networks"),
    ("cjk", "\u56fe\u6570\u636e\u5e93"),
]


def text_vectors():
    out = []
    for name, s in TEXT_CASES:
        U.push()
        b = bt(s)
        t = tokens(s)
        out.append({"name": name, "input": s, "bt": b, "tokens": t, "codePoints": U.pop()})
    return out


def name_vectors():
    out = []
    for name, s in NAME_CASES:
        U.push()
        nm = analyze_name(s)
        e = {"name": name, "normalizedName": s}
        e.update(nm)
        e["familyCodePoints"] = None if nm["family"] is None else len(nm["family"])
        e["codePoints"] = U.pop()
        out.append(e)
    return out


def title_vectors():
    out = []
    for name, s in TITLE_CASES:
        U.push()
        ta = analyze_title(s)
        e = {"name": name, "normalizedTitle": s}
        e.update(ta)
        e["codePoints"] = U.pop()
        out.append(e)
    return out


def build_keys_corpus():
    c = Corpus("keys")
    taocp = c.add_work("DBLP", "conf/synthetic/Taocp1968", "the art of computer programming", 1968,
                       ["o'brien, mary-kate", "wei wang 0001", "j. smith"])
    c.observe("doi", "10.1000/x|y", taocp)
    c.observe("orcid", "0000-0002-1825-0097", taocp, 0)
    c.add_work("DBLP", "conf/synthetic/NoYear", "graph databases.", None, ["anna schmidt"])
    c.add_work("DBLP", "conf/synthetic/NoAuthors", "preface", 2001, [])
    c.add_work("DBLP", "conf/synthetic/StopNoFamily", "of the and", 2002,
               ["0001", "\u674e \u5c0f\u9f99"])
    c.add_work("DBLP", "conf/synthetic/StopOnly", "of the and", 2003, ["wei wang 0001"])
    c.add_work("DBLP", "conf/synthetic/NoTokens", "???", 2004,
               ["\u738b\u4f1f", "\u674e \u5c0f\u9f99",
                "\u0438\u0432\u0430\u043d \u043f\u0435\u0442\u0440\u043e\u0432"])
    lf = c.add_work("DBLP", "conf/synthetic/LongFamily", "x|y_z\u0000w", 2005,
                    ["jo " + "k" * 129, "a|b_c\u0000d", "\u2173", ", john", "smith,"])
    c.observe("doi", "10.9/k|v|w", lf)
    c.observe("orcid", "0000-0001-5109-3700", lf, 2)
    oa1 = c.add_work("OPENALEX", "W9200000001", "the art of computer programming", 1969,
                     ["mary o\u2019brien", "w. wang", "smith j"])
    c.observe("doi", "10.1000/x|y", oa1)
    c.observe("openalex-work", "W9200000001", oa1)
    c.observe("orcid", "0000-0002-1825-0097", oa1, 0)
    c.observe("orcid", "0000-0001-5109-3700", oa1, 0)
    c.observe("openalex-author", "A9200000001", oa1, 0)
    c.add_work("OPENALEX", "W9200000002", "graph databases", 2020,
               ["mu\u0308ller, ju\u0308rgen", "o\u02bcbrien mary"])
    oa3 = c.add_work("OPENALEX", "W9200000003", "\u56fe\u6570\u636e\u5e93", 2021,
                     ["\U00020000x li"])
    c.observe("doi", "10.3/a", oa3)
    c.observe("doi", "10.3/b", oa3)
    team = c.add_work("DBLP", "conf/synthetic/BigTeam2010", "collaboration at scale", 2010,
                      ["ann lee", "bob kim", "cat lee", "dan park", "eve", "0002", "fay kim"])
    return c, taocp, oa1, team


def build_feature_corpus():
    c = Corpus("features")
    # The rawName of the left mention of the CF s9 example is chosen so that, under PairOrder,
    # the DBLP mention is on the left as the policy example states (rawName is not a policy input).
    fo1_names = ["anna schmidt", "j. muller", "bo li"]
    fo1_mid = mnt1("openalex:W9100000001", 1, "j. muller")
    raw0 = "j\u00fcrgen m\u00fcller"
    k = 0
    while not (u8(mnt1("dblp:conf/synthetic/Survey2019", 0, raw0)) < u8(fo1_mid)):
        k += 1
        raw0 = "J\u00fcrgen M\u00fcller %04d" % k
    fd1 = c.add_work("DBLP", "conf/synthetic/Survey2019", "a survey of graph databases", 2019,
                     ["j\u00fcrgen m\u00fcller", "anna schmidt"], raw={0: raw0})
    c.observe("doi", "10.1/abc", fd1)
    fo1 = c.add_work("OPENALEX", "W9100000001", "a survey of graph databases.", 2020, fo1_names)
    c.observe("doi", "10.1/abc", fo1)
    c.observe("openalex-work", "W9100000001", fo1)
    c.group("doi", "10.1/abc")

    fd2 = c.add_work("DBLP", "conf/synthetic/Solo", "preface", None, ["zed"])
    c.observe("orcid", "0000-0002-1825-0097", fd2, 0)
    fo2 = c.add_work("OPENALEX", "W9100000002", "preface", None, [", john"])
    c.observe("orcid", "0000-0002-1825-0097", fo2, 0)
    c.observe("openalex-author", "A9100000002", fo2, 0)
    c.observe("openalex-author", "A9100000099", fo2, 0)
    c.group("orcid", "0000-0002-1825-0097")
    c.conflict("MULTIPLE_VALUES_ON_SUBJECT", "openalex-author", fo2["source"],
               subject_id=c.mid(fo2, 0))

    fd3 = c.add_work("DBLP", "conf/synthetic/NoFamily2020", "deep learning deep learning", 2020,
                     ["0001", "maria garcia", "jo " + "k" * 129])
    c.observe("doi", "10.5/one", fd3)
    c.observe("doi", "10.5/two", fd3)
    c.conflict("MULTIPLE_VALUES_ON_SUBJECT", "doi", fd3["source"], subject_id=fd3["workId"],
               oversize=True)

    fd4 = c.add_work("DBLP", "conf/synthetic/Empty2021", "???", 2021, [])
    fo4 = c.add_work("OPENALEX", "W9100000004", "???", None, [])
    c.observe("openalex-work", "W9100000004", fo4)

    fd5 = c.add_work("DBLP", "conf/synthetic/Road2022", "on the the road", 2022,
                     ["j. k. rowling", "ana li"])
    c.observe("doi", "10.7/road", fd5)
    c.observe("orcid", "0000-0001-5109-3700", fd5, 0)
    c.observe("orcid", "0000-0001-5109-3700", fd5, 1)
    fd6 = c.add_work("DBLP", "conf/synthetic/Road2022b", "on the road again", 2022, ["ana li"])
    c.observe("doi", "10.7/road", fd6)
    fo5 = c.add_work("OPENALEX", "W9100000005", "on the road", 2023, ["jo rowling", "ana li"])
    c.observe("doi", "10.7/road", fo5)
    c.observe("openalex-work", "W9100000005", fo5)
    c.observe("orcid", "0000-0003-1415-9269", fo5, 0)  # R1 D2: checksum-valid
    c.group("doi", "10.7/road")
    c.group("orcid", "0000-0001-5109-3700")
    c.conflict("KEY_ON_MULTIPLE_RECORDS_OF_ONE_SNAPSHOT", "doi", fd5["source"],
               value="10.7/road", record_level=False, oversize=True)
    c.conflict("KEY_ON_MULTIPLE_SUBJECTS_OF_ONE_RECORD", "orcid", fd5["source"],
               value="0000-0001-5109-3700")

    fo3 = c.add_work("OPENALEX", "W9100000003", "of the and", 2021,
                     ["q", "maria garc\u00eda", "jo " + "\u0436" * 128])
    fd7 = c.add_work("DBLP", "conf/synthetic/Cyr2021", "graph", 2021, ["jo " + "\u0436" * 127 + "\u0437", "q"])
    return c, dict(fd1=fd1, fd2=fd2, fd3=fd3, fd4=fd4, fd5=fd5, fd6=fd6, fd7=fd7,
                   fo1=fo1, fo2=fo2, fo3=fo3, fo4=fo4, fo5=fo5)


def keyset_entry(ctx, name, category, kind, sid, params, note=None):
    U.push()
    ctx.touch(kind, sid)
    e = {"name": name, "category": category, "corpus": ctx.name, "subjectKind": kind,
         "subjectId": sid, "source": ctx.subject_source(kind, sid), "params": dict(params),
         "levels": level_rows(ctx, kind, sid, params)}
    if note:
        e["note"] = note
    e["codePoints"] = U.pop()
    return e


def rkt_entry(name, category, family, level, key_text, expect=None):
    U.push()
    root, reason = root_key_text(family, level, key_text)
    if expect is not None:
        check(root == expect[0], "rootKeyText %s: got %r want %r" % (name, root, expect[0]))
    return {"name": name, "category": category, "family": family, "level": level,
            "keyText": key_text, "root": root, "noValueReason": reason, "codePoints": U.pop()}


# BK s17 rootKeyText examples, with the expected result.
RKT_POLICY = [
    ("bk17-r1c", "R1", 2, "R1C|obrien|mary|smith", "R1|obrien|m"),
    ("bk17-r1f-placeholder", "R1", 1, "R1F|smith|_", "R1|smith|_"),
    ("bk17-w2ay", "W2", 2, "W2AY|art computer programming|obrien|1968", "W2|art computer programming"),
    ("bk17-w3t", "W3", 1, "W3T|obrien|1968|art", "W3|obrien|1968"),
    ("bk17-rw-pipe-value", "RW", 0, "RW|doi|obrien|m|10.1000/x|y", "RW|doi|obrien|m|10.1000/x|y"),
    ("bk17-f2-digits-family", "R1", 1, "R1F|0001|_", "R1|0001|_"),
    ("bk17-f2-stopword-s1", "W3", 1, "W3T|smith|2019|the", "W3|smith|2019"),
    ("bk17-f2-s-four-tokens", "W2", 1, "W2A|a b c d|smith", None),
    ("bk17-f2-precomposed", "W1", 1, "W1Y|m\u00fcller|2019", "W1|m\u00fcller"),
    ("bk17-f2-decomposed", "W1", 1, "W1Y|mu\u0308ller|2019", None),
    ("bk17-f2-year-range", "W1", 1, "W1Y|x|0999", "W1|x"),
    ("bk17-f2-rx-grammar", "RX", 0, "RX|orcid|abc", "RX|orcid|abc"),
    ("bk17-wrong-tag", "R1", 1, "R1|obrien|m", None),
    ("bk17-level-above-last", "W3", 2, "W3T|obrien|1968|art", None),
    ("bk17-cp-two", "R1", 0, "R1|obrien|mo", None),
    ("bk17-r1f-four", "R1", 1, "R1F|obrien|mary|x", None),
    ("bk17-double-space", "W1", 0, "W1|the  art", None),
    ("bk17-w1y-four", "W1", 1, "W1Y|the art|_|_", None),
    ("bk17-rx-empty-value", "RX", 0, "RX|orcid|", None),
    ("bk17-rw-orcid-ns", "RW", 0, "RW|orcid|obrien|m|v", None),
    ("bk17-family-placeholder", "R1", 1, "R1F|_|mary", None),
    ("bk17-trailing-empties", "R1", 1, "R1F|a|b||", None),
    ("bk17-w1-trailing-empty", "W1", 0, "W1|x|", None),
]

RKT_EXTRA = [
    ("r1-cp-supplementary", "R1", 0, "R1|li|\U00020000", "R1|li|\U00020000"),
    ("r1f-supplementary-g1", "R1", 1, "R1F|li|\U00020000x", "R1|li|\U00020000"),
    ("r1c-supplementary-g1", "R1", 2, "R1C|li|\U00020000x|wang", "R1|li|\U00020000"),
    ("r1c-placeholder-g1", "R1", 2, "R1C|smith|_|wang", "R1|smith|_"),
    ("r1c-placeholder-cofamily", "R1", 2, "R1C|smith|john|_", None),
    ("r1-cp-digit", "R1", 0, "R1|x|5", "R1|x|5"),
    ("r1-cp-separator", "R1", 0, "R1|x|-", None),
    ("r1-empty-token", "R1", 0, "R1||_", None),
    ("r1-token-with-mc", "R1", 0, "R1|\u0930\u093e\u092e|_", None),
    ("r1-token-with-mn", "R1", 0, "R1|mu\u0308ller|_", None),
    ("r1-cjk", "R1", 0, "R1|\u738b\u4f1f|_", "R1|\u738b\u4f1f|_"),
    ("r1-cyrillic-r1f", "R1", 1, "R1F|\u043f\u0435\u0442\u0440\u043e\u0432|\u0438\u0432\u0430\u043d",
     "R1|\u043f\u0435\u0442\u0440\u043e\u0432|\u0438"),
    ("r1-level-negative", "R1", -1, "R1|x|_", None),
    ("r1-level-three", "R1", 3, "R1C|x|_|y", None),
    ("unknown-family", "R2", 0, "R2|x|_", None),
    ("r1-leading-empty", "R1", 0, "|R1|x|_", None),
    ("r1-lowercase-tag", "R1", 0, "r1|x|_", None),
    ("r1-nul-in-token", "R1", 0, "R1|a\u0000b|_", None),
    ("w1-leading-space", "W1", 0, "W1| art", None),
    ("w1-trailing-space", "W1", 0, "W1|art ", None),
    ("w1-empty", "W1", 0, "W1|", None),
    ("w1-tab-separator", "W1", 0, "W1|a\tb", None),
    ("w1y-placeholder-year", "W1", 1, "W1Y|graph databases|_", "W1|graph databases"),
    ("w1y-arabic-indic-year", "W1", 1, "W1Y|x|\u0661\u0669\u0666\u0668", None),
    ("w1y-five-digit-year", "W1", 1, "W1Y|x|19680", None),
    ("w1ya-all-placeholders", "W1", 2, "W1YA|preface|_|_", "W1|preface"),
    ("w1ya-token-ff", "W1", 2, "W1YA|preface|2001|smith", "W1|preface"),
    ("w1ya-two-token-ff", "W1", 2, "W1YA|preface|2001|de la", None),
    ("w2-three-tokens", "W2", 0, "W2|a b c", "W2|a b c"),
    ("w2-four-tokens", "W2", 0, "W2|a b c d", None),
    ("w2a-placeholder", "W2", 1, "W2A|graph databases|_", "W2|graph databases"),
    ("w2ay-year-placeholder", "W2", 2, "W2AY|graph|smith|_", "W2|graph"),
    ("w2ay-year-in-ff-slot", "W2", 2, "W2AY|graph|_|smith", None),
    ("w3-year-placeholder", "W3", 0, "W3|smith|_", None),
    ("w3t-s1-placeholder", "W3", 1, "W3T|smith|2019|_", None),
    ("w3t-digit-s1", "W3", 1, "W3T|smith|2019|2", "W3|smith|2019"),
    ("w3-level-zero-ok", "W3", 0, "W3|\u738b\u4f1f|2004", "W3|\u738b\u4f1f|2004"),
    ("rx-wrong-namespace", "RX", 0, "RX|doi|10.1/x", None),
    ("rx-level-one", "RX", 1, "RX|orcid|abc", None),
    ("rx-pipe-value", "RX", 0, "RX|orcid|a|b", "RX|orcid|a|b"),
    ("wx-ok-pipe-value", "WX", 0, "WX|doi|10.1000/x|y", "WX|doi|10.1000/x|y"),
    ("wx-orcid-namespace", "WX", 0, "WX|orcid|x", None),
    ("wx-empty-value", "WX", 0, "WX|doi|", None),
    ("wx-tag-only", "WX", 0, "WX|doi", None),
    ("rw-openalex-work", "RW", 0, "RW|openalex-work|smith|j|W9200000001", "RW|openalex-work|smith|j|W9200000001"),
    ("rw-three-pipes", "RW", 0, "RW|doi|smith|j", None),
    ("rw-empty-value", "RW", 0, "RW|doi|smith|j|", None),
    ("rw-placeholder-i1", "RW", 0, "RW|doi|smith|_|v", "RW|doi|smith|_|v"),
    ("rw-family-placeholder", "RW", 0, "RW|doi|_|j|v", None),
    ("rw-cp-two", "RW", 0, "RW|doi|smith|jo|v", None),
    ("rw-wrong-tag", "RW", 0, "RX|doi|smith|j|v", None),
    ("rw-value-only-pipes", "RW", 0, "RW|doi|smith|j|||", "RW|doi|smith|j|||"),
]


def build_vectors():
    U.table.clear()
    out = {}
    # Catalog and vocabulary self-checks (CF s1, s8).
    for kind, cat in CATALOG.items():
        names = [n for n, _, _ in cat]
        check(names == sorted(names, key=u8) and len(set(names)) == len(names), kind + " order")
        for n, k, _ in cat:
            check(k in KINDS, n)
            for word in BANNED:
                check(word not in n.lower(), "banned word in " + n)
    check(len(MENTION_CATALOG) == 22 and len(WORK_CATALOG) == 18, "catalog sizes")

    out["text"] = text_vectors()
    out["names"] = name_vectors()
    out["titles"] = title_vectors()

    kc, taocp, oa1, team = build_keys_corpus()
    fc, fw = build_feature_corpus()
    kc.index()
    fc.index()

    # ---- key sets: every subject of the keys corpus under default parameters
    keysets = []
    for kind, sid in kc.subjects():
        keysets.append(keyset_entry(kc, "default-%s-%s" % (kind.lower(), sid), "keys-default",
                                    kind, sid, DEFAULT_PARAMS))
    for kind, sid in fc.subjects():
        keysets.append(keyset_entry(fc, "default-%s-%s" % (kind.lower(), sid), "keys-default",
                                    kind, sid, DEFAULT_PARAMS))

    # BK s17 table self-check.
    m = kc.mid(taocp, 0)
    want = {
        ("R1", 0): ["R1|obrien|m"], ("R1", 1): ["R1F|obrien|mary"],
        ("R1", 2): ["R1C|obrien|mary|smith", "R1C|obrien|mary|wang"],
        ("RX", 0): ["RX|orcid|0000-0002-1825-0097"], ("RW", 0): ["RW|doi|obrien|m|10.1000/x|y"],
        ("W1", 0): ["W1|the art of computer programming"],
        ("W1", 1): ["W1Y|the art of computer programming|1968"],
        ("W1", 2): ["W1YA|the art of computer programming|1968|obrien"],
        ("W2", 0): ["W2|art computer programming"], ("W2", 1): ["W2A|art computer programming|obrien"],
        ("W2", 2): ["W2AY|art computer programming|obrien|1968"],
        ("W3", 0): ["W3|obrien|1968"], ("W3", 1): ["W3T|obrien|1968|art"],
        ("WX", 0): ["WX|doi|10.1000/x|y"],
    }
    for (fam, level), keys in want.items():
        kind, sid = ("MENTION", m) if fam in FAMILIES["MENTION"] else ("WORK", taocp["workId"])
        got = key_set(kc, kind, sid, fam, level)
        check(got == keys, "BK s17 %s/%d: %r" % (fam, level, got))
    check(len(u8("R1|obrien|m")) == 11 and len(u8("W1|the art of computer programming")) == 34,
          "BK s17 byte lengths")

    # ---- outcome vectors with explicit parameters
    def ks(name, kind, sid, params, note=None, corpus=kc):
        keysets.append(keyset_entry(corpus, name, "outcomes", kind, sid, params, note))
        return keysets[-1]

    def row(e, fam, level):
        return next(r for r in e["levels"] if r["family"] == fam and r["level"] == level)

    e = ks("bk17-context-cap-1", "MENTION", m, dict(DEFAULT_PARAMS, blockingMaxContextKeysPerMention=1))
    check((row(e, "R1", 2)["outcome"], row(e, "R1", 2)["keyCount"]) == ("CONTEXT_KEY_OVERFLOW", 2), "BK s17 ctx")
    e = ks("bk17-max-key-bytes-20", "WORK", taocp["workId"], dict(DEFAULT_PARAMS, maxKeyBytes=20))
    check((row(e, "W1", 0)["outcome"], row(e, "W1", 0)["keyCount"]) == ("KEY_TOO_LONG", 1), "BK s17 20")
    e = ks("bk17-max-key-bytes-34", "WORK", taocp["workId"], dict(DEFAULT_PARAMS, maxKeyBytes=34))
    check(row(e, "W1", 0)["membership"], "BK s17 34")

    lead = kc.mid(team, 0)
    cof = key_set(kc, "MENTION", lead, "R1", 2)
    check(len(cof) == 4, "team coFamilies %r" % cof)
    e = ks("context-cap-exactly-at", "MENTION", lead, dict(DEFAULT_PARAMS, blockingMaxContextKeysPerMention=4))
    check(row(e, "R1", 2)["membership"], "ctx at")
    e = ks("context-cap-one-above", "MENTION", lead, dict(DEFAULT_PARAMS, blockingMaxContextKeysPerMention=3))
    check(row(e, "R1", 2)["outcome"] == "CONTEXT_KEY_OVERFLOW" and row(e, "R1", 2)["keyCount"] == 4, "ctx above")
    e = ks("r1c-ignores-max-keys-per-subject", "MENTION", lead,
           dict(DEFAULT_PARAMS, maxKeysPerSubject=1, blockingMaxContextKeysPerMention=4),
           "maxKeysPerSubject does not apply to R1 (BK s11 step 3)")
    check(row(e, "R1", 2)["membership"], "R1C exempt")
    longest = max(len(u8(k)) for k in cof)
    e = ks("r1c-one-key-too-long-withholds-all", "MENTION", lead,
           dict(DEFAULT_PARAMS, maxKeyBytes=longest - 1, blockingMaxContextKeysPerMention=4))
    check(row(e, "R1", 2)["outcome"] == "KEY_TOO_LONG" and row(e, "R1", 2)["keyCount"] == 4, "mixed R1C")
    e = ks("precedence-context-over-key-too-long", "MENTION", lead,
           dict(DEFAULT_PARAMS, maxKeyBytes=1, blockingMaxContextKeysPerMention=3))
    check(row(e, "R1", 2)["outcome"] == "CONTEXT_KEY_OVERFLOW", "precedence ctx")
    oa1m = kc.mid(oa1, 0)
    e = ks("rx-too-many-keys", "MENTION", oa1m, dict(DEFAULT_PARAMS, maxKeysPerSubject=1))
    check(row(e, "RX", 0)["outcome"] == "TOO_MANY_KEYS" and row(e, "RX", 0)["keyCount"] == 2, "RX tmk")
    check(row(e, "RW", 0)["outcome"] == "TOO_MANY_KEYS" and row(e, "RW", 0)["keyCount"] == 2, "RW tmk")
    e = ks("rx-rw-exactly-at-max-keys", "MENTION", oa1m, dict(DEFAULT_PARAMS, maxKeysPerSubject=2))
    check(row(e, "RX", 0)["membership"] and row(e, "RW", 0)["membership"], "RX at")
    e = ks("precedence-too-many-over-key-too-long", "MENTION", oa1m,
           dict(DEFAULT_PARAMS, maxKeysPerSubject=1, maxKeyBytes=1))
    check(row(e, "RX", 0)["outcome"] == "TOO_MANY_KEYS", "precedence tmk")
    oa3 = kc.works[[w["workId"] for w in kc.works].index("openalex:W9200000003")]
    e = ks("wx-too-many-keys", "WORK", oa3["workId"], dict(DEFAULT_PARAMS, maxKeysPerSubject=1))
    check(row(e, "WX", 0)["outcome"] == "TOO_MANY_KEYS", "WX tmk")
    e = ks("wx-exactly-at-max-keys", "WORK", oa3["workId"], dict(DEFAULT_PARAMS, maxKeysPerSubject=2))
    check(row(e, "WX", 0)["membership"], "WX at")
    for w in (taocp, oa1):
        ks("max-keys-per-subject-zero-%s" % w["workId"], "WORK", w["workId"],
           dict(DEFAULT_PARAMS, maxKeysPerSubject=0),
           "maxKeysPerSubject = 0 reaches TOO_MANY_KEYS on every single-key W level; whether 0 is "
           "an admissible run parameter is open question OQ-2")
    for mid in (m, oa1m):
        ks("max-keys-per-subject-zero-%s" % mid, "MENTION", mid,
           dict(DEFAULT_PARAMS, maxKeysPerSubject=0),
           "R1 is exempt from TOO_MANY_KEYS at every level; OQ-2")
    # KEY_TOO_LONG at every level: for each (family, level) with keys, one below and one at the
    # longest key's byte length.
    for kind, sid in [("WORK", taocp["workId"]), ("MENTION", m)]:
        for r in level_rows(kc, kind, sid, None):
            if not r["keys"]:
                continue
            L = max(r["keyBytes"])
            for mkb, tag in ((L - 1, "below"), (L, "equal")):
                p = dict(DEFAULT_PARAMS, maxKeyBytes=mkb)
                e = ks("key-bytes-%s-%s-%d-%s-%s" % (tag, r["family"], r["level"], kind.lower(), sid),
                       kind, sid, p)
                got = row(e, r["family"], r["level"])
                if tag == "below":
                    check(got["outcome"] == "KEY_TOO_LONG" and got["keyCount"] == len(r["keys"]),
                          "ktl sweep")
                else:
                    check(got["membership"], "ktl equal")
    out["keySets"] = keysets

    # ---- rootKeyText
    rkt = []
    for name, fam, level, text, root in RKT_POLICY:
        rkt.append(rkt_entry(name, "rootKeyText-policy-example", fam, level, text, (root,)))
    for name, fam, level, text, root in RKT_EXTRA:
        rkt.append(rkt_entry(name, "rootKeyText-edge", fam, level, text, (root,)))
    seen = set((r["family"], r["level"], r["keyText"]) for r in rkt)
    for e in keysets:
        if e["category"] != "keys-default":
            continue
        corpus = kc if e["corpus"] == "keys" else fc
        l0 = {r["family"]: r["keys"] for r in e["levels"] if r["level"] == 0}
        for r in e["levels"]:
            for k in r["keys"]:
                t = (r["family"], r["level"], k)
                if t in seen:
                    continue
                seen.add(t)
                x = rkt_entry("derived-%s-%d-%d" % (r["family"], r["level"], len(rkt)),
                              "rootKeyText-derived", r["family"], r["level"], k)
                if r["family"] in ("RX", "RW", "WX"):
                    check(x["root"] == k, "rkt id family")
                else:
                    check(x["root"] in l0[r["family"]], "rkt %r -> %r not in %r" % (k, x["root"], l0[r["family"]]))
                rkt.append(x)
    out["rootKeyText"] = rkt

    # ---- candidate features
    f = fw
    M = "MENTION"
    pairs = [
        ("cf9-worked-example-mentions", M, fc.mid(f["fd1"], 0), fc.mid(f["fo1"], 1)),
        ("solo-vs-solo", M, fc.mid(f["fd2"], 0), fc.mid(f["fo2"], 0)),
        ("no-family-vs-comma-empty-family", M, fc.mid(f["fd3"], 0), fc.mid(f["fo2"], 0)),
        ("family-129-vs-initial", M, fc.mid(f["fd3"], 2), fc.mid(f["fo1"], 1)),
        ("family-129-vs-no-family", M, fc.mid(f["fd3"], 2), fc.mid(f["fo2"], 0)),
        ("given-equal-diacritics", M, fc.mid(f["fd3"], 1), fc.mid(f["fo3"], 1)),
        ("initials-prefix", M, fc.mid(f["fd5"], 0), fc.mid(f["fo5"], 0)),
        ("initials-incompatible", M, fc.mid(f["fd5"], 1), fc.mid(f["fo3"], 1)),
        ("same-name-shared-doi", M, fc.mid(f["fd5"], 1), fc.mid(f["fo5"], 1)),
        ("solo-left-vs-team", M, fc.mid(f["fd2"], 0), fc.mid(f["fo1"], 0)),
        ("team-vs-solo", M, fc.mid(f["fd1"], 1), fc.mid(f["fo2"], 0)),
        ("orcid-only-one-side-a", M, fc.mid(f["fd2"], 0), fc.mid(f["fo5"], 1)),
        ("orcid-only-one-side-b", M, fc.mid(f["fd1"], 1), fc.mid(f["fo5"], 0)),
        ("no-family-vs-family", M, fc.mid(f["fd3"], 0), fc.mid(f["fo5"], 1)),
        ("family-vs-no-family", M, fc.mid(f["fd1"], 0), fc.mid(f["fo2"], 0)),
        ("no-g1-vs-g1", M, fc.mid(f["fd2"], 0), fc.mid(f["fo3"], 1)),
        ("g1-vs-no-g1", M, fc.mid(f["fd3"], 1), fc.mid(f["fo3"], 0)),
        ("no-given-both", M, fc.mid(f["fd2"], 0), fc.mid(f["fo3"], 0)),
        ("family-128-measured", M, fc.mid(f["fd7"], 0), fc.mid(f["fo3"], 2)),
        ("q-vs-q", M, fc.mid(f["fd7"], 1), fc.mid(f["fo3"], 0)),
        ("work-ids-missing-right", M, fc.mid(f["fd1"], 1), fc.mid(f["fo3"], 1)),
        ("work-ids-missing-left", M, fc.mid(f["fd3"], 1), fc.mid(f["fo1"], 0)),
        ("year-missing-a", M, fc.mid(f["fd2"], 0), fc.mid(f["fo5"], 0)),
        ("year-missing-b", M, fc.mid(f["fd5"], 1), fc.mid(f["fo2"], 0)),
        ("m-conflict-side", M, fc.mid(f["fd5"], 0), fc.mid(f["fo2"], 0)),
        ("cf9-worked-example-works", "WORK", f["fd1"]["workId"], f["fo1"]["workId"]),
        ("works-no-year-no-doi", "WORK", f["fd2"]["workId"], f["fo2"]["workId"]),
        ("works-ff-missing-left-doi-disjoint", "WORK", f["fd3"]["workId"], f["fo1"]["workId"]),
        ("works-no-authors-both", "WORK", f["fd4"]["workId"], f["fo4"]["workId"]),
        ("works-repeat-token-shared-doi", "WORK", f["fd5"]["workId"], f["fo5"]["workId"]),
        ("works-missing-left", "WORK", f["fd2"]["workId"], f["fo1"]["workId"]),
        ("works-missing-right", "WORK", f["fd1"]["workId"], f["fo2"]["workId"]),
        ("works-k-conflict", "WORK", f["fd6"]["workId"], f["fo5"]["workId"]),
        ("works-positional", "WORK", f["fd7"]["workId"], f["fo3"]["workId"]),
        ("works-no-authors-vs-team", "WORK", f["fd4"]["workId"], f["fo3"]["workId"]),
    ]
    cands = [candidate_entry(fc, name, kind, a, b) for name, kind, a, b in pairs]
    out["candidates"] = cands

    # CF s9 self-check.
    ex = cands[0]
    check(ex["leftId"] == fc.mid(f["fd1"], 0), "CF s9 left side")
    want9 = {"affiliation.institutionInter": ("NOT_APPLICABLE", None),
             "coauthor.keyInter": ("PRESENT", 1), "coauthor.keyUnion": ("PRESENT", 2),
             "exactId.conflictsLeft": ("PRESENT", 0), "exactId.conflictsRight": ("PRESENT", 0),
             "exactId.orcidDisjoint": ("MISSING_BOTH", None),
             "exactId.orcidShared": ("MISSING_BOTH", None),
             "name.familyEditDistance": ("PRESENT", 0), "name.familyEqual": ("PRESENT", 1),
             "name.firstGivenEqual": ("NOT_APPLICABLE", None), "name.foldedEqual": ("PRESENT", 0),
             "name.initialsCompatible": ("PRESENT", 1), "name.tokenInter": ("PRESENT", 1),
             "name.tokenUnion": ("PRESENT", 3), "position.left": ("PRESENT", 0),
             "position.right": ("PRESENT", 1), "teamSize.left": ("PRESENT", 2),
             "teamSize.right": ("PRESENT", 3), "work.exactIdShared": ("PRESENT", 1),
             "work.titleTokenInter": ("PRESENT", 5), "work.titleTokenUnion": ("PRESENT", 5),
             "work.yearDistance": ("PRESENT", 1)}
    check({x["name"]: (x["status"], x["value"]) for x in ex["features"]} == want9, "CF s9 mention table")
    exw = {x["name"]: (x["status"], x["value"]) for x in cands[25]["features"]}
    for k, v in {"authors.keyInter": 2, "authors.keyUnion": 3, "authors.positionalFamilyEqualCount": 0,
                 "authors.firstFamilyEqual": 0, "title.foldedEqual": 0, "title.tokensEqual": 1,
                 "title.tokenInter": 5, "title.tokenUnion": 5, "year.distance": 1,
                 "exactId.doiShared": 1, "exactId.doiDisjoint": 0}.items():
        check(exw[k] == ("PRESENT", v), "CF s9 work " + k)

    # ---- IDs
    ids = []
    seen_tags = set()
    for e in keysets:
        if e["category"] != "keys-default":
            continue
        for r in e["levels"]:
            for k in r["keys"]:
                tag = TAGS[(r["family"], r["level"])]
                special = ("|" in k.split("|", 4 if r["family"] == "RW" else 2)[-1]
                           and r["family"] in ("RW", "WX")) or any(ord(ch) > 0x7F for ch in k)
                if tag in seen_tags and not special:
                    continue
                seen_tags.add(tag)
                v = cbk1_vector("cbk1-%s-%d-%d" % (r["family"], r["level"], len(ids)),
                                e["subjectKind"], r["family"], r["level"], k)
                if r["level"] > 0:
                    root, _ = root_key_text(r["family"], r["level"], k)
                    v["rootBlockId"] = cbk1_vector("root", e["subjectKind"], r["family"], 0, root)
                ids.append(v)
    check(seen_tags == set(TAGS.values()), "cbk1 covers every level tag")
    ids.append(cbk1_vector("cbk1-bk17-w1", "WORK", "W1", 0, "W1|the art of computer programming"))
    ids.append(cbk1_vector("cbk1-bk17-r1c-root", "MENTION", "R1", 0, "R1|obrien|m"))
    for c in cands:
        ids.append(c["mc1"])
    out["ids"] = ids

    # ---- coverage self-checks
    seen_status = set()
    for c in cands:
        for x in c["features"]:
            seen_status.add((c["subjectKind"], x["name"], x["status"]))
    missing = [(k, n, s) for k, cat in CATALOG.items() for n, _, allowed in cat for s in allowed
               if (k, n, s) not in seen_status]
    check(not missing, "feature statuses not covered: %r" % missing)
    seen_outcome = set()
    seen_member = set()
    for e in keysets:
        for r in e["levels"]:
            if r["membership"]:
                seen_member.add((r["family"], r["level"]))
            else:
                seen_outcome.add((r["outcome"], r["family"], r["level"]))
    need = ([("NO_KEY", fam, 0) for fam in LAST] + [("KEY_TOO_LONG", fam, lv) for fam in LAST for lv in range(LAST[fam] + 1)]
            + [("TOO_MANY_KEYS", fam, lv) for fam in LAST if fam != "R1" for lv in range(LAST[fam] + 1)]
            + [("NO_FALLBACK_KEY", "R1", 2), ("NO_FALLBACK_KEY", "W3", 1), ("CONTEXT_KEY_OVERFLOW", "R1", 2)])
    gaps = [n for n in need if n not in seen_outcome]
    check(not gaps, "outcomes not covered: %r" % gaps)
    check(seen_member == set(TAGS.keys()), "membership not covered at every level")
    routable_nfk = {(r["family"], r["level"]) for e in keysets for r in e["levels"]
                    if r["outcome"] == "NO_FALLBACK_KEY" and r["routable"]}
    check(routable_nfk == {("R1", 2), ("W3", 1)}, "routable NO_FALLBACK_KEY only at R1C, W3T: %r" % routable_nfk)
    pos_rkt = {(r["family"], r["level"]) for r in rkt if r["root"] is not None}
    check(pos_rkt == set(TAGS.keys()), "rootKeyText positive at every family and level")

    out["corpora"] = [kc.to_json(), fc.to_json()]
    return out


def counts_of(v):
    c = {"text": len(v["text"]), "names": len(v["names"]), "titles": len(v["titles"])}
    for e in v["keySets"]:
        c["keySets/" + e["category"]] = c.get("keySets/" + e["category"], 0) + 1
    c["keySets/levelRows"] = sum(len(e["levels"]) for e in v["keySets"])
    for e in v["rootKeyText"]:
        c[e["category"]] = c.get(e["category"], 0) + 1
    c["rootKeyText/noValue"] = sum(1 for e in v["rootKeyText"] if e["root"] is None)
    for e in v["candidates"]:
        k = "candidates/" + e["subjectKind"]
        c[k] = c.get(k, 0) + 1
    c["candidates/featureValues"] = sum(len(e["features"]) for e in v["candidates"])
    c["ids/cbk1"] = sum(1 for e in v["ids"] if e["prefix"] == "cbk1")
    c["ids/cbk1RootBlockId"] = sum(1 for e in v["ids"] if "rootBlockId" in e)
    c["ids/mc1"] = sum(1 for e in v["ids"] if e["prefix"] == "mc1")
    c["unicode/codePoints"] = len(v["unicode"]["codePoints"])
    return dict(sorted(c.items()))


OPEN_QUESTIONS = [
    {"id": "OQ-1", "owner": "domain-engineer",
     "question": "The cbk1 domain tag is not stated in any frozen or planning document. This file "
                 "uses 'scholarchain.candidate-block' (the pattern of every base tag, and of "
                 "'scholarchain.candidate-block-members' at next-slice-4e/10:44). The mc1 tag "
                 "'scholarchain.match-candidate' comes from next-slice-4e/04:78, which 12 s4 does not "
                 "restate. Both also assume level as decimal text, subjectKind as MENTION or WORK and "
                 "sourceType as the SourceType wire value (DBLP, OPENALEX). Part B fails if core differs."},
    {"id": "OQ-2", "owner": "entity-resolution-engineer (policy); hadoop-engineer (run-parameter range)",
     "question": "BK s11 says W1, W2 and W3 never reach TOO_MANY_KEYS 'with maxKeysPerSubject >= 1'. "
                 "Whether 0 is admissible is not stated. Entries named max-keys-per-subject-zero-* "
                 "apply the s11 comparison literally with 0, the only way to reach TOO_MANY_KEYS at "
                 "the W levels."},
    {"id": "OQ-3", "owner": "entity-resolution-engineer",
     "question": "BK s8 gives K(W3, 1) as empty only when s1 is absent. With FF or Y absent the "
                 "level is unreachable and W3T|FF|Y|s1 is undefined. This file treats K as empty "
                 "(NO_FALLBACK_KEY if evaluated, routable false)."},
    {"id": "OQ-4", "owner": "entity-resolution-engineer",
     "question": "BK s11 table gives NO_FALLBACK_KEY for any empty K above level 0, while the "
                 "'where each can occur' list allows it only at R1C and W3T. The levels where the "
                 "two differ (R1F, W1Y, W1YA, W2A, W2AY with an empty L0) are unreachable. This "
                 "file evaluates the table literally and marks such rows routable false; the "
                 "generator checks that every routable NO_FALLBACK_KEY is at R1C or W3T."},
    {"id": "OQ-5", "owner": "entity-resolution-engineer",
     "question": "BK s2 harness obligation: the code points 'as classified under s10 step 5' are "
                 "not enumerated (all components, or only those of a letter-or-digit class). This "
                 "file records every code point of the whole rootKeyText input, a superset."},
]


def document(vectors):
    doc = {
        "generator": GENERATOR,
        "command": "python3 -I -B " + GENERATOR,
        "workOrder": "4E-TEST-CONTRACTS-A",
        "synthetic": True,
        "labels": {"blockingPolicyVersion": POLICY, "featureSetVersion": FEATURES},
        "frozenPolicySha256": FROZEN,
        "policyUnicodeVersion": "13.0",
        "environment": {"pythonVersion": sys.version, "unidataVersion": unicodedata.unidata_version},
        "conventions": [
            "The file is ASCII. Every non-ASCII code point is a JSON \\u escape; a supplementary "
            "code point is a surrogate-pair escape. Strings are code point sequences.",
            "Lists of keys, token sets (TT), group IDs and conflict IDs are sorted under unsigned "
            "UTF-8 byte order. 'tokens', 'nameTokens', 'given', 'titleTokens' and 'significant' "
            "keep policy order and repeats.",
            "keySets rows: 'outcome' null with 'membership' true and 'keyCount' null is membership "
            "(BK s11 step 5); otherwise the BK s11 outcome and keyCount. Each row is the result for "
            "that (subject, family, level) if reached. 'routable' is true when every lower level of "
            "the family had membership, so the subject reaches this level if those blocks are "
            "oversize. Blocks and routing are not computed in part A.",
            "rootKeyText: 'root' null means no value. 'noValueReason' is informational only.",
            "Corpora: group and conflict IDs are placeholders (the policy reads them as opaque); "
            "mentionId is mnt1 over (workId, position, rawName); rawName is not a policy input.",
            "codePoints in an entry: every code point the generator classified or normalized for "
            "it, as uppercase hex. unicode.codePoints: the General Category and the NFD (of the "
            "one-code-point string) used for each, under environment.unidataVersion.",
        ],
        "idFraming": {
            "rule": "field(s) = <UTF-8 byte length>:<UTF-8 bytes>, ; preimage = field(tag) "
                    "field('v1') field(f1)...; id = prefix ':' first 32 hex of SHA-256",
            "cbk1": {"tag": CBK1_TAG, "fields": ["blockingPolicyVersion", "subjectKind", "family",
                                                 "level", "keyText"], "tagSource": "OQ-1"},
            "mc1": {"tag": MC1_TAG, "fields": ["subjectKind", "leftId", "rightId",
                                               "left.sourceType", "left.snapshot",
                                               "right.sourceType", "right.snapshot",
                                               "blockingPolicyVersion", "featureSetVersion"],
                    "tagSource": "next-slice-4e/04:78; OQ-1"},
            "mnt1": {"tag": MNT1_TAG, "fields": ["workId", "position", "rawName"]},
        },
        "stopwords": STOPWORDS,
        "catalog": {k: [{"name": n, "kind": kk, "allowedStatuses": a} for n, kk, a in cat]
                    for k, cat in CATALOG.items()},
        "openQuestions": OPEN_QUESTIONS,
    }
    doc.update(vectors)
    doc["unicode"] = {"codePoints": U.dump()}
    doc["counts"] = counts_of(doc)
    return doc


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
    """ASCII JSON. Scalar lists and small flat objects stay on one line."""
    text = _enc(doc, 0) + "\n"
    if json.loads(text) != doc:
        raise SelfCheckError("rendering does not round-trip")
    return text


def verify_policy():
    for rel, want in FROZEN.items():
        p = os.path.join(REPO, rel)
        with open(p, "rb") as fh:
            got = hashlib.sha256(fh.read()).hexdigest()
        if got != want:
            sys.stderr.write("policy document differs from the frozen hash: %s %s\n" % (rel, got))
            sys.exit(2)


# ---------------------------------------------------------------- upstream mode

def read_output(run_dir, job, name, inputs):
    """Lines of one named output, read only through the job's job-completion.json listing: every
    listed file must match its size and SHA-256, and no unlisted part file may exist."""
    out = os.path.join(run_dir, job, "output")
    with open(os.path.join(out, "job-completion.json"), "rb") as fh:
        comp = json.loads(fh.read().decode("utf-8"))
    if comp.get("schemaVersion") != "job-completion-v1" or comp.get("job") != job:
        raise IntegrityError("unexpected job completion in " + out)
    listed = sorted([f for f in comp["files"] if f["path"].startswith(name + "/")],
                    key=lambda f: u8(f["path"]))
    d = os.path.join(out, name)
    on_disk = []
    if os.path.isdir(d):
        on_disk = [x for x in os.listdir(d) if not (x.startswith(".") and x.endswith(".crc"))]
    if sorted(name + "/" + x for x in on_disk) != sorted(f["path"] for f in listed):
        raise IntegrityError("listing differs from files on disk: %s/%s" % (out, name))
    lines = []
    for f in listed:
        with open(os.path.join(out, f["path"]), "rb") as fh:
            data = fh.read()
        sha = "sha256:" + hashlib.sha256(data).hexdigest()
        if len(data) != f["bytes"] or sha != f["sha256"]:
            raise IntegrityError("file differs from its listing: " + os.path.join(out, f["path"]))
        text = data.decode("utf-8")
        if text and not text.endswith("\n"):
            raise IntegrityError("no final LF: " + f["path"])
        part = text.split("\n")[:-1] if text else []
        inputs.append({"runDir": run_dir, "job": job, "path": f["path"], "bytes": len(data),
                       "sha256": sha, "lines": len(part)})
        lines.extend(json.loads(x) for x in part)
    return lines, comp


def run_identity(run_dir, completion_name):
    with open(os.path.join(run_dir, completion_name), "rb") as fh:
        return json.loads(fh.read().decode("utf-8"))


def load_upstream(args):
    inputs = []
    c = Corpus("upstream")
    expected_mentions = 0
    for role, run, job, comp_name in (("DBLP_EXTRACT", args.dblp_run, "DblpExtractJob", "run-completion.json"),
                                      ("SOURCE_NORMALIZE", args.source_run, "SourceNormalizeJob",
                                       "source-run-completion.json")):
        rc = run_identity(run, comp_name)
        works, _ = read_output(run, job, "works", inputs)
        mentions, _ = read_output(run, job, "mentions", inputs)
        inline = []
        for w in works:
            if w.get("schemaVersion") != "work-v1":
                raise IntegrityError("not work-v1: " + str(w.get("workId")))
            srcs = w["provenance"]["sources"]
            if len(srcs) != 1:
                raise IntegrityError("work without exactly one SourceRef: " + w["workId"])
            if srcs[0]["snapshot"] != rc["snapshot"]:
                raise IntegrityError("work snapshot differs from its run: " + w["workId"])
            authors = [{"mentionId": a["mentionId"], "position": a["position"],
                        "normalizedName": a["normalizedName"], "rawName": a["rawName"]}
                       for a in w["authors"]]
            c.works.append({"workId": w["workId"], "source": dict(srcs[0]),
                            "normalizedTitle": w["normalizedTitle"], "year": w["year"],
                            "authors": authors})
            expected_mentions += len(w["authors"])
            inline.extend(json.dumps(a, sort_keys=True) for a in w["authors"])
        # 14 A-16: each published work's mentions are written to `mentions`.
        if sorted(json.dumps(x, sort_keys=True) for x in mentions) != sorted(inline):
            raise IntegrityError(role + ": mentions output differs from the works' inline authors")
    ident = run_identity(args.identifier_run, "identifier-run-completion.json")
    bound = sorted((u["role"], u["runId"]) for u in ident["upstreams"])
    given = sorted([("DBLP_EXTRACT", run_identity(args.dblp_run, "run-completion.json")["runId"]),
                    ("SOURCE_NORMALIZE",
                     run_identity(args.source_run, "source-run-completion.json")["runId"])])
    if bound != given:
        raise IntegrityError("identifier run is bound to other upstreams: %r" % bound)
    obs, _ = read_output(args.identifier_run, "ExactIdentifierIndexJob", "observations", inputs)
    for o in obs:
        c.obs.append({"namespace": o["namespace"], "normalizedValue": o["normalizedValue"],
                      "subjectKind": o["subjectKind"], "subjectId": o["subjectId"],
                      "source": dict(o["provenance"]["sources"][0])})
    groups, _ = read_output(args.identifier_run, "ExactIdentifierJoinJob", "groups", inputs)
    for g in groups:
        c.groups.append({"groupId": g["groupId"], "namespace": g["namespace"],
                         "normalizedValue": g["normalizedValue"]})
    conflicts, _ = read_output(args.identifier_run, "ExactIdentifierJoinJob", "conflicts", inputs)
    for x in conflicts:
        c.conflicts.append({k: x[k] for k in ("conflictId", "kind", "namespace", "sourceType",
                                              "snapshot", "recordId", "subjectId",
                                              "normalizedValue", "oversize")})
    c.index()
    meta = {"identifierRun": {"runId": ident["runId"], "snapshot": ident["snapshot"],
                              "rejectedRecords": ident["rejectedRecords"],
                              "p4RefusalExpected": ident["rejectedRecords"] > 0},
            "mentionsInline": expected_mentions}
    return c, inputs, meta


def upstream_main(args):
    U.table.clear()
    params = None
    given = [args.max_keys_per_subject, args.max_key_bytes, args.max_context_keys]
    if any(x is not None for x in given):
        if any(x is None for x in given):
            sys.stderr.write("give all three parameters or none\n")
            sys.exit(2)
        params = {"maxKeysPerSubject": args.max_keys_per_subject, "maxKeyBytes": args.max_key_bytes,
                  "blockingMaxContextKeysPerMention": args.max_context_keys}
    try:
        c, inputs, meta = load_upstream(args)
        subjects = []
        for kind, sid in sorted(c.subjects(), key=lambda t: (u8(t[0]), u8(t[1]))):
            U.push()
            c.touch(kind, sid)
            subjects.append({"subjectKind": kind, "subjectId": sid,
                             "source": c.subject_source(kind, sid),
                             "conflictIds": conflict_set(c, kind, sid),
                             "levels": level_rows(c, kind, sid, params),
                             "codePoints": U.pop()})
    except IntegrityError as e:
        sys.stderr.write("INTEGRITY: %s\n" % e)
        sys.exit(4)
    doc = {"generator": GENERATOR, "mode": "upstream", "labels": {"blockingPolicyVersion": POLICY,
           "featureSetVersion": FEATURES}, "frozenPolicySha256": FROZEN,
           "policyUnicodeVersion": "13.0",
           "environment": {"pythonVersion": sys.version, "unidataVersion": unicodedata.unidata_version},
           "params": params, "inputs": inputs, "upstream": meta, "subjects": subjects,
           "unicode": {"codePoints": U.dump()}}
    text = render(doc)
    if args.out:
        with open(args.out, "x", encoding="ascii") as fh:
            fh.write(text)
    else:
        sys.stdout.write(text)
    sys.stderr.write("upstream: %d works, %d subjects, %d observations, %d groups, %d conflicts, "
                     "%d code points\n" % (len(c.works), len(subjects), len(c.obs), len(c.groups),
                                           len(c.conflicts), len(U.table)))


# ================================================================ step 6 additions
#
# Work order 4E-TEST-ADVERSARIAL-1 (docs/agent-runs/phase-04/phase-4e/24-test-adversarial-order.txt).
# Everything below is additive. Vector mode, --check and upstream mode are unchanged: they call
# nothing defined here, and nothing here changes a value they compute.
#
# Sources of the run-level rules, in addition to the two frozen policy documents:
#   next-slice-4e/19 (P1-P4, D4), 14 (A-1, A-5, A-6, A-12, A-14, A-16), 12 s4, s5 and s9;
#   modules/hadoop/JOBS.md, section "J05i, J05s, J05-L0/L1/L2, J06a and J06b", for the file layout,
#     the counter meanings and the driver invariants (hadoop's);
#   modules/hadoop/src/main/scala/scholarchain/hadoop/CandidateCounters.scala, for the counter
#     names, the counter groups and the job names only;
#   modules/core/src/test/resources/domain/README.md (4E section), for the member and block
#     digest framing.
# No hadoop or core code was read for a key, feature, block, pair, cap or counter VALUE.

DIGEST_OUT_NAME = "candidate-digest-vectors.independent.json"
MEMBERS_TAG = "scholarchain.candidate-block-members"
BLOCKS_TAG = "scholarchain.match-candidate-blocks"


def digest(tag, ids):
    """README 4E: sha256: over IdHash.preimage(tag, "v1", ids), the IDs sorted ascending under
    unsigned UTF-8 byte order and distinct."""
    pre = b"".join(frame(x) for x in [tag, SCHEME] + sort_u8(set(ids)))
    return "sha256:" + hashlib.sha256(pre).hexdigest(), pre


def digest_vectors():
    """Independent memberDigest and blockDigest vectors (step 4 review 21, finding 6)."""
    member_sets = [
        ("members-two-works", ["openalex:W9000000004", "dblp:conf/synthetic/CandA2019"]),
        ("members-one-work", ["dblp:conf/x/1"]),
        ("members-mentions-unsorted-repeated",
         ["mnt1:fbe24cfc38f31ff31f8bbaa7c9026e20", "mnt1:15dcfabe44539b08debf37216fa7b3ec",
          "mnt1:fbe24cfc38f31ff31f8bbaa7c9026e20", "mnt1:0000000000000000000000000000000a"]),
        ("members-case-order", ["dblp:conf/a/a", "dblp:conf/a/B", "dblp:conf/a/Z", "dblp:conf/a/_"]),
        ("members-mixed-prefixes", ["openalex:W1", "dblp:conf/x/2", "dblp:conf/x/10"]),
        ("members-empty", []),
    ]
    block_sets = [
        ("blocks-one", [cbk1_vector("", "WORK", "WX", 0, "WX|doi|10.1/abc")["id"]]),
        ("blocks-two-unsorted",
         [cbk1_vector("", "MENTION", "RW", 0, "RW|doi|muller|j|10.1/abc")["id"],
          cbk1_vector("", "MENTION", "R1", 0, "R1|muller|j")["id"]]),
        ("blocks-three-repeated",
         [cbk1_vector("", "WORK", "W1", 0, "W1|a survey of graph databases")["id"],
          cbk1_vector("", "WORK", "W2", 0, "W2|survey graph databases")["id"],
          cbk1_vector("", "WORK", "W1", 0, "W1|a survey of graph databases")["id"],
          cbk1_vector("", "WORK", "W3", 0, "W3|muller|2019")["id"]]),
    ]
    out = []
    for name, ids in member_sets:
        d, pre = digest(MEMBERS_TAG, ids)
        out.append({"name": name, "kind": "memberDigest", "tag": MEMBERS_TAG, "input": ids,
                    "sortedDistinct": sort_u8(set(ids)), "preimageHex": pre.hex(), "digest": d})
    for name, ids in block_sets:
        d, pre = digest(BLOCKS_TAG, ids)
        out.append({"name": name, "kind": "blockDigest", "tag": BLOCKS_TAG, "input": ids,
                    "sortedDistinct": sort_u8(set(ids)), "preimageHex": pre.hex(), "digest": d})
    # Self-checks against the framing as written in the README text (prefix of the preimage).
    for v in out:
        tag = v["tag"]
        head = (str(len(tag)) + ":" + tag + ",2:v1,").encode("ascii")
        check(bytes.fromhex(v["preimageHex"]).startswith(head), v["name"] + ": preimage head")
    return {
        "generator": GENERATOR,
        "command": "python3 -I -B " + GENERATOR + " digests",
        "workOrder": "4E-TEST-ADVERSARIAL-1 (step 4 review 21, finding 6)",
        "synthetic": True,
        "framingSource": "modules/core/src/test/resources/domain/README.md, 4E section: "
                         "sha256: over IdHash.preimage(tag, 'v1', IDs sorted ascending and distinct)",
        "rule": "field(s) = <UTF-8 byte length>:<UTF-8 bytes>, ; preimage = field(tag) field('v1') "
                "field(id)... over the IDs sorted ascending under unsigned UTF-8 and distinct; "
                "digest = 'sha256:' + 64 lowercase hex",
        "vectors": out,
    }


def digests_main(argv):
    check_mode = argv == ["--check"]
    if argv and not check_mode:
        sys.stderr.write("usage: digests [--check]\n")
        sys.exit(2)
    try:
        text = render(digest_vectors())
    except SelfCheckError as e:
        sys.stderr.write("SELF-CHECK FAILED: %s\n" % e)
        sys.exit(3)
    path = os.path.join(RES, DIGEST_OUT_NAME)
    if check_mode:
        if not os.path.exists(path):
            sys.stderr.write("missing: %s\n" % path)
            sys.exit(1)
        with open(path, encoding="ascii") as fh:
            if fh.read() != text:
                sys.stderr.write("differs from regeneration: %s\n" % DIGEST_OUT_NAME)
                sys.exit(1)
        sys.stderr.write("digests check: identical\n")
    else:
        with open(path, "w", encoding="ascii", newline="\n") as fh:
            fh.write(text)
        sys.stderr.write("digests: %d vectors written\n" % len(json.loads(text)["vectors"]))


# ---------------------------------------------------------------- run mode: the configuration

CONFIG_FIELDS = [("blockingMaxBlockSize", 1, 1000000),
                 ("blockingMaxCandidatesPerMention", 1, 100000),
                 ("blockingMaxContextKeysPerMention", 1, 10000)]


def _strip_comment(line):
    out, quoted = [], False
    i = 0
    while i < len(line):
        ch = line[i]
        if ch == '"':
            quoted = not quoted
        if not quoted and (ch == "#" or line[i:i + 2] == "//"):
            break
        out.append(ch)
        i += 1
    return "".join(out).strip()


def read_config(path):
    """A minimal reader for the flat HOCON shape of a Hadoop configuration file: configVersion and
    the three matching.blocking* integers, in a `matching { ... }` block or as dotted paths. D4: a
    missing or out-of-range field refuses (exit 2); there is no default."""
    with open(path, "rb") as fh:
        raw = fh.read()
    values, stack = {}, []
    for line in raw.decode("utf-8").split("\n"):
        s = _strip_comment(line)
        if not s:
            continue
        if s.endswith("{"):
            stack.append(s[:-1].strip())
            continue
        if s == "}":
            if stack:
                stack.pop()
            continue
        if "{" in s and s.endswith("}"):
            head, body = s.split("{", 1)
            for part in body[:-1].split(","):
                if "=" in part:
                    k, v = part.split("=", 1)
                    values[".".join(stack + [head.strip(), k.strip()])] = v.strip()
            continue
        sep = "=" if "=" in s else (":" if ":" in s else None)
        if sep is None:
            continue
        k, v = s.split(sep, 1)
        values[".".join(stack + [k.strip()])] = v.strip()
    cfg = {"path": path, "sha256": "sha256:" + hashlib.sha256(raw).hexdigest()}
    cv = values.get("configVersion")
    cfg["configVersion"] = cv.strip('"') if cv else None
    for name, lo, hi in CONFIG_FIELDS:
        v = values.get("matching." + name)
        if v is None or not v.isdigit() or not (lo <= int(v) <= hi):
            sys.stderr.write("CONFIG REFUSED: matching.%s is absent or not an integer in %d..%d\n"
                             % (name, lo, hi))
            sys.exit(2)
        cfg[name] = int(v)
    return cfg


# ---------------------------------------------------------------- run mode: the computation

KIND_OF = {"R1": "MENTION", "RX": "MENTION", "RW": "MENTION",
           "W1": "WORK", "W2": "WORK", "W3": "WORK", "WX": "WORK"}
FAMILY_ORDER = ["R1", "RX", "RW", "W1", "W2", "W3", "WX"]
DISPOSITIONS = ["SINGLETON", "EXPANDED", "OVERSIZE_REKEYED", "OVERSIZE_UNEXPANDED"]
NOBLOCK_NAMES = ([("NO_KEY", f) for f in FAMILY_ORDER] + [("KEY_TOO_LONG", f) for f in FAMILY_ORDER]
                 + [("TOO_MANY_KEYS", f) for f in FAMILY_ORDER if f != "R1"]
                 + [("NO_FALLBACK_KEY", "R1"), ("NO_FALLBACK_KEY", "W3"),
                    ("CONTEXT_KEY_OVERFLOW", "R1")])
# Job names and counter groups: CandidateCounters.scala (names only).
JOB_ATTACH, JOB_SUBJECTS = "IdentifierAttachJob", "SubjectSummaryJob"
JOB_LEVELS = ["BlockKeyL0Job", "BlockKeyL1Job", "BlockKeyL2Job"]
JOB_JOIN, JOB_CAP = "CandidateJoinJob", "CandidateCapJob"
RUN_JOBS = [JOB_ATTACH, JOB_SUBJECTS] + JOB_LEVELS + [JOB_JOIN, JOB_CAP]
INGEST_GROUP, CAND_GROUP = "ScholarChainIngest", "ScholarChainCandidate"
INGEST = ["INPUT", "ACCEPTED", "REJECTED", "DUPLICATE", "CONFLICT", "OVERSIZE_BLOCK",
          "EMITTED_PAIR", "MISSING_KEY", "SCHEMA_FAILURE"]
RWC_REASONS = ["NO_CROSS_SOURCE_PARTNER", "OVER_CAP", "ALL_PARTNERS_WITHHELD"]
KIND_ORDER = ["MENTION", "WORK"]

# Counters whose value JOBS.md does not state. The reading used is given here; a disagreement on
# one of these is judged against the JOBS.md text, not assumed to be a defect of either side.
# Repair 4E-TEST-R2 (final review 30, finding 3): every README counter of ScholarChainIngest now has
# a value stated in JOBS.md (the J05i, J05s, J05-Li, J06a and J06b rows, J06a ACCEPTED = block-input
# lines, J06b ACCEPTED = 0, and the zero-list paragraph), so each is value-asserted and no longer
# listed here. Only these five catalog counters remain interpreted: JOBS.md names them only.
INTERPRETED = {
    JOB_ATTACH: {
        "ScholarChainCandidate/ATTACHED_GROUP": "observations whose (namespace, value) has a J04 group",
        "ScholarChainCandidate/ATTACHED_CONFLICT_K":
            "observations that some K conflict's scope (ns, value, sourceType, snapshot) holds",
        "ScholarChainCandidate/ATTACHED_CONFLICT_M":
            "observations that some M conflict's scope (ns, value, sourceType, snapshot, recordId) holds",
        "ScholarChainCandidate/SINGLE_SUBJECT_VALUES":
            "distinct observed (namespace, value) scopes with no J04 group (unit: values)",
    },
    JOB_SUBJECTS: {
        "ScholarChainCandidate/ATTACHED_CONFLICT_S":
            "S conflicts attached to a side; each S scope holds exactly one subject (unit: conflicts)",
    },
}


def key_value(family, key):
    """BK s13: the (namespace, value) a RX, RW or WX key text is keyed on."""
    if family == "RX":
        return ("orcid", key[len("RX|orcid|"):])
    if family == "WX":
        return ("doi", key[len("WX|doi|"):])
    if family == "RW":
        parts = key.split("|", 4)
        return (parts[1], parts[4])
    return None


def disposition_of(n, size, level, family):
    """BK s12."""
    if n == 1:
        return "SINGLETON"
    if n <= size:
        return "EXPANDED"
    return "OVERSIZE_REKEYED" if level < LAST[family] else "OVERSIZE_UNEXPANDED"


def compute_run(c, cfg, rp):
    """Every block, coverage line, candidate, link and overflow record of a candidate run, and every
    counter of its seven jobs, from the bound upstream records (BK ss8-14, CF ss1-7, 19 P1-P4)."""
    size = cfg["blockingMaxBlockSize"]
    cap = cfg["blockingMaxCandidatesPerMention"]
    p = {"maxKeysPerSubject": rp["maxKeysPerSubject"], "maxKeyBytes": rp["maxKeyBytes"],
         "blockingMaxContextKeysPerMention": cfg["blockingMaxContextKeysPerMention"]}
    subjects = sorted(c.subjects(), key=lambda t: (u8(t[0]), u8(t[1])))
    source = {sid: c.subject_source(kind, sid) for kind, sid in subjects}
    group_of = {(g["namespace"], g["normalizedValue"]): g["groupId"] for g in c.groups}
    n_works = sum(1 for k, _ in subjects if k == "WORK")
    n_mentions = len(subjects) - n_works

    blocks, coverage, levels = [], [], []
    reached = [(sid, fam) for kind, sid in subjects for fam in FAMILIES[kind]]
    for level in range(3):
        members, noblock = {}, []
        for sid, fam in reached:
            kind = KIND_OF[fam]
            K = key_set(c, kind, sid, fam, level)
            oc, kc = outcome(fam, level, K, p)
            if oc is not None:
                noblock.append((sid, fam, oc, kc))
            else:
                for k in K:
                    members.setdefault((fam, k), set()).add(sid)
        lv_blocks = []
        for (fam, k), ms in members.items():
            kind = KIND_OF[fam]
            ids = sort_u8(ms)
            n = len(ids)
            disp = disposition_of(n, size, level, fam)
            over = n > size
            counts = {}
            for m in ids:
                st = source[m]["sourceType"]
                counts[st] = counts.get(st, 0) + 1
            root = None
            if level > 0:
                rk, why = root_key_text(fam, level, k)
                check(rk is not None, "no root for a produced key " + k)
                root = cbk1_vector("", kind, fam, 0, rk)["id"]
            kv = key_value(fam, k)
            lv_blocks.append({
                "blockId": cbk1_vector("", kind, fam, level, k)["id"], "subjectKind": kind,
                "family": fam, "level": level, "keyText": k, "rootBlockId": root,
                "memberCount": n, "sourceCounts": dict(sorted(counts.items())),
                "maxBlockSize": size, "oversize": over, "disposition": disp,
                "exactGroupId": group_of.get(kv) if kv else None,
                "memberDigest": digest(MEMBERS_TAG, ids)[0],
                "members": [] if over else ids, "allMembers": ids})
        lv_blocks.sort(key=lambda b: u8(b["blockId"]))
        lv_cov = []
        for b in lv_blocks:
            for m in b["allMembers"]:
                lv_cov.append({"subjectKind": b["subjectKind"], "subjectId": m,
                               "family": b["family"], "level": level, "outcome": b["disposition"],
                               "blockId": b["blockId"], "keyCount": None, "source": source[m]})
        for sid, fam, oc, kc in noblock:
            lv_cov.append({"subjectKind": KIND_OF[fam], "subjectId": sid, "family": fam,
                           "level": level, "outcome": oc, "blockId": None, "keyCount": kc,
                           "source": source[sid]})
        lv_cov.sort(key=lambda x: (u8(x["subjectId"]), u8(x["family"]), u8(x["blockId"] or "")))
        nb_counts = {}
        for _, fam, oc, _ in noblock:
            nb_counts[(oc, fam)] = nb_counts.get((oc, fam), 0) + 1
        rekeyed = [b for b in lv_blocks if b["disposition"] == "OVERSIZE_REKEYED"]
        levels.append({"level": level, "blocks": lv_blocks, "coverage": lv_cov,
                       "evaluated": len(reached), "noblock": nb_counts,
                       "withKeys": len(reached) - len(noblock),
                       "parentMembershipsIn": 0 if level == 0 else len(reached),
                       "oversizeKeys": sum(1 for b in lv_blocks if b["oversize"])})
        blocks.extend(lv_blocks)
        coverage.extend(lv_cov)
        reached = sorted({(m, b["family"]) for b in rekeyed for m in b["allMembers"]},
                         key=lambda t: (u8(t[0]), u8(t[1])))

    # J06a: pairs from EXPANDED blocks with at least one DBLP and one OpenAlex member (P1).
    block_input = [b for b in blocks if b["disposition"] == "EXPANDED"
                   and b["sourceCounts"].get("DBLP", 0) > 0
                   and b["sourceCounts"].get("OPENALEX", 0) > 0]
    pairs = {}
    within_mixed = within_all = pair_total = 0
    for b in blocks:
        if b["disposition"] != "EXPANDED":
            continue
        d = b["sourceCounts"].get("DBLP", 0)
        o = b["sourceCounts"].get("OPENALEX", 0)
        w = d * (d - 1) // 2 + o * (o - 1) // 2
        within_all += w
        if b in block_input:
            within_mixed += w
            pair_total += d * o
            D = [m for m in b["allMembers"] if source[m]["sourceType"] == "DBLP"]
            O = [m for m in b["allMembers"] if source[m]["sourceType"] == "OPENALEX"]
            for x in D:
                for y in O:
                    lid, rid = order_pair(x, y)
                    pairs.setdefault((b["subjectKind"], lid, rid), []).append(b)
    staged = []
    for (kind, lid, rid), bs in sorted(pairs.items(), key=lambda t: (u8(t[0][0]), u8(t[0][1]),
                                                                       u8(t[0][2]))):
        ids = sort_u8({b["blockId"] for b in bs})
        check(len(ids) == len(bs), "one block counted twice for a pair")
        ls, rs = source[lid], source[rid]
        shared = carried_values(c, kind, lid) & carried_values(c, kind, rid)
        pointer = len(ids) > rp["maxInlineBlockIds"]
        staged.append({
            "candidateId": mc1_vector("", kind, lid, rid, ls, rs)["id"], "subjectKind": kind,
            "leftId": lid, "rightId": rid, "left": ls, "right": rs, "blockCount": len(ids),
            "blockDigest": digest(BLOCKS_TAG, ids)[0], "form": "POINTER" if pointer else "INLINE",
            "blockIds": [] if pointer else ids,
            "exactGroupIds": sort_u8({g["groupId"] for g in c.groups
                                      if (g["namespace"], g["normalizedValue"]) in shared}),
            "exactConflictIds": sort_u8(set(conflict_set(c, kind, lid))
                                        | set(conflict_set(c, kind, rid))),
            "features": [{"name": f["name"], "status": f["status"], "value": f["value"]}
                         for f in features(c, kind, lid, rid)],
            "links": [{"blockId": b["blockId"], "family": b["family"], "level": b["level"]}
                      for b in sorted(bs, key=lambda b: u8(b["blockId"]))] if pointer else []})
    ids = [s["candidateId"] for s in staged]
    check(len(set(ids)) == len(ids), "CANDIDATE_ID_COLLISION in the expectation")

    # P2 (19): the cap counts distinct cross-source partners after dedup, before withholding.
    partners = {}
    for s in staged:
        partners.setdefault(s["leftId"], set()).add(s["rightId"])
        partners.setdefault(s["rightId"], set()).add(s["leftId"])
    kind_of_subject = {sid: kind for kind, sid in subjects}
    over = sort_u8({sid for sid, ps in partners.items()
                    if kind_of_subject[sid] == "MENTION" and len(ps) > cap})
    over_set = set(over)
    overflow = [{"subjectKind": "MENTION", "subjectId": sid, "source": source[sid],
                 "distinctCandidates": len(partners[sid]), "cap": cap,
                 "withheldPairs": len(partners[sid])} for sid in over]
    for s in staged:
        s["published"] = s["leftId"] not in over_set and s["rightId"] not in over_set
    kept = [s for s in staged if s["published"]]
    withheld = [s for s in staged if not s["published"]]
    links = [dict(candidateId=s["candidateId"], **l) for s in kept for l in s["links"]]
    staged_links = sum(len(s["links"]) for s in staged)
    withheld_links = sum(len(s["links"]) for s in withheld)

    has_kept, lost = set(), set()
    for s in kept:
        has_kept.update([s["leftId"], s["rightId"]])
    for s in withheld:
        lost.update([s["leftId"], s["rightId"]])
    rwc = {(r, k): 0 for r in RWC_REASONS for k in KIND_ORDER}
    for kind, sid in subjects:
        if sid in has_kept:
            continue
        if sid in over_set:
            reason = "OVER_CAP"
        elif not partners.get(sid):
            reason = "NO_CROSS_SOURCE_PARTNER"
        else:
            reason = "ALL_PARTNERS_WITHHELD"
        rwc[(reason, kind)] += 1
    partners_with_withheld = len([sid for sid in lost if sid not in over_set])

    # Bounds the expectation can decide (JOBS.md "Limits"); the first that binds is the outcome.
    expected_outcome = {"outcome": "SUCCEEDED", "boundKind": None}
    for lv in levels:
        if lv["oversizeKeys"] > rp["maxOversizeKeys"]:
            expected_outcome = {"outcome": "BOUND_EXCEEDED", "boundKind": "MAX_OVERSIZE_KEYS"}
            break
    if expected_outcome["outcome"] == "SUCCEEDED" and pair_total > rp["maxPairsTotal"]:
        expected_outcome = {"outcome": "BOUND_EXCEEDED", "boundKind": "MAX_PAIRS_TOTAL"}
    if expected_outcome["outcome"] == "SUCCEEDED" and len(over) > rp["maxOverflowSubjects"]:
        expected_outcome = {"outcome": "BOUND_EXCEEDED", "boundKind": "MAX_OVERFLOW_SUBJECTS"}

    counters = run_counters(c, subjects, levels, block_input, pair_total, within_mixed, staged,
                            kept, withheld, staged_links, withheld_links, over, has_kept,
                            partners, partners_with_withheld, rwc, n_works, n_mentions)
    for b in blocks:
        del b["allMembers"]
    report = {"stagedCandidates": len(staged), "keptCandidates": len(kept),
              "withheldPairs": len(withheld), "stagedLinks": staged_links,
              "publishedLinks": staged_links - withheld_links, "withheldLinks": withheld_links,
              "overflowSubjects": len(over),
              "partnersWithWithheldCandidates": partners_with_withheld,
              "subjects": len(subjects), "subjectsWithCandidate": len(has_kept),
              "recordsWithoutCandidate": [{"reason": r, "subjectKind": k, "subjects": rwc[(r, k)]}
                                          for r in RWC_REASONS for k in KIND_ORDER]}
    return {
        "expectedOutcome": expected_outcome,
        "blocks": blocks, "coverage": coverage,
        "stagedCandidates": staged, "links": links, "overflow": overflow,
        "counters": counters, "coverageReport": report,
        "largestBlockPerLevel": [max([b["memberCount"] for b in lv["blocks"]] or [0])
                                 for lv in levels],
        "withinSourcePairsNotEmitted": within_all,
        "pairArithmetic": {"pairsTotal": pair_total, "withinSourceMixedBlocks": within_mixed,
                           "withinSourceAllExpandedBlocks": within_all,
                           "blockInputLines": len(block_input)},
    }


def _job(ingest, cand):
    out = {INGEST_GROUP + "/" + n: ingest.get(n, 0) for n in INGEST}
    for n, v in cand:
        out[CAND_GROUP + "/" + n] = v
    return out


def run_counters(c, subjects, levels, block_input, pair_total, within_mixed, staged, kept,
                 withheld, staged_links, withheld_links, over, has_kept, partners, pww, rwc,
                 n_works, n_mentions):
    """Every counter of every job, from JOBS.md's counter table and driver invariants."""
    sides = len(subjects)
    kinds = {}
    for x in c.conflicts:
        kinds[x["kind"]] = kinds.get(x["kind"], 0) + 1
    n_s = kinds.get("MULTIPLE_VALUES_ON_SUBJECT", 0)
    n_k = kinds.get("KEY_ON_MULTIPLE_RECORDS_OF_ONE_SNAPSHOT", 0)
    n_m = kinds.get("KEY_ON_MULTIPLE_SUBJECTS_OF_ONE_RECORD", 0)
    groups = {(g["namespace"], g["normalizedValue"]) for g in c.groups}
    k_scopes = {(x["namespace"], x["normalizedValue"], x["sourceType"], x["snapshot"])
                for x in c.conflicts if x["kind"] == "KEY_ON_MULTIPLE_RECORDS_OF_ONE_SNAPSHOT"}
    m_scopes = {(x["namespace"], x["normalizedValue"], x["sourceType"], x["snapshot"],
                 x["recordId"])
                for x in c.conflicts if x["kind"] == "KEY_ON_MULTIPLE_SUBJECTS_OF_ONE_RECORD"}
    att_g = att_k = att_m = 0
    for o in c.obs:
        s = o["source"]
        att_g += (o["namespace"], o["normalizedValue"]) in groups
        att_k += (o["namespace"], o["normalizedValue"], s["sourceType"], s["snapshot"]) in k_scopes
        att_m += (o["namespace"], o["normalizedValue"], s["sourceType"], s["snapshot"],
                  s["recordId"]) in m_scopes
    single = len({(o["namespace"], o["normalizedValue"]) for o in c.obs} - groups)
    nobs = len(c.obs)
    out = {JOB_ATTACH: _job(
        {"INPUT": nobs + len(c.groups) + len(c.conflicts), "ACCEPTED": nobs},
        [("INPUT_OBSERVATIONS", nobs), ("INPUT_GROUPS", len(c.groups)),
         ("INPUT_CONFLICTS_K", n_k), ("INPUT_CONFLICTS_M", n_m), ("SKIPPED_CONFLICTS_S", n_s),
         ("ATTACHED_GROUP", att_g), ("ATTACHED_CONFLICT_K", att_k), ("ATTACHED_CONFLICT_M", att_m),
         ("SINGLE_SUBJECT_VALUES", single)])}
    n_dblp = sum(1 for w in c.works if w["source"]["sourceType"] == "DBLP")
    out[JOB_SUBJECTS] = _job(
        {"INPUT": len(c.works) + nobs + n_s, "ACCEPTED": n_works},
        [("INPUT_DBLP_WORKS", n_dblp), ("INPUT_SOURCE_WORKS", len(c.works) - n_dblp),
         ("INPUT_ATTACHED", nobs), ("INPUT_CONFLICTS_S", n_s), ("SIDES_WORK", n_works),
         ("SIDES_MENTION", n_mentions), ("ATTACHED_CONFLICT_S", n_s)])
    for lv in levels:
        bl = lv["blocks"]
        cand = [("KEYS_" + f, sum(b["memberCount"] for b in bl if b["family"] == f))
                for f in FAMILY_ORDER]
        cand += [("NOBLOCK_%s_%s" % (o, f), lv["noblock"].get((o, f), 0)) for o, f in NOBLOCK_NAMES]
        cand += [("BLOCKS_" + d, sum(1 for b in bl if b["disposition"] == d)) for d in DISPOSITIONS]
        cand += [("PARENT_MEMBERSHIPS_IN", lv["parentMembershipsIn"]),
                 ("PARENTS_WITH_KEYS", lv["withKeys"]), ("SUBJECTS_IN", sides)]
        out[JOB_LEVELS[lv["level"]]] = _job(
            {"INPUT": sides, "ACCEPTED": sides, "OVERSIZE_BLOCK": lv["oversizeKeys"],
             "MISSING_KEY": sum(v for (o, _), v in lv["noblock"].items() if o == "NO_KEY")},
            cand)
    pointer = [s for s in staged if s["form"] == "POINTER"]
    out[JOB_JOIN] = _job(
        {"INPUT": len(block_input), "ACCEPTED": len(block_input), "EMITTED_PAIR": len(staged),
         "DUPLICATE": pair_total - len(staged)},
        [("PAIR_FRAGMENTS", 2 * pair_total), ("WITHIN_SOURCE_PAIRS_NOT_EMITTED", within_mixed),
         ("EXCLUDED_SELF_PAIR", 0), ("EXCLUDED_SAME_WORK", 0), ("EXCLUDED_SAME_RECORD", 0),
         ("CANDIDATES_MENTION", sum(1 for s in staged if s["subjectKind"] == "MENTION")),
         ("CANDIDATES_WORK", sum(1 for s in staged if s["subjectKind"] == "WORK")),
         ("FANOUT_SUBJECTS", len(partners)), ("POINTER_FORM_CANDIDATES", len(pointer)),
         ("STAGED_LINKS", staged_links)])
    cap = [("SUBJECTS_IN", sides), ("KEPT", len(kept)), ("WITHHELD_PAIR", len(withheld)),
           ("WITHHELD_LINK", withheld_links), ("PUBLISHED_LINKS", staged_links - withheld_links),
           ("CANDIDATE_OVERFLOW", len(over)), ("SUBJECTS_WITH_CANDIDATE", len(has_kept)),
           ("PARTNERS_WITH_WITHHELD", pww)]
    cap += [("RECORDS_WITHOUT_CANDIDATE_%s_%s" % (r, k), rwc[(r, k)])
            for r in RWC_REASONS for k in KIND_ORDER]
    out[JOB_CAP] = _job(
        {"INPUT": len(staged) + staged_links + sides, "ACCEPTED": 0,  # JOBS.md: always 0
         "EMITTED_PAIR": len(kept)}, cap)
    return out


def interpreted_names(job):
    return sorted(INTERPRETED.get("level" if job in JOB_LEVELS else job, {}))


def summary_of(r):
    s = {"blocks": len(r["blocks"]), "coverage": len(r["coverage"]),
         "stagedCandidates": len(r["stagedCandidates"]),
         "candidates": sum(1 for x in r["stagedCandidates"] if x["published"]),
         "links": len(r["links"]), "overflow": len(r["overflow"])}
    for lv in range(3):
        s["blocks/L%d" % lv] = sum(1 for b in r["blocks"] if b["level"] == lv)
        s["coverage/L%d" % lv] = sum(1 for x in r["coverage"] if x["level"] == lv)
    for d in DISPOSITIONS:
        s["blocks/" + d] = sum(1 for b in r["blocks"] if b["disposition"] == d)
    for k in KIND_ORDER:
        s["candidates/" + k] = sum(1 for x in r["stagedCandidates"]
                                   if x["published"] and x["subjectKind"] == k)
        s["stagedCandidates/" + k] = sum(1 for x in r["stagedCandidates"] if x["subjectKind"] == k)
    return dict(sorted(s.items()))


def run_main(argv):
    ap = argparse.ArgumentParser(prog=GENERATOR + " run")
    ap.add_argument("--dblp-run", required=True)
    ap.add_argument("--source-run", required=True)
    ap.add_argument("--identifier-run", required=True)
    ap.add_argument("--config", required=True)
    ap.add_argument("--max-keys-per-subject", type=int, required=True)
    ap.add_argument("--max-key-bytes", type=int, required=True)
    ap.add_argument("--max-inline-block-ids", type=int, required=True)
    ap.add_argument("--max-pairs-total", type=int, required=True)
    ap.add_argument("--max-overflow-subjects", type=int, required=True)
    ap.add_argument("--max-oversize-keys", type=int, required=True)
    ap.add_argument("--label", required=True)
    ap.add_argument("--out")
    args = ap.parse_args(argv)
    rp = {"maxKeysPerSubject": args.max_keys_per_subject, "maxKeyBytes": args.max_key_bytes,
          "maxInlineBlockIds": args.max_inline_block_ids, "maxPairsTotal": args.max_pairs_total,
          "maxOverflowSubjects": args.max_overflow_subjects,
          "maxOversizeKeys": args.max_oversize_keys}
    if any(v <= 0 for v in rp.values()):
        sys.stderr.write("every run parameter must be positive (12 s6)\n")
        sys.exit(2)
    cfg = read_config(args.config)
    U.table.clear()
    try:
        c, inputs, meta = load_upstream(args)
        if meta["identifierRun"]["rejectedRecords"] > 0:
            result = {"expectedOutcome": {"outcome": "REFUSED",
                                          "refusal": "IDENTIFIER_REJECTS_PRESENT"}}
        else:
            for kind, sid in c.subjects():
                c.touch(kind, sid)
            result = compute_run(c, cfg, rp)
    except IntegrityError as e:
        sys.stderr.write("INTEGRITY: %s\n" % e)
        sys.exit(4)
    except SelfCheckError as e:
        sys.stderr.write("SELF-CHECK FAILED: %s\n" % e)
        sys.exit(3)
    cmd = ["python3", "-I", "-B", GENERATOR, "run", "--dblp-run", "<DBLP_RUN_DIR>",
           "--source-run", "<SOURCE_RUN_DIR>", "--identifier-run", "<IDENTIFIER_RUN_DIR>",
           "--config", args.config, "--max-keys-per-subject", str(rp["maxKeysPerSubject"]),
           "--max-key-bytes", str(rp["maxKeyBytes"]),
           "--max-inline-block-ids", str(rp["maxInlineBlockIds"]),
           "--max-pairs-total", str(rp["maxPairsTotal"]),
           "--max-overflow-subjects", str(rp["maxOverflowSubjects"]),
           "--max-oversize-keys", str(rp["maxOversizeKeys"]), "--label", args.label,
           "--out", args.out or "<OUT>"]
    doc = {
        "generator": GENERATOR, "mode": "candidate-run", "label": args.label,
        "workOrder": "4E-TEST-ADVERSARIAL-1", "command": " ".join(cmd),
        "independence": "Derived from the frozen policy documents and next-slice-4e/19, 14 and "
                        "12 only. File layout and counter meanings: modules/hadoop/JOBS.md (4E "
                        "section). Counter names, groups and job names: CandidateCounters.scala. "
                        "Digest framing: modules/core/src/test/resources/domain/README.md (4E). "
                        "No hadoop or core code was read for any value.",
        "evidence": "Upstreams are the tracked real samples through the accepted drivers: real "
                    "record shapes only. Not scale, skew, recall, reduction ratio or linkage "
                    "quality. Candidate generation only; not identity, not a match. Withheld "
                    "candidates are not negative match decisions.",
        "labels": {"blockingPolicyVersion": POLICY, "featureSetVersion": FEATURES},
        "frozenPolicySha256": FROZEN, "policyUnicodeVersion": "13.0",
        "environment": {"pythonVersion": sys.version, "unidataVersion": unicodedata.unidata_version},
        "config": {k: v for k, v in cfg.items() if k != "path"},
        "configPath": args.config,
        "runParameters": rp,
        "upstream": {"identifierRun": meta["identifierRun"], "mentionsInline": meta["mentionsInline"],
                     "computedFrom": [{"job": i["job"], "path": i["path"], "lines": i["lines"]}
                                      for i in inputs]},
        "conventions": [
            "IDs and digests are independent of every RunId: provenance is not part of this file.",
            "blocks: members is [] for an oversize block; memberDigest covers every member.",
            "coverage: one line per (subject, family, level, block) membership with the block's "
            "disposition and keyCount null, or one no-block line per (subject, family, level) "
            "with blockId null (BK s11).",
            "stagedCandidates: every candidate J06a stages; published=false means withheld by P2. "
            "links: the published candidate-block-link-v1 lines (pointer form only).",
            "counters: '<group>/<name>' per job. interpretedCounters lists those whose value "
            "JOBS.md does not state, with the reading used.",
        ],
        "interpretedCounters": {j: {n: INTERPRETED.get("level" if j in JOB_LEVELS else j, {})[n]
                                    for n in interpreted_names(j)} for j in RUN_JOBS},
    }
    doc.update(result)
    if "blocks" in result:
        doc["summary"] = summary_of(result)
    doc["unicode"] = {"codePoints": U.dump()}
    text = render(doc)
    if args.out:
        with open(args.out, "w", encoding="ascii", newline="\n") as fh:
            fh.write(text)
    else:
        sys.stdout.write(text)
    sys.stderr.write("run %s: %s\n" % (args.label, json.dumps(doc.get("summary"), sort_keys=True)))


# ---------------------------------------------------------------- compare mode

def _read_run_output(run_dir, job, name):
    out = os.path.join(run_dir, job, "output")
    with open(os.path.join(out, "job-completion.json"), "rb") as fh:
        comp = json.loads(fh.read().decode("utf-8"))
    lines = []
    for f in sorted(comp["files"], key=lambda f: u8(f["path"])):
        if not f["path"].startswith(name + "/"):
            continue
        with open(os.path.join(out, f["path"]), "rb") as fh:
            data = fh.read()
        if "sha256:" + hashlib.sha256(data).hexdigest() != f["sha256"]:
            raise IntegrityError("file differs from its listing: " + f["path"])
        lines.extend(json.loads(x) for x in data.decode("utf-8").split("\n") if x)
    return lines


def compare_main(argv):
    ap = argparse.ArgumentParser(prog=GENERATOR + " compare")
    ap.add_argument("--expected", required=True)
    ap.add_argument("--candidate-run", required=True)
    ap.add_argument("--runner-stdout")
    args = ap.parse_args(argv)
    with open(args.expected, encoding="ascii") as fh:
        exp = json.load(fh)
    diffs = []

    def same(what, want, got):
        if want != got:
            diffs.append("%s\n  expected %s\n  actual   %s" % (
                what, json.dumps(want, sort_keys=True), json.dumps(got, sort_keys=True)))

    idiffs = []
    run = args.candidate_run
    blocks = []
    for job in JOB_LEVELS:
        blocks.extend(_read_run_output(run, job, "blocks"))
    got_blocks = {b["blockId"]: {
        "subjectKind": b["subjectKind"], "family": b["family"], "level": b["level"],
        "keyText": b["keyText"], "rootBlockId": b["rootBlockId"], "memberCount": b["memberCount"],
        "sourceCounts": {x["sourceType"]: x["count"] for x in b["sourceCounts"]},
        "maxBlockSize": b["maxBlockSize"], "oversize": b["oversize"],
        "disposition": b["disposition"], "exactGroupId": b["exactGroupId"],
        "memberDigest": b["memberDigest"], "members": [m["subjectId"] for m in b["members"]]}
        for b in blocks}
    want_blocks = {b["blockId"]: {k: v for k, v in b.items() if k != "blockId"}
                   for b in exp["blocks"]}
    same("block IDs", sorted(want_blocks), sorted(got_blocks))
    for bid in sorted(set(want_blocks) & set(got_blocks)):
        same("block " + bid, want_blocks[bid], got_blocks[bid])
    cov = []
    for job in JOB_LEVELS:
        cov.extend(_read_run_output(run, job, "coverage"))
    norm = lambda x: json.dumps(x, sort_keys=True)
    got_cov = sorted(norm({"subjectKind": x["subjectKind"], "subjectId": x["subjectId"],
                           "family": x["family"], "level": x["level"], "outcome": x["outcome"],
                           "blockId": x["blockId"], "keyCount": x["keyCount"],
                           "source": x["provenance"]["sources"][0]}) for x in cov)
    want_cov = sorted(norm(x) for x in exp["coverage"])
    same("coverage lines only expected", sorted(set(want_cov) - set(got_cov)), [])
    same("coverage lines only actual", sorted(set(got_cov) - set(want_cov)), [])
    same("coverage line count", len(want_cov), len(got_cov))

    def cand_view(x):
        return {"subjectKind": x["subjectKind"], "leftId": x["leftId"], "rightId": x["rightId"],
                "left": x["left"], "right": x["right"], "blockCount": x["blockCount"],
                "blockDigest": x["blockDigest"], "blockIds": x["blockIds"],
                "exactGroupIds": x["exactGroupIds"], "exactConflictIds": x["exactConflictIds"],
                "features": x["features"]}
    keys = ["subjectKind", "leftId", "rightId", "left", "right", "blockCount", "blockDigest",
            "blockIds", "exactGroupIds", "exactConflictIds", "features"]
    for title, job, name, pred in (("staged", JOB_JOIN, "candidates-staged", lambda s: True),
                                   ("published", JOB_CAP, "candidates", lambda s: s["published"])):
        got = {x["candidateId"]: cand_view(x) for x in _read_run_output(run, job, name)}
        want = {s["candidateId"]: {k: s[k] for k in keys} for s in exp["stagedCandidates"]
                if pred(s)}
        same(title + " candidate IDs", sorted(want), sorted(got))
        for cid in sorted(set(want) & set(got)):
            same(title + " candidate " + cid, want[cid], got[cid])
    got_links = sorted(norm({"candidateId": x["candidateId"], "blockId": x["blockId"],
                             "family": x["family"], "level": x["level"]})
                       for x in _read_run_output(run, JOB_CAP, "links"))
    same("links", sorted(norm(x) for x in exp["links"]), got_links)
    got_over = sorted(norm({"subjectKind": x["subjectKind"], "subjectId": x["subjectId"],
                            "source": x["source"], "distinctCandidates": x["distinctCandidates"],
                            "cap": x["cap"], "withheldPairs": x["withheldPairs"]})
                      for x in _read_run_output(run, JOB_CAP, "overflow"))
    same("overflow", sorted(norm(x) for x in exp["overflow"]), got_over)
    with open(os.path.join(run, "run-outcome.json"), "rb") as fh:
        outcome = json.loads(fh.read().decode("utf-8"))
    same("outcome", exp["expectedOutcome"]["outcome"], outcome.get("outcome"))
    def report_view(r):
        if not isinstance(r, dict):
            return r
        v = {k: x for k, x in r.items() if k != "recordsWithoutCandidate"}
        rows = {}
        for x in r.get("recordsWithoutCandidate") or []:
            rows["%s/%s" % (x["reason"], x["subjectKind"])] = x["subjects"]
        v["recordsWithoutCandidate"] = {k: n for k, n in sorted(rows.items()) if n}
        return v
    same("coverageReport", report_view(exp["coverageReport"]),
         report_view(outcome.get("coverageReport")))
    same("largestBlockPerLevel", exp["largestBlockPerLevel"], outcome.get("largestBlockPerLevel"))
    same("withinSourcePairsNotEmitted", exp["withinSourcePairsNotEmitted"],
         outcome.get("withinSourcePairsNotEmitted"))
    for k in ("blockingMaxBlockSize", "blockingMaxCandidatesPerMention",
              "blockingMaxContextKeysPerMention", "configVersion"):
        same("recorded " + k, exp["config"][k], (outcome.get("recorded") or {}).get(k))
    same("recorded configSha256", exp["config"]["sha256"],
         (outcome.get("recorded") or {}).get("configSha256"))
    if args.runner_stdout:
        got = {}
        with open(args.runner_stdout, encoding="utf-8") as fh:
            for line in fh:
                if line.startswith("counter "):
                    _, job, group, rest = line.rstrip("\n").split(" ", 3)
                    name, value = rest.split("=", 1)
                    got.setdefault(job, {})[group + "/" + name] = int(value)
        for job in RUN_JOBS:
            interp = set(interpreted_names(job))
            for name, v in sorted(exp["counters"][job].items()):
                actual = got.get(job, {}).get(name)
                if name in interp and actual is not None:
                    if actual != v:
                        idiffs.append("counter %s %s: the expectation reads %s, the run reports %s"
                                      % (job, name, v, actual))
                else:
                    same("counter %s %s" % (job, name), v, actual)
            ours = {k for k in got.get(job, {})
                    if k.split("/", 1)[0] in (INGEST_GROUP, CAND_GROUP)}
            extra = sorted(ours - set(exp["counters"][job]))
            same("counters of %s not expected" % job, [], extra)
    for d in diffs:
        sys.stdout.write(d + "\n")
    for d in idiffs:
        sys.stdout.write("INTERPRETED (JOBS.md states no value; not a difference): " + d + "\n")
    sys.stdout.write("compare: %d difference(s); %d interpreted counter reading(s) differ\n"
                     % (len(diffs), len(idiffs)))
    sys.exit(1 if diffs else 0)


def strip_env(text):
    d = json.loads(text)
    d.pop("environment", None)
    return d


def main():
    verify_policy()
    if len(sys.argv) > 1 and sys.argv[1] == "upstream":
        ap = argparse.ArgumentParser(prog=GENERATOR + " upstream")
        ap.add_argument("--dblp-run", required=True)
        ap.add_argument("--source-run", required=True)
        ap.add_argument("--identifier-run", required=True)
        ap.add_argument("--out")
        ap.add_argument("--max-keys-per-subject", type=int)
        ap.add_argument("--max-key-bytes", type=int)
        ap.add_argument("--max-context-keys", type=int)
        upstream_main(ap.parse_args(sys.argv[2:]))
        return
    # Step 6 modes (4E-TEST-ADVERSARIAL-1). Each is a new first argument; none changes another mode.
    if len(sys.argv) > 1 and sys.argv[1] == "digests":
        digests_main(sys.argv[2:])
        return
    if len(sys.argv) > 1 and sys.argv[1] == "run":
        run_main(sys.argv[2:])
        return
    if len(sys.argv) > 1 and sys.argv[1] == "compare":
        compare_main(sys.argv[2:])
        return
    extra = [a for a in sys.argv[1:] if a != "--check"]
    if extra:
        sys.stderr.write("usage: see the module docstring\n")
        sys.exit(2)
    try:
        doc = document(build_vectors())
    except (SelfCheckError, IntegrityError) as e:
        sys.stderr.write("SELF-CHECK FAILED: %s\n" % e)
        sys.exit(3)
    text = render(doc)
    path = os.path.join(RES, OUT_NAME)
    if "--check" in sys.argv:
        if not os.path.exists(path):
            sys.stderr.write("missing: %s\n" % path)
            sys.exit(1)
        with open(path, encoding="ascii") as fh:
            committed = fh.read()
        if strip_env(committed) != strip_env(text):
            sys.stderr.write("differs from regeneration: %s\n" % OUT_NAME)
            sys.exit(1)
        sys.stderr.write("check: identical (environment excluded)\n")
    else:
        with open(path, "w", encoding="ascii", newline="\n") as fh:
            fh.write(text)
    for k, v in doc["counts"].items():
        sys.stderr.write("%s %d\n" % (k, v))
    sys.stderr.write("python %s; unidata %s\n" % (sys.version.split()[0], unicodedata.unidata_version))


if __name__ == "__main__":
    main()
