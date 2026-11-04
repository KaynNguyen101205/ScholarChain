"""Independent generator for the Phase 4E core golden files and vectors (synthetic values only).

Retained expected-value script for candidate-block-v1, candidate-coverage-v1, match-candidate-v1,
candidate-block-link-v1, candidate-overflow-v1 and the internal candidate-side-v1, for the IDs
cbk1 and mc1, and for the policies blocking-key-v1 and candidate-features-v1. It is written from
the frozen policy documents modules/entity-resolution/policy/blocking-key-v1.md and
candidate-features-v1.md and from the record shapes of next-slice-4e/12 section 4. It shares no code
with the Scala implementation: it frames each field as `<utf8 byte length>:<utf8 bytes>,` (domain tag
first, then the scheme version `v1`), hashes with SHA-256, keeps the first 32 hex characters for an
ID and all 64 for a digest, sorts by Python code point order (equal to unsigned UTF-8 byte order),
and writes compact JSON in the frozen field order.

UNICODE. blocking-key-v1 is defined by Unicode 13.0 (the JDK 17 tables). This script runs on the
`unicodedata` tables of its Python (3.12 has 15.0.0), so it is a valid reference only for code points
whose General Category and canonical decomposition are the same in both versions. It therefore
records, for EVERY distinct code point it classified or normalized (every code point of every string
passed to `bt` or `tokens`, in input, NFD and NFC form, and every code point of a `rootKeyText`
input), the category and the canonical decomposition it used. A core spec asserts each one against
`Character.getType` and `java.text.Normalizer` on the JDK. Any difference fails; nothing is
filtered. Code points known to differ (for example U+31350, assigned in 15.0) are NOT used here; the
core spec pins them on the JDK alone.

Every value is synthetic: the DBLP keys, the OpenAlex work IDs, the DOIs, the snapshot labels, the
run ID and the names are invented. `0000-0002-1825-0097` and `0000-0001-5109-3700` are ORCID's
published example iDs, used only because their check characters are known; they name nobody here.
Candidate generation only; not identity, not a match.

Usage (from the repository root):
    python3 -I -B modules/core/tools/gen_candidate_goldens.py modules/core/src/test/resources/domain
Files are opened with mode "x": nothing is ever overwritten.
"""
import hashlib
import json
import platform
import sys
import unicodedata

# ---- framing and hashes ----------------------------------------------------------------------


def field(s):
    b = s.encode("utf-8")
    return str(len(b)).encode() + b":" + b + b","


def preimage(tag, fields):
    return b"".join(field(x) for x in [tag, "v1"] + fields)


vectors = []


def vector(name, prefix, tag, fields, full=False):
    pre = preimage(tag, fields)
    digest = hashlib.sha256(pre).hexdigest()
    value = "sha256:" + digest if full else prefix + ":" + digest[:32]
    if not any(v["name"] == name for v in vectors):
        vectors.append({
            "name": name,
            "tag": tag,
            "schemaVersion": "v1",
            "fields": fields,
            "preimage": pre.decode("utf-8"),
            "preimageHex": pre.hex(),
            "sha256": digest,
            "id": value,
        })
    return value


def compact(o):
    return json.dumps(o, separators=(",", ":"), ensure_ascii=False)


# ---- constants -------------------------------------------------------------------------------

BLOCKING = "blocking-key-v1"
FEATURES = "candidate-features-v1"
PRODUCER = "synthetic.fixture-producer"
RUN = "run-00112233445566778899aabbccddeeff"
SNAP_D = "synthetic-snapshot-1"
SNAP_O = "synthetic-snapshot-2"
ADA = "0000-0002-1825-0097"
OTHER = "0000-0001-5109-3700"

MNT_TAG = "scholarchain.author-mention"
EIO_TAG = "scholarchain.exact-identifier-observation"
EIG_TAG = "scholarchain.exact-identifier-group"
EXC_TAG = "scholarchain.exact-identifier-conflict"
GROUP_MEMBERS = "scholarchain.exact-identifier-group-members"
CONFLICT_MEMBERS = "scholarchain.exact-identifier-conflict-members"
CBK_TAG = "scholarchain.candidate-block"
MC_TAG = "scholarchain.match-candidate"
BLOCK_MEMBERS = "scholarchain.candidate-block-members"
CANDIDATE_BLOCKS = "scholarchain.match-candidate-blocks"

# ---- Unicode bookkeeping (blocking-key-v1 section 2, reference obligation) --------------------

TOUCHED = set()


def touch(s):
    for c in s:
        TOUCHED.add(ord(c))


LETTERS = {"Lu", "Ll", "Lt", "Lm", "Lo"}


def category(c):
    return unicodedata.category(c)


def is_letter_or_digit(c):
    k = category(c)
    return k in LETTERS or k == "Nd"


APOSTROPHES = {0x0027, 0x2019, 0x02BC}


def bt(s):
    touch(s)
    touch(unicodedata.normalize("NFD", s))
    touch(unicodedata.normalize("NFC", s))
    without = "".join(c for c in s if ord(c) not in APOSTROPHES)
    decomposed = unicodedata.normalize("NFD", without)
    touch(decomposed)
    stripped = "".join(c for c in decomposed if category(c) != "Mn")
    result = unicodedata.normalize("NFC", stripped)
    touch(result)
    return result


def tokens(s):
    out, run = [], ""
    for c in bt(s):
        if is_letter_or_digit(c):
            run += c
        elif run:
            out.append(run)
            run = ""
    if run:
        out.append(run)
    return out


def all_digits(t):
    return len(t) > 0 and all(category(c) == "Nd" for c in t)


def name_tokens(x):
    return [t for t in tokens(x) if not all_digits(t)]


def name_parts(n):
    b = bt(n)
    if b.count(",") == 1:
        family_part, given_part = b.split(",", 1)
        family_tokens = name_tokens(family_part)
        given = name_tokens(given_part)
        family = family_tokens[-1] if family_tokens else None
    else:
        everything = name_tokens(b)
        if everything:
            family, given = everything[-1], everything[:-1]
        else:
            family, given = None, []
    g1 = given[0] if given else None
    return {
        "family": family,
        "given": given,
        "g1": g1,
        "i1": g1[0] if g1 is not None else None,
        "tokens": name_tokens(b),
    }


