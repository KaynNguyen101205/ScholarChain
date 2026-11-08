"""4K-POST-DSE-8 step 2 registration: the real_samples entry of the projection fixture. Harness only (git-ignored)."""
import hashlib
from pathlib import Path

ROOT = Path("/home/namkhanh/ScholarChain")
P = ROOT / "datasets/dataset-manifest.yaml"
text = P.read_text(encoding="utf-8")
sha = lambda rel: hashlib.sha256((ROOT / rel).read_bytes()).hexdigest()  # noqa: E731
SAMPLE = "datasets/samples/orcid-anchor/orcid-works-anchor-2026-11-06-b1.record-01.projection.json"
SIDECAR = "datasets/samples/orcid-anchor/orcid-works-anchor-2026-11-06-b1.projection.sidecar.json"
TOOL_SHA = "6d8d0e64fbdd14a7dc62ff8fa75bae70164964742cb2d2993cd5a03bb8d1e308"  # project_orcid_anchor.py as run (unchanged since)
assert sha("datasets/scripts/project_orcid_anchor.py") == TOOL_SHA
POST = "docs/agent-runs/phase-04/phase-4k/15-order-post-run.txt"

entry = f"""  # 4K-POST-DSE-8 (human order {POST}): the tracked K-3c (a) replay fixture orcid-anchor-projection-v1 of the one
  # recorded record (record 01) of the EXECUTED batch orcid-works-anchor-2026-11-06-b1, with the projection tool's sidecar. Rules:
  # sample_kind LIVE_API_ORCID_ANCHOR_PROJECTION_SAMPLE in manifest-schema.md. The private body stays in the ignored cache.
  - sample_id: orcid-anchor-projection-2026-11-06-b1-record-01
    path: {SAMPLE}
    sidecar_path: {SIDECAR}
    source: orcid
    classification: REAL_SOURCE_SAMPLE
    sample_kind: LIVE_API_ORCID_ANCHOR_PROJECTION_SAMPLE
    label: REAL_ORCID_ANCHOR_PROJECTION_FIXTURE
    synthetic: false
    representative: false
    counts_as_real_linkage: false
    counts_as_acquisition_traffic: false
    dblp_derived: false
    is_authenticated_identity: false
    is_researcher_match_verdict: false
    acquisition_mode: LIVE_API
    description: "The orcid-anchor-projection-v1 replay fixture (K-3c (a)) of record 01, the one record the executed batch orcid-works-anchor-2026-11-06-b1 recorded: the one work group of that record's public works summary that names one of the 29 anchor DOIs, with its one work summary, minimized by datasets/scripts/project_orcid_anchor.py (titles, names, URLs, client IDs and put-code values replaced by tokens, timestamps truncated to UTC midnight, another person's iD replaced by the sentinel). It keeps the raw holder iD under K-3c (a). The three non-anchor groups of that record appear only as the sidecar count. A provider-stated listing, NOT an identity, authorship or match decision, NOT linkage yield, NOT representative, NOT DBLP-derived. Records 02 to 12 have no projection: record 02 stopped the batch on the per-body cap and records 03 to 12 were skipped after the stop, so they stay unresolved."
    provenance:
      capture_batch_id: orcid-works-anchor-2026-11-06-b1
      rule_version: orcid-anchor-projection-v1
      decision: "K-3c (a)"
      record_ordinal: 1
      retrieval_date: "2026-11-07"
      batch_record_sha256: 54eca6fc373b767245d848f54eb0b071460c86c419538672b84ea5595643520f
      order_sha256: 8bf5dcda14a059c30cbd2904f8a05b5185cca9fee8393c3581f5f0cdcbb45e6b
      cohort_sha256: bc2156e5d3c3b32584ec5d9fd61a49bc9103411dd56668c18facddbca4840f35
      anchor_doi_list_sha256: 4d1387f38e19dab6918a33bc739164cd27532969851533e988f857e85ab5c327
      projection_tool_sha256: {TOOL_SHA}
      private_body_sha256: cd5a269905b0c5b60d67979496f772dca9f172f0da5b03396cb60808a5c9f44c
      sample_sha256: {sha(SAMPLE)}
      sample_bytes: {(ROOT / SAMPLE).stat().st_size}
      sidecar_sha256: {sha(SIDECAR)}
      sidecar_bytes: {(ROOT / SIDECAR).stat().st_size}
      kept_group_count: 1
      kept_work_summary_count: 1
      non_anchor_group_count: 3
      license_spdx: NOASSERTION
      attribution: "Public works-summary metadata from the ORCID Registry, retrieved anonymously from the ORCID Public API (https://pub.orcid.org) on 2026-11-07 UTC under batch orcid-works-anchor-2026-11-06-b1, then minimized by orcid-anchor-projection-v1. A provider-stated listing for a non-commercial course project; ORCID is credited as the source. No attribution duty beyond this was found."
      not_measured: "Identity, authorship or any match between the holder and a DBLP author; linkage yield; coverage beyond this one record (records 02 to 12 were not observed: 02 stopped on the per-body cap, 03 to 12 skipped); the D-1 private equivalence check (not yet run); J02 normalization (not implemented); any other route, endpoint or field."
    redistribution_review:
      status: DECIDED
      basis: "HUMAN DECISION DEC-3 K-3c (a) (docs/agent-runs/phase-04/phase-4k/00-order.txt; 01-decisions-and-preconditions.md), recorded in the order's git_tracking.may_be_tracked: for this new batch only, the reviewed minimized Git fixture orcid-anchor-projection-v1 and its sidecar may carry raw holder iDs, limited to the 29 DBLP cohort DOIs; raw bodies stay private until the retention cutoff. The human post-run order ({POST}) authorized the projection of record 01 and its placement in a Git-bound path after verification against orcid-work-claim-v1 and the retention rules, in this PRIVATE course-project repository. TERMS BASIS (descriptive only): the anonymous route's official support is UNCONFIRMED and no caching or storage clause was found or is claimed (NOASSERTION)."
      evidence: {{path: docs/agent-runs/phase-04/phase-4k/00-order.txt, section: "DEC-3 paragraph and the retention-cutoff paragraph", observed_at: "2026-11-06", verification: HUMAN_WORK_ORDER}}
      additional_evidence:
        - {{path: {POST}, section: "Run the reviewed projection on record 01 under K-3c(a)", observed_at: "2026-11-07", verification: HUMAN_WORK_ORDER}}

"""
anchor = "\n# Phase 3H API pilot (work order docs/agent-runs/phase-03/phase-3h-enrichment/00-work-order.txt): ONE bounded LIVE_API batch,\n"
assert text.count(anchor) == 1
text = text.replace(anchor, "\n" + entry + anchor.lstrip("\n"), 1)

old_comment = "# The synthetic fixtures stay separate and keep counts_as_real_linkage false.\nreal_samples:\n"
new_comment = ("#  - Phase 4K addition, orcid-anchor-projection-2026-11-06-b1-record-01 (LIVE_API): the K-3c (a) replay fixture\n"
               "#    orcid-anchor-projection-v1 of the one recorded record of the EXECUTED orcid-works-anchor batch, with its sidecar. A\n"
               "#    provider-stated listing, not an identity or match decision, not a linkage yield. Work order 4K-POST-DSE-8 (authority:\n"
               f"#    {POST}). Rules: sample_kind LIVE_API_ORCID_ANCHOR_PROJECTION_SAMPLE in manifest-schema.md.\n"
               + old_comment)
assert text.count(old_comment) == 1
text = text.replace(old_comment, new_comment, 1)
P.write_text(text, encoding="utf-8")
print("registered; sample", sha(SAMPLE), "sidecar", sha(SIDECAR))
