# 4J planning, question 1: what ORCID normalization or integration retained evidence can support (orchestrator; read-only; D-8 respected)

**Rules for this record:**
- It uses only tracked files and committed records.
- It does not open `datasets/cache/`, the I6 deletion targets or any private file.
- It does not reconstruct deleted data, and it does not infer, state or bound any per-slot pilot outcome.
- It contains no raw iD that is not already in HEAD, and no name or title.

## 1. The three evidence classes, kept separate

### 1.1 The Phase 3 CSV sample: retained, tracked and real, but n = 1

**What it is.** `datasets/samples/orcid-csv/orcid-csv-lookup.csv`, with its sidecar `orcid-csv-lookup.meta.json` and the manifest entry `orcid-csv-lookup-2026-11-02-b1`:
- the exact 63 response bytes of one public CSV-search lookup;
- one header row and one data row with three fields (`orcid`, `given-names`, `family-name`) for the single iD authorized by the Phase 3I work order §5. That iD is already in HEAD.

**Registered limits** (sidecar, observed):
- `counts_as_real_linkage: false`;
- `is_authenticated_identity: false`;
- `is_researcher_match_verdict: false`;
- `not_measured` lists "any match between the DBLP author and this registry record; linkage yield; any other iD, field, record or ORCID route".

**Observed facts it can support today:**
- The same iD is asserted in the tracked S2 DBLP sample (`datasets/samples/dblp-real/dblp-real-sample.xml`).
- It is also asserted in the tracked minimized OpenAlex sample (`datasets/samples/api-pilot/openalex/openalex-works.minimized.jsonl`).
- So **an exact ORCID-keyed path across three retained sources exists for exactly one iD.**
- That iD was not a pilot cohort iD: slot B was taken from T3-B under D-3 (`phase-4i/01`).

**What it cannot support:**
- **Coverage.** One iD was looked up, and it was chosen from DBLP, not by DOI.
- **Works.** The CSV route carries no works.
- **Affiliations.**
- **Any identity or match verdict.**

### 1.2 The scoped G2-W finding: a status in Git, no shape evidence anywhere

**What is in Git.** The status only, as D-8 allows (`phase-4i/11` D-8; `phase-4i/14`; the manifest `g2_status`):
- G2-W is CLOSED for the ORCID v3.0 public works-summary shape observed in n ≤ 2 records, retrieved on 2026-11-06 UTC through the anonymous route.
- G2-R is OPEN.
- G2 is PARTIALLY CLOSED.

**The observed key-path skeleton and vocabulary.**
- They were held privately "as §E-C C.4 (b) material, which D-8 does not admit to Git" (`phase-4i/14`).
- That private material was deleted in I6 (`phase-4i/20` §2), and the human reported a successful after-exit verification.
- **No retained copy exists**, and none may be reconstructed.

**D-5b limit.** D-5b authorized processing the two works lists "solely for … shape assessment and DOI-listing evaluation", so it never authorized normalization into the pipeline.

**What G2-W can support.** A works normalizer may be **specified** from pre-run tracked material only:
- the approved listing policy `modules/entity-resolution/policy/orcid-works-listing-v1.md`;
- the I3-pinned `datasets/scripts/orcid_works_body.py`;
- the documentation evidence in `phase-4i/03` and `06`.

It may be **tested** only on synthetic fixtures labelled SYNTHETIC. G2-W gives no fixture, no field frequency and no real input. A normalizer built now would therefore have **zero real ORCID works input** and could not report coverage.

**A D-8 inference risk to avoid.** A normalizer's field list, tests or comments must not be narrowed, widened or ordered to match "what was observed". It must follow the pre-run tracked specification exactly. Otherwise the code itself would encode private C.4 (b) material.

### 1.3 Open decisions: G2-R and DEC-3

**G2-R (the record and person envelope)** stays OPEN.
- ORCID's assignment contribution includes "public affiliations" (README :446), and affiliations and names beyond the three CSV fields have no evidence.
- Closing G2-R needs a separately authorized `/record` read (`phase-4i/16` §1, `g2_r: OPEN` only).

**DEC-3** (manifest :53-71) stays PENDING, with `access_state` BLOCKED for every ORCID request other than the two consumed batches.
- The pilot's terms basis is the human's scoped D-5a, and official anonymous support remains UNCONFIRMED.
- Any new ORCID data needs a new human work order.

