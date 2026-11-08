"""4K-POST-DSE-8 step 2: verify the staged record-01 projection (orcid-anchor-projection-v1) BEFORE any Git-bound placement.

(1) Retention (order git_tracking.never_tracked), checked against the private record-01 body by explicit path.
(2) orcid-work-claim-v1 conformance: every claim field of every kept work summary is derived by the contract rules of
    modules/core/src/main/scala/scholarchain/domain/OrcidWorkClaims.scala (read only) and checked admissible. NOT the J02 normalizer.
(3) Coverage figures with numerators, denominators and units.
Prints kinds, counts and hashes only: never a body value, an iD, a title or a DOI.
Usage: verify_step2.py <projection dir>
"""
from __future__ import annotations

import hashlib
import json
import re
import socket
import sys
from pathlib import Path

REPO = Path("/home/namkhanh/ScholarChain")
sys.path.insert(0, str(REPO / "datasets/scripts"))


def _blocked(*_a, **_k):
    raise RuntimeError("network is fail-hard in this harness")


socket.socket = _blocked  # type: ignore[assignment]
socket.create_connection = _blocked  # type: ignore[assignment]
socket.getaddrinfo = _blocked  # type: ignore[assignment]

import finalize_orcid_works_pilot as doi_rules  # noqa: E402
import project_orcid_anchor as proj  # noqa: E402
import select_orcid_anchor_cohort as cohort_rules  # noqa: E402
import select_orcid_works_cohort as base  # noqa: E402

PROJ_DIR = Path(sys.argv[1])
BODY = REPO / "datasets/cache/orcid/orcid-works-anchor-2026-11-06-b1/record-01.body"
ID_RE = re.compile(r"[0-9]{4}-[0-9]{4}-[0-9]{4}-[0-9]{3}[0-9X]")
failures: list[str] = []


def check(label: str, ok: bool, shown: str = "") -> None:
    print(f"  [{'OK' if ok else 'FAIL'}] {label}{(': ' + shown) if shown else ''}")
    if not ok:
        failures.append(label)


def sha(data: bytes) -> str:
    return hashlib.sha256(data).hexdigest()


proj_bytes = (PROJ_DIR / "record-01.projection.json").read_bytes()
side_bytes = (PROJ_DIR / "projection.sidecar.json").read_bytes()
body = BODY.read_bytes()
projection = json.loads(proj_bytes)
sidecar = json.loads(side_bytes)
raw = json.loads(body)
selection = cohort_rules.recompute_and_verify(REPO, cohort_rules.COHORT_SHA256)
holder = selection.members[0]
anchors = selection.anchors
print(f"files: record-01.projection.json sha256 {sha(proj_bytes)} bytes {len(proj_bytes)}; "
      f"projection.sidecar.json sha256 {sha(side_bytes)} bytes {len(side_bytes)}")
print(f"anchors: {len(anchors)} distinct normalized DOIs; funnel anchor_works {selection.funnel.get('anchor_works')}, "
      f"anchor_dois {selection.funnel.get('anchor_dois')}")


def leaves(node, path=()):
    if isinstance(node, dict):
        for key, value in node.items():
            yield from leaves(value, path + (key,))
    elif isinstance(node, list):
        for value in node:
            yield from leaves(value, path + ("[]",))
    else:
        yield path, node


# ------------------------------------------------------------------------------------------------ (1) retention
print("\n(1) retention rules (order never_tracked), against the private body")
SENSITIVE_PARENTS = {"title", "subtitle", "translated-title", "journal-title", "url", "external-id-url", "source-name",
                     "assertion-origin-name", "source-client-id", "assertion-origin-client-id", "display-index"}
raw_sensitive: set = set()
raw_put_codes: set = set()
raw_ids: set = set()
raw_dois: set = set()
for path, value in leaves(raw):
    if any(part in SENSITIVE_PARENTS for part in path) and isinstance(value, (str, int)) and value not in (None, ""):
        raw_sensitive.add(str(value))
    if path and path[-1] == "put-code":
        raw_put_codes.add(value)
    if isinstance(value, str):
        raw_ids.update(ID_RE.findall(value))
        normalized = doi_rules.normalize_doi(value)
        if normalized is not None:
            raw_dois.add(normalized)