STOPWORDS = ["a", "an", "the", "of", "for", "and", "in", "on", "to", "with", "via", "by", "from",
             "at", "toward", "towards", "using"]


def title_parts(t):
    tt = tokens(t)
    significant = [x for x in tt if x not in STOPWORDS]
    return {
        "tokens": tt,
        "significant": significant,
        "T": " ".join(tt) if tt else None,
        "S": " ".join(significant[:3]) if significant else None,
        "s1": significant[0] if significant else None,
    }


# ---- keys (blocking-key-v1 sections 6 to 8, 11) -----------------------------------------------

FAMILIES = {"R1": ("MENTION", 2), "RX": ("MENTION", 0), "RW": ("MENTION", 0),
            "W1": ("WORK", 2), "W2": ("WORK", 2), "W3": ("WORK", 1), "WX": ("WORK", 0)}
FAMILY_ORDER = ["R1", "RX", "RW", "W1", "W2", "W3", "WX"]


def values(side, ns):
    out = []
    for i in side["identifiers"]:
        if i["namespace"] == ns and i["normalizedValue"] not in out:
            out.append(i["normalizedValue"])
    return out


def work_values(side):
    out = []
    for i in side["identifiers"]:
        p = (i["namespace"], i["normalizedValue"])
        if i["namespace"] in ("doi", "openalex-work") and p not in out:
            out.append(p)
    return out


def first_family(side):
    return name_parts(side["authorNames"][0])["family"] if side["authorNames"] else None


def keys(side, family, level):
    k = []
    u = lambda v: "_" if v is None else v  # noqa: E731
    if side["subjectKind"] == "MENTION":
        np = name_parts(side["normalizedName"])
        f = np["family"]
        co = []
        for p, a in enumerate(side["authorNames"]):
            if p != side["position"]:
                fa = name_parts(a)["family"]
                if fa is not None and fa not in co:
                    co.append(fa)
        if (family, level) == ("R1", 0) and f is not None:
            k = ["R1|" + f + "|" + u(np["i1"])]
        elif (family, level) == ("R1", 1) and f is not None:
            k = ["R1F|" + f + "|" + u(np["g1"])]
        elif (family, level) == ("R1", 2) and f is not None:
            k = ["R1C|" + f + "|" + u(np["g1"]) + "|" + c for c in co]
        elif (family, level) == ("RX", 0):
            k = ["RX|orcid|" + v for v in values(side, "orcid")]
        elif (family, level) == ("RW", 0) and f is not None:
            k = ["RW|" + ns + "|" + f + "|" + u(np["i1"]) + "|" + v for ns, v in work_values(side)]
    else:
        tp = title_parts(side["normalizedTitle"])
        y = None if side["year"] is None else "%04d" % side["year"]
        ff = first_family(side)
        if family == "W1" and tp["T"] is not None:
            k = [["W1|" + tp["T"], "W1Y|" + tp["T"] + "|" + u(y),
                  "W1YA|" + tp["T"] + "|" + u(y) + "|" + u(ff)][level]]
        elif family == "W2" and tp["S"] is not None:
            k = [["W2|" + tp["S"], "W2A|" + tp["S"] + "|" + u(ff),
                  "W2AY|" + tp["S"] + "|" + u(ff) + "|" + u(y)][level]]
        elif family == "W3" and ff is not None and y is not None:
            if level == 0:
                k = ["W3|" + ff + "|" + y]
            elif tp["s1"] is not None:
                k = ["W3T|" + ff + "|" + y + "|" + tp["s1"]]
        elif family == "WX":
            k = ["WX|doi|" + v for v in values(side, "doi")]
    return sorted(set(k))


def evaluate(side, family, level, max_keys, max_bytes, context):
    k = keys(side, family, level)
    if not k:
        return {"outcome": "NO_KEY" if level == 0 else "NO_FALLBACK_KEY", "keyCount": 0}
    if family == "R1" and level == 2 and len(k) > context:
        return {"outcome": "CONTEXT_KEY_OVERFLOW", "keyCount": len(k)}
    if family != "R1" and len(k) > max_keys:
        return {"outcome": "TOO_MANY_KEYS", "keyCount": len(k)}
    if any(len(x.encode("utf-8")) > max_bytes for x in k):
        return {"outcome": "KEY_TOO_LONG", "keyCount": len(k)}
    return {"keys": k}


# ---- rootKeyText (blocking-key-v1 section 10) --------------------------------------------------

TAGS = {("R1", 0): "R1", ("R1", 1): "R1F", ("R1", 2): "R1C", ("RX", 0): "RX", ("RW", 0): "RW",
        ("W1", 0): "W1", ("W1", 1): "W1Y", ("W1", 2): "W1YA", ("W2", 0): "W2", ("W2", 1): "W2A",
        ("W2", 2): "W2AY", ("W3", 0): "W3", ("W3", 1): "W3T", ("WX", 0): "WX"}
LAYOUTS = {
    ("R1", 0): ["TOKEN", "CP_"], ("R1", 1): ["TOKEN", "TOKEN_"], ("R1", 2): ["TOKEN", "TOKEN_", "TOKEN"],
    ("RX", 0): ["=orcid", "VALUE"], ("RW", 0): ["NS", "TOKEN", "CP_", "VALUE"],
    ("W1", 0): ["TLIST"], ("W1", 1): ["TLIST", "YEAR_"], ("W1", 2): ["TLIST", "YEAR_", "TOKEN_"],
    ("W2", 0): ["S"], ("W2", 1): ["S", "TOKEN_"], ("W2", 2): ["S", "TOKEN_", "YEAR_"],
    ("W3", 0): ["TOKEN", "YEAR"], ("W3", 1): ["TOKEN", "YEAR", "TOKEN"], ("WX", 0): ["=doi", "VALUE"],
}


