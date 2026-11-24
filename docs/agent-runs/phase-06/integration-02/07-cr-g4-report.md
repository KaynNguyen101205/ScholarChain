# Record 07: code-reviewer report CR-G4-1 (stored by the orchestrator)

**Verdict: APPROVE.** No blocking findings: 4 LOW, 2 INFO, 4 NIT.
- The reviewer is read-only and ran no commands.
- It read `04-g4-impl.diff` in full: 12 files, 4072 lines.
- It did not read record 03 before reaching its verdict, and did not read pool/ directories, gold labels or evaluation sheets.

**Pin check by the orchestrator, after the review.** `sha256sum -c 04-g4-impl-files.sha256` gave 12/12 OK. The reviewed bytes are the pinned bytes.

## Verified (reviewer's statements)

- **G4 rule.**
  - Canonical authorships are ACCEPTED mentions on included works only (CollabGraph.scala:915-921).
  - Edges use the unchanged self-join with `researcherA < researcherB`. This drops canonical self-pairs and deduplicates within each work before `countDistinct(workId)` (980-1000).
  - Identity status never excludes a work. Only R1, the new rejected-J08-pair-row reason, and R3 do (706-713).
  - J11 IDs are used exactly as written.
  - Candidate statuses are mutually exclusive and reconcile.
  - The A/B/U fixture asserts 3 candidates, 1 kept, 2 unresolved-endpoint exclusions and 1 incomplete work, with A-B supported by w8.
- **Malformed data is not a status.** The refusals MAPPING_ROW_INVALID, CONFLICT, ROW_MISMATCH and COVERAGE_MISMATCH are unchanged and run before the Builder (592-639). Nothing is repaired.
- **Selection.**
  - With no policy, or FX named explicitly, the fixture-rule refusal stands (283-298).
  - G4 combined with the authorization flag is INVALID_CONFIG.
  - G4 without a pairs table is POLICY_PAIRS_REQUIRED.
  - There is no silent default.
- **FX and v0–v2 unchanged.**
  - Every G4 branch is gated.
  - FX tables, columns, invariants, manifest revision and text are identical.
  - The only reader tightening is that an `incompleteWorkPolicy` key is now refused outside v3-g4. No historical writer emitted that key.
- **Projection and G1 checks unchanged.** The write check order is content, then projection, then the new policy check (CollabOutputs.scala:263-275).
- **Pair candidates against J08.**
  - J08 rows are normalized and deduplicated, and `exceptAll` gives multiset equality on included works.
  - Together with GraphExportReader stage 6 (GraphExportReader.scala:943-985), no divergence escapes both the invariants and the verifier.
- **Whole-work exclusion on an integrity-rejected J08 pair row.** It is conservative and documented. It is a G4-only rule beyond the literal §2 text, and the owner should note it as a policy choice.
- **R4 verifier.**
  - It reads the run through `readVerified` and requires the manifest bytes to be identical before and after.
  - It re-opens J09 and J11 independently and checks lineage per role.
  - It runs the full per-row and per-edge checks listed in record 03.
  - It never reports PASS on a failure, an orphan or a lineage mismatch. Zero edges gives NO_EDGES_NOT_VERIFIED.
  - The driver returns only bounded lists.
  - The required negative tests are present.
- **Manifest v3-g4.** Relabel and tamper cases are refused. The `-v3-g4` name leaves CR-6 F3's pin of the bare `-v3` name untouched.
- **Ownership.** All 12 paths are under `modules/spark/**`, with Scala 2.12 and `core212` only.

## Findings

1. **LOW: a downgrade relabel that drops the block is accepted** (CollabOutputs.scala:740-762, 791-801).
   - A v3-g4 run relabelled v1 (or an unknown revision) with `incompleteWorkPolicy`, and any projection block, deleted reads VERIFIED. A resolved-subset run then looks like an FX run.
   - The R4 verifier fails closed on such a run (R4_NOT_APPLICABLE). This is the unsigned-manifest class (P-L1, CR-6 F3).
   - Cheap close: under v0–v2, require `scope.incompleteWorkRule` = FX-COMPLETE-WORK-1 where present, and refuse the `edge-evidence` and `mention-pair-candidates` outputs.
   - Owner: spark-engineer.
2. **LOW: failing evidence references are truncated to 10 per edge in the per-edge table** (CollabEdgeEvidenceVerifier.scala:70, 682).
   - Record 00 §5 asks for the failing reference and exact reason to be preserved.
   - Remedy: write all failing evidence rows as a second distributed table, or state the truncation.
   - Owner: spark-engineer.
3. **LOW: J11 lineage is bound by identity, not by content** (CollabEdgeEvidenceVerifier.scala:332-370; IncompleteWorkPolicy.scala:239-252).
   - A J11 run directory with the same runId, snapshot, policy SHA and DBLP binding but different completion or authorship content passes the lineage checks.
   - J09 is pinned by its manifest SHA; J11 is not.
   - Remedy: record and compare the J11 completion SHA-256 in `evidence.lineage`, or have SP-G4-2 check the record-01 completion hashes out of band.
   - Owner: spark-engineer.
4. **LOW: the verifier does not re-apply the producer's work-level integrity exclusions** (CollabEdgeEvidenceVerifier.scala:389-419).
   - For non-J09 inputs (for example a test input with a dangling J08 row), evidence citing an excluded work can verify.
   - For J09 inputs this is masked by reader stage 6.
   - The docstring should state the limit, or the verifier should re-derive the exclusions.
   - Owner: spark-engineer.
5. **INFO: completeness is not verified.** An edge removed together with its evidence still passes. TE-G4-2 should cross-check the counts independently. Owner: test-engineer.
6. **INFO: R4 here covers the new Spark-local `edge-evidence-v0` only.** The Phase 5 record 881 residual concerns `GraphEdge` (coauthor-edge-v1) evidence IDs and the `sev1` digest, and must not be claimed closed. Owner: orchestrator (wording).
7. **NIT:** stale doc comment at CollabOutputs.scala:241 (`revisionOf`, now `revisionOfResult`).
8. **NIT:** the G4 researcher summary says "distinct coauthors (C)" without the "resolved" qualifier (CollabGraph.scala:1696).
9. **NIT:** the verifier docstring at line 40 says "exactly one J11 mapping row", but identical duplicate rows pass.
10. **NIT:** the per-edge table is written through `repartition(1)`. This is fine at sample scale.

**Recommendation:** approve SP-G4-1 for SP-G4-2 on frozen bytes. The owner should decide whether findings 1–3 are repaired first or carried as limits. Any repair that changes graph or evidence bytes needs re-freezing and re-review before the cohort runs.

## Orchestrator disposition

- **Repaired before freezing:** LOW 1, 2, 3 and 4, plus NITs 7, 8 and 9, in repair order SP-G4-1R after TE-G4-1 returns.
  - Repairing now costs no cohort rerun, because the cohorts have not run yet.
  - LOW 2 and 3 bear directly on record 00 §5 (preserving every failing reference) and §4 (using the available completion/checksum bindings).
- **Left as is:** NIT 10.
- **Carried to the package:** INFO 5, routed to TE-G4-2 as an independent count cross-check, and INFO 6, as package wording.
