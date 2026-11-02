#!/usr/bin/env python3
"""Independent stable-ID vector generator for tests/contracts (test-engineer, work orders 3F-TEST-1 and 3F-TEST-2).

Run as:  python3 -I tests/contracts/tools/gen_id_vectors.py [--check]

Uses hashlib and json only. It implements the framing from the domain-engineer report 05 (hash
framing v1) and shares no code with, and was written without reading, modules/core:

    field(s)  = <UTF-8 byte length in decimal>:<UTF-8 bytes>,
    preimage  = field(domain tag) field("v1") field(input)...
    H         = first 128 bits of SHA-256 of the preimage, as 32 lowercase hex characters
    text hash = "sha256:" + 64 lowercase hex of SHA-256 over the raw UTF-8 text

Every input below is invented and distinct from the inputs of the domain-engineer's own golden
vectors, so the two sets cover different points of the same formulas. The output is synthetic.
The output file is written with sorted-stable layout and a final newline. With --check the script
regenerates in memory and exits 1 if the committed file differs.
"""
import hashlib
import json
import os
import re
import sys

RES = os.path.normpath(os.path.join(
    os.path.dirname(os.path.abspath(__file__)),
    "..", "src", "test", "resources", "contracts",
))


def field(s):
    b = s.encode("utf-8")
    return str(len(b)).encode("ascii") + b":" + b + b","


def preimage_bytes(tag, fields):
    return b"".join(field(x) for x in [tag, "v1"] + list(fields))


def hid(prefix, tag, fields):
    pre = preimage_bytes(tag, fields)
    digest = hashlib.sha256(pre).hexdigest()
    return pre, digest, prefix + ":" + digest[:32]


def text_hash(text):
    return "sha256:" + hashlib.sha256(text.encode("utf-8")).hexdigest()


def sort_utf8(items):
    # UTF-8 unsigned byte order, duplicates removed.
    return sorted(set(items), key=lambda s: s.encode("utf-8"))


def vector(name, kind, prefix, tag, inputs, fields):
    pre, digest, ident = hid(prefix, tag, fields)
    return {
        "name": name,
        "kind": kind,
        "inputs": inputs,
        "tag": tag,
        "fields": list(fields),
        "preimage": pre.decode("utf-8"),
        "preimageHex": pre.hex(),
        "sha256": digest,
        "id": ident,
    }


def orcid_check(base15):
    total = 0
    for ch in base15:
        total = (total + int(ch)) * 2
    result = (12 - total % 11) % 11
    return "X" if result == 10 else str(result)


def fmt_orcid(digits16):
    return "-".join(digits16[i:i + 4] for i in range(0, 16, 4))


def make_orcid(base15):
    return fmt_orcid(base15 + orcid_check(base15))


# --- second, structurally different ORCID reference (work order 3F-TEST-2) --------------------------
# orcid_check above GENERATES the check character with the running (total + digit) * 2 form. The pair
# below is a different formulation, taken from the property the ISO 7064 MOD 11-2 check satisfies: with
# the check character read as a value 0..10 (X is 10) in the last position (weight 1), the weighted sum
# of all sixteen symbols, symbol i having weight 2^(16-i), is congruent to 1 modulo 11. The check
# character is then FOUND by trying 0..10. No code is shared with modules/core.
_ORCID_SHAPE = re.compile(r"^[0-9]{4}-[0-9]{4}-[0-9]{4}-[0-9]{3}[0-9X]$")


def orcid_sum16(symbols16):
    total = 0
    for i, ch in enumerate(symbols16, start=1):
        value = 10 if ch == "X" else int(ch)
        total += value * (2 ** (16 - i))
    return total


def orcid_find_check(base15):
    found = [c for c in range(11) if (orcid_sum16(base15 + ("X" if c == 10 else str(c)))) % 11 == 1]
    assert len(found) == 1, (base15, found)
    return "X" if found[0] == 10 else str(found[0])


def orcid_valid_ref(text):
    """Syntax plus checksum validity only. Says nothing about registry existence or identity."""
    if not _ORCID_SHAPE.match(text):
        return False
    return orcid_sum16(text.replace("-", "")) % 11 == 1


