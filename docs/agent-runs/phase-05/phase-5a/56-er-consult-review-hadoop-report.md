# Record 56: entity-resolution-engineer consult 5A-ER-C4 on hadoop diff 5A-HE-1 — CONSULT-APPROVE

Stored by the orchestrator. Order `55`. Read-only; scratch files only. Pins re-hashed (BK2 `e4a7a63e…`, CF2 `910ecd01…`); HEAD `234cc8cc…`; hadoop (Scala 3) against core (Scala 3), no core212 dependency, no `modules/core` edit. The owner's 2004/0 hadoop count is quoted, not observed by the consultant.

**Verdict: CONSULT-APPROVE.** 1 LOW, 6 NITs, 2 INFOs; nothing blocks.

## BK2 §16 points

- **1 v1 byte-identity: MET.** BK2 §3 defines it "given the same upstreams, run parameters and configuration"; the RunId is a run parameter carried in every record's provenance, so the same-RunId replay is the literal test. Consultant re-hashed the full tree: 35 of 38 files byte-identical (every published and internal part, all 7 job-completions, the empty overflow set); the 3 run-level files differ only in `baseCommit` (completion), `baseCommit`/`startedAt`/`treeStatement` (manifest), and timestamps, `baseCommit`, staged-completion hash, `peakWorkDirBytes` and Hadoop framework counters (outcome) — every ScholarChain user counter identical. Fresh-RunId rerun: 25/25 parts equal under masking (job-completions differ even masked, expected). Same split as the 4E human gate (phase-4e/39 §2). v1 J05s reads no venues or associations; v1 catalogs 46 (J05-Li) and 16 (J05s).
- **2 label scoping: PASS** (all family decodes via `AllLabels` then `label.has`, incl. `OversizeKeyCodec` CandidateBlockJobs.scala:212; all side reads via `CandidateSides` + `labelProblem`; completion parse `isLabelPair` + per-label pin; cap/overflow write the run's labels; no WV/RA under v1).
- **6 pin refused before any write: PASS** (`acceptedPolicies(role, label)`; `CandidateOpenAlexPinSpec` v2/slice-v2 succeeds, v2/slice-v1 REFUSED `UPSTREAM_SET_INCONSISTENT` with no jobs and no runDir, v1/slice-v2 REFUSED).
- **7 catalogs: PASS** (v2 run L0/L1/L2 54 each incl. `KEYS_WV`, `KEYS_RA`, six `NOBLOCK_*`; J05s 22; v1 46 and 16; budget spec measures both).
- **9 implementation vs real data separate: PASS.** **10 no identity/negative reading: PASS.**

## Rulings (all ACCEPTED)

Integrity reasons `VENUE_JOIN_FAILED` (both §5.1 cases, CandidateSubjectJobs.scala:254-266, :227-235), `ASSOCIATION_NOT_IN_RECORD`, `DBLP_INSTITUTION_PRESENT`; the six v2-only J05s counters (diagnostic, invariant-bound: real run INPUT_ASSOCIATIONS 40 = SKIPPED 20 + INPUT_MENTION_INSTITUTIONS 20); OQ-V2-3 association-not-in-record fails the run (provenance check before `toId` parse, :301); non-`openalex:I` `toId` counted not failed; v2 fragment bound `maxKeysPerSubject + 1` (v1 formula unchanged, CandidateJoinJobs.scala:149-156); venues per reducer bounded by `maxSideInputBytes` (CandidatePipeline.scala:1325, `BOUND_EXCEEDED`).
**Record 43 ER conditions: MET** — VN copied verbatim (`CandidateVenueJoin`; own-role join only; CandidateBlockingV2Spec.scala:439; real side VNs equal upstream names); DBLP-side IA rule (:280-287, :1386-1392; 0/25 DBLP mention sides carry institutions).
**H6 lines recomputed by the consultant from `run-5a…b0a` (completion `b67210da…`): equal to record 54** (155/278/24; WV 15 SINGLETON, 0 cross-source EXPANDED; RA 20 SINGLETON all OpenAlex; added pairs 0/0, all 24 inline-form; RA NO_KEY 26, memberships 20; institutionInter MISSING_LEFT 12 / RIGHT 6 / BOTH 1, MISSING side always DBLP; WORK venue features as record 54; J02 v1 and v2 5/5/0). v2-only reject list checked against OpenAlexWorkAssembly.scala:857-885, :956-972, :1053-1055: nothing missing.
**RunId reuse `run-4e…d0a`: acceptable** as a local determinism check if (a) it stays untracked (`target/` gitignored), (b) it is never committed, uploaded or bound as an upstream (two completions now claim that RunId), (c) evidence, if wanted, is only the per-file sha256 comparison listing, (d) the fresh-RunId masked rerun is kept beside it.
**BK2 §10 bundle wording:** add to the pre-freeze batch.

## Findings

1. **LOW (orchestrator).** Record 54's "abbreviation vs full name" cause for WV 0 was imprecise: the abbreviation is shared (`venue.nameTokenInter` 1 on all 5 WORK candidates) but is the last token of each OpenAlex name, outside the three-token VS prefix. **Corrected in record 54.**
2. **INFO (human decision; ER records).** First real measurement of PC-26/PC-27: WV contributes 0 real cross-source blocks because the DBLP abbreviation trails the provider name. Do **not** amend v2 on this sample (10 + 5 works, DOI-selected, no gold): tuning to it would pick a rule to look good. Abbreviation equivalence is already deferred in BK2 §12. The human should accept or decline BK2 knowing WV yields 0 on the only real sample.
3. **NIT (ER, pre-freeze batch).** blocking-key-v2.md:274-275: the bundle grows because the v2 work line carries a non-null `venueId`, not because the venue record is rendered (`SourceBundle.render`, OpenAlexWorkAssembly.scala:1053-1055).
4. **NIT (ER, pre-freeze batch).** blocking-key-v2.md:70-72 (§4) lists what keys and features read; clarify that run-integrity and binding checks may read venue/association provenance and record IDs.
5. **NIT (hadoop-engineer).** CandidatePipeline.scala:2144-2147: a run REFUSED for an unsupported label writes `featureSetVersion = candidate-features-v1`; record null or omit.
6. **NIT (hadoop-engineer).** CandidateLabels.scala:94-97: `.getOrElse(CandidatePolicyVersion)` pins any label lacking `openalex-slice` to slice-v1 — fails open for a future label; map v1 explicitly, otherwise refuse.
7. **NIT (hadoop-engineer).** Stale comments OpenAlexWorkAssembly.scala:127-130, IdentifierObservations.scala:82-84; `CandidateOpenAlexPinSpec` "v1 on openalex-slice-v2 with venues" lacks `r.jobs.isEmpty` (siblings :48, :76 assert it).
8. **INFO (orchestrator).** All runs used an uncommitted tree under DRAFT policies, so none is accepted evidence; after commit and acceptance, rerun H5(a) and the v2 chain from the committed tree.
9. **INFO.** Every record-43 Finding-3 hadoop prerequisite is implemented at the named sites.

**ER metrics:** precision, recall, F1 NOT MEASURED (no gold; blocking recall not demonstrable, BK2 §11). Coverage WV 15/15 works keyed, 0 cross-source EXPANDED; RA 18/19 OpenAlex mentions keyed, 0/25 DBLP, 0 cross-source. Unresolved rate N/A (no decision policy).
