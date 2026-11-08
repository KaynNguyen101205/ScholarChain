# Record 04: entity-resolution-engineer design scoping for obligations #3, #4 and #1–2 (work order 5A-ER-S1)

Stored by the orchestrator. The owner wrote no file. Work order: `03-er-design-scoping-order.txt`. **This is a proposal only; nothing in it is approved.** The report below is the owner's final report, verbatim.

---

This is a proposal only. Nothing in it is approved. It is read-only work: I wrote no file and ran no sbt. Baseline HEAD is `6a4182d921fed1d625607a66621ff443b14a51db` (verified). I did not open any J04, J05 or J06 record file. For runs I read only `run-manifest.json`, `candidate-run-completion.json`, `run-outcome.json` counters and the 4F k-run report. "Proposed" means a new label or contract that no one has approved.

**Build variants.** Every `modules/core` change below targets both `core` (Scala 3) and `core212` (Scala 2.12) from one shared source set. They must follow the existing shared-source rules (`GraphExport.scala:31-34`, `MatchCandidates.scala:27-29`): no Scala 3 `enum`, no given/using, no 2.13-only API. **No version-specific root is needed** for anything proposed here. Every change is pure value or contract code, and the Unicode 13.0 / JDK 17 condition of `blocking-key-v1.md:40` applies equally to both variants.

## A. Obligation #3: outline of policy `blocking-key-v2` (full text later, under a separate order)

**A.0 Blocking opportunity is not identity evidence.** A v2 key, like a v1 key, only says that two records are worth comparing (`blocking-key-v1.md:10`, `candidate-features-v1.md:10`).
- **Venue.** Venue-name agreement is a weak positive signal for WORK identity. It is useful only together with title, year and authors.
- **Venue disagreement is never negative evidence.** Causes include: DBLP abbreviations against provider full names; a Crossref series recorded instead of the book (`JOBS.md:738`, H-G3); preprint against published version.
- **Affiliation.** Affiliation agreement is a weak positive signal for MENTION identity. Disagreement is never negative evidence, because people move between institutions.
- No v2 key or feature alone may ever be enough for ACCEPT. That belongs to the Phase 5 scoring policy (D1) and is measured against the gold set.

**A.1 Source fields per source**

| Source | Venue (`work-v1.venueId` and its origin) | Provider venue ID | Affiliation | Readable by the candidate run today? |
|---|---|---|---|---|
| DBLP J01 | `article` uses `journal` (`venueIdFromJournalName`, tag `venue-journal`). `inproceedings`, `incollection` and `proceedings` use `booktitle` (`venueIdFromName`). `book`, `phdthesis` and `mastersthesis` have none (`JOBS.md:52-54`). Several raw values of the source element are rejected as `MULTIPLE_VENUES` (`JOBS.md:85`) | None extracted. The DBLP key prefix (for example `conf/x`) is a possible stream key, but this is **unverified** and not extracted | **None.** `DblpFieldAssembly.scala:252` passes `Vector.empty` for `affiliationsRaw`. DBLP `www` person records are `UNSUPPORTED_RECORD_TYPE` (`JOBS.md:46`) | Yes, `works` only (`JOBS.md:1151`) |
| OpenAlex J02 | Under `openalex-slice-v1`: always None (`JOBS.md:490`). Under `openalex-slice-v2`: `primary_location.source.display_name` gives `venueId = scv1:H(OPENALEX, folded name)` and `venueType` None (`JOBS.md:484`) | `S<digits>` in the venue's `externalIds`, v2 only (`JOBS.md:483`) | `raw_affiliation_strings` becomes `affiliationsRaw` (`JOBS.md:471`). `institutions[j].id` gives `MENTION_INSTITUTION` associations and `institution-v1` records. `ror` is asserted (`JOBS.md:473-474`) | `works` only, and only under `openalex-slice-v1` (`JOBS.md:1152`, `:1163`; `OpenAlexWorkAssembly.scala:131`). It reads no associations or institutions |
| Crossref J02 | First non-blank `container-title` gives `scv1:H(CROSSREF, folded)` (`JOBS.md:704`). On all 5 observed multi-member records this is the series, not the book (`JOBS.md:738`) | None. ISSN and ISBN are counted losses | `author[i].affiliation` names become `affiliationsRaw`. ROR handling is DEFENSIVE only (`JOBS.md:714`) | **No.** The candidate run refuses Crossref (`JOBS.md:733`) |
| ORCID | Works claims only | — | Employment was **not acquired**. Person and activities-summary keys are refused as forbidden (`JOBS.md:789`) | No |

