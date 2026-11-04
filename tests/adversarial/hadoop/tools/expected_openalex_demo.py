#!/usr/bin/env python3
"""Expected J02 demonstration values for the real OpenAlex API sample
(test-engineer, work order 4C-TEST-ADVERSARIAL-1).

Run from the repository root as:

    python3 -I -B tests/adversarial/hadoop/tools/expected_openalex_demo.py [--check]

Standard library only (hashlib, json, os, re, sys, unicodedata). It reads
datasets/samples/api-pilot/openalex/openalex-works.minimized.jsonl and writes
tests/adversarial/hadoop/src/test/resources/expected/openalex-demo.expected.json. It runs no Hadoop
and reads nothing under modules/. It is a second implementation of the frozen J02 design:
docs/agent-runs/phase-04/phase-4c/08-frozen-design.md (sections 1, 3 and 4) and
11-frozen-design-addendum-1.md, with the contract rules of 03 sections 1 to 7. The stable-ID
framing, the identifier normalization and the mention-ID formula are the same second
implementations as test-engineer's own tests/contracts/tools/gen_source_assertion_vectors.py and
gen_id_vectors.py, copied here so that this script stands alone (no script imports another).

Names of field tallies come from the fixed vocabulary listed in modules/hadoop/JOBS.md (J02,
"Counters and field tallies"); 08 fixes only their families. Where 08 and 11 leave a tally's exact
trigger open, the reading used here is listed under "interpretations" in the output, so a
disagreement can be judged against the text rather than against the code.

With --check the script regenerates in memory and exits 1 if the committed file differs.
"""
import hashlib
import json
import os
import re
import sys
import unicodedata

INPUT = "datasets/samples/api-pilot/openalex/openalex-works.minimized.jsonl"
OUT = "tests/adversarial/hadoop/src/test/resources/expected/openalex-demo.expected.json"
SNAPSHOT = "adv-openalex-demo"
MAX_TOKEN = 512
PRODUCER = "SourceNormalizeJob"
POLICY = "openalex-slice-v1"
OPENALEX_URL = "https://openalex.org/"
ORCID_URL = "https://orcid.org/"

# ---- IdHash framing (03 section 3) --------------------------------------------------------------


def field(s):
    b = s.encode("utf-8")
    return str(len(b)).encode("ascii") + b":" + b + b","


def hashed(prefix, tag, fields):
    pre = b"".join(field(x) for x in [tag, "v1"] + list(fields))
    return prefix + ":" + hashlib.sha256(pre).hexdigest()[:32]


def assertion_id(snapshot, record, path, namespace):
    return hashed("sia1", "scholarchain.source-identifier-assertion",
                  ["OPENALEX", snapshot, record, path, namespace])


def association_id(snapshot, record, path, kind):
    return hashed("sas1", "scholarchain.source-association",
                  ["OPENALEX", snapshot, record, path, kind])


def mention_id(work_id, position, raw_name):
    return hashed("mnt1", "scholarchain.author-mention", [work_id, str(position), raw_name])


# ---- code point sets and DOI rules (as gen_text_normalization_vectors.py) -----------------------

WHITESPACE_SET = frozenset(
    [0x09, 0x0A, 0x0B, 0x0C, 0x0D, 0x20, 0x85, 0xA0, 0x1680] + list(range(0x2000, 0x200B))
    + [0x2028, 0x2029, 0x202F, 0x205F, 0x3000])
JAVA_SPACE_LIKE = frozenset(
    list(range(0x09, 0x0E)) + list(range(0x1C, 0x21)) + [0xA0, 0x1680]
    + list(range(0x2000, 0x200B)) + [0x2028, 0x2029, 0x202F, 0x205F, 0x3000])


def is_iso_control(cp):
    return cp <= 0x1F or 0x7F <= cp <= 0x9F


def is_blank(s):
    return all(ord(c) in JAVA_SPACE_LIKE for c in s)


def is_token(s):
    return (0 < len(s) <= MAX_TOKEN
            and not any(ord(c) in JAVA_SPACE_LIKE or is_iso_control(ord(c)) for c in s))


