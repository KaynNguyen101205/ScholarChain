# 4G planning: recommendation and plan (orchestrator)

## 1. Recommendation: 4G = "Crossref J02 on acquired evidence (R1)", in two gated stages

**Why Crossref.** The human preferred it (`00`), and the evidence and dependencies support it:
- **The contracts mostly exist.** `SourceType.Crossref`, the source-neutral SIA and SAS records, and the DOI, ORCID and ROR namespaces are all in core (C-D). The additions needed are small: two core helpers, and no schema change.
- **Hadoop can add Crossref as a standalone J02 source.** J03-J06 stay unchanged, and downstream refusal follows the R-3c pattern (C-H).
- **There is no Phase 5, AWS or infrastructure dependency.**
- **The real blocker is evidence.** One select-limited record cannot specify a parser (4C B3). So the slice must start with a **bounded acquisition**, and only then freeze the mapping. That is the same shape as 4F: H1, then design, then implementation.

**Why not the alternatives first:**
- **ORCID (R2):** blocked on DEC-3, the terms and G2, with no implementable path today.
- **J09 (R6):** needs a Spark contract, and its researcher level waits for Phase 5.
- **R7 and R8:** valuable and network-free, but each needs its own human scale or reversal decision. They are the **fallback slice** if Crossref acquisition is not authorized (`05` §8).

## 2. Stages

| Stage | Steps | Gate to the next stage |
|---|---|---|
| **4G-A: acquisition** | A1: dataset-engineer writes the Crossref-only capture policy, script and tests, with no network. A2: code-reviewer APPROVE. A3: one capture execution, the only network step. A4: the tracked minimized sample, sidecar, manifest entry and `schemas/crossref.md` observed section. A5: code-reviewer APPROVE. Readiness flags unchanged | **The human reviews the field-presence counts** and confirms the evidence is enough to freeze D-C1..5, or stops |
| **4G-B: design** | Owner consults (domain D-C1..5, hadoop mapping, test expectations), consolidation, code-reviewer APPROVE | Human authorization of 4G-C |
| **4G-C: implementation** | C1: core A1/A2 helpers plus independent contract vectors, in both variants. C2: T1 expected values recorded before C3. C3: hadoop Crossref J02 standalone, the evidence-class pin, refusal tests, JOBS.md. C4: adversarial validation. C5: preservation and runs. C6: final check, review, archive | Human acceptance |

## 3. Scope and exclusions

**In scope:**
- a bounded Crossref REST-by-DOI acquisition;
- the tracked minimized sample;
- `crossref-slice-v1` J02 (work, mentions, DOI, ORCID and ROR assertions, affiliations as institutions, the venue by container-title if D-C3 allows, `type`, the year rule);
- counted, never stored: references, funders, licenses, subject and abstract (D-C5);
- core A1/A2;
- contract vectors;
- the source evidence-class pin;
- downstream refusal tests;
- the J02 sections of JOBS.md.

**Excluded:**
- Crossref in J03-J06 (new roles, N-sided candidates, which need ER);
- the public data file, AWS and S3;
- ORCID;
- abstract storage;
- `issn` and `isbn` namespaces (no SIA v2);
- readiness-flag changes and stale-text corrections, which are a separate human-ordered dataset change;
- REAL_RAW_EXTRACT widening and the 100,000-work run;
- any linkage or yield claim;
- any use of the synthetic fixture beyond a must-reject input.

## 4. Owner boundaries (`docs/agents.md`)

| Owner | Paths |
|---|---|
| dataset-engineer | `datasets/**`: policy, script, tests, sample, manifest entry, schema and license notes |
| domain-engineer | `modules/core/**`: A1/A2 and module-local tests, both variants |
| test-engineer | `tests/contracts/**` (vectors) and `tests/adversarial/**` (expected values, adversarial specs, the re-targeted SourceLineAdversarialSpec) |
| hadoop-engineer | `modules/hadoop/**`: the Crossref J02 mapper and dispatch, counters and tallies, `openSource`, the evidence-class pin, refusal tests, the re-targeted SourceFinalizationSpec and SourceGateSpec, JOBS.md |
| code-reviewer | Reviews only |
| orchestrator | Runs the approved capture and the comparison runs; records |