**A.2 Rules to specify**
- **Applicability: the venue family `WV` (WORK, proposed).**
  - The key is built from the **folded venue name text** carried on the side. It is never built from `venueId`.
  - `venueId` hashes the source into its preimage (`StableIds.scala:21-22`, `:339-357`), so two IDs from different sources can never be equal.
  - Proposed ladder: L0 `WV|VS|Y`, L1 `WVA|VS|Y|FF-or-_`, L2 `WVAT|VS|Y|FF-or-_|s1-or-_`. `VS` is the first ≤3 significant venue tokens under BK §2 and §4, plus a venue stoplist that is a policy constant (POLICY CHOICE; for example `proceedings`, `conference`, `international`, `journal`).
  - The year is **required at L0**, so a venue alone never forms a block. At k=2000 one DBLP venue holds 2,001 works, and 2 venues hold more than 1,024 (`phase-4f/gates/krun-2000-final/report.txt`, "venueGroups"; `phase-4f/46:33-36`).
- **Applicability: the affiliation family `RA` (MENTION, proposed).**
  - Proposed key: `RA|ns|family|i1-or-_|value`, built from provider institution IDs (`openalex-institution`, `ror`) with a trailing value, as in RW.
  - Name-derived affiliation keys from raw strings are **deferred** to a later label (narrowest reading).
- **Missing values.** A side with no venue name gets `NO_KEY` for WV. It still enters every v1 family. Features read `MISSING_LEFT`, `MISSING_RIGHT` or `MISSING_BOTH`, never 0 or "different".
- **One-sided evidence.** No WV or RA pair forms through that family. The pair can still form through the v1 families. Absence never removes, suppresses or ranks a candidate (P3, `blocking-key-v1.md:315`).
- **Conflicting values.**
  - Within one record, a venue conflict cannot occur: `venueId` is an Option, DBLP rejects `MULTIPLE_VENUES`, and Crossref keeps the first member and counts the rest.
  - Across sources, a name difference is **not** a conflict outcome. No J04-style venue conflict family exists.
  - Affiliations are multi-valued: one key per value, bounded by `maxKeysPerSubject` (`TOO_MANY_KEYS`).
- **Namespaces (R15 F10).**
  - A name-derived venue key (`WV`) is the only venue key that can form a cross-source pair.
  - A provider venue ID (OpenAlex `S…`) is within-source only, and P1 forbids within-source pairs (`blocking-key-v1.md:313`). So it is **not emitted** in v2 (narrowest reading).
  - The `scv1` venueId under `openalex-slice-v2` is a hash of the folded name. Two distinct `S…` sources with one folded display name share one venueId. So v2 never reads venueId as an identity.
  - The features are named for **name agreement** (`venue.nameTokenInter`, `venue.nameTokenUnion`, `venue.nameEqual`), never "same venue".
- **Bounds.** No new configuration value. Reuse the oversize and ladder rules of BK §12 (`blocking-key-v1.md:285-301`), plus `maxKeysPerSubject` and `maxKeyBytes`. The run records them as today.
- **How v2 sits beside the unchanged v1 families.**
  - v2 keeps the seven v1 families with **identical key texts** and adds WV and RA.
  - The label is an input to `cbk1` (`StableIds.scala:612-645`) and `mc1` (`:653-700`). So every block ID and candidate ID differs under v2, even where key texts agree.
  - "v1 preserved" therefore means two things: (1) v1 can still be produced, **byte-identical**, by an explicit label, following the `openalex-slice` v1/v2 precedent (`JOBS.md:368`); (2) the v1-family key texts under v2 are equal to those under v1.
  - **Gold labels and blind packets must be keyed by the semantic pair** (kind, leftId, rightId, both snapshots), not by `mc1`, so that they survive a label change.
- **Companion labels needed.**
  - `candidate-side-v1` carries no venue or affiliation (`MatchCandidates.scala:1875-1888`).
  - The side schema is bound into both labels (`BlockingPolicy.scala:132-136`; `candidate-features-v1.md:213`).
  - So v2 needs `candidate-side-v2` and `candidate-features-v2`. In v2, `venue.*` and `affiliation.institutionInter` become computable, with MISSING-by-side rules. The vocabulary check of CF §8 applies.
  - `BlockingPolicy.supported` (`:129`) gains the new label.
