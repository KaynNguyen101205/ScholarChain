# Policy `orcid-doi-listing-join-v1`

| Item | Value |
|---|---|
| Label | `orcid-doi-listing-join-v1` |
| Owner | `entity-resolution-engineer` (policy). J03/J04 code, the record forms of `orcid-doi-index-v1` and `orcid-doi-listing-v1`, and counter names: `hadoop-engineer`. Independent expected values: `test-engineer`. This file makes and implies no `modules/core` change. |
| Status | Written under work order 4K-J34-ER-W1, the write successor to consult 4K-J34-ER-C1, and repaired under 4K-J34-ER-W2, with its addendum A-1 to A-8, after review 4K-J34-CR-1, and under 4K-J34-ER-W3 after the re-review. Authority: human order `docs/agent-runs/phase-04/phase-4k/20-order-retention-close-and-j03-j04.txt` item 2 ("settle the necessary gate, join and reporting rules") and the orchestrator rulings `docs/agent-runs/phase-04/phase-4k/21-j03-j04-consults-and-rulings.md` (record 21: rulings R-1 to R-10, and R-1a, R-2a, R-2b, R-5a and R-8a of its §2a). Effective after `code-reviewer` approval. The choices OJ-1 to OJ-9 (§14) are listed for the human's confirmation at the handoff. Changing any rule, class, category, figure, wording or this label needs a new label and an `entity-resolution-engineer` consult review before `code-reviewer`. |
| Use | How `orcid-work-claim-v1` claims enter J03, how J04 joins them, and how the 4K coverage report states them. **Not a match policy.** |
| DOI normalization | `source-identifier-normalization-v1`, namespace `doi` |
| Companions | `orcid-works-listing-v1.md`: unchanged. It governs the 4I pilot, and its §1 bar applies to its own output; nothing here lifts it. `dblp-crossref-field-comparison-v1.md`, `blocking-key-v1.md` and `candidate-features-v1.md`: unchanged, and nothing here amends them. |

**Provider-stated listing; not identity, not authorship, not a match.** An ORCID claim says that one work summary appears in one holder's public ORCID works list, with what that summary states about itself (D-9 rule 6). Joining it to a DBLP, Crossref or OpenAlex work by DOI is identifier agreement only. No class, category or figure here is a score, threshold, confidence, match decision, merge, authorship statement or evidence of identity.

## 0. How to read this document

- **Authority**, later records winning where they differ:
  1. D-9 (`phase-4i/10-order-4.txt`, `phase-4i/11`), as implemented by `orcid-works-listing-v1` §4 to §7 and §11;
  2. `next-slice-4k/01` §3.3 to §3.6, as amended by `04` A-5 and A-9, `06` C-1, `07` D-1, D-3 and D-4, and `09` F-1 and F-2;
  3. `phase-4k/00-order.txt` and `01` (DEC-3: K-3b, K-3c (a), K-3e (i));
  4. `phase-4k/06` §8, review finding 8; `phase-4k/12` (the empty works list);
  5. `phase-4k/20` item 2;
  6. `phase-4k/21` (record 21), rulings R-1 to R-10 and its §2a (R-1a, R-2a, R-2b, R-5a, R-8a).
- **Contracts read:** `orcid-work-claim-v1` (`modules/core/.../OrcidWorkClaims.scala`); `exact-identifier-observation-v1`, `-group-v1` and `-conflict-v1` (`ExactIdentifiers.scala`); `modules/hadoop/JOBS.md`, sections J02 ORCID and J03/J04.
- **Records that carry the attachments** (record 21 R-1): two internal records local to `modules/hadoop`:
  - `orcid-doi-index-v1`, written by J03 to the named output `orcid-doi-index`;
  - `orcid-doi-listing-v1`, written by J04 to the named output `orcid-doi-listings`.

  This policy states what they must mean. Their record forms, codecs and counter names belong to `hadoop-engineer`. The C5 records `exact-identifier-*-v1` and every C5 output are unchanged. In an identifier run with no ORCID upstream, every counter is unchanged too. In a run with an ORCID upstream, exactly two existing counters change, and only by the ORCID claims read:
  - J03 `INPUT` also counts `INPUT_ORCID_CLAIMS` (record 21 R-5);
  - J03 `ACCEPTED` rises by the same amount, through the J03 invariant `INPUT = ACCEPTED + REJECTED`.

  Every other C5 counter, J04 `INPUT` included, and every C5 output byte are unchanged.
- **Evidence labels:** REAL and SYNTHETIC (§10).
- **Refuse** means the report produces no figures and names the rule (§3). There is never a partial result, and a refusal is never turned into an exclusion. The refusal rules R-1 to R-8 of §3 are this policy's own; record 21's rulings are cited as "record 21 R-n".
- **No hidden parameters:** no thresholds or weights. The only constants are the class, category and state names, the string `public`, and `OrcidRedaction.DoiPrefix`.
- **Not defined here:** gates, record forms, counter names, file layout and the run topology (`hadoop-engineer`, within record 21 R-1, R-1a, R-2 and R-5); the expected-value generator (`test-engineer`). This policy states what they must mean.

## 1. Scope and separation

- **O-S1. Purpose (K-3b).** J02 normalization into `orcid-work-claim-v1`, and exact-DOI integration through J03 and J04. Nothing else.
- **O-S2.** DOI equality is the only join rule. No field class confirms, vetoes or ranks a join.
- **O-S3. Candidate boundary.**
  - J05 and J06 never consume an identifier run that has an ORCID upstream, or any ORCID output. They refuse before any write, as under S3.
  - No ORCID listing enters a `blocking-key-v1` key (RX, RW, WX), `OX(m)`, `WV`, `exactGroupIds` or any `candidate-features-v1` feature.
- **O-S4. Preservation.**
  - An identifier run with no ORCID upstream is byte-identical in every output to the same run before this policy.
  - In a run with an ORCID upstream, every exact-identifier observation, group and conflict of DBLP, Crossref and OpenAlex subjects is byte-identical, after RunId masking, to the same run without ORCID. An ORCID listing never changes a `memberCount`, `memberDigest` or `groupId`.