def main():
    vectors = []

    # --- researcher anchors -------------------------------------------------------------------
    r_dblp = vector("researcher-anchor-dblp", "researcher-anchor", "scr1", "scholarchain.researcher",
                    {"source": "DBLP", "sourceAuthorId": "homepages/z/ZetaQ"},
                    ["DBLP", "homepages/z/ZetaQ"])
    r_dblp_multi = vector("researcher-anchor-multibyte", "researcher-anchor", "scr1",
                          "scholarchain.researcher",
                          {"source": "DBLP", "sourceAuthorId": "homepages/n/Nguyễn学者"},
                          ["DBLP", "homepages/n/Nguyễn学者"])
    vectors += [r_dblp, r_dblp_multi]
    rid = r_dblp["id"]
    rid2 = r_dblp_multi["id"]
    orcid_id = "orcid:" + make_orcid("000000034612345")  # computed, not copied

    # --- mentions -------------------------------------------------------------------------
    work_ns = "dblp:conf/synthetic/Contract2023"
    vectors.append(vector("mention-ascii", "mention", "mnt1", "scholarchain.author-mention",
                          {"workId": work_ns, "position": 3, "rawName": "Quincy Q. Contract"},
                          [work_ns, "3", "Quincy Q. Contract"]))
    vectors.append(vector("mention-multibyte-name", "mention", "mnt1", "scholarchain.author-mention",
                          {"workId": work_ns, "position": 0, "rawName": "Đặng Văn 王小明 😀"},
                          [work_ns, "0", "Đặng Văn 王小明 😀"]))
    vectors.append(vector("mention-position-10", "mention", "mnt1", "scholarchain.author-mention",
                          {"workId": work_ns, "position": 10, "rawName": "Quincy Q. Contract"},
                          [work_ns, "10", "Quincy Q. Contract"]))

    # --- work fallback -------------------------------------------------------------------------
    vectors.append(vector("work-fallback-sorted-authors", "work-fallback", "scw1",
                          "scholarchain.work",
                          {"source": "OPENALEX", "normalizedTitle": "contract testing of graphs",
                           "year": 2019, "authors": ["alpha one", "beta two", "gamma three"]},
                          ["OPENALEX", "contract testing of graphs", "2019", "3",
                           "alpha one", "beta two", "gamma three"]))
    vectors.append(vector("work-fallback-unsorted-authors", "work-fallback", "scw1",
                          "scholarchain.work",
                          {"source": "OPENALEX", "normalizedTitle": "contract testing of graphs",
                           "year": 2019, "authors": ["gamma three", "alpha one", "beta two"]},
                          ["OPENALEX", "contract testing of graphs", "2019", "3",
                           "gamma three", "alpha one", "beta two"]))
    vectors.append(vector("work-fallback-no-year-no-authors", "work-fallback", "scw1",
                          "scholarchain.work",
                          {"source": "DBLP", "normalizedTitle": "titre sans année", "year": None,
                           "authors": []},
                          ["DBLP", "titre sans année", "", "0"]))

    # --- coauthor edges (a < b by UTF-8 byte order) --------------------------------------------
    ids_for_edge = sorted([orcid_id, rid], key=lambda s: s.encode("utf-8"))
    a, b = ids_for_edge
    vectors.append(vector("coauthor-edge-orcid-scr", "coauthor-edge", "ce1",
                          "scholarchain.coauthor-edge",
                          {"a": a, "b": b, "windowStart": 2015, "windowEnd": 2019,
                           "policyVersion": "contract-policy-0"},
                          [a, b, "2015", "2019", "contract-policy-0"]))
    a2, b2 = sorted([rid, rid2], key=lambda s: s.encode("utf-8"))
    vectors.append(vector("coauthor-edge-two-scr", "coauthor-edge", "ce1",
                          "scholarchain.coauthor-edge",
                          {"a": a2, "b": b2, "windowStart": 2000, "windowEnd": 2000,
                           "policyVersion": "contract-policy-0"},
                          [a2, b2, "2000", "2000", "contract-policy-0"]))
    edge1 = vectors[-2]["id"]
    # The swapped pair hashes to something else. The Scala side must still reject the swap.
    swapped = vector("coauthor-edge-swapped-reference", "coauthor-edge-swapped", "ce1",
                     "scholarchain.coauthor-edge",
                     {"a": b, "b": a, "windowStart": 2015, "windowEnd": 2019,
                      "policyVersion": "contract-policy-0"},
                     [b, a, "2015", "2019", "contract-policy-0"])
    vectors.append(swapped)
    selfpair = vector("coauthor-edge-self-pair-reference", "coauthor-edge-selfpair", "ce1",
                      "scholarchain.coauthor-edge",
                      {"a": a, "b": a, "windowStart": 2015, "windowEnd": 2019,
                       "policyVersion": "contract-policy-0"},
                      [a, a, "2015", "2019", "contract-policy-0"])
    vectors.append(selfpair)

    # --- source evidence + graph edges -----------------------------------------------------------
    src_unsorted = ["dblp:conf/synthetic/Zed2022", "dblp:conf/synthetic/Alpha2021",
                    "dblp:conf/synthetic/Zed2022", "dblp:conf/synthetic/Mid2020"]
    src_sorted = sort_utf8(src_unsorted)
    sev = vector("source-evidence-unsorted-duplicates", "source-evidence", "sev1",
                 "scholarchain.source-evidence", {"sourceRecordIds": src_unsorted}, src_sorted)
    vectors.append(sev)
    vectors.append(vector("graph-edge-coauthored-with", "graph-edge", "ge1",
                          "scholarchain.graph-edge",
                          {"edgeClass": "COAUTHORED_WITH", "from": a, "to": b,
                           "policyVersion": "contract-policy-0", "sourceEvidence": edge1,
                           "sourceEvidenceRule": "coauthor-edge-id"},
                          ["COAUTHORED_WITH", a, b, "contract-policy-0", edge1]))
    mention_id = vectors[2]["id"]  # first mention
    vectors.append(vector("graph-edge-authored", "graph-edge", "ge1", "scholarchain.graph-edge",
                          {"edgeClass": "AUTHORED", "from": mention_id, "to": work_ns,
                           "policyVersion": "contract-policy-0", "sourceEvidence": sev["id"],
                           "sourceEvidenceRule": "sev1-of-sorted-distinct-source-record-ids",
                           "sourceRecordIds": src_unsorted},
                          ["AUTHORED", mention_id, work_ns, "contract-policy-0", sev["id"]]))

    # --- text hash / chunks -------------------------------------------------------------------------
    chunk_text = "Contrat de test: 研究 協力 – synthetic abstract.\n"
    th = text_hash(chunk_text)
    th2 = text_hash("")
    vectors.append(vector("chunk-ordinal-absent", "chunk", "chk1", "scholarchain.chunk",
                          {"entityId": work_ns, "sourceVersion": "snap-contract-1",
                           "documentType": "abstract", "ordinal": None, "text": chunk_text,
                           "textHash": th},
                          [work_ns, "snap-contract-1", "abstract", "", th]))
    vectors.append(vector("chunk-ordinal-zero", "chunk", "chk1", "scholarchain.chunk",
                          {"entityId": work_ns, "sourceVersion": "snap-contract-1",
                           "documentType": "abstract", "ordinal": 0, "text": chunk_text,
                           "textHash": th},
                          [work_ns, "snap-contract-1", "abstract", "0", th]))
    vectors.append(vector("chunk-ordinal-seven-empty-text", "chunk", "chk1", "scholarchain.chunk",
                          {"entityId": work_ns, "sourceVersion": "snap-contract-1",
                           "documentType": "body", "ordinal": 7, "text": "", "textHash": th2},
                          [work_ns, "snap-contract-1", "body", "7", th2]))
    chunk_id = vectors[-3]["id"]

    # --- evidence -----------------------------------------------------------------------------------------
    run_entropy = bytes(range(0xF1, 0x100)) + bytes([0x01])  # 16 bytes
    assert len(run_entropy) == 16
    run_id = "run-" + run_entropy.hex()
    vectors.append(vector("evidence-text-chunk-with-run", "evidence", "ev1", "scholarchain.evidence",
                          {"evidenceType": "TEXT_CHUNK", "subjectId": work_ns,
                           "payloadRef": chunk_id, "runId": run_id, "textHash": th},
                          ["TEXT_CHUNK", work_ns, chunk_id, run_id, th]))
    vectors.append(vector("evidence-no-run-no-text", "evidence", "ev1", "scholarchain.evidence",
                          {"evidenceType": "METRIC", "subjectId": a,
                           "payloadRef": "metric:DISTINCT_COAUTHOR_COUNT", "runId": None,
                           "textHash": None},
                          ["METRIC", a, "metric:DISTINCT_COAUTHOR_COUNT", "", ""]))
    ev_ids = [vectors[-2]["id"], vectors[-1]["id"]]

    # --- bundle ---------------------------------------------------------------------------------------------
    query_id = "qry-fedcba9876543210"
    bundle_unsorted = [ev_ids[1], ev_ids[0], ev_ids[1]]
    vectors.append(vector("evidence-bundle-unsorted-duplicates", "evidence-bundle", "evb1",
                          "scholarchain.evidence-bundle",
                          {"queryId": query_id, "evidenceIds": bundle_unsorted},
                          [query_id] + sort_utf8(bundle_unsorted)))

    # --- match decisions ------------------------------------------------------------------------------------
    mention2 = vectors[3]["id"]
    vectors.append(vector("match-decision-mention-to-researcher", "match-decision", "md1",
                          "scholarchain.match-decision",
                          {"sourceId": mention2, "targetId": orcid_id,
                           "policyVersion": "contract-policy-0", "runId": run_id},
                          [mention2, orcid_id, "contract-policy-0", run_id]))

    # --- other hashed scheme ids -----------------------------------------------------------------------------
    vectors.append(vector("venue-name", "venue-name", "scv1", "scholarchain.venue",
                          {"source": "DBLP", "normalizedName": "contract conference"},
                          ["DBLP", "contract conference"]))
    vectors.append(vector("institution-name", "institution-name", "sci1", "scholarchain.institution",
                          {"source": "OPENALEX", "normalizedName": "université de contrat"},
                          ["OPENALEX", "université de contrat"]))
    vectors.append(vector("topic-name", "topic-name", "sct1", "scholarchain.topic",
                          {"source": "OPENALEX", "normalizedName": "contract testing"},
                          ["OPENALEX", "contract testing"]))
    vectors.append(vector("dataset-snapshot", "dataset-snapshot", "dss1",
                          "scholarchain.dataset-snapshot",
                          {"source": "DBLP", "snapshot": "snap-contract-1"},
                          ["DBLP", "snap-contract-1"]))

    # --- framing collision resistance (ambiguity probes) ------------------------------------------------------------
    # The classic concatenation ambiguity: moving a boundary between fields must change the hash.
    probe1 = vector("framing-probe-boundary-1", "framing-probe", "scv1", "scholarchain.venue",
                    {"source": "DBLP", "normalizedName": "ab c"}, ["DBLP", "ab c"])
    probe2 = vector("framing-probe-boundary-2", "framing-probe", "scv1", "scholarchain.venue",
                    {"source": "DBLPa", "normalizedName": "b c"}, ["DBLPa", "b c"])
    vectors += [probe1, probe2]

    # --- ORCID ---------------------------------------------------------------------------------------------------------
    orcids = []
    for base in ["000000021825009", "000000034612345", "000000011234567", "000000000000000"]:
        orcids.append({"value": make_orcid(base), "valid": True, "reason": "computed MOD 11-2 check"})
    # an iD whose check character is X
    for n in range(1000):
        base = "0000000%08d" % n
        if orcid_check(base) == "X":
            orcids.append({"value": make_orcid(base), "valid": True,
                           "reason": "check character X (remainder 10)"})
            x_base = base
            break
    valid_known = make_orcid("000000021825009")
    # flipped digit: change one digit of a valid iD, check character kept
    flipped = valid_known[:2] + ("9" if valid_known[2] != "9" else "8") + valid_known[3:]
    orcids.append({"value": flipped, "valid": False, "reason": "digit changed, check kept"})
    x_valid = make_orcid(x_base)
    orcids.append({"value": x_valid[:-1] + "0", "valid": False, "reason": "X replaced by 0"})
    orcids.append({"value": x_valid[:-1] + "x", "valid": False, "reason": "lowercase x"})
    wrong_check = valid_known[:-1] + str((int(valid_known[-1]) + 1) % 10)
    orcids.append({"value": wrong_check, "valid": False, "reason": "check digit changed"})
    orcids.append({"value": valid_known.replace("-", ""), "valid": False, "reason": "no hyphens"})
    orcids.append({"value": "https://orcid.org/" + valid_known, "valid": False, "reason": "URL form"})
    orcids.append({"value": valid_known + " ", "valid": False, "reason": "trailing space"})
    orcids.append({"value": valid_known[:-1], "valid": False, "reason": "too short"})
    orcids.append({"value": "", "valid": False, "reason": "empty"})
    # the publicly documented example of ORCID, repeated as a check on our arithmetic
    assert make_orcid("000000021825009") == "0000-0002-1825-0097"

    # --- UTF-8 vs UTF-16 pair ordering -------------------------------------------------------------------------------------
    def cmp8(x, y):
        bx, by = x.encode("utf-8"), y.encode("utf-8")
        return (bx > by) - (bx < by)

    def cmp16(x, y):
        bx, by = x.encode("utf-16-be"), y.encode("utf-16-be")
        # compare as UTF-16 code units, which for big-endian bytes is lexicographic on bytes
        return (bx > by) - (bx < by)

    ordering_pairs = [
        ("～", "\U0001f600"),   # BMP high vs supplementary: the two orders disagree
        ("\U0001f600", "～"),
        ("a", "b"),
        ("a", "a"),
        ("é", "z"),                  # U+00E9 (C3 A9) after ASCII z
        ("ab", "abc"),
        ("퟿", ""),
        ("￿", "\U00010000"),
    ]
    ordering = [{"a": x, "b": y, "utf8Compare": cmp8(x, y), "utf16Compare": cmp16(x, y)}
                for x, y in ordering_pairs]
    # identity checks of the probe: the two orders disagree for the first case
    assert cmp8("～", "\U0001f600") == -1 and cmp16("～", "\U0001f600") == 1

    # --- run IDs ----------------------------------------------------------------------------------------------------------
    run_vectors = [
        {"entropyHex": run_entropy.hex(), "id": run_id},
        {"entropyHex": "00" * 16, "id": "run-" + "00" * 16},
        {"entropyHex": "ff" * 16, "id": "run-" + "ff" * 16},
        {"entropyHex": "0123456789abcdeffedcba9876543210",
         "id": "run-0123456789abcdeffedcba9876543210"},
    ]

    text_hashes = [
        {"text": "", "hash": text_hash("")},
        {"text": "abc", "hash": text_hash("abc")},
        {"text": chunk_text, "hash": th},
        {"text": "\U0001f600 ～ Nguyễn", "hash": text_hash("\U0001f600 ～ Nguyễn")},
        {"text": "line\r\nbreak\n", "hash": text_hash("line\r\nbreak\n")},
    ]

    # --- OpenAlex author anchors (work order 3F-TEST-2) --------------------------------------------------------
    # scr1 over (source wire, bare author token). The spelling of the bare token is the one the anchor
    # stores; no fixed length is implied: a one-digit and a thirty-digit token are included on purpose.
    oa_tokens = ["A5016346717", "A1", "A" + "123456789012345678901234567890"]
    openalex_anchors = []
    for tok in oa_tokens:
        pre, digest, ident = hid("scr1", "scholarchain.researcher", ["OPENALEX", tok])
        openalex_anchors.append({"source": "OPENALEX", "sourceAuthorId": tok,
                                 "preimageHex": pre.hex(), "sha256": digest, "id": ident})

    # --- published ORCID example iDs (work order 3F-TEST-2) ---------------------------------------------------------
    # The three iDs are the published ORCID examples named in the work order. Their validity is
    # confirmed here by COMPUTATION with the reference above; the ORCID page was not read in this
    # session. Variants: every single-symbol substitution and every adjacent transposition of each
    # example, with validity decided by the reference alone.
    published = ["0000-0002-1825-0097", "0000-0001-5109-3700", "0000-0002-1694-233X"]
    for iid in published:
        assert orcid_valid_ref(iid), iid
        assert orcid_find_check(iid.replace("-", "")[:15]) == iid[-1], iid
        assert make_orcid(iid.replace("-", "")[:15]) == iid, iid  # the two formulations agree
    assert published[2].endswith("X")
    orcid_published = []
    for iid in published:
        variants = []
        positions = [i for i, ch in enumerate(iid) if ch != "-"]
        for i in positions:
            for sym in "0123456789X":
                if sym == iid[i] or (sym == "X" and i != 18):
                    continue
                variants.append(iid[:i] + sym + iid[i + 1:])
        for a_i, b_i in zip(positions, positions[1:]):
            if iid[a_i] != iid[b_i]:
                swapped = list(iid)
                swapped[a_i], swapped[b_i] = swapped[b_i], swapped[a_i]
                variants.append("".join(swapped))
        variants = sorted(set(variants))
        orcid_published.append({
            "value": iid,
            "valid": orcid_valid_ref(iid),
            "variants": [{"value": v, "valid": orcid_valid_ref(v)} for v in variants],
        })

    doc = {
        "generator": "tests/contracts/tools/gen_id_vectors.py",
        "framing": "preimage = field(tag) field(\"v1\") field(input)...; field(s) = <utf8 length>:<utf8>, ;"
                   " id = prefix + \":\" + first 32 hex of sha256(preimage)",
        "synthetic": True,
        "vectors": vectors,
        "orcid": orcids,
        "utf8Ordering": ordering,
        "runIds": run_vectors,
        "textHashes": text_hashes,
        "refs": {"orcidId": orcid_id, "runId": run_id, "queryId": query_id},
        "openalexAnchors": openalex_anchors,
        "orcidPublished": orcid_published,
    }
    files = {"id-vectors.independent.json": json.dumps(doc, indent=1, ensure_ascii=False) + "\n"}
    files.update(record_files(vectors, doc["refs"]))
    return files