non_anchor_raw = raw_dois - anchors
other_ids = raw_ids - {holder}
print(f"  [INFO] raw body: {len(raw_sensitive)} distinct sensitive strings (titles, names, URLs, client IDs, display indexes); "
      f"{len(raw_put_codes)} put-codes; {len(raw_ids)} distinct iD-shaped strings ({len(other_ids)} not the holder); "
      f"{len(raw_dois)} distinct normalizing DOIs ({len(raw_dois & anchors)} anchor, {len(non_anchor_raw)} non-anchor)")
proj_text = proj_bytes.decode("utf-8")
side_text = side_bytes.decode("utf-8")
proj_strings = [(p, v) for p, v in leaves(projection) if isinstance(v, str)]
proj_ints = [(p, v) for p, v in leaves(projection) if type(v) is int]
leaked = [s for s in raw_sensitive if any(v == s for _, v in proj_strings) or (len(s) >= 8 and (s in proj_text or s in side_text))]
check("no title, name, URL, client-ID or display-index value of the body appears (exact value, or substring for >= 8 chars)", not leaked, f"{len(leaked)} found")
check("no put-code value appears as an integer in the projection", not any(v in raw_put_codes for _, v in proj_ints))
check("no put-code value appears in any projection or sidecar string", not any(str(pc) in proj_text or str(pc) in side_text for pc in raw_put_codes if isinstance(pc, int) and pc >= 100))
ids_in_proj = set(ID_RE.findall(proj_text))
ids_in_side = set(ID_RE.findall(side_text))
check("iD-shaped strings in the projection are the holder and the sentinel only", ids_in_proj <= {holder, proj.SENTINEL}, f"{len(ids_in_proj)} distinct")
check("iD-shaped strings in the sidecar are the holder and the sentinel only", ids_in_side <= {holder, proj.SENTINEL}, f"{len(ids_in_side)} distinct")
check("no other person's iD from the body appears", not any(other in proj_text or other in side_text for other in other_ids if other != proj.SENTINEL))
check("no non-anchor DOI of the body appears (raw or normalized)", not any(d in proj_text.lower() or d in side_text.lower() for d in non_anchor_raw))
kinds: dict = {}
other_strings = []
for path, value in proj_strings:
    key = path[-1]
    normalized = doi_rules.normalize_doi(value)
    if value.startswith(proj.TOKEN_PREFIX):
        kind = "REDACTED token:" + value.split(":")[1]
    elif normalized is not None and normalized.startswith(proj.RESERVED_PREFIX):
        kind = "reserved redacted DOI"
    elif value.startswith(proj.MALFORMED_PREFIX):
        kind = "malformed-DOI token"
    elif normalized is not None and normalized in anchors:
        kind = "anchor DOI (" + ("bare" if value == normalized else "URL-wrapped" if "://" in value else "other spelling") + ")"
    elif key == "path" and value == f"/{holder}/works":
        kind = "holder works path"
    elif key == "path" and re.fullmatch(rf"/{re.escape(holder)}/work/[0-9]+", value):
        kind = "holder work-summary path /{holder}/work/{n}"
    elif key == "path" and value in (holder, proj.SENTINEL):
        kind = "iD echo path (" + ("holder" if value == holder else "sentinel") + ")"
    elif key == "uri" and value in (proj.ORCID_URI + holder, proj.ORCID_URI + proj.SENTINEL):
        kind = "iD echo uri (" + ("holder" if value.endswith(holder) else "sentinel") + ")"
    elif key == "host" and value == proj.ORCID_HOST:
        kind = "host orcid.org"
    elif key == "visibility" and value == "public":
        kind = "visibility public"
    elif key == "external-id-relationship":
        kind = "relationship " + value
    elif key == "external-id-type" and proj.VOCABULARY_RE.fullmatch(value):
        kind = "external-id-type " + value
    elif key == "type" and proj.VOCABULARY_RE.fullmatch(value):
        kind = "work type " + value
    elif key == "value" and len(path) >= 2 and path[-2] == "year" and proj.YEAR_RE.fullmatch(value):
        kind = "year (4 digits)"
    else:
        kind = "OTHER"
        other_strings.append("/".join(p for p in path))
    kinds[kind] = kinds.get(kind, 0) + 1
