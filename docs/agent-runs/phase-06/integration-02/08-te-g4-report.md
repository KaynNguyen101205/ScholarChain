# TE-G4-1 report (test-engineer), phase-06 integration-02, orchestrator record 05

STATUS: FAILED (the gate has 1 failing test; it exposes a production defect in the R4 verifier, owner spark-engineer. The test stays in place, as the work order requires.)
OWNER: test-engineer
WORK ORDER: TE-G4-1 (docs/agent-runs/phase-06/integration-02/05-te-g4-order.txt; owner order record 00 sections 3 and 5)

## Baseline
- HEAD is b8d56b0521e9d3559d5b7f8623dd1fe67e3408d4, plus the uncommitted SP-G4-1 delta. All 12 files pinned in 04-g4-impl-files.sha256 verified OK before and after this run.
- docs/agent-runs/phase-06/integration-01/commit.txt is untouched: sha256 512d87f5e8b01599af9e24d956087aa7825b82ca0f7c03fc4fb06a8ddabae1d4.
- Scala boundary: all new tests are Scala 2.12 Test sources compiled into sbt project `sparkAnalytics`, using core212 and modules/spark classes only. Nothing is Scala 3.
- I did not read record 03 until my tests were written.

## FILES CREATED (all under tests/**)
| File | SHA-256 |
|---|---|
| tests/adversarial/spark/src/test/scala/scholarchain/spark/adversarial/g4/TeG4Support.scala | 4c3b013c3ee97ead97317273ee0ffa00074bdbf02f55c0e23687eefd63cad7a1 |
| tests/adversarial/spark/src/test/scala/scholarchain/spark/adversarial/g4/TeG4PolicySpec.scala | 2efa2e9c8e016911b03e63a4a7709d3e938d9ca2030acc07f1729bded5500a3e |
| tests/adversarial/spark/src/test/scala/scholarchain/spark/adversarial/g4/TeG4ManifestSpec.scala | 49559cc39de6b6253472f40a759c1df09352600fb42c0f476f00186386c67431 |
| tests/adversarial/spark/src/test/scala/scholarchain/spark/adversarial/g4/TeG4R4VerifierSpec.scala | c02b8a988d8c956ae2758fbcc41daed60138258514c1fb1f5d110db3eff5cde3 |

Also created: this report and the logs under tests/target/phase06-int/te-g4/logs/ (git-ignored).

## FILES MODIFIED
None. There were no production, docs, build or module-test edits.

## COMMANDS RUN (JDK 17, one sbt at a time)
1. `sbt -java-home /usr/lib/jvm/java-17-openjdk-amd64 "sparkAnalytics/Test/compile"` gave exit 0. Log: logs/01-test-compile-1.log.
2. `sbt ... "sparkAnalytics/testOnly scholarchain.spark.adversarial.g4.*"` was an iteration run. It gave 38 passed and 4 failed. Three of those failures were mistakes in my own tests:
   - R-01 expected evidence-row count: 11, not 12.
   - R-06 closure was not serializable.
   - F-01 expected counts were (4, 2, 2, 1, 1).
   I fixed those test-side errors. R-09 is the defect. Log: logs/02-new-specs-1.log.
3. The gate: `sbt ... "sparkAnalytics/Test/compile" "sparkAnalytics/testOnly scholarchain.spark.adversarial.g1.* scholarchain.adversarial.spark.collab.* scholarchain.spark.collab.G4ResolvedPairsSpec scholarchain.spark.collab.EdgeEvidenceVerifierSpec scholarchain.spark.adversarial.g4.*" "sparkAnalytics/scalafmtCheckAll"`.
   - Test/compile passed.
   - testOnly: 12 suites, 182 passed, 1 failed, 3 canceled. Run took 59 min 5 s. sbt exit 1.
   - Because testOnly failed, sbt did not run the scalafmtCheckAll step.
   - Log: logs/03-gate-1.log.
4. `sbt ... "sparkAnalytics/scalafmtCheckAll"` run on its own gave exit 0 (success). Log: logs/04-scalafmt-1.log.

Not run, as the order requires: sbt check, full sparkAnalytics/test, any real cohort, network or AWS.

