#!/usr/bin/env python3
"""Independent expected values for blocking-key-v2 (WV, RA) and candidate-features-v2.

Owner: test-engineer. Work order 5A-TE-1
(docs/agent-runs/phase-05/phase-5a/18-test-engineer-bk2-vectors-order.txt), items T1-T3 of
blocking-key-v2.md s16. Standard library only. Never import this file. Repaired under work order
5A-TE-3 (phase-5a/45; record 44 ruling on F-1): every present input named by the policy is
recorded even when a feature or key short-circuits to MISSING or an empty key set. Re-pinned
under work order 5A-TE-5 (phase-5a/75) to the ACCEPTED texts of human order phase-5a/68 after the
wording-only batch of record phase-5a/72; only the policySha256 values of the vectors file changed.
Metadata cleanup under work order 5A-TE-6 (phase-5a/84; record phase-5a/83 findings F3, F5):
policyStatus ACCEPTED, OQ-V2-1 to OQ-V2-3 answered (records phase-5a/43 and phase-5a/72), the
workOrder lineage, and entry wv-max-keys-zero, which now claims no key verdict because BK2 s0
(as accepted) defines no key and no outcome for a run parameter below 1; it records only that
the bounds are refused.

Run as (from the repository root):

  python3 -I -B tests/contracts/tools/candidate_v2_expected.py
      Write tests/contracts/src/test/resources/contracts/
      candidate-v2-vectors.synthetic.independent.json (every input SYNTHETIC).
  python3 -I -B tests/contracts/tools/candidate_v2_expected.py --check
      Regenerate in memory and exit 1 if the committed file differs ("environment" excluded).
  python3 -I -B tests/contracts/tools/candidate_v2_expected.py selftest
      Check the reference against every worked example of blocking-key-v2.md s14 and
      candidate-features-v2.md s9, check that each transcribed expectation still appears in the
      policy text, check the policy constants, run the v1 regression against the frozen
      candidate-vectors.independent.json, and check the committed vectors file. Prints one line
      per check and the exact totals. Exit 0 only when every check passes.

Exit status: 0 success; 1 --check difference or a selftest failure; 2 usage error or a frozen v1
policy document differs from its pin; 3 a generator self-check failed.

INDEPENDENCE. Written only from these documents:
  modules/entity-resolution/policy/blocking-key-v2.md       ACCEPTED (order 68), sha256 in V2_PINNED
  modules/entity-resolution/policy/candidate-features-v2.md ACCEPTED (order 68), sha256 in V2_PINNED
  (first read as DRAFT, sha256 in V2_FIRST_READ)
  modules/entity-resolution/policy/blocking-key-v1.md       frozen, sha256 3699513d...524ad
  modules/entity-resolution/policy/candidate-features-v1.md frozen, sha256 6069a14b...200ca
plus modules/hadoop/JOBS.md for the J02 association kinds and record fields, and the frozen v1
vector file tests/contracts/src/test/resources/contracts/candidate-vectors.independent.json,
which is read as DATA for the v1 regression only (its corpora as inputs, its rows as the frozen
expectation). The v1 rules are re-implemented here from blocking-key-v1.md; nothing is imported
from tests/contracts/tools/candidate_expected.py. No Scala source was read for any value. No
core implementation of v2 existed when this file was written.

UNICODE. blocking-key-v2 s2 (with the 4C-ER-C1 reading folded in) defines the policy by Unicode
13.0 (JDK 17). This interpreter's unicodedata version is recorded in the output. Every code point
this script classifies or normalizes (every code point of every string given to bt or tokens, in
input, NFD and NFC form and every intermediate form, and every code point of every rootKeyText
input together with the code points of its NFD and NFC forms) is recorded with its General
Category and the code points of the NFD of the one-code-point string. The comparing harness on the
JDK (a later work order) must assert every recorded value; nothing is filtered here.
"""
import hashlib
import json
import os
import sys
import unicodedata

HERE = os.path.dirname(os.path.abspath(__file__))
REPO = os.path.normpath(os.path.join(HERE, "..", "..", ".."))
RES = os.path.join(REPO, "tests", "contracts", "src", "test", "resources", "contracts")
OUT_NAME = "candidate-v2-vectors.synthetic.independent.json"
V1_VECTORS = "candidate-vectors.independent.json"
GENERATOR = "tests/contracts/tools/candidate_v2_expected.py"

BK2 = "modules/entity-resolution/policy/blocking-key-v2.md"
CF2 = "modules/entity-resolution/policy/candidate-features-v2.md"
BK1 = "modules/entity-resolution/policy/blocking-key-v1.md"
CF1 = "modules/entity-resolution/policy/candidate-features-v1.md"
V1_FROZEN = {
    BK1: "3699513d86b59a78b605ae6eec165abfd163099119e92b8c90a3384355b524ad",
    CF1: "6069a14b01719c09ca5fcf83abf8c6420af2062f6a24033639a33e9f609200ca",
}
# The DRAFT texts as first read by this work order (2026-11-08T15:33Z).
V2_FIRST_READ = {
    BK2: "c31ee4f6101f19d0c2277cdf8ac6b9bc794a206e66af1e2f5162500fd09234ab",
    CF2: "512e52d2fc1167e1ede666650c9d91f8873db810a5e10a2d6c4f7c3d50246f10",
}
# The ACCEPTED, frozen texts (human order phase-5a/68), after the wording-only pre-freeze batch of
# record phase-5a/72 (5A-ER-P3). Before that batch the pins were the texts reviewed for
# implementation (code-reviewer APPROVE, record phase-5a/25): BK2 e4a7a63e...f1929a,
# CF2 910ecd01...e63606. Re-checked by test-engineer under 5A-TE-5: the record 72 diff reverse-
# applies to these texts and yields exactly those reviewed hashes; no key text, feature definition,
# stoplist, ladder, layout, tag or worked-example value differs from the reviewed texts. CF2 s9.2
# now states the venue.name* value (MISSING_BOTH) that this file already used (OQ-V2-1).
V2_PINNED = {
    BK2: "a742dfcbe525f81a7f90dcecd13b2262e987849feb2362618e4bba383260428a",
    CF2: "38ff0bb993788d711de74dacdb0df11c7bacd529782263c33f6f2fdf10497fd8",
}

# T3: frozen v1 candidate artifacts, sha256 at baseline main 6a4182d (unchanged vs HEAD when pinned).
V1_ARTIFACTS = {
    "tests/adversarial/hadoop/expected/candidate-demo-a.expected.json":
        "10d16ffd75fcb8fb5af8ddb4d9f8f79f6cf40d1621afdf920db2f6c55763e982",
    "tests/adversarial/hadoop/expected/candidate-demo-b.expected.json":
        "d305c72296ee1e228cd84944607ce0bb346e2784e30dade07b15106df6d8e746",
    "tests/adversarial/hadoop/expected/candidate-synthetic-edge.expected.json":
        "79ec5468cf336584c94746dfb6f90b975faebdf2ed9a2ea40ec15bbcb3b6ded1",
    "tests/adversarial/hadoop/expected/candidate-synthetic-ladder-ctx1.expected.json":
        "cebe535a9af7930ff5b39d9534610e233cd3fa720b005319d2c95c0fb2f5dd99",
    "tests/adversarial/hadoop/expected/candidate-synthetic-ladder-ctx100.expected.json":
        "41de3cb02da473f1bc739b9e7ffcf32a4a7fdadc113d18217b64ca3c6049097b",
    "tests/adversarial/hadoop/expected/candidate-synthetic-p2-cap1.expected.json":
        "c530a507d2a89791c34821e0bf59451a23a2b27d9ceb631f085bb2f3417ac069",
    "tests/adversarial/hadoop/expected/candidate-synthetic-p2-cap2.expected.json":
        "49b06c1cfb932f5cd4480a3fd04364009fcfbe5b449d2939e6c0c3dcfc4d1f41",
    "tests/adversarial/hadoop/expected/candidate-synthetic-p2-cap3.expected.json":
        "07485c23b843f7962a5e92f19a43b947ecb8849316cb35224710a81eaff23625",
    "tests/adversarial/hadoop/expected/candidate-synthetic-p2-keybytes14.expected.json":
        "e2b979564c49ce65a1b5cec3e4fae932597ec8607807b14889f363158425aa9a",
    "tests/adversarial/hadoop/expected/candidate-synthetic-p2-keys1.expected.json":
        "07eebcb91f2ce6a6bf2d12d28983639cc87782c6ec157a428e1a6559b6479686",
    "tests/contracts/src/test/resources/contracts/candidate-vectors.independent.json":
        "a6ea13be32889eec7cd7647003530818b0d095cd9d6b974a3bead4755869baa0",
    "tests/contracts/src/test/resources/contracts/candidate-digest-vectors.independent.json":
        "dedd6674893f53a803d5760bc63689e5dd91367c1693046599f55b2d8b03dd4e",
    "tests/contracts/tools/candidate_expected.py":
        "3062f1b1bb4a428293496e54857b22204238dfb1ec248baacbc80f8ebc373d72",
}

# The committed vectors file, as regenerated under work order 5A-TE-3 (record phase-5a/44 ruling
# on F-1: every present VN of a feature entry is recorded), then re-pinned under work order 5A-TE-5
# (phase-5a/75: only the two v2 policySha256 values changed), then regenerated under work order
# 5A-TE-6 (phase-5a/84: only workOrder, policyStatus, OQ-V2-1 to OQ-V2-3 and entry
# wv-max-keys-zero changed). The 5A-TE-1 file was 3cea3dcf...cffce, the 5A-TE-3 file
# 3d79b781...feddf and the 5A-TE-5 file e6aeb31b...8a16a4. CandidateV2VectorContractSpec pins the
# same value.
VECTORS_SHA256 = "934766b72281c10c80a094ad1ccb686d095d913f3e5f39f80cf4ac34fa1f579a"

LABEL_V1 = "blocking-key-v1"
LABEL_V2 = "blocking-key-v2"
FEATURES_V2 = "candidate-features-v2"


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


def sha256_file(rel):
    with open(os.path.join(REPO, rel), "rb") as fh:
        return hashlib.sha256(fh.read()).hexdigest()


# ---------------------------------------------------------------- Unicode recording (BK1 s2, BK2 s2)

class UnicodeLog:
    def __init__(self):
        self.table = {}
        self.stack = []

    def note(self, s):
        for ch in s:  # Python iterates code points, never UTF-16 units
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
                 "nfd": [hexcp(x) for x in self.table[cp][1]]} for cp in sorted(self.table)]


U = UnicodeLog()
LETTER_GC = ("Lu", "Ll", "Lt", "Lm", "Lo")


def gc(ch):
    U.note(ch)
    return unicodedata.category(ch)


def is_letter_or_digit(ch):
    c = gc(ch)
    return c in LETTER_GC or c == "Nd"


def is_nd(ch):
    return gc(ch) == "Nd"


APOSTROPHES = ("'", "’", "ʼ")


def bt(s):
    """BK1 s2 step 1-2. Records input, NFD, NFC and every intermediate form."""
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
    """BK1 s2: maximal runs of letter-or-digit code points of bt(s), in order, repeats kept."""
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


def all_nd(tok):
    flags = [is_nd(ch) for ch in tok]  # classify every code point (recording), no short cut
    return len(tok) > 0 and all(flags)


def name_tokens(x):
    return [t for t in tokens(x) if not all_nd(t)]


def analyze_name(n):
    """BK1 s3."""
    b = bt(n)
    if b.count(",") == 1:
        fam_part, given_part = b.split(",")
        fam = name_tokens(fam_part)
        given = name_tokens(given_part)
        family = fam[-1] if fam else None
    else:
        whole = name_tokens(b)
        family, given = (whole[-1], whole[:-1]) if whole else (None, [])
    g1 = given[0] if given else None
    i1 = g1[0] if g1 is not None else None  # one code point
    return {"family": family, "given": given, "g1": g1, "i1": i1}


TITLE_STOPWORDS = ["a", "an", "the", "of", "for", "and", "in", "on", "to", "with", "via", "by",
                   "from", "at", "toward", "towards", "using"]


def analyze_title(t):
    """BK1 s4."""
    tt = tokens(t)
    sig = [x for x in tt if x not in TITLE_STOPWORDS]
    return {"T": " ".join(tt) if tt else None, "S": " ".join(sig[:3]) if sig else None,
            "s1": sig[0] if sig else None}


# ---------------------------------------------------------------- BK2 s5.3 venue tokens

VENUE_STOPLIST = ["annual", "conf", "conference", "int", "international", "intl", "j", "journal",
                  "proc", "proceedings", "symp", "symposium", "workshop", "workshops"]
ORDINAL_SUFFIXES = ["st", "nd", "rd", "th"]  # U+0073 U+0074, U+006E U+0064, U+0072 U+0064, U+0074 U+0068


def is_ordinal(tok):
    """BK2 s5.3 step 2: one or more Nd code points followed by exactly one two-code-point suffix,
    and nothing else. Python str indexing is by code point."""
    if len(tok) < 3 or tok[-2:] not in ORDINAL_SUFFIXES:
        return False
    flags = [is_nd(ch) for ch in tok[:-2]]
    return all(flags)


def analyze_venue(v):
    """BK2 s5.3. Returns tokens, the drop reason of each dropped token, venueSignificant, VS, VT."""
    toks = tokens(v)
    sig, dropped = [], []
    for t in toks:
        nd = all_nd(t)
        od = is_ordinal(t)
        if nd:
            dropped.append([t, "NUMERIC_ALL_ND"])
        elif od:
            dropped.append([t, "NUMERIC_ORDINAL"])
        elif t in TITLE_STOPWORDS:
            dropped.append([t, "TITLE_STOPWORD"])
        elif t in VENUE_STOPLIST:
            dropped.append([t, "VENUE_STOPLIST"])
        else:
            sig.append(t)
    return {"venueTokens": toks, "dropped": dropped, "venueSignificant": sig,
            "VS": " ".join(sig[:3]) if sig else None, "VT": sort_u8(set(sig))}


# ---------------------------------------------------------------- IDs (documented IdHash framing)

MNT1_TAG = "scholarchain.author-mention"


def frame(s):
    b = u8(s)
    return str(len(b)).encode("ascii") + b":" + b + b","


def mnt1(work_id, position, raw_name):
    pre = b"".join(frame(x) for x in [MNT1_TAG, "v1", work_id, str(position), raw_name])
    return "mnt1:" + hashlib.sha256(pre).hexdigest()[:32]


def placeholder(prefix, *parts):
    """Opaque placeholder IDs (venueId). The policy reads venueId only as a join key."""
    return prefix + ":" + hashlib.sha256(u8("placeholder\u0000" + "\u0000".join(parts))).hexdigest()[:32]


# ---------------------------------------------------------------- corpus (policy-term inputs)

DBLP_SNAP = "dblp-synthetic-5a-2026-11-08"
OA_SNAP = "openalex-synthetic-5a-2026-11-08"
WORK_NAMESPACES = ("doi", "openalex-work")
INS = "openalex-institution"


def src_ref(st, snap, rec):
    return {"sourceType": st, "snapshot": snap, "recordId": rec}


def same_src(a, b):
    return (a["sourceType"], a["snapshot"], a["recordId"]) == (
        b["sourceType"], b["snapshot"], b["recordId"])


