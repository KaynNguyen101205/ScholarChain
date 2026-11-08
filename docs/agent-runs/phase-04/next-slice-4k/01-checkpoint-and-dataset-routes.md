# 4K planning: checkpoint, the DEC-3 proposal and the replacement comparison (orchestrator; read-only; proposal only)

**Authority:** `00-order.txt`. This record authorizes nothing.

**Evidence rules for this record:**
- It uses only tracked files and committed records.
- It does not open `datasets/cache/`, the 644 excluded local files or any private file.
- It does not reconstruct material deleted in I6, and it does not state or bound any 4I per-slot outcome (D-8).
- It contains no raw iD, name or title that is not already in HEAD.

## 1. Checkpoint (offline; no fetch)

| Check | Observed |
|---|---|
| Branch, HEAD | `main`, `27ec5676484d3271131636e5fd6297ff1f773872` |
| Local `origin/main` ref | the same commit. The push is the human's observation; no fetch was run |
| Index | 0 staged |
| Tracked changes | 0 |
| Untracked | exactly the 644 exclusions (626 prior + 18 from 4J), all left in place |
| Assignment pin | `~/cs441-reference/course-project` at `a139f4a5bbd1a4b434bc017454526fd2482836a4`; `README.md` SHA-256 `6a0eddaddbb91435198ec868699ca99aec22ae8ee5ff515b6f7b34f18e362695`, the same as in `next-slice-4j/01` §2 |

## 2. The requirement and our choice, stated separately

**What the course requires** (README at `a139f4a`):
- DBLP is the mandatory seed. "At least three additional datasets must be used in the implemented workflow" (:437).
- The deduction is "Fewer than three actual enrichment datasets: up to 2 points lost" (:3054).
- Job 2 asks for "one normalizer per selected dataset" (:1131).

**What the course recommends.** The recommended minimum enrichment portfolio is "DBLP plus OpenAlex, ORCID, and either Crossref or Semantic Scholar" (:451). This is a recommendation, not the requirement.

**What Course HQ permits** (`phase-4h/01`, item 1, relayed by the human):
- OpenAlex, Crossref and ORCID subsets **selected by DOI** may be used.
- The report must then describe the selection, the integration, the record-matching rules, the actual coverage, what each source adds to DBLP, and how missing or conflicting data is handled.
- The clarification names those three sources. It does not mention any other source.

**What our project chose** (DEC-1, `datasets/dataset-manifest.yaml:42-46`): DBLP, OpenAlex, Crossref and ORCID, approved as the candidate scope only.

**Where we stand** (`next-slice-4j/01` §3, unchanged by 4J):
- Two J02 normalizers exist: OpenAlex (4C) and Crossref (4G).
- Crossref joins DBLP through J03 and J04 (4H).
- **The third normalized enrichment dataset is missing** (N2). ORCID has no normalizer and no retained real input (`next-slice-4j/02` §3).

## 3. The ORCID route: a concrete DEC-3 proposal

### 3.1 From DOI-selected works to eligible iDs

This reuses the accepted 4I selection rules (`next-slice-4i/03` §3) unchanged, on the same five pinned tracked samples. Each sample is re-hashed against its pin, and a mismatch refuses the run:
- S1;
- S2;
- the 4G Crossref cohort and its provenance;
- the OpenAlex pilot sample.

**The funnel, with explicit denominators:**
1. **DOI-selected works.** These are the S1 ∪ S2 accepted DBLP works with exactly one valid DOI: **29** distinct `workId` (`phase-4g/38` D10). Of the 33 Crossref-queried DOIs, 28 belong to accepted works (D15, C4).
2. **Provider assertions on those works.** DBLP `orcid` attributes on author positions (not editors), Crossref `author[i].ORCID`, and OpenAlex `authorships[i]` ORCID fields. Each is normalized (exact `https://orcid.org/` form, uppercase X, regex check, mod 11-2) and kept with full provenance: source, file:line, position, raw form, authentication flag.
3. **Distinct iDs:** **57** across the sources (`next-slice-4i/03` §7).
4. **Exclusions,** each counted by reason:
   - checksum-invalid values;
   - documentation, synthetic and fixture values;
   - `editor` attributes;
   - `data` records;
   - works with zero DOIs, or with two or more;
   - any position where sources assert different iDs;
   - any iD that is one of several candidates for an author;
   - any iD whose assertions fall into two tiers.
5. **Eligible: 14,** in three tiers (`next-slice-4i/03` §7):
   - **T1, 2:** DBLP and Crossref agree at the same work and position.
   - **T2, 1:** DBLP and OpenAlex agree, and it is the sole candidate.
   - **T3, 11:** DBLP only. Six of these are T3-B, where the work's Crossref record carries no ORCID.

