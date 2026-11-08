# 4K J03/J04 ORCID: consults and orchestrator rulings (human order `20` item 2)

**Status.**
- This record holds the orchestrator's rulings under order `20`: "Resolve routine implementation choices within the existing contracts and ownership boundaries."
- None of the rulings changes graph semantics, retention, the candidate boundary or a `modules/core` contract.
- **Human review.** The human may review every ruling at the handoff. The alternatives that were not taken are listed with them.

This record contains no raw iD and no DOI string.

## 1. Consults (read-only, run in parallel)

| Work order | Agent | Main result |
|---|---|---|
| 4K-J34-HE-C1 | hadoop-engineer | The C5 records (`exact-identifier-observation-v1`, group and conflict) cannot carry an ORCID claim, for three reasons: ORCID has no work namespace (`WireEnums.scala:66-68`), the subject must be a work ID (`StableIds.scala:50-52`), and there are only two origin kinds (`ExactIdentifiers.scala:28-42`). Recommends two records local to `hadoop`, `orcid-doi-index-v1` and `orcid-doi-listing-v1`, plus a new upstream role `ORCID_CLAIMS` and new named outputs. The C5 outputs stay unchanged. With one run per role (R5) kept, there are three identifier runs, unioned at report level. The candidate binding already refuses an identifier run with three upstreams (`CandidatePipeline.scala:858-907`), so the boundary holds without a candidate-code change |
| 4K-J34-ER-C1 | entity-resolution-engineer | A new policy label is needed: `orcid-works-listing-v1` §1 bars J02 to J06 from consuming its output. Drafted `orcid-doi-listing-join-v1` covering: eligibility (E-1 to E-6); attachments that are never group members (J-1 to J-6); researcher-ID rules I-1 to I-3; categories C-M, C-C, C-N, C-R, C-J, C-U, C-D, C-O and C-X; year classes; the pair partition; figures F-1 to F-26 with their identities; SYNTHETIC rules; and choices OJ-1 to OJ-9. Correction to the premise: the claim has no title or type field, so **`year` is the only bibliographic field** that can repeat, differ or be newly supplied |
| 4K-J34-TE-C1 | test-engineer | An oracle in two layers. Layer A (membership, provenance, counters, coverage figures) is frozen from tracked inputs and the policy before the new code is read. The real entry-point runs track the one claim through J02, J03 and J04. Also: SYNTHETIC, gate and boundary cases; a coverage checker; and a reproducible reference to the claim, with no new raw copy. Tracked facts it observed (counts and booleans only): the claim's DOI is 1 of the 29 anchors; it is carried by DBLP S1 and the Crossref cohort, and not by S2 or the OpenAlex pilot; the claim year equals the DBLP and Crossref year; the pair count is 12 over 7 anchor DOIs. Its design assumed ORCID members inside C5 groups, which ruling R-1 replaces |

**Deviations reported by the consults:**
- test-engineer: one under-redacted probe printed a public Crossref work ID, which embeds a tracked anchor DOI, and a DBLP key into its transcript. Both are tracked public data, and no iD was printed.
- entity-resolution-engineer: one exploratory grep of the tracked manifest showed a raw iD from Phase 3I that is already in HEAD.

Neither deviation is repeated here. Nothing under `datasets/cache/` was listed or read by any consult.

## 2. Rulings

- **R-1. Record forms (HE D-A, ER ESC-1, TE D2).** Option (a): two internal records local to `hadoop`, `orcid-doi-index-v1` (J03) and `orcid-doi-listing-v1` (J04), with new named outputs `orcid-doi-index` and `orcid-doi-listings`. Owner: hadoop-engineer, with codecs in `modules/hadoop`.
  - **What stays unchanged:** no `modules/core` change, and therefore no change to `core` or `core212`. `exact-identifier-*-v1` and every C5 output and C5 counter stay byte-identical (ER O-S4).
  - **Precedents:** `identifier-reject-v1`, `identifier-attachment-v1`, `orcid-works-input-v1`, `orcid-claim-bundle-v1`.
  - **Not taken:** (b) a new core contract, and (c) re-versioning `exact-identifier-*-v1` or giving ORCID a work namespace. Option (c) would break the stated reason ORCID has no work namespace, and would change the group IDs that `blocking-key-v1` cites.
- **R-2. Topology (HE D-B, TE D1).** R5, one upstream run per role, is kept. ORCID enters as a new role, `ORCID_CLAIMS`, beside the DBLP role and the one `SOURCE_NORMALIZE` role. `identifier-run-completion-v1` keeps its field set, and only its accepted role values widen, as 4H widened `source`.
  - **Real runs:**

    | Run | Upstreams |
    |---|---|
    | IR-S1-CR-O | DBLP S1, Crossref cohort, ORCID |
    | IR-S2-CR-O | DBLP S2, Crossref cohort, ORCID |
    | IR-S2-OA-O | DBLP S2, OpenAlex pilot, ORCID |

  - **Classification.** Each listing is classified only in **its run**, meaning the run whose DBLP upstream holds the anchor work (ER §2). Other runs report it per run and never refuse on it.
  - **Not taken:** relaxing R5 so that one J04 holds all four sources. That would change a production boundary, and nothing in order `20` requires it.