def is_token(c):
    return len(c) > 0 and all(is_letter_or_digit(x) for x in c)


def is_tlist(c):
    return (len(c) > 0 and not c.startswith(" ") and not c.endswith(" ") and "  " not in c
            and all(x == " " or is_letter_or_digit(x) for x in c))


def component_ok(cls, c):
    if cls.endswith("_") and c == "_":
        return True
    cls = cls.rstrip("_")
    if cls.startswith("="):
        return c == cls[1:]
    return {
        "TOKEN": lambda: is_token(c),
        "TLIST": lambda: is_tlist(c),
        "S": lambda: is_tlist(c) and c.count(" ") <= 2,
        "CP": lambda: len(c) == 1 and is_letter_or_digit(c),
        "YEAR": lambda: len(c) == 4 and all("0" <= x <= "9" for x in c),
        "NS": lambda: c in ("doi", "openalex-work"),
        "VALUE": lambda: len(c) > 0,
    }[cls]()


def root_key_text(family, level, key_text):
    touch(key_text)
    if family not in FAMILIES or not (0 <= level <= FAMILIES[family][1]):
        return None
    tag = TAGS[(family, level)]
    layout = LAYOUTS[(family, level)]
    if family == "RX":
        if not key_text.startswith("RX|orcid|"):
            return None
        parts = ["RX", "orcid", key_text[len("RX|orcid|"):]]
    elif family == "WX":
        if not key_text.startswith("WX|doi|"):
            return None
        parts = ["WX", "doi", key_text[len("WX|doi|"):]]
    elif family == "RW":
        pieces = key_text.split("|")
        if len(pieces) < 5:
            return None
        parts = pieces[:4] + ["|".join(pieces[4:])]
    else:
        parts = key_text.split("|")
        if len(parts) != len(layout) + 1:
            return None
    if parts[0] != tag:
        return None
    if not all(component_ok(cls, c) for cls, c in zip(layout, parts[1:])):
        return None
    if level == 0:
        return key_text
    if family == "R1":
        return "R1|" + parts[1] + "|" + ("_" if parts[2] == "_" else parts[2][0])
    if family in ("W1", "W2"):
        return family + "|" + parts[1]
    return "W3|" + parts[1] + "|" + parts[2]


# ---- features (candidate-features-v1) ----------------------------------------------------------

MENTION_CATALOG = [
    ("affiliation.institutionInter", "COUNT", ["NOT_APPLICABLE"]),
    ("coauthor.keyInter", "COUNT", ["MISSING_LEFT", "MISSING_RIGHT", "MISSING_BOTH", "PRESENT"]),
    ("coauthor.keyUnion", "COUNT", ["MISSING_LEFT", "MISSING_RIGHT", "MISSING_BOTH", "PRESENT"]),
    ("exactId.conflictsLeft", "COUNT", ["PRESENT"]),
    ("exactId.conflictsRight", "COUNT", ["PRESENT"]),
    ("exactId.orcidDisjoint", "FLAG", ["MISSING_LEFT", "MISSING_RIGHT", "MISSING_BOTH", "PRESENT"]),
    ("exactId.orcidShared", "FLAG", ["MISSING_LEFT", "MISSING_RIGHT", "MISSING_BOTH", "PRESENT"]),
    ("name.familyEditDistance", "DISTANCE",
     ["NOT_APPLICABLE", "MISSING_LEFT", "MISSING_RIGHT", "MISSING_BOTH", "PRESENT"]),
    ("name.familyEqual", "FLAG", ["MISSING_LEFT", "MISSING_RIGHT", "MISSING_BOTH", "PRESENT"]),
    ("name.firstGivenEqual", "FLAG",
     ["NOT_APPLICABLE", "MISSING_LEFT", "MISSING_RIGHT", "MISSING_BOTH", "PRESENT"]),
    ("name.foldedEqual", "FLAG", ["PRESENT"]),
    ("name.initialsCompatible", "FLAG", ["MISSING_LEFT", "MISSING_RIGHT", "MISSING_BOTH", "PRESENT"]),
    ("name.tokenInter", "COUNT", ["PRESENT"]),
    ("name.tokenUnion", "COUNT", ["PRESENT"]),
    ("position.left", "COUNT", ["PRESENT"]),
    ("position.right", "COUNT", ["PRESENT"]),
    ("teamSize.left", "COUNT", ["PRESENT"]),
    ("teamSize.right", "COUNT", ["PRESENT"]),
    ("work.exactIdShared", "FLAG", ["MISSING_LEFT", "MISSING_RIGHT", "MISSING_BOTH", "PRESENT"]),
    ("work.titleTokenInter", "COUNT", ["PRESENT"]),
    ("work.titleTokenUnion", "COUNT", ["PRESENT"]),
    ("work.yearDistance", "DISTANCE", ["MISSING_LEFT", "MISSING_RIGHT", "MISSING_BOTH", "PRESENT"]),
]
WORK_CATALOG = [
    ("authors.countLeft", "COUNT", ["PRESENT"]),
    ("authors.countRight", "COUNT", ["PRESENT"]),
    ("authors.firstFamilyEqual", "FLAG", ["MISSING_LEFT", "MISSING_RIGHT", "MISSING_BOTH", "PRESENT"]),
    ("authors.keyInter", "COUNT", ["PRESENT"]),
    ("authors.keyUnion", "COUNT", ["PRESENT"]),
    ("authors.positionalFamilyEqualCount", "COUNT", ["PRESENT"]),
    ("exactId.conflictsLeft", "COUNT", ["PRESENT"]),
    ("exactId.conflictsRight", "COUNT", ["PRESENT"]),
    ("exactId.doiDisjoint", "FLAG", ["MISSING_LEFT", "MISSING_RIGHT", "MISSING_BOTH", "PRESENT"]),
    ("exactId.doiShared", "FLAG", ["MISSING_LEFT", "MISSING_RIGHT", "MISSING_BOTH", "PRESENT"]),
    ("title.foldedEqual", "FLAG", ["PRESENT"]),
    ("title.tokenCountLeft", "COUNT", ["PRESENT"]),
    ("title.tokenCountRight", "COUNT", ["PRESENT"]),
    ("title.tokenInter", "COUNT", ["PRESENT"]),
    ("title.tokenUnion", "COUNT", ["PRESENT"]),
    ("title.tokensEqual", "FLAG", ["PRESENT"]),
    ("venue.equal", "FLAG", ["NOT_APPLICABLE"]),
    ("year.distance", "DISTANCE", ["MISSING_LEFT", "MISSING_RIGHT", "MISSING_BOTH", "PRESENT"]),
]