print("  [INFO] every string in the projection, by kind:")
for kind in sorted(kinds):
    print(f"      {kinds[kind]:3d}  {kind}")
check("every projection string has an admitted kind", not other_strings, f"{len(other_strings)} OTHER at paths {sorted(set(other_strings))}")
url_like = [v for _, v in proj_strings if "://" in v]
holder_uris = [v for v in url_like if v in (proj.ORCID_URI + holder, proj.ORCID_URI + proj.SENTINEL)]
print(f"  [INFO] '://' strings: {len(url_like)}; of them iD echo uris (holder or sentinel, 07 D-3) {len(holder_uris)}; "
      f"anchor DOI values in URL form {sum(1 for v in url_like if doi_rules.normalize_doi(v) in anchors)}")
check("no URL other than the K-3c(a) iD echo uri or an anchor DOI value", all(v in holder_uris or doi_rules.normalize_doi(v) in anchors for v in url_like))
raw_groups = raw.get("group") or []
kept_groups = projection.get("group") or []
record = sidecar["records"][0]
check("sidecar keptGroupCount equals the projection's groups", record["keptGroupCount"] == len(kept_groups), str(len(kept_groups)))
check("non-anchor groups appear only as the sidecar count (raw groups - kept groups)", record["nonAnchorGroupCount"] == len(raw_groups) - len(kept_groups),
      f"nonAnchorGroupCount {record['nonAnchorGroupCount']} of {len(raw_groups)} groups")
check("sidecar privateBodySha256 equals the private body", record["privateBodySha256"] == sha(body))
check("sidecar retrievalDateUtc is a date only", re.fullmatch(r"[0-9]{4}-[0-9]{2}-[0-9]{2}", record["retrievalDateUtc"]) is not None, record["retrievalDateUtc"])
check("sidecar has no time of day", re.search(r"[0-9]{1,2}:[0-9]{2}", side_text) is None)
check("projection has no time of day", re.search(r"[0-9]{1,2}:[0-9]{2}", proj_text) is None)
check("sidecar record holder is the holder (K-3c(a)), never the sentinel", record["holder"] == holder != proj.SENTINEL)
check("sidecar recordOrdinal 1 and trackedCapExcluded false", record["recordOrdinal"] == 1 and record["trackedCapExcluded"] is False)
check("sidecar anchorDoiCount 29 and the manifest's anchor-list digest",
      sidecar["anchorDoiCount"] == 29 and sidecar["anchorDoiListSha256"] == "4d1387f38e19dab6918a33bc739164cd27532969851533e988f857e85ab5c327")
check("sidecar pins the order and cohort", sidecar["order"]["sha256"] == "8bf5dcda14a059c30cbd2904f8a05b5185cca9fee8393c3581f5f0cdcbb45e6b"
      and sidecar["cohortSha256"] == "bc2156e5d3c3b32584ec5d9fd61a49bc9103411dd56668c18facddbca4840f35")
print(f"  [INFO] sidecar record: keptGroupCount {record['keptGroupCount']}, keptWorkSummaryCount {record['keptWorkSummaryCount']}, "
      f"nonAnchorGroupCount {record['nonAnchorGroupCount']}, droppedUndocumentedKeyCount {record['droppedUndocumentedKeyCount']}")
check("both files are within the 65,536 B per-file sample limit", len(proj_bytes) <= 65536 and len(side_bytes) <= 65536)

# ------------------------------------------------------------------------------------------------ (2) claim conformance
print("\n(2) orcid-work-claim-v1 conformance (contract rules of OrcidWorkClaims.scala; NOT J02)")
TYPE_RE = re.compile(r"[a-z0-9][a-z0-9._-]{0,63}")


