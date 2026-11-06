# Phase 4I plan: the smallest ORCID pilot that answers G2 (orchestrator; proposal; nothing authorized)

**Authority:** `00`. **Inputs:** `01`, `02`.

**Network rule:** **no network access of any kind happens in 4I planning**, and none happens before every decision in §8 is made and the H-OR-5 review approves the execution package.

## 1. What the pilot answers, and what it does not

**It answers G2-W:** the real shape of an ORCID public **works summary**. That is:
- work groups and external identifiers (type, value, relationship, DOI form);
- put-code;
- work-item source and assertion-origin;
- visibility, last-modified, and the record's iD echo.

**It does not answer:**
- **G2-R**, the person or record envelope;
- any coverage, identity, authorship or authentication claim;
- representativeness.

**The one independent observation it can make:** per selected iD, whether the record's own works list contains the anchor DOI, and from which source. Even that stays provider-asserted.

## 2. The smallest pilot, and the existing "at most 2" proposal

**Smallest pilot:** **N = 1 iD, 1 GET** (slot A). It answers G2-W's structure.

**N = 2 (H-OR-1's ceiling)** adds two things:
- a second shape instance;
- a second "anchor DOI listed?" observation on a different provider chain.

**What N = 2 cannot add:** variation frequencies or coverage.

**The cost of N = 2:**
- one more data subject in the cache;
- one more GET;
- up to one more body cap.

**Under stop-on-first-failure,** request 2 does not hedge a failure of request 1; it is skipped.

**Recommendation:** N = 2 (slot A plus slot B), with request 1 = slot A. The human may choose N = 1 (D-2).

## 3. Selection and deduplication (deterministic; fail-closed; offline, before any request)

**Rules:**
1. **Inputs.** Only the registered tracked samples, each re-hashed against its manifest pin; refuse on any difference:
   - S1 `dblp-raw-subset-v1.part-01.xml` (`5a13aa9d…`);
   - S2 `dblp-real-sample.xml` (`93917f5d…`);
   - the 4G Crossref cohort `part-01.jsonl` (`0835aa50…`) and its provenance file (`0d931f36…`);
   - the OpenAlex pilot sample (`e42f7077…`).

   The 4H output is **not** an input (S5). It may be used as a cross-check after selection.
2. **Normalize** each assertion:
   - DBLP `orcid` attribute verbatim;
   - OpenAlex and Crossref from the exact `https://orcid.org/` form;
   - uppercase X;
   - regex `^\d{4}-\d{4}-\d{4}-\d{3}[\dX]$`;
   - mod 11-2 valid.

   Collapse duplicates by normalized iD. Keep **every** assertion as a provenance list: source, file:line, path, author position, raw form, authentication flag (DBLP: not provided; Crossref: the raw `authenticated-orcid`).
3. **Exclude:**
   - documentation, synthetic and fixture values;
   - checksum-invalid values;
   - `editor` attributes;
   - non-accepted record types (`data`);
   - records with zero or two or more DOIs;
   - any iD at an author position where any source asserts a different iD;
   - any iD that is one of two or more candidates for an author anywhere.

   An iD whose assertions fall into two tiers is excluded and reported.
4. **Tiers:**
   - **T1:** DBLP and Crossref agree at the same work and position.
   - **T2:** DBLP and OpenAlex agree as the sole candidate.
   - **T3-B:** DBLP-only on a DOI-joined work whose Crossref record carries no ORCID.
5. **Slots:**
   - Slot A = the lowest full SHA-256 in T1.
   - Slot B = the lowest full SHA-256 in **T3-B** (recommended) **or** the single T2 member (alternative) (D-3).
   - No substitution across tiers.
6. **Refuse,** with no request sent, on any of:
   - an empty tier;
   - fewer or more than N distinct iDs;
   - a hash collision;
   - an input hash difference;
   - a recomputed cohort list whose SHA-256 differs from the one frozen in the order.

**What the rules select today** (planning reads by both consults):

| Slot | iD | Work | DOI | Assertions |
|---|---|---|---|---|
| A | `1e88424fac1c` | `dblp:journals/sensors/AbotGAKMCRKBACC18` | `10.3390/s18020464` | DBLP pos 0; Crossref `$.author[0]`, authenticated false |
| B, recommended | `1e5b33fdd679` | `dblp:series/sapere/Sandberg13` | `10.1007/978-3-642-31674-6_19` | DBLP pos 0 only |
| B, alternative | `ed7876dc58b9` | `dblp:conf/dac/DuanWLL0ZM22` | `10.1145/3489517.3530546` | DBLP pos 0; OpenAlex `authorships[0]`. Already CSV-looked-up |

The frozen cohort is the ordered list of normalized iDs. The order records it only as SHA-256.

## 4. Public fields needed, and what may be retained

**Requested:** the per-iD **works summary only.** Not `/record`, not person sections, not single-work detail by put-code, which would add other people's names.

**Fields used for G2-W:**
- group structure;
- external-id type, value, relationship and URL form;
- put-code;
- source and assertion-origin identifiers;
- visibility;
- last-modified;
- the iD path echo.

**Exact field names:** **OPEN** (§6, Q5).

**Retention:**
- **Ignored cache:** the raw body (OK_RECORDED only), `requests.jsonl` and the batch record. **No retention period exists until OR-API-RETENTION is answered.**
- **Not stored at all:** bodies of ID_MISMATCH (another data subject), FORBIDDEN_KEY and any incomplete stop.
- **Tracked: nothing raw.** Only after OR-API-RETENTION and an explicit human redistribution decision (D-8), at most:
  - a **shape skeleton**: key paths, JSON types, presence counts and array-length ranges, with string values only from schema vocabulary;
  - a **hash-only provenance file**: iD SHA-256, slot, tier, assertion locators, anchor DOI and workId, outcome, status, time, body SHA-256 and length, group and DOI counts, and anchor-listed.
- **Never tracked:** any name (including source names), title, URL, put-code value, contributor, affiliation content or raw iD. This is consistent with the 4H H-7 boundary.

## 5. Request and byte limits, and stop conditions (proposed; D-6)

**Requests:**
- at most N GETs (1 or 2), 1 per iD;
- concurrency 1, at least 5 s between request starts;
- no retries, pagination, redirects, cookies, credentials or tokens;
- a generic User-Agent with no contact address;
- verified HTTPS to the ORCID public-API host only;
- **path and media type are OPEN.**

**Timeouts:** connect 15 s, read 30 s, overall deadline 60 s per request.

**Bytes:**
- per-body cap 1,048,576 B;
- cumulative cap 2,097,152 B;
- a pre-check before each request; the allowance is enforced on every read.

**Stop on the first** of:
- any status other than 200 (3xx not followed; 401, 403, 404, 409, 410, 429, 5xx);
- a timeout, connection, protocol or truncation error;
- a declared or received size over the cap;
- an unexpected content type;
- malformed JSON or a non-object top level;
- an iD mismatch;
- a 200 with an error envelope;
- a forbidden key (any person-section key, a non-public visibility, any credential key).

The stopping request is recorded with its outcome. Every later request is **SKIPPED.**

**Accounting identity:** OK_RECORDED + TRACKED_CAP_EXCLUDED + STOPPED + SKIPPED = N.
- STOPPED is 0 or 1.
- A pre-check stop sends nothing, sets STOPPED to 0, and records `CUMULATIVE_CAP_PRECHECK`.
- **Attempted and skipped are always reported separately** (the human's FC-5 rule, `phase-4h/12` §3).

## 6. Questions that need current official sources (OPEN; not answered by retained evidence)

Earlier reads were summarizing-tool reads, not verbatim (`phase-3h-enrichment/02-documentation-research.md:22-27`; `phase-3i-closure/03`). Each question below stays **OPEN**:

| # | Source to read | Question |
|---|---|---|
| Q1 | ORCID API v3.0 "read public data" tutorial and the public API reference | Is an anonymous, token-free GET of a works summary documented? What are the exact base URL, version, path and `Accept` type? |
| Q2 | The same, plus API status documentation | What do deprecated, locked, deactivated or nonexistent iDs return: status codes, redirects, error envelopes? Can a public read return non-public items? |
| Q3 | ORCID API limits documentation | What are the current anonymous limits? Are they enforced with 429 or 503? |
| Q4 | ORCID public client or API terms of service | Is anonymous use covered without registration? Does "non-commercial" cover a university course project? Are there caching, storage or redistribution clauses? Any attribution or display duty? (OR-API-TERMS-READING; license questions 1-3) |
| Q5 | The ORCID v3.0 message schema (XSD or orcid-model) | What are the field names for works groups, external-ids, relationship, visibility, put-code, source and assertion-origin, last-modified, and the record iD path? (`manifest:1575-1578`, `:1678`) |
| Q6 | The ORCID privacy policy | What does it say about third-party storage of public data, and about refresh or deletion when visibility changes? (OR-API-RETENTION; license question 4, in part) |
| Q7 | Crossref documentation | What do `authenticated-orcid` and ORCID auto-update mean? Is a work item sourced by Crossref independent of the Crossref deposit? |
| Q8 | DBLP documentation | How does DBLP assign its `orcid` attribute? |

**License question 4** (privacy and publicity rights, legal basis) needs a human or instructor determination. An ORCID page alone cannot settle it.

**How the reads are done is itself a decision (D-4).** Who reads; verbatim quotes with URL, date and reader; whether an agent may fetch them (that is network access).

## 7. Coverage reporting with explicit denominators

Report counts as "k of n", with no percentages for n ≤ 2.

**The selection funnel** (an inventory, not coverage):
- 57 distinct iDs (per source: §2 of `02`);
- 14 eligible: T1 2, T2 1, T3 11, of which T3-B is 6;
- the excluded counts by reason;
- N selected.

**Results:**
- **C1:** attempted a of N, skipped s.
- **C2:** outcome per attempt.
- **C3:** retrieved r of a. Retrieved means: 200, iD echo matching, allowed type, within the cap.
- **C4:** of r, the records with at least 1 work group, their work-item total, and the items with at least 1 DOI.
- **C5: anchor DOI listed, k of r, per slot**, never pooled. Matching is exact normalized DOI equality.
- **C6:** among the listing items, counts by source class.
- **C7:** abstentions always listed: `NOT_RETRIEVED(reason)` and `RETRIEVED_DOI_NOT_LISTED` (UNRESOLVED, never CONFLICT).

**Never claim:**
- identity, "same author", "verified" or "authenticated";
- authorship, or that absence means non-authorship;
- a match rate or linkage yield;
- ORCID coverage of DBLP or the corpus;
- representativeness;
- any change to the 4H measurement or its classes.

**Separation** (C-ER P1-P6): no J02/J03/J04/J05/J06 involvement; no researcher iD minted; no Phase 5 use without a new ER policy. The post-lookup listing check is a new, label-versioned, measurement-only ER policy written before execution (D-9).

## 8. Decisions the human must make before any external lookup or acquisition

| # | Decision | Recommendation |
|---|---|---|
| D-1 | Do S1 (registered in 4F) and the 4G Crossref cohort count as "the registered DBLP subset" and "captured Crossref metadata" under DEC-3's Phase 3 scoped choice (`manifest:57-58`)? | yes, recorded explicitly as a DEC-3 update |
| D-2 | N = 1 (slot A only, the smallest that answers G2-W) or N = 2 (H-OR-1's ceiling) | N = 2, request order A then B |
| D-3 | Slot B: T3-B (`1e5b33fdd679`, DBLP-only, tests "what ORCID adds") or T2 (`ed7876dc58b9`, already CSV-looked-up, no new data subject, lower stop risk) | T3-B |
| D-4 | **The official read (H-OR-2).** Who reads Q1-Q8, in what form (verbatim quotes with URL, date and reader), and whether an agent may fetch them over the network. It is the first and only network step before H-OR-5 | the human or a designated reader, verbatim, recorded under `docs/agent-runs/`. Any agent fetch needs its own explicit authorization |
| D-5 | **Terms and retention (H-OR-3).** Answer OR-API-TERMS-READING, OR-API-RETENTION and license questions 1-4 from D-4's record. **Stop if any answer forbids anonymous reads, storage or course use** | — (decided on the record) |
| D-6 | The caps and limits of §5 (N GETs; 1 MiB per body; 2 MiB cumulative; timeouts; 5 s spacing) and the stop list | approve as listed |
| D-7 | **The validator approach (H-OR-4).** A new `orcid-works-pilot` batch kind and checker, with the existing `ORCID_LOOKUP_SECOND_REQUEST` and `API_BATCH_ORCID_REQUESTED` **unchanged**, protected by preservation tests. It reads H-OR-4 as "changes around them"; confirm that reading | approve |
| D-8 | **Tracked outputs:** nothing raw. Whether the shape skeleton and hash-only provenance file may be tracked. Only after D-5 | decide after D-5 |
| D-9 | An ER-owned, measurement-only policy for the anchor-DOI listing check, written and reviewed before execution. Plus renaming the `ORCID_WORK_CONFIRMED` wording in `datasets/schemas/orcid.md:32` | approve both |
| D-10 | Ratify H-OR-1 to H-OR-5 as amended by D-1 to D-9. **Execution needs a separate later order**, after H-OR-5's code-reviewer APPROVE of the execution package | — |

**Not decided in 4I:**
- any widening to `/record` (G2-R);
- the full DBLP-dump iD cohort (`manifest:1673`, stale for this pilot);
- any ORCID normalizer or J02 ORCID source (later, after G2-W is evidenced).

## 9. Proposed later stages (only after §8; owners per `docs/agents.md`)

| Stage | Owner | What happens |
|---|---|---|
| I0 | human or designated reader | D-4's official reads, recorded verbatim. Then D-5 |
| I1 | dataset-engineer | Write, offline: the manifest DEC-3 update, the order, the policy, the batch kind, the validator checker, the selection script, the capture script and transport, and fake-transport tests |
| I1 | entity-resolution-engineer | Write the D-9 policy |
| I2 | code-reviewer | **H-OR-5 APPROVE** of the execution package |
| I3 | — | One human-authorized execution |
| I4 | dataset-engineer; then code-reviewer | Offline finalization and the D-8 outputs; then review |
| I5 | the human | Acceptance |

**Build variants:** no Scala change is planned. Any later Scala normalizer states its variant (`core`/`core212`) per CLAUDE.md.