- **O-S5.** The 4H and 4I measurements, their classes and their outputs are unchanged and are not inputs.
- **O-S6.** Phase 5 does not read this output without a new ER policy label and an `entity-resolution-engineer` consult.
- **O-S7. By construction.**
  - The anchor DOIs were drawn from the DBLP works.
  - The cohort iDs were selected because a source asserted them on those works.
  - So every join and agreement here is by construction. It is not a match rate, a linkage yield, ORCID coverage of DBLP or of any population, and it is not representative.

## 2. Inputs

| Input | Read | Never read or recorded |
|---|---|---|
| This file | its label and SHA-256 | — |
| The bound ORCID J02 run (`orcid-works-slice-v1`), bound in the upstream role `ORCID_CLAIMS` and opened only through its gate | `claims` lines; the J02 counters; the `rejects` and `conflicts` line counts; the `stats` record lines, in memory only | `conflicts` content beyond counts |
| The three real identifier runs of §2.1 | J03 `doi` observations of WORK subjects; J04 groups and conflicts; the `orcid-doi-index` and `orcid-doi-listings` outputs (§5) | — |
| The `works` lines of joined DBLP, Crossref and OpenAlex subjects | `workId` and `year` only | every text field |
| The registered projection `orcid-works-anchor-2026-11-06-b1.record-01.projection.json` and its sidecar | SHA-256 pins; `anchorDoiCount`, `anchorDoiListSha256`; per record: `recordOrdinal`, `keptGroupCount`, `keptWorkSummaryCount`, `nonAnchorGroupCount`, `trackedCapExcluded`, and `holder`. The `holder` is read **in memory only** and is never printed or written | — |
| The anchor set A and the pair set P | recomputed in memory by the tracked cohort selector and `count_orcid_anchor_pairs.py` (rule `orcid-anchor-pairs-v1`) | per-iD output |
| The cohort order | the frozen cohort order recomputed by the tracked selector, in memory only (§2.2) | any iD, iD hash or ordinal-to-iD list in output |
| Batch accounting | the tracked manifest entry for `orcid-works-anchor-2026-11-06-b1`: `execution.records` and `execution.accounting` | the private batch record, `requests.jsonl`, any raw body, anything under `datasets/cache/` |

### 2.1 Runs and counting runs (record 21 R-2, R-1a, R-2a)

R5, one upstream run per role, is kept. ORCID enters as the upstream role `ORCID_CLAIMS`, beside the one DBLP role and the one `SOURCE_NORMALIZE` role. `identifier-run-completion-v1` admits at most three upstreams (record 21 R-1a). The real runs are:

| Run | Upstreams |
|---|---|
| IR-S1-CR-O | DBLP S1, Crossref cohort, ORCID |
| IR-S2-CR-O | DBLP S2, Crossref cohort, ORCID |
| IR-S2-OA-O | DBLP S2, OpenAlex pilot, ORCID |

The upstream snapshot labels are:

| Upstream | Snapshot label |
|---|---|
| DBLP S1 (J01) | `2026-10-03-raw-s1`, the 4H label (`dblp-crossref-field-comparison-v1` §2.1) |
| DBLP S2 (J01) | `2026-10-03`, the 4H label |
| Crossref cohort (J02) | `crossref-doi-cohort-2026-11-04`, the 4H label |
| OpenAlex pilot (J02) | `api-pilot-2026-11-02` |
| ORCID (J02) | `orcid-works-anchor-2026-11-07`, the retrieval date (JOBS.md, J02 ORCID, Dispatch) |

A label difference is a test failure, never a reason to regenerate expected values.

**Counting runs (record 21 R-2a).** For an anchor DOI d, its anchor work is in S1 or in S2. The **counting run of source s for d**, written `c(d, s)`, and the **key-counting run of d**, written `k(d)`, are:

| Anchor work in | `c(d, DBLP)` | `c(d, CROSSREF)` | `c(d, OPENALEX)` | `k(d)` |
|---|---|---|---|---|
| S1 | IR-S1-CR-O | IR-S1-CR-O | IR-S1-CR-O (OpenAlex is not bound there) | IR-S1-CR-O |
| S2 | IR-S2-CR-O | IR-S2-CR-O | IR-S2-OA-O | IR-S2-CR-O |

- **A source not bound in its counting run is not consulted.** It is reported as `SOURCE_NOT_IN_RUN`, and never as "does not carry d". Example: OpenAlex for an S1 anchor, whose counting run IR-S1-CR-O binds no OpenAlex upstream.
- **The key** d, its listings `L(d)`, its attachment, and figures F-15 to F-21 and F-24 are counted once, in `k(d)`.
- **Source-level classes** (§8.3, F-22, F-23) for source s are evaluated in `c(d, s)` only.
- **Refusal R-6** is evaluated in `k(d)` only.
- **Other runs.** A real run that is not a counting run for (d, s) reports what it holds per run, labelled with that run, and never refuses on it. Those rows are never summed into F-15 to F-24.
- **Per-run figures.** F-12 to F-14 are per run and must be equal across the three runs, which bind the same ORCID upstream.

### 2.2 Record ordinals

Record k of the batch is the k-th member of the frozen cohort order recomputed by the tracked selector. The capture enumerates the cohort members from 1 in that order (`datasets/scripts/capture_orcid_anchor_batch.py:422`). The mapping is used in memory only. The sidecar `holder` of record k must equal it, or the report refuses (R-3).

## 3. Refusals