## TEST RESULTS (gate run, per spec)
| Spec | Pass | Fail | Cancel |
|---|---|---|---|
| TeG1ResolutionMappingSpec | 18 | 0 | 0 |
| TeProjResolutionMappingProjectionSpec | 20 | 0 | 0 |
| Te1CoreFixtureSpec (FX oracle, unchanged) | 33 | 0 | 0 |
| Te1MappingContentSpec | 13 | 0 | 2 |
| Te1ReaderContractSpec | 13 | 0 | 1 |
| Te1NewGraphsSpec | 11 | 0 | 0 |
| Te1AdversarialInputSpec | 8 | 0 | 0 |
| G4ResolvedPairsSpec (implementer) | 12 | 0 | 0 |
| EdgeEvidenceVerifierSpec (implementer) | 13 | 0 | 0 |
| TeG4PolicySpec (new) | 21 | 0 | 0 |
| TeG4ManifestSpec (new) | 5 | 0 | 0 |
| TeG4R4VerifierSpec (new) | 15 | 1 | 0 |
| Total | 182 | 1 | 3 |

The 3 cancels are pre-existing assumption guards for local historical runs that are absent (runs 60690/60691, run pair A/B). They are not G4-related.

### New test names
TeG4PolicySpec:
- O-01 owner fixture: A-B kept, supported by the work; A-U and B-U excluded
- O-02 exactly one incomplete work and two unresolved-endpoint pair exclusions; U kept as evidence; resolved-subset team size is 2
- O-03 owner fixture under FX-COMPLETE-WORK-1: the work is excluded and there is no edge
- M-00 the mixed fixture passes every invariant
- M-01 every candidate has its owner-rule status (oracle, plus hand counts 23 = 10 kept + 9 unresolved + 3 self + 1 on excluded)
- M-02 each non-ACCEPTED status (UNRESOLVED, CONFLICT, REJECTED, UNCOVERED) excludes only its own pairs; counts per endpoint status
- M-03 integrity-rejected mention or J08 pair rows exclude the whole work; no repair; identity status never excludes a work
- M-04 canonical self-pair removal and within-work consolidation (weight = distinct works)
- M-05 edges per window match the oracle (weight, works, first/last year, ce1 ID)
- M-06 J11 researcher IDs are unchanged
- M-07 malformed or conflicting mapping rows still refuse the run (8 cases)
- M-08 unknown policy names, and G4 combined with the fixture authorization, give INVALID_CONFIG; G4 without J08 pairs gives POLICY_PAIRS_REQUIRED
- M-09 no silent default: a RESOLUTION mapping or real input without G4 is refused; the authorization flag alone gives FX, never G4
- M-10 CLI: no flag gives exit 3; G4 plus the flag, a bad name, or a missing value gives exit 2
- M-11 CLI: G4 builds the owner fixture from a J11 run read by the production reader (v3-g4, COMPLETE)
- M-12 a missing J08 pair on an included work makes invariants fail; the run is not COMPLETE
- M-13 FX default and explicit FX give identical tables; the FX rule is unchanged; no G4 tables or columns
- X-01 team-size metrics are labelled RESOLVED_SUBSET and match the oracle
- X-02 summaries never call a resolved-subset team complete
- X-03 per-window coverage, exclusions by cause, and unresolved-mention evidence are retained
- X-04 count families stay apart (manifest counts are exact; edges, weight and works are separate)

TeG4ManifestSpec:
- F-01 v3-g4 is written for G4 only (projected and fixture mappings), with block, lineage and counts, and verifies
- F-02 FX v1 and v2 runs are unchanged with no block and verify; a v0 relabel still verifies
- F-03 the block is refused under v2, v1, v0, bare v3, or no revision, and when added to v1 or v2
- F-04 23 tamperings of the v3-g4 block are refused as VERIFY_MANIFEST_MALFORMED
- F-05 the writer refuses a G4 result without lineage, with another run's lineage, or missing either evidence table (POLICY_RECORD_INVALID)