## 2. What can be implemented and validated with retained evidence

| # | Work | Status | Real evidence it can be validated on | Limits |
|---|---|---|---|---|
| A | ORCID iD normalization (`modules/core` `Orcid.scala`, mod 11-2, uppercase X), assertion extraction in J01 (DBLP `orcid`), J02 OpenAlex (`author.orcid`, `observed_orcids`, `raw_orcid`) and J02 Crossref (`author[i].ORCID`), the J03 `orcid` index, J04 groups and conflicts, and the 4H `orcidSet` comparison | **Already implemented and accepted** (4C, 4D, 4G, 4H) | S1 has 38 lines with an `orcid` attribute and S2 has 1 (orchestrator grep; author and editor not separated). The 5 OpenAlex records include ORCID-bearing fields. The Crossref cohort has 2 `ORCID` keys | Provider assertions only (`modules/hadoop/JOBS.md:738`) |
| B | **Preserve Crossref `authenticated-orcid` on the ORCID assertion**, which today is tallied and "never mapped" (`JOBS.md:701`) | Implementable offline. Needs a `modules/core` assertion-contract change in both variants, plus J02 and J03 changes | Only 2 real values, both `false` (cohort part-01, observed). A `true` value exists only synthetically | Small. It serves the 4I order's request to "preserve … authentication status" and later ER evidence weighting. **It does not add an ORCID dataset** |
| C | **A J02 normalizer for the ORCID CSV-search record**, then J03 and J04 over that record, the S2 DBLP mention and the OpenAlex authorship sharing the one iD | Implementable offline. Needs a **new source-level person-record contract**: `researcher-v1` (`CanonicalResearcher`) is an identity output, so mapping into it would be an identity claim | 1 real row (63 bytes) | n = 1. `counts_as_real_linkage: false` would have to change by a **human decision**, and even then one lookup is not "an actual enrichment dataset" with reportable coverage (Course HQ item 1). Name comparison would be a match feature, which this sample forbids as a verdict |
| D | An ORCID **works** normalizer specified from pre-run tracked material | Implementable. Validation is **synthetic only** | **None** retained | Cannot report coverage. Must avoid the §1.2 inference risk. Does not close N2 |
| E | An ORCID **record or person** normalizer (names, affiliations) | **Not specifiable from evidence:** G2-R is OPEN | None | Needs an authorized `/record` read |

## 3. Is ORCID blocked? Yes, for the deliverable that matters

**The deliverable** is N2: ORCID as the **third actual enrichment dataset**, with one J02 normalizer, real DOI-selected input, and the coverage reporting that Course HQ item 1 requires. Rows A to E cannot deliver it. A and B work on ORCID *strings* inside other sources. C has one row and is registered as not linkage. D and E have no real input.

**The blocking decision is DEC-3**, owned by the human, through a new work order. That order would need to decide:
1. **The route.**
   - Continue the anonymous `/works` route under a D-5a extension; official support is still unconfirmed.
   - Or use the registered Public API `/read-public` token route. The human registers the client, and the secret goes only through AWS Secrets Manager or an approved local placeholder.
   - The annual public data file stays unselected.
2. **The DOI-selected cohort and its bound N** (Course HQ item 1). An example is the iDs asserted on the 29 DOI-bearing accepted DBLP works of S1 ∪ S2 (`phase-4g/38` D10). This uses the existing deterministic selection and deduplication rules of `next-slice-4i/03` §3, with explicit denominators.
3. **The endpoints.** Either `/works` only, or also `/record` or `/person`, which would close G2-R and supply names and affiliations.
4. **Retention and Git, a successor to D-8 for the new batch.** D-8 admitted only the pilot's G2 status. A normalizer that must be reviewed reproducibly needs at least one of:
   - a minimized tracked sample of normalized ORCID outputs;
   - private retained raw input for a review window, as under D-5c.

   This is the **missing input**. Without it, no reviewer can validate a real ORCID normalizer.
5. **D-5b scope.** The processing purpose must extend from "shape assessment and DOI-listing evaluation" to **normalization and exact-identifier integration**.

**Until DEC-3 is decided,** ORCID work that is honest and offline is limited to rows B, C and D. None of them closes N2. So the order's fallback applies: recommend the highest-priority offline alternative (`04`). Row B is recorded as a candidate later slice.