| Rule | Refuses when |
|---|---|
| R-1 | This file's SHA-256 or label differs from the value the report pins |
| R-2 | The recomputed anchor count, anchor-list digest, cohort digest, pair count or pair-DOI count differs from the tracked sidecar or the recorded values (29; 12; 7) |
| R-3 | The projection or sidecar differs from its registered pin; or the bound J02 run's input is not the `orcid-works-input-v1` line built by `OrcidWorksInput.line` from them, with the sidecar's holder; or a sidecar `holder` differs from its record ordinal's cohort member (§2.2) |
| R-4 | The manifest accounting fails `n = ok_recorded + tracked_cap_excluded + stopped + skipped` or `attempted = ok_recorded + tracked_cap_excluded + stopped`; or the full set of sidecar record ordinals differs from `execution.records.ok_recorded`, which lists every record the capture recorded, including any the projection later counts as TRACKED_CAP_EXCLUDED (`datasets/schemas/manifest-schema.md`, `execution`); or the number of sidecar records with `trackedCapExcluded` false differs from `execution.accounting.ok_recorded`; or the number with `trackedCapExcluded` true differs from `execution.accounting.tracked_cap_excluded` |
| R-5 | In a REAL run, an indexed claim's DOI is not in A. K-3c (a) admits claims for the 29 anchor DOIs only. A SYNTHETIC run is not refused under R-5 |
| R-6 | In a REAL run that is the key-counting run `k(d)` (§2.1), the indexed listing's DOI d has no DBLP WORK subject in that run. Evaluated in `k(d)` only; another run never refuses on it |
| R-7 | Any identity of §9.3 fails |
| R-8 | Any upstream gate refuses; or a figure labelled REAL comes from a run whose evidence class is SYNTHETIC |

A refusal is reported by rule number only, with no per-iD content.

## 4. J03: index eligibility

**4.1 Eligible.** An ORCID claim c is **index-eligible** when all of these hold:
- **E-1.** c is a line of the `claims` output of the bound ORCID J02 run, read through its gate, and decodes strictly as `orcid-work-claim-v1`. Decoding re-applies every contract rule.
- **E-2.** c's provenance names source type ORCID, the bound run's snapshot and RunId, and `policyVersion` `orcid-works-slice-v1`. Otherwise the run fails for integrity; this is never an exclusion.
- **E-3.** `c.visibility` is `public`. It is the only admissible value, so any other value cannot decode and is an integrity failure.
- **E-4.** `c.doiStatus` is ONE: exactly one distinct normalized DOI among the work-summary-level external IDs of type exactly `doi` with relationship exactly `self`, and no malformed `self` DOI (D-9 rule 2; listing-v1 §4.2 to §4.4 and §5.1).
- **E-5.** `c.joinableDoi` is defined: the DOI does not carry `OrcidRedaction.DoiPrefix`.
- **E-6.** The indexed value is `c.joinableDoi` as stored, which must be a fixed point of the normalization (ruling K1). Anything else is an integrity failure and is never re-normalized.

"Eligible" means **listed as own DOI** (listing-v1 §4.3 relationship class `OWN`; §6.1 class 2), restricted to one unambiguous own DOI. It is a provider-stated listing. Each index-eligible claim is written by J03 as one `orcid-doi-index-v1` record in the named output `orcid-doi-index`. It is never written as an `exact-identifier-observation-v1`.

**4.2 Not indexed, always counted.** Each case is counted by J03 over the published claims it reads.

| `doiStatus` | Condition | Category (§7) | J02 cross-check |
|---|---|---|---|
| NONE | no valid and no malformed `self` DOI | C-N | `DOI_STATUS_NONE` |
| MALFORMED | at least one `self` DOI entry absent or not normalizing, and at most one distinct valid value | C-M | `DOI_STATUS_MALFORMED` |
| CONFLICT | two or more distinct normalized `self` DOIs; none is chosen | C-C | `DOI_STATUS_CONFLICT` |
| ONE, redacted | the DOI carries `OrcidRedaction.DoiPrefix` | C-R | `REDACTED_DOI` |

- A DOI-typed ID in any relationship other than exactly `self` is never indexed. `nonSelfDoiCount` is a count only. Group-level IDs are never read.
- **Stricter than listing-v1.** A summary that lists the anchor as `self` next to a second distinct `self` DOI, or next to a malformed `self` value, is `LISTED_AS_OWN_DOI` under listing-v1 §6.1. Here it is CONFLICT or MALFORMED: it is not indexed, and its pair is `PAIR_LISTING_UNDETERMINED` (§9.1). It is never reported as not listed (`phase-4k/06` §8, finding 8; OJ-3).

**4.3 No `orcid` observation.** J03 emits no `orcid`-namespace observation from an ORCID claim. The holder iD is not an index key (§6, OJ-1). Record 21 R-4 supersedes the wording "and the holder iD" in record `19` §5 item 1, in agreement with order `20`: "index eligible claims by normalized DOI".

## 5. J04: the ORCID attachment

**5.1 Definitions,** per identifier run and DOI key d:
- `W_s(d)`, for s in {DBLP, CROSSREF, OPENALEX}: the distinct WORK subjects of source s with a J03 `doi` observation of d in that run. It is defined only when s is bound in the run.
- `L(d)`: the index-eligible ORCID claims with DOI d, the **ORCID listings of d**. Each keeps its own provenance.
- **The ORCID attachment** of d in a run holds d and `L(d)`, plus exactly one of:
  - when the run has a J04 group for d (two or more distinct subjects): that group's `eig1` `groupId`;
  - when exactly one subject in the run carries d: that subject's J03 observation ID (`observationId`). One subject can carry d at two or more paths, which gives two or more `eio1` observation IDs. The attachment then carries **the least `observationId` in UnsignedUtf8 order**. Every one of them names the same subject, so the least is enough to reach `W_s(d)`, and the choice is deterministic;
  - **nothing**, when no subject in the run carries d (the J-4 case). The attachment then holds d and `L(d)` only, with an empty subject list. It is never given a group ID or an observation ID, and never invents a subject.

  J04 writes the attachment as `orcid-doi-listing-v1` records in the named output `orcid-doi-listings` (record 21 R-1). The record form is `hadoop-engineer`'s. This policy requires only that the record lets the report determine, for each listing:
  - which of the three cases holds;
  - the `groupId` or `observationId` that case names;
  - through that group or observation, the subjects of each source, and so `W_s(d)`.

  The key value d appears only inside run outputs, never in tracked files (§11).

**5.2 What a member states** (normative wording): "The public ORCID works list of the holder of this listing, retrieved on <date>, contained a work summary whose own DOI (work-summary-level, type `doi`, relationship `self`) equals d under `source-identifier-normalization-v1`. The provider-stated source kind is <kind>, and the assertion-origin kind is <kind> (IMPLIED where it applies)."

