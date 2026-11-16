# Record 13: code-reviewer re-review CR-G4-2 of the frozen G4 delta (stored by the orchestrator)

**Verdict: APPROVE.** No blocking findings: 1 LOW, 1 NIT and 4 INFO, plus items carried open from CR-G4-1.
- The reviewer is read-only and ran no commands.
- It read record 10 only after reaching its verdict.
- It did not read record 03, pool/ directories, gold labels or evaluation sheets.

**Pin check by the orchestrator, after the review.** `sha256sum -c 11-g4-frozen-files.sha256` gave 19/19 OK. The reviewed bytes are the frozen bytes.

## Verified (reviewer's statements)

- **R1: the verifier's re-derivation mirrors the producer's work-exclusion rules, rule by rule.** It compares `policyWorks` (CollabEdgeEvidenceVerifier.scala:467-578) against CollabGraph.scala:450-551 and 666-736.
  - Work row: invalid ID, conflict, or year out of range.
  - Mention row: invalid ID, conflict, position < 0, invalid work, or year mismatch.
  - J08 pair: normalization, self-pair, invalid mention, or year mismatch.
  - NO_AUTHOR_MENTIONS: no mention rows.
  - Identity status never excludes a work.
  - Authorship, J08 pairs and years now come from INCLUDED works only. The verifier never reads `work-inclusion` or the candidate table.
  - The R1 positive test cross-checks the re-derived table against the producer's table work by work. R-09 now fails for the right reason.
- **R2: `failing-evidence` is complete and distributed.** It is written by the executors with no `repartition(1)`. The summary records its row count. The per-edge table keeps a preview of at most 10.
- **R3: the change to the Phase 5 reader is purely additive.**
  - The SHA-256 is taken from the same single decoded `bytes`, after the WrongRunId and WrongSnapshot checks (ResolutionReader.scala:427-447).
  - No read, check, refusal or order changed. The constructor stays `private[ResolutionReader]`. `CheckedRun` has no external callers.
  - The pins flow from lineage to the manifest to `contentLineageChecks`. A mismatch gives FAIL and is kept apart from the 13 identity roles. A source that is not a `ResolutionMappingSource` fails closed.
  - The DBLP_EXTRACT pin is honestly stated as the J11 completion's own statement.
- **R4: the v0–v2 tightening is correct.** The v0 FX-COMPLETE-WORK-0 deviation is historically sound. Local-prep records 08, 21, 25, 35 and 37 show that only v0 ever carried FX-0. Unknown or absent revisions and fully consistent downgrades stay accepted, and tests assert this.
- **R5 (partial):** the recounts use the producer's filters and report VERIFY_ROW_COUNT_MISMATCH.
- **R6:** done. The FX text is unchanged.
- **Nothing else changed:**
  - FX branches, refusal and exit codes, and the G4 rule hunks are identical to the reviewed 04 diff.
  - The `ResolutionMappingSource` change is a comment only.
  - Unchanged since CR-G4-1: the implementer test files from the 04 pin set, CollabGraphJob, CollabModel, MappingContent and MentionMapping. The test-engineer files match record 08.
- **Test-engineer files:**
  - Synthetic inputs only, with no `~/ScholarChain/**` or `modules/hadoop/target` reference. Outputs go to `modules/spark/target`.
  - Literals are written out.
  - O-01, O-02 and M-01–M-06 test what they claim.
  - The fixture authorization is used only with a SYNTHETIC input class.
- **Conformance to record 00 §2, §3, §5 and §6:** all hold.

## Findings

1. **LOW: R5 item 1 is not done (P-G4-L1).**
   - A v3-g4 copy with edge-evidence rows deleted and resealed by `TeG4.reseal` still passes `readVerified`, so the manifest block's `edgeEvidenceRows` can misreport the size.
   - R4 itself is unaffected, because it counts rows directly. **The package must take evidence counts from the R4 summary, not from the manifest block.**
   - Owner: test-engineer, then spark-engineer, or carry as a limit.
2. **NIT: evidence on a policy-excluded work also receives secondary reason codes.** These are year/window, J08_PAIR_MISSING, ENDPOINT_AUTHORSHIP_MISSING and FIRST/LAST_YEAR. The package must attribute such rows by EVIDENCE_WORK_EXCLUDED_BY_POLICY and `workPolicyExclusionReasons`, so the per-category violation counts are not overcounted.
3. **INFO: historical compatibility is shown only on synthetic relabels.** The real v0–v2 manifests (runs 60680–60685 and integration-01) were not replayed; their guards are CANCELED as absent. An out-of-band `readVerified` replay is optional.
4. **INFO: a Phase-5-accepted file changed.** `ResolutionReader.scala` gained the additive field `completionSha256`. Owner acceptance should record it. It is not a contract change.
5. **INFO: the full focused gate (log 20) predates a comment-only rewrap of `ResolutionMappingSource.scala`.** The final-bytes confirmation (log 22) and the final `sbt check` cover it.
6. **INFO: notes on the test-engineer tests.**
   - The synthetic J11 fixture is labelled REAL_SAMPLE_DERIVED so that the production reader opens it, and the input class is SYNTHETIC. This is acceptable.
   - R-09 asserts the status only. Its reason code is pinned by G4RepairSpec.
   - WORK_ROW_INTEGRITY_REJECTED is covered only in the derived-table assertion.
7. **Carried open from CR-G4-1:**
   - Completeness is not verified (routed to TE-G4-2).
   - R4 covers `edge-evidence-v0` only, not the record-881 GraphEdge/`sev1` residual.
   - Whole-work exclusion on an integrity-rejected J08 pair row is a policy choice for the owner.
   - NIT 10, `repartition(1)`, remains.
   - The DBLP_EXTRACT pin is a statement, not a reopened run.

## Orchestrator disposition

- **LOW 1:** carried as limit P-G4-L1, as already decided in record 12. The package uses the evidence counts from the R4 summary.
- **NIT 2:** handled in the package wording and attribution.
- **INFO 3–7:** carried to the package and ledger.
- **No repair is routed.** The frozen bytes stand. SP-G4-2 runs on these bytes and its outputs remain valid.