**Proposed cohort: all 14 eligible iDs** (N = 14). They are ordered by full SHA-256 of the normalized iD. The order freezes only the cohort's SHA-256 (as D-10 did), and a recomputation that differs refuses before any request.

**The two 4I pilot iDs are among the 14.** Fetching them again would be a **new** acquisition under a new order, not a reconstruction of deleted I6 material. Nothing from the pilot is reused, compared or referenced per slot.

The human may instead choose to exclude the two pilot iDs, which gives N = 12. This is decision **K-3e** (§6).

### 3.2 What a bounded retrieval would return

**Request.** One GET of the per-iD **works summary** for each cohort iD. Nothing else is requested: no `/record`, no `/person`, no person sections, no single-work detail by put-code.

**Response.** Per the 4I design (`next-slice-4i/03` §4), the works summary is a list of **work groups**. Each group holds one or more work summaries, and each summary carries:
- external identifiers, each with a type, value, relationship and URL form;
- a put-code;
- a source or assertion origin;
- a visibility;
- a last-modified value;
- typically a title, a type and a publication date.

The list covers **all of the person's public works**, not only the DBLP-selected ones.

**The exact field names are not in retained evidence.** Q5 is still OPEN: the 4I private shape skeleton was deleted in I6 and must not be reconstructed. The normalizer must be specified from the **official ORCID v3.0 message schema**, read verbatim under a reading decision of the D-4 kind. It must not be specified from memory or from the pilot.

**Limits.** These reuse the 4I limits (`next-slice-4i/03` §5), scaled to N:
- at most N GETs, one per iD;
- concurrency 1, and at least 5 s between request starts;
- no retries, redirects, cookies or pagination;
- per-body cap 1 MiB;
- cumulative cap N × 1 MiB, with a pre-check before each request;
- the same stop conditions;
- the accounting identity OK + capped + stopped + skipped = N.

### 3.3 What J02 could normalize: a proposed `orcid-work-claim-v1` source record

**One record per work summary,** keyed by the iD and the work summary. A new `modules/core` contract, compiled for both build variants, is needed. **It is a source record, not `researcher-v1`, and not an identity or match claim.**

| Field | From | Rule |
|---|---|---|
| `orcid` | the request iD, checked against the response echo | normalized as in §3.1. A mismatch refuses the whole record |
| `doi` | external identifiers of type DOI with relationship `self` (D-9 rule 2) | `source-identifier-normalization-v1` (`phase-4d/08`, `16`). Zero DOIs keeps the record with `doi` null. Two or more distinct `self` DOIs give a CONFLICT record with no DOI chosen |
| `externalIdTypes` | the other `self` identifiers | type only, with no value, except DOI and arXiv. arXiv supports N4 later |
| `sourceClass` | source or assertion origin | a closed vocabulary that distinguishes **self-asserted from member-asserted**, verbatim class only. **No source name string**, because it can be a person's name |
| `visibility` | the visibility field | **only `public` is accepted.** Anything else refuses the record (the 4I forbidden-key rule) |
| `year` | the publication date | year only, nullable |
| `lastModified` | the last-modified value | kept for provenance; not interpreted |
| `provenance` | the batch, the order, the body SHA-256 and the normalizer version | the standard `Provenance` |

**Not normalized:**
- titles;
- URLs;
- put-code values, beyond a hash used for de-duplication;
- contributors;
- any person-section content.

### 3.4 What ORCID adds to DBLP

All of these are **work-level claims, not authorship positions or identity verdicts** (D-9 rule 6).
1. **An independent iD-to-DOI claim** for the 29 DOI-selected works. The person's own record lists the DOI. That supports or fails to support a provider assertion (DBLP, Crossref or OpenAlex) at a known position:

   | ORCID listing | DOI assertion | Result |
   |---|---|---|
   | lists the DOI | asserted at a known position | `LISTED` |
   | does not list it | asserted | `RETRIEVED_DOI_NOT_LISTED`, which is UNRESOLVED, never CONFLICT (`next-slice-4i/03` §7 C7) |

2. **The self-asserted versus member-asserted distinction,** which DBLP does not record.
3. **Works beyond the sample.** Each person's other public DOIs measure how much of that person's ORCID-listed output falls outside the DBLP sample, and are available for the later 100k run. This is reported as counts only (§3.6).
4. **Not added:**
   - author positions;
   - names;
   - affiliations;
   - anything that resolves a T3 assertion into identity.

   Affiliations need `/employments` or `/record` (G2-R) and are **out of scope** for the shortest path. They are noted as option K-3d (§6).

