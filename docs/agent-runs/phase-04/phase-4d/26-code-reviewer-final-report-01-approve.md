# code-reviewer final report 01, 4D-FINAL-REVIEW, APPROVE (stored verbatim by the orchestrator)

Extracted byte-exact from the agent's SubagentHandback report.

````text
VERDICT: APPROVE

I found no BLOCKING, HIGH or MEDIUM defect. The code matches the frozen design (08, 10, 11 C1–C3, 16 K1). The collision repair is correct and bounded. Preservation holds, and the evidence matches what the reports claim. There are four LOW items, two of them about evidence and handoff. This verdict is not human acceptance. It does not mean J03 or J04 are complete against the full assignment, and it does not mean Phase 4 is complete.

STATUS: COMPLETE
OWNER: code-reviewer
WORK ORDER: 4D-FINAL-REVIEW (/home/namkhanh/ScholarChain/docs/agent-runs/phase-04/phase-4d/25-code-reviewer-final-order.txt)
FILES CREATED: none
FILES MODIFIED: none
COMMANDS RUN: none. I used Read, Grep and Glob only.
TEST RESULTS: none run by me. The results below come from the retained gate files.

VALIDATION RESULTS (verified by reading):

1. C5 contracts (modules/core/src/main/scala/scholarchain/domain/ExactIdentifiers.scala)
- Fields and wire order match 08 §1 and 10 N1/N2: `originPolicyVersion`; the group's `subjectCount`; the member's `sourcePath`; the conflict's scope scalars and its four counts.
- Stable IDs `eio1`, `eig1` and `exc1` and the two digest tags are as frozen (StableIds.scala:483-582; ExactIdentifiers.scala:286-287).
- Groups:
  - a group needs at least 2 subjects, with `subjectCount <= memberCount` (:1009-1021);
  - `oversize == memberCount > memberLimit`;
  - an inline group's subject count, sources, null pointer and digest are recomputed (:1046-1091);
  - an oversize group has `members=[]`, `sources=[]` and the exact pointer (:1034-1045).
- Conflicts:
  - the per-kind counts and scalars follow N2 (:1516-1543);
  - `recordCount` is derived from work IDs or from the scope record (:1613-1632);
  - C1 to C3 are in place: the pointer is null when inline, the version rules hold, `datasetSource` is checked, the WORK subject must be its record's work, and sources are sorted (:183-227, :1546-1552).
- The K1 fixed-point rule applies to the group key, the conflict scalar and every value in `normalizedValues` (:133-144, :999-1000, :1481-1511). I checked that every normalized value is its own fixed point, so the rule cannot fail a valid upstream.
- Vocabulary: no forbidden wire keys appear. No identifier file mentions MatchDecision, MatchCandidate, ResearcherId, AnchorKey or researcherIdFrom.
- `DomainContracts` and `SourceAssertionContracts` are untouched (P1 shows them OK). The new registry is `ExactIdentifierContracts` (:1753).
- Both Scala variants: core uses only 2.12-safe constructs, and core212 ran 1295 tests in c1-2 and in j2-check.

2. J03 and J04
- Upstream gates (PublicationGate.scala:711-849):
  - `openDblpExtractEvidence` requires exactly the three DBLP jobs, the digests and `openJob` on J01;
  - its strict outcome rule requires SUCCEEDED, `exitCode 0`, COMMITTED and published `true`;
  - the source gate applies the same rule;
  - `RunOutcomeReader` reads every outcome with its exact field set (IdentifierPublication.scala:310-470).
- Per-record checks (IdentifierObservations.scala:103-137): source, snapshot, RunId and policy are checked for each work, mention and assertion.
- The one-way DOI rule is implemented (:207-218).
- Counters:
  - N4 split (:272-278);
  - MISSING_KEY and MENTIONS_WITHOUT_IDENTIFIER cover DBLP only (:240-251);
  - DUPLICATE is computed as `members - values` per S scope (IdentifierJobs.scala:676).