def levenshtein(a, b):
    prev = list(range(len(b) + 1))
    for i in range(1, len(a) + 1):
        cur = [i] + [0] * len(b)
        for j in range(1, len(b) + 1):
            cur[j] = min(prev[j] + 1, cur[j - 1] + 1, prev[j - 1] + (0 if a[i - 1] == b[j - 1] else 1))
        prev = cur
    return prev[len(b)]


def author_key(np):
    return None if np["family"] is None else np["family"] + "|" + ("_" if np["i1"] is None else np["i1"])


def by_side(left_missing, right_missing, value):
    if left_missing and right_missing:
        return ("MISSING_BOTH", None)
    if left_missing:
        return ("MISSING_LEFT", None)
    if right_missing:
        return ("MISSING_RIGHT", None)
    return ("PRESENT", value())


def present(v):
    return ("PRESENT", v)


NA = ("NOT_APPLICABLE", None)


def side_values(s):
    authors = [name_parts(a) for a in s["authorNames"]]
    tp = title_parts(s["normalizedTitle"])
    return {
        "name": name_parts(s["normalizedName"]) if s["normalizedName"] is not None else None,
        "authors": authors,
        "team": len(s["authorNames"]),
        "titleTokens": tp["tokens"],
        "TT": set(tp["tokens"]),
        "ff": authors[0]["family"] if authors else None,
        "CK": {author_key(a) for p, a in enumerate(authors) if p != s["position"] and author_key(a)},
        "AK": {author_key(a) for a in authors if author_key(a)},
        "OX": set(values(s, "orcid")),
        "DX": set(values(s, "doi")),
        "WV": set(work_values(s)),
        "C": set(s["conflictIds"]),
    }


def flag(b):
    return 1 if b else 0


def features(left, right):
    assert left["subjectId"] < right["subjectId"] and left["subjectKind"] == right["subjectKind"]
    L, R = side_values(left), side_values(right)
    if left["subjectKind"] == "MENTION":
        ln, rn = L["name"], R["name"]
        lf, rf = ln["family"], rn["family"]
        long_family = (lf is not None and len(lf) > 128) or (rf is not None and len(rf) > 128)
        initial = (ln["g1"] is not None and len(ln["g1"]) == 1) or (rn["g1"] is not None and len(rn["g1"]) == 1)
        li = [g[0] for g in ln["given"]]
        ri = [g[0] for g in rn["given"]]
        lnt, rnt = set(ln["tokens"]), set(rn["tokens"])
        computed = [
            NA,
            by_side(L["team"] == 1, R["team"] == 1, lambda: len(L["CK"] & R["CK"])),
            by_side(L["team"] == 1, R["team"] == 1, lambda: len(L["CK"] | R["CK"])),
            present(len(L["C"])),
            present(len(R["C"])),
            by_side(not L["OX"], not R["OX"], lambda: flag(not (L["OX"] & R["OX"]))),
            by_side(not L["OX"], not R["OX"], lambda: flag(bool(L["OX"] & R["OX"]))),
            NA if long_family else by_side(lf is None, rf is None, lambda: levenshtein(lf, rf)),
            by_side(lf is None, rf is None, lambda: flag(lf == rf)),
            NA if initial else by_side(ln["g1"] is None, rn["g1"] is None, lambda: flag(ln["g1"] == rn["g1"])),
            present(flag(left["normalizedName"] == right["normalizedName"])),
            by_side(not ln["given"], not rn["given"],
                    lambda: flag(li[:len(ri)] == ri or ri[:len(li)] == li)),
            present(len(lnt & rnt)),
            present(len(lnt | rnt)),
            present(left["position"]),
            present(right["position"]),
            present(L["team"]),
            present(R["team"]),
            by_side(not L["WV"], not R["WV"], lambda: flag(bool(L["WV"] & R["WV"]))),
            present(len(L["TT"] & R["TT"])),
            present(len(L["TT"] | R["TT"])),
            by_side(left["year"] is None, right["year"] is None, lambda: abs(left["year"] - right["year"])),
        ]
        catalog = MENTION_CATALOG
    else:
        positional = sum(1 for a, b in zip(L["authors"], R["authors"])
                         if a["family"] is not None and a["family"] == b["family"])
        computed = [
            present(L["team"]),
            present(R["team"]),
            by_side(L["ff"] is None, R["ff"] is None, lambda: flag(L["ff"] == R["ff"])),
            present(len(L["AK"] & R["AK"])),
            present(len(L["AK"] | R["AK"])),
            present(positional),
            present(len(L["C"])),
            present(len(R["C"])),
            by_side(not L["DX"], not R["DX"], lambda: flag(not (L["DX"] & R["DX"]))),
            by_side(not L["DX"], not R["DX"], lambda: flag(bool(L["DX"] & R["DX"]))),
            present(flag(left["normalizedTitle"] == right["normalizedTitle"])),
            present(len(L["TT"])),
            present(len(R["TT"])),
            present(len(L["TT"] & R["TT"])),
            present(len(L["TT"] | R["TT"])),
            present(flag(L["titleTokens"] == R["titleTokens"])),
            NA,
            by_side(left["year"] is None, right["year"] is None, lambda: abs(left["year"] - right["year"])),
        ]
        catalog = WORK_CATALOG
    out = []
    for (name, _kind, allowed), (status, value) in zip(catalog, computed):
        assert status in allowed, (name, status)
        out.append({"name": name, "status": status, "value": value})
    return out