class Corpus:
    """Works with inline authors and venueId (BK1 s1, BK2 s4), venue-v1 records per run (J01 and
    J02 venues), J02 associations, J03 observations."""

    def __init__(self, name):
        self.name = name
        self.works, self.venues, self.assocs, self.obs = [], [], [], []
        self._w = None

    def add_venue(self, run, name, venue_id=None, external=None):
        vid = venue_id or placeholder("scv1", run, name)
        self.venues.append({"run": run, "venueId": vid, "normalizedName": name,
                            "externalIds": external or []})
        self._w = None
        return vid

    def add_work(self, st, rec, title, year, names, venue=None, venue_id=None, raw=None,
                 snap=None):
        """venue: a folded venue name; a venue-v1 record is added to the run unless one with that
        venueId exists. venue_id: an explicit venueId, no venue record added."""
        snap = snap or (DBLP_SNAP if st == "DBLP" else OA_SNAP)
        wid = ("dblp:" if st == "DBLP" else "openalex:") + rec
        if venue is not None:
            vid = placeholder("scv1", st, venue)
            if not any(v["run"] == st and v["venueId"] == vid for v in self.venues):
                self.add_venue(st, venue, vid)
        else:
            vid = venue_id
        authors = []
        for i, n in enumerate(names):
            r = (raw or {}).get(i, n)
            authors.append({"mentionId": mnt1(wid, i, r), "position": i, "normalizedName": n,
                            "rawName": r})
        w = {"workId": wid, "source": src_ref(st, snap, rec), "normalizedTitle": title,
             "year": year, "venueId": vid, "authors": authors}
        self.works.append(w)
        self._w = None
        return w

    def associate(self, w, pos, to_id, kind="MENTION_INSTITUTION", source=None):
        a = w["authors"][pos]
        self.assocs.append({"kind": kind, "fromId": a["mentionId"], "toId": to_id,
                            "source": dict(source or w["source"])})

    def associate_work(self, w, to_id, kind):
        self.assocs.append({"kind": kind, "fromId": w["workId"], "toId": to_id,
                            "source": dict(w["source"])})

    def observe(self, ns, value, w, pos=None):
        kind, sid = ("WORK", w["workId"]) if pos is None else ("MENTION", w["authors"][pos]["mentionId"])
        self.obs.append({"namespace": ns, "normalizedValue": value, "subjectKind": kind,
                         "subjectId": sid, "source": dict(w["source"])})

    def index(self):
        if self._w is None:
            self._w, self._m, self._obs = {}, {}, {}
            for w in self.works:
                check(w["workId"] not in self._w, "duplicate workId " + w["workId"])
                self._w[w["workId"]] = w
                for a in w["authors"]:
                    check(a["mentionId"] not in self._m, "duplicate mentionId")
                    self._m[a["mentionId"]] = (w, a)
            for o in self.obs:
                if o["subjectKind"] == "WORK":
                    w = self._w.get(o["subjectId"])
                else:
                    hit = self._m.get(o["subjectId"])
                    w = hit[0] if hit else None
                if w is None or not same_src(w["source"], o["source"]):
                    raise IntegrityError("observation not on its subject's source")
                self._obs.setdefault((o["subjectKind"], o["subjectId"]), []).append(o)
        return self

    def work(self, wid):
        return self.index()._w[wid]

    def mention(self, mid):
        return self.index()._m[mid]

    def obs_of(self, kind, sid):
        return self.index()._obs.get((kind, sid), [])

    def source_of(self, kind, sid):
        return self.work(sid)["source"] if kind == "WORK" else self.mention(sid)[0]["source"]

    # ---- BK2 s5.1: VN(w), the join inside one run
    def vn(self, w):
        if w.get("venueId") is None:
            return None
        names = {v["normalizedName"] for v in self.venues
                 if v["run"] == w["source"]["sourceType"] and v["venueId"] == w["venueId"]}
        if len(names) != 1:
            raise IntegrityError("venue join for %s gives %d distinct names" % (w["workId"], len(names)))
        return names.pop()

    # ---- BK2 s6.1: IA(m)
    def ia(self, mid):
        w, _ = self.mention(mid)
        vals = set()
        for a in self.assocs:
            if a["kind"] != "MENTION_INSTITUTION" or a["fromId"] != mid:
                continue
            if not same_src(a["source"], w["source"]):
                raise IntegrityError("association provenance is not the mention's source")
            t = a["toId"]
            pre = "openalex:I"
            if t.startswith(pre) and len(t) > len(pre) and all(c in "0123456789" for c in t[len(pre):]):
                vals.add((INS, t[len("openalex:"):]))
        return sorted(vals, key=lambda p: (u8(p[0]), u8(p[1])))

    def to_json(self):
        return {"name": self.name, "works": self.works, "venues": self.venues,
                "associations": self.assocs, "observations": self.obs}

    @staticmethod
    def from_json(j):
        c = Corpus(j["name"])
        for w in j["works"]:
            w = dict(w)
            w.setdefault("venueId", None)
            c.works.append(w)
        c.venues = list(j.get("venues", []))
        c.assocs = list(j.get("associations", []))
        c.obs = list(j.get("observations", []))
        return c


# ---------------------------------------------------------------- BK1 s5-s6 values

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
    out = set()
    for a in w["authors"]:
        if a["position"] != m["position"]:
            f = analyze_name(a["normalizedName"])["family"]
            if f is not None:
                out.add(f)
    return out


# ---------------------------------------------------------------- families, tags, levels (BK2 s7)

KIND = {"R1": "MENTION", "RX": "MENTION", "RW": "MENTION", "RA": "MENTION",
        "W1": "WORK", "W2": "WORK", "W3": "WORK", "WX": "WORK", "WV": "WORK"}
LAST = {"R1": 2, "RX": 0, "RW": 0, "RA": 0, "W1": 2, "W2": 2, "W3": 1, "WX": 0, "WV": 2}
TAGS = {"R1": ["R1", "R1F", "R1C"], "RX": ["RX"], "RW": ["RW"], "RA": ["RA"],
        "W1": ["W1", "W1Y", "W1YA"], "W2": ["W2", "W2A", "W2AY"], "W3": ["W3", "W3T"],
        "WX": ["WX"], "WV": ["WV", "WVA", "WVAT"]}
FAMILIES = {
    LABEL_V1: {"MENTION": ["R1", "RX", "RW"], "WORK": ["W1", "W2", "W3", "WX"]},
    LABEL_V2: {"MENTION": ["R1", "RX", "RW", "RA"], "WORK": ["W1", "W2", "W3", "WX", "WV"]},
}


def label_families(label):
    return FAMILIES[label]["MENTION"] + FAMILIES[label]["WORK"]


def opt(x):
    return "_" if x is None else x


def key_set(ctx, kind, sid, family, level):
    """K(subject, family, level): BK1 s8 for the seven v1 families, BK2 s5.4 and s6.2 for WV and RA.
    Distinct, sorted under UnsignedUtf8."""
    K = []
    if kind == "MENTION":
        w, m = ctx.mention(sid)
        nm = analyze_name(m["normalizedName"])
        f = nm["family"]
        if family == "R1" and level == 2:
            # The coauthors' names are inputs of R1C (BK1 s8); analyze them also when the mention
            # has no family and K is empty, so no input is skipped by a short cut (record 44).
            co_families(w, m)
        if family == "R1" and f is not None:
            if level == 0:
                K = ["R1|%s|%s" % (f, opt(nm["i1"]))]
            elif level == 1:
                K = ["R1F|%s|%s" % (f, opt(nm["g1"]))]
            else:
                K = ["R1C|%s|%s|%s" % (f, opt(nm["g1"]), c) for c in co_families(w, m)]
        elif family == "RX":
            K = ["RX|orcid|" + o["normalizedValue"] for o in ctx.obs_of("MENTION", sid)
                 if o["namespace"] == "orcid"]
        elif family == "RW" and f is not None:
            K = ["RW|%s|%s|%s|%s" % (o["namespace"], f, opt(nm["i1"]), o["normalizedValue"])
                 for o in ctx.obs_of("WORK", w["workId"]) if o["namespace"] in WORK_NAMESPACES]
        elif family == "RA" and f is not None:
            K = ["RA|%s|%s|%s|%s" % (ns, f, opt(nm["i1"]), v) for ns, v in ctx.ia(sid)]
    else:
        w = ctx.work(sid)
        ta = analyze_title(w["normalizedTitle"])
        y, ff = year_text(w), first_family(w)
        if family == "W1" and ta["T"] is not None:
            K = [["W1|" + ta["T"], "W1Y|%s|%s" % (ta["T"], opt(y)),
                  "W1YA|%s|%s|%s" % (ta["T"], opt(y), opt(ff))][level]]
        elif family == "W2" and ta["S"] is not None:
            K = [["W2|" + ta["S"], "W2A|%s|%s" % (ta["S"], opt(ff)),
                  "W2AY|%s|%s|%s" % (ta["S"], opt(ff), opt(y))][level]]
        elif family == "W3" and ff is not None and y is not None:
            if level == 0:
                K = ["W3|%s|%s" % (ff, y)]
            elif ta["s1"] is not None:
                K = ["W3T|%s|%s|%s" % (ff, y, ta["s1"])]
        elif family == "WX":
            K = ["WX|doi|" + o["normalizedValue"] for o in ctx.obs_of("WORK", sid)
                 if o["namespace"] == "doi"]
        elif family == "WV":
            vn = ctx.vn(w)
            if vn is not None:
                vs = analyze_venue(vn)["VS"]
                if vs is not None and y is not None:
                    K = [["WV|%s|%s" % (vs, y), "WVA|%s|%s|%s" % (vs, y, opt(ff)),
                          "WVAT|%s|%s|%s|%s" % (vs, y, opt(ff), opt(ta["s1"]))][level]]
    return sort_u8(set(K))


def outcome(family, level, K, p):
    """BK1 s11 (BK2 s8: unchanged, nine families). (None, None) is membership."""
    if not K:
        return ("NO_KEY" if level == 0 else "NO_FALLBACK_KEY"), 0
    if family == "R1" and level == 2 and len(K) > p["blockingMaxContextKeysPerMention"]:
        return "CONTEXT_KEY_OVERFLOW", len(K)
    if family != "R1" and len(K) > p["maxKeysPerSubject"]:
        return "TOO_MANY_KEYS", len(K)
    if any(len(u8(k)) > p["maxKeyBytes"] for k in K):
        return "KEY_TOO_LONG", len(K)
    return None, None


def level_rows(ctx, kind, sid, p, label, families=None):
    rows = []
    for fam in (families or FAMILIES[label][kind]):
        routable = True
        for level in range(LAST[fam] + 1):
            K = key_set(ctx, kind, sid, fam, level)
            for k in K:
                check("\u0000" not in k, "U+0000 in a key")
            oc, kc = outcome(fam, level, K, p)
            rows.append({"family": fam, "level": level, "keys": K,
                         "keyBytes": [len(u8(k)) for k in K], "routable": routable,
                         "membership": oc is None, "outcome": oc, "keyCount": kc})
            routable = routable and oc is None
    return rows


# ---------------------------------------------------------------- rootKeyText (BK1 s10, BK2 s9)

LAYOUTS = {
    ("R1", 0): ["TOKEN", "CP_"], ("R1", 1): ["TOKEN", "TOKEN_"],
    ("R1", 2): ["TOKEN", "TOKEN_", "TOKEN"],
    ("W1", 0): ["TLIST"], ("W1", 1): ["TLIST", "YEAR_"], ("W1", 2): ["TLIST", "YEAR_", "TOKEN_"],
    ("W2", 0): ["S"], ("W2", 1): ["S", "TOKEN_"], ("W2", 2): ["S", "TOKEN_", "YEAR_"],
    ("W3", 0): ["TOKEN", "YEAR"], ("W3", 1): ["TOKEN", "YEAR", "TOKEN"],
    ("WV", 0): ["S", "YEAR"], ("WV", 1): ["S", "YEAR", "TOKEN_"],
    ("WV", 2): ["S", "YEAR", "TOKEN_", "TOKEN_"],
}


def is_token(c):
    flags = [is_letter_or_digit(ch) for ch in c]
    return len(c) > 0 and all(flags)


def is_tlist(c, max_tokens=None):
    parts = c.split(" ")
    flags = [is_token(x) for x in parts]
    return all(flags) and (max_tokens is None or len(parts) <= max_tokens)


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


def root_key_text(label, family, level, key_text):
    """Returns (root or None, reason). The reason is informational only."""
    U.note(key_text)
    U.note(unicodedata.normalize("NFD", key_text))  # 4C-ER-C1 reading, BK2 s2 item 3
    U.note(unicodedata.normalize("NFC", key_text))
    for ch in key_text:
        gc(ch)
    if family not in label_families(label):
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
    if family in ("RW", "RA"):
        parts = key_text.split("|", 4)
        if len(parts) != 5:
            return None, "count"
        tag, ns, fam, cp, value = parts
        ns_ok = (ns in WORK_NAMESPACES) if family == "RW" else (ns == INS)
        checks = [(tag == family, "tag"), (ns_ok, "NS" if family == "RW" else "INS"),
                  (is_class(fam, "TOKEN"), "TOKEN"), (is_class(cp, "CP_"), "CP-or-_"),
                  (value != "", "VALUE")]
        for ok, nm in checks:
            if not ok:
                return None, nm
        return key_text, None
    comps = key_text.split("|")  # keeps every empty component
    classes = LAYOUTS[(family, level)]
    if len(comps) != 1 + len(classes):
        return None, "count"
    results = [is_class(c, cls) for c, cls in zip(comps[1:], classes)]
    if comps[0] != TAGS[family][level]:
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
    if family == "W3":
        return "W3|%s|%s" % (comps[1], comps[2]), None
    return "WV|%s|%s" % (comps[1], comps[2]), None


# ---------------------------------------------------------------- CF2 catalog and new features

ALL_MISSING = ["MISSING_LEFT", "MISSING_RIGHT", "MISSING_BOTH", "PRESENT"]
AS_V1 = "as v1"
MENTION_CATALOG_V2 = [("affiliation.institutionInter", "COUNT", ALL_MISSING)] + [
    (n, k, AS_V1) for n, k in [
        ("coauthor.keyInter", "COUNT"), ("coauthor.keyUnion", "COUNT"),
        ("exactId.conflictsLeft", "COUNT"), ("exactId.conflictsRight", "COUNT"),
        ("exactId.orcidDisjoint", "FLAG"), ("exactId.orcidShared", "FLAG"),
        ("name.familyEditDistance", "DISTANCE"), ("name.familyEqual", "FLAG"),
        ("name.firstGivenEqual", "FLAG"), ("name.foldedEqual", "FLAG"),
        ("name.initialsCompatible", "FLAG"), ("name.tokenInter", "COUNT"),
        ("name.tokenUnion", "COUNT"), ("position.left", "COUNT"), ("position.right", "COUNT"),
        ("teamSize.left", "COUNT"), ("teamSize.right", "COUNT"), ("work.exactIdShared", "FLAG"),
        ("work.titleTokenInter", "COUNT"), ("work.titleTokenUnion", "COUNT"),
        ("work.yearDistance", "DISTANCE")]]
WORK_CATALOG_V2 = [(n, k, AS_V1) for n, k in [
    ("authors.countLeft", "COUNT"), ("authors.countRight", "COUNT"),
    ("authors.firstFamilyEqual", "FLAG"), ("authors.keyInter", "COUNT"),
    ("authors.keyUnion", "COUNT"), ("authors.positionalFamilyEqualCount", "COUNT"),
    ("exactId.conflictsLeft", "COUNT"), ("exactId.conflictsRight", "COUNT"),
    ("exactId.doiDisjoint", "FLAG"), ("exactId.doiShared", "FLAG"),
    ("title.foldedEqual", "FLAG"), ("title.tokenCountLeft", "COUNT"),
    ("title.tokenCountRight", "COUNT"), ("title.tokenInter", "COUNT"),
    ("title.tokenUnion", "COUNT"), ("title.tokensEqual", "FLAG")]] + [
    ("venue.equal", "FLAG", ["NOT_APPLICABLE"]),
    ("venue.nameEqual", "FLAG", ALL_MISSING),
    ("venue.nameTokenInter", "COUNT", ALL_MISSING),
    ("venue.nameTokenUnion", "COUNT", ALL_MISSING),
    ("year.distance", "DISTANCE", AS_V1)]