- **R-3. Group semantics (TE D3, D4).** Settled by R-1 and ER J-1 (OJ-4).
  - Listings are attachments. They are never group members or conflict subjects, and the K family does not apply to them.
  - A key listed by several holders is reported under J-2; repeat listings by one holder are kept under J-3.
- **R-4. The holder iD (ER OJ-1).** It is provenance only: the claim key and the SourceRef `recordId`. No `orcid`-namespace observation is made from a holder.
  - This supersedes the wording "by `joinableDoi` and the holder iD" in record `19` §5 item 1, and agrees with order `20`: "index eligible claims by normalized DOI".
  - No researcher ID is minted (I-1), and no DBLP-person-to-iD attachment is made (I-3).
- **R-5. Counters (TE D5).** hadoop-engineer's names apply, with the invariants of the HE consult §2 and ER §9.3. `INPUT` = `INPUT_DBLP_WORKS` + `INPUT_SOURCE_ASSERTIONS` + `INPUT_ORCID_CLAIMS`.
- **R-6. Reporting (TE D6).** ER policy §7 to §9 governs:
  - the categories, kept separate;
  - "additional source evidence" against "newly supplied value";
  - the year classes, where a disagreement is `DIFFERS` and never a correction;
  - the pair states;
  - figures given as "k of n", with no percentages.
- **R-7. The 4H report (TE D7).** `LocalEnrichmentReport` refuses an identifier run that has an ORCID upstream, so the accepted 4H measurement cannot change silently.
- **R-8. Evidence and K-3c(a) (ER ESC-4, TE §1).** New tracked files carry **no raw iD and no DOI string**. They refer to the claim by:
  - path, SHA-256 and pin of `orcid-work-claims.expected.json`, and the claim index;
  - the projection path, `recordOrdinal` and `putCodeOrdinal`;
  - the J02 RunId.

  Run trees stay under ignored `target/`. Gate files hold counts, MATCH lines and hashes only. The optional per-tier table holding raw iDs is **not** used. So no new retention permission is needed.
- **R-9. Acquisition source of truth.** The tracked manifest entry (`execution.records`, `execution.accounting`) is the only source. The private batch record is never read; it is in the deletion scope of item 1. ER F-26 (retained work summaries) is cited as recorded in record `19` §4, and is marked PRIVATE-DERIVED and not replayable.
- **R-10. Not proposed, and no human decision is requested now.** The following stay excluded:
  - an ORCID year setting any work, graph or edge year (ER ESC-2);
  - any holder-to-mention or holder-to-person link, researcher ID, or candidate, blocking or feature use (ESC-3).

## 2a. Clarifications after the policy review (4K-J34-CR-1, REQUEST_CHANGES)

- **R-2a. The counting run per source.**
  - For an anchor work in S1, the counting run is IR-S1-CR-O, for every source.
  - For an anchor work in S2, it is IR-S2-CR-O for DBLP and Crossref, and IR-S2-OA-O for OpenAlex. **The DOI key is counted once, in IR-S2-CR-O.**
  - A source that is not bound in the counting run is reported as not consulted. It is never reported as "does not carry d".
- **R-1a. `identifier-run-completion-v1`.** `upstreams` widens from "one or two" to at most three, as well as gaining the new role value. hadoop-engineer owns this change.
- **R-8a. Tracked output never carries any of these, because each embeds the DOI or the holder:**
  - a J04 key value or `normalizedValue`;
  - a Crossref work or subject ID;
  - the SourceRef `recordId` of a Crossref or ORCID member.

  Allowed references are the `eig1` group ID, DBLP or OpenAlex work IDs, hashes, ordinals and RunIds.

- **R-5a. The J03 counter invariant is kept.**
  - `INPUT = ACCEPTED + REJECTED` still holds. An ORCID claim that decodes and passes the gate is accepted, never rejected, so in a run with an ORCID upstream J03 `INPUT` and `ACCEPTED` each rise by 1 per claim.
  - Every other C5 counter, J04 `INPUT` included, and every C5 output byte stay identical to the same run without ORCID, after RunId masking.
  - This corrects the orchestrator's shorter note to test-engineer, which said only that "`INPUT` changes".
- **R-2b. Name of the class for an unbound source.** It is `SOURCE_NOT_IN_RUN`, and the repaired policy fixes the name. The working name `NOT_CONSULTED` maps to it.

## 3. Sequence and owners

1. entity-resolution-engineer writes `modules/entity-resolution/policy/orcid-doi-listing-join-v1.md` from its consult draft, adjusted to R-1 to R-9. code-reviewer then reviews the policy.
2. test-engineer freezes Layer A from the policy, the contracts and the tracked inputs, **before reading any new J03/J04 code**, with a `--check` pin.
3. hadoop-engineer implements R-1, R-2, R-5 and R-7: the codecs, the gate branch, the mappers and reducers, the runner flags, a coverage producer on the test classpath, the specs and JOBS.md.
4. test-engineer adds the real entry-point, SYNTHETIC, gate, boundary and coverage-checker specs under `tests/**`. Owner repairs follow.
5. The integrated gates run, then a code-reviewer final review of the delta, then one handoff.

**Process rules.**
- G-1: sbt and the dataset suite never run concurrently; the orchestrator sequences the agents.
- The Scala boundary is untouched: `hadoop` and `tests/adversarial/hadoop` are Scala 3 on `core`, and `sparkAnalytics` and `core212` are not touched.
