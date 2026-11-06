# 4I planning: owner consult orders (orchestrator)

**Authority:** `00`. **Every consult is read-only:**
- no repository write;
- no sbt, tests or jobs;
- no read under `datasets/cache/**`;
- **no network**, so no ORCID, Crossref or other web access.

Use tracked files only. End with the `docs/agents.md` report contract plus `CONSULT ANSWERS`, numbered as below. Cite file:line for every repository claim.
- **Do not print raw ORCID iDs.** Refer to an iD by the SHA-256 of its normalized form (first 12 hex characters) and by where it occurs.
- **Do not claim coverage or identity.**
- Where retained evidence cannot answer an access, terms or retention question, say **OPEN: needs a current official ORCID source**, and name what must be read.

## Shared context

**The checkpoint:** `aa91958` (4H accepted and pushed).

**The ORCID decision records:**
- DEC-3 and the Phase 3H/3I ORCID work: `datasets/schemas/orcid.md`, `docs/agent-runs/phase-03/phase-3h-enrichment/`, `docs/agent-runs/phase-03/phase-3i-closure/` (`01`, `03`, `05`, `09`, `15`), and `docs/agent-runs/phase-03/phase-3-acceptance/` (`08`, `supplement-1/01`, `supplement-1/03`).
- **G2**, "ORCID record payload shape. The only real ORCID observation is a three-field CSV row; no real ORCID record or works payload is registered": `phase-3-acceptance/supplement-1/01-sample-coverage-assessment.md:35`.
- **H-OR-1 to H-OR-5:** `docs/agent-runs/phase-04/next-slice-4g/08-review-and-final-decisions.md` "ORCID (separate from 4G)", and the R2 row of `next-slice-4g/03-reconciliation.md`.
  - H-OR-1: an anonymous public-API pilot of public works metadata for **at most 2** checksum-valid iDs from the tracked DBLP, OpenAlex and Crossref evidence; the annual file is excluded.
  - H-OR-2: an official documentation read.
  - H-OR-3: OR-API-TERMS-READING, OR-API-RETENTION and four license questions.
  - H-OR-4: cohort, caps, private-only storage, no credentials, and validator changes for ORCID_LOOKUP_SECOND_REQUEST and API_BATCH_ORCID_REQUESTED.
  - H-OR-5: code-reviewer APPROVE before execution.

**Tracked ORCID-bearing evidence:**
- `datasets/samples/orcid-csv/`, `datasets/acquisition-orders/orcid-csv-2026-11-02.yaml` and `datasets/sampling-policy/orcid-csv-2026-11-02.json`;
- `datasets/samples/api-pilot/` (OpenAlex, Crossref);
- `datasets/samples/dblp-real/dblp-real-sample.xml` (S2);
- `datasets/samples/dblp-raw/dblp-raw-subset-v1.part-01.xml` (S1, via `tests/adversarial/hadoop/src/test/resources/expected/dblp-types-raw.expected.json`);
- `datasets/samples/crossref-doi-cohort/…part-01.jsonl` (2 Crossref ORCIDs, both `authenticated-orcid` false);
- the 4H measurement (`docs/agent-runs/phase-04/phase-4h/12-acceptance-record.md` §4).

**Rules carried:**
- The pinned assignment `~/cs441-reference/course-project/README.md` (a139f4a): :444-451 (ORCID's role, "strong identity evidence where public identifiers are available") and :516-530 (linkage hierarchy).
- The Course HQ clarification, `docs/agent-runs/phase-04/phase-4h/01-course-hq-clarification.txt` item 1: DOI-selected ORCID subsets are allowed; describe selection, integration, matching rules, real coverage, what each source adds, and missing or conflicting handling.
- The human's 4H rulings: H-7 retention (no raw Crossref text or raw ORCIDs in Git beyond approved fixtures), and `phase-4h/12` §7, the fixture permission limited to listed artifacts.

## C-DS: dataset-engineer

1. **Evidence inventory.** What the tracked ORCID evidence actually shows:
   - the one CSV lookup: what was requested, its outcome, its fields and its retention;
   - what is consumed;
   - the validator rules ORCID_LOOKUP_SECOND_REQUEST and API_BATCH_ORCID_REQUESTED (current line numbers);
   - the manifest `orcid` entry: readiness blockers, routes, OR-API-TERMS-READING, OR-API-RETENTION and the four license questions, with current line numbers;
   - what DEC-3 records as decided, and what as pending.
2. **The candidate iD inventory, from tracked evidence only.**
   - Every ORCID-bearing assertion: source, record or work, DOI if any, author position, assertion path, authentication flag if present, checksum validity, and whether it is a documentation or synthetic example (exclude those).
   - Distinct iDs by SHA-256 prefix; overlap across sources.
   - Which iDs sit on a DBLP work that has a DOI. Give the DBLP workId and the DOI; DOIs and workIds are not sensitive.
3. **Evaluate H-OR-1, at most 2 iDs.**
   - Can 2 iDs answer G2, the record and works shape?
   - What does each extra iD add or risk?
   - Propose deterministic selection and deduplication rules from the inventory, fail-closed on ties.
4. **Request design.**
   - The endpoints you would expect to need (record, works summary, or a single work), stated as **OPEN** until an official read confirms them.
   - Request count, byte and rate limits, timeout, stop conditions (any non-200, a redirect, a body over the cap, a forbidden key, a mismatched iD, 429), no retries.
   - An accounting identity in the style of the 4G-A Crossref batch (`datasets/sampling-policy/crossref-doi-cohort-v1.json`, `next-slice-4g/08`).
5. **Retention.**
   - What could be kept tracked (a minimized subset of public fields), against what must stay in the ignored cache (raw bodies).
   - Which fields to exclude outright: contact details, biography, private or limited items, and so on.
   - What needs OR-API-RETENTION answered first.
   - The current official sources that must be read, and the exact questions to put to them.
6. **Manifest and validator changes** a pilot would need, and which human decisions gate them.

## C-ER: entity-resolution-engineer (policy and consult only)

1. **What G2 must answer** for later identity work: the record and works shape that a normalizer and an evidence model would need. Which record sections and fields are essential, and which out of scope (names, other names, external IDs, employments, works with DOIs, put-codes, source and assertion metadata)?
2. **Selection for informativeness.**
   - Given the candidate iDs (the C-DS inventory; reason from the tracked files yourself where needed), which 1 or 2 iDs best exercise G2? Consider: one DBLP-and-Crossref-agreed iD on a DOI-joined work (the 4H sensors work); a DBLP-only iD; an iD whose public works list should contain the DBLP DOI.
   - State the selection criteria as rules, not by naming persons.
3. **The provenance and authentication chain.** Trace DBLP work → DOI → provider-asserted ORCID iD (DBLP `orcid` attribute, Crossref `ORCID` with `authenticated-orcid`), then → an ORCID record lookup.
   - What must be preserved: source, assertion path, authenticated flag, run IDs.
   - What an ORCID record lookup can and cannot establish: for example, that the work's DOI is listed on the record, which is still provider-asserted, versus identity.
4. **Coverage reporting with explicit denominators** for a 1- or 2-iD pilot. For example: of the iDs requested, how many records were retrieved; of the retrieved records, how many list the anchor DOI. State what must never be claimed.
5. **Separation.**
   - The rules that keep the pilot out of candidate matching (J05/J06) and Phase 5 decisions.
   - Whether any finding could change the 4H measurement. It must not.