NEW_OR_CHANGED = {"MENTION": ["affiliation.institutionInter"],
                  "WORK": ["venue.equal", "venue.nameEqual", "venue.nameTokenInter",
                           "venue.nameTokenUnion"]}
BANNED = ["score", "confidence", "probability", "decision", "accept", "reject", "threshold",
          "same", "identity", "resolved", "link"]


def missing_status(absent_l, absent_r):
    if absent_l and absent_r:
        return "MISSING_BOTH"
    if absent_l:
        return "MISSING_LEFT"
    if absent_r:
        return "MISSING_RIGHT"
    return "PRESENT"


def feat(name, kind, status, value=None):
    return {"name": name, "kind": kind, "status": status,
            "value": value if status == "PRESENT" else None}


def venue_features(vn_l, vn_r):
    """CF2 s4 entries 17-20. Reads VN only (never VS, the year or venueId).

    Every present VN is an input of entries 18-20 ("Inputs: VN(L), VN(R)"), also when the other
    side's VN is absent and the status is MISSING_*. Each present VN is therefore tokenized before
    the status decides the value, so its code points (input, NFD, NFC) are recorded (work order
    5A-TE-3, record phase-5a/44 ruling on F-1; the harness obligation is the gate)."""
    st = missing_status(vn_l is None, vn_r is None)
    al = analyze_venue(vn_l) if vn_l is not None else None
    ar = analyze_venue(vn_r) if vn_r is not None else None
    out = [feat("venue.equal", "FLAG", "NOT_APPLICABLE")]
    if st != "PRESENT":
        return out + [feat("venue.nameEqual", "FLAG", st), feat("venue.nameTokenInter", "COUNT", st),
                      feat("venue.nameTokenUnion", "COUNT", st)]
    vl, vr = set(al["VT"]), set(ar["VT"])
    return out + [feat("venue.nameEqual", "FLAG", "PRESENT", 1 if vn_l == vn_r else 0),
                  feat("venue.nameTokenInter", "COUNT", "PRESENT", len(vl & vr)),
                  feat("venue.nameTokenUnion", "COUNT", "PRESENT", len(vl | vr))]


def institution_inter(ia_l, ia_r):
    """CF2 s3 entry 1 (redefined). A pair equals another only when both parts are equal."""
    st = missing_status(len(ia_l) == 0, len(ia_r) == 0)
    v = len(set(map(tuple, ia_l)) & set(map(tuple, ia_r))) if st == "PRESENT" else None
    return feat("affiliation.institutionInter", "COUNT", st, v)


def order_pair(a, b):
    return (a, b) if u8(a) < u8(b) else (b, a)


# ---------------------------------------------------------------- blocks and routing (BK1 s12, BK2 s8)

def simulate(ctx, family, subject_ids, p):
    """Blocks of ONE family only, with dispositions, level routing and the P1 pairs those blocks
    produce. Pairs from other families of the same run are out of scope here."""
    kind = KIND[family]
    current = sort_u8(set(subject_ids))
    levels, cands = [], {}
    for level in range(LAST[family] + 1):
        if not current:
            break
        blocks, noblock = {}, []
        for sid in current:
            K = key_set(ctx, kind, sid, family, level)
            oc, kc = outcome(family, level, K, p)
            if oc is not None:
                noblock.append({"subjectId": sid, "outcome": oc, "keyCount": kc})
            else:
                for k in K:
                    blocks.setdefault(k, set()).add(sid)
        nxt, out = set(), []
        for k in sort_u8(blocks):
            mem = sort_u8(blocks[k])
            n = len(mem)
            if n > p["blockingMaxBlockSize"]:
                disp = "OVERSIZE_REKEYED" if level < LAST[family] else "OVERSIZE_UNEXPANDED"
            elif n == 1:
                disp = "SINGLETON"
            else:
                disp = "EXPANDED"
            if disp == "OVERSIZE_REKEYED":
                nxt.update(mem)
            by_src = {"DBLP": [], "OPENALEX": []}
            for s in mem:
                by_src[ctx.source_of(kind, s)["sourceType"]].append(s)
            b = {"keyText": k, "memberCount": n, "disposition": disp,
                 "sourceCounts": {"DBLP": len(by_src["DBLP"]), "OPENALEX": len(by_src["OPENALEX"])}}
            if n <= 20:
                b["members"] = mem
            else:
                b["memberDigest"] = hashlib.sha256(u8("\n".join(mem))).hexdigest()
            if disp == "EXPANDED":
                pairs = sorted((order_pair(d, o) for d in by_src["DBLP"] for o in by_src["OPENALEX"]),
                               key=lambda q: (u8(q[0]), u8(q[1])))
                b["crossSourcePairs"] = [list(q) for q in pairs]
                nd, no = len(by_src["DBLP"]), len(by_src["OPENALEX"])
                b["withinSourcePairCount"] = nd * (nd - 1) // 2 + no * (no - 1) // 2
                for q in pairs:
                    cands.setdefault(q, []).append(k)
            out.append(b)
        levels.append({"level": level, "blocks": out, "noBlock": noblock})
        current = sort_u8(nxt)
    clist = [{"leftId": q[0], "rightId": q[1], "citingKeys": sort_u8(v)}
             for q, v in sorted(cands.items(), key=lambda kv: (u8(kv[0][0]), u8(kv[0][1])))]
    return levels, clist


# ---------------------------------------------------------------- counters (BK2 s8, arithmetic only)

def counter_names(label):
    fams = label_families(label)
    order = [f for f in ["R1", "RX", "RW", "RA", "W1", "W2", "W3", "WX", "WV"] if f in fams]
    names = [("NO_KEY", f) for f in order] + [("KEY_TOO_LONG", f) for f in order]
    names += [("TOO_MANY_KEYS", f) for f in order if f != "R1"]
    names += [("NO_FALLBACK_KEY", "R1"), ("NO_FALLBACK_KEY", "W3"), ("CONTEXT_KEY_OVERFLOW", "R1")]
    return names


def level_catalog_size(label):
    return 9 + len(label_families(label)) + len(counter_names(label)) + 4 + 3


# ================================================================ vector content (all SYNTHETIC)

DEFAULT = {"maxKeysPerSubject": 16, "maxKeyBytes": 1024, "blockingMaxContextKeysPerMention": 100}


def P(**kw):
    p = dict(DEFAULT)
    p.update(kw)
    return p


class Built:
    """Holds the corpora and the named subjects of the vector set."""

    def __init__(self):
        self.c = Corpus("v2-main")
        self.n = {}  # name -> work dict


def build_main():
    B = Built()
    c = B.c
    add = c.add_work
    # BK2 s14.1 V1, V1'
    B.n["V1"] = add("DBLP", "journals/synthetic/Aligner2020", "a fast aligner for short reads", 2020,
                    ["smith, jane"], venue="bioinformatics")
    B.n["V1'"] = add("OPENALEX", "W9200000001", "a fast aligner for short reads", 2020,
                     ["smith, jane"], venue="bioinformatics", raw={0: "Jane Smith"})
    c.venues[-1]["externalIds"] = [["openalex", "S9000101"]]
    # V2, V2'
    B.n["V2"] = add("DBLP", "conf/synthetic/QueryOpt2019", "query optimization revisited", 2019,
                    ["chen, li"], venue="sigmod conference")
    B.n["V2'"] = add("OPENALEX", "W9200000002", "query optimization revisited", 2019, ["chen, li"],
                     venue="proceedings of the 2019 international conference on management of data")
    # V3, V3'
    B.n["V3"] = add("DBLP", "books/synthetic/Handbook2018-ch3", "planar graph colouring", 2018,
                    ["kumar, ravi"], venue="handbook of graph theory")
    B.n["V3'"] = add("OPENALEX", "W9200000003", "planar graph colouring", 2018, ["kumar, ravi"],
                     venue="lecture notes in computer science")
    # V4
    B.n["V4"] = add("DBLP", "conf/synthetic/Xy2021", "consistent snapshots", 2021, ["ito, ken"],
                    venue="25th annual symposium on x|y systems")
    # V5
    B.n["V5"] = add("DBLP", "conf/synthetic/Proc2020", "generic workshop paper", 2020, ["roe, ann"],
                    venue="proceedings")
    B.n["V5'"] = add("OPENALEX", "W9200000005", "generic workshop paper", 2020, ["roe, ann"],
                     venue="proceedings")
    # V6
    B.n["V6"] = add("DBLP", "journals/synthetic/NoYear", "sequence alignment heuristics", None,
                    ["smith, jane"], venue="bioinformatics")
    # V7 (DBLP book under dblp-slice-v2: J01 gives it no venue) and an OpenAlex partner
    B.n["V7"] = add("DBLP", "books/synthetic/Book2020", "a fast aligner for short reads", 2020,
                    ["smith, jane"])
    B.n["V7p"] = add("OPENALEX", "W9200000007", "a fast aligner for short reads", 2020,
                     ["smith, jane"], venue="bioinformatics")
    # V8
    B.n["V8"] = add("DBLP", "journals/synthetic/Anon2020", "on the", 2020, [], venue="bioinformatics")
    # F8, F9 partners (OpenAlex with blank display name / no primary_location: venueId None)
    B.n["F8r"] = add("OPENALEX", "W9200000008", "a fast aligner for short reads", 2020,
                     ["smith, jane"])
    B.n["F9l"] = add("DBLP", "phd/synthetic/Thesis2020", "a fast aligner for short reads", 2020,
                     ["smith, jane"])
    # F4, F5
    B.n["F4l"] = add("DBLP", "journals/synthetic/Dke2017", "schema matching at scale", 2017,
                     ["rahm, erhard"], venue="data and knowledge engineering")
    B.n["F4r"] = add("OPENALEX", "W9200000004", "schema matching at scale", 2017, ["rahm, erhard"],
                     venue="data & knowledge engineering")
    B.n["F5l"] = add("DBLP", "journals/synthetic/Dke2017b", "schema matching at scale", 2017,
                     ["rahm, erhard"], venue="data knowl. eng.")
    # V9: F10 folded-name collision. a and b share ONE venueId with two external S IDs.
    B.n["V9d"] = add("DBLP", "journals/synthetic/Sys2021", "elastic queues", 2021, ["park, min"],
                     venue="journal of systems")
    vid = c.add_venue("OPENALEX", "journal of systems", placeholder("scv1", "OPENALEX", "journal of systems"),
                      [["openalex", "S9000001"]])
    c.add_venue("OPENALEX", "journal of systems", vid, [["openalex", "S9000002"]])
    B.n["V9a"] = add("OPENALEX", "W9200000091", "elastic queues", 2021, ["park, min"], venue_id=vid)
    B.n["V9b"] = add("OPENALEX", "W9200000092", "elastic queues revisited", 2021, ["lee, jo"],
                     venue_id=vid)
    # Run scoping: one venueId string present in BOTH runs' venue files with different names.
    shared = "scv1:00000000000000000000000000000001"
    c.add_venue("DBLP", "alpha letters", shared)
    c.add_venue("OPENALEX", "beta letters", shared)
    B.n["RUNd"] = add("DBLP", "journals/synthetic/Alpha2022", "run scoped join", 2022, ["kim, su"],
                      venue_id=shared)
    B.n["RUNo"] = add("OPENALEX", "W9200000093", "run scoped join", 2022, ["kim, su"], venue_id=shared)

    # ---- adversarial venue names (all year 2022 unless stated)
    adv = [
        ("SUPP", "\U0001D7CE \U0001D7CF\U0001D7D0th international workshop on \U0001D7CEx graphs"),
        ("SUPPND", "\U0001D7CE\U0001D7CF \U0001D7D0\U0001D7D1\U0001D7D2"),
        ("ORD1", "1st 2nd 3rd 4th 11th 0th 21nd systems"),
        ("ORD2", "25ths 1st2 th st nd rd systems"),
        ("ORD3", "١٢th ２０１９ १st systems"),
        ("ORD4", "1ˢᵗ 25²nd x²th systems"),
        ("ORD5", "\U0001D7CF\U0001D7D0rd \U0001D7CFt\U0001D7D0h systems"),
        ("STOPONLY", "the international conference"),
        ("NUMONLY", "2019"),
        ("PROC2019", "proceedings 2019"),
        ("ALLDROP", "proceedings of the 25th annual international symposium"),
        ("EXACT", "conferences and workshop proceedings of ieee transactions"),
        ("DIACR", "conférence internationale sur les systèmes"),
        ("SEP", "data_base|systems\u0000journal"),
        ("APOS", "o'reilly’s conference"),
        ("DUP", "systems systems systems systems"),
        ("CJK", "计算机学报"),
        ("CYR", "журнал систем"),
        ("ABBR", "proc. intl. conf. j. symp. vldb"),
        ("MULLER1", "müller memorial lectures"),
        ("MULLER2", "muller memorial lectures"),
    ]
    for i, (tag, vn) in enumerate(adv):
        B.n[tag] = add("DBLP", "conf/synthetic/Adv%02d" % i, "adversarial venue case %d" % i, 2022,
                       ["doe, john"], venue=vn)
    B.n["SUPPo"] = add("OPENALEX", "W9200000100", "adversarial venue case 0", 2022, ["doe, john"],
                       venue="\U0001D7CEx graphs")
    B.n["LONG"] = add("DBLP", "conf/synthetic/Long", "long venue", 2022, ["doe, john"],
                      venue="pneumonoultramicroscopic supercalifragilistic antidisestablishmentarian")
    B.n["NOYEAR2"] = add("OPENALEX", "W9200000101", "sequence alignment heuristics", None,
                         ["smith, jane"], venue="bioinformatics")

    # ---- MENTION subjects for RA (BK2 s14.2 and adversarial)
    m = add("OPENALEX", "W9200000201", "deep alignment of sequences", 2020, ["li, wei", "anna schmidt"])
    for i in (1, 2, 3):
        c.associate(m, 0, "openalex:I900000%d" % i)
    c.observe("doi", "10.5555/ra.1", m)
    B.n["M142"] = m
    B.n["M142b"] = add("OPENALEX", "W9200000202", "graph alignment", 2021, ["li, wei"])
    c.associate(B.n["M142b"], 0, "openalex:I9000001")
    B.n["MDBLP"] = add("DBLP", "conf/synthetic/WeiLi2020", "deep alignment of sequences", 2020,
                       ["wei li", "anna schmidt"])
    c.observe("doi", "10.5555/ra.1", B.n["MDBLP"])
    # CF2 A1 and A2: an OpenAlex mention with one institution, on the right (A1) and on the left
    # (A2) of the DBLP mention under PairOrder. mnt1 is a hash, so the record number is searched.
    dm = mention_id(B.n["MDBLP"])
    for tag, oa_left in (("A1o", False), ("A2o", True)):
        for k in range(300, 400):
            rec = "W9200000%03d" % k
            mid = mnt1("openalex:" + rec, 0, "li, wei")
            if (u8(mid) < u8(dm)) == oa_left and not any(w["workId"] == "openalex:" + rec for w in c.works):
                B.n[tag] = add("OPENALEX", rec, "deep alignment of sequences", 2020, ["li, wei"])
                c.associate(B.n[tag], 0, "openalex:I9000001")
                break
        check(tag in B.n, "no record number realizes " + tag)
    B.n["M0001"] = add("OPENALEX", "W9200000203", "numbers only author", 2020, ["0001"])
    c.associate(B.n["M0001"], 0, "openalex:I9000001")
    B.n["MBAD"] = add("OPENALEX", "W9200000204", "malformed institution ids", 2020, ["li, wei"])
    for t in ["openalex:I", "openalex:i9000004", "openalex:I９０", "openalex:I٩",
              "ror:05abcde12", "openalex:S9000001", "openalex:I9000005x", "I9000006",
              "openalex:I 9000007"]:
        c.associate(B.n["MBAD"], 0, t)
    c.associate_work(B.n["MBAD"], "openalex:T9000001", "WORK_TOPIC")
    B.n["MDUP"] = add("OPENALEX", "W9200000205", "duplicate institution targets", 2020,
                      ["li, wei"])
    for t in ["openalex:I9000002", "openalex:I9000002", "openalex:I9", "openalex:I10",
              "openalex:I9000005x"]:
        c.associate(B.n["MDUP"], 0, t)
    B.n["MPIPE"] = add("OPENALEX", "W9200000206", "pipe in a name", 2020, ["li|wei"])
    c.associate(B.n["MPIPE"], 0, "openalex:I9000001")
    B.n["MSUPP"] = add("OPENALEX", "W9200000207", "supplementary initial", 2020,
                       ["smith, \U00020000x"])
    c.associate(B.n["MSUPP"], 0, "openalex:I9000001")
    B.n["MNOGIVEN"] = add("OPENALEX", "W9200000208", "no given name", 2020, ["smith,"])
    c.associate(B.n["MNOGIVEN"], 0, "openalex:I9000001")
    B.n["MNOFAM"] = add("OPENALEX", "W9200000209", "empty family part", 2020, [", john"])
    c.associate(B.n["MNOFAM"], 0, "openalex:I9000001")
    B.n["M17"] = add("OPENALEX", "W9200000210", "seventeen institutions", 2020, ["li, wei"])
    for i in range(17):
        c.associate(B.n["M17"], 0, "openalex:I91000%02d" % i)
    B.n["MLONG"] = add("OPENALEX", "W9200000211", "long family", 2020,
                       ["pneumonoultramicroscopicsilicovolcanoconiosis, wei"])
    c.associate(B.n["MLONG"], 0, "openalex:I9000001")
    B.n["MOX"] = add("OPENALEX", "W9200000212", "orcid and institution", 2020, ["li, wei"])
    c.associate(B.n["MOX"], 0, "openalex:I9000003")
    c.observe("orcid", "0000-0002-1825-0097", B.n["MOX"], 0)
    return B


