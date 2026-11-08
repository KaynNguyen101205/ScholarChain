#!/usr/bin/env python3
"""Phase 4K work order 4K-C-DSE-1 item 2: recompute the ORCID anchor-works cohort (N = 12) OFFLINE from the pinned tracked inputs.

Authority: the human orders docs/agent-runs/phase-04/phase-4k/00-order.txt (DEC-3: K-3a to K-3f, K-3c (a), K-3e (i)) and
03-order-4k-0-acceptance-and-orcid-package.txt (items 3 and 4); the decisions as recorded in phase-4k/01-decisions-and-preconditions.md.
Governing design (later records supersede earlier ones): docs/agent-runs/phase-04/next-slice-4k/01 section 3.1, 04 A-1, A-8, A-9,
05 B-3 (the exclusion rule) and 06 (the consolidated DEC-3 text). The selection and deduplication rules are the accepted 4I rules
(docs/agent-runs/phase-04/next-slice-4i/03-plan.md section 3), reused unchanged.

The pinned 4I selector (select_orcid_works_cohort.py) is imported READ-ONLY and is not modified, so its 4I pins stay valid. Its
input loader, assertion extraction and normalization are reused as they are. The exclusion and tier loop of its select() is
repeated here because select() returns only the two 4I slots; the repetition is cross-checked against select() itself on every
run (the funnel must be equal, and the derived pilot pair must be the pair select() returns), so the two cannot drift silently.

What it does, offline only (no socket, no name resolution, nothing under datasets/cache/ is read or written):
  1. Re-hashes each of the five pinned inputs against its manifest pin and the pin fixed in the 4I selector, and refuses on any
     difference: S1, S2, the 4G Crossref cohort part and its provenance file, and the OpenAlex pilot sample.
  2. Derives the anchor DOIs: the DOIs of the DOI-bearing accepted DBLP works of S1 and S2 (phase-4g/38 D10: 29 works, at least
     one valid DOI each), normalized with source-identifier-normalization-v1 (the reviewed Python reimplementation in
     finalize_orcid_works_pilot.normalize_doi). Refuses unless there are exactly 29 works with exactly one DOI each, and unless
     the anchors equal the 28 RECORD_KEPT Crossref cohort DOIs plus the one DOI the 4G cohort excluded (phase-4g/38 D14, C4).
  3. Recomputes the 57 distinct iDs, the exclusions by reason and the 14 eligible iDs in tiers T1, T2, T3-B and T3-B2.
  4. The pilot-pair check (05 B-3): slot A is the lowest full SHA-256 in T1, slot B the lowest full SHA-256 in T3-B. The ordered
     pair is serialized EXACTLY as the 4I tooling does (select_orcid_works_cohort.cohort_text: each normalized iD, upper case with
     hyphens, followed by LF) and must hash to the ratified 4I digest bf0020a7...0ddfe. ANY mismatch refuses before the selection is
     used.
  5. Excludes the two pilot slots (K-3e (i)). The remaining 12, ordered by the full SHA-256 of the normalized iD, are the cohort.
     Its digest uses the same serialization. Only that digest is frozen in the order; the list is never written.

Every count is reconciled against the figures fixed below; any difference refuses.

Output. By default: the funnel counts, the pilot-pair check and the cohort digest, with no iD, iD hash, work key or DOI. --json: the
same as JSON. A raw iD is never printed in any mode.

Exit codes: 0 every reconciliation holds and the pilot pair matches; 2 usage; 4 refused (nothing is ever written by this script).

Run:  python3 -B datasets/scripts/select_orcid_anchor_cohort.py
"""
from __future__ import annotations

import argparse
import json
import sys
from dataclasses import dataclass, field
from pathlib import Path
from typing import Optional

_SCRIPTS = str(Path(__file__).resolve().parent)
if _SCRIPTS not in sys.path:  # python3 -I does not put the script directory on sys.path
    sys.path.insert(0, _SCRIPTS)

import finalize_orcid_works_pilot as doi_rules
import select_orcid_works_cohort as base