- Key families and memory:
  - the families are O, C, R, G, K, M and S, separated by U+0000, with the scope prefix used for partitioning (IdentifierObservations.scala:343-425);
  - J04's A pass counts in constant memory; the B pass buffers at most `memberLimit` observations, then streams into the digest Builder (IdentifierJobs.scala:431-480);
  - records are built only through core's `fromObservations` and `oversize` factories (:539-638);
  - the driver checks that `EMITTED_PAIR` is 0 (IdentifierPipeline.scala:698).
- Failure model: an INTEGRITY TaskSignal is checked before any bound in the classifier (IdentifierCounters.scala:89-106), and J03 checks a collision before raising a bound (IdentifierJobs.scala:211-226).
- Publication protocol:
  - U1, U2, U3, stage, final sample, commit, the `afterCommit` seam, the in-run check, settle, withdraw and the G6 foreign-completion case (IdentifierPipeline.scala:441-471, 787-853, 1126-1200);
  - the public `openIdentifier` adds the identifier outcome rule (PublicationGate.scala:982-996).
- RR10 holds: no identifier main file calls `PublicationGate.open` or `openPairs`.
- The I-G proofs are real tests with seams, for example IdentifierPostCommitWithdrawalSpec.scala:84-325, which covers I-G3, I-G4, I-G6, I-G7, I-G8, I-G10, I-G12, I-G13, I-G16 and I-G17 (including the LinkageError case and a check that the JVM is still usable). I-G11 is documented only, as designed.

3. Collision repair (24)
- The C family is keyed by observation ID alone (IdentifierJobs.scala:126-132). Its reducer keeps one record and compares bytes (:242-250), so it is bounded.
- On input with no collision, behaviour is unchanged:
  - 'C' (0x43) sorts before 'O', so `flush()` does nothing on C keys;
  - the C family writes and counts nothing;
  - the masked j1/j2 comparison and the passing demonstration confirm it.
- The exposing test passes in j2-check (j2-check.out.txt:4413-4425).

4. Semantics
- Agreement-only wording is used throughout: the core header, and JOBS.md:650 and :726-731.
- The kinds are labelled PROPOSAL, with no claim of duplicates or identity. There is an entity-resolution-engineer consult note, and a note that J05 does not consume J04 output before the D1 ruling.

5. Preservation
- P1: j2-check/p1-check.out.txt fails exactly 6 files, all permitted: Ids.scala, StableIds.scala, domain/README.md, JOBS.md, PublicationGate.scala, HadoopTestWiringSpec.scala.
- P2: PublicationGateSpec and every other existing spec are byte-identical to base.
- P3: raw/after/p3-compare.txt reports 214 files and problems=0.
  - The baseline was taken at base: its pre-hash holds the base hash of PublicationGate and no Identifier files.
  - The after run used the same source as j2-check.
  - Every masked key that differs is a timestamp, a job ID, a staged path label, peak bytes, a FileSystemCounter, or COMMITTED_HEAP_BYTES, GC_TIME_MILLIS or SPLIT_RAW_BYTES. The SPLIT_RAW_BYTES deltas match the path-length difference.
  - Output parts, completions and every ScholarChain counter and record counter are compared exactly. Nothing logical is hidden.
- The guard-line change (D1) keeps the previous branch order for every non-identifier job name, so it is behaviourally additive.

6. Evidence
- Exit files:
  - c1 0 and c1-2 0;
  - t1 1 (the exposing K1 test) and t1-2 0;
  - j1-focused 0 and j1-check 0;
  - a1 1 (exposing);
  - j2-focused 0 and j2-check 0.
- j2-check totals: contractTests 646, core 1295, core212 1295, hadoop 979, sparkAnalytics 5. It has 0 `[error]` or `[warn]` lines, and its hash diff is empty.
- The test totals are consistent between gates: 792 → 894 → 979.
- Demonstration: raw/demo/compare.txt reports problems=0 over 52 counters, 6 line counts, 74 observations, 6 groups and 4 conflicts.
- The expectations are independent. They come from test-engineer's script, which parses the tracked samples directly and runs as a separate process. Report 22 states there were no disagreements.
- I spot-checked the published groups and conflicts myself, including member `sourcePath` values and the 4-value ORCID conflict.