- **OpenAlex pin.**
  - The v2 chain must accept `openalex-slice-v2`.
  - The v1 chain stays pinned to `openalex-slice-v1` for frozen reproduction.
  - Citation defect: `JOBS.md:1163` and report `:344` cite "`candidate-features-v1` §17". That file has only §§1–11. The intended rule is §4 entry 17, `venue.equal` (`candidate-features-v1.md:170`, `:191`).
  - Preliminary reading for the pin review (not a ruling): v1 never reads `venueId` (`blocking-key-v1.md:34`, CF `:191`), so a v2 OpenAlex upstream would not change any v1 key or feature value. I still recommend keeping the v1 pin.
- **Policy text duty.** The v2 text folds in the 4C-ER-C1 §2 reading (`phase-4-closure/01:37`).

**A.3 What the current local inputs can and cannot demonstrate (manifests and counters only)**

| | Can demonstrate | Cannot demonstrate |
|---|---|---|
| **Venue** | OpenAlex pilot under v2: `VENUE_POPULATED` 5 of 5, `PUBLISHED_VENUES` 2 (report `:360`). A v2 local chain over S2 plus this pilot can exercise WV on at most 10 DBLP and 5 OpenAlex works. k=2000 shows the scale hazard: 423 venue groups, maximum 2,001 | Any WV key on the OpenAlex side in a **committed** candidate run: candidate-a is `openalex-slice-v1` (manifest `upstreams[SOURCE_NORMALIZE].policyVersion`), so every OpenAlex venueId there is None. Whether S2 booktitle abbreviations and OpenAlex display names ever share `VS`: J01 has no venue-presence counter, and that needs a J05 run. Crossref venue (4 NEW, 18 NOT_COMPARABLE, 6 BOTH_ABSENT, report `:394`) is outside the candidate run. k=2000 is REAL_RAW_EXTRACT and DBLP-only, and is refused as candidate input (`JOBS.md:42`; report `:511`, `:558`) |
| **Affiliation** | The OpenAlex pilot has 20 `MENTION_INSTITUTION` associations, 20 ROR assertions and 6 institutions over 19 mentions (counters of source run `run-4e…d02`). RA key and feature code can be tested on synthetic vectors | **Any real cross-source affiliation block.** DBLP mentions never carry affiliations (`DblpFieldAssembly.scala:252`), and P1 requires one DBLP side. The real pair yield of RA is **structurally 0** under the current pair scope. ORCID employment is absent |

The exit evidence for #3 should therefore report two things separately:
- **implementation:** the policy, the vectors, and a J05 v2 run that succeeds;
- **real-data coverage:** WV blocks with at least one DBLP and one OpenAlex member, and 0 for RA, with the structural reason.

**A.4 Work items per owner**
- **entity-resolution-engineer:** `modules/entity-resolution/policy/blocking-key-v2.md` and `candidate-features-v2.md`, as new files (v1 is untouched; its SHA `3699513d…` is pinned); the venue stoplist, the PC list, worked examples and the vocabulary check; the consult review of the domain and hadoop diffs; the pin-widening review for v2.
- **domain-engineer (both variants, shared source):** the `BlockingFamily` WV and RA ladders and the v2 key functions; `candidate-side-v2` (venue name text, institution IDs by namespace); `CandidateFeatures` v2; the `supported` allowlist; contract tests showing that the v1 functions and codecs are byte-identical.
- **hadoop-engineer:** a blocking-label run parameter, with v1 kept for reproduction; J05s also reads J01 `venues`, and J02 `venues`, `associations` and `institutions` under v2; the per-label OpenAlex pin; counters for the new families (check the 64-per-job budget: the J05 L0 catalog is already about 36 + 9); a local v2 chain (S2, OpenAlex v2 pilot, identifier run over both, candidate run), plus a v1 rerun byte-identical to candidate-a.
- **test-engineer (`tests/**`):** an independent Python reference for the v2 key texts and features under the Unicode 13.0 harness rule; adversarial cases: abbreviation against full name, series against book, a 2,001-work venue, one-sided venue, institutions above `maxKeysPerSubject`, an F10 folded-name collision of two `S…` IDs, `|` in a name-derived component, and v1 regression.
- **code-reviewer:** only after the ER consult review.

