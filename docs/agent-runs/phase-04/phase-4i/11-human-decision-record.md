# 4I: the human's project authorization for the ORCID works pilot (decision record; human authority `10-order-4.txt`)

**All decisions below are the human project owner's,** given on 2026-11-05 in order 4 (`10`) and recorded by the orchestrator.
- **No decision is attributed to the instructor.**
- **No statutory legal basis is asserted.**

This record is the `decision_record` that the issued order cites for retention (D-5c).

## Correction of earlier handoff wording (history preserved)

**The error:** record `09-i2-approve-and-decisions.md` ("State") and the orchestrator's chat handoff after it said "no ORCID request has been sent by any agent". **That is inaccurate.**

**What actually happened:**
- **Completed: one non-cohort diagnostic.** The orchestrator sent **exactly one** anonymous GET on **2026-11-05 at 22:14:35Z**, under the human's diagnostic authorization. It used a **non-cohort** ORCID documentation-example iD on the production v3.0 public `/works` route with `Accept: application/vnd.orcid+json`. Result: HTTP 200, `application/vnd.orcid+json;charset=UTF-8`, and a works-summary list present. It was reported in chat only: nothing was saved, and no repository change was made.
- **Not executed: the cohort pilot.** **No cohort request has been sent.** Live execution remains human-only.

`09` is not rewritten. This record supersedes its "State" sentence.

**The diagnostic is kept separate from all cohort results.** It is not a pilot observation and not G2-W evidence.

## Decisions

**D-5a (terms), the human's decision:**
- The human **accepts the scoped anonymous route** for this **non-revenue course pilot**, on the basis of the retained terms documentation (`03`, `06`) and the successful non-cohort diagnostic.
- **Official endpoint support remains unconfirmed.** The documented read route uses a `/read-public` token (`03`), and this conflict is recorded, not resolved.

**D-5b (data processing), the human's scoped decision:** the human authorizes processing **the two selected public works lists**, solely for the course project's **shape assessment** and **DOI-listing evaluation**, under the approved minimization and access restrictions:
- outside-Git storage;
- no names, titles, raw iDs or per-slot results in Git, except as D-8 allows;
- no identity claim.

**D-5c (retention), the retention source for the order:**
- **Period:** retain the raw batch (bodies, `requests.jsonl`, batch record) and the per-iD results (the listing record and any human-held per-iD record) **privately**, outside Git, **until the earlier of** the human's acceptance of Phase 4I, or **2026-11-30 23:59 America/Chicago**.
- **Notice trigger:** **on notice of a visibility change or deactivation** of a selected iD's record, **stop using the affected data and trigger deletion.**
- **What it replaces:** the earlier recommendation of deletion upon accepting G2-W (`09`).
- **Deletion step:**
  - The affected files and **archive copies** are identified at the later deletion step (I6). The order and manifest name the cache batch directory, and any later review archive that might contain per-iD results must be listed then.
  - **No cleanup is authorized now.** Deletion is a destructive action needing the human's approval at the time.
  - The manifest EXECUTED update precedes deletion.

**D-8 (Git):** only **the G2 closure status** may enter Git (§E-C C.4 (a)). Raw payloads and individual results stay outside Git under the existing rules. This is the one H-OR-4 storage amendment.

**D-9 (listing policy), approved on this basis:**
1. normalized DOI equality uses the existing approved DOI rules (`source-identifier-normalization-v1`, `phase-4d/08` and `16`);
2. only **work-summary-level** external IDs with relationship **`self`** count;
3. **provider-stated provenance is preserved**;
4. listing outcomes and abstentions are reported **per slot**;
5. an unlisted DOI is **unresolved**;
6. **no authorship, identity or independent-corroboration claim** is made from a listing.

**D-G2 (closure scope):**
- **G2-W closes only after** a successful cohort retrieval has been **parsed and assessed against the required works shape**, and **the resulting evidence has been reviewed**.
- The record states the evidenced scope: the works-summary shape observed for n ≤ 2 retrieved records.
- **G2-R stays open.** **G2 is reported as partially closed.**

**D-10:** the human **ratifies the amended H-OR-1 to H-OR-5** for:
- the anonymous route;
- **N = 2**;
- cohort digest **`bf0020a7f9bb776156c81e81b94f19538f2ca465e036fb8afe10eb8f9410ddfe`**;
- the existing request limits and stop rules;
- the D-8 amendment.

**Implementation choices, accepted as reported:**
- the FORBIDDEN_KEY breadth;
- the JSON-only media type;
- the order as the single retention source (the policy block stays `null`);
- the batch-kind spelling `orcid-works-pilot`.

## The D-9 check of OC-1 to OC-8 (orchestrator)

| OC | Status | Detail |
|---|---|---|
| OC-1, per-class wording | **compatible** | The interim closing clause "used under the ORCID Terms of Use" is now supported by D-5a. **Wording addition required by D-9 point 6:** the never-claim list must include **independent corroboration** generally, not only independence from the Crossref deposit |
| OC-2, an unspecified relationship is not listed, with a qualifier | compatible with D-9 point 2 | |
| OC-3, exact string matching of type and relationship | compatible | |
| OC-4, an absent assertion origin is taken from the source, marked IMPLIED | compatible with point 3 | The XSD rule "If missing, source is the same as assertion origin" is the provider's stated rule |
| OC-5, the client ID is never read | **adjusted, a material choice; see below** | It conflicts with D-9 point 3 ("preserve provider-stated provenance") |
| OC-6, an anomaly in either body refuses the whole evaluation | compatible | |
| OC-7, own-DOI counting | compatible with point 2 | |
| OC-8, the Python normalization | compatible with point 1 | All 15 vectors pass; it was checked against the Scala source at I2 |

**Material additional choice, exact wording (OC-5 replacement):**

> "Provider-stated provenance is preserved in the outside-Git listing record: for each listing item, the source kind and assertion-origin kind (client, record holder's own iD, other ORCID iD, or absent), and, where the provider states a client, the `source-client-id` and `assertion-origin-client-id` path values verbatim. Client IDs identify applications, not people. No `source-name`, `assertion-origin-name` or any ORCID-iD-valued provenance field is recorded; an ORCID-iD-valued source is recorded as its kind only. None of these values enters Git."

**Choices the human may still reverse:** keep OC-5 as before (no client-ID value recorded), or record no provenance values at all. **The orchestrator's recommendation is the wording above.**