REPO_ROOT = base.REPO_ROOT
EXIT_OK = 0
EXIT_USAGE = 2
EXIT_REFUSED = 4

RULE_VERSION = "orcid-anchor-cohort-v1"
PILOT_PAIR_SHA256 = base.RATIFIED_COHORT_SHA256  # the ratified 4I cohort digest (phase-4i/11 D-10)
# The frozen 4K cohort: the 12 eligible iDs left after excluding both 4I slots, ordered by full SHA-256 of the normalized iD,
# serialized as base.cohort_text. Recorded in datasets/acquisition-orders/orcid-works-anchor-2026-11-06.yaml.
COHORT_SHA256 = "bc2156e5d3c3b32584ec5d9fd61a49bc9103411dd56668c18facddbca4840f35"
COHORT_SIZE = 12

# The reconciliation targets, with their units and sources. Any difference refuses.
EXPECTED = {
    "anchor_works": 29,  # DOI-bearing accepted DBLP works, S1 union S2, at least one valid DOI (phase-4g/38 D10)
    "accepted_works": 42,  # accepted DBLP works, S1 union S2 (phase-4g/38 D9)
    "distinct_ids": 57,  # distinct normalized iDs across the sources (next-slice-4i/03 section 7)
    "eligible": 14,
    "tiers": {"T1": 2, "T2": 1, "T3-B": 6, "T3-B2": 5},
    "excluded_by_reason": {
        "NON_COHORT_VALUE": 0, "CHECKSUM_INVALID": 0, "NOT_NORMALIZABLE": 0, "EDITOR_ONLY": 7, "NON_ACCEPTED_RECORD_TYPE": 18,
        "NOT_EXACTLY_ONE_DOI": 0, "POSITION_CONFLICT": 0, "MULTI_CANDIDATE_AUTHOR": 10, "NO_DBLP_ASSERTION": 8, "NO_TIER": 0,
        "TWO_TIERS": 0,
    },
    "excluded_pilot_slots": 2,
    "cohort": 12,
    "cohort_tiers": {"T1": 1, "T2": 1, "T3-B": 5, "T3-B2": 5},
}
# The one DOI the 4G Crossref cohort excluded because the Phase 3H API pilot had already queried it (phase-4g/38 D14).
CROSSREF_EXCLUDED_DOI = "10.1145/3489517.3530546"


class Refusal(Exception):
    def __init__(self, reasons: list[str]):
        super().__init__("; ".join(reasons))
        self.reasons = reasons


@dataclass
class AnchorSelection:
    members: list[str] = field(default_factory=list)  # the 12 normalized iDs in frozen order; in memory only, never printed
    tiers: list[str] = field(default_factory=list)  # the tier of each member, in the same order
    anchors: frozenset = frozenset()  # the 29 anchor DOIs (already in HEAD through S1 and S2)
    tracked_sample_ids: frozenset = frozenset()  # every distinct normalized iD asserted in the five pinned inputs
    funnel: dict = field(default_factory=dict)
    pilot_pair_sha256: str = ""
    cohort_sha256: str = ""
    input_hashes: dict = field(default_factory=dict)


def anchor_dois(texts: dict) -> tuple[frozenset, dict]:
    """The anchor DOIs of the DOI-bearing accepted works of S1 and S2, and the work counts behind them."""
    works: dict[str, tuple[str, list]] = {}
    for role in ("S1", "S2"):
        lines = texts[role].split("\n")
        index = 0
        while index < len(lines):
            start = base.RECORD_START_RE.match(lines[index])
            if not start:
                index += 1
                continue
            record_type = start.group(1)
            key_match = base.KEY_ATTR_RE.search(lines[index])
            key = key_match.group(1) if key_match else f"{role}:<line {index + 1}>"
            end_tag = f"</{record_type}>"
            cursor = index
            dois: list = []
            while cursor < len(lines):
                for value in base.EE_RE.findall(lines[cursor]):
                    value = value.strip()
                    if value.startswith(base.DOI_URL_PREFIX):
                        dois.append(doi_rules.normalize_doi(value))
                if end_tag in lines[cursor]:
                    break
                cursor += 1
            if key in works:
                raise Refusal([f"the DBLP key of {role} line {index + 1} occurs twice across S1 and S2"])
            works[key] = (record_type, dois)
            index = cursor + 1
    accepted = {key: dois for key, (kind, dois) in works.items() if kind not in base.NON_ACCEPTED_TYPES}
    bearing = {key: dois for key, dois in accepted.items() if dois}
    problems = []
    if any(doi is None for dois in bearing.values() for doi in dois):
        problems.append("a doi.org link of an accepted work does not normalize under source-identifier-normalization-v1")
    if any(len(set(dois)) != 1 for dois in bearing.values()):
        problems.append("an accepted work carries two or more distinct DOIs")
    if problems:
        raise Refusal(problems)
    anchors = frozenset(dois[0] for dois in bearing.values())
    return anchors, {"accepted_works": len(accepted), "anchor_works": len(bearing), "anchor_dois": len(anchors)}


