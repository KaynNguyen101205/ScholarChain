#!/usr/bin/env python3
"""Phase 4K work order 4K-ATTR-DSE-9 task 2: count the eligible (iD, anchor DOI) pairs OFFLINE from the pinned tracked inputs.

Authority: the human order docs/agent-runs/phase-04/phase-4k/17-order-j02-and-d1.txt (Order A item 5: "If the exact number of
eligible (iD, anchor DOI) pairs can be derived from authorized tracked inputs, report it with its counting rule; otherwise retain
the stated lower bound"). The lower bound it replaces is "at least 12, one per cohort iD" (phase-4k/16, coverage table).

Inputs: only the five pinned inputs the cohort selector reads (S1, S2, the 4G Crossref cohort part and its provenance file, the
OpenAlex pilot sample), through datasets/scripts/select_orcid_anchor_cohort.py, which is imported READ-ONLY and not modified (the
executed batch record pins its hash). Nothing under datasets/cache/ is read or written; no socket, no name resolution, no file write.

Counting rule (rule orcid-anchor-pairs-v1). For an iD set M (the frozen 12-iD cohort, or the 14 eligible iDs):
  1. The selector recomputes and verifies everything first (the cohort must hash to the frozen digest); any refusal stops here.
  2. Assertions are the 4I extraction, unchanged: every DBLP author or editor orcid attribute of S1 and S2, every Crossref
     $.author[i].ORCID of a RECORD_KEPT record, every OpenAlex authorship orcid and observed_orcids value. Each carries the
     normalized iD and the work's single DOI (none when the work has zero or two or more DOIs).
  3. The DOI is normalized with source-identifier-normalization-v1 (finalize_orcid_works_pilot.normalize_doi), the same rule
     that derives the 29 anchor DOIs.
  4. A pair (i, d) counts when i is in M, d is one of the 29 anchor DOIs, and at least one assertion of step 2 has iD i and
     normalized DOI d. Each distinct pair counts once, however many assertions or sources state it.
  5. The basis subset: the pairs stated by a DBLP AUTHOR assertion on an accepted record type with a single DOI, which is the
     assertion that makes an iD eligible under the 4I rules. The tool refuses unless every iD in M has at least one basis pair.
The output also gives, per set, how many pairs come from the basis, how many only from other assertions, the number of
distinct anchor DOIs covered and the distribution of pairs per iD. It prints counts only: no iD, iD hash, DOI or work key.

Exit codes: 0 counted; 2 usage; 4 refused (the selector refused, or an iD of M has no basis pair).

Run:  python3 -I -B datasets/scripts/count_orcid_anchor_pairs.py [--json]
"""
from __future__ import annotations

import argparse
import json
import sys
from pathlib import Path
from typing import Iterable, Optional

_SCRIPTS = str(Path(__file__).resolve().parent)
if _SCRIPTS not in sys.path:  # python3 -I does not put the script directory on sys.path
    sys.path.insert(0, _SCRIPTS)

import finalize_orcid_works_pilot as doi_rules
import select_orcid_anchor_cohort as cohort_rules

base = cohort_rules.base
REPO_ROOT = cohort_rules.REPO_ROOT
EXIT_OK = 0
EXIT_USAGE = 2
EXIT_REFUSED = 4

RULE_VERSION = "orcid-anchor-pairs-v1"
COUNTING_RULE = (
    "distinct (normalized iD, normalized anchor DOI) pairs with the iD in the set and the DOI one of the 29 anchor DOIs, such that "
    "at least one assertion in the five pinned inputs (a DBLP author or editor orcid attribute, a Crossref $.author[i].ORCID of a "
    "RECORD_KEPT record, or an OpenAlex authorship orcid or observed_orcids value; 4I extraction) carries that iD on a work whose "
    "single DOI normalizes (source-identifier-normalization-v1) to that anchor DOI; each pair counts once"
)
BASIS_RULE = "the pairs stated by a DBLP author assertion on an accepted record type with a single DOI (the 4I eligibility basis)"


def all_assertions(texts: dict) -> list:
    """Every assertion of the five pinned inputs, by the 4I extraction, unchanged."""
    found: list = []
    for role in ("S1", "S2"):
        found += base.dblp_assertions(texts[role], role)[0]
    found += base.crossref_assertions(texts["CROSSREF_PART"], texts["CROSSREF_PROVENANCE"])[0]
    found += base.openalex_assertions(texts["OPENALEX"])[0]
    return found


def is_basis(item) -> bool:
    return item.source == "dblp" and item.role == "author" and item.record_type not in base.NON_ACCEPTED_TYPES