7. JOBS.md:646-833
- Every "Detailed Hadoop requirements" field is present for both jobs.
- The losses and gaps are stated: arXiv, S2, and step 2 still partly open.
- Also stated: the J05/D1 note, fail-closed on a deleted upstream (:791 and RR17), MISSING_KEY defined per job (:744), and RR10 to RR18.

8. Scope and ownership
- No Crossref or ORCID ingestion, no J05/J06/J09 work, no Phase 5 work and no configuration key.
- D1 and D4 are left open.
- Every file was written by its owner.

FINDINGS (none is BLOCKING, HIGH or MEDIUM):
- L1. LOW. Evidence and handoff. Owner: orchestrator.
  - The P3 and demonstration run trees exist only under modules/hadoop/target/4d/{baseline,after,demo}, which is ignored build output. docs/agent-runs/phase-04/phase-4d/raw/ keeps stdout, exits, hashes and the compare results, but not the trees.
  - Failure scenario: once target is cleaned, as happened to /tmp in 4C, `compare-regression-runs.py` and `compare-identifier-demo.py` can no longer be replayed. This is the same issue as 4C final review M1.
  - Fix: put those trees in the order-00 review archive, or copy them into raw/.
- L2. LOW. Evidence record. Owner: orchestrator.
  - Reports 22 and 24 name a separate `a1-adversarial-2` rerun, which was never run. All 8 adversarial suites, including the exposing test, pass inside j2-check.
  - Record in the handoff that j2-check replaces a1-2, so a reader does not find a named gate missing.
- L3. LOW. Owner: hadoop-engineer.
  - The public `openIdentifier` (PublicationGate.scala:982-996, with RunOutcomeReader.identifier at IdentifierPublication.scala:458-469) checks only that the outcome's `evidenceClass` is a known value. It does not re-derive the class from the completion's upstream `evidenceClass` entries.
  - Failure scenario: a hand-edited identifier `run-outcome.json` that says REAL_SAMPLE_DERIVED over a SYNTHETIC upstream passes the gate.
  - The files are not authenticated anyway (RR12), so this is LOW.
- L4. LOW, already disclosed. Owner: the human decides.
  - Three files were written outside the repository, in the session scratchpad /tmp/claude-1000/-home-namkhanh-ScholarChain/17b65c24-b83e-4bb1-bd08-ac8c2116dfdf/scratchpad/:
    - s6.scala, written by test-engineer (report 15);
    - gate-add.scala and status-before-fmt.txt, written by hadoop-engineer (report 20, D2).
  - They are not deleted.

RESIDUAL RISKS (not defects):
- RR10 to RR18 as documented in JOBS.md.
- Bounded memory under skew is shown only by code structure and a 12-observation oversize test with a limit of 4. Heap use was not measured.
- The C family doubles J03's map output.
- A DBLP REVOCATION_FAILED upstream cannot be built, because the DBLP seams have no afterCommit hook. That case is covered by a tampered outcome and by a source REVOCATION_FAILED run.
- The three conflict kinds still await human confirmation.
- The real samples show logic only, not linkage yield.
- arXiv and S2 are absent, and step 2 is partly open.
- G1, G2 and G11 stay open.

ASSUMPTIONS:
- I read in full: ExactIdentifiers.scala, IdentifierJobs.scala, IdentifierObservations.scala, IdentifierPublication.scala, the PublicationGate additions, most of IdentifierPipeline.scala, IdentifierPostCommitWithdrawalSpec.scala, the JOBS.md J03/J04 section, and the comparison tools.
- I read the other specs, the contract vectors, and reports 13, 15, 17 and 18 only by search or summary.

RISKS: none beyond the residual risks above.

MANUAL ACTION REQUIRED (human):
- decide what to do with the scratchpad files (L4);
- confirm or reject the three PROPOSED conflict kinds;
- review before staging or committing (order 00).

BLOCKED-ON OWNER: none
BLOCKED-ON EVIDENCE: none

NEXT GATE: the orchestrator resolves L1 and L2 in the handoff: a review archive with SHA-256 and a durable copy outside /tmp. Then human review. Nothing is staged or committed until the human approves.
````