## B. Obligation #4: distinct authors

**B.1 Existing contracts and their limits**
- **`researcher-v1` (`SourceRecords.scala:417-428`).** The ID is `orcid:<iD>` when exactly one ORCID is present (basis `EXTERNAL_IDENTIFIER`). Otherwise it is `scr1:H(source, sourceAuthorId)` from an `AnchorKey` (basis `SOURCE_AUTHOR_KEY`). Two ORCIDs are rejected (`:498`), and an anchor equal to a name is rejected (`:543`). The ID grammar allows only `scr1:` or `orcid:` (`Ids.scala:161-173`). `IdentityBasis` has two members (`WireEnums.scala:264-273`). **A cluster with no anchor cannot be given an ID**, so a cluster of DBLP and OpenAlex mentions without ORCID or OpenAlex author ID has no `researcherId` under the current contracts.
- **`authorship-v1` (`SourceRecords.scala:592-598`, `:651`).** `researcherId` is present exactly when ACCEPTED. It has no decision pointer and no cluster pointer.
- **Anchor precedence.** ORCID then OpenAlex is still marked "A human is asked to confirm this order" (`Values.scala:93-97`).

**B.2 Clustering rule (proposed policy `researcher-resolution-v1`, ER)**
1. **Scope.** One resolution run binds exactly one decision run, one decision-policy version and its candidate run (with its DBLP, OpenAlex and identifier upstreams). Decisions from different runs or policy versions are never mixed.
2. **Graph.** The nodes are every mention in the bound J01 and J02 runs. The edges are ACCEPTED MENTION–MENTION decisions only. A shared anchor is an input to a decision (an EXACT_ID path), never an edge by itself.
3. **Duplicate links.** Decisions are canonicalized to `PairOrder`. Duplicates with the same outcome collapse (counted). Duplicates with **different** outcomes make the pair CONFLICT.
4. **Transitive closure.** Clusters are the connected components.
5. **Contradiction checks.** A component is **not minted** if any of these holds: a REJECTED or CONFLICT decision between two of its members; two members from one work at different positions (co-authors on one paper are distinct, which also covers the repeated-name slot of `phase-4j/12:128`); two distinct ORCID values; two distinct OpenAlex author IDs (POLICY CHOICE; human confirmation needed); more members than a configured cluster bound (`OVERSIZE_CLUSTER`). In each case every member becomes CONFLICT and a review-queue item cites the accepted path plus the contradicting fact. Edges are never removed automatically and the cluster is never split by heuristic. We abstain instead of merging.
6. **Mapping.** For each mention in a minted cluster, emit an ACCEPTED AuthorMention→Researcher decision (allowed today, `GraphRecords.scala:710`) and an `authorship` row with that `researcherId`.

**B.3 Stable ID derivation (reproducible, never from a name, no runId and no decisionId input)**
- Exactly one ORCID gives `orcid:<iD>` (existing; `StableIds.scala:101-103`). This needs the human decision E5 on whether a **source-asserted** ORCID may anchor. `orcid-doi-listing-join-v1` I-3 (`:201-204`) bars DBLP person-to-iD attachment without a new label, a consult and the human.
- Otherwise, exactly one OpenAlex author anchor gives `scr1:H(OPENALEX, A…)` (existing; `:110-112`).
- Otherwise, **proposed** `scc1:H(resolutionPolicyVersion, sorted distinct member mentionIds)`, with a new identity basis such as `RESOLVED_CLUSTER`. This is a domain-engineer contract change, `researcher-v2`, because a strict enum decoder cannot add a member under `researcher-v1`. Mention IDs are content-derived (`mnt1:H(workId, position, rawName)`), so the ID is reproducible across reruns. Any change in membership gives a new ID. No cross-run supersession in v1. The rule for choosing `displayName` (for example the least folded name under UnsignedUtf8) is part of the policy.

**B.4 Mention categories: an exclusive partition whose sum is the denominator**