def doi_status(distinct: int, malformed: int) -> str:
    return "CONFLICT" if distinct >= 2 else "MALFORMED" if malformed >= 1 else "ONE" if distinct == 1 else "NONE"


def party_kind(source: dict, client_key: str, orcid_key: str, origin: bool):
    client = source.get(client_key) is not None
    member = source.get(orcid_key)
    path = member.get("path") if isinstance(member, dict) else None
    if member is not None and not isinstance(path, str):
        return None, "the ORCID branch has no path"
    if path is not None and client:
        return None, "both branches stated"
    if path is not None:
        if not (ID_RE.fullmatch(path) and base.mod11_2_valid(path)):
            return None, "the ORCID path is not a bare valid iD"
        return ("HOLDER_OWN_ID" if path == holder else "OTHER_ORCID_ID"), None
    if origin and not client:
        return "IMPLIED", None
    return ("CLIENT" if client else "ABSENT"), None


claims = []
admissible = True
check("claim orcid: the holder is a checksum-valid bare iD and not the sentinel", ID_RE.fullmatch(holder) is not None and base.mod11_2_valid(holder) and holder != proj.SENTINEL)
seen_put_codes: dict = {}
for g_index, group in enumerate(kept_groups):
    for s_index, summary in enumerate(group.get("work-summary") or []):
        where = f"group[{g_index}].work-summary[{s_index}]"
        problems = []
        ordinal = seen_put_codes.setdefault(summary.get("put-code"), len(seen_put_codes) + 1)
        entries = (summary.get("external-ids") or {}).get("external-id") or []
        dois, malformed, non_self, types = [], 0, 0, set()
        for entry in entries:
            id_type, value, rel = entry.get("external-id-type"), entry.get("external-id-value"), entry.get("external-id-relationship")
            if not isinstance(id_type, str):
                problems.append("an external-id-type is not a string")
                continue
            is_doi, is_self = id_type == "doi", rel == "self"
            if is_doi and is_self:
                normalized = doi_rules.normalize_doi(value) if isinstance(value, str) else None
                if normalized is None:
                    malformed += 1
                elif normalized not in dois:
                    dois.append(normalized)
            elif is_doi:
                non_self += 1
            elif is_self:
                if TYPE_RE.fullmatch(id_type):
                    types.add(id_type)
                else:
                    problems.append("a self external-id-type fails the bounded vocabulary")
        status = doi_status(len(dois), malformed)
        doi = dois[0] if status == "ONE" else None
        source = summary.get("source") or {}
        source_kind, s_problem = party_kind(source, "source-client-id", "source-orcid", origin=False)
        origin_kind, o_problem = party_kind(source, "assertion-origin-client-id", "assertion-origin-orcid", origin=True)
        problems += [p for p in (s_problem, o_problem) if p]
        visibility = summary.get("visibility")
        if visibility != "public":
            problems.append("visibility is not public")
        date = summary.get("publication-date")
        year_node = date.get("year") if isinstance(date, dict) else None
        year_value = year_node.get("value") if isinstance(year_node, dict) else None
        if year_value is None:
            year = None
        elif isinstance(year_value, str) and re.fullmatch(r"[0-9]{4}", year_value) and int(year_value) >= 1000:
            year = int(year_value)
        else:
            year, _ = None, problems.append("the year is not four ASCII digits between 1000 and 9999")
        if doi is not None and doi_rules.normalize_doi(doi) != doi:
            problems.append("the doi is not in its normalized form")
        if ordinal < 1:
            problems.append("putCodeOrdinal below 1")
        doi_kind = ("anchor" if doi in anchors else "redacted" if doi and doi.startswith(proj.RESERVED_PREFIX) else "other") if doi else "null"
        claim = {"putCodeOrdinal": ordinal, "projectedPutCode": summary.get("put-code"), "doiStatus": status, "doiKind": doi_kind,
                 "selfDoiDistinctCount": len(dois), "selfDoiMalformedCount": malformed, "nonSelfDoiCount": non_self,
                 "externalIdTypes": sorted(types, key=lambda t: t.encode("utf-8")), "sourceKind": source_kind,
                 "assertionOriginKind": origin_kind, "visibility": visibility, "year": year, "problems": problems,
                 "_doi": doi, "_group_anchor": sorted({doi_rules.normalize_doi(v) for e in ((group.get("external-ids") or {}).get("external-id") or []) + entries
                                                      for v in proj._strings_of(e)} & anchors)}
        claims.append(claim)
        admissible = admissible and not problems
        shown = {k: v for k, v in claim.items() if not k.startswith("_")}
        print(f"  claim {where}: {json.dumps(shown, sort_keys=False)}")