**5.3 May be inferred** when `L(d)` and `W_DBLP(d)` are both non-empty in `k(d)`:
- the holder's public list and the DBLP work carry the same normalized DOI: a **DOI-joined listing**;
- the listing's provider-stated source and assertion-origin kinds;
- the `year` classes of §8.

**5.4 Never inferred** (§12):
- that the holder authored this or any work;
- that the holder is any DBLP, Crossref or OpenAlex author or mention, or at which position;
- that the ORCID summary and the DBLP work are the same work;
- that any DBLP, Crossref or OpenAlex ORCID assertion is verified, confirmed, authenticated or independently corroborated. The cohort was selected from those assertions (listing-v1 §1: circular). A CLIENT-kind listing may originate from the Crossref deposit (listing-v1 §7.3), so it is not independent of Crossref;
- non-authorship or conflict from an absence;
- any match, score, confidence, rank, cluster or researcher.

**5.5 Structural rules.**
- **J-1.** A listing is never an exact-identifier group member or conflict subject. No conflict family (`KEY_ON_MULTIPLE_RECORDS_OF_ONE_SNAPSHOT`, `KEY_ON_MULTIPLE_SUBJECTS_OF_ONE_RECORD`, `MULTIPLE_VALUES_ON_SUBJECT`) applies to listings. Two holders listing one DOI is expected, and is not a structural inconsistency.
- **J-2. Multi-holder key:** two or more distinct holders in `L(d)`. Reported by key and as a count, in `k(d)`. Nothing is resolved and no winner is chosen.
- **J-3. Repeat listing:** one holder with two or more claims in `L(d)`. All are kept and counted, never merged or ranked (listing-v1 §6.3). The pair counts once.
- **J-4. Unjoined listing:** `L(d)` is non-empty and no subject in the run carries d. In `k(d)` of a REAL run this is refusal R-6. In any other real run, and in a SYNTHETIC run, it is reported per run and never refuses.
- **J-5.** A J04 conflict on d, or a 4H J5 condition on d, is reported beside the attachment. A listing never resolves, adds or removes one, and never excludes a work.
- **J-6. Provenance in run outputs.** Every attachment record carries, for each member, the stored source, snapshot, recordId, RunId and policy. For ORCID this is (ORCID, J02 snapshot, holder, J02 RunId, `orcid-works-slice-v1`) plus `putCodeOrdinal`. For the other sources it is their observation's SourceRef, origin RunId and origin policy. Each record also carries the identifier RunId and this label. These records stay in run trees under ignored `target/`. §11 limits what tracked files may carry.

## 6. Researcher-ID rules

- **I-1. No researcher ID is minted, proposed or reserved.**
  - No `researcher-v1`, `match-decision-v1`, MatchCandidate or coauthor-edge record is written.
  - Authorship `researcherId`, `resolution` and `confidence` stay null, meaning "not evaluated".
  - Sources: listing-v1 §1; C-ER P1 to P3 (`next-slice-4i/02` §4); `next-slice-4k/01` §3.3 and §3.4; the `OrcidWorkClaim` contract docs; record 21 R-4.
- **I-2. The holder iD is provenance only** (record 21 R-4).
  - It is the claim key and the SourceRef `recordId`.
  - It is not indexed in namespace `orcid`.
  - It is not compared with any DBLP, Crossref or OpenAlex ORCID value by J03, J04 or the report.
  - It is not written to any record of another source.
  - Pair accounting (§9) uses the frozen pair set P from `orcid-anchor-pairs-v1`, and states only whether (holder, d) in P is listed. It never states a mention or author position.
- **I-3. No DBLP-person-to-iD attachment.**
  - No mention, author position, person record or name is linked to the holder iD, and no T3 assertion becomes identity (`next-slice-4k/01` §3.4 item 4).
  - `SourceType.Orcid` keeps no work namespace.
  - Any such attachment is a Phase 5 decision, needing a new label, an `entity-resolution-engineer` consult and the human. D1 is unruled.

## 7. Reporting categories

Each category is reported on its own. None is summed into another or merged into "not listed". A J02 cross-check states an equality only when J02 `DUPLICATE` = `CONFLICT` = 0, because J02's `DOI_STATUS_*` and `REDACTED_DOI` count the claims of every accepted record, published or not (`modules/hadoop/JOBS.md`, J02 ORCID counters and driver invariants).