| Category | Definition |
|---|---|
| `MAPPED` | The mention is in a minted cluster and has a `researcherId` |
| `CONFLICT` | The mention is in an unminted component (B.2 step 5), or in a pair with contradictory duplicates |
| `UNRESOLVED` | At least one published candidate, at least one UNRESOLVED decision (score band or LLM abstain), and no accepted edge |
| `COVERED_ALL_REJECTED` | Candidates exist and every decision is REJECTED. **Not** a singleton researcher: a REJECT says only "not that one" |
| `UNCOVERED(reason)` | No published candidate. Reasons: `NOT_IN_CANDIDATE_SCOPE` (the run was not bound to any candidate run, for example k=2000), `NO_CROSS_SOURCE_PARTNER`, `OVER_CAP`, `ALL_PARTNERS_WITHHELD` (from the J06b coverage counters) |

- A singleton researcher exists only when a mention is anchored and has an accepted EXACT_ID mention→researcher decision.
- Unlinked mentions are never counted as researchers.
- If an upper bound ("each unmapped mention is a distinct person") is reported at all, it goes in a separately labelled column and is never summed into "authors".

**B.5 Researcher-count table (proposed `researcher-count-v1`)**
- **Header:** snapshot set (DBLP snapshot, OpenAlex snapshot); the run IDs and completion SHA-256 of the DBLP, source, identifier, candidate, decision and resolution runs; the labels: blocking, features, decision policy, `researcher-resolution-v1`, the identity rule; the evidence class; the denominator: "`author-mention-v1` lines of the bound J01 + J02 runs; unit is the author slot".
- **Rows:** DBLP, OPENALEX and ALL.
- **Columns:** `mentions`; `mentionsSeen` (`SIDES_MENTION`); `mentionsWithPublishedCandidate`; `mentionsMappedAccepted`; `distinctResolvedResearchers` (in total, and by basis: EXTERNAL_IDENTIFIER, SOURCE_AUTHOR_KEY, RESOLVED_CLUSTER); the cluster-size histogram and the maximum; `mentionsConflict`, `mentionsUnresolved`, `mentionsCoveredAllRejected`; `mentionsUncovered` by reason; `unresolvedRate` = (UNRESOLVED + CONFLICT) / `mentionsWithPublishedCandidate`.
- **Invariants:** MAPPED + CONFLICT + UNRESOLVED + COVERED_ALL_REJECTED + UNCOVERED = `mentions`; decisions = published candidates.
- **Traceable membership:** a hash-listed `researcher-membership` file (mentionId, workId, position, researcherId, the decisionIds on the path). Every count is recomputable from it.

**B.6 The k=2000 units, verified**
- 12,027 works, 21,387 mentions and 32,287 mention pairs. Report `:452` and `:481`; `phase-4f/46-step5-runs-and-preservation.md:11-23`; counters in `phase-4f/gates/krun-2000-final/report.txt` (lines 10, 18, 21, 23, 48, 50), and PASS lines 190–194: J01 `INPUT` = `ACCEPTED` = `PUBLISHED_WORKS` 12,027; `MENTIONS` = `PUBLISHED_MENTIONS` 21,387; J08 `EMITTED_PAIR` = stats sum 32,287.
- Sub-units to keep intact: 2,779 zero-author works and 9,248 authored works (`46:28-31`); 4,469 solo teams; 4,630 mention slots with a DBLP-asserted ORCID (`AUTHOR_ORCID_ASSERTIONS`, unit mentions, `JOBS.md:135`).
- **Correction to the work order's wording:** the 32,287 are J08 `coauthor-pair-candidate-v1` **within-work coauthor pairs**, not ER match candidates. Phase 6 job 2 maps them onto researcher pairs and drops self-pairs.
- **Under the current policies the k=2000 table would be: MAPPED 0; distinct researchers 0; UNCOVERED(`NOT_IN_CANDIDATE_SCOPE`) 21,387.** The run is DBLP-only and REAL_RAW_EXTRACT; the candidate run refuses it, as the human ordered (report `:558`). P1 forbids DBLP–DBLP pairs. So HQ-2's "actual authors" needs decision E5.
- The committed candidate-a scope (counters): 44 mention sides: 25 DBLP and 19 OpenAlex; 38 with a candidate, 6 `NO_CROSS_SOURCE_PARTNER`; no decisions exist, so MAPPED is 0.

## C. Obligations #1–2: producer and consumer contract proposal