def mention_id(w, pos=0):
    return w["authors"][pos]["mentionId"]


def build_v10():
    """BK2 s14.1 V10: blockingMaxBlockSize = 2, four works key WV|systems|2021."""
    c = Corpus("v2-v10")
    ws = [c.add_work("DBLP", "journals/synthetic/V10-1", "graph partitioning", 2021, ["smith, ann"],
                     venue="systems"),
          c.add_work("OPENALEX", "W9200001001", "graph partitioning", 2021, ["smith, ann"],
                     venue="systems"),
          c.add_work("DBLP", "journals/synthetic/V10-2", "stream joins", 2021, ["lee, bo"],
                     venue="journal of systems"),
          c.add_work("OPENALEX", "W9200001002", "stream joins", 2021, ["lee, bo"],
                     venue="systems journal")]
    return c, ws


def build_v10b():
    """V10 extended: an L2 block that is still oversize ends OVERSIZE_UNEXPANDED."""
    c = Corpus("v2-v10b")
    ws = []
    for i in range(3):
        st = "DBLP" if i < 2 else "OPENALEX"
        rec = "journals/synthetic/V10b-%d" % i if st == "DBLP" else "W92000011%02d" % i
        ws.append(c.add_work(st, rec, "graph mining %d" % i, 2021, ["smith, ann"], venue="systems"))
    for i in range(2):
        st = "DBLP" if i == 0 else "OPENALEX"
        rec = "journals/synthetic/V10b-x%d" % i if st == "DBLP" else "W92000012%02d" % i
        ws.append(c.add_work(st, rec, "stream joins", 2021, ["smith, ann"], venue="systems"))
    return c, ws


BULK_GROUPS = [
    # (group, count, sourceType, record pattern, first author name or None, title pattern)
    ("A-no-author", 1, "DBLP", "journals/synthetic/js2021-a%04d", None, "fast graph search"),
    ("A-no-author", 1, "OPENALEX", "W93000%05d", None, "fast graph search"),
    ("B-distinct-ff", 799, "DBLP", "journals/synthetic/js2021-b%04d", "jane x%04d", "paper b%04d"),
    ("C1-wang-graph", 1049, "DBLP", "journals/synthetic/js2021-c%04d", "wei wang", "graph study c%04d"),
    ("C1-wang-graph", 1, "OPENALEX", "W93100%05d", "wei wang", "graph study o%04d"),
    ("C2-wang-unique", 148, "DBLP", "journals/synthetic/js2021-u%04d", "wei wang", "topic%04d study"),
    ("C3-wang-pair", 1, "DBLP", "journals/synthetic/js2021-p%04d", "wei wang", "unique alignment"),
    ("C3-wang-pair", 1, "OPENALEX", "W93200%05d", "wei wang", "unique alignment"),
]
BULK_VENUE = "international journal of systems"
BULK_YEAR = 2021
BULK_BLOCK_SIZE = 1000


def build_bulk():
    """A 2,001-work venue at level 0 (BK2 PC-27; scoping record phase-5a/04 s A.2)."""
    c = Corpus("v2-venue-2001")
    for _, n, st, rec_pat, author_pat, title_pat in BULK_GROUPS:
        for i in range(n):
            names = [] if author_pat is None else [author_pat % i if "%" in author_pat else author_pat]
            title = title_pat % i if "%" in title_pat else title_pat
            c.add_work(st, rec_pat % i, title, BULK_YEAR, names, venue=BULK_VENUE)
    return c


def build_integrity():
    out = []
    c = Corpus("integrity-two-names")
    vid = "scv1:00000000000000000000000000000002"
    c.add_venue("DBLP", "name one", vid)
    c.add_venue("DBLP", "name two", vid)
    w = c.add_work("DBLP", "journals/synthetic/TwoNames", "two names", 2020, ["doe, jo"], venue_id=vid)
    out.append(("venue-join-two-distinct-names", c, "WORK", w["workId"]))
    c = Corpus("integrity-no-venue-record")
    w = c.add_work("DBLP", "journals/synthetic/NoRecord", "no venue record", 2020, ["doe, jo"],
                   venue_id="scv1:00000000000000000000000000000003")
    out.append(("venue-join-zero-records", c, "WORK", w["workId"]))
    c = Corpus("integrity-association-source")
    w = c.add_work("OPENALEX", "W9200009001", "wrong provenance", 2020, ["li, wei"])
    c.associate(w, 0, "openalex:I9000001", source=src_ref("OPENALEX", OA_SNAP, "W9200009999"))
    out.append(("association-provenance-not-mention-source", c, "MENTION", mention_id(w)))
    return out


# ---------------------------------------------------------------- entry builders

RUN_PARAMETERS = ("maxKeysPerSubject", "maxKeyBytes", "blockingMaxContextKeysPerMention")


def refused_parameters(params):
    """BK2 s0 (as accepted, record phase-5a/72 edit 2; record phase-5a/43 OQ-V2-2): each run
    parameter is at least 1, the v1 domain (ruling OQ-2), and v2 defines no key and no outcome for
    a value outside it. Returns the parameters outside the domain, in RUN_PARAMETERS order."""
    return [k for k in RUN_PARAMETERS if params[k] < 1]


def keyset_entry(ctx, name, category, kind, sid, params, label=LABEL_V2, note=None):
    U.push()
    rows = level_rows(ctx, kind, sid, params, label)
    refused = refused_parameters(params)
    if refused:
        # Outside the domain the policy defines no key and no outcome, so a row names only the
        # (family, level) of the label's family list (BK2 s7) and claims nothing. The key inputs
        # were still classified above, so the entry's code point record covers its inputs, which
        # the JDK harness asserts for every keySets entry.
        rows = [{"family": r["family"], "level": r["level"], "keys": None, "keyBytes": None,
                 "routable": None, "membership": None, "outcome": None, "keyCount": None}
                for r in rows]
    e = {"name": name, "category": category, "corpus": ctx.name, "label": label,
         "subjectKind": kind, "subjectId": sid, "source": ctx.source_of(kind, sid),
         "params": dict(params), "levels": rows}
    if refused:
        e["boundsRefused"] = {"parameters": refused, "domain": "each run parameter >= 1",
                              "rule": "BK2 s0; record phase-5a/43 OQ-V2-2; v1 ruling OQ-2"}
    if kind == "WORK":
        w = ctx.work(sid)
        vn = ctx.vn(w)
        e["VN"] = vn
        if vn is not None:
            e["venue"] = analyze_venue(vn)
    else:
        e["IA"] = [list(x) for x in ctx.ia(sid)]
    if note:
        e["note"] = note
    e["codePoints"] = U.pop()
    return e


def venue_entry(name, category, vn, note=None):
    U.push()
    a = analyze_venue(vn)
    e = {"name": name, "category": category, "VN": vn}
    e.update(a)
    if note:
        e["note"] = note
    e["codePoints"] = U.pop()
    return e


def rkt_entry(name, category, label, family, level, key_text, note=None):
    U.push()
    root, reason = root_key_text(label, family, level, key_text)
    e = {"name": name, "category": category, "label": label, "family": family, "level": level,
         "keyText": key_text, "root": root, "noValueReason": reason}
    if note:
        e["note"] = note
    e["codePoints"] = U.pop()
    return e


def work_feature_entry(ctx, name, category, a, b, note=None):
    U.push()
    lid, rid = order_pair(a["workId"], b["workId"])
    L, R = ctx.work(lid), ctx.work(rid)
    vl, vr = ctx.vn(L), ctx.vn(R)
    e = {"name": name, "category": category, "corpus": ctx.name, "subjectKind": "WORK",
         "leftId": lid, "rightId": rid, "left": L["source"], "right": R["source"],
         "sides": {"leftVN": vl, "rightVN": vr},
         "features": venue_features(vl, vr)}
    if note:
        e["note"] = note
    e["codePoints"] = U.pop()
    return e


def mention_feature_entry(ctx, name, category, ma, mb, note=None):
    U.push()
    lid, rid = order_pair(ma, mb)
    il, ir = ctx.ia(lid), ctx.ia(rid)
    e = {"name": name, "category": category, "corpus": ctx.name, "subjectKind": "MENTION",
         "leftId": lid, "rightId": rid, "left": ctx.source_of("MENTION", lid),
         "right": ctx.source_of("MENTION", rid),
         "sides": {"leftIA": [list(x) for x in il], "rightIA": [list(x) for x in ir]},
         "features": [institution_inter(il, ir)]}
    if note:
        e["note"] = note
    e["codePoints"] = U.pop()
    return e


def sim_entry(ctx, name, category, family, subject_ids, params, note=None):
    U.push()
    levels, cands = simulate(ctx, family, subject_ids, params)
    e = {"name": name, "category": category, "corpus": ctx.name, "family": family,
         "params": dict(params), "subjectCount": len(set(subject_ids)), "levels": levels,
         "candidates": cands}
    if len(set(subject_ids)) <= 20:
        e["subjects"] = sort_u8(set(subject_ids))
    if note:
        e["note"] = note
    e["codePoints"] = U.pop()
    return e


# ---------------------------------------------------------------- the vector set

RKT_POLICY = [  # BK2 s14.3, (name, label, family, level, keyText, expected root or None)
    ("bk2-14.3-wv2", LABEL_V2, "WV", 2, "WVAT|bioinformatics|2020|smith|fast", "WV|bioinformatics|2020"),
    ("bk2-14.3-wv1", LABEL_V2, "WV", 1, "WVA|x y systems|2021|_", "WV|x y systems|2021"),
    ("bk2-14.3-ra0", LABEL_V2, "RA", 0, "RA|openalex-institution|li|w|I9000001",
     "RA|openalex-institution|li|w|I9000001"),
    ("bk2-14.3-wv0-stoplist", LABEL_V2, "WV", 0, "WV|proceedings|2020", "WV|proceedings|2020"),
    ("bk2-14.3-nv-s4", LABEL_V2, "WV", 0, "WV|a b c d|2020", None),
    ("bk2-14.3-nv-year", LABEL_V2, "WV", 0, "WV|systems|_", None),
    ("bk2-14.3-nv-count", LABEL_V2, "WV", 1, "WVA|systems|2021|_|", None),
    ("bk2-14.3-nv-level", LABEL_V2, "WV", 3, "WVAT|systems|2021|_|_", None),
    ("bk2-14.3-nv-ror", LABEL_V2, "RA", 0, "RA|ror|li|w|x", None),
    ("bk2-14.3-nv-value", LABEL_V2, "RA", 0, "RA|openalex-institution|li|w|", None),
    ("bk2-14.3-nv-v1-label", LABEL_V1, "WV", 0, "WV|systems|2021", None),
]

RKT_EDGE = [
    ("wv0-value", LABEL_V2, "WV", 0, "WV|x y systems|2021"),
    ("wv1-ff", LABEL_V2, "WV", 1, "WVA|systems|2021|smith"),
    ("wv2-both-placeholders", LABEL_V2, "WV", 2, "WVAT|systems|2021|_|_"),
    ("wv2-ff-placeholder", LABEL_V2, "WV", 2, "WVAT|systems|2021|_|graph"),
    ("wv1-year-placeholder", LABEL_V2, "WV", 1, "WVA|systems|_|smith"),
    ("wv2-year-placeholder", LABEL_V2, "WV", 2, "WVAT|systems|_|smith|fast"),
    ("wv0-empty-s", LABEL_V2, "WV", 0, "WV||2021"),
    ("wv0-trailing-space", LABEL_V2, "WV", 0, "WV|systems |2021"),
    ("wv0-double-space", LABEL_V2, "WV", 0, "WV|a  b|2021"),
    ("wv0-three-tokens", LABEL_V2, "WV", 0, "WV|a b c|2021"),
    ("wv0-two-digit-year", LABEL_V2, "WV", 0, "WV|systems|21"),
    ("wv0-fullwidth-year", LABEL_V2, "WV", 0, "WV|systems|２０２１"),
    ("wv0-year-range-not-checked", LABEL_V2, "WV", 0, "WV|systems|0999"),
    ("wv0-supplementary-nd-token", LABEL_V2, "WV", 0, "WV|\U0001D7CEx graphs|2021"),
    ("wv0-numeric-not-checked", LABEL_V2, "WV", 0, "WV|25th systems|2021"),
    ("wv1-stopword-not-checked", LABEL_V2, "WV", 1, "WVA|proceedings|2021|the"),
    ("wv1-wrong-tag", LABEL_V2, "WV", 1, "WV|systems|2021"),
    ("wv0-wrong-tag-count", LABEL_V2, "WV", 0, "WVA|systems|2021|smith"),
    ("wv2-six-components", LABEL_V2, "WV", 2, "WVAT|systems|2021|smith|fast|x"),
    ("wv1-space-in-token", LABEL_V2, "WV", 1, "WVA|systems|2021|a b"),
    ("wv2-empty-last", LABEL_V2, "WV", 2, "WVAT|systems|2021|smith|"),
    ("wv0-trailing-empty", LABEL_V2, "WV", 0, "WV|systems|2021|"),
    ("wv0-leading-pipe", LABEL_V2, "WV", 0, "|WV|systems|2021"),
    ("wv0-negative-level", LABEL_V2, "WV", -1, "WV|systems|2021"),
    ("wv0-hyphen", LABEL_V2, "WV", 0, "WV|sys-tems|2021"),
    ("wv0-precomposed", LABEL_V2, "WV", 0, "WV|müller|2021"),
    ("wv0-decomposed", LABEL_V2, "WV", 0, "WV|müller|2021"),
    ("wv0-underscore-s", LABEL_V2, "WV", 0, "WV|_|2021"),
    ("wv0-nul", LABEL_V2, "WV", 0, "WV|sys\u0000tems|2021"),
    ("wv0-lowercase-tag", LABEL_V2, "WV", 0, "wv|systems|2021"),
    ("ra0-pipe-in-value", LABEL_V2, "RA", 0, "RA|openalex-institution|li|w|I9000001|x"),
    ("ra0-cp-placeholder", LABEL_V2, "RA", 0, "RA|openalex-institution|li|_|I9000001"),
    ("ra0-cp-two", LABEL_V2, "RA", 0, "RA|openalex-institution|li|wo|I9000001"),
    ("ra0-family-placeholder", LABEL_V2, "RA", 0, "RA|openalex-institution|_|w|I9000001"),
    ("ra0-family-empty", LABEL_V2, "RA", 0, "RA|openalex-institution||w|I9000001"),
    ("ra0-three-pipes", LABEL_V2, "RA", 0, "RA|openalex-institution|li|w"),
    ("ra1-level", LABEL_V2, "RA", 1, "RA|openalex-institution|li|w|I9000001"),
    ("ra0-rw-tag", LABEL_V2, "RA", 0, "RW|openalex-institution|li|w|I9000001"),
    ("ra0-doi-ns", LABEL_V2, "RA", 0, "RA|doi|li|w|x"),
    ("ra0-openalex-work-ns", LABEL_V2, "RA", 0, "RA|openalex-work|li|w|x"),
    ("ra0-ns-case", LABEL_V2, "RA", 0, "RA|Openalex-institution|li|w|I9000001"),
    ("ra0-supplementary-cp", LABEL_V2, "RA", 0, "RA|openalex-institution|smith|\U00020000|I9000001"),
    ("ra0-grammar-not-checked", LABEL_V2, "RA", 0, "RA|openalex-institution|li|w|xyz"),
    ("ra0-v1-label", LABEL_V1, "RA", 0, "RA|openalex-institution|li|w|I9000001"),
    ("rw0-institution-ns-v2", LABEL_V2, "RW", 0, "RW|openalex-institution|li|w|I9000001"),
    ("w3-1-v2-label", LABEL_V2, "W3", 1, "W3T|obrien|1968|art"),
    ("wv-family-under-v1", LABEL_V1, "WV", 2, "WVAT|bioinformatics|2020|smith|fast"),
]


