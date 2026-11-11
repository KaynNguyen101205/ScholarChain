# Record 549: return to order 548 (5A-HE-B2-RUN03) — b2 v1 candidate run and R=1 replay SUCCEEDED; deterministic

Stored by the orchestrator. Owner hadoop-engineer. Human order 543; order 548; inputs 542, 546, 547. Local only (JDK 17, empty network namespace, offline sbt); no AWS, network, acquisition or deletion; no source/test/JOBS.md change; no cap increase; no truncation. Run root git-ignored `modules/hadoop/target/5a/b2-pipe/run-03/` (~561 MB, record content; retention to 2026-11-26 per human order 543).

## Orchestrator verification (observed)

- Candidate R=2 `run-5ab20000000000000000000000003d0a`: SUCCEEDED, exit 0, COMMITTED, candidatePublished true, REAL_SAMPLE_DERIVED; candidate-run-completion sha256 8fed90fee11a1f9e91ee31eebb06a4453a191f820d0d5a6936ce6d6541dcaab4; candidates 2,347, links 0, overflow 0, rejects 0, identifierRejectedRecords 0; upstreams J01 `…0d01` dblp-slice-v2, J02 `…0d02` openalex-slice-v1, J03/J04 `…2d03` exact-identifier-v1. peakWorkDirBytes **296,655,078** (of 1,073,741,824), overshoot 0, boundKind null.
- Manifest parameters: maxInputBytes 110,100,480; maxWorkDirBytes 1,073,741,824; maxPairsTotal 5,000; maxBlockBytes 64 MiB; deadline 180,000 ms; killGrace 10,000 ms; reducers 2. Child stdout shows all four `max.input.bytes*` / `max.work.dir.bytes*` lines.
- Published candidates (every listed CandidateCapJob file re-hashed): **2,347 rows — WORK 140, MENTION 2,207**, 2,347 distinct candidate IDs.
- Replay R=1 `run-5ab20000000000000000000000003d1a`: SUCCEEDED, completion 1fd2e1f571cfb9a5…, peak 293,310,132, overshoot 0, same four stdout lines, reducers 1; 2,347 rows (WORK 140, MENTION 2,207). The orchestrator's own normalized set (candidateId, kind, leftId, rightId, left, right) has the same digest for both runs (79cc90347b8d1140…).
- Exits: gates-candidate-v1 0, gates-candidate-v1-r1 0 (openCandidate ACCEPTED); inputs unchanged; run-01 (115 files) and run-02 (83 files) unchanged; tree state unchanged; no java process left.

## Owner measurements (reported)

- Step 1 recheck in place: 38 checks, 0 mismatches before and after (J01 249c7a6f…, J02 d91f0f39…, J03/J04 c239ff68… and outcome a09c7820…, every listed job file; refused outcomes f2a5b117… and bfb03019… unchanged; gates openDblpExtract, openSource, openSourceEvidence, openIdentifier ACCEPTED). Candidate input re-measured 109,632,867 bytes.
- Step 2: `df -B1` 832,253,861,888 bytes available; effective-bounds table in `run-03/bounds-table.md`; manifest parameters equal the table for both runs.
- coverageReport: subjects 25,957, subjectsWithCandidate 2,283, kept = staged 2,347, withheld pairs/links 0, overflow 0; no-candidate NO_CROSS_SOURCE_PARTNER MENTION 18,389 / WORK 5,285, OVER_CAP 0, ALL_PARTNERS_WITHHELD 0. largestBlockPerLevel [118, 0, 0].
- Counters: IdentifierAttach INPUT 78,847 / ACCEPTED 71,798; SubjectSummary WORK 5,482 / MENTION 20,475; L0 SUBJECTS_IN 25,957, MISSING_KEY 7,054, BLOCKS_EXPANDED 7,166, BLOCKS_SINGLETON 68,004; CandidateJoin PAIR_FRAGMENTS 5,586, EMITTED_PAIR 2,347, DUPLICATE 446; CandidateCap KEPT 2,347. All REJECTED / SCHEMA_FAILURE 0.
- Sampler per-phase peaks (lower bounds): J05i 80,013,617; J05s 118,327,761; L0 294,725,862; L1 268,490,851; L2 268,491,451; J06a 276,378,278; J06b 280,158,828.
- Determinism: all 10 job output directories normalized byte-equal between R=2 and R=1; published normalized sha 35ff78e4…3c71 both; 20 stdout count keys and 214 counter lines identical.
- Noted, not investigated: outcome `withinSourcePairsNotEmitted` 165,374 vs J06a counter 39,217 (identical across both runs).
- A `__pycache__/` was left in `modules/hadoop/target/5a/tools/` (git-ignored; not datasets/scripts).