| ID | Category | Definition | Unit | Source of truth | Cross-check |
|---|---|---|---|---|---|
| C-M | Malformed DOI | published claim with `doiStatus` MALFORMED | claim | J03 not-indexed MALFORMED count | J02 `DOI_STATUS_MALFORMED`, equal when J02 `DUPLICATE` = `CONFLICT` = 0 |
| C-C | Conflicting DOI | published claim with `doiStatus` CONFLICT | claim | J03 not-indexed CONFLICT count | J02 `DOI_STATUS_CONFLICT`, equal when J02 `DUPLICATE` = `CONFLICT` = 0. Never J02 `CONFLICT` or `CONFLICT_BUNDLES` (record bundles), never J04 conflicts |
| C-N | Missing DOI | published claim with `doiStatus` NONE, split into N-0 (`nonSelfDoiCount` = 0) and N-R (`nonSelfDoiCount` ≥ 1: DOI-typed IDs only in a non-`self` relationship). The split counts NONE claims only, and N-0 + N-R = C-N. It is separate from any count of all claims that have a non-`self` DOI, which can include ONE, MALFORMED and CONFLICT claims and is not a §7 category | claim | J03 not-indexed NONE count | J02 `DOI_STATUS_NONE`, equal when J02 `DUPLICATE` = `CONFLICT` = 0 |
| C-R | Non-anchor DOI | published claim, ONE, with a redacted DOI. A real DOI exists but is not admitted to Git; it is neither missing nor malformed | claim | J03 not-indexed REDACTED count | J02 `REDACTED_DOI`, equal when J02 `DUPLICATE` = `CONFLICT` = 0 |
| C-J | Observed, not published | tracked recorded iD whose projection line J02 refused, or that is in a bundle conflict (§9.1 state 3) | recorded iD | J02 `REJECTED`, Σ `REFUSED_*`, `CONFLICT_BUNDLES` | — |
| C-U | Unresolved acquisition | cohort iD with no observation: STOPPED or SKIPPED. In listing vocabulary, `NOT_RETRIEVED(<outcome>)` | cohort iD, and its pairs | the tracked manifest entry, `execution.records` and `execution.accounting` (record 21 R-9) | never a J02, J03 or J04 counter; never "not listed"; never "0 listings" |
| C-T | Retrieved, not tracked | cohort iD whose body was retrieved but excluded from the tracked projection by the cap (TRACKED_CAP_EXCLUDED; §9.1 state 2) | cohort iD, and its pairs | manifest `execution.accounting.tracked_cap_excluded`, with the sidecar `trackedCapExcluded` flags | never a J02, J03 or J04 counter |
| C-D | Observed, listing undetermined | §9.1 state 5 | pair | §9.1 | — |
| C-O | Observed, no anchor DOI listed as own | §9.1 state 6. UNRESOLVED, never CONFLICT; absence never indicates non-authorship | pair | §9.1, with exactly one qualifier from the sidecar | see below |
| C-X | Listing outside the counted pairs | an indexed listing by holder h of anchor DOI d' where (h, d') is not in P. It creates no pair and states nothing about h and d' | (holder, anchor DOI) | J04 attachments in `k(d')`, and P | — |

**C-O qualifiers,** from the sidecar record of h:
- `EMPTY_WORKS_LIST`: `keptGroupCount` = 0 and `nonAnchorGroupCount` = 0. This is "empty works list, unresolved" (`phase-4k/12`).
- `NO_ANCHOR_GROUP`: `keptGroupCount` = 0 and `nonAnchorGroupCount` ≥ 1. J02 on the projection counts `EMPTY_WORKS_LIST` here, but the holder's list was not empty. That J02 counter is never reported as an empty holder list.
- `ANCHOR_GROUP_NOT_OWN`: `keptGroupCount` ≥ 1. An anchor touched a group, at some relationship or level, but no own-DOI claim carries the pair's DOI.

## 8. What a joined claim adds

**8.1 Terms.**
- **Additional source evidence:** a fact carried by an indexed listing that either attests something already present in its DOI key from one more provider statement, or describes the listing's own provenance, without supplying a bibliographic value the other sources lack. It comprises:
  - the listing itself (`LISTED`; its DOI repeats the key by construction);
  - a `year` class `REPEATED`;
  - the provider-stated `sourceKind` and effective assertion-origin kind.

  It is never independent corroboration.
- **Newly supplied bibliographic value:** a value of a bibliographic field carried by an indexed listing of d, where no DBLP, Crossref or OpenAlex subject carrying d in its counting run `c(d, s)` carries a value of that field. It is relative to the sources bound in the counting runs (§2.1): a source reported `SOURCE_NOT_IN_RUN` was not consulted. Under `orcid-work-claim-v1` only `year` can be one. It is reported only. It is never written to another source's record, a graph, or a temporal attribute.

**8.2 Fields of `orcid-work-claim-v1`.**

| Field | Role | Repeats or adds evidence | Can newly supply | Compared |
|---|---|---|---|---|
| `orcid` | holder; provenance | no | no | never (§6) |
| `putCodeOrdinal` | pointer within one J02 input | no | no | never |
| `doiStatus` | eligibility | — | — | category only (§7) |
| `doi` / `joinableDoi` | join key | `LISTED`; repeats the key by construction | no: a DOI that no other source in the run carries is unjoined (J-4) | equality is the join |
| `selfDoiDistinctCount`, `selfDoiMalformedCount`, `nonSelfDoiCount` | diagnostics | no | no | counts only |
| `externalIdTypes` | names of other own-ID types; no values | counted per type, as a description of the listing | no | never |
| `sourceKind`, `assertionOriginKind` | provider-stated provenance | yes: provenance DBLP does not record | no (not bibliographic) | never; never mapped to a client or organization |
| `visibility` | always `public` | no | no | never |
| `year` | bibliographic | `REPEATED` | `NEWLY_SUPPLIED` | §8.3 |
| `provenance` | provenance | carried | no | never |

**Not available:** title, work type, journal title, contributors, URL, and dates other than the year.
- The projection's title is a redaction token, `REDACTED-v1:title:<n>`: a per-record ordinal, not a title and not a `candidate-features-v1` title token. It is never compared.
- The projection keeps the work `type` verbatim, but J02 does not read it and the claim does not carry it.
- Comparing either needs a new claim schema version and a new label (OJ-9).

**8.3 Year classes,** per (indexed listing l of key d, source s). Each is evaluated in the counting run `c(d, s)` of §2.1, and nowhere else. `y_l` is `l.year`, and `y_w` is the stored `year` of the single subject w in `W_s(d)`. The stored year is the DBLP J01 `year`, the Crossref J02 `year` (taken from `issued` only), or the OpenAlex J02 `year`. Absent or null means absent.

The classes are matched in table order; the first that holds applies.

| Class | Holds when |
|---|---|
| `SOURCE_NOT_IN_RUN` | s is not bound in `c(d, s)`. Not consulted, so nothing is stated about whether s carries d. The name is fixed by record 21 R-2b; the working name `NOT_CONSULTED` maps to it |
| `NOT_JOINED` | s is bound in `c(d, s)` and `W_s(d)` is empty there |
| `AMBIGUOUS_KEY` | `W_s(d)` has two or more subjects. An abstention: no subject is chosen (OJ-5) |
| `REPEATED` | `y_l` and `y_w` present and equal |
| `DIFFERS` | `y_l` and `y_w` present and unequal |
| `ORCID_ONLY` | `y_l` present, `y_w` absent |
| `OTHER_ONLY` | `y_l` absent, `y_w` present |
| `BOTH_ABSENT` | both absent |

- **`NEWLY_SUPPLIED`**, per listing l of d. It holds when:
  - `y_l` is present;
  - for at least one source s, s is bound in `c(d, s)` and `W_s(d)` there is non-empty;
  - every subject in every such `W_s(d)` has an absent year.

  It is relative to the sources bound in the counting runs (OJ-6).
- **`ORCID_INTERNAL_DIFFERS`**, per key and holder, in `k(d)`: two listings of one holder on d carry different present years. Counted; nothing is chosen.
- **A `DIFFERS` is a measured difference of stored values.** The ORCID year is the holder list's `publication-date` year, and an online year and a print year can differ. It is never a CONFLICT and never a correction:
  - no source is preferred;
  - nothing is written back;
  - it creates or removes no J04 conflict;
  - it excludes no work (OJ-2).
- When a listing's kind is CLIENT, its `REPEATED` with Crossref is not independent agreement (listing-v1 §7.3).

## 9. Pairs and coverage

**9.1 Pair partition.** P is the set of eligible (holder iD, anchor DOI) pairs of the frozen cohort under `orcid-anchor-pairs-v1`. A holder h is matched to its batch record by §2.2. Each pair (h, d) gets exactly one state; the first match wins.

| # | State | Holds when | Status |
|---|---|---|---|
| 1 | `PAIR_NOT_RETRIEVED(<outcome>)` | h's record ordinal is the manifest's `execution.records.stopped` record, or lies in its `skipped` range. `<outcome>` is the stop outcome or the skip reason | UNRESOLVED, no observation |
| 2 | `PAIR_RETRIEVED_NOT_TRACKED` | h's record ordinal is in `execution.records.ok_recorded` and its sidecar record has `trackedCapExcluded` true: the body was retrieved but excluded from the tracked projection by the cap. `ok_recorded` lists every recorded record, cap-excluded ones included, and the manifest has no separate ordinal list for TRACKED_CAP_EXCLUDED, so the sidecar flag separates them. In this batch `execution.accounting.tracked_cap_excluded` is 0, so the state is empty. R-4 holds the counts and the flags equal | UNRESOLVED in Git |
| 3 | `PAIR_OBSERVED_NOT_PUBLISHED` | h's tracked projection line produced no published J02 record: J02 refused it, or it is in a bundle conflict. **How derived:** with one J02 input line, as in the real run, the state holds exactly when J02 `REJECTED` + `CONFLICT_BUNDLES` = 1, and then `PUBLISHED_RECORDS` = 0. With more lines, the state holds when J02 has no `stats` record line for h (h's line was refused), **or** h's `stats` record line has `conflict` true (a bundle conflict: J02 writes one `stats` line per holder group, and a conflicted holder's line carries `"conflict": true`; `SourceNormalizeJob.scala`, `JOBS.md` J02 ORCID outputs). This is decided in memory and never printed | UNRESOLVED |
| 4 | `PAIR_LISTED_AS_OWN_DOI` | some indexed claim of h has DOI d (in `k(d)`) | provider-stated listing |
| 5 | `PAIR_LISTING_UNDETERMINED` | some published claim of h is MALFORMED or CONFLICT | UNRESOLVED |
| 6 | `PAIR_NOT_LISTED_AS_OWN` | otherwise, with one C-O qualifier | UNRESOLVED, never CONFLICT |

The states are distinct from the listing-v1 classes. State 6 does not decide whether d appears as a related DOI.

**9.2 Figures.** Every figure is "k of n". There are no percentages (n ≤ 20; `next-slice-4k/01` §3.6), no pooling into a rate, and each figure carries the label "by construction; not coverage of DBLP by ORCID". "In `k(d)`" and "in `c(d, s)`" refer to §2.1.

| ID | Figure | Unit | Numerator | Denominator | Source |
|---|---|---|---|---|---|
| F-1 | DOI-bearing DBLP anchor works | DBLP `workId` | anchor works | 42 accepted S1 ∪ S2 works | numerator and denominator: the tracked selector's verified figures `anchor_works` and `accepted_works` (`datasets/scripts/select_orcid_anchor_cohort.py`, which refuses on any mismatch; `phase-4g/38` D9, D10); also the sidecar `anchorDoiCount`, `anchorDoiListSha256` |
| F-2 | Anchor DOIs | normalized DOI (count only) | anchor DOIs | — | as F-1; 1:1 with F-1 |
| F-3 | Cohort iDs | iD | cohort | 14 eligible (K-3e (i) excludes 2) | denominator: the tracked selector's verified figure `eligible` (`datasets/scripts/select_orcid_anchor_cohort.py`, which refuses on any mismatch); numerator: the selector's cohort size and the manifest `n` |
| F-4 | Eligible pairs | (iD, anchor DOI) | \|P\| | — | `orcid-anchor-pairs-v1`, with the pair-DOI count out of 29 and pairs per iD |
| F-5 | Attempted requests | request (1 GET per iD) | `attempted` | F-3 | manifest |
| F-6 | Recorded iDs | iD | `ok_recorded` | F-3; also out of F-5 | manifest |
| F-7 | Stopped iDs | iD | `stopped`, with its outcome | F-3 | manifest |
| F-8 | Skipped iDs | iD | `skipped`, with its reason | F-3 | manifest |
| F-9 | Cap-excluded iDs | iD | `tracked_cap_excluded` | F-3 | manifest; sidecar flags (R-4) |
| F-10 | Unresolved-acquisition pairs | pair | pairs in state 1, by outcome | F-4 | §9.1 |
| F-11 | Projection records | record | sidecar records with `trackedCapExcluded` false; J02 `INPUT` | F-6 | sidecar; J02 |
| F-12 | J02 claims | claim | `CLAIMS`; `PUBLISHED_CLAIMS` | — | J02 |
| F-13 | Claims by DOI status | claim | ONE (non-redacted), C-N (N-0, N-R), C-M, C-C, C-R | F-12 published | J03, per run (J02 cross-check, §7) |
| F-14 | Index-eligible claims | claim | indexed | F-12 published | J03, per run |
| F-15 | ORCID listing keys | DOI key (count only) | keys with non-empty `L(d)` | — | J04, each key in `k(d)` |
| F-16 | Anchor DOIs with at least one listing | anchor DOI (count only) | keys in A | F-2 | J04, each key in `k(d)` |
| F-17 | DBLP anchor works with a DOI-joined listing | DBLP `workId` | works | F-1 | J04, each key in `k(d)` |
| F-18 | Pair states | pair | each §9.1 state | F-4 | §9.1 |
| F-19 | Listed pairs among observed pairs | pair | state 4 | pairs of the F-11 records' holders | §9.1 |
| F-20 | Listings outside the counted pairs | (holder, anchor DOI) | C-X | — | J04 in `k(d')`, and P |
| F-21 | Multi-holder keys; repeat listings | key; claim | J-2; J-3 | — | J04, in `k(d)` |
| F-22 | Year classes, per source | (listing, source) | each §8.3 class | F-14 | §8.3, in `c(d, s)` |
| F-23 | Newly supplied years | listing | `NEWLY_SUPPLIED` | F-14 | §8.3, over the counting runs |
| F-24 | Provenance kinds | listing | two tables: `sourceKind` × the stated `assertionOriginKind` (IMPLIED included); and `sourceKind` × the effective assertion-origin kind, given by the contract's rule `OrcidAssertionOriginKind.effective` (the source's kind when IMPLIED) | F-14 | claims, each listing once, in `k(d)` |
| F-25 | Retained groups of recorded iDs | work group | `keptGroupCount` | `keptGroupCount` + `nonAnchorGroupCount` | sidecar |
| F-26 | Retained work summaries | work summary | as recorded in `phase-4k/19` §4 | as recorded | **PRIVATE-DERIVED**: cited as recorded, never recomputed, not replayable after deletion (OJ-8; record 21 R-9) |