def build_vectors():
    B = build_main()
    c, n = B.c, B.n
    v = {"venueTokens": [], "keySets": [], "blocks": [], "features": [], "rootKeyText": [],
         "integrity": []}

    # ---- venue token vectors: every VN of the main corpus, plus policy-only strings
    seen = []
    for tag, w in n.items():
        vn = c.vn(w) if w["authors"] is not None else None
        if vn is not None and vn not in seen:
            seen.append(vn)
    extra = ["proceedings of the 2019 international conference on management of data",
             "data knowl. eng.", "", "???", "th", "1", "\U0001D7CE", "\U0001D7CEth", "\U0001D7CEx",
             "0th", "00th", "1sth", "1s", "st1"]
    for vn in seen + [x for x in extra if x not in seen]:
        v["venueTokens"].append(venue_entry("vn-%03d" % len(v["venueTokens"]), "venue-tokens", vn))

    # ---- key sets, default params, every subject of the main corpus
    for tag, w in n.items():
        v["keySets"].append(keyset_entry(c, "default-work-" + tag, "keys-default", "WORK",
                                         w["workId"], DEFAULT))
        for a in w["authors"]:
            v["keySets"].append(keyset_entry(c, "default-mention-%s-%d" % (tag, a["position"]),
                                             "keys-default", "MENTION", a["mentionId"], DEFAULT))
    # ---- key sets, outcome params
    L0 = len(u8(key_set(c, "WORK", n["LONG"]["workId"], "WV", 0)[0]))
    outcomes = [
        ("wv-key-too-long-l0", "WORK", n["LONG"]["workId"], P(maxKeyBytes=L0 - 1),
         "maxKeyBytes one below the WV L0 key: KEY_TOO_LONG keyCount 1, L1 and L2 not routable"),
        ("wv-key-equal-max-bytes", "WORK", n["LONG"]["workId"], P(maxKeyBytes=L0),
         "maxKeyBytes equal to the WV L0 key: membership at L0; L1 is longer: KEY_TOO_LONG"),
        ("wv-max-keys-zero", "WORK", n["V1"]["workId"], P(maxKeysPerSubject=0),
         "OQ-V2-2 (answered, record phase-5a/43; BK2 s0 as accepted, record phase-5a/72): "
         "maxKeysPerSubject 0 is outside the domain, so the bounds are refused and no row claims "
         "a key, a membership or an outcome"),
        ("wv-max-keys-one", "WORK", n["V1"]["workId"], P(maxKeysPerSubject=1),
         "BK2 s5.5: TOO_MANY_KEYS unreachable for WV with maxKeysPerSubject >= 1"),
        ("ra-14.2-max-keys-3", "MENTION", mention_id(n["M142"]), P(maxKeysPerSubject=3),
         "BK2 s14.2: |K| = 3 = maxKeysPerSubject, membership"),
        ("ra-14.2-max-keys-2", "MENTION", mention_id(n["M142"]), P(maxKeysPerSubject=2),
         "BK2 s14.2: TOO_MANY_KEYS keyCount 3; R1, RX, RW unchanged"),
        ("ra-17-institutions-default", "MENTION", mention_id(n["M17"]), DEFAULT,
         "17 institutions > maxKeysPerSubject 16: TOO_MANY_KEYS keyCount 17"),
        ("ra-17-institutions-max-17", "MENTION", mention_id(n["M17"]), P(maxKeysPerSubject=17),
         "17 institutions = maxKeysPerSubject: 17 keys"),
        ("ra-key-too-long", "MENTION", mention_id(n["MLONG"]), P(maxKeyBytes=60),
         "RA key above maxKeyBytes: KEY_TOO_LONG keyCount 1"),
        ("ra-key-equal-bytes", "MENTION", mention_id(n["MLONG"]),
         P(maxKeyBytes=len(u8(key_set(c, "MENTION", mention_id(n["MLONG"]), "RA", 0)[0]))),
         "RA key length equal to maxKeyBytes: membership (and other families may differ)"),
        ("ra-dup-max-keys-3", "MENTION", mention_id(n["MDUP"]), P(maxKeysPerSubject=3),
         "Duplicate associations collapse: IA has 3 distinct values, so 3 = max is membership"),
        ("ra-dup-max-keys-2", "MENTION", mention_id(n["MDUP"]), P(maxKeysPerSubject=2),
         "Duplicate associations collapse: keyCount is 3, not 4"),
    ]
    for name, kind, sid, p, note in outcomes:
        v["keySets"].append(keyset_entry(c, name, "outcomes", kind, sid, p, note=note))
    # The same subjects under the v1 label: no WV or RA row at all.
    for tag in ("V1", "M142"):
        w = n[tag]
        v["keySets"].append(keyset_entry(c, "label-v1-work-" + tag, "label-v1", "WORK", w["workId"],
                                         DEFAULT, label=LABEL_V1))
        v["keySets"].append(keyset_entry(c, "label-v1-mention-" + tag, "label-v1", "MENTION",
                                         mention_id(w), DEFAULT, label=LABEL_V1))

    # ---- blocks (one family each)
    v["blocks"].append(sim_entry(c, "bk2-14.1-v9-f10-collision", "blocks-policy", "WV",
                                 [n["V9d"]["workId"], n["V9a"]["workId"], n["V9b"]["workId"]],
                                 P(blockingMaxBlockSize=3),
                                 "BK2 V9: candidates (d, a) and (d, b); (a, b) within-source"))
    v["blocks"].append(sim_entry(c, "bk2-14.1-v1-v1prime", "blocks-policy", "WV",
                                 [n["V1"]["workId"], n["V1'"]["workId"]], P(blockingMaxBlockSize=3),
                                 "BK2 V1': a cross-source pair forms if the L0 block is EXPANDED"))
    v["blocks"].append(sim_entry(c, "bk2-14.1-v7-one-sided", "blocks-policy", "WV",
                                 [n["V7"]["workId"], n["V7p"]["workId"]], P(blockingMaxBlockSize=3),
                                 "BK2 V7: no pair forms through WV"))
    v["blocks"].append(sim_entry(c, "bk2-14.1-v2-abbreviation", "blocks-adversarial", "WV",
                                 [n["V2"]["workId"], n["V2'"]["workId"]], P(blockingMaxBlockSize=3),
                                 "abbreviation against full name: two singletons, no WV pair"))
    v["blocks"].append(sim_entry(c, "bk2-14.1-v3-series-vs-book", "blocks-adversarial", "WV",
                                 [n["V3"]["workId"], n["V3'"]["workId"]], P(blockingMaxBlockSize=3),
                                 "series against book: two singletons, no WV pair"))
    v["blocks"].append(sim_entry(c, "run-scoped-venue-join", "blocks-adversarial", "WV",
                                 [n["RUNd"]["workId"], n["RUNo"]["workId"]], P(blockingMaxBlockSize=3),
                                 "one venueId string in both runs: each joins inside its own run"))
    v["blocks"].append(sim_entry(c, "supplementary-nd-cross-source", "blocks-adversarial", "WV",
                                 [n["SUPP"]["workId"], n["SUPPo"]["workId"]], P(blockingMaxBlockSize=3),
                                 "U+1D7CE tokens dropped on one side: both key the same VS"))
    v["blocks"].append(sim_entry(c, "f4-and-ampersand", "blocks-adversarial", "WV",
                                 [n["F4l"]["workId"], n["F4r"]["workId"]], P(blockingMaxBlockSize=3),
                                 "CF2 F4 note: shared key WV|data knowledge engineering|2017"))
    v["blocks"].append(sim_entry(c, "bk2-14.2-ra-within-source", "blocks-policy", "RA",
                                 [mention_id(n["M142"]), mention_id(n["M142b"]),
                                  mention_id(n["MDBLP"])], P(blockingMaxBlockSize=3),
                                 "BK2 s14.2: two OpenAlex mentions of different works: counted, "
                                 "not emitted; the DBLP mention has no RA key"))
    v["blocks"].append(sim_entry(c, "ra-oversize-unexpanded", "blocks-adversarial", "RA",
                                 [mention_id(n["M142"]), mention_id(n["M142b"]), mention_id(n["MPIPE"]),
                                  mention_id(n["MOX"])], P(blockingMaxBlockSize=1),
                                 "RA has no ladder: an oversize block ends OVERSIZE_UNEXPANDED"))
    c10, w10 = build_v10()
    v["blocks"].append(sim_entry(c10, "bk2-14.1-v10-oversize-routing", "blocks-policy", "WV",
                                 [w["workId"] for w in w10], P(blockingMaxBlockSize=2),
                                 "BK2 V10: L0 OVERSIZE_REKEYED; L1 blocks of 2 EXPANDED"))
    c10b, w10b = build_v10b()
    v["blocks"].append(sim_entry(c10b, "bk2-14.1-v10-oversize-l2", "blocks-policy", "WV",
                                 [w["workId"] for w in w10b], P(blockingMaxBlockSize=2),
                                 "BK2 V10: an oversize L2 block is OVERSIZE_UNEXPANDED"))
    cb = build_bulk()
    v["blocks"].append(sim_entry(cb, "venue-2001-works-l0", "blocks-adversarial", "WV",
                                 [w["workId"] for w in cb.works], P(blockingMaxBlockSize=BULK_BLOCK_SIZE),
                                 "2,001 works of one venue and year: L0 OVERSIZE_REKEYED, L1 and L2 "
                                 "ladder, an OVERSIZE_UNEXPANDED L2 block of 1,050"))
    # keySets for a few bulk subjects
    for idx in (0, 1, 2, 801, 1850, 1999, 2000):
        w = cb.works[idx]
        v["keySets"].append(keyset_entry(cb, "bulk-work-%04d" % idx, "keys-bulk", "WORK", w["workId"],
                                         DEFAULT))

    # ---- features: CF2 s9.1 (policy), s9.2 (policy), adversarial
    wf = [
        ("cf2-9.1-F1", "features-policy", "V1", "V1'"),
        ("cf2-9.1-F2", "features-policy", "V2", "V2'"),
        ("cf2-9.1-F3", "features-policy", "V3", "V3'"),
        ("cf2-9.1-F4", "features-policy", "F4l", "F4r"),
        ("cf2-9.1-F5", "features-policy", "F5l", "F4r"),
        ("cf2-9.1-F6", "features-policy", "V5", "V5'"),
        ("cf2-9.1-F7", "features-policy", "V7", "V7p"),
        ("cf2-9.1-F8", "features-policy", "V1", "F8r"),
        ("cf2-9.1-F9", "features-policy", "F9l", "F8r"),
        ("cf2-9.1-F10-d-a", "features-policy", "V9d", "V9a"),
        ("cf2-9.1-F10-d-b", "features-policy", "V9d", "V9b"),
        ("v6-year-null-present", "features-adversarial", "V6", "V1'"),
        ("year-null-both-present", "features-adversarial", "V6", "NOYEAR2"),
        ("supplementary-nd-dropped", "features-adversarial", "SUPP", "SUPPo"),
        ("diacritics-folded-tokens", "features-adversarial", "MULLER1", "MULLER2"),
        ("duplicates-counted-once", "features-adversarial", "DUP", "V9a"),
        ("stoponly-vs-stoplist-only", "features-adversarial", "STOPONLY", "V5'"),
        ("numonly-vs-proc2019", "features-adversarial", "NUMONLY", "PROC2019"),
        ("run-scoped-join", "features-adversarial", "RUNd", "RUNo"),
        ("pipe-and-nul-in-venue", "features-adversarial", "SEP", "V9b"),
        ("v8-vs-v1prime", "features-adversarial", "V8", "V1'"),
    ]
    for name, cat, a, b in wf:
        v["features"].append(work_feature_entry(c, name, cat, n[a], n[b]))
    mf = [
        ("cf2-9.2-A1", "features-policy", mention_id(n["MDBLP"]), mention_id(n["A1o"])),
        ("cf2-9.2-A2", "features-policy", mention_id(n["A2o"]), mention_id(n["MDBLP"])),
        ("cf2-9.2-A3", "features-policy", mention_id(n["MDBLP"]), mention_id(n["V1'"])),
        ("no-family-side-still-present", "features-adversarial", mention_id(n["M0001"]),
         mention_id(n["M142b"])),
        ("cf2-9.2-A6", "features-policy", mention_id(n["M142"]), mention_id(n["MDBLP"])),
        ("present-shared-one", "features-adversarial", mention_id(n["M142"]), mention_id(n["M142b"])),
        ("present-disjoint-zero", "features-adversarial", mention_id(n["M142b"]), mention_id(n["MOX"])),
        ("present-duplicates", "features-adversarial", mention_id(n["MDUP"]), mention_id(n["M142"])),
        ("malformed-ids-missing", "features-adversarial", mention_id(n["MBAD"]), mention_id(n["M142"])),
        ("tooMany-side-still-carries-all", "features-adversarial", mention_id(n["M17"]),
         mention_id(n["MDBLP"])),
    ]
    for name, cat, a, b in mf:
        v["features"].append(mention_feature_entry(c, name, cat, a, b))

    # ---- rootKeyText
    for name, label, fam, lvl, kt, _ in RKT_POLICY:
        v["rootKeyText"].append(rkt_entry(name, "rootKeyText-policy-example", label, fam, lvl, kt))
    for name, label, fam, lvl, kt in RKT_EDGE:
        v["rootKeyText"].append(rkt_entry(name, "rootKeyText-edge", label, fam, lvl, kt))
    # derived: every key of every v2 keySets row
    seen_k = set()
    for e in list(v["keySets"]):
        for r in e["levels"]:
            for k in (r["keys"] or []):  # None: a refused entry claims no key (BK2 s0)
                if (e["label"], r["family"], r["level"], k) in seen_k:
                    continue
                seen_k.add((e["label"], r["family"], r["level"], k))
                v["rootKeyText"].append(rkt_entry("derived-%04d" % len(seen_k), "rootKeyText-derived",
                                                  e["label"], r["family"], r["level"], k))

    # ---- integrity failures (not policy cases)
    for name, ctx, kind, sid in build_integrity():
        try:
            level_rows(ctx, kind, sid, DEFAULT, LABEL_V2)
            res = None
        except IntegrityError as ex:
            res = str(ex)
        check(res is not None, "integrity case did not fail: " + name)
        v["integrity"].append({"name": name, "corpus": ctx.to_json(), "subjectKind": kind,
                               "subjectId": sid, "expect": "RUN_INTEGRITY_FAILURE",
                               "detail": res})

    v["corpora"] = [c.to_json(), c10.to_json(), c10b.to_json()]
    v["bulkCorpora"] = [{
        "name": cb.name, "venueNormalizedName": BULK_VENUE, "year": BULK_YEAR,
        "blockingMaxBlockSize": BULK_BLOCK_SIZE,
        "groups": [{"group": g, "count": k, "sourceType": st, "recordPattern": rp,
                    "firstAuthorPattern": ap, "titlePattern": tp} for g, k, st, rp, ap, tp in BULK_GROUPS],
        "expansion": "for each group in order, for i in 0..count-1: recordId = recordPattern % i "
                     "(printf %d with zero padding), workId = 'dblp:' or 'openalex:' + recordId, "
                     "authors = [] when firstAuthorPattern is null, else one author at position 0 "
                     "with normalizedName = rawName = firstAuthorPattern % i (no substitution when it "
                     "holds no %), title = titlePattern % i likewise, venueId joins to "
                     "venueNormalizedName in the work's own run",
        "workCount": len(cb.works),
        "workIdsSha256": hashlib.sha256(u8("\n".join(w["workId"] for w in cb.works))).hexdigest(),
    }]
    return v


