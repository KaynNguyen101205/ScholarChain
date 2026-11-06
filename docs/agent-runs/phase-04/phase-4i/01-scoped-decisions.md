# 4I: scoped human decisions D-1 to D-4 (recorded by the orchestrator; human authority `00`)

**Planning package:** `next-slice-4i/00`-`09` (reviewed, APPROVE in review 06). Its 10 files are pinned in `planning-package.sha256`.

## D-1: cohort-selection scope (new scoped decision)

- **The human prospectively extends cohort-selection scope** to the **S1 raw subset** (`dblp-raw-verbatim-subset-v1`, registered in 4F) and the **4G Crossref cohort** (`crossref-doi-cohort-2026-11-04-b1`).
- This applies **within the five pinned tracked samples** of `next-slice-4i/03` §3 rule 1, as amended by `05` B-3:
  - S1 `5a13aa9d…`;
  - S2 `93917f5d…`;
  - the Crossref cohort part `0835aa50…` and its provenance file `0d931f36…`;
  - the OpenAlex pilot sample `e42f7077…`.
- **Recorded as a new scoped decision,** extending DEC-3's Phase 3 wording (`datasets/dataset-manifest.yaml:57-58`). The manifest itself is **not edited** in this stage. A later DEC-3 update by dataset-engineer needs a later order.

## D-2 and D-3: N and slot B (for planning)

- **N = 2**, request order **slot A, then the DBLP-only slot B** (T3-B).
- **Cohort SHA-256 (planning value):** `bf0020a7f9bb776156c81e81b94f19538f2ca465e036fb8afe10eb8f9410ddfe` (`next-slice-4i/04` A-12).
- **Recorded:** this digest was computed by the orchestrator. **The code reviewer did not recompute it,** because it had no SHA-256 tool (`next-slice-4i/09`).
- **Condition for any later implementation:** the digest must be **independently recomputed from the pinned inputs**, and the run must **stop on mismatch before any request**.

## D-4: the official-documentation read (authorized now; stage I0)

**Who:** dataset-engineer may read current official ORCID, Crossref and DBLP documentation for Q1 to Q8 (`next-slice-4i/03` §6).

**Limits:**
- documentation URLs only;
- no cohort iD, iD hash, the target DOI or any author name in any URL or search query;
- **no provider API call, no individual profile, no endpoint probe, no dataset-cache access.**

**Form of each answer:**
- the official URL, page title, access date and supporting passage, with short exact quotes where wording controls a decision;
- documented behaviour, project interpretation and unresolved questions kept distinct;
- the reads attributed to whoever actually performs them.

**Stop rule:** if the works-summary route needs credentials, or the terms conflict with the plan, report the conflict and stop. Do not switch routes or obtain credentials.

**Deliverables:** a Q1-Q8 evidence table, a short decision sheet for D-5a, D-5b and D-5c, and proposed D-9 wording. **G2-W findings are reserved for an actual successful observation. G2-R stays open.**

**Not authorized:** pilot execution, implementation, staging, commit, push, cleanup.