A per-tier breakdown of F-18 (T1, T2, T3-B, T3-B2) with raw holder iDs, which K-3c (a) would admit, is **NOT USED in 4K** (record 21 R-8).

**9.3 Identities** (a failure is R-7, never adjusted):
- F-3 = F-6 + F-9 + F-7 + F-8.
- F-5 = F-6 + F-9 + F-7.
- F-4 = Σ of the F-18 states.
- State 1 = F-10 = the pairs of the F-7 and F-8 iDs. State 2 = the pairs of the F-9 iDs. So states 1 + 2 = the pairs of the F-7, F-8 and F-9 iDs.
- States 3 + 4 + 5 + 6 = the pairs of the F-11 records' holders.
- The full set of sidecar record ordinals equals `execution.records.ok_recorded`. Of those records, the ones with `trackedCapExcluded` false number F-11 = F-6 = `execution.accounting.ok_recorded`, and the ones with it true number F-9 = `execution.accounting.tracked_cap_excluded`. So \|`execution.records.ok_recorded`\| = F-6 + F-9.
- In each real run, J03 ORCID claims read = J02 `PUBLISHED_CLAIMS` = F-14 + C-N + C-M + C-C + C-R.
- F-12, F-13 and F-14 are equal across the three real runs of §2.1.
- Σ over keys d of \|`L(d)`\|, each key taken once in `k(d)`, = F-14. In a REAL run, F-16 = F-15 (R-5).
- F-16 = F-17.
- For each source s, the §8.3 classes over all listings l of d, each evaluated in `c(d, s)`, sum to F-14.