# ---------------------------------------------------------------- v1 regression (T3)

def load_v1_vectors():
    p = os.path.join(RES, V1_VECTORS)
    with open(p, "rb") as fh:
        raw = fh.read()
    return json.loads(raw.decode("ascii")), hashlib.sha256(raw).hexdigest()


def v1_regression(record=True):
    """Yields (checkId, ok, detail). Every v1 keySets entry recomputed under both labels; every v1
    rootKeyText entry recomputed under both labels; every v1 candidate's catalog under v2."""
    doc, _ = load_v1_vectors()
    ctxs = {j["name"]: Corpus.from_json(j) for j in doc["corpora"]}
    out = []
    added = []
    for e in doc["keySets"]:
        ctx = ctxs[e["corpus"]]
        U.push()
        r1 = level_rows(ctx, e["subjectKind"], e["subjectId"], e["params"], LABEL_V1)
        r2 = level_rows(ctx, e["subjectKind"], e["subjectId"], e["params"], LABEL_V2)
        U.pop()
        v1fams = set(FAMILIES[LABEL_V1][e["subjectKind"]])
        r2v1 = [r for r in r2 if r["family"] in v1fams]
        r2new = [r for r in r2 if r["family"] not in v1fams]
        ok = (r1 == e["levels"]) and (r2v1 == e["levels"])
        det = "" if ok else "label v1 equal=%s, label v2 v1-family rows equal=%s" % (
            r1 == e["levels"], r2v1 == e["levels"])
        out.append(("v1-keySets/" + e["name"], ok, det))
        added.append({"name": e["name"], "addedRowsUnderV2": r2new})
    for e in doc["rootKeyText"]:
        res = {}
        for lab in (LABEL_V1, LABEL_V2):
            U.push()
            root, _ = root_key_text(lab, e["family"], e["level"], e["keyText"])
            cps = U.pop()
            res[lab] = (root, cps)
        ok = (res[LABEL_V1][0] == e["root"] and res[LABEL_V2][0] == e["root"]
              and res[LABEL_V1][1] == e["codePoints"])
        out.append(("v1-rootKeyText/" + e["name"], ok,
                    "" if ok else "got %r / %r want %r" % (res[LABEL_V1][0], res[LABEL_V2][0], e["root"])))
    for e in doc["candidates"]:
        v2 = v2_catalog_of_v1_candidate(e)
        names = [f["name"] for f in v2]
        want = MENTION_CATALOG_V2 if e["subjectKind"] == "MENTION" else WORK_CATALOG_V2
        ok = names == [x[0] for x in want] and names == sort_u8(names)
        v1map = {f["name"]: f for f in e["features"]}
        for f in v2:
            if f["name"] in v1map and f["name"] not in NEW_OR_CHANGED[e["subjectKind"]]:
                ok = ok and f == v1map[f["name"]]
            if f["name"] == "venue.equal":
                ok = ok and f == v1map[f["name"]]
        out.append(("v1-candidates-under-v2/" + e["name"], ok, ""))
    return out, added


def v2_catalog_of_v1_candidate(e):
    """CF2 s9.2 last paragraph: the other v1 entries are unchanged; v1 corpora carry no venueId and
    no association, so IA is empty and VN absent on both sides."""
    out = []
    for f in e["features"]:
        if f["name"] == "affiliation.institutionInter":
            out.append(institution_inter([], []))
        else:
            out.append(dict(f))
    if e["subjectKind"] == "WORK":
        out += [f for f in venue_features(None, None) if f["name"] != "venue.equal"]
    return sorted(out, key=lambda f: u8(f["name"]))


# ---------------------------------------------------------------- document

WORK_ORDER_LINEAGE = ("5A-TE-1 (phase-5a/18); repaired 5A-TE-3 (phase-5a/45); re-pinned 5A-TE-5 "
                      "(phase-5a/75); metadata 5A-TE-6 (phase-5a/84)")
POLICY_STATUS = ("ACCEPTED by human order phase-5a/68 (blocking-key-v2 and candidate-features-v2, "
                 "including PC-23 to PC-35); frozen texts of record phase-5a/72, sha256 in "
                 "policySha256")

# OQ-V2-1 to OQ-V2-3 were raised by 5A-TE-1 against the reviewed DRAFT texts; their questions keep
# that reading in the past tense. Answers: consult record phase-5a/43 (decided), then the accepted
# wording of record phase-5a/72 (edits 2, 6, 17). Work order 5A-TE-6 recorded them.
OPEN_QUESTIONS = [
    {"id": "OQ-V2-1", "owner": "entity-resolution-engineer",
     "question": "The reviewed CF2 s9.2 said the CF1 s9 worked example adds the three venue.name* "
                 "entries 'computed from the two works' VN'. CF1 s9 states no venue. This file "
                 "treats both VN as absent (MISSING_BOTH), as for every v1 corpus work, which has "
                 "no venueId.",
     "status": "ANSWERED",
     "answer": "Decided in record phase-5a/43: CF1 s9 has no venue, so all three venue.name* "
               "entries are MISSING_BOTH, as this file has them. The accepted CF2 s9.2 states it "
               "(record phase-5a/72, edit 17). No value in this file changed."},
    {"id": "OQ-V2-2", "owner": "entity-resolution-engineer (policy); hadoop-engineer (parameter range)",
     "question": "BK2 s5.5 and s8 say TOO_MANY_KEYS is unreachable for WV 'when maxKeysPerSubject "
                 ">= 1'. Whether 0 was admissible was not stated in the reviewed text (v1 OQ-2). "
                 "Up to 5A-TE-5, entry wv-max-keys-zero applied the s11 comparison literally with 0.",
     "status": "ANSWERED",
     "answer": "Decided in record phase-5a/43: maxKeysPerSubject = 0 is outside the domain, as the "
               "v1 OQ-2 ruling; the bounds are refused and no key verdict is claimed. The accepted "
               "BK2 s0 states that each run parameter is at least 1 and that v2 defines no key and "
               "no outcome outside that domain (record phase-5a/72, edit 2). Under 5A-TE-6, entry "
               "wv-max-keys-zero records only that the bounds are refused."},
    {"id": "OQ-V2-3", "owner": "entity-resolution-engineer",
     "question": "The reviewed BK2 s6.1 made an association whose provenance is not the mention's "
                 "source a run integrity failure. This file applies that check to every "
                 "MENTION_INSTITUTION association whose fromId is the mention, whatever its toId "
                 "form, and ignores associations of any other kind. An orphan association (fromId "
                 "names no mention) is not exercised.",
     "status": "ANSWERED",
     "answer": "Clarified in record phase-5a/43 with no value change: the accepted BK2 s6.1 "
               "applies the provenance check to every MENTION_INSTITUTION association whose fromId "
               "is the mention, whatever its toId, which is this file's reading (record "
               "phase-5a/72, edit 6). An association naming no mention of the bound run enters no "
               "IA; whether it fails the run is hadoop-engineer's integrity rule, not exercised "
               "here."},
    {"id": "OQ-V2-4", "owner": "hadoop-engineer",
     "question": "Block 'withinSourcePairCount' is the number of same-source member pairs of an "
                 "EXPANDED block of one family, informational only. The counter that P1 'counted' "
                 "maps to, and its deduplication across blocks, are hadoop-engineer's (JOBS.md)."},
]

CONVENTIONS = [
    "SYNTHETIC. Every work, mention, venue, institution and identifier in this file is made up. "
    "Institution IDs I9000001-I9000003 and source IDs S9000001, S9000002 follow BK2 s14.",
    "The file is ASCII. Every non-ASCII code point is a JSON \\u escape; a supplementary code point "
    "is a surrogate-pair escape. Strings are code point sequences.",
    "Key lists, VT, IA and member lists are sorted under unsigned UTF-8 byte order. venueTokens and "
    "venueSignificant keep policy order and repeats.",
    "keySets rows use the v1 row schema: 'outcome' null with 'membership' true and 'keyCount' null "
    "is membership; otherwise the BK1 s11 outcome and keyCount. 'routable' is true when every "
    "lower level of the family had membership. Rows follow BK2 s7 family order for the entry's "
    "label: MENTION R1, RX, RW, RA; WORK W1, W2, W3, WX, WV (v1 label: no RA, no WV).",
    "venueId values are opaque placeholders (the policy reads venueId only as a join key inside "
    "one run, BK2 s5.1); 'run' on a venue record is the sourceType of the run whose venues file "
    "holds it; externalIds are carried for the F10 collision and never read.",
    "mentionId is mnt1 over (workId, position, rawName) under the documented IdHash framing; "
    "rawName is not a policy input.",
    "blocks: one family per entry. Dispositions and routing per BK1 s12 and BK2 s8. "
    "crossSourcePairs are the P1 pairs of EXPANDED blocks of that family only, in PairOrder. "
    "memberDigest (blocks above 20 members) is SHA-256 hex of the UTF-8 member IDs, sorted, "
    "joined by U+000A: a test-engineer digest, not CandidateDigest.",
    "features: only the entries that CF2 adds or changes (venue.equal, venue.nameEqual, "
    "venue.nameTokenInter, venue.nameTokenUnion; affiliation.institutionInter). Every other entry "
    "is v1's (candidate-vectors.independent.json).",
    "rootKeyText: 'root' null means no value; 'noValueReason' is informational only.",
    "codePoints in an entry: every code point classified or normalized for it (inputs, NFD, NFC, "
    "intermediate forms; rootKeyText inputs with their NFD and NFC), uppercase hex. "
    "unicode.codePoints: the General Category and NFD used for each, under "
    "environment.unidataVersion; the JDK harness must assert every one (BK2 s2).",
    "integrity: run integrity failures (BK2 s5.1, s6.1), not policy cases; no key or feature value.",
]


def counts_of(doc):
    c = {}
    for sect in ("venueTokens", "keySets", "blocks", "features", "rootKeyText", "integrity"):
        for e in doc[sect]:
            k = sect + "/" + e.get("category", "all")
            c[k] = c.get(k, 0) + 1
    c["keySets/levelRows"] = sum(len(e["levels"]) for e in doc["keySets"])
    c["rootKeyText/noValue"] = sum(1 for e in doc["rootKeyText"] if e["root"] is None)
    c["v1Regression/keySetEntries"] = len(doc["v1Regression"]["keySets"])
    c["unicode/codePoints"] = len(doc["unicode"]["codePoints"])
    return dict(sorted(c.items()))


def document():
    global U
    U = UnicodeLog()  # one fresh record per document, so regeneration is deterministic
    vec = build_vectors()
    _, added = v1_regression()
    _, v1sha = load_v1_vectors()
    doc = {
        "SYNTHETIC": "Every input in this file is synthetic, made up for testing. No record is real.",
        "generator": GENERATOR,
        "command": "python3 -I -B " + GENERATOR,
        "workOrder": WORK_ORDER_LINEAGE,
        "synthetic": True,
        "labels": {"blockingPolicyVersion": LABEL_V2, "featureSetVersion": FEATURES_V2},
        "policyStatus": POLICY_STATUS,
        "policySha256": {BK2: sha256_file(BK2), CF2: sha256_file(CF2), BK1: V1_FROZEN[BK1],
                         CF1: V1_FROZEN[CF1]},
        "policySha256FirstRead": V2_FIRST_READ,
        "policyUnicodeVersion": "13.0",
        "environment": {"pythonVersion": sys.version, "unidataVersion": unicodedata.unidata_version},
        "conventions": CONVENTIONS,
        "constants": {
            "titleStopwords": TITLE_STOPWORDS, "venueStoplist": VENUE_STOPLIST,
            "ordinalSuffixes": ORDINAL_SUFFIXES,
            "families": {lab: FAMILIES[lab] for lab in (LABEL_V1, LABEL_V2)},
            "lastLevel": LAST, "tags": TAGS, "institutionNamespace": INS,
            "counterNames": {lab: ["%s_%s" % x for x in counter_names(lab)] for lab in (LABEL_V1, LABEL_V2)},
            "levelCatalogSize": {lab: level_catalog_size(lab) for lab in (LABEL_V1, LABEL_V2)},
        },
        "catalog": {"MENTION": [{"name": a, "kind": b, "allowedStatuses": s} for a, b, s in MENTION_CATALOG_V2],
                    "WORK": [{"name": a, "kind": b, "allowedStatuses": s} for a, b, s in WORK_CATALOG_V2]},
        "openQuestions": OPEN_QUESTIONS,
    }
    doc.update(vec)
    doc["v1Regression"] = {
        "frozenVectorFile": "tests/contracts/src/test/resources/contracts/" + V1_VECTORS,
        "frozenVectorSha256": v1sha,
        "rule": "For every keySets entry of the frozen v1 file, the rows of the seven v1 families "
                "under blocking-key-v2 equal the frozen rows byte for byte, and under "
                "blocking-key-v1 the whole row list equals the frozen list. Each entry below lists "
                "only the rows that blocking-key-v2 adds (RA or WV). Every frozen rootKeyText entry "
                "has the same root under both labels.",
        "keySets": added,
    }
    doc["unicode"] = {"codePoints": U.dump()}
    doc["counts"] = counts_of(doc)
    return doc


def _flat(v):
    if isinstance(v, list):
        return all(not isinstance(x, (list, dict)) for x in v) or (
            all(isinstance(x, list) and all(not isinstance(y, (list, dict)) for y in x) for x in v)
            and len(v) <= 4)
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
    if json.loads(text) != doc:
        raise SelfCheckError("rendering does not round-trip")
    return text


def strip_env(text):
    d = json.loads(text)
    d.pop("environment", None)
    return json.dumps(d, sort_keys=True)


# ================================================================ selftest

class Report:
    def __init__(self):
        self.rows = []

    def add(self, group, cid, ok, detail=""):
        self.rows.append((group, cid, bool(ok), detail))


def esc(s):
    return s.replace("|", "\\|")


def policy_text(rel):
    with open(os.path.join(REPO, rel), encoding="utf-8") as fh:
        return fh.read()


def line_starting(text, prefix):
    hits = [ln for ln in text.split("\n") if ln.startswith(prefix)]
    return hits[0] if len(hits) == 1 else None