def trim(s):
    a, b = 0, len(s)
    while a < b and ord(s[a]) in WHITESPACE_SET:
        a += 1
    while b > a and ord(s[b - 1]) in WHITESPACE_SET:
        b -= 1
    return s[a:b]


def nfc(s):
    return unicodedata.normalize("NFC", s)


def lexical_doi(s):
    trimmed = trim(nfc(s))
    if not is_token(trimmed):
        return None
    body = trimmed
    for prefix in ["https://doi.org/", "http://doi.org/", "https://dx.doi.org/",
                   "http://dx.doi.org/", "doi:"]:
        if "".join(chr(ord(c) + 32) if "A" <= c <= "Z" else c for c in trimmed[:len(prefix)]) == prefix:
            body = trimmed[len(prefix):]
            break
    n = nfc(body.lower())
    if n == "":
        return None
    rest = n[3:] if n.startswith("10.") else None
    shaped = rest is not None and 1 <= rest.find("/") < len(rest) - 1
    return n, shaped


_ORCID = re.compile(r"[0-9]{4}-[0-9]{4}-[0-9]{4}-[0-9]{3}[0-9X]", re.ASCII)


def orcid_valid(t):
    if not _ORCID.fullmatch(t):
        return False
    total = 0
    for i, c in enumerate(t.replace("-", "")):
        total += (10 if c == "X" else ord(c) - 48) * (2 ** (15 - i))
    return total % 11 == 1


def letter_digits(letter, s):
    return len(s) >= 2 and s[0] == letter and all("0" <= c <= "9" for c in s[1:])


def strip_url(raw):
    return raw[len(OPENALEX_URL):] if raw.startswith(OPENALEX_URL) else raw


def normalize(namespace, raw):
    if namespace == "doi":
        r = lexical_doi(raw)
        out = r[0] if r and r[1] else None
    elif namespace == "orcid":
        bare = raw[len(ORCID_URL):] if raw.startswith(ORCID_URL) else raw
        out = bare if orcid_valid(bare) else None
    elif namespace == "openalex-author":
        bare = strip_url(raw)
        out = bare if (letter_digits("A", bare) and bare not in ("A9999999999", "A5317838346")
                       and len(bare) <= MAX_TOKEN) else None
    elif namespace in ("openalex-work", "openalex-institution", "openalex-topic"):
        bare = strip_url(raw)
        letter = {"openalex-work": "W", "openalex-institution": "I", "openalex-topic": "T"}[namespace]
        out = bare if letter_digits(letter, bare) and len(bare) <= MAX_TOKEN else None
    else:
        out = None
    return out if out is not None and is_token(out) else None


def counter_ns(namespace):
    return "ASSERTIONS_" + namespace.upper().replace("-", "_")


# ---- JSON with exact number text ----------------------------------------------------------------


class Num(str):
    """The exact text of a JSON number."""


def parse_line(text):
    def pairs(items):
        keys = [k for k, _ in items]
        if len(keys) != len(set(keys)):
            raise ValueError("duplicate key")
        return dict(items)
    return json.loads(text, object_pairs_hook=pairs, parse_float=Num, parse_int=Num)


# ---- the field visit (08 section 3, 11) ---------------------------------------------------------

SELECTED_TOP = {"id", "ids", "doi", "title", "display_name", "type", "publication_year",
                "authorships", "primary_topic", "topics", "abstract_inverted_index", "is_xpac"}
SELECTED_AUTHORSHIP = {"author", "raw_author_name", "raw_affiliation_strings", "raw_orcid",
                       "institutions"}
SELECTED_AUTHOR = {"id", "display_name", "orcid", "observed_orcids"}
SELECTED_INSTITUTION = {"id", "ror", "display_name"}
SELECTED_TOPIC = {"id", "display_name", "score"}
NAMED_IDS = {"openalex": ("openalex-work", "IDS_OPENALEX"), "doi": ("doi", "IDS_DOI"),
             "mag": ("mag", "IDS_MAG"), "pmid": ("pmid", "IDS_PMID"), "pmcid": ("pmcid", "IDS_PMCID")}