def pair_set(assertions: Iterable, members: Iterable[str], anchors: Iterable[str], basis_only: bool = False) -> set:
    """The distinct (iD, anchor DOI) pairs of the counting rule (steps 3 and 4), or of its basis subset (step 5)."""
    wanted, anchor_set = set(members), set(anchors)
    pairs = set()
    for item in assertions:
        if item.orcid_id not in wanted or item.doi is None or (basis_only and not is_basis(item)):
            continue
        doi = doi_rules.normalize_doi(item.doi)
        if doi is not None and doi in anchor_set:
            pairs.add((item.orcid_id, doi))
    return pairs


def summarize(assertions: list, members: list, anchors: frozenset) -> dict:
    """Counts only for one iD set. Raises cohort_rules.Refusal when an iD has no basis pair."""
    pairs = pair_set(assertions, members, anchors)
    basis = pair_set(assertions, members, anchors, basis_only=True)
    per_id = {member: sum(1 for orcid_id, _doi in pairs if orcid_id == member) for member in members}
    if any(not any(orcid_id == member for orcid_id, _doi in basis) for member in members):
        raise cohort_rules.Refusal(["an iD of the set has no DBLP author pair on an anchor DOI, against the 4I eligibility basis"])
    distribution: dict = {}
    for count in per_id.values():
        distribution[str(count)] = distribution.get(str(count), 0) + 1
    return {
        "ids": len(members),
        "pairs": len(pairs),
        "basis_pairs": len(basis),
        "pairs_from_other_assertions_only": len(pairs - basis),
        "distinct_anchor_dois": len({doi for _orcid_id, doi in pairs}),
        "ids_by_pair_count": dict(sorted(distribution.items(), key=lambda kv: int(kv[0]))),
    }


def count(repo_root: Path = REPO_ROOT) -> dict:
    """Recompute and verify the cohort, then count the pairs for the 12-iD cohort and the 14 eligible iDs."""
    selection = cohort_rules.recompute_and_verify(repo_root)
    texts, _hashes = base.load_inputs(repo_root)
    tiers_of, _eligible_dois, _funnel, _distinct = cohort_rules.classify(texts)
    eligible = sorted(tiers_of, key=base.id_hash)
    if len(eligible) != cohort_rules.EXPECTED["eligible"] or not set(selection.members) <= set(eligible):
        raise cohort_rules.Refusal(["the eligible set does not reconcile with the verified cohort"])
    assertions = all_assertions(texts)
    return {
        "rule_version": RULE_VERSION,
        "counting_rule": COUNTING_RULE,
        "basis_rule": BASIS_RULE,
        "anchor_dois": len(selection.anchors),
        "cohort_frozen_match": True,
        "cohort": summarize(assertions, list(selection.members), selection.anchors),
        "eligible": summarize(assertions, eligible, selection.anchors),
        "unit": "distinct (normalized iD, normalized anchor DOI) pair",
    }


def render(report: dict) -> list[str]:
    lines = [
        f"ORCID ANCHOR (iD, anchor DOI) PAIRS (offline, rule {report['rule_version']}). Counts only. No socket, nothing under "
        "datasets/cache/ read or written.",
        f"Counting rule: {report['counting_rule']}.",
        f"Basis: {report['basis_rule']}.",
        f"Anchor DOIs: {report['anchor_dois']}. Cohort recomputed to the frozen digest: MATCH.",
    ]
    for name, label in (("cohort", "Frozen cohort"), ("eligible", "Eligible set")):
        part = report[name]
        lines.append(
            f"{label}: {part['pairs']} pairs over {part['ids']} iDs ({part['basis_pairs']} from the basis, "
            f"{part['pairs_from_other_assertions_only']} only from other assertions); {part['distinct_anchor_dois']} distinct "
            f"anchor DOIs of {report['anchor_dois']}; iDs by pair count {part['ids_by_pair_count']}."
        )
    return lines


def main(argv: Optional[list[str]] = None, *, repo_root: Path = REPO_ROOT) -> int:
    parser = argparse.ArgumentParser(description="Count the eligible (iD, anchor DOI) pairs offline; counts only.", allow_abbrev=False)
    parser.add_argument("--json", action="store_true", help="the counts as JSON")
    try:
        args = parser.parse_args(argv)
    except SystemExit as exc:
        return EXIT_USAGE if exc.code else EXIT_OK
    try:
        report = count(repo_root)
    except (cohort_rules.Refusal, base.Refusal) as exc:
        print("REFUSED: the pairs cannot be counted.", file=sys.stderr)
        for reason in exc.reasons:
            print(f"  - {reason}", file=sys.stderr)
        return EXIT_REFUSED
    if args.json:
        print(json.dumps(report, sort_keys=True))
    else:
        print("\n".join(render(report)))
    return EXIT_OK


if __name__ == "__main__":
    sys.exit(main())