def selftest_worked_examples(R):
    """Every worked example of BK2 s14 and CF2 s9, transcribed, recomputed with this reference,
    and anchored to the current policy text."""
    bk2, cf2 = policy_text(BK2), policy_text(CF2)
    B = build_main()
    c, n = B.c, B.n

    def keys(tag, fam="WV"):
        w = n[tag]
        return [key_set(c, "WORK", w["workId"], fam, lv) for lv in range(LAST[fam] + 1)]

    def anchor(group, cid, text, line_prefix, needles):
        ln = line_starting(text, line_prefix)
        miss = [x for x in needles if ln is None or x not in ln]
        R.add("anchor-" + group, cid, ln is not None and not miss,
              "" if ln is not None and not miss else "line %r missing %r" % (line_prefix, miss))

    # --- BK2 s14.1 table rows
    rows = [
        ("V1", ["bioinformatics"], ["WV|bioinformatics|2020", "WVA|bioinformatics|2020|smith",
                                    "WVAT|bioinformatics|2020|smith|fast"]),
        ("V2", ["sigmod"], ["WV|sigmod|2019", None, None]),
        ("V2'", ["management", "data"], ["WV|management data|2019", None, None]),
        ("V3", ["handbook", "graph", "theory"], ["WV|handbook graph theory|2018", None, None]),
        ("V3'", ["lecture", "notes", "computer", "science"], ["WV|lecture notes computer|2018", None, None]),
        ("V4", ["x", "y", "systems"], ["WV|x y systems|2021", None, None]),
        ("V8", ["bioinformatics"], ["WV|bioinformatics|2020", "WVA|bioinformatics|2020|_",
                                    "WVAT|bioinformatics|2020|_|_"]),
    ]
    for tag, sig, want in rows:
        w = n[tag]
        got_sig = analyze_venue(c.vn(w))["venueSignificant"]
        got = keys(tag)
        ok = got_sig == sig and all(wk is None or got[i] == [wk] for i, wk in enumerate(want))
        R.add("bk2-14.1", tag, ok, "" if ok else "sig %r keys %r" % (got_sig, got))
        anchor("bk2-14.1", tag, bk2, "| %s |" % tag, ["`%s`" % esc(k) for k in want if k])
    # V1'
    ok = keys("V1'") == keys("V1") and c.vn(n["V1'"]) == "bioinformatics"
    R.add("bk2-14.1", "V1'", ok)
    anchor("bk2-14.1", "V1'", bk2, "| V1' |", ["Equal to V1 at every level"])
    # V2/V2' and V3/V3': no shared WV key at any level
    for a, b in (("V2", "V2'"), ("V3", "V3'")):
        ka, kb = keys(a), keys(b)
        R.add("bk2-14.1", "%s-vs-%s-no-shared-key" % (a, b), all(not set(x) & set(y) for x, y in zip(ka, kb)))
    anchor("bk2-14.1", "V2'-not-negative", bk2, "| V2' |", ["No shared WV key with V2"])
    anchor("bk2-14.1", "V3'-no-shared", bk2, "| V3' |", ["No shared key with V3"])
    # V4: no component contains |
    k4 = keys("V4")[0][0]
    R.add("bk2-14.1", "V4-components", len(k4.split("|")) == 3 and analyze_venue(c.vn(n["V4"]))["dropped"] ==
          [["25th", "NUMERIC_ORDINAL"], ["annual", "VENUE_STOPLIST"], ["symposium", "VENUE_STOPLIST"],
           ["on", "TITLE_STOPWORD"]])
    # V5: NO_KEY, features PRESENT (F6)
    w5 = n["V5"]
    K = key_set(c, "WORK", w5["workId"], "WV", 0)
    oc = outcome("WV", 0, K, DEFAULT)
    vf = {f["name"]: (f["status"], f["value"]) for f in venue_features(c.vn(w5), c.vn(n["V5'"]))}
    ok = oc == ("NO_KEY", 0) and vf["venue.nameEqual"] == ("PRESENT", 1) and \
        vf["venue.nameTokenInter"] == ("PRESENT", 0) and vf["venue.nameTokenUnion"] == ("PRESENT", 0)
    R.add("bk2-14.1", "V5", ok, "" if ok else "%r %r" % (oc, vf))
    anchor("bk2-14.1", "V5", bk2, "| V5 |", ["`NO_KEY`", "`PRESENT`"])
    # V6
    w6 = n["V6"]
    oc6 = outcome("WV", 0, key_set(c, "WORK", w6["workId"], "WV", 0), DEFAULT)
    vf6 = {f["name"]: f["status"] for f in venue_features(c.vn(w6), c.vn(n["V1'"]))}
    ok = oc6 == ("NO_KEY", 0) and analyze_venue(c.vn(w6))["venueSignificant"] == ["bioinformatics"] and \
        all(s == "PRESENT" for k, s in vf6.items() if k != "venue.equal")
    R.add("bk2-14.1", "V6", ok)
    anchor("bk2-14.1", "V6", bk2, "| V6 |", ["`NO_KEY`", "`PRESENT`"])
    # V7
    w7 = n["V7"]
    oc7 = outcome("WV", 0, key_set(c, "WORK", w7["workId"], "WV", 0), DEFAULT)
    lv, cands = simulate(c, "WV", [w7["workId"], n["V7p"]["workId"]], P(blockingMaxBlockSize=3))
    ok = c.vn(w7) is None and oc7 == ("NO_KEY", 0) and cands == [] and \
        key_set(c, "WORK", n["V7p"]["workId"], "WV", 0) == ["WV|bioinformatics|2020"]
    R.add("bk2-14.1", "V7", ok)
    anchor("bk2-14.1", "V7", bk2, "| V7 |", ["`NO_KEY`", "no pair forms through WV"])
    # V9
    ids = [n["V9d"]["workId"], n["V9a"]["workId"], n["V9b"]["workId"]]
    allk = [key_set(c, "WORK", i, "WV", 0) for i in ids]
    lv, cands = simulate(c, "WV", ids, P(blockingMaxBlockSize=3))
    b0 = lv[0]["blocks"]
    want_pairs = sorted([list(order_pair(ids[0], ids[1])), list(order_pair(ids[0], ids[2]))],
                        key=lambda q: (u8(q[0]), u8(q[1])))
    ok = all(k == ["WV|systems|2021"] for k in allk) and len(b0) == 1 and \
        b0[0]["disposition"] == "EXPANDED" and b0[0]["crossSourcePairs"] == want_pairs and \
        b0[0]["withinSourcePairCount"] == 1 and \
        n["V9a"]["venueId"] == n["V9b"]["venueId"] and \
        all(venue_features(c.vn(n["V9d"]), c.vn(n[x]))[1]["value"] == 1 for x in ("V9a", "V9b"))
    R.add("bk2-14.1", "V9", ok)
    if "All three have `VN = journal of systems` and `venueSignificant = systems`" in bk2 and \
            "key `WV|systems|2021`" in bk2 and "it forms the candidates (`d`, `a`) and (`d`, `b`);" in bk2:
        R.add("anchor-bk2-14.1", "V9", True)
    else:
        R.add("anchor-bk2-14.1", "V9", False, "V9 text changed")
    # V10
    c10, w10 = build_v10()
    lv, cands = simulate(c10, "WV", [w["workId"] for w in w10], P(blockingMaxBlockSize=2))
    l0 = lv[0]["blocks"]
    l1 = lv[1]["blocks"] if len(lv) > 1 else []
    ok = len(l1) > 0 and len(l0) == 1 and l0[0]["keyText"] == "WV|systems|2021" and l0[0]["memberCount"] == 4 and \
        l0[0]["disposition"] == "OVERSIZE_REKEYED" and \
        any(b["keyText"] == "WVA|systems|2021|smith" for b in l1) and \
        all(b["memberCount"] == 2 and b["disposition"] == "EXPANDED" for b in l1) and len(lv) == 2
    R.add("bk2-14.1", "V10-rekey-and-expanded", ok)
    c10b, w10b = build_v10b()
    lv, cands = simulate(c10b, "WV", [w["workId"] for w in w10b], P(blockingMaxBlockSize=2))
    l2 = lv[2]["blocks"] if len(lv) > 2 else []
    ok = any(b["disposition"] == "OVERSIZE_UNEXPANDED" and "crossSourcePairs" not in b for b in l2)
    R.add("bk2-14.1", "V10-l2-unexpanded", ok)
    anchor_txt = "That block is `OVERSIZE_REKEYED`. Each member is re-keyed at L1, for example " \
                 "`WVA|systems|2021|smith`. An L1 block of 2 members is `EXPANDED`. An oversize L2 " \
                 "block is `OVERSIZE_UNEXPANDED` and forms no pairs."
    R.add("anchor-bk2-14.1", "V10", anchor_txt in bk2)

    # --- BK2 s14.2
    mid = mention_id(n["M142"])
    nm = analyze_name("li, wei")
    want = ["RA|openalex-institution|li|w|I9000001", "RA|openalex-institution|li|w|I9000002",
            "RA|openalex-institution|li|w|I9000003"]
    ok = (nm["family"], nm["g1"], nm["i1"]) == ("li", "wei", "w") and \
        c.ia(mid) == [(INS, "I9000001"), (INS, "I9000002"), (INS, "I9000003")] and \
        key_set(c, "MENTION", mid, "RA", 0) == want and \
        outcome("RA", 0, want, P(maxKeysPerSubject=3)) == (None, None)
    R.add("bk2-14.2", "K-sorted-three", ok)
    R.add("anchor-bk2-14.2", "K-sorted-three",
          ("`K` is, sorted: " + ", ".join("`%s`" % k for k in want)) in bk2)
    r2 = level_rows(c, "MENTION", mid, P(maxKeysPerSubject=2), LABEL_V2)
    r16 = level_rows(c, "MENTION", mid, DEFAULT, LABEL_V2)
    ra2 = [r for r in r2 if r["family"] == "RA"][0]
    ok = ra2["outcome"] == "TOO_MANY_KEYS" and ra2["keyCount"] == 3 and \
        [r for r in r2 if r["family"] != "RA"] == [r for r in r16 if r["family"] != "RA"]
    R.add("bk2-14.2", "too-many-institutions", ok)
    R.add("anchor-bk2-14.2", "too-many-institutions",
          "With `maxKeysPerSubject = 2`, `m` gets `TOO_MANY_KEYS` for `RA` with `keyCount` 3" in bk2)
    md = mention_id(n["MDBLP"])
    ok = c.ia(md) == [] and outcome("RA", 0, key_set(c, "MENTION", md, "RA", 0), DEFAULT) == ("NO_KEY", 0) \
        and n["MDBLP"]["authors"][0]["normalizedName"] == "wei li"
    R.add("bk2-14.2", "dblp-mention-no-key", ok)
    R.add("anchor-bk2-14.2", "dblp-mention-no-key", "A DBLP mention `wei li`: `IA` empty, so `NO_KEY` for `RA`." in bk2)
    m0 = mention_id(n["M0001"])
    ok = c.ia(m0) != [] and analyze_name("0001")["family"] is None and \
        outcome("RA", 0, key_set(c, "MENTION", m0, "RA", 0), DEFAULT) == ("NO_KEY", 0)
    R.add("bk2-14.2", "no-family-no-key", ok)
    R.add("anchor-bk2-14.2", "no-family-no-key", "for example `0001`: `family` absent, so `NO_KEY` for `RA`." in bk2)
    lv, cands = simulate(c, "RA", [mid, mention_id(n["M142b"])], P(blockingMaxBlockSize=3))
    hit = [x for x in lv[0]["blocks"] if x["keyText"] == want[0]]
    b = hit[0] if hit else {}
    ok = bool(hit) and b["memberCount"] == 2 and b["disposition"] == "EXPANDED" and b["crossSourcePairs"] == [] and \
        b["withinSourcePairCount"] == 1 and cands == [] and n["M142"]["workId"] != n["M142b"]["workId"]
    R.add("bk2-14.2", "within-source-block", ok)
    R.add("anchor-bk2-14.2", "within-source-block",
          "A block `RA|openalex-institution|li|w|I9000001` holding two OpenAlex mentions of different works is within-source" in bk2)

    # --- BK2 s14.3
    for name, label, fam, lvl, kt, want_root in RKT_POLICY:
        U.push()
        got, _ = root_key_text(label, fam, lvl, kt)
        U.pop()
        R.add("bk2-14.3", name, got == want_root, "" if got == want_root else "got %r" % got)
        if want_root == kt:
            needle = "(`%s`, %d, `%s`) gives itself" % (fam, lvl, kt)
        elif want_root is not None:
            needle = "(`%s`, %d, `%s`) gives `%s`" % (fam, lvl, kt, want_root)
        else:
            needle = "(`%s`, %d, `%s`)" % (fam, lvl, kt)
        R.add("anchor-bk2-14.3", name, needle in bk2, "" if needle in bk2 else needle)
    R.add("anchor-bk2-14.3", "nv-v1-label-wording",
          "(`WV`, 0, `WV|systems|2021`) under the label `blocking-key-v1`: `WV` is not a v1 family." in bk2)

    # --- CF2 s9.1
    F = [  # id, left VN, right VN, (nameEqual, inter, union) or a MISSING status
        ("F1", "bioinformatics", "bioinformatics", (1, 1, 1)),
        ("F2", "sigmod conference", "proceedings of the 2019 international conference on management of data", (0, 0, 3)),
        ("F3", "handbook of graph theory", "lecture notes in computer science", (0, 0, 7)),
        ("F4", "data and knowledge engineering", "data & knowledge engineering", (0, 3, 3)),
        ("F5", "data knowl. eng.", "data & knowledge engineering", (0, 1, 5)),
        ("F6", "proceedings", "proceedings", (1, 0, 0)),
        ("F7", None, "bioinformatics", "MISSING_LEFT"),
        ("F8", "bioinformatics", None, "MISSING_RIGHT"),
        ("F9", None, None, "MISSING_BOTH"),
        ("F10", "journal of systems", "journal of systems", (1, 1, 1)),
    ]
    for fid, l, r, want in F:
        got = venue_features(l, r)
        st = [f["status"] for f in got]
        if isinstance(want, tuple):
            ok = st == ["NOT_APPLICABLE", "PRESENT", "PRESENT", "PRESENT"] and \
                tuple(f["value"] for f in got[1:]) == want
            tail = "| `NOT_APPLICABLE` | `PRESENT` %d | `PRESENT` %d | `PRESENT` %d |" % want
        else:
            ok = st == ["NOT_APPLICABLE", want, want, want] and all(f["value"] is None for f in got)
            tail = "| `NOT_APPLICABLE` | `%s` | `%s` | `%s` |" % (want, want, want)
        R.add("cf2-9.1", fid, ok, "" if ok else json.dumps(got))
        ln = line_starting(cf2, "| %s |" % fid)
        R.add("anchor-cf2-9.1", fid, ln is not None and ln.endswith(tail) and
              (l is None or "`%s`" % l in ln) and (r is None or "`%s`" % r in ln))
    # F4 note: shared key when years match
    R.add("cf2-9.1", "F4-shared-key", key_set(c, "WORK", n["F4l"]["workId"], "WV", 0) ==
          key_set(c, "WORK", n["F4r"]["workId"], "WV", 0) == ["WV|data knowledge engineering|2017"])
    R.add("anchor-cf2-9.1", "F4-shared-key", "share the key `WV|data knowledge engineering|<year>`" in cf2)
    # F10 (d, b) gets exactly the same values
    R.add("cf2-9.1", "F10-d-b-same-values",
          venue_features(c.vn(n["V9d"]), c.vn(n["V9a"])) == venue_features(c.vn(n["V9d"]), c.vn(n["V9b"])))

    # --- CF2 s9.2
    i1 = [(INS, "I9000001")]
    i12 = [(INS, "I9000001"), (INS, "I9000002")]
    i23 = [(INS, "I9000002"), (INS, "I9000003")]
    i3 = [(INS, "I9000003")]
    A = [("A1", [], i1, ("MISSING_LEFT", None), "| `MISSING_LEFT` | — |"),
         ("A2", i1, [], ("MISSING_RIGHT", None), "| `MISSING_RIGHT` | — |"),
         ("A3", [], [], ("MISSING_BOTH", None), "| `MISSING_BOTH` | — |"),
         ("A4", i12, i23, ("PRESENT", 1), "| `PRESENT` | 1 |"),
         ("A5", i1, i3, ("PRESENT", 0), "| `PRESENT` | 0 (not negative evidence) |")]
    for aid, l, r, want, tail in A:
        f = institution_inter(l, r)
        R.add("cf2-9.2", aid, (f["status"], f["value"]) == want, json.dumps(f))
        ln = line_starting(cf2, "| %s |" % aid)
        R.add("anchor-cf2-9.2", aid, ln is not None and ln.endswith(tail))
    md = mention_id(n["MDBLP"])
    for aid, tag, oa_left in (("A1-pair-order", "A1o", False), ("A2-pair-order", "A2o", True)):
        mo = mention_id(n[tag])
        lid, rid = order_pair(mo, md)
        f = institution_inter(c.ia(lid), c.ia(rid))
        want = "MISSING_RIGHT" if oa_left else "MISSING_LEFT"
        R.add("cf2-9.2", aid, (lid == mo) == oa_left and f["status"] == want and f["value"] is None)
    m6 = mention_id(n["M142"])
    lid, rid = order_pair(m6, md)
    f = institution_inter(c.ia(lid), c.ia(rid))
    want = "MISSING_LEFT" if lid == md else "MISSING_RIGHT"  # the DBLP side has the empty IA
    rows = level_rows(c, "MENTION", m6, P(maxKeysPerSubject=2), LABEL_V2)
    ra = [r for r in rows if r["family"] == "RA"][0]
    ok = f["status"] == want and f["value"] is None and ra["outcome"] == "TOO_MANY_KEYS" and len(c.ia(m6)) == 3
    R.add("cf2-9.2", "A6", ok)
    ln = line_starting(cf2, "| A6 |")
    R.add("anchor-cf2-9.2", "A6", ln is not None and "`MISSING_RIGHT` or `MISSING_LEFT`, by `PairOrder`" in ln)
    # CF1 s9 worked example under v2 (CF2 s9.2 last paragraph)
    doc, _ = load_v1_vectors()
    for cname in ("cf9-worked-example-mentions", "cf9-worked-example-works"):
        e = [x for x in doc["candidates"] if x["name"] == cname][0]
        v2 = v2_catalog_of_v1_candidate(e)
        v1m = {x["name"]: x for x in e["features"]}
        ok = True
        for x in v2:
            if x["name"] == "affiliation.institutionInter":
                ok = ok and x["status"] == "MISSING_BOTH"
            elif x["name"].startswith("venue.name"):
                ok = ok and x["status"] == "MISSING_BOTH"
            else:
                ok = ok and x == v1m[x["name"]]
        ok = ok and len(v2) == (22 if e["subjectKind"] == "MENTION" else 21)
        R.add("cf2-9.2", "cf1-s9-under-v2/" + e["subjectKind"], ok)
    # Record 72 (5A-TE-5): the batch rewrote this line to state the venue.name* value.
    R.add("anchor-cf2-9.2", "cf1-s9-under-v2",
          "except that its `affiliation.institutionInter` row reads `MISSING_BOTH`" in cf2 and
          "adds the three `venue.name*` entries, which read `MISSING_BOTH` because neither work "
          "there has a venue" in cf2)