class Tallies(dict):
    def add(self, name, n=1):
        self[name] = self.get(name, 0) + n


def id_state(obj, key):
    """'missing', 'null', 'blank' or the string. The sample holds no other type."""
    if key not in obj:
        return "missing"
    v = obj[key]
    if v is None:
        return "null"
    assert isinstance(v, str) and not isinstance(v, Num), (key, v)
    assert not any(is_iso_control(ord(c)) for c in v) and len(v) <= MAX_TOKEN
    return "blank" if is_blank(v) else v


def assemble(rec, snapshot, tallies, out):
    work_raw = rec["id"]
    bare_w = normalize("openalex-work", work_raw)
    assert bare_w is not None
    work_id = "openalex:" + bare_w
    assertions, associations = [], []

    def assertion(subject_kind, subject_id, namespace, path, raw):
        assertions.append({
            "assertionId": assertion_id(snapshot, bare_w, path, namespace),
            "subjectKind": subject_kind, "subjectId": subject_id, "namespace": namespace,
            "sourcePath": path, "rawValue": raw, "normalizedValue": normalize(namespace, raw)})
        return normalize(namespace, raw)

    def association(kind, from_id, to_id, path, index, score):
        associations.append({
            "associationId": association_id(snapshot, bare_w, path, kind), "kind": kind,
            "fromId": from_id, "toId": to_id, "sourcePath": path, "sourceIndex": index,
            "score": score})

    def state_tally(state, fieldname):
        if state in ("missing", "null", "blank"):
            tallies.add({"missing": "FIELD_MISSING_", "null": "FIELD_NULL_",
                         "blank": "FIELD_BLANK_"}[state] + fieldname)
            return False
        return True

    for key in rec:
        if key not in SELECTED_TOP:
            tallies.add("UNMAPPED_TOP_LEVEL_FIELD")

    # id
    assertion("WORK", work_id, "openalex-work", "id", work_raw)
    # ids, document order of members, then the named keys that are absent
    ids = rec.get("ids")
    if ids is None:
        tallies.add("FIELD_MISSING_IDS" if "ids" not in rec else "FIELD_NULL_IDS")
        ids = {}
    for key, value in ids.items():
        namespace, fieldname = NAMED_IDS.get(key, ("openalex-ids-other", "IDS_OTHER"))
        st = id_state(ids, key)
        if state_tally(st, fieldname):
            norm = assertion("WORK", work_id, namespace, "ids." + key, st)
            if key == "openalex":
                if norm is None:
                    tallies.add("IDS_OPENALEX_NOT_NORMALIZED")
                if norm != bare_w:
                    tallies.add("IDS_OPENALEX_DIFFERS")
            if key == "doi" and norm is None:
                tallies.add("DOI_NOT_NORMALIZED")
    for key, (_, fieldname) in NAMED_IDS.items():
        if key not in ids and "ids" in rec and rec["ids"] is not None:
            tallies.add("FIELD_MISSING_" + fieldname)
    # title, display_name, type, publication_year
    title = rec["title"]
    assert isinstance(title, str) and not is_blank(title)
    dn = id_state(rec, "display_name")
    if state_tally(dn, "DISPLAY_NAME") and dn != title:
        tallies.add("TITLE_DISPLAY_NAME_DIFFERS")
    rtype = id_state(rec, "type")
    record_type = rtype if state_tally(rtype, "TYPE") else None
    year = rec.get("publication_year")
    if year is None:
        tallies.add("FIELD_MISSING_PUBLICATION_YEAR" if "publication_year" not in rec
                    else "FIELD_NULL_PUBLICATION_YEAR")
    else:
        assert isinstance(year, Num) and re.fullmatch(r"[0-9]{4}", year)
        year = int(year)
    # doi
    doi_values = []
    st = id_state(rec, "doi")
    if state_tally(st, "DOI"):
        if assertion("WORK", work_id, "doi", "doi", st) is None:
            tallies.add("DOI_NOT_NORMALIZED")
    shaped = sorted({a["normalizedValue"] for a in assertions
                     if a["namespace"] == "doi" and a["normalizedValue"] is not None})
    doi_values = shaped
    # authorships
    auths = rec.get("authorships")
    if auths is None:
        tallies.add("FIELD_MISSING_AUTHORSHIPS" if "authorships" not in rec
                    else "FIELD_NULL_AUTHORSHIPS")
        auths = []
    if len(auths) == 0:
        tallies.add("ZERO_AUTHOR_WORK")
    mentions = []
    for i, a in enumerate(auths):
        for key in a:
            if key not in SELECTED_AUTHORSHIP:
                tallies.add("UNMAPPED_NESTED_FIELD")
        raw_name = a.get("raw_author_name")
        assert isinstance(raw_name, str) and not is_blank(raw_name)
        mid = mention_id(work_id, i, raw_name)
        base = "authorships[%d]" % i
        author = a.get("author")
        orcids = set()
        if author is None:
            tallies.add("FIELD_MISSING_AUTHOR" if "author" not in a else "FIELD_NULL_AUTHOR")
            author = {}
        else:
            for key in author:
                if key not in SELECTED_AUTHOR:
                    tallies.add("UNMAPPED_NESTED_FIELD")
            st = id_state(author, "id")
            if state_tally(st, "AUTHOR_ID"):
                if assertion("MENTION", mid, "openalex-author", base + ".author.id", st) is None:
                    tallies.add("AUTHOR_ID_NOT_NORMALIZED")
            st = id_state(author, "orcid")
            if state_tally(st, "AUTHOR_ORCID"):
                n = assertion("MENTION", mid, "orcid", base + ".author.orcid", st)
                if n is None:
                    tallies.add("ORCID_NOT_NORMALIZED")
                else:
                    orcids.add(n)
            obs = author.get("observed_orcids")
            if obs is None:
                tallies.add("FIELD_MISSING_OBSERVED_ORCIDS" if "observed_orcids" not in author
                            else "FIELD_NULL_OBSERVED_ORCIDS")
                obs = []
            for m, value in enumerate(obs):
                if value is None:
                    tallies.add("NULL_MEMBER_OBSERVED_ORCIDS")
                elif is_blank(value):
                    tallies.add("FIELD_BLANK_OBSERVED_ORCID")
                else:
                    n = assertion("MENTION", mid, "orcid",
                                  base + ".author.observed_orcids[%d]" % m, value)
                    if n is None:
                        tallies.add("ORCID_NOT_NORMALIZED")
                    else:
                        orcids.add(n)
        st = id_state(a, "raw_orcid")
        if state_tally(st, "RAW_ORCID"):
            n = assertion("MENTION", mid, "orcid", base + ".raw_orcid", st)
            if n is None:
                tallies.add("ORCID_NOT_NORMALIZED")
            else:
                orcids.add(n)
        if len(orcids) > 1:
            tallies.add("MULTI_ORCID_CANDIDATE")
        affs = a.get("raw_affiliation_strings")
        if affs is None:
            tallies.add("FIELD_MISSING_RAW_AFFILIATION_STRINGS" if "raw_affiliation_strings" not in a
                        else "FIELD_NULL_RAW_AFFILIATION_STRINGS")
            affs = []
        kept = []
        for value in affs:
            if value is None:
                tallies.add("NULL_MEMBER_RAW_AFFILIATION_STRINGS")
            elif is_blank(value):
                tallies.add("BLANK_MEMBER_RAW_AFFILIATION_STRINGS")
            else:
                kept.append(value)
        mentions.append({"mentionId": mid, "workId": work_id, "position": i,
                         "rawName": raw_name, "affiliationsRaw": kept})
        insts = a.get("institutions")
        if insts is None:
            tallies.add("FIELD_MISSING_INSTITUTIONS" if "institutions" not in a
                        else "FIELD_NULL_INSTITUTIONS")
            insts = []
        for j, inst in enumerate(insts):
            if inst is None:
                tallies.add("NULL_MEMBER_INSTITUTIONS")
                continue
            for key in inst:
                if key not in SELECTED_INSTITUTION:
                    tallies.add("UNMAPPED_NESTED_FIELD")
            ipath = base + ".institutions[%d]" % j
            st = id_state(inst, "id")
            inst_id = None
            if state_tally(st, "INSTITUTION_ID"):
                n = normalize("openalex-institution", st)
                if n is None:
                    tallies.add("INSTITUTION_ID_NOT_NORMALIZED")
                    assertion("MENTION", mid, "openalex-institution", ipath + ".id", st)
                else:
                    inst_id = "openalex:" + n
                    assertion("INSTITUTION", inst_id, "openalex-institution", ipath + ".id", st)
                    association("MENTION_INSTITUTION", mid, inst_id, ipath, j, None)
            st = id_state(inst, "ror")
            if state_tally(st, "INSTITUTION_ROR"):
                if inst_id:
                    assertion("INSTITUTION", inst_id, "ror", ipath + ".ror", st)
                else:
                    assertion("MENTION", mid, "ror", ipath + ".ror", st)
            st = id_state(inst, "display_name")
            if state_tally(st, "INSTITUTION_DISPLAY_NAME") and inst_id:
                out["institutions"].setdefault(inst_id, set()).add(st)

    def topic(t, path, index, kind):
        for key in t:
            if key not in SELECTED_TOPIC:
                tallies.add("UNMAPPED_NESTED_FIELD")
        st = id_state(t, "id")
        topic_id = None
        if state_tally(st, "TOPIC_ID"):
            n = normalize("openalex-topic", st)
            if n is None:
                tallies.add("TOPIC_ID_NOT_NORMALIZED")
                assertion("WORK", work_id, "openalex-topic", path + ".id", st)
            else:
                topic_id = "openalex:" + n
                assertion("TOPIC", topic_id, "openalex-topic", path + ".id", st)
        dn = id_state(t, "display_name")
        if state_tally(dn, "TOPIC_DISPLAY_NAME") and topic_id:
            out["topics"].setdefault(topic_id, set()).add(dn)
        score = t.get("score")
        if score is None:
            tallies.add("FIELD_MISSING_TOPIC_SCORE" if "score" not in t else "FIELD_NULL_TOPIC_SCORE")
        else:
            assert isinstance(score, Num) and len(score) <= 64
        if topic_id:
            association(kind, work_id, topic_id, path, index, score)

    pt = rec.get("primary_topic")
    if pt is None:
        tallies.add("FIELD_MISSING_PRIMARY_TOPIC" if "primary_topic" not in rec
                    else "FIELD_NULL_PRIMARY_TOPIC")
    else:
        topic(pt, "primary_topic", None, "WORK_PRIMARY_TOPIC")
    topics = rec.get("topics")
    if topics is None:
        tallies.add("FIELD_MISSING_TOPICS" if "topics" not in rec else "FIELD_NULL_TOPICS")
        topics = []
    for k, t in enumerate(topics):
        if t is None:
            tallies.add("NULL_MEMBER_TOPICS")
        else:
            topic(t, "topics[%d]" % k, k, "WORK_TOPIC")
    if "abstract_inverted_index" in rec and rec["abstract_inverted_index"] is not None:
        tallies.add("ABSTRACT_NOT_PROCESSED")
    if "is_xpac" in rec:
        if rec["is_xpac"] is True:
            tallies.add("XPAC_WORK")
        elif rec["is_xpac"] is not False:
            tallies.add("XPAC_FLAG_UNREADABLE")
    # REPEATED_ASSOCIATION_TARGET: an association whose (kind, fromId, toId) an earlier
    # association of the same bundle already has, at another path. Revised reading (see the
    # interpretations): the primary topic repeating a topics[k] target is a different kind.
    seen = set()
    for s in associations:
        pair = (s["kind"], s["fromId"], s["toId"])
        if pair in seen:
            tallies.add("REPEATED_ASSOCIATION_TARGET")
        seen.add(pair)
    work = {"workId": work_id, "sourceRecordId": bare_w, "title": title, "year": year,
            "doi": doi_values[0] if len(doi_values) == 1 else None, "recordType": record_type,
            "authors": len(mentions)}
    return work, mentions, assertions, associations, len(doi_values)