## 10. SYNTHETIC

- **S-1.** A figure is REAL only when every upstream of the run that produced it is real, and the identifier run's derived evidence class is `REAL_SAMPLE_DERIVED`. The real upstreams are: the J02 ORCID run over the registered projection (`REAL_API_SAMPLE`), the DBLP J01 runs, and the Crossref and OpenAlex sample runs. Any SYNTHETIC upstream makes the run SYNTHETIC, by the existing derivation.
- **S-2.** SYNTHETIC cases appear only in a separate table titled "SYNTHETIC (spec cases; not data)". Each row is labelled SYNTHETIC and names its spec. They are never summed with a REAL figure, never compared as a rate against one, never used as a REAL denominator, and never appear in §9.2.
- **S-3. Synthetic values.**
  - iDs are checksum-valid, are none of the cohort or tracked-sample iDs, and are not the sentinel `OrcidRedaction.OtherIdSentinel`.
  - DOIs are none of the 29 anchor DOIs and are not under a real anchor's prefix. R-5 and R-6 do not apply to SYNTHETIC runs.
  - `OrcidRedaction.DoiPrefix` is used only in a case that tests exclusion.
- **S-4.** Each of these has at least one SYNTHETIC case:
  - every category of §7;
  - every state of §9.1;
  - every class of §8.3, `SOURCE_NOT_IN_RUN` included;
  - `NEWLY_SUPPLIED` and `ORCID_INTERNAL_DIFFERS`;
  - J-2, J-3 and J-4, with J-4 including the attachment that has no group and no subject.

  A case the real data does not exercise is reported as "exercised on SYNTHETIC only".

## 11. Output and Git

- **New tracked files carry no raw iD and no DOI string** (record 21 R-8). This holds for every file this slice adds to Git, including policies, specs, expected-value files, coverage tables, gate files and agent-run records.
- **Never in tracked output, because each embeds a DOI or the holder** (record 21 R-8a):
  - a J04 key value, or any `normalizedValue`;
  - a Crossref work ID or subject ID, which has the form `crossref:<normalized DOI>`;
  - the SourceRef `recordId` of a Crossref or ORCID member;
  - the ORCID holder iD in any field.
- **Allowed references in tracked output:**
  - `eig1` group IDs;
  - DBLP and OpenAlex work IDs;
  - hashes, such as SHA-256 values of files or of records, and hash-form IDs such as J03 `eio1` observation IDs;
  - ordinals: `recordOrdinal`, `putCodeOrdinal`, the claim index in `orcid-work-claims.expected.json`, and pair or key ordinals in a frozen order;
  - RunIds.
- **References to the claim.** New tracked files refer to the listing by:
  - the path, SHA-256 and pin of `orcid-work-claims.expected.json`, and the claim index;
  - the projection path, `recordOrdinal` and `putCodeOrdinal`;
  - the J02 RunId;
  - the `eig1` group ID of its key when one exists. A key with one subject is referred to by that subject's DBLP or OpenAlex work ID when the subject is one of those. Every other key, including a Crossref-only key and the J-4 attachment with no subject, is referred to by an ordinal or a hash only.