def exact_group_ids(left, right):
    rk = {(i["namespace"], i["normalizedValue"]): i["groupId"] for i in right["identifiers"]}
    ids = set()
    for i in left["identifiers"]:
        key = (i["namespace"], i["normalizedValue"])
        if key in rk:
            assert rk[key] == i["groupId"]
            if i["groupId"] is not None:
                ids.add(i["groupId"])
    return sorted(ids)


def exact_conflict_ids(left, right):
    return sorted(set(left["conflictIds"]) | set(right["conflictIds"]))


# ---- synthetic world ---------------------------------------------------------------------------


def source(st, rec):
    return {"sourceType": st, "snapshot": SNAP_D if st == "DBLP" else SNAP_O, "recordId": rec}


def provenance(sources, pointer=None):
    return {
        "schemaVersion": "provenance-v1",
        "producer": PRODUCER,
        "sources": sources,
        "sourcesPointer": pointer,
        "runId": RUN,
        "policyVersion": BLOCKING,
        "modelVersion": None,
        "promptVersion": None,
        "textHash": None,
    }


def work_id(st, rec):
    return ("dblp:" if st == "DBLP" else "openalex:") + rec


def observation_id(st, rec, origin, path, ns):
    snap = SNAP_D if st == "DBLP" else SNAP_O
    return vector("observation-" + st + "-" + rec + "-" + path, "eio1", EIO_TAG,
                  [st, snap, rec, origin, path, ns])


def group_id(name, ns, value, observation_ids):
    ids = sorted(observation_ids)
    digest = vector("group-digest-" + name, "", GROUP_MEMBERS, ids, full=True)
    return vector("group-" + name, "eig1", EIG_TAG, [ns, value, str(len(ids)), digest])


def conflict_id(name, kind, ns, st, rec, subject, value, observation_ids):
    ids = sorted(observation_ids)
    snap = SNAP_D if st == "DBLP" else SNAP_O
    digest = vector("conflict-digest-" + name, "", CONFLICT_MEMBERS, ids, full=True)
    return vector("conflict-" + name, "exc1", EXC_TAG,
                  [kind, ns, st, snap, rec or "", subject or "", value or "", str(len(ids)), digest])


# Works: (source type, record ID, raw names, folded names, title, year).
WORKS = {}


def work(key, st, rec, raw_names, title, year, folded=None):
    names = folded if folded is not None else [r.lower() for r in raw_names]
    WORKS[key] = {"st": st, "rec": rec, "raw": raw_names, "names": names, "title": title, "year": year}


SUPPLEMENTARY = chr(0x20000)
LONG_FAMILY = "a" * 129
FAMILY_128 = "b" * 128

work("A", "DBLP", "conf/synthetic/CandA2019", ["Jürgen Müller", "Anna Schmidt"],
     "a survey of graph databases", 2019)
work("B", "OPENALEX", "W9000000004", ["Anna Schmidt", "J. Muller", "Bo Li"],
     "a survey of graph databases.", 2020)
work("C", "DBLP", "conf/synthetic/CandC1968", ["O'Brien, Mary-Kate", "Wei Wang 0001", "J. Smith"],
     "the art of computer programming", 1968)
EDGE_NAMES = [
    "o'brien", "o’brien", "oʼbrien",
    "müller", "müller",
    "ł ø ß ı",
    "राम",
    "x²",
    "henry ⅳ",
    "ⅳ",
    "٠٠٠١",
    "a٠ b",
    "wei wang 0001",
    "王伟",
    "李 小龙",
    "иван петров",
    "a|b_c\u0000d",
    "j. smith",
    "smith,",
    ", john",
    "0001",
    "q " + LONG_FAMILY,
    "c " + FAMILY_128,
    SUPPLEMENTARY + "xyz smith",
    "smith, john, jr",
]
work("E", "DBLP", "conf/synthetic/CandEdge", EDGE_NAMES, "graph databases.", None, folded=EDGE_NAMES)
work("F", "DBLP", "conf/synthetic/CandF", [], "of the and", None)
work("G", "OPENALEX", "W9000000006", ["Anna Schmidt"], "???", 2001)
work("H", "DBLP", "conf/synthetic/CandH2002", ["0001", "Bo Li"], "preface", 2002)
work("I", "OPENALEX", "W9000000007", ["Anna Schmidt", "Jürgen Müller"], "on the the road", 2019)
work("J", "OPENALEX", "W9000000008", ["Mary O'Brien", "W. Wang"], "the art of computer programming", 1968)

# Exact identifiers: observation IDs, groups and conflicts (all synthetic).
OBS_A_DOI = observation_id("DBLP", "conf/synthetic/CandA2019", "WORK_FIELD", "sourceUrls[0]", "doi")
OBS_B_DOI = observation_id("OPENALEX", "W9000000004", "SOURCE_ASSERTION", "doi", "doi")
G_DOI = group_id("doi-abc", "doi", "10.1/abc", [OBS_A_DOI, OBS_B_DOI])
OBS_C_ADA = observation_id("DBLP", "conf/synthetic/CandC1968", "WORK_FIELD",
                           "authors[0].sourceAuthorIds[0]", "orcid")
OBS_J_ADA = observation_id("OPENALEX", "W9000000008", "SOURCE_ASSERTION",
                           "authorships[0].author.orcid", "orcid")
G_ADA = group_id("orcid-ada", "orcid", ADA, [OBS_C_ADA, OBS_J_ADA])
OBS_I_DOI_1 = observation_id("OPENALEX", "W9000000007", "SOURCE_ASSERTION", "doi", "doi")
OBS_I_DOI_2 = observation_id("OPENALEX", "W9000000007", "SOURCE_ASSERTION", "ids.doi", "doi")
X_I = conflict_id("i-values", "MULTIPLE_VALUES_ON_SUBJECT", "doi", "OPENALEX", "W9000000007",
                  "openalex:W9000000007", None, [OBS_I_DOI_1, OBS_I_DOI_2])