TeG4R4VerifierSpec:
- R-00 / R-00b: the positive case is a full-coverage PASS (11/11 edges, 14 rows). All 13 lineage roles pass, with four distinct run IDs. The written summary and per-edge table match, and an existing output is refused.
- Every negative below runs on bytes that `readVerified` still accepts. The run is either re-sealed with a consistent manifest or re-bound to different inputs, so only R4 can catch the problem.
  - R-01 missing evidence (re-sealed): EDGE_WITHOUT_EVIDENCE on one edge; EDGE_WEIGHT_MISMATCH, EDGE_SUPPORTING_WORKS_MISMATCH and EDGE_FIRST_YEAR_MISMATCH on another.
  - R-02 missing evidence (re-bound J08 pairs): EVIDENCE_J08_PAIR_MISSING on both EF edges.
  - R-03 wrong run binding, 9 roles each re-bound alone (J09 export run, J09 manifest SHA, DBLP_EXTRACT run, DBLP_EXTRACT snapshot, J11 run, J11 run given the DBLP run ID, J11 snapshot, J11 snapshot absent, policy): the exact failing lineage roles, and all 11 edges FAILED with EVIDENCE_LINEAGE_MISMATCH.
  - R-04 per-row lineage on 10 edges, one column each: exactly those 10 edges fail with EVIDENCE_LINEAGE_MISMATCH.
  - R-05 wrong endpoint, two cases:
    - consistent re-point: EVIDENCE_ENDPOINT_AUTHORSHIP_MISSING, EVIDENCE_ENDPOINT_NOT_SUPPORTED, EVIDENCE_RECORDED_MAPPING_MISMATCH
    - row only: EVIDENCE_ENDPOINT_MISMATCH
  - R-06 wrong endpoint via a re-bound J11 mapping: the same three codes on both AB edges.
  - R-07 wrong year via re-bound J09: EVIDENCE_WORK_YEAR_MISMATCH, EVIDENCE_WORK_OUTSIDE_WINDOW and EDGE_FIRST/LAST_YEAR_MISMATCH on the expected edges.
  - R-08 window/year re-sealed, three cases:
    - recorded year: EVIDENCE_WORK_YEAR_MISMATCH
    - window bounds: EVIDENCE_WINDOW_MISMATCH
    - contribution moved into the wrong window: EVIDENCE_WORK_OUTSIDE_WINDOW
  - R-09 DEFECT-PROBE: an edge supported only by a policy-excluded work. FAILS (see below).
  - R-10 adversarial rows, five cases:
    - J08 pair of another work: J08_PAIR_MISSING, MAPPING_MISSING, MENTION_NOT_ON_WORK
    - self-pair: SELF_PAIR, ENDPOINT_NOT_SUPPORTED
    - UNRESOLVED mention recorded as ACCEPTED: NOT_ACCEPTED, RECORDED_MAPPING_MISMATCH, ENDPOINT_NOT_SUPPORTED
    - foreign edge ID: EDGE_ID_MISMATCH
    - swapped endpoints: EDGE_ID_MISMATCH, EDGE_SELF_PAIR_OR_ORDER, EVIDENCE_ENDPOINT_MISMATCH, EVIDENCE_ENDPOINT_NOT_SUPPORTED
  - R-11 duplicates, three cases:
    - inflated weight with a repeated work: EDGE_DUPLICATE_CONTRIBUTION, EDGE_WEIGHT_MISMATCH
    - duplicated row: EVIDENCE_DUPLICATE_ROW
    - orphan evidence key: counted, EVIDENCE_WITHOUT_EDGE
  - R-12 a zero-edge run gives NO_EDGES_NOT_VERIFIED, never PASS; adding orphan evidence gives FAIL.
  - R-13 refusals:
    - an FX v1 run gives R4_NOT_APPLICABLE
    - no J08 pairs gives R4_J08_PAIRS_UNAVAILABLE
    - a run with a tampered block gives VERIFY_MANIFEST_MALFORMED
  - R-14 CLI exit codes: 0 for PASS; 1 for FAIL and for zero edges; 2 for usage errors; 3 for refusals.

## DEFECT FOUND (failing test kept)
TeG4R4VerifierSpec R-09, owner spark-engineer (modules/spark/.../collab/CollabEdgeEvidenceVerifier.scala).