def classify(texts: dict) -> tuple[dict, dict, dict, set]:
    """The 4I exclusion and tier rules (next-slice-4i/03 section 3 rules 2 to 4), repeated from base.select() unchanged.

    Returns (tiers by eligible iD, exclusion reason by iD, funnel counts, every distinct iD)."""
    dblp: list = []
    unnormalizable = 0
    for role in ("S1", "S2"):
        found, bad = base.dblp_assertions(texts[role], role)
        dblp += found
        unnormalizable += len(bad)
    crossref, bad_crossref, crossref_records = base.crossref_assertions(texts["CROSSREF_PART"], texts["CROSSREF_PROVENANCE"])
    openalex, bad_openalex = base.openalex_assertions(texts["OPENALEX"])
    unnormalizable += len(bad_crossref) + len(bad_openalex)
    assertions = dblp + crossref + openalex
    by_id: dict = {}
    for item in assertions:
        by_id.setdefault(item.orcid_id, []).append(item)
    distinct = sorted(by_id)
    if len({base.id_hash(orcid_id) for orcid_id in distinct}) != len(distinct):
        raise Refusal(["a SHA-256 collision between two distinct iDs"])
    at_position: dict = {}
    for item in assertions:
        if item.role == "author" and item.doi is not None and item.position is not None:
            at_position.setdefault((item.doi, item.position), set()).add(item.orcid_id)
    conflicted = {orcid_id for ids in at_position.values() if len(ids) >= 2 for orcid_id in ids}
    per_author: dict = {}
    for item in assertions:
        if item.author_key is not None:
            per_author.setdefault((item.source, item.author_key), set()).add(item.orcid_id)
    multi = {orcid_id for ids in per_author.values() if len(ids) >= 2 for orcid_id in ids}

    excluded: dict = {}
    tiers_of: dict = {}
    anchor_doi_of: dict = {}
    for orcid_id in distinct:
        items = by_id[orcid_id]
        if base.is_non_cohort_value(orcid_id):
            excluded[orcid_id] = "NON_COHORT_VALUE"
            continue
        if not base.mod11_2_valid(orcid_id):
            excluded[orcid_id] = "CHECKSUM_INVALID"
            continue
        if orcid_id in multi:
            excluded[orcid_id] = "MULTI_CANDIDATE_AUTHOR"
            continue
        if orcid_id in conflicted:
            excluded[orcid_id] = "POSITION_CONFLICT"
            continue
        dblp_items = [item for item in items if item.source == "dblp"]
        if not dblp_items:
            excluded[orcid_id] = "NO_DBLP_ASSERTION"
            continue
        authors = [item for item in dblp_items if item.role == "author"]
        if not authors:
            excluded[orcid_id] = "EDITOR_ONLY"
            continue
        accepted = [item for item in authors if item.record_type not in base.NON_ACCEPTED_TYPES]
        if not accepted:
            excluded[orcid_id] = "NON_ACCEPTED_RECORD_TYPE"
            continue
        usable = [item for item in accepted if item.doi is not None]
        if not usable:
            excluded[orcid_id] = "NOT_EXACTLY_ONE_DOI"
            continue
        others = [item for item in items if item.source != "dblp"]
        tiers: set = set()
        for anchor in usable:
            same_place = [item for item in others if item.doi == anchor.doi and item.position == anchor.position]
            sources = {item.source for item in same_place}
            if "crossref" in sources:
                tiers.add("T1")
            elif "openalex" in sources:
                tiers.add("T2")
            elif not others and anchor.doi in crossref_records:
                tiers.add("T3-B2" if crossref_records[anchor.doi]["carries_orcid"] else "T3-B")
            anchor_doi_of.setdefault(orcid_id, set()).add(anchor.doi)
        if not tiers:
            excluded[orcid_id] = "NO_TIER"
        elif len(tiers) >= 2:
            excluded[orcid_id] = "TWO_TIERS"
        else:
            tiers_of[orcid_id] = next(iter(tiers))
    funnel = {
        "assertions": len(assertions),
        "unnormalizable_strings": unnormalizable,
        "distinct_ids": len(distinct),
        "distinct_by_source": {
            source: len({item.orcid_id for item in assertions if item.source == source}) for source in ("dblp", "crossref", "openalex")
        },
        "excluded_by_reason": {reason: sum(1 for value in excluded.values() if value == reason) for reason in base.REASONS},
        "eligible": len(tiers_of),
        "tiers": {tier: sum(1 for value in tiers_of.values() if value == tier) for tier in base.TIERS},
    }
    eligible_dois = {orcid_id: anchor_doi_of.get(orcid_id, set()) for orcid_id in tiers_of}
    return tiers_of, eligible_dois, funnel, set(distinct)