**C.1 What `match-decision-v1` (`GraphRecords.scala:586-617`) cannot represent**
1. **Candidate traceability.** There is no `candidateId`, `blockingPolicyVersion`, `featureSetVersion` or candidate-run binding.
2. **Pair order and duplicates.** No `PairOrder` rule exists, so (a,b) and (b,a) get two decisions with two IDs.
3. **Unstable decision IDs.** `md1` includes `runId` (`StableIds.scala:305-323`), so decision IDs change on every rerun. Gold labels, caches and clusters cannot key on them.
4. **Features.** `features: Map[String, Double]` (`:606`) cannot carry candidate-feature statuses (MISSING or NOT_APPLICABLE) or integer kinds, so abstention information is lost.
5. **Confidence.** `confidence: Double` is required for every outcome (`:609`, `:689`). That forces invented numbers for CONFLICT, UNRESOLVED and exact-ID outcomes, and there is no separate score or threshold-set version.
6. **Match path.** There is no match path (EXACT_ID, DETERMINISTIC_BIBLIOGRAPHIC, PROBABILISTIC, LLM_ADJUDICATED), which the per-path metrics need.
7. **LLM adjudication.** No adjudication input hash or cache key, and no raw adjudication outcome (accept, reject or abstain) separate from the final decision.
8. **Versions.** Scoring policy, threshold set and decision policy share one string, `policyVersion`.
9. **Conflict evidence.** No structured conflict evidence: which authoritative IDs disagreed, and the `exactGroupIds` and `exactConflictIds` relied on.
10. **Researcher clusters.** No cluster or membership record, and no mention→researcher mapping beyond `authorship-v1`, which has no decision pointer.
11. **Work-to-work links.** Work→Work decisions are allowed, but there is no work cluster or canonical cross-source work.
12. **Attachments.** Work→Topic and Mention→Institution are not matches: the kinds differ (`:710`). An attachment needs its own record.
13. **Provenance sources.** `provenance.sources` is not required to equal exactly {left source, right source}.

**Proposed producer outputs of one resolution run.** All are core contracts in both variants (domain-engineer), with ER owning the semantics:
- `match-decision-v2`: PairOrder; `md2:H(kind, leftId, rightId, both snapshots, decisionPolicyVersion, inputDigest)` with no runId (runId stays in provenance); `candidateId`; both labels; match path; optional score; threshold-set version; adjudication reference; typed features copied from the candidate;
- `researcher-v2`, with a `RESOLVED_CLUSTER` basis and `scc1:`;
- `researcher-membership-v1`;
- `work-link-v1`, for accepted cross-source work links;
- `resolution-run-completion-v1`: a hash-listed file set, the upstream bindings, the labels and the evidence class;
- `researcher-count-v1`.

**C.2 #1: the J09 `matchDecisions` binding and the reader invariants**
- **Binding.** J09 reads one DBLP pipeline run (as today) plus one committed resolution run, through a new gate. The resolution run's DBLP upstream must equal J09's DBLP upstream field by field: runId, snapshot, run-completion SHA, J01/J07/J08 job-completion SHAs, outcome SHA, manifest SHA. The comparison is **path-independent**: recorded manifests carry absolute `modules/hadoop/target/...` paths, while the committed copies live under `docs/...`. Files read: `researchers`, `researcher-membership`, and `match-decision-v2` (for provenance pointers only).
- **First committed binding.** DBLP run `run-4e000000000000000000000000000d01` (S2, `dblp-slice-v1`, REAL_RESERIALIZED), a full J01/J07/J08 run tracked under `docs/agent-runs/phase-04/phase-4e/raw/demo/dblp/`. Candidate run `run-4e000000000000000000000000000d0a` (candidate-a: `blocking-key-v1`, `candidate-features-v1`, `openalex-slice-v1`, 24 candidates). Then a resolution run that does not exist yet. Its evidence class REAL_SAMPLE_DERIVED is **not** in the J09 set (`GraphExport.scala:54-57`), so the set must expand.
- **Manifest.** Proposed `graph-export-manifest-v2`. The v1 pins cannot carry researchers: level MENTION only (`:42`), exactly four tables (`:118`), `matchDecisions` NONE (`:427`, `:538`, `:565`), source DBLP (`:465`), single upstream (`:915`), year partitions (`:129`). v2 has level RESEARCHER; adds `researchers` and `researcher-memberships` tables; has an upstream list; replaces `matchDecisions` with {resolution runId, resolution and decision labels, completion SHA}. v1 stays readable and byte-identical.
- **Reader invariants (Scala 2.12, `core212` only):** every ACCEPTED authorship has a `researcherId` that exists in `researchers`; every non-ACCEPTED authorship has a null `researcherId`, so unresolved mentions are preserved, never dropped or merged; each mention has at most one membership; membership mentions are a subset of the authorship mentions; member counts equal membership rows; `scc1` is recomputed from the members with `core212` StableIds; no researcher has two ORCIDs; counts equal `researcher-count-v1`; mention pairs stay mention rows, and self-pairs are counted for Phase 6 to drop.
- **Defect risk:** the mention-level check is a prefix denylist (`GraphExportReader.scala:100-101`: `orcid:`, `scr1:`, `md1:`, `ce1:`, `ge1:`). A new `scc1:` or `md2:` would pass as mention level unless the list is updated in the same change.