OBS_J_OTHER = observation_id("OPENALEX", "W9000000008", "SOURCE_ASSERTION",
                             "authorships[1].author.orcid", "orcid")
X_J = conflict_id("j-subjects", "KEY_ON_MULTIPLE_SUBJECTS_OF_ONE_RECORD", "orcid", "OPENALEX",
                  "W9000000008", None, ADA, [OBS_J_ADA, OBS_J_OTHER])


def ident(ns, value, group=None):
    return {"namespace": ns, "normalizedValue": value, "groupId": group}


# Work-namespace values per work, and own values per (work, position).
WORK_IDS = {
    "A": [ident("doi", "10.1/abc", G_DOI)],
    "B": [ident("doi", "10.1/abc", G_DOI)],
    "C": [ident("doi", "10.1000/x|y")],
    "I": [ident("doi", "10.1/def"), ident("doi", "10.1/ghi")],
}
OWN_IDS = {
    ("C", 0): [ident("orcid", ADA, G_ADA)],
    ("J", 0): [ident("orcid", ADA, G_ADA)],
    ("J", 1): [ident("orcid", OTHER)],
}
CONFLICTS = {("I", None): [X_I], ("J", 0): [X_J]}


def sort_ids(ids):
    return sorted(ids, key=lambda i: (i["namespace"], i["normalizedValue"]))


def side(key, position=None):
    w = WORKS[key]
    wid = work_id(w["st"], w["rec"])
    if position is None:
        kind, sid, name = "WORK", wid, None
        ids = list(WORK_IDS.get(key, []))
    else:
        kind = "MENTION"
        sid = vector("mention-" + key + "-" + str(position), "mnt1", MNT_TAG,
                     [wid, str(position), w["raw"][position]])
        name = w["names"][position]
        ids = list(WORK_IDS.get(key, [])) + list(OWN_IDS.get((key, position), []))
    return {
        "schemaVersion": "candidate-side-v1",
        "subjectKind": kind,
        "subjectId": sid,
        "normalizedName": name,
        "position": position,
        "normalizedTitle": w["title"],
        "year": w["year"],
        "authorNames": w["names"],
        "identifiers": sort_ids(ids),
        "conflictIds": sorted(CONFLICTS.get((key, position), [])),
        "blockingPolicyVersion": BLOCKING,
        "featureSetVersion": FEATURES,
        "provenance": provenance([source(w["st"], w["rec"])]),
    }


SIDES = {}
for k in sorted(WORKS):
    SIDES[k] = side(k)
    for p in range(len(WORKS[k]["names"])):
        SIDES[k + str(p)] = side(k, p)

# ---- records ----------------------------------------------------------------------------------


def block_id(kind, family, level, key_text):
    return vector("block-" + family + "-" + str(level) + "-" + key_text, "cbk1", CBK_TAG,
                  [BLOCKING, kind, family, str(level), key_text])


def disposition(family, level, count, max_size):
    if count > max_size:
        return "OVERSIZE_REKEYED" if level < FAMILIES[family][1] else "OVERSIZE_UNEXPANDED"
    return "SINGLETON" if count == 1 else "EXPANDED"


def block(name, family, level, key_text, member_sides, max_size, group=None):
    kind = FAMILIES[family][0]
    assert all(key_text in keys(s, family, level) for s in member_sides), key_text
    bid = block_id(kind, family, level, key_text)
    root = None
    if level > 0:
        rt = root_key_text(family, level, key_text)
        root = block_id(kind, family, 0, rt)
    members = sorted(({"subjectId": s["subjectId"], "source": s["provenance"]["sources"][0]}
                      for s in member_sides), key=lambda m: m["subjectId"])
    digest = vector("block-members-" + name, "", BLOCK_MEMBERS, [m["subjectId"] for m in members],
                    full=True)
    counts = {}
    for m in members:
        counts[m["source"]["sourceType"]] = counts.get(m["source"]["sourceType"], 0) + 1
    over = len(members) > max_size
    srcs = sorted({(m["source"]["sourceType"], m["source"]["snapshot"], m["source"]["recordId"])
                   for m in members})
    return {
        "schemaVersion": "candidate-block-v1",
        "blockId": bid,
        "blockingPolicyVersion": BLOCKING,
        "subjectKind": kind,
        "family": family,
        "level": level,
        "rootBlockId": root,
        "keyText": key_text,
        "memberCount": len(members),
        "sourceCounts": [{"sourceType": t, "count": counts[t]} for t in sorted(counts)],
        "maxBlockSize": max_size,
        "oversize": over,
        "disposition": disposition(family, level, len(members), max_size),
        "exactGroupId": group,
        "memberDigest": digest,
        "members": [] if over else members,
        "provenance": provenance(
            [] if over else [{"sourceType": a, "snapshot": b, "recordId": c} for a, b, c in srcs],
            "coverage-by-block:" + bid if over else None),
    }


def coverage_member(s, b):
    return {
        "schemaVersion": "candidate-coverage-v1",
        "subjectKind": s["subjectKind"],
        "subjectId": s["subjectId"],
        "family": b["family"],
        "level": b["level"],
        "outcome": b["disposition"],
        "blockId": b["blockId"],
        "keyCount": None,
        "blockingPolicyVersion": BLOCKING,
        "provenance": provenance(s["provenance"]["sources"]),
    }


def coverage_no_block(s, family, level, result):
    return {
        "schemaVersion": "candidate-coverage-v1",
        "subjectKind": s["subjectKind"],
        "subjectId": s["subjectId"],
        "family": family,
        "level": level,
        "outcome": result["outcome"],
        "blockId": None,
        "keyCount": result["keyCount"],
        "blockingPolicyVersion": BLOCKING,
        "provenance": provenance(s["provenance"]["sources"]),
    }