**What J03 and J04 then do.** J03 indexes `orcid-work-claim-v1` by DOI and iD. J04 groups claims with the DBLP, Crossref and OpenAlex assertions on the same DOI. **No researcher iD is minted.** Phase 5 consumes only through a new, label-versioned ER policy (C-ER P1-P6).

### 3.5 Missing and conflicting values

| Case | Handling |
|---|---|
| No response, or a stop | `NOT_RETRIEVED(reason)`. The attempted and skipped counts are reported separately |
| A record with no work groups | retrieved, with 0 claims, and counted |
| A work with no DOI | a claim with `doi` null. It is counted, but not joined |
| Two or more distinct `self` DOIs on one work | CONFLICT. No DOI is chosen |
| The same DOI under two iDs | both claims are kept. J04 reports a multi-iD group and resolves nothing |
| The ORCID listing disagrees with a provider assertion at a position | the assertion is untouched. The ORCID claim is recorded as `RETRIEVED_DOI_NOT_LISTED` or `LISTED` only |
| A non-public visibility, a person-section key, or an iD-echo mismatch | the record is refused, and its body is **not stored** (the 4I rule) |
| A deprecated, locked or deactivated iD | depends on Q2 (OPEN). It is treated as a stop until documented |
| Notice of a visibility change or deactivation | stop using the data and trigger deletion (the D-5c notice trigger, carried forward) |

### 3.6 Coverage reporting

Coverage uses explicit denominators, given as "k of n", with no percentage when n is 20 or less:
- **Funnel:** works 29 → assertions → 57 distinct iDs → exclusions by reason → 14 eligible → N selected.
- **C1-C7** as in `next-slice-4i/03` §7, reported **per tier** instead of per slot, because N > 2.
- **J02:**
  - work summaries normalized;
  - claims with a DOI;
  - CONFLICT claims;
  - refused records.
- **Join:**
  - anchor DOIs listed, k of N, per tier;
  - DBLP works with at least one `LISTED` claim, k of 29;
  - other public DOIs per iD, as count totals only.
- **Never claimed:** identity, a match rate, ORCID coverage of DBLP or the corpus, or representativeness.

### 3.7 Permitted retention: a successor to D-8

D-8 admitted only the 4I G2 status, so a reviewable normalizer needs a new retention decision.

**Proposed: K-3c, the "anchor projection".**
1. **Private, outside Git** (the ignored cache), with a D-5c-style period:
   - the raw bodies, `requests.jsonl` and the batch record;
   - retained until the earlier of the human's acceptance of the ORCID slice and a date the human sets;
   - the notice trigger stays in force;
   - deletion is a later approved step, like I6.
2. **Tracked: a minimized replay fixture.** For each retrieved record it holds:
   - the same JSON structure, but only the keys J02 reads (§3.3);
   - only the work summaries whose `self` DOI is one of the 29 anchor DOIs;
   - per record, the **count** of other work summaries, with no values.

   It is **raw-shaped**, so the normalizer runs on it byte for byte. Its sidecar records:
   - the body SHA-256 of the private original;
   - the projection rule version;
   - the order;
   - the retrieval date (UTC date only).
3. **Tracked: the normalized `orcid-work-claim-v1` outputs for the anchor works,** and the coverage tables above.
4. **Never tracked:**
   - titles;
   - names, including source names;
   - URLs;
   - put-code values;
   - non-anchor DOIs;
   - per-iD lists of the person's other works.

   Raw iDs are tracked **only** where they are already in HEAD through the S1, S2, Crossref and OpenAlex samples. Every cohort iD is, by construction of §3.1.

**This is the minimum replayable evidence.**
- With the anchor projection, a reviewer can rerun J02, J03 and J04 on tracked bytes and reproduce every tracked number.
- Only the counts of non-anchor works rest on the private copy and its SHA-256, until deletion.

**Alternative, K-3c (b):** a full-list projection that tracks all `self` DOIs per iD. It gives better "works beyond the sample" evidence, but it tracks each person's full public DOI list against their iD. **It is not recommended.**

### 3.8 Constraints respected

- **I6:** no deleted material is used or reconstructed. The normalizer is specified from the official schema, not from the pilot.
- **D-8:** it stays in force for the 4I batch. K-3c is a **new** decision covering only the new batch.
- **D-5b's purpose:** it is limited to shape assessment and DOI listing, so it must be **extended** to normalization and exact-identifier integration (K-3b).
- **DEC-3:** it stays PENDING until the human decides. `access_state` stays BLOCKED until a new order is issued.

## 4. The replacement: OpenCitations under a DEC-1 amendment