def _crossref_kept_dois(texts: dict) -> set:
    kept = set()
    for _number, _line, entry in base._json_lines(texts["CROSSREF_PROVENANCE"], "CROSSREF_PROVENANCE"):
        if isinstance(entry, dict) and entry.get("outcome") == "RECORD_KEPT":
            kept.add(doi_rules.normalize_doi(entry.get("doi")))
    return kept


def select(repo_root: Path = REPO_ROOT) -> AnchorSelection:
    """Recompute everything and reconcile it. Raises Refusal on any difference, before the selection can be used."""
    texts, hashes = base.load_inputs(repo_root)
    anchors, work_counts = anchor_dois(texts)
    problems: list[str] = []
    for key in ("accepted_works", "anchor_works"):
        if work_counts[key] != EXPECTED[key]:
            problems.append(f"{key}: recomputed {work_counts[key]}, expected {EXPECTED[key]} (phase-4g/38 D9, D10)")
    if work_counts["anchor_dois"] != EXPECTED["anchor_works"]:
        problems.append(f"anchor DOIs: recomputed {work_counts['anchor_dois']} distinct, expected one per DOI-bearing work")
    kept = _crossref_kept_dois(texts)
    if set(anchors) != kept | {CROSSREF_EXCLUDED_DOI}:
        problems.append("the anchor DOIs are not the 28 RECORD_KEPT Crossref cohort DOIs plus the excluded 4G pilot DOI (phase-4g/38 C4, D14)")
    tiers_of, eligible_dois, funnel, distinct = classify(texts)
    funnel = dict(funnel, **work_counts)
    for key in ("distinct_ids", "eligible", "tiers", "excluded_by_reason"):
        if funnel[key] != EXPECTED[key]:
            problems.append(f"{key}: recomputed {funnel[key]}, expected {EXPECTED[key]}")
    if any(not dois or not dois <= anchors for dois in eligible_dois.values()):
        problems.append("an eligible iD's DBLP work DOI is not one of the anchor DOIs")
    if problems:
        raise Refusal(problems)

    # Cross-check against the pinned 4I selector itself: the same funnel, and the same pilot pair.
    original = base.select(repo_root)
    for key in ("assertions", "unnormalizable_strings", "distinct_ids", "distinct_by_source", "excluded_by_reason", "eligible", "tiers"):
        if original.funnel.get(key) != funnel.get(key):
            problems.append(f"the funnel value {key} differs from the pinned 4I selector's")

    # 05 B-3: the pilot pair, from the RECOMPUTED eligible set, hashed with the original 4I serialization.
    by_tier = {tier: sorted((i for i, t in tiers_of.items() if t == tier), key=base.id_hash) for tier in base.TIERS}
    if not by_tier["T1"] or not by_tier["T3-B"]:
        raise Refusal(problems + ["the pilot pair cannot be derived: T1 or T3-B is empty"])
    pair = [by_tier["T1"][0], by_tier["T3-B"][0]]
    pair_sha256 = base.sha256_hex(base.cohort_text(pair))
    if pair_sha256 != PILOT_PAIR_SHA256:
        problems.append(f"PILOT-PAIR MISMATCH: the derived pair hashes to {pair_sha256}, not the ratified 4I digest {PILOT_PAIR_SHA256}")
    if pair != original.members:
        problems.append("the derived pilot pair is not the pair the pinned 4I selector returns")
    if problems:
        raise Refusal(problems)

    remaining = sorted((i for i in tiers_of if i not in pair), key=base.id_hash)
    tiers = [tiers_of[i] for i in remaining]
    cohort_tiers = {tier: tiers.count(tier) for tier in base.TIERS}
    if len(remaining) != EXPECTED["cohort"] or cohort_tiers != EXPECTED["cohort_tiers"]:
        raise Refusal([f"the cohort after the exclusion has {len(remaining)} iDs in tiers {cohort_tiers}, expected {EXPECTED['cohort']} in {EXPECTED['cohort_tiers']}"])
    funnel.update({
        "t3": funnel["tiers"]["T3-B"] + funnel["tiers"]["T3-B2"],
        "excluded_total": sum(funnel["excluded_by_reason"].values()),
        "excluded_pilot_slots": len(pair),
        "cohort": len(remaining),
        "cohort_tiers": cohort_tiers,
        "cohort_t3": cohort_tiers["T3-B"] + cohort_tiers["T3-B2"],
    })
    return AnchorSelection(remaining, tiers, anchors, frozenset(distinct), funnel, pair_sha256,
                           base.sha256_hex(base.cohort_text(remaining)), hashes)