- **Existing K-3c (a) evidence is unchanged.** The registered projection, its sidecar and the normalized anchor claims stay as tracked. K-3c (a) would also admit per-tier and per-work coverage tables with the raw holder iD; 4K does **NOT USE** that option, so no new retention permission is needed.
- Run trees, including every `orcid-doi-index` and `orcid-doi-listings` record (J-6), stay under ignored `target/`. Gate files hold counts, MATCH lines and hashes only.
- Report content in tracked files is classes, non-text scalars (`year`, counts) and the allowed references above only.
- **Never in Git:**
  - non-anchor DOIs;
  - titles, names, source names, URLs and client IDs;
  - put-code values;
  - any value from a private run except F-26 as already recorded.

## 12. Never claim; vocabulary

Everything in listing-v1 §11 applies. In addition, no output or report calls a listing or attachment:
- "matched", "linked", "attributed", "confirmed" or "verified";
- "the same author" or "the same work";
- a researcher.

The wording is: "provider-stated listing", "DOI-joined listing", "listed as own DOI", "additional source evidence", "newly supplied value", "differs", "not consulted" and "UNRESOLVED".

## 13. Source map

| Rule | Section | Source |
|---|---|---|
| Purpose, K-3b; K-3c (a) scope | §1, §3 R-5, §11 | `phase-4k/00`, `01`; `next-slice-4k/06` C-1, `09` F-2 |
| Hadoop-local records `orcid-doi-index-v1`, `orcid-doi-listing-v1`; C5 records unchanged; only J03 `INPUT` and `ACCEPTED` change, and only in runs with an ORCID upstream; what the attachment must let the report determine | §0, §4.1, §5.1 | record 21 R-1, R-5, R-5a; 4K-J34-ER-W2 addendum A-1, A-6 |
| Snapshot labels | §2.1 | `dblp-crossref-field-comparison-v1` §2.1 (4H); JOBS.md J02 ORCID; 4K-J34-ER-W2 addendum A-4 |
| Role `ORCID_CLAIMS`; R5 kept; at most three upstreams; three real runs | §2.1 | record 21 R-2, R-1a |
| Counting runs `c(d, s)` and `k(d)`; R-6 in `k(d)` only; a source not bound is not consulted | §2.1, §3 R-6, §5.5 J-4, §8, §9 | record 21 R-2a |
| Record ordinal to cohort member | §2.2, §9.1 | `datasets/scripts/capture_orcid_anchor_batch.py:422` |
| TRACKED_CAP_EXCLUDED has a count and no ordinal list | §9.1 state 2, §3 R-4 | `datasets/schemas/manifest-schema.md` (`execution.records`, `execution.accounting`); `capture_orcid_anchor_batch.py` header (assigned by the projection) |
| Own DOI = `self`, work-summary level, exact `doi` | §4 | D-9 rule 2; listing-v1 §4.2 to §4.4; contract `OrcidDoiStatus` |
| Redacted DOIs excluded from J03/J04 | §4.2 | `next-slice-4k/06` C-1; `OrcidWorkClaim.joinableDoi` |
| MALFORMED reported apart from "not listed" | §4.2, §9.1 | `phase-4k/06` §8 finding 8 |
| CONFLICT reported separately; multi-iD keys resolve nothing | §5.5, §7 | `next-slice-4k/01` §3.5; record 21 R-3 |
| J02 cross-checks equal only when `DUPLICATE` = `CONFLICT` = 0 | §7 | `modules/hadoop/JOBS.md`, J02 ORCID counters and driver invariants |
| No identity, authorship or corroboration | §5, §12 | D-9 rule 6; listing-v1 §1, §7.3, §11 |
| Researcher-ID rules; holder iD not an index key | §4.3, §6 | listing-v1 §1; `next-slice-4i/02` §4 C-ER; `next-slice-4k/01` §3.3, §3.4; record 21 R-4 (supersedes record `19` §5 item 1 wording) |
| Empty works list unresolved | §7 C-O | `phase-4k/12`; JOBS.md J02 ORCID |
| Acquisition accounting outside J02; manifest is the source | §7 C-U, C-T | JOBS.md J02 ORCID, "Not acquisition accounting"; record 21 R-9 |
| Candidate boundary; blocking and features unchanged | §1 O-S3 | JOBS.md S3, S4; `blocking-key-v1` (J04 group citation) |
| k of n, no percentages | §9.2 | `next-slice-4k/01` §3.6; record 21 R-6 |
| Pair rule | §9.1 | `datasets/scripts/count_orcid_anchor_pairs.py`, `orcid-anchor-pairs-v1` |
| No raw iD or DOI string in new tracked files; forbidden and allowed references; per-tier raw-iD table not used | §9.2, §11 | record 21 R-8, R-8a |

## 14. Choices (for human confirmation at the handoff)

- **OJ-1.** The holder iD is not indexed as an `orcid` observation. Record 19 §5 and `next-slice-4k/01` §3.4 say "by DOI and iD". The reason: an `orcid` observation of the holder would form J04 `orcid` groups with DBLP mentions, which would be a DBLP-person-to-iD attachment and circular. Order `20` says "by normalized DOI". Adopted as record 21 R-4.
- **OJ-2.** A year disagreement is `DIFFERS`, not `CONFLICTING`, so it cannot merge with the DOI CONFLICT category or with J04 conflicts. `dblp-crossref-field-comparison-v1` keeps its own name.
- **OJ-3.** A MALFORMED or CONFLICT claim makes its holder's pair `PAIR_LISTING_UNDETERMINED`. This is stricter than listing-v1 class 2.
- **OJ-4.** Listings are attachments, not group members (O-S4, J-1; record 21 R-3).
- **OJ-5.** `AMBIGUOUS_KEY` abstains instead of choosing a subject.
- **OJ-6.** `NEWLY_SUPPLIED` is defined over every subject carrying d in its counting run, for the sources bound there (record 21 R-2a). A source not bound is not consulted.
- **OJ-7.** R-5 and R-6 refuse instead of excluding, in REAL runs only.
- **OJ-8.** F-26 is cited only as recorded.
- **OJ-9.** Title and type are not available. No `orcid-work-claim-v2` is proposed.