def candidate(name, a, b, block_ids, max_inline):
    left, right = (a, b) if a["subjectId"] < b["subjectId"] else (b, a)
    ls, rs = left["provenance"]["sources"][0], right["provenance"]["sources"][0]
    cid = vector("candidate-" + name, "mc1", MC_TAG,
                 [left["subjectKind"], left["subjectId"], right["subjectId"], ls["sourceType"],
                  ls["snapshot"], rs["sourceType"], rs["snapshot"], BLOCKING, FEATURES])
    ids = sorted(set(block_ids))
    digest = vector("candidate-blocks-" + name, "", CANDIDATE_BLOCKS, ids, full=True)
    inline = len(ids) <= max_inline
    srcs = sorted([ls, rs], key=lambda s: (s["sourceType"], s["snapshot"], s["recordId"]))
    return {
        "schemaVersion": "match-candidate-v1",
        "candidateId": cid,
        "subjectKind": left["subjectKind"],
        "leftId": left["subjectId"],
        "rightId": right["subjectId"],
        "left": ls,
        "right": rs,
        "blockCount": len(ids),
        "blockDigest": digest,
        "blockIds": ids if inline else [],
        "exactGroupIds": exact_group_ids(left, right),
        "exactConflictIds": exact_conflict_ids(left, right),
        "features": features(left, right),
        "blockingPolicyVersion": BLOCKING,
        "featureSetVersion": FEATURES,
        "provenance": provenance(srcs, None if inline else "blocks-by-candidate:" + cid),
    }


m_left, m_right, w_left, w_right = SIDES["A0"], SIDES["B1"], SIDES["A"], SIDES["B"]
assert m_left["subjectId"] < m_right["subjectId"] and w_left["subjectId"] < w_right["subjectId"]

block_wx = block("wx", "WX", 0, "WX|doi|10.1/abc", [w_left, w_right], 2, G_DOI)
block_w1 = block("w1", "W1", 0, "W1|a survey of graph databases", [w_left, w_right], 1)
block_w1y = block("w1y", "W1", 1, "W1Y|a survey of graph databases|2019", [w_left], 1)
block_w2 = block("w2", "W2", 0, "W2|survey graph databases", [w_left, w_right], 2)
block_r1 = block("r1", "R1", 0, "R1|muller|j", [m_left, m_right], 2)
block_rw = block("rw", "RW", 0, "RW|doi|muller|j|10.1/abc", [m_left, m_right], 2, G_DOI)

mention_candidate = candidate("mention", m_left, m_right, [block_r1["blockId"], block_rw["blockId"]], 32)
work_candidate = candidate("work", w_left, w_right, [block_wx["blockId"], block_w2["blockId"]], 1)

overflow_result = evaluate(m_right, "R1", 2, 64, 4096, 1)
assert overflow_result == {"outcome": "CONTEXT_KEY_OVERFLOW", "keyCount": 2}

link = {
    "schemaVersion": "candidate-block-link-v1",
    "candidateId": work_candidate["candidateId"],
    "blockId": block_wx["blockId"],
    "family": "WX",
    "level": 0,
    "provenance": provenance(work_candidate["provenance"]["sources"]),
}

overflow = {
    "schemaVersion": "candidate-overflow-v1",
    "subjectKind": "MENTION",
    "subjectId": m_right["subjectId"],
    "source": m_right["provenance"]["sources"][0],
    "distinctCandidates": 2,
    "cap": 1,
    "withheldPairs": 2,
    "blockingPolicyVersion": BLOCKING,
    "featureSetVersion": FEATURES,
    "provenance": provenance(m_right["provenance"]["sources"]),
}

goldens = {
    "candidate-side-mention-dblp": m_left,
    "candidate-side-mention-openalex": m_right,
    "candidate-side-work-dblp": w_left,
    "candidate-side-work-openalex": w_right,
    "candidate-block": block_wx,
    "candidate-block-oversize": block_w1,
    "candidate-block-level": block_w1y,
    "candidate-coverage": coverage_member(w_left, block_w1),
    "candidate-coverage-no-block": coverage_no_block(m_right, "R1", 2, overflow_result),
    "match-candidate": mention_candidate,
    "match-candidate-pointer": work_candidate,
    "candidate-block-link": link,
    "candidate-overflow": overflow,
}
oversize_lines = [coverage_member(s, block_w1) for s in sorted([w_left, w_right], key=lambda s: s["subjectId"])]

# ---- vectors ----------------------------------------------------------------------------------

text_inputs = EDGE_NAMES + [
    "jürgen müller", "j. muller", "anna schmidt", "o'brien, mary-kate", "wei wang 0001",
    "the art of computer programming", "of the and", "???", "graph databases.", "preface",
    "a survey of graph databases.", "on the the road", "toward the using of towards",
    "٠٠٠١ graph", "café x² Ⅳ",
]
text_vectors = [{"input": s, "bt": bt(s), "tokens": tokens(s), "name": name_parts(s),
                 "title": title_parts(s)} for s in text_inputs]

key_vectors = []
for sk in sorted(SIDES):
    s = SIDES[sk]
    for f in FAMILY_ORDER:
        if FAMILIES[f][0] != s["subjectKind"]:
            continue
        for level in range(FAMILIES[f][1] + 1):
            key_vectors.append({"side": sk, "family": f, "level": level, "keys": keys(s, f, level)})

BOUNDS = [(64, 4096, 100), (1, 20, 1), (1, 34, 1), (2, 4096, 2)]
outcome_vectors = []
for sk in sorted(SIDES):
    s = SIDES[sk]
    for f in FAMILY_ORDER:
        if FAMILIES[f][0] != s["subjectKind"]:
            continue
        for level in range(FAMILIES[f][1] + 1):
            for mk, mb, ctx in BOUNDS:
                outcome_vectors.append({
                    "side": sk, "family": f, "level": level,
                    "maxKeysPerSubject": mk, "maxKeyBytes": mb, "maxContextKeysPerMention": ctx,
                    "result": evaluate(s, f, level, mk, mb, ctx),
                })

