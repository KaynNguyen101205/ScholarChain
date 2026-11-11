# Record 542: return to order 541 (5A-HE-B2-RUN02) — J03/J04 committed under 128 MiB; candidate v1 R=2 BOUND_EXCEEDED on maxWorkDirBytes: BLOCKED-ON human

Stored by the orchestrator. Owner hadoop-engineer. Human order 537; order 541; inputs 536, 539, 540. Local only (JDK 17, empty network namespace, offline sbt); no AWS, network, acquisition or deletion; no source/test/JOBS.md change. Run root git-ignored `modules/hadoop/target/5a/b2-pipe/run-02/`. Base f4771b29d61f7a14d4fd60b98971f00265a47e19; code diff 0e5ccd8c1345978e… before and after (= record 539, the tree `sbt check` gated).

## Orchestrator verification (observed)

- `exits.txt`: prechecks ok; run-01 recheck 0; export 0; gates-run-01 0; identifier 0; then a STOP from the owner's own assertion helper (expected value not passed), followed by a resume stage that re-ran only the assertions (J03/J04 not rerun): `max.input.bytes=134217728 override=true manifest.parameters.maxInputBytes=134217728`; gates-identifier 0; candidate measure 0; candidate-v1 exit 4.
- J03/J04 `run-5ab20000000000000000000000002d03`: outcome SUCCEEDED, exit 0, identifierRunCompletion COMMITTED; identifier-run-completion.json sha256 c239ff68c0dfed56…; inputRecords 136,152, rejectedRecords 0, groups 5,501, conflicts 1,548; manifest maxInputBytes 134,217,728 and every other parameter at design values; peak work-dir 123,483,790, overshoot 0. Stdout shows `max.input.bytes=134217728`, `max.input.bytes.override=true`.
- Candidate input coverage (measured before J05/J06; owner cites `CandidatePipeline.prescan` and `CandidateUpstreams.consumed`): 14 files, total **109,632,867** bytes (> 64 MiB default, ≤ 128 MiB) → run-specific candidate maxInputBytes **110,100,480** (next MiB), within human order 537's authorization.
- Candidate v1 `run-5ab20000000000000000000000002d0a` (R=2, blocking-key-v1 / candidate-features-v1, OpenAlex openalex-slice-v1, config 53135da6…): run-outcome.json sha256 bfb03019cadb5337…: outcome **BOUND_EXCEEDED**, exitCode 4, detail "BlockKeyL0Job: the work directory passed maxWorkDirBytes 268435456", peakWorkDirBytes **277,186,384**, overshootBytes 8,750,928, candidatePublished false, candidateRunCompletion NOT_STAGED. Manifest parameters: maxInputBytes 110,100,480; all others default (maxPairsTotal 5,000, maxPairsPerTask 5,000, maxBlockBytes 64 MiB, maxWorkDirBytes 268,435,456, deadline 180,000 ms, killGrace 10,000 ms). Stdout shows `max.input.bytes=110100480`, `max.input.bytes.override=true`.
- Inputs unchanged (OpenAlex e510bfc4… re-hashed); no java/sbt process left.

## Owner measurements (reported)

- run-01 rechecked in place: completions 249c7a6f… and d91f0f39…, every listed job file's sha256 and size, refused J03 outcome f2a5b117…, gates openDblpExtract / openSource / openSourceEvidence ACCEPTED; 0 mismatches before and after; run-01 tree (115 files) unchanged.
- J03/J04 counters: Index INPUT = ACCEPTED 136,152, MISSING_KEY 50, observations 71,798 (DOI 10,735, ORCID 31,187, OPENALEX_AUTHOR 19,112, OPENALEX_WORK 10,764); Join DUPLICATE 26,202, CONFLICT 1,548, GROUPS 5,501 (cross-source 43), EMITTED_PAIR 0. `openIdentifier` ACCEPTED.
- Candidate files: DBLP works 271,655 / mentions 187,067; SOURCE works 17,798,466 / mentions 13,620,757; IDENTIFIER observations 62,390,029 / groups 13,537,135 / conflicts 1,827,758.
- Candidate jobs before the kill: IdentifierAttachJob SUCCEEDED (INPUT 78,847, ACCEPTED 71,798, REJECTED 0); SubjectSummaryJob SUCCEEDED (WORK 5,482, MENTION 20,475; 25,957 subjects); BlockKeyL0Job killed in shuffle (SUBJECTS_IN 25,957, MISSING_KEY 7,054, map output 105,310 records / 120,738,717 bytes, FILE_BYTES_WRITTEN 343,433,685). At the kill: ~100.8 MB committed J05i/J05s outputs plus ~176 MB in flight.
- Not measured: L1, L2, J06a/J06b work-dir use, pairs (cap 5,000), blocks. No candidate gate, no published parts, no R=1 replay (`…2d1a` reserved, unused), no determinism comparison.

## Owner process deviation (disclosed)

The first stage-a pass stopped on the owner's own assertion helper defect (a missing argument), not on data; the owner fixed its new run script and added a resume stage that repeated only assertions, gate and measurement. The original STOP line is kept in `exits.txt`. The orchestrator independently read the manifest value (134,217,728).

## Options for the human (owner's proposals; none done)

- (a) A run-specific candidate `maxWorkDirBytes` override, by the 537/538 pattern (code, focused tests, review, then a run). Only measured floor: > 277,186,384 bytes mid-L0; L1/L2/J06 unmeasured, so no specific value is justified by this run; the pair (5,000) and block bounds may refuse next.
- (b) Partition the b2 input into smaller chains (dataset-engineer derived artifact, human authorization).
- (c) Stop the lane.

Run outputs holding record content: ~150 MB run-01 plus ~240 MB run-02 (retention decision is the human's, record 534 L2).