No build, Spark, ER-policy or governance change.

## 5. Decisions needed to authorize 4G

### Crossref acquisition (all needed before 4G-A step A3; C-DS)

| ID | Decision | Recommendation |
|---|---|---|
| H-CR-1 | Authorize **one** Crossref REST-by-DOI batch, with a new ISSUED order record, consumed on run | Yes |
| H-CR-2 | The access pool: public, with no contact address, or polite, with an **explicitly approved address** | Public. No address is sent or inferred |
| H-CR-3 | The select list: the 15 pilot keys plus `ORCID` within `author` (already selected through `author`), and whether to **add** `reference`, `funder`, `license`, `subject`. Abstract stays excluded, and so does `link` | Add `funder`, `license`, `subject` as counted-only evidence. Add `reference` only if the 1 MiB body cap is accepted |
| H-CR-4 | Caps: the 33-DOI cohort, at most 33 GETs, 0 retries, at least 5 s spacing, the 256 KiB / 1 MiB per-body cap, 4 MiB total, timeouts, and stop on the first 429, 403 or 5xx | As proposed |
| H-CR-5 | Retention and redistribution of up to 33 new minimized records (the current scope covers 6) | Yes, minimized, with attribution |
| H-CR-6 | Readiness flags unchanged in 4G-A, and stale-text corrections deferred to a separate order | Yes |
| H-CR-7 | code-reviewer APPROVE of the policy and script before the single execution | Yes |
| H-CR-8 | Optional: a read of the 24 MB 2025 file sample, for schema breadth only, kept in the cache | No, not needed for 4G |

### Crossref design (frozen in 4G-B on acquired evidence; C-D, C-H, C-T)

| ID | Decision | Default proposal |
|---|---|---|
| D-C1 | The work anchor | `crossref:<lexical DOI>`, through `StableIds.crossrefWorkId`. The raw DOI is kept in its SIA |
| D-C2 | `crossref-author-name-v1`, the `rawName` rule from given, family and `name`; whether the loss of given, family and `sequence` is accepted and counted | An exact join rule, frozen with vectors. The loss is counted |
| D-C3 | ISSN in `Venue.externalIds` now, or deferred; venue by container-title | container-title venue. ISSN as an externalId if observed |
| D-C4 | The ORCID URI forms seen in the sample; whether normalization widens (a new schema version) | Keep v1. A non-`https` form stays raw and is counted |
| D-C5 | References, funders, licenses, subject and abstract counted only in 4G | Yes |
| D-C6 | The title, year and position rules (C-T) | Frozen from the acquired evidence |

### ORCID (separate; not part of 4G; C-DS A4)

| ID | Decision |
|---|---|
| H-OR-1 | DEC-3: choose the route, for example a small anonymous public-API pilot of public works metadata, at most N checksum-valid iDs from the tracked DBLP, OpenAlex and Crossref data, with the annual file excluded |
| H-OR-2 | Authorize an official documentation read to confirm the anonymous, token-free record and works endpoint and its terms |
| H-OR-3 | Resolve OR-API-TERMS-READING, OR-API-RETENTION and the four ORCID license questions (manifest 1389-1401): caching and redistribution, the meaning of non-commercial, tokens, privacy and retention |
| H-OR-4 | The cohort, caps, private-only storage and no credentials |
| H-OR-5 | code-reviewer APPROVE before execution. Then G2 is a design step on the acquired shape |

## 6. Risks carried into 4G

- **33 DOIs cannot guarantee field variety:** ORCID, ROR, ISSN, non-ASCII. Acceptance is stated as field-presence counts, and a field never observed stays unclaimed.
- **The 429 risk:** a stop after the first 429 may leave few records. The human decides at the 4G-A gate whether the evidence suffices.
- **Four Zenodo DOIs (10.5281):** NO_MATCH is plausible.
- **The SOURCE_NORMALIZE evidence-class set** is derived from the enum, and must be pinned first.
- **contractTests covers `core` only.**
- **Re-targeted specs:** three specs use CROSSREF as the "unsupported" example.
