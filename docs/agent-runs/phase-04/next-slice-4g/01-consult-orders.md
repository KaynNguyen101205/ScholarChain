# 4G planning: owner consult orders (orchestrator)

**Authority:** `00`. Every consult is **read-only**:
- no repository write;
- no sbt, tests or jobs;
- no `datasets/cache/**` read;
- no network.

Use tracked files only. Each agent ends with the `docs/agents.md` report contract plus `CONSULT ANSWERS`, numbered as below. Cite file:line for every repository claim. **Do not claim coverage from synthetic fixtures or from the one real Crossref record.**

**Shared context:**
- The 4F records `phase-4f/54` (handoff), `56` (acceptance and reconciliation) and `58` (datasets: OpenAlex, Crossref and ORCID are the planned three beyond DBLP);
- `next-slice-4c/02` and `06` (B3: J02 OpenAlex only; Crossref deferred because 1 real record is too thin);
- the pinned assignment `~/cs441-reference/course-project/README.md` (a139f4a): dataset portfolio 435-467, manifest 469-515, linkage 516-530, Phase 4 1107-1199, and J02 in "Detailed Hadoop requirements" around 2192-2245.

## C-DS: dataset-engineer

1. **The Crossref evidence.** What the tracked real sample (`datasets/samples/api-pilot/crossref/`) and `datasets/schemas/crossref.md` actually show:
   - records, fields present, and the capture outcomes (HTTP 429, provider stopped);
   - what the synthetic fixture is labelled as.
2. **Crossref manifest state.**
   - The `crossref` entry's 27 readiness blockers, grouped by kind.
   - Which are human decisions and which are dataset work.
   - The route options (REST API by DOI, or the public data file).
   - Licensing and attribution.
   - The `mailto` / polite-pool question. Note: the user's email must not be sent without explicit human approval.
3. **A bounded Crossref acquisition** that could make a J02 Crossref normalizer specifiable. Give a concrete proposal:
   - route;
   - DOI cohort source. Only tracked DBLP evidence may be used, for example DOIs in `datasets/samples/dblp-raw/` and `dblp-real/`. Count them without reading the cache;
   - record cap, request and rate caps, a 429 policy and a byte cap;
   - outputs and their tracked-sample rule;
   - the exact human decisions needed.
4. **ORCID.**
   - The precise DEC-3 (route) and G2 (record and works shape) decisions as recorded.
   - What the tracked ORCID artifacts are: `orcid-csv` lookup, policy, order, synthetic fixture, `schemas/orcid.md`.
   - What acquisition authorization an ORCID record sample would need.
   - Whether anything ORCID-related is implementable without new acquisition.
5. **The manifest changes a Crossref slice would need**, and which of them change readiness flags.

## C-D: domain-engineer (shared modules/core; variants `core` Scala 3 and `core212` Scala 2.12)

1. **Crossref in core today:** whether `SourceType` has Crossref, plus the ID helpers and the source-identifier-assertion-v1 and source-association-v1 namespaces.
2. **For each Crossref source field the assignment names**, say whether current contracts preserve it, and where:
   - DOI, title, authors (given, family, sequence), author ORCID, affiliations (names, ROR when supplied);
   - container-title and ISSN (venue);
   - published dates and year, type;
   - references, funders, licenses;
   - abstract when supplied, subject.
3. **The minimal additive contract or config changes** a Crossref normalizer would need, if any. Same rules as 4C, 4D, 4E and 4F: additive only, new vectors in new files, both variants.
4. **Required gates.**

## C-H: hadoop-engineer (modules/hadoop, Scala 3 against core)

1. **How J02 is gated to OpenAlex today** (UNSUPPORTED_SOURCE), and what a Crossref mapper would reuse versus add.
2. **Downstream:**
   - how the identifier run (J03/J04) and the candidate run (J05/J06) bind a source run. Today there is one SOURCE_NORMALIZE role, which is OpenAlex;
   - what Crossref as a second source would require there: a new role, or a later slice;
   - what minimal 4G scope keeps J03-J06 unchanged.
3. **Bounds, counters, rejects and evidence class** for a Crossref J02 run, and what can be validated on tracked inputs only.
4. **Preservation:** which existing runs must stay byte-identical, or label-only.
5. **REAL_RAW_EXTRACT downstream compatibility** (carried from 4F): what a later widening would take. Planning only.

## C-T: test-engineer

1. **Independent expected values for Crossref J02**, following the 4C `expected_openalex_demo.py` pattern: what can be derived from tracked real records, and what must wait for acquisition.
2. **The adversarial cases** a Crossref normalizer needs: missing DOI, multiple ORCIDs, affiliation without ROR, an empty authors list, Unicode, oversize, and others.
3. **Contract-vector needs**, if any.
4. **What must not be claimed** from the one real record or from the synthetic fixture.