def verify(selection: AnchorSelection, frozen: str = None) -> None:
    """The recomputed cohort must have N = 12 members and hash to the frozen digest."""
    frozen = COHORT_SHA256 if frozen is None else frozen
    problems = []
    if len(selection.members) != COHORT_SIZE:
        problems.append(f"the recomputed cohort has {len(selection.members)} iDs, not N = {COHORT_SIZE}")
    recomputed = base.sha256_hex(base.cohort_text(selection.members))
    if recomputed != selection.cohort_sha256 or recomputed != frozen:
        problems.append(f"the recomputed cohort SHA-256 {recomputed} differs from the frozen {frozen}")
    if problems:
        raise Refusal(problems)


def recompute_and_verify(repo_root: Path = REPO_ROOT, frozen: str = None) -> AnchorSelection:
    selection = select(repo_root)
    verify(selection, frozen)
    return selection


def public_report(selection: AnchorSelection) -> dict:
    """Counts, reasons, tiers and digests only: no iD, iD hash, work key, DOI, position or line number."""
    return {
        "rule_version": RULE_VERSION,
        "units": {
            "anchor_works": "DOI-bearing accepted DBLP works (S1 union S2, at least one valid DOI); one DOI each",
            "distinct_ids": "distinct normalized ORCID iDs across S1, S2, the 4G Crossref cohort and the OpenAlex pilot sample",
            "excluded_by_reason": "distinct iDs, one reason each, in the 4I rule order",
            "eligible": "distinct iDs in exactly one tier; T3 is T3-B plus T3-B2 (DBLP-only on a J1 work)",
            "excluded_pilot_slots": "distinct iDs: 4I slot A (lowest full SHA-256 in T1) and slot B (lowest in T3-B)",
            "cohort": "distinct iDs, ordered by full SHA-256 of the normalized iD",
        },
        "funnel": selection.funnel,
        "pilot_pair": {"recomputed_sha256": selection.pilot_pair_sha256, "ratified_sha256": PILOT_PAIR_SHA256,
                       "serialization": "base.cohort_text: each normalized iD, upper case with hyphens, followed by LF, slot A then slot B"},
        "cohort_sha256": selection.cohort_sha256,
        "frozen_cohort_sha256": COHORT_SHA256,
        "input_sha256": dict(sorted(selection.input_hashes.items())),
    }