**Why OpenCitations and not Semantic Scholar.** Both appear in the course's dataset table (README :443, :447).
- **Semantic Scholar** files need an API key, which is a human account step: the dataset file endpoint returned 401 without a key. Its API license refers to "CC BY-NC or ODC-BY", and that was never reviewed (`phase-3a/03` :221-233, :358). It is the less feasible replacement today.
- **OpenCitations** is keyless. Its CC0 dedication was VERIFIED by Phase 3A (`phase-3a/03` :239), and Phase 3A named it "the best keyless fifth" source (`phase-3a/05` :99).

**What OpenCitations would add.** Open citation edges and bibliographic metadata keyed by DOI and OMID (README :443). For the 29 anchor works, J02 would normalize the citations to and from each DOI, which gives J03 and J04 citation-neighbourhood joins. **It adds no person identity** (`phase-3a/03` :239).

**What the existing records establish, and what still needs verification:**

| Item | State |
|---|---|
| License | CC0, VERIFIED in Phase 3A from the provider page |
| Bulk dumps | Meta CSV 8.4 GB zipped (June 2026); Index CSV 36 GB zipped (July 2026). Neither is a bounded subset route |
| **A bounded, DOI-selected retrieval route** (REST endpoint, path, rate limits, response shape) | **UNVERIFIED.** No record documents it. It needs an official-page read before any order |
| **Whether Course HQ's DOI-subset permission extends to OpenCitations** | **UNVERIFIED.** Item 1 names only OpenAlex, Crossref and ORCID. It would need instructor confirmation through Course HQ |
| Manifest, license record, acquisition order, capture script | **none.** All would be new (dataset-engineer) |
| DEC-1 | would need an **amendment** adding OpenCitations, and either replacing ORCID or leaving it as a non-implemented candidate |
| The course recommendation (:451) | **would not be met.** The portfolio would be OpenAlex + Crossref + OpenCitations, without ORCID. The **requirement** (three actual enrichment datasets) would be met |

**Effort compared with ORCID.** OpenCitations would need everything new:
- a source manifest entry;
- a license record;
- a route read;
- a capture script with its order;
- a new contract;
- a new J02 normalizer.

The ORCID route reuses the accepted 4I machinery:
- the selection rules;
- the capture and finalizer scripts, pinned at I3;
- the listing policy;
- the request limits;
- the coverage design.

## 5. Recommendation

**Recommend the ORCID route.**
- It keeps DEC-1 and the course's recommended minimum.
- It supplies the strongest identity evidence the portfolio lacks (README :451).
- It reuses reviewed 4I machinery, and the shortest remaining work is a decision plus one bounded batch.

OpenCitations is the fallback only if the human declines an ORCID batch (for example, on terms or retention grounds). If so, the Course HQ confirmation for it should be sought first.

**Residual risks of the ORCID route:**
- Official anonymous support is UNCONFIRMED (D-5a). If the anonymous route returns 401 or 403, the batch stops, and the registered `/read-public` route needs a human-registered client, with the secret held only in AWS Secrets Manager or an approved local placeholder.
- Q1-Q6 stay OPEN until read.

## 6. The exact decision needed (DEC-3, as a new human work order)

> **DEC-3 (K-3).** I decide DEC-3 for a bounded ORCID works batch:
> - **K-3a (route):** the anonymous ORCID v3.0 public works-summary route, under an extension of D-5a, for N = 14 (all eligible iDs under the accepted 4I rules, `next-slice-4k/01` §3.1). A 401 or 403 stops the batch, and the registered `/read-public` route then needs my separate decision.
> - **K-3b (processing purpose):** D-5b is extended to J02 normalization into `orcid-work-claim-v1` and exact-DOI integration through J03 and J04, with no identity claim.
> - **K-3c (retention and Git):** the anchor projection (§3.7):
>   - raw bodies private until [date] or slice acceptance, whichever is earlier, with the notice trigger;
>   - tracked: the minimized anchor-only replay fixture, the normalized anchor claims and the coverage tables;
>   - D-8 continues to govern the 4I batch.
> - **K-3d (endpoints):** works summary only. G2-R stays OPEN, and affiliations are out of scope.
> - **K-3e (pilot iDs):** include or exclude the two 4I pilot iDs (N = 14 or 12).
> - **K-3f (official reads):** who reads Q1-Q6, and Q5 in particular (the schema), verbatim with URL, date and reader, before the normalizer is frozen. Agent network access needs my explicit authorization.

**If the replacement is chosen instead:**

> **DEC-1 amendment.** Add OpenCitations as the third enrichment source for DOI-selected subsets; set ORCID to [replaced | candidate only]; authorize an official-page read of the OpenCitations DOI route and terms; I will confirm the DOI-subset permission through Course HQ.
