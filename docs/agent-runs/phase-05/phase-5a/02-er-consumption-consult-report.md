# Record 02: entity-resolution-engineer consult 5A-ER-C1 (Phase 5 consumption of J04, J05 and J06 records)

Stored by the orchestrator. The owner wrote no file. Work order: `01-er-consumption-consult-order.txt`. The report below is the owner's final report, verbatim.

---

VERDICT: PERMITTED WITH CONDITIONS. Phase 5 may use J04, J05 and J06 records only for the uses listed in item 1, under the conditions below. None of them is a gold label. The ORCID listing outputs are NOT PERMITTED for any Phase 5 use. Three points need a human decision (U1 to U3 in item 6), but none of them blocks Blind packet 01 under the default profile in item 4.

STATUS: COMPLETE
OWNER: entity-resolution-engineer
WORK ORDER: docs/agent-runs/phase-05/phase-5a/01-er-consumption-consult-order.txt (5A-ER-C1), read-only consult. Authority: human order 00 §1. Baseline: HEAD 6a4182d921fed1d625607a66621ff443b14a51db, parent b0b05c77…, both checked with git rev-parse. Build variants: this consult changes no code. Any `modules/core` change it proposes (U6) targets both `core` (Scala 3) and `core212` (Scala 2.12), and shared source must compile and pass tests in both.

## ITEM 4 (first, for the waiting human lane): blind-review cards and where labels live