**What happens:** R4 marks an edge VERIFIED even when its only supporting work is one that G4 EXCLUDES. In the test, the work r4/w6 (A, E) has an integrity-rejected J08 pair row (YEAR_MISMATCH), so the run correctly gives it INCOMPLETE_INTEGRITY_REJECTED_PAIR. I added an A-E edge in 2021-2021, supported only by w6, plus a matching evidence row, and re-sealed the run consistently. `readVerified` accepted it, and R4 returned the edge as VERIFIED. Observed: `Expected "[FAIL]ED", but got "[VERIFI]ED"`.

**Cause:** R4 derives "canonical authorship" from all J09 mention rows joined to ACCEPTED J11 mappings. It also resolves J08 pairs and years from all input rows, including integrity-rejected ones. It never applies the policy's work exclusion. That covers integrity-rejected mention or J08 pair rows, and by the same code path also NO_AUTHOR_MENTIONS works.

**Why it matters:** record 00 section 5 requires endpoints to have canonical authorship on the work. Under G4, canonical authorship exists only on INCLUDED works, so a construction bug that let an excluded work's pair into the output would pass R4. This gap is not listed among the verifier's limits in record 03.

The same root cause very likely applies to a mention-level integrity rejection, but I did not test that case separately.

## VALIDATION RESULTS
- Owner fixture (record 00 section 3):
  - A-B is kept, with weight 1, supported by g4/abu, and its evidence names the J08 pair.
  - A-U and B-U are PAIR_EXCLUDED_UNRESOLVED_ENDPOINT.
  - g4.works.incomplete = 1 and unresolved-endpoint exclusions = 2.
  - This holds both with the fixture mapping and on the CLI path with a J11 run read by the production ResolutionReader and DBLP projection.
- FX-COMPLETE-WORK-1 is unchanged:
  - Te1CoreFixtureSpec (pre-G4 oracle) passes 33/33.
  - Default and explicit FX give identical outputs.
  - FX runs still publish v1 or v2 with no block.
- Every policy expectation was cross-checked against an oracle written in the spec from the owner rule.

## ASSUMPTIONS
- "null/UNCOVERED" means the null J11 resolution that the projection maps to UNCOVERED. A null in a MappingRow is malformed and gives MAPPING_ROW_INVALID, which M-07 covers.
- Excluding a whole work for an integrity-rejected J08 pair row is the implementer's reading (record 03 item 430.1). I tested the behavior as implemented. Whether the owner wants this rule is an owner decision.
- I treat the re-sealed-manifest rewrite as within R4's threat model, because the manifest is documented as unsigned.

## RISKS
- The R4 gap above (R-09).
- `readVerified` does not cross-check `incompleteWorkPolicy.counts.edgeEvidenceRows` against the edge-evidence row count. This was observed while writing the reseal helper and not tested; it is low risk.
- R4 does not check `workMentionPairCount` consistency, and it does not check completeness (documented).
- The J11 run fixture uses golden non-AUTHORSHIPS artifacts that are not mutually consistent. The reader recomputes no invariant, as in TE-PROJ.
- Synthetic fixtures only; there is no real-cohort evidence.
- FX on an integrity-rejected J08 pair row fails its own cross-check invariant. I avoided that case in M-13 by excluding w8; it is pre-existing behavior, outside scope.
- The gate takes about 59 min on this host.

## MANUAL ACTION REQUIRED
- Route R-09 to spark-engineer.
- After the repair, rerun the focused gate and the affected cohort R4 verifications.
- The Stop hook (verify-tests-ran.sh) reports a stale `.claude/.last-test-run` caused by the uncommitted SP-G4-1 production changes. The work order forbids me from running `sbt check`. Refreshing the marker belongs to the source-changing agent or the orchestrator's final checks.

BLOCKED-ON OWNER: spark-engineer (R-09 defect in CollabEdgeEvidenceVerifier)
BLOCKED-ON EVIDENCE: tests/target/phase06-int/te-g4/logs/03-gate-1.log (the R-09 failure line); test source TeG4R4VerifierSpec.scala, test R-09
NEXT GATE: spark-engineer repair, then a TE-G4 focused gate rerun, then code-reviewer