def compact(obj):
    return json.dumps(obj, ensure_ascii=False, separators=(",", ":"))


def by_name(vectors, name):
    return [v for v in vectors if v["name"] == name][0]


def answer_hash(query_id, summary, abstained, claims):
    # Framing of the answer hash is taken from the doc comment of StableIds.answerHash (the report
    # only says "framed query/summary/abstained/claims"), so this one vector is less independent.
    fields = [query_id, summary, "true" if abstained else "false", str(len(claims))]
    for c in claims:
        fields += [c["claimId"], c["text"], c["verificationStatus"], str(len(c["evidenceIds"]))]
        fields += c["evidenceIds"]
    return "sha256:" + hashlib.sha256(preimage_bytes("scholarchain.answer", fields)).hexdigest()


def record_files(vectors, refs):
    """Full synthetic records whose ID fields come from the vectors above. Wire order is the
    declaration order documented for each record. Whole doubles are written as integers because
    the wire writes 2 and not 2.0."""
    run_id = refs["runId"]
    policy = "contract-policy-0"
    prov = {
        "schemaVersion": "provenance-v1",
        "producer": "contract.test-fixture",
        "sources": [{"sourceType": "DBLP", "snapshot": "snap-contract-1",
                     "recordId": "conf/synthetic/Contract2023"}],
        "sourcesPointer": None,
        "runId": run_id,
        "policyVersion": policy,
        "modelVersion": None,
        "promptVersion": None,
        "textHash": None,
    }
    work_ns = "dblp:conf/synthetic/Contract2023"
    edge_v = by_name(vectors, "coauthor-edge-orcid-scr")
    a, b = edge_v["inputs"]["a"], edge_v["inputs"]["b"]
    ce_id = edge_v["id"]
    works = sort_utf8(["dblp:conf/synthetic/Contract2019", "dblp:conf/synthetic/Contract2016"])
    out = {}

    out["coauthor-edge"] = {
        "schemaVersion": "coauthor-edge-v1", "edgeId": ce_id, "researcherA": a, "researcherB": b,
        "windowStartYear": 2015, "windowEndYear": 2019, "jointPublicationCount": 4,
        "firstCollaborationYear": 2016, "lastCollaborationYear": 2019,
        "representativeWorkIds": works, "supportingWorksPointer": None,
        "minIdentityConfidence": 0.5, "policyVersion": policy, "provenance": prov,
    }

    mention = by_name(vectors, "mention-ascii")
    out["authorship-accepted"] = {
        "schemaVersion": "authorship-v1", "workId": work_ns, "mentionId": mention["id"],
        "position": 3, "year": 2023, "researcherId": a, "resolution": "ACCEPTED",
        "confidence": 0.875, "provenance": prov,
    }
    out["authorship-unresolved"] = {
        "schemaVersion": "authorship-v1", "workId": work_ns, "mentionId": mention["id"],
        "position": 3, "year": None, "researcherId": None, "resolution": "UNRESOLVED",
        "confidence": None, "provenance": prov,
    }

    md = by_name(vectors, "match-decision-mention-to-researcher")
    out["match-decision"] = {
        "schemaVersion": "match-decision-v1", "decisionId": md["id"],
        "sourceKind": "AuthorMention", "targetKind": "Researcher",
        "sourceId": md["inputs"]["sourceId"], "targetId": md["inputs"]["targetId"],
        "features": {"coauthor_overlap": 0.25, "name_exact": 1},
        "rulesFired": ["rule-contract-1"], "decision": "ACCEPTED", "confidence": 0.875,
        "reasonCodes": ["contract-reason"], "policyVersion": policy, "modelVersion": None,
        "promptVersion": None, "decidedAt": "2026-03-04T05:06:07Z", "runId": run_id,
        "provenance": prov,
    }

    ge = by_name(vectors, "graph-edge-coauthored-with")
    props = {"firstCollaborationYear": "2016", "jointPublicationCount": "4",
             "lastCollaborationYear": "2019", "supportingWorksPointer": "pointer:contract-works-1",
             "windowEndYear": "2019", "windowStartYear": "2015"}
    out["graph-edge"] = {
        "schemaVersion": "graph-edge-v1", "edgeId": ge["id"], "fromId": a,
        "edgeClass": "COAUTHORED_WITH", "toId": b, "policyVersion": policy,
        "sourceEvidence": ce_id,
        "properties": {k: props[k] for k in sorted(props, key=lambda s: s.encode("utf-8"))},
        "provenance": prov,
    }
    gea = by_name(vectors, "graph-edge-authored")
    out["graph-edge-authored"] = {
        "schemaVersion": "graph-edge-v1", "edgeId": gea["id"], "fromId": gea["inputs"]["from"],
        "edgeClass": "AUTHORED", "toId": gea["inputs"]["to"], "policyVersion": policy,
        "sourceEvidence": gea["inputs"]["sourceEvidence"], "properties": {}, "provenance": prov,
    }

    ev = by_name(vectors, "evidence-text-chunk-with-run")
    chunk = by_name(vectors, "chunk-ordinal-absent")
    ev_prov = dict(prov)
    ev_prov["textHash"] = chunk["inputs"]["textHash"]
    out["evidence-item"] = {
        "schemaVersion": "evidence-v1", "evidenceId": ev["id"], "evidenceType": "TEXT_CHUNK",
        "subjectId": work_ns, "payloadRef": chunk["id"], "workId": work_ns,
        "sourceUri": "s3://example-contract-bucket/chunks/1", "chunkId": chunk["id"],
        "graphPath": None, "score": 0.5, "text": chunk["inputs"]["text"], "provenance": ev_prov,
    }
    # evidence ID must be recomputed from the provenance of the item itself
    assert ev["inputs"]["runId"] == ev_prov["runId"]
    assert ev["inputs"]["textHash"] == ev_prov["textHash"]

    out["researcher-metrics"] = {
        "schemaVersion": "researcher-metrics-v1", "researcherId": a, "publicationCount": 4,
        "distinctCoauthorCount": 2, "totalCoauthorOccurrences": 5,
        "averageCoauthorsPerPaper": 1.25, "maximumCoauthorsOnOnePaper": 2,
        "maximumTeamWorkIds": works, "weightedDegree": 3, "componentId": "component-7",
        "componentSize": 3, "communityId": None, "bridgeScore": None, "bridgeMeasureName": None,
        "coreness": 1, "windowStartYear": 2015, "windowEndYear": 2019,
        "metricVersion": "contract-metrics-0", "unresolvedMentionCount": 0, "provenance": prov,
    }
    out["researcher-metrics-bridge"] = dict(out["researcher-metrics"])
    out["researcher-metrics-bridge"].update(
        {"communityId": "community-3", "bridgeScore": 0.5,
         "bridgeMeasureName": "contract-bridge-measure-0"})
    # a Python dict keeps insertion order, so the update above did not move the keys

    query_id = refs["queryId"]
    bundle = by_name(vectors, "evidence-bundle-unsorted-duplicates")
    ev_ids = sort_utf8(bundle["inputs"]["evidenceIds"])
    window = {"startYear": 2015, "endYear": 2019}
    ans_prov = {
        "schemaVersion": "provenance-v1", "producer": "contract.test-fixture",
        "sources": [{"sourceType": "USER_QUERY", "snapshot": "contract-runtime",
                     "recordId": query_id}],
        "sourcesPointer": None, "runId": run_id, "policyVersion": None,
        "modelVersion": "contract-model-0", "promptVersion": "contract-prompt-0", "textHash": None,
    }
    claim = {
        "schemaVersion": "answer-claim-v1", "claimId": "claim-1",
        "text": "Quincy Contract has 2 distinct coauthors between 2015 and 2019.",
        "evidenceIds": [ev_ids[0]], "verificationStatus": "VERIFIED", "uncertainty": None,
        "window": window, "provenance": ans_prov,
    }
    summary = "Quincy Contract has the most distinct coauthors in the window."
    out["answer-response"] = {
        "schemaVersion": "answer-response-v1", "queryId": query_id, "bundleId": bundle["id"],
        "summary": summary,
        "researchers": [{"researcherId": a, "displayName": "Quincy Contract", "rank": 1,
                         "metric": "DISTINCT_COAUTHOR_COUNT", "value": 2, "window": window,
                         "evidenceIds": [ev_ids[0]]}],
        "claims": [claim], "abstained": False,
        "answerHash": answer_hash(query_id, summary, False, [claim]), "provenance": ans_prov,
    }
    abstain_summary = "The evidence does not support an answer."
    out["answer-response-abstained"] = {
        "schemaVersion": "answer-response-v1", "queryId": query_id, "bundleId": bundle["id"],
        "summary": abstain_summary, "researchers": [], "claims": [], "abstained": True,
        "answerHash": answer_hash(query_id, abstain_summary, True, []), "provenance": ans_prov,
    }
    out["provenance"] = prov
    return {"records/" + k + ".independent.json": compact(v) + "\n" for k, v in out.items()}


if __name__ == "__main__":
    files = main()
    if "--check" in sys.argv:
        bad = []
        for rel, text in files.items():
            path = os.path.join(RES, rel)
            try:
                with open(path, encoding="utf-8") as fh:
                    committed = fh.read()
            except FileNotFoundError:
                bad.append(rel + " (missing)")
                continue
            if committed != text:
                bad.append(rel)
        # a stale file that the generator no longer produces is also a difference
        rdir = os.path.join(RES, "records")
        if os.path.isdir(rdir):
            for n in sorted(os.listdir(rdir)):
                if "records/" + n not in files:
                    bad.append("records/" + n + " (stale)")
        if bad:
            sys.stderr.write("differs from regeneration: " + ", ".join(bad) + "\n")
            sys.exit(1)
        print("identical (%d files)" % len(files))
    else:
        os.makedirs(os.path.join(RES, "records"), exist_ok=True)
        for rel, text in files.items():
            with open(os.path.join(RES, rel), "w", encoding="utf-8", newline="\n") as fh:
                fh.write(text)
        print("wrote %d files under %s" % (len(files), RES))