def selftest_constants(R):
    bk2, cf2 = policy_text(BK2), policy_text(CF2)
    R.add("constants", "venue-stoplist-14-sorted-utf8",
          len(VENUE_STOPLIST) == 14 and VENUE_STOPLIST == sort_u8(VENUE_STOPLIST) and
          len(set(VENUE_STOPLIST)) == 14)
    R.add("constants", "venue-stoplist-matches-policy-line",
          ", ".join("`%s`" % x for x in VENUE_STOPLIST) in bk2)
    R.add("constants", "title-stopwords-17-match-bk1",
          len(TITLE_STOPWORDS) == 17 and ", ".join("`%s`" % x for x in TITLE_STOPWORDS) in policy_text(BK1))
    R.add("constants", "stoplist-disjoint-from-stopwords", not set(VENUE_STOPLIST) & set(TITLE_STOPWORDS))
    R.add("constants", "ordinal-suffixes-match-policy",
          "`st`, `nd`, `rd`, `th` (U+0073 U+0074, U+006E U+0064, U+0072 U+0064, U+0074 U+0068)" in bk2)
    tags = [t for f in label_families(LABEL_V2) for t in TAGS[f]]
    v1tags = [t for f in label_families(LABEL_V1) for t in TAGS[f]]
    R.add("constants", "nine-families-18-distinct-tags",
          len(label_families(LABEL_V2)) == 9 and len(tags) == 18 and len(set(tags)) == 18)
    R.add("constants", "v1-seven-families-3-mention-4-work",
          FAMILIES[LABEL_V1] == {"MENTION": ["R1", "RX", "RW"], "WORK": ["W1", "W2", "W3", "WX"]})
    R.add("constants", "no-v2-tag-equals-v1-tag", not (set(tags) - set(v1tags)) & set(v1tags) and
          set(tags) - set(v1tags) == {"WV", "WVA", "WVAT", "RA"})
    R.add("constants", "last-levels", LAST["WV"] == 2 and LAST["RA"] == 0)
    for kind, cat, size in (("MENTION", MENTION_CATALOG_V2, 22), ("WORK", WORK_CATALOG_V2, 21)):
        names = [x[0] for x in cat]
        R.add("constants", "catalog-%s-%d-name-order" % (kind, size),
              len(names) == size and names == sort_u8(names) and len(set(names)) == size)
    every = [x[0] for x in MENTION_CATALOG_V2 + WORK_CATALOG_V2] + label_families(LABEL_V2) + tags + \
        [INS, LABEL_V2, FEATURES_V2, "candidate-side-v2"]
    R.add("constants", "vocabulary-no-banned-substring",
          not [x for x in every for b in BANNED if b in x.lower()])
    R.add("constants", "counter-names-v1-23", len(counter_names(LABEL_V1)) == 23)
    R.add("constants", "counter-names-v2-29", len(counter_names(LABEL_V2)) == 29 and
          "v2 has 29: `NO_KEY` × 9, `KEY_TOO_LONG` × 9, `TOO_MANY_KEYS` × 8" in bk2)
    R.add("constants", "level-catalog-46-and-54",
          level_catalog_size(LABEL_V1) == 46 and level_catalog_size(LABEL_V2) == 54 and
          "Under `blocking-key-v1` it stays **exactly 46**" in bk2 and "Under `blocking-key-v2` it is **54**" in bk2)
    # 5A-TE-6: the accepted BK2 s0 run-parameter domain that entry wv-max-keys-zero relies on
    # (record phase-5a/72 edit 2; record phase-5a/43 OQ-V2-2).
    R.add("anchor-bk2-0", "run-parameter-domain",
          "Each run parameter is at least 1, the v1 domain" in bk2 and
          "so it defines no key and no outcome for a value outside it, such as "
          "`maxKeysPerSubject = 0`" in bk2)
    # code-point iteration: U+1D7CE is one Nd code point (two UTF-16 units)
    U.push()
    ok = all_nd("\U0001D7CE") and is_ordinal("\U0001D7CF\U0001D7D0th") and \
        len("\U0001D7CE".encode("utf-16-le")) == 4 and \
        analyze_venue("\U0001D7CE \U0001D7CF\U0001D7D0th x")["venueSignificant"] == ["x"]
    U.pop()
    R.add("constants", "supplementary-nd-is-one-code-point", ok)


def selftest_vectors_file(R):
    path = os.path.join(RES, OUT_NAME)
    if not os.path.exists(path):
        R.add("vectors-file", "exists", False, path)
        return
    with open(path, encoding="ascii") as fh:
        committed = fh.read()
    R.add("vectors-file", "exists", True)
    regen = render(document())
    R.add("vectors-file", "equals-regeneration", strip_env(committed) == strip_env(regen))
    d = json.loads(committed)
    R.add("vectors-file", "labelled-synthetic", d.get("synthetic") is True and "SYNTHETIC" in d)
    R.add("vectors-file", "every-recorded-codepoint-has-data",
          all("gc" in x and x["nfd"] for x in d["unicode"]["codePoints"]))
    cps = {x["cp"] for x in d["unicode"]["codePoints"]}
    ok = True
    for sect in ("venueTokens", "keySets", "blocks", "features", "rootKeyText"):
        for e in d[sect]:
            # keySets, blocks and rootKeyText always classify text; a venueTokens entry of "" and a
            # features entry with no VN on either side, or an institution feature, classify none.
            ok = ok and set(e["codePoints"]) <= cps and (
                len(e["codePoints"]) > 0 or sect in ("venueTokens", "features"))
    R.add("vectors-file", "entry-codepoints-subset-of-table", ok)
    # The input, NFD and NFC of every rootKeyText input are recorded in its entry (BK2 s2 item 3).
    ok = True
    for e in d["rootKeyText"]:
        need = set()
        for s in (e["keyText"], unicodedata.normalize("NFD", e["keyText"]),
                  unicodedata.normalize("NFC", e["keyText"])):
            need |= {hexcp(ord(ch)) for ch in s}
        ok = ok and need <= set(e["codePoints"])
    R.add("vectors-file", "rootKeyText-input-nfd-nfc-recorded", ok)
    ok = True
    for e in d["venueTokens"]:
        need = set()
        for s in (e["VN"], unicodedata.normalize("NFD", e["VN"]), unicodedata.normalize("NFC", e["VN"])):
            need |= {hexcp(ord(ch)) for ch in s}
        ok = ok and need <= set(e["codePoints"])
    R.add("vectors-file", "venue-input-nfd-nfc-recorded", ok)
    # CF2 s4 entries 18-20: every present VN of a WORK feature entry is an input, also when the
    # other side's VN is absent (record phase-5a/44 ruling on F-1).
    ok = True
    for e in d["features"]:
        if e["subjectKind"] != "WORK":
            continue
        need = set()
        for vn in (e["sides"]["leftVN"], e["sides"]["rightVN"]):
            if vn is None:
                continue
            for s in (vn, unicodedata.normalize("NFD", vn), unicodedata.normalize("NFC", vn)):
                need |= {hexcp(ord(ch)) for ch in s}
        ok = ok and need <= set(e["codePoints"])
    R.add("vectors-file", "feature-every-present-vn-recorded", ok)
    # BK2 s0 (5A-TE-6): an entry outside the run-parameter domain claims no key, membership,
    # routability or outcome on any row and names its refused parameters; an entry inside the
    # domain claims a verdict on every row and refuses nothing.
    none_fields = ("keys", "keyBytes", "routable", "membership", "outcome", "keyCount")
    bad, refused_names = [], []
    for e in d["keySets"]:
        out = refused_parameters(e["params"])
        if out:
            refused_names.append(e["name"])
            if (e.get("boundsRefused", {}).get("parameters") != out or not e["levels"] or
                    any(r[f] is not None for r in e["levels"] for f in none_fields)):
                bad.append(e["name"])
        elif "boundsRefused" in e or any(r["membership"] is None or r["keys"] is None
                                         for r in e["levels"]):
            bad.append(e["name"])
    R.add("vectors-file", "out-of-domain-entries-claim-no-verdict",
          not bad and refused_names == ["wv-max-keys-zero"],
          "bad=%s refused=%s" % (bad, refused_names))
    with open(path, "rb") as fh:
        got = hashlib.sha256(fh.read()).hexdigest()
    R.add("vectors-file", "sha256-pinned (5A-TE-6)", got == VECTORS_SHA256, got)
    # stability indicator (informational, not a gate): GC and decomposition equal in UCD 3.2.0
    old = unicodedata.ucd_3_2_0
    diff = [x["cp"] for x in d["unicode"]["codePoints"]
            if old.category(chr(int(x["cp"], 16))) != x["gc"]
            or [hexcp(ord(ch)) for ch in old.normalize("NFD", chr(int(x["cp"], 16)))] != x["nfd"]]
    sys.stdout.write("INFO unicode: %d code points recorded; %d differ between UCD 3.2.0 and %s: %s\n"
                     % (len(d["unicode"]["codePoints"]), len(diff), unicodedata.unidata_version,
                        ",".join(diff) or "none"))


def selftest_main():
    R = Report()
    for rel, want in V1_FROZEN.items():
        got = sha256_file(rel)
        R.add("policy-pin", rel + " frozen", got == want, got)
    for rel, want in V2_PINNED.items():
        got = sha256_file(rel)
        R.add("policy-pin", rel + " pinned (accepted, order 68, record 72)", got == want, got)
    for rel, want in V1_ARTIFACTS.items():
        got = sha256_file(rel)
        R.add("v1-frozen-artifacts", rel, got == want, got)
    def regression(R):
        reg, _ = v1_regression()
        for cid, ok, det in reg:
            R.add("v1-regression", cid, ok, det)
    # Each section runs even if an earlier one raised; an exception is one counted FAIL.
    for name, fn in (("worked-examples", selftest_worked_examples), ("constants", selftest_constants),
                     ("v1-regression", regression), ("vectors-file", selftest_vectors_file)):
        try:
            fn(R)
        except Exception as ex:  # noqa: BLE001 - every failure must be counted, never hidden
            R.add("harness", name + " raised", False, "%s: %s" % (type(ex).__name__, ex))
    groups = {}
    for g, cid, ok, det in R.rows:
        if g != "v1-regression" or not ok:
            sys.stdout.write("%s %s %s%s\n" % ("PASS" if ok else "FAIL", g, cid,
                                               (" :: " + det) if (det and not ok) or g == "policy-pin" else ""))
        p, f = groups.get(g, (0, 0))
        groups[g] = (p + ok, f + (not ok))
    sys.stdout.write("-- per group (pass/fail) --\n")
    for g in sorted(groups):
        sys.stdout.write("%-20s %5d %5d\n" % (g, groups[g][0], groups[g][1]))
    tp = sum(x[0] for x in groups.values())
    tf = sum(x[1] for x in groups.values())
    we = sum(groups.get(g, (0, 0))[0] for g in ("bk2-14.1", "bk2-14.2", "bk2-14.3", "cf2-9.1", "cf2-9.2"))
    wf = sum(groups.get(g, (0, 0))[1] for g in ("bk2-14.1", "bk2-14.2", "bk2-14.3", "cf2-9.1", "cf2-9.2"))
    sys.stdout.write("WORKED EXAMPLES: %d checks, %d pass, %d fail\n" % (we + wf, we, wf))
    sys.stdout.write("TOTAL: %d checks, %d pass, %d fail\n" % (tp + tf, tp, tf))
    sys.stdout.write("python %s; unidata %s\n" % (sys.version.split()[0], unicodedata.unidata_version))
    sys.exit(0 if tf == 0 else 1)


def main():
    for rel, want in V1_FROZEN.items():
        if sha256_file(rel) != want:
            sys.stderr.write("frozen v1 policy differs from its pin: %s\n" % rel)
            sys.exit(2)
    args = sys.argv[1:]
    if args == ["selftest"]:
        selftest_main()
        return
    if args not in ([], ["--check"]):
        sys.stderr.write("usage: see the module docstring\n")
        sys.exit(2)
    try:
        doc = document()
        text = render(doc)
    except (SelfCheckError, IntegrityError) as e:
        sys.stderr.write("SELF-CHECK FAILED: %s\n" % e)
        sys.exit(3)
    path = os.path.join(RES, OUT_NAME)
    if args == ["--check"]:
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