def render_default(selection: AnchorSelection) -> list[str]:
    funnel = selection.funnel
    reasons = ", ".join(f"{k} {v}" for k, v in funnel["excluded_by_reason"].items() if v)
    return [
        "ORCID ANCHOR-WORKS COHORT (offline recomputation, rule orcid-anchor-cohort-v1). No socket, no name resolution, nothing "
        "under datasets/cache/ read or written.",
        f"Anchor works: {funnel['anchor_works']} DOI-bearing accepted DBLP works of {funnel['accepted_works']} accepted (S1 union S2); "
        f"{funnel['anchor_dois']} anchor DOIs.",
        f"Distinct iDs: {funnel['distinct_ids']} (dblp {funnel['distinct_by_source']['dblp']}, crossref "
        f"{funnel['distinct_by_source']['crossref']}, openalex {funnel['distinct_by_source']['openalex']}; per-source sets overlap).",
        f"Excluded: {funnel['excluded_total']} iDs ({reasons}).",
        f"Eligible: {funnel['eligible']} iDs: T1 {funnel['tiers']['T1']}, T2 {funnel['tiers']['T2']}, T3 {funnel['t3']} "
        f"(T3-B {funnel['tiers']['T3-B']}, T3-B2 {funnel['tiers']['T3-B2']}).",
        f"Pilot pair (slot A lowest in T1, slot B lowest in T3-B; 4I serialization): {selection.pilot_pair_sha256}",
        f"Ratified 4I cohort digest: {PILOT_PAIR_SHA256}",
        "PILOT-PAIR MATCH: the derived pair equals the ratified 4I cohort; both slots are excluded (K-3e (i)).",
        f"Cohort: {funnel['cohort']} iDs: T1 {funnel['cohort_tiers']['T1']}, T2 {funnel['cohort_tiers']['T2']}, T3 "
        f"{funnel['cohort_t3']} (T3-B {funnel['cohort_tiers']['T3-B']}, T3-B2 {funnel['cohort_tiers']['T3-B2']}).",
        f"Cohort SHA-256 (ordered by full SHA-256 of the normalized iD): {selection.cohort_sha256}",
        f"Frozen cohort SHA-256: {COHORT_SHA256}",
    ]


def main(argv: Optional[list[str]] = None, *, repo_root: Path = REPO_ROOT) -> int:
    parser = argparse.ArgumentParser(description="Recompute the ORCID anchor-works cohort offline; counts and digests only.",
                                     allow_abbrev=False)
    parser.add_argument("--json", action="store_true", help="the funnel, the pilot-pair check and the digests as JSON")
    try:
        args = parser.parse_args(argv)
    except SystemExit as exc:
        return EXIT_USAGE if exc.code else EXIT_OK
    try:
        selection = select(repo_root)
    except (Refusal, base.Refusal) as exc:
        print("REFUSED: the cohort cannot be used.", file=sys.stderr)
        for reason in exc.reasons:
            print(f"  - {reason}", file=sys.stderr)
        return EXIT_REFUSED
    problems: list[str] = []
    try:
        verify(selection)
    except Refusal as exc:
        problems = exc.reasons
    if args.json:
        print(json.dumps(dict(public_report(selection), frozen_match=not problems), sort_keys=True))
    else:
        print("\n".join(render_default(selection)))
        if not problems:
            print("MATCH: the recomputed cohort SHA-256 equals the frozen digest.")
    if problems:
        print("REFUSED: " + "; ".join(problems), file=sys.stderr)
        return EXIT_REFUSED
    return EXIT_OK


if __name__ == "__main__":
    sys.exit(main())