4.1 May the 4E demo J06 candidates be shown as blind cards? YES, with these conditions.
- Eligible rows are only the published `CandidateCapJob/output/candidates` that `CandidateGate.openCandidate` exposes (JOBS.md:1320). Never use `candidates-staged`, `links-staged`, `fanout` or withheld rows. Withheld pairs are not negative decisions (JOBS.md:1145; blocking-key-v1.md:322; MatchCandidates.scala:1636-1640).
- What I observed, for the orchestrator to verify. `candidate-a`, run `run-4e000000000000000000000000000d0a`, has 24 published lines: 5 WORK and 19 MENTION. `coverageReport` reads staged 24, kept 24, withheld 0, overflow 0. The completion records `blocking-key-v1` and `candidate-features-v1`. The upstreams are DBLP d01 (2026-10-03, dblp-slice-v1, REAL_RESERIALIZED), OpenAlex d02 (api-pilot-2026-11-02, openalex-slice-v1, REAL_API_SAMPLE) and identifier d03. Hashes: completion sha256 ba8f3767…5fd4, outcome 03b46ec9…eddf, manifest 8c323f36…e8e4.
- All 15 local candidate outputs I found have the same set of 24 candidate IDs (prefix of the sorted-ID digest: 112b309e8c36c603). That covers 4E a, a-r1 and b; 4F demo-baseline, demo-after and demo-after-2, three each; and the untracked 4G c5-demo-after-3 a, a-r1 and b. So there are no extra unique pairs, the unique pool is at most 24, and the likely shortfall is at least 176 (to be verified).
- Deduplicate on the semantic key (subjectKind, leftId, rightId, left.sourceType, left.snapshot, right.sourceType, right.snapshot). `mc1` contains no RunId, but it does hash both policy versions (MatchCandidates.scala:1129-1130), so across policy versions use the tuple.
- Sampling limitation (must be recorded). Every one of the 24 candidates cites a J04 DOI group: 23 cite DOI only, and 1 MENTION cites DOI and the single ORCID group. The identifier run has 5 DOI groups and 1 ORCID group. So the whole pool is author-slot alignment inside 5 DOI-joined work pairs plus those 5 work pairs, and it was selected through DBLP DOIs by construction (report:333; JOBS.md:863, 1043). Labels from this pool cannot estimate:
  - blocking recall;
  - precision of non-identifier paths;
  - cross-work author disambiguation (the obligation #4 case);
  - DBLP×DBLP mention resolution, which P1 never emits (blocking-key-v1.md:313).
- Bind each card to the tracked upstream records of the run it came from (demo `dblp/…/d01` J01 `works`, and `source/…/d02` J02 `works`, `mentions` and `assertions`, all tracked). Never take card content from another run or another policy label, such as an `openalex-slice-v2` run.

4.2 Fields a card may show, verbatim as stored in the bound record, side by side, with no equality marker:
- the stable candidate ID (`mc1`), the subject kind, both source record IDs (the DBLP key and the OpenAlex work ID or mention ID), and snapshot plus RunId pointers;
- title, year and record type;
- venue as stored in the bound run. On the OpenAlex side, venue is absent under openalex-slice-v1 (report:352), and the card says "absent in bound record";
- the full ordered author list with positions. For a MENTION, highlight the slot on each side and show its parent work's context;
- raw affiliations, if stored on that side's record, with absence stated;
- DOI(s) as stored on each side's own record (default; see U1). The human's ID-conflict flag needs some identifier to be visible, and per-side display is source evidence, not a system flag.

4.3 Excluded from cards:
- every `features` entry, score, threshold or confidence;
- `blockIds`, `blockCount`, `blockDigest`, family, level and key text (the match paths);
- `exactGroupIds` and `exactConflictIds`, and any J04 group or conflict status (the agreement flags);
- coverage outcomes, link records, fan-out and overflow;
- any system decision, LLM output or suggested answer;
- OpenAlex author IDs and ROR/institution IDs. These are provider disambiguation outputs and not needed to judge.

ORCID on a card: NO by default.
- The 4K holder iD and anything from `orcid-doi-index` or `orcid-doi-listings` are excluded absolutely (orcid-doi-listing-join-v1.md:49, 191-204; orcid-works-listing-v1.md:34).
- ORCID values asserted on the DBLP mention or OpenAlex mention are withheld from packet 01, pending U1, for three reasons:
  - the RX exact path would become circular;
  - 4 OpenAlex mentions have `MULTI_ORCID_CANDIDATE`, which cannot be shown without seeming to choose one (report:353);
  - it keeps tracked records free of new iD-shaped values (03-closure:157, 175).

Crossref fields on a card: NO.
- The pairs are DBLP–OpenAlex only (blocking-key-v1.md:313).
- The candidate run refuses Crossref (JOBS.md:868), and 4H output is not readable by Phase 5 without a consult (dblp-crossref-field-comparison-v1.md:31, 283).
- Crossref subject IDs embed DOIs (orcid-doi-listing-join-v1.md:371).

Other exclusions:
- J04 identifier groups with no published eligible candidate: EXCLUDED. A group is identifier agreement, not a candidate (JOBS.md:839). In this pool all 5 DOI groups and the ORCID group are already covered by a candidate.
- Synthetic fixtures: EXCLUDED. That includes SYNTHETIC evidence-class runs, spec fixtures and the `/home/namkhanh/phase5` synthetic rows (order 00:39).
- J08 coauthor pairs: EXCLUDED. They are within-work DBLP mention pairs (`coauthor-pair-candidate-v1`). Two mentions of one work are never an identity pair (blocking-key-v1.md:320), and J09 states they are not identity (JOBS.md:1374).

Selection rule (independent of features and labels): within each kind, sort the eligible candidates by SHA-256 of a fixed published salt ("blind-packet-01") concatenated with `candidateId`, and take the first 5 WORK and the first 5 MENTION. Freeze the membership digest before issue.

4.4 Where human labels live: an OWNERSHIP GAP. The human decides, and factory-engineer records the decision.
- No path in docs/agents.md owns gold labels. `docs/agent-runs/**` is read by every agent and by the orchestrator, which pastes text into work orders. `modules/entity-resolution/**` is the matcher's own module. `experiments/**` belongs to experiment-engineer.
- Proposal: a new top-level `evaluation/er-gold/`, outside every sbt source or resource root. Its layout:
  - `packets/` holds issued card sets (no labels);
  - `heldout/` holds human label files, with the human as the only writer;
  - `MANIFEST` holds membership digests and card hashes.
- The constitutional diff (factory-engineer, human ratification) would make the human the sole writer and deny Read, Grep and Glob to subagents for `heldout/`, in the same way as secret paths, with the documented limit that a parent-directory search can still leak.
- build-engineer confirms the path is not on any classpath or in any package. test-engineer adds a `tests/**` check that nothing under `modules/**` or `prompts/**` references it.
- The evaluator reads the labels only after a policy version and its thresholds are frozen and their hash is recorded ("freeze, then evaluate").
- Interim until that is ratified:
  - the human keeps label files outside the repository;
  - tracked records hold only candidate IDs, card hashes, the selection rule and the membership digest;
  - the orchestrator records aggregate counts only (issued, reviewed, SAME, DIFFERENT, UNCERTAIN), never per-candidate labels, and never puts labels in any work order.
- Card bodies (titles, names, DOIs) also stay out of new tracked files by default, following 4K practice (orcid-doi-listing-join-v1.md:368, 390). The human may choose otherwise.

## ITEM 1: disposition per record family

Common conditions for all three families:
- Read only through the gates: `openIdentifier` (JOBS.md:1013) and `CandidateGate.openCandidate` (JOBS.md:1320).
- Use only runs bound to the same DBLP and OpenAlex runs.
- Record each upstream RunId, snapshot and policy version in every Phase 5 output's provenance (CLAUDE.md engineering rules).
- No record in any family is a gold label, an identity, a match or a decision (JOBS.md:839, 1134; blocking-key-v1.md:10; candidate-features-v1.md:10).
- The 4E sentence (09-reconsult:73; blocking-key-v1.md:333) remains the Phase 4 rule. This consult is the "separate consult" it requires.

(a) J04 `groups` and `conflicts`, plus `orcid-doi-listings`.

PERMITTED:
- Groups may be the identifier-agreement input to a versioned ER exact-identifier rule, under a new ER label. Any resulting decision is that policy's decision, recorded in a match-decision record with `rulesFired` and the cited group ID. It is never the group's own decision.
- Conflicts may be conflict-detection inputs. A conflict can only route a decision to CONFLICT or UNRESOLVED (abstain). It never picks a winner, never vetoes by itself and never removes a group (JOBS.md:950).
- Groups and conflicts may be reported, by construction, as descriptive counts.

EXCLUDED:
- Reading a DOI group as the same work, or an ORCID or OpenAlex-author group as the same person, without a policy (JOBS.md:839; S6, JOBS.md:871).
- Using J04 counts as match-rate, recall or coverage denominators (report:333; JOBS.md:863, 1043).
- Attaching OpenAlex topics or institutions through DOI groups without a new label `dblp-openalex-doi-attachment-v1` and a human decision (02-row-dispositions:35-40).
- Using J04 to select human-review cards.
- Using J04 as gold. A label based on an identifier is not independent of the rule it would test.

`orcid-doi-listings` and `orcid-doi-index`: NOT PERMITTED for any Phase 5 use. That includes features, evidence, cards, gold and researcher IDs. Any use needs a new ER label, a consult and the human (orcid-doi-listing-join-v1.md:42-44, 49, 173-179, 195-204).

A listing may be read only as a provider-stated listing. It is not identity, not authorship and not a match.

(b) J05 `blocks`, `coverage`, `oversize-keys`, plus J06 `overflow`.

PERMITTED:
- `blocks` and `coverage` may be coverage-accounting denominators: which subjects reached which family and level, and the counted no-block outcomes.
- They may be blocking diagnostics, and provenance of which blocks produced a pair.
- They may be the source of an explicit "uncovered" class in the unresolved rate.
- `overflow` may count mentions whose candidates were withheld. Those are reported as UNCOVERED or UNRESOLVED, never REJECTED (blocking-key-v1.md:322).

EXCLUDED:
- Block co-membership, block size or key text as identity evidence or as a feature. Features are pair-local (candidate-features-v1.md:30).
- Treating absence from a block as a non-match.
- Estimating blocking recall from the 4E pool (selection bias, item 4.1).
- `oversize-keys`, which is internal and not exposed by the gate (JOBS.md:1229, 1320).

Read a block only as "worth comparing", never as evidence.

(c) J06 published `candidates` and `links`.

PERMITTED:
- Candidates may be the candidate population the Phase 5 matcher decides over.
- They may be the population for human blind review (item 4).
- Features may be inputs to a versioned scoring policy, under these rules:
  - keep `(name, status, value)`;
  - never impute NOT_APPLICABLE or MISSING as 0;
  - compute ratios from the inter and union counts (candidate-features-v1.md:14, 23-28).
- `exactGroupIds` and `exactConflictIds` may be citations into (a) (candidate-features-v1.md:207-209).
- `links` are block provenance only.

EXCLUDED:
- Reading a candidate as a match, or the absence of a candidate as a non-match. Records without a candidate are counted (JOBS.md:1248, 1251).
- Withheld or staged rows.
- Features or paths on cards.
- Candidates as gold.

A candidate may be read as two cross-source records worth comparing (MatchCandidates.scala:1126-1127). Carried risk: RR-4E-1, under which `blockIds` and `exactGroupIds` are not re-resolved at rest (JOBS.md:1367).

## ITEM 2: reusable artifacts and what each lacks

- blocking-key-v1 (frozen; blocking-key-v1.md:7). Reused unchanged, with P1 to P4 (blocking-key-v1.md:313-316), the JVM 17 / Unicode 13.0 guard (JOBS.md:1174) and the consumption sentence (blocking-key-v1.md:333).
  - It lacks venue and affiliation keys (G-4E-1, blocking-key-v1.md:327), name-order handling (R-6) and DBLP×DBLP pairs (P1).
- candidate-features-v1, including entry 17. Reused unchanged.
  - There is no section 17. The "§17" cited at JOBS.md:1163 and report:344 is WORK catalog entry 17, `venue.equal`: always NOT_APPLICABLE, "Inputs: none" (candidate-features-v1.md:170, 191). Entry 1, `affiliation.institutionInter`, is likewise NOT_APPLICABLE (candidate-features-v1.md:125).
  - It lacks scores, weights, thresholds and any combination; "Phase 4 combines no feature" (candidate-features-v1.md:10). It also lacks a source-reliability prior and record-type compatibility (candidate-features-v1.md:198).
- match-candidate-v1 (MatchCandidates.scala:1126-1171). Reused unchanged as the input contract. It holds no decision, by design.
- match-decision-v1 (GraphRecords.scala:586-757). Reusable as a base. What it has:
  - four outcomes, ACCEPTED, REJECTED, UNRESOLVED and CONFLICT (WireEnums.scala:100-106);
  - `rulesFired`, `reasonCodes` (non-empty), `modelVersion` and `promptVersion`;
  - a mention-to-researcher kind (GraphRecords.scala:710-711).

  What it lacks:
  - `features: Map[String, Double]` (GraphRecords.scala:606, 724-727) cannot carry feature status, so MISSING and NOT_APPLICABLE would be lost or faked;
  - `confidence` is required (GraphRecords.scala:689), even for an abstention or a deterministic exact rule;
  - there is no field for `candidateId`, `blockingPolicyVersion`, `featureSetVersion`, the cited J04 group or conflict IDs, an LLM cache key or an adjudication record;
  - `decisionId` includes `runId` (GraphRecords.scala:746), so cross-run semantic dedup needs (source, target, policy);
  - there is no cluster or transitive-merge record.
- researcher-v1 (SourceRecords.scala:417-517). The identity rules exist, but:
  - any listed ORCID forces `researcherId = orcid:<iD>`, and two ORCIDs are rejected (SourceRecords.scala:494-517). This would turn a provider-asserted ORCID into identity (U5);
  - how `anchorKey` is derived for a cluster is undefined (obligation #4).
- orcid-works-listing-v1 and orcid-doi-listing-join-v1. Reused unchanged as measurement and joining policies only. They supply nothing to Phase 5 (orcid-works-listing-v1.md:34; orcid-doi-listing-join-v1.md:49).
- Gates and provenance reused unchanged: `openIdentifier`, `openCandidate`, `UPSTREAM_SET_INCONSISTENT`, P4 `IDENTIFIER_REJECTS_PRESENT`, and recording of the evidence class (JOBS.md:1155, 1161, 1312-1320).
- Missing everywhere: scoring, thresholds, the four decision outputs as a policy, conflict-resolution policy, bounded LLM adjudication with abstention and cache keys, and the researcher-identity rule.

## ITEM 3: source restrictions carried forward unchanged

- Crossref. "J05 and J06 … keep refusing … a Crossref source run (`WRONG_SOURCE`), a Crossref-bound identifier run …" (S3, JOBS.md:868). "Phase 5 does not read it without an entity-resolution-engineer consult" (S2, JOBS.md:867; dblp-crossref-field-comparison-v1.md:31, 283). DOI equality is the only pairing rule, and no field class confirms, vetoes or ranks a pair (S1, JOBS.md:866).
  - Phase 5 may cite the 4H findings as a documented limitation, for example the 7 title and 5 year conflicts among 28 DOI-joined works (report:392-393), as a reason the DOI rule needs evaluation.
  - Phase 5 may not use Crossref records or the 4H output as features, cards, gold or decisions without a new label and a consult.
- ORCID. The holder iD is "provenance only … not compared with any DBLP, Crossref or OpenAlex ORCID value" (orcid-doi-listing-join-v1.md:195-200). "No researcher ID is minted" (orcid-doi-listing-join-v1.md:191). "Any such attachment is a Phase 5 decision, needing a new label, an entity-resolution-engineer consult and the human" (orcid-doi-listing-join-v1.md:204). The candidate run refuses an ORCID-bound identifier run (JOBS.md:1107). G2-R, the record or person envelope, stays OPEN (4I/20:5; 4I/11:52-54; next-slice-4i/04-addendum-1.md:26-28).
  - Phase 5 may do nothing with listings. DBLP- and OpenAlex-asserted ORCIDs stay provider-asserted J03 values, used only as described in item 1(a).
- Restricted copies. 4K/24:204-209 (replay and frozen copies holding the holder iD, raw logs over 1 MiB, build output, session scratch) and report row 17 (report:524) are all "keep excluded, or delete under a separate order".
  - Phase 5 may read untracked prior-exclusion run trees (for example the 4G c5 replays) for dedup counting only. It must not copy their content into tracked files or delete them.
- REAL_RAW_EXTRACT. "Keep the existing source portfolio and candidate-run REAL_RAW_EXTRACT refusal" (phase-4-closure/00-order.txt:11). Identifier runs and J09 accept it. The candidate run refuses it, `OUTCOME_NOT_SUCCEEDED` (JOBS.md:859, 868; report:511).
  - S1-derived (raw-extract) DBLP records cannot enter the J06 candidate pool or the cards without a human order.

## ITEM 5: OpenAlex policy pin

Confirmed. J02 defaults to v2, so baseline reproduction must pass `--openalex-policy openalex-slice-v1` to `LocalSourceRunner` explicitly (JOBS.md:1034; 03-closure:24, 33-35). J03/J04 then run over that v1 run (JOBS.md:850). The candidate run accepts only v1 and refuses a v2 chain with `UPSTREAM_SET_INCONSISTENT` before any write (JOBS.md:1163). The human accepted this v1 compatibility path (04-acceptance:9). Frozen v1 evidence stays as it is.

A v2 widening review must cover:
1. blocking-key-v1. It does not read `venueId` (blocking-key-v1.md:34). The review must show byte-identical keys, blocks and candidates for v1 and v2 inputs, including provenance and policy-label effects on J05s binding and `mc1`.
2. candidate-features-v1 entry 17. Its rationale, "OpenAlex venueId is None", becomes false under v2. Either keep NOT_APPLICABLE and reword under a new label, or define venue features under v2 labels.
3. Missing-value semantics. Under v2, `venueId` is None when there is no usable name (report:352). Absent must stay MISSING by side, never NOT_APPLICABLE or 0, and NOT_APPLICABLE must not hide a present value.
4. R15 F10 (03-closure:78). v2 venue IDs come from folded display names: `venueIdFromName(OPENALEX, …)`, with the provider S-id only in `externalIds` (report:340-341). Two sources with one name collide, and a rename splits a venue. The review must decide whether identity uses the S-id or the folded name, and how collisions are counted.
5. Cross-source venue. Venue IDs are scoped by source (StableIds.scala:21-22, per G-4E-1), so DBLP and OpenAlex venue equality is undefined until a normalization exists. This is shared with blocking-key-v2 (obligation #3).
6. The `venues` output and `VENUE_*` counters as inputs, and the evidence class.
7. A new pin label and tests (`CandidateOpenAlexPinSpec`), with v1 reproduction kept.

## ITEM 6: unresolved questions (smallest unblocking decision)

- U1 (human). Card identifier profile. Recommended default: DOI shown per side, ORCID withheld. The smallest decision is to confirm this or choose "ORCID shown as provider-asserted, all values, no marker". Each card records its `displayProfile` so that per-path metrics can stratify.
- U2 (human, then factory-engineer). The label-location ownership gap in 4.4. The smallest decision is to approve `evaluation/er-gold/`, with the human as sole writer and subagent read-deny, or to keep labels outside the repository.
- U3 (human). With at most 24 pairs, should packet 01 be held out entirely, with no threshold tuning on it? Recommended: yes. Thresholds then need a later dev batch.
- U4 (human). The pool shortfall (at least 176, to be verified). The pool cannot grow without new OpenAlex records (5 now) or a new pair scope.
  - The smallest justified expansion is a human-authorized, bounded OpenAlex acquisition that is not DOI-selected from DBLP, to reduce the by-construction bias.
  - DBLP×DBLP mention candidates, which obligation #4 needs, require an ER pair-scope label, because P1 forbids them in v1.
- U5 (human, then ER). May a DBLP- or OpenAlex-asserted ORCID be an EXTERNAL_IDENTIFIER identity basis under a versioned ER policy, with conflicting values going to CONFLICT? researcher-v1 currently forces this automatically.
- U6 (ER design, order 03, then domain-engineer in both variants). Either a `match-decision-v2` or a recorded mapping convention for the gaps in item 2: feature status, optional or abstention confidence, candidate and policy-version fields, cache key, and clusters.
- U7 (human). The three J04 conflict kinds are still "PROPOSALS for the human to confirm" (JOBS.md:950). Confirm them before they are used as conflict-detection inputs.
- U8 (LOW wording, no human needed).
  - JOBS.md:955, "until D1 is ruled", is stale. D1 was ruled at next-slice-4e/19-human-decision.md:34. Owner: hadoop-engineer.
  - JOBS.md:1163 and report:344 cite a nonexistent "candidate-features-v1 §17"; it should be "WORK catalog entry 17 `venue.equal`". Owners: hadoop-engineer and documentation-engineer.
  - orcid-doi-listing-join-v1.md:204, "D1 is unruled", uses D1 ambiguously. ER fixes that under a new label only if it is ever amended.

FILES CREATED: none
FILES MODIFIED: none
COMMANDS RUN (all read-only): git rev-parse, git ls-files, git check-ignore; cat, awk, sed and grep over the files cited above; sha256sum on the candidate-a completion, outcome and manifest; `python3 -I -B -c` one-liners reading candidate, group and completion JSON, printing counts, IDs, namespaces and an ID-set digest across 15 local runs; ls of `modules/hadoop/target/4e/demo` (the original upstream run directories still exist). No sbt was run and nothing was written.
TEST RESULTS: none run (read-only order).
VALIDATION RESULTS: precision, recall, F1, coverage and unresolved rate are N/A. No decisions exist and no gold labels exist (0 labeled pairs). Observed facts: the candidate pool is 24 unique pairs (5 WORK, 19 MENTION), identical across 15 runs; 24 of 24 cite a DOI group; candidate-a coverage: 48 of 59 subjects have a candidate, and 11 have no cross-source partner (6 MENTION, 5 WORK).
ASSUMPTIONS: The 15-run identity of candidate IDs is from my scan only; the orchestrator must still verify part hashes and upstream binding. "Four decision outputs" in the assignment may not map one-to-one onto MatchOutcome; that belongs to the ER design order.
RISKS: Gold labels from this pool are identifier-co-selected and DOI-selected by construction, and are not representative. The orchestrator handles both labels and work orders, which is a leakage path; keep labels to aggregate counts only. Read-deny is text and path matching, not a sandbox (docs/agents.md enforcement limits).
MANUAL ACTION REQUIRED: the human decides U1 to U5 and U7. Packet 01 can be issued now under the default profile (DOI shown, ORCID withheld), with labels kept outside the repository in the interim.
BLOCKED-ON OWNER: none
BLOCKED-ON EVIDENCE: none
NEXT GATE: The orchestrator stores this as record 02, then verifies and reconciles the pool (order 00 §2) and issues Blind packet 01. U2 goes to factory-engineer after the human decides. U8 wording goes to hadoop-engineer and documentation-engineer. code-reviewer reviews any later policy or contract change.