def main(root):
    path = os.path.join(root, INPUT)
    with open(path, "rb") as fh:
        data = fh.read()
    assert data.endswith(b"\n")
    lines = data[:-1].split(b"\n")
    tallies = Tallies()
    out = {"institutions": {}, "topics": {}}
    works, mentions, assertions, associations = [], [], [], []
    doi_outcomes = {"DOI_POPULATED": 0, "MULTI_DOI_WORK": 0, "DOI_ABOVE_TOKEN_LIMIT": 0,
                    "DOI_CONTRACT_INVALID": 0, "DOI_NOT_SHAPED": 0}
    work_keys = {}
    for line in lines:
        text = line.decode("utf-8", errors="strict")
        assert not text.startswith("﻿") and text.strip() != ""
        rec = parse_line(text)
        w, m, a, s, ndoi = assemble(rec, SNAPSHOT, tallies, out)
        work_keys.setdefault(w["workId"], []).append(line)
        works.append(w)
        mentions += m
        assertions += a
        associations += s
        # The J01 R3 rule over the distinct shaped normalized DOI values: one is POPULATED, more
        # than one is MULTI_DOI_WORK, none is DOI_NOT_SHAPED (no value in this sample is above the
        # token limit or contract-invalid).
        doi_outcomes["DOI_POPULATED" if ndoi == 1 else "MULTI_DOI_WORK" if ndoi > 1
                     else "DOI_NOT_SHAPED"] += 1
    assert all(len(v) == 1 for v in work_keys.values())
    assert len({a["assertionId"] for a in assertions}) == len(assertions)
    assert len({s["associationId"] for s in associations}) == len(associations)

    namespaces = ["doi", "openalex-work", "mag", "pmid", "pmcid", "openalex-ids-other",
                  "openalex-author", "orcid", "openalex-institution", "ror", "openalex-topic"]
    kinds = ["MENTION_INSTITUTION", "WORK_TOPIC", "WORK_PRIMARY_TOPIC"]
    reasons = ["RECORD_TOO_LARGE", "BLANK_LINE", "INVALID_ENCODING", "JSON_TOO_DEEP",
               "MALFORMED_JSON", "NOT_A_JSON_OBJECT", "TOO_MANY_AUTHORS", "TOO_MANY_ARRAY_MEMBERS",
               "TOO_MANY_ASSERTIONS", "TOO_MANY_ASSOCIATIONS", "MALFORMED_FIELD", "INVALID_TEXT",
               "MISSING_ID", "INVALID_ANCHOR", "MISSING_TITLE", "INVALID_YEAR", "BLANK_AUTHOR",
               "SCHEMA_FAILURE", "BUNDLE_TOO_LARGE"]
    institution_variants = sum(1 for v in out["institutions"].values() if len(v) > 1)
    topic_variants = sum(1 for v in out["topics"].values() if len(v) > 1)
    institution_records = sum(len(v) for v in out["institutions"].values())
    topic_records = sum(len(v) for v in out["topics"].values())
    openalex = {}
    for r in reasons:
        openalex["REJECT_" + r] = 0
    openalex["NO_FINAL_NEWLINE"] = 0
    openalex["MENTIONS"] = len(mentions)
    for ns in namespaces:
        openalex[counter_ns(ns)] = sum(1 for a in assertions if a["namespace"] == ns)
    for k in kinds:
        openalex["ASSOCIATIONS_" + k] = sum(1 for s in associations if s["kind"] == k)
    openalex.update(doi_outcomes)
    openalex.update({
        "PUBLISHED_WORKS": len(works), "PUBLISHED_MENTIONS": len(mentions),
        "PUBLISHED_ASSERTIONS": len(assertions), "PUBLISHED_ASSOCIATIONS": len(associations),
        "PUBLISHED_INSTITUTIONS": institution_records, "PUBLISHED_TOPICS": topic_records,
        "CONFLICT_BUNDLES": 0, "INSTITUTION_VARIANT": institution_variants,
        "TOPIC_VARIANT": topic_variants})
    ingest = {"INPUT": len(lines), "ACCEPTED": len(works), "REJECTED": 0, "DUPLICATE": 0,
              "CONFLICT": 0, "MISSING_KEY": 0, "SCHEMA_FAILURE": 0}
    nonzero_tallies = {k: v for k, v in sorted(tallies.items()) if v > 0}
    line_counts = {
        "works": len(works), "mentions": len(mentions), "assertions": len(assertions),
        "associations": len(associations), "institutions": institution_records,
        "topics": topic_records, "conflicts": 0, "rejects": 0,
        "stats": len(works) + len(out["institutions"]) + len(out["topics"]),
        "field-tallies": len(nonzero_tallies)}
    doc = {
        "generator": "tests/adversarial/hadoop/tools/expected_openalex_demo.py",
        "command": "python3 -I -B tests/adversarial/hadoop/tools/expected_openalex_demo.py",
        "workOrder": "4C-TEST-ADVERSARIAL-1",
        "input": {"path": INPUT, "bytes": len(data), "sha256": "sha256:" + hashlib.sha256(data).hexdigest(),
                  "lines": len(lines), "evidenceClass": "REAL_API_SAMPLE"},
        "snapshot": SNAPSHOT,
        "snapshotNote": "IDs below depend on this snapshot label; every count does not",
        "interpretations": [
            "UNMAPPED_TOP_LEVEL_FIELD and UNMAPPED_NESTED_FIELD count each unselected key once per "
            "object that holds it (top level, authorship, author, institution, topic and "
            "primary_topic); keys inside an unselected value are not visited",
            "FIELD_MISSING_IDS_<K> is tallied for each named ids key (openalex, doi, mag, pmid, "
            "pmcid) absent from a present ids object",
            "REPEATED_ASSOCIATION_TARGET counts an association whose (kind, fromId, toId) an "
            "earlier association of the same bundle already has (04 section 4). Neither 08 nor 11 "
            "defines this tally. The first reading, (fromId, toId) across kinds, gave 5 here and "
            "disagreed with the job's 0; it was revised to this reading, under which the primary "
            "topic repeating topics[0] is not a repeat, as 03 section 9 keeps both",
            "MULTI_ORCID_CANDIDATE counts authorships with more than one distinct normalized iD "
            "across author.orcid, author.observed_orcids[*] and raw_orcid",
            "institution country_code is an unselected key; institution-v1 carries no country",
            "stats holds one line per W, I and T group"],
        "counters": {"ScholarChainIngest": ingest, "ScholarChainOpenAlex": openalex},
        "lineCounts": line_counts,
        "fieldTallies": nonzero_tallies,
        "institutions": sorted(out["institutions"]),
        "topics": sorted(out["topics"]),
        "works": sorted(works, key=lambda w: w["workId"]),
        "mentions": sorted(mentions, key=lambda m: m["mentionId"]),
        "assertions": sorted(assertions, key=lambda a: a["assertionId"]),
        "associations": sorted(associations, key=lambda s: s["associationId"]),
    }
    return json.dumps(doc, indent=1, ensure_ascii=True) + "\n"


if __name__ == "__main__":
    root = os.getcwd()
    text = main(root)
    target = os.path.join(root, OUT)
    if "--check" in sys.argv:
        try:
            with open(target, encoding="utf-8") as fh:
                same = fh.read() == text
        except FileNotFoundError:
            same = False
        if not same:
            sys.stderr.write("differs from regeneration: " + OUT + "\n")
            sys.exit(1)
        print("identical (1 file)")
    else:
        os.makedirs(os.path.dirname(target), exist_ok=True)
        with open(target, "w", encoding="utf-8", newline="\n") as fh:
            fh.write(text)
        print("wrote " + target)