**C.3 #2: the path of record 02 row 24 (`02-row-dispositions.md:29-63`)**
1. **Human scope:** which tables, and whether they attach to DBLP works.
2. **ER attachment labels.** Topics: proposed `dblp-openalex-work-attachment-v1`. A topic attaches to a DBLP work only through an **ACCEPTED Work→Work `match-decision-v2`** plus the OpenAlex `WORK_TOPIC` association. That decision may use DOI agreement as evidence, but **a J04 DOI group alone authorizes nothing**. The order's example label `…-doi-attachment-v1` would suggest otherwise, so the attachment is named by its work link. Institutions: proposed `mention-institution-attachment-v1`. An institution attaches to a DBLP mention, and through it to that mention's researcher with the work's year, only through an ACCEPTED Mention→Mention link plus the `MENTION_INSTITUTION` association.
3. **domain-engineer:** an attachment record (for example `work-topic-attachment-v1`, `mention-institution-attachment-v1`) carrying the decisionId and association ID, plus a v2 manifest expansion in both variants.
4. **hadoop-engineer:** J09 input change.
5. **spark-engineer:** 2.12 reader.

The identity-free DBLP `venues` table needs no Phase 5 input and remains the first candidate (`02:61`). Evidence today: 14 topics, 6 institutions and 40 associations over 5 OpenAlex works. At most 5 DBLP works could receive topics.

## D. The remaining official Phase 5 deliverables (A:1213-1239)

| Deliverable | Owner | Contract needed | Smallest first slice |
|---|---|---|---|
| Versioned scoring | ER (policy `er-scoring-v1`), code per E1 | `match-decision-v2`; per-path rules | Exact-ID rules only (shared DOI or ORCID with no conflict leads to ACCEPT; disjoint ORCIDs lead to REJECT); everything else UNRESOLVED. Run on the 24 candidate-a candidates. No thresholds until gold labels exist |
| Accepted, rejected, unresolved and conflict outputs | ER, domain, executor per E1 | Four named outputs in `resolution-run-completion-v1` | One decision run whose outputs sum to 24 |
| Bounded LLM adjudication with abstention and cache keys | ER (policy and JSON schema), rag-engineer (`prompts/**`, client), domain (`H(inputHash, promptVersion, modelVersion, policyVersion)`), human (cost) | An adjudication record and a cache key | Schema, cache key and an offline stub that always ABSTAINs. No live call |
| Per-type and per-path metrics | ER (evaluator); test-engineer recomputes independently; `/home/namkhanh/phase5` for arithmetic only | `gold-label-v1` keyed by semantic pair, held out | Blind packet 01 (10 pairs) as counts only. The metrics need 200 or more |
| Threshold sensitivity | ER | Threshold-set version and sweep output | N/A until a probabilistic scorer exists |
| Error analysis (10 or more false positives and false negatives) | ER and human | Traceable card IDs | Template only |
| Review queue | ER (selection rule), orchestrator (packets), human (labels) | `review-queue-item-v1`, with no system outputs on blind items | Packet 01 (human lane) |

A leakage guard is also needed: a test-engineer test showing that no matcher path can read the gold location.

## E. Ownership gaps and human decisions, each with the smallest unblocking decision