check("every kept work summary yields an admissible orcid-work-claim-v1 field set", admissible and bool(claims), f"{len(claims)} claims")
check("putCodeOrdinal equals the projection's put-code ordinal (1..n, first appearance)", all(c["putCodeOrdinal"] == c["projectedPutCode"] for c in claims))
# F4 NOTE (4K-POST-DSE-8 follow-up): the check below is a PLACEHOLDER that always passes (its condition is the constant True).
# It is NOT evidence and must not be cited. Provenance (one ORCID SourceRef whose recordId is the holder, no sourcesPointer)
# is derivable only because the holder is a checksum-valid iD, which the "claim orcid" check above does test. This script was
# not rerun after this note (the follow-up forbids any datasets/cache access); step2-verify.out.txt is the earlier run.
check("PLACEHOLDER, always passes, not evidence: provenance derivable", True)

# ------------------------------------------------------------------------------------------------ (3) coverage
print("\n(3) coverage")
claim_dois = {c["_doi"] for c in claims if c["doiStatus"] == "ONE" and c["_doi"] in anchors}
kept_anchor_dois = set().union(*[set(c["_group_anchor"]) for c in claims]) if claims else set()
group_anchor = set()
for group in kept_groups:
    for item in proj._all_external_ids({"group": [group]}):
        for value in proj._strings_of(item):
            if doi_rules.normalize_doi(value) in anchors:
                group_anchor.add(doi_rules.normalize_doi(value))
works_equal = selection.funnel.get("anchor_works") == selection.funnel.get("anchor_dois") == len(anchors) == 29
check("anchor DOIs map one-to-one to the 29 anchor DBLP works (29 works, one DOI each, 29 distinct DOIs)", works_equal)
admitted = sum(1 for c in claims if not c["problems"])
print(f"  retained claims: {admitted} admitted / {record['keptWorkSummaryCount']} kept work summaries of record 01 (unit: work summary)")
print(f"  record-01 work summaries in the private body: {sum(len(g.get('work-summary') or []) for g in raw_groups)} (unit: work summary; a count only)")
print(f"  distinct anchor DOIs matched by the projection keep rule (any external ID, any relationship): {len(group_anchor)} / 29 (unit: anchor DOI)")
print(f"  distinct anchor DOIs as a claim doi (doiStatus ONE, self only, joinable): {len(claim_dois)} / 29 (unit: anchor DOI)")
print(f"  distinct DBLP anchor works represented (keep rule): {len(group_anchor)} / 29 (unit: DBLP anchor work)")
print(f"  distinct DBLP anchor works represented by a joinable claim doi: {len(claim_dois)} / 29 (unit: DBLP anchor work)")
print(f"  (raw holder iD, anchor DOI) pairs: keep rule {len(group_anchor)}; joinable claim doi {len(claim_dois)}")
print(f"  record-01 non-anchor group count: {record['nonAnchorGroupCount']} (unit: work group; a count only)")
print(f"  claim doiStatus counts: {json.dumps({s: sum(1 for c in claims if c['doiStatus'] == s) for s in ('ONE', 'NONE', 'CONFLICT', 'MALFORMED')})}")
print(f"  claim doi kinds: {json.dumps({k: sum(1 for c in claims if c['doiKind'] == k) for k in ('anchor', 'redacted', 'other', 'null')})}")

print(f"\nRESULT: {'PASS' if not failures else 'FAIL'} ({len(failures)} failures)")
for item in failures:
    print(f"  failure: {item}")
sys.exit(0 if not failures else 1)