root_inputs = [
    ("R1", 2, "R1C|obrien|mary|smith"), ("R1", 1, "R1F|smith|_"),
    ("W2", 2, "W2AY|art computer programming|obrien|1968"), ("W3", 1, "W3T|obrien|1968|art"),
    ("RW", 0, "RW|doi|obrien|m|10.1000/x|y"), ("R1", 1, "R1F|0001|_"), ("W3", 1, "W3T|smith|2019|the"),
    ("W2", 1, "W2A|a b c d|smith"), ("W1", 1, "W1Y|müller|2019"), ("W1", 1, "W1Y|müller|2019"),
    ("W1", 1, "W1Y|x|0999"), ("RX", 0, "RX|orcid|abc"), ("R1", 1, "R1|obrien|m"),
    ("W3", 2, "W3T|obrien|1968|art"), ("R1", 0, "R1|obrien|mo"), ("R1", 1, "R1F|obrien|mary|x"),
    ("W1", 0, "W1|the  art"), ("W1", 1, "W1Y|the art|_|_"), ("RX", 0, "RX|orcid|"),
    ("RW", 0, "RW|orcid|obrien|m|v"), ("R1", 1, "R1F|_|mary"), ("R1", 1, "R1F|a|b||"),
    ("W1", 0, "W1|x|"), ("W2", 0, "W2|a b c"), ("W2", 0, "W2|a b c d"), ("W2", 0, "W2| a"),
    ("RW", 0, "RW|openalex-work|f|_|W1"), ("RW", 0, "RW|doi|f|_"), ("RX", 0, "RX|orcid|a|b"),
    ("WX", 0, "WX|doi|"), ("WX", 0, "WX|DOI|x"), ("W3", 0, "W3|x|199"), ("W3", 0, "W3|x|١٩٩٩"),
    ("W1", 2, "W1YA|t|_|_"), ("R1", 2, "R1C|f|_|c"), ("R1", 0, "R1|f|_"), ("R1", 0, "R1|f|" + SUPPLEMENTARY),
    ("R1", 1, "R1F|f|" + SUPPLEMENTARY + "xyz"), ("R1", 0, "R1|f|²"), ("W1", 0, "W1|٠ x"),
    ("R1", 0, "R1|a\u0000b|c"), ("W1", 0, "W1|"), ("R1", 0, ""), ("W2", 2, "W2AY|s|_|_"),
]
for kv in key_vectors:
    for k in kv["keys"]:
        root_inputs.append((kv["family"], kv["level"], k))
seen = set()
root_vectors = []
for f, level, kt in root_inputs:
    if (f, level, kt) in seen:
        continue
    seen.add((f, level, kt))
    root_vectors.append({"family": f, "level": level, "keyText": kt, "root": root_key_text(f, level, kt)})

FEATURE_PAIRS = [
    ("A0", "B1"), ("A", "B"), ("C0", "J0"), ("C0", "J1"), ("C1", "J1"), ("C2", "E18"), ("E13", "C1"),
    ("G0", "A1"), ("E20", "E9"), ("E21", "J0"), ("E22", "J1"), ("E21", "E22"), ("F", "G"), ("H", "I"),
    ("A", "I"), ("C", "J"), ("E", "B"), ("A0", "I1"), ("E23", "C2"), ("E24", "C2"), ("E19", "B1"),
    ("I0", "A1"), ("H1", "B2"),
]
feature_vectors = []
for a, b in FEATURE_PAIRS:
    sa, sb = SIDES[a], SIDES[b]
    left, right = (a, b) if sa["subjectId"] < sb["subjectId"] else (b, a)
    feature_vectors.append({
        "left": left, "right": right,
        "features": features(SIDES[left], SIDES[right]),
        "exactGroupIds": exact_group_ids(SIDES[left], SIDES[right]),
        "exactConflictIds": exact_conflict_ids(SIDES[left], SIDES[right]),
    })

lev_vectors = [{"a": a, "b": b, "distance": levenshtein(a, b)} for a, b in [
    ("muller", "muller"), ("muller", "mueller"), ("kitten", "sitting"), ("", "abc"), ("ab", "ba"),
    (SUPPLEMENTARY + "a", "a"), (FAMILY_128, "b" * 127 + "c"), ("王伟", "王")]]

unicode_table = [{"codePoint": cp, "category": unicodedata.category(chr(cp)),
                  "nfd": [ord(c) for c in unicodedata.normalize("NFD", chr(cp))]}
                 for cp in sorted(TOUCHED)]

blocking_vectors = {
    "synthetic": True,
    "generator": {
        "program": "modules/core/tools/gen_candidate_goldens.py",
        "python": platform.python_version(),
        "unicodedata": unicodedata.unidata_version,
    },
    "labels": {"blocking": BLOCKING, "features": FEATURES},
    "sides": SIDES,
    "text": text_vectors,
    "keys": key_vectors,
    "outcomes": outcome_vectors,
    "roots": root_vectors,
    "features": feature_vectors,
    "levenshtein": lev_vectors,
    "unicode": unicode_table,
}

out = sys.argv[1]
for name, value in goldens.items():
    with open(out + "/" + name + ".synthetic.golden.json", "x", encoding="utf-8", newline="\n") as f:
        f.write(compact(value) + "\n")
with open(out + "/candidate-coverage-oversize-lines.synthetic.jsonl", "x", encoding="utf-8",
          newline="\n") as f:
    for line in oversize_lines:
        f.write(compact(line) + "\n")
with open(out + "/candidate-id-vectors.synthetic.json", "x", encoding="utf-8", newline="\n") as f:
    f.write(json.dumps({"synthetic": True, "vectors": vectors}, indent=1, ensure_ascii=True) + "\n")
with open(out + "/candidate-blocking-vectors.synthetic.json", "x", encoding="utf-8",
          newline="\n") as f:
    f.write(json.dumps(blocking_vectors, indent=1, ensure_ascii=True) + "\n")

print("python", platform.python_version(), "unicodedata", unicodedata.unidata_version)
print("goldens", len(goldens), "id-vectors", len(vectors), "sides", len(SIDES), "text",
      len(text_vectors), "keys", len(key_vectors), "outcomes", len(outcome_vectors), "roots",
      len(root_vectors), "features", len(feature_vectors), "unicode-code-points", len(unicode_table))
for name in sorted(goldens):
    print("golden", name)