1. **Where the decision and resolution runs execute.** Hadoop cannot depend on `entityResolution`, and ER cannot use the hadoop-local `PublicationGate`. *Smallest decision:* the scoring and cluster functions go in `modules/core` (domain-engineer), run as Hadoop jobs (hadoop-engineer). ER owns the policy and the evaluation tools in `modules/entity-resolution`.
2. **LLM adjudication path.** `prompts/**` and `modules/rag` are rag-engineer's, and ER cannot depend on rag. *Decision:* name the owner of the adjudication call path. The human gates any API cost or secret.
3. **Gold-label location** (for example `evaluation/gold/**`) has no owner in `docs/agents.md`. *Decision:* a factory-engineer constitutional diff that names a human-owned, held-out path.
4. **Location of the researcher-count output** (machine output, as against report text). *Decision:* name the producing owner (hadoop, per E1).
5. **Identity rule for DBLP-internal distinct authors** (needed for HQ-2). The options, narrowest first: (a) a DBLP-asserted ORCID as an anchor (up to 4,630 of 21,387 slots at k=2000), which needs I-3 relief; (b) DBLP's disambiguated name as a source author key, which conflicts with "a name is never an identity" (`SourceRecords.scala:543`, `Values.scala:130-137`) and is a constitutional matter; (c) widening P1 to within-DBLP pairs. *Smallest decision:* approve (a) only.
6. **OpenAlex author IDs.** Confirm the ORCID-then-OpenAlex precedence (`Values.scala:93-97`), and that two distinct OpenAlex author IDs in one cluster are CONFLICT.
7. **`scc1:` anchorless researcher IDs and `researcher-v2`.** *Decision:* yes or no. If no, anchorless clusters stay unmapped.
8. **Affiliation real-data yield.** It is 0 under P1. *Decision:* accept "implemented, structurally 0", or authorize Crossref or OpenAlex–OpenAlex pair scope (Crossref restricted-copy dispositions kept).
9. **REAL_RAW_EXTRACT refusal.** It is kept, so k=2000 cannot be a candidate input. Any k=2000 researcher table needs a reversal or option 5(a) through a non-candidate path.
10. **OpenAlex pin.** *Decision:* widen for v2 only; v1 stays pinned (A.2).

---

STATUS: COMPLETE (a read-only proposal; nothing approved)
OWNER: entity-resolution-engineer
WORK ORDER: 5A-ER-S1 (`docs/agent-runs/phase-05/phase-5a/03-er-design-scoping-order.txt`)
FILES CREATED: none
FILES MODIFIED: none
COMMANDS RUN: `git rev-parse HEAD` (observed `6a4182d9…`); read-only `sed`, `grep`, `cat`, `find`, `git ls-files` on policy, core, hadoop and spark sources, JOBS.md, the report, the closure records and the README; `python3 -I -B -c` reading the candidate-a, DBLP and source `run-manifest.json`, `candidate-run-completion.json` and `run-outcome.json` counters, and `phase-4f/gates/krun-2000-final/report.txt`. No sbt was run. No J04, J05 or J06 record file was opened.
TEST RESULTS: none (no tests run, per the order).
VALIDATION RESULTS: The k=2000 units were verified against counters: 12,027 / 21,387 / 32,287. Gold-set metrics are **not measurable**, because there are no decisions and no human labels: precision N/A, recall N/A, F1 N/A, unresolved rate N/A. Candidate coverage on candidate-a (counters) is 48 of 59 subjects (38 of 44 mentions, 10 of 15 works). That is not resolution coverage.
ASSUMPTIONS: The DBLP key prefix as a venue stream key is unverified. The venue stoplist is a proposed POLICY CHOICE. The yield of DBLP abbreviation against OpenAlex name is unknown until J05 runs.
RISKS: `mc1` and `cbk1` IDs change under v2, so gold labels must key on the semantic pair. The reader's prefix denylist would miss `scc1:` and `md2:`. The J05 counter budget. The citation defect "candidate-features-v1 §17" at `JOBS.md:1163` and report `:344`. Run binding by absolute path.
MANUAL ACTION REQUIRED: the human decisions E5–E10, and constitutional ownership for E1–E4.
BLOCKED-ON OWNER: none for this record. Implementation waits on consult 5A-ER-C1 and on E1, E3 and E5.
BLOCKED-ON EVIDENCE: n/a
NEXT GATE: orchestrator stores this as record 04 → human decisions (E) → ER authors `blocking-key-v2`, `candidate-features-v2` and `researcher-resolution-v1` under separate orders → domain, hadoop and test work → ER consult review → code-reviewer.
