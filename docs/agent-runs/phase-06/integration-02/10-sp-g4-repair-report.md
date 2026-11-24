# SP-G4-1R report (spark-engineer), phase-06 integration-02, orchestrator record 09

STATUS: BLOCKED-ON (partial). R1, R2, R3, R4 and R6 are done. R5's other table-confirmable counts are done. R5's first item, the `readVerified` cross-check of `counts.edgeEvidenceRows` against the `edge-evidence` row count, is BLOCKED-ON test-engineer: implementing it would make R-09 and five other test-engineer tests fail. The focused gate exited 0 with 464 passed, 0 failed and 3 canceled (the historical-run guards that were already there). All 7 R1-R3 mutants were killed.

OWNER: spark-engineer

WORK ORDER: SP-G4-1R (docs/agent-runs/phase-06/integration-02/09-sp-g4-repair-order.txt; it acts on findings 07 CR-G4-1 and 08 TE-G4-1, R-09)

SCALA BOUNDARY: sbt project `sparkAnalytics`, Scala 2.12, `core212` only. Only `modules/spark/**` was edited. `checkScalaBoundary` came back clean: 9 projects, 27 classpaths.

## Repairs

### R1: the verifier re-derives the policy's work-level exclusions (TE R-09, CR LOW 4)

**What changed.** The new `CollabEdgeEvidenceVerifier.policyWorks(input)` re-derives the exclusions of G4-RESOLVED-PAIRS-v0 from the re-opened J09 input alone. It reads the works, the mention rows and the J08 pair rows. It never reads the run's own work-inclusion or candidate tables.

A work is INCLUDED only when all of these hold:
- Its work row is valid: the ID grammar holds, there is exactly one distinct row, and the year is null or in [MinYear, MaxYear].
- It has no integrity-rejected mention row. A mention row is rejected for an invalid ID, a conflicting mention ID, a negative position, a dangling work, or a year mismatch.
- It has no integrity-rejected J08 pair row. A pair row (normalized and distinct) is rejected as a self-pair, as a dangling mention (not a valid mention of its work), or for a year mismatch.
- It has at least one mention row. Otherwise it is NO_AUTHOR_MENTIONS.

Canonical authorship, the J08 pairs and the work years that the row and edge checks use now come from INCLUDED works only.

**New reason code.** `EVIDENCE_WORK_EXCLUDED_BY_POLICY` (row level). It is added to `ReasonCodes` after `EVIDENCE_DUPLICATE_ROW`.
- A row on an excluded work also reports the facts the policy gives that work none of: no year, no J08 pair and no canonical authorship. So it adds `EVIDENCE_WORK_YEAR_MISMATCH`, `EVIDENCE_WORK_OUTSIDE_WINDOW`, `EVIDENCE_J08_PAIR_MISSING`, `EVIDENCE_ENDPOINT_AUTHORSHIP_MISSING`, and on the edge `EDGE_FIRST/LAST_YEAR_MISMATCH`. This is documented in the docstring.
- New verifier-local label: `WORK_ROW_INTEGRITY_REJECTED`. It covers a J09 work whose own row is rejected; the producer puts such a work in rejected-records and never in work-inclusion.

**Classes covered, each with a feature test** (G4RepairSpec "R1 negative"):
- **Rejected mention row: covered.** Work y1 has C's row dated 2020 and only the A-B J08 pair, so the mention rejection is its only reason. Before this repair, evidence on y1 VERIFIED; mutant M10 shows this.
- **Rejected J08 pair row: covered.** Work y2 has a dangling J08 row. Test-engineer's R-09 (w6, YEAR_MISMATCH) also covers this class.
- **NO_AUTHOR_MENTIONS: covered.** Work y4 has no mention row. Its evidence was already failing before R1, because an evidence row needs two mentions on the work. It now also reports the explicit code, and its failing-evidence row shows `workPolicyExclusionReasons=[NO_AUTHOR_MENTIONS]`.

**Agreement with the producer.** The positive test "R1 positive" checks that the re-derived inclusion and reasons equal the producer's work-inclusion for every work the producer lists (y1, y2, y3, y4, y6). It also checks the y5 label (WORK_ROW_INTEGRITY_REJECTED plus INCOMPLETE_INTEGRITY_REJECTED_MENTION).

**R-09 passes unchanged** (gate, TeG4R4VerifierSpec 16/16). TE file SHA-256s are unchanged; see Validation.

### R2: every failing evidence reference is preserved (CR LOW 2)

**New distributed table** `failing-evidence` (`CollabEdgeEvidenceVerifier.FailingEvidenceTable`). It holds every failing evidence row, including rows of orphan keys. `Result` now has a third field, `failingEvidence: DataFrame`. `write` writes the table by executors with `.write.parquet` (no `repartition(1)`) beside `edge-verification`.

Schema (`FailingEvidenceColumns`, also listed in the summary JSON):

| Column | Type | Content |
|---|---|---|
| `window` | string | window ID |
| `edgeId` | string | edge ID |
| `edgePresent` | bool | false for an orphan key |
| `researcherA` | string | evidence endpoint |
| `researcherB` | string | evidence endpoint |
| `workId` | string | supporting work |
| `mentionIdA` | string | mention A |
| `mentionIdB` | string | mention B |
| `evidenceRef` | string | the evidence reference |
| `rowReasons` | array<string> | sorted, exact |
| `workPolicyExclusionReasons` | array<string> | re-derived policy reasons for the work |
| `graphRunId` | string | graph run |
| `verifierVersion` | string | verifier version |

**Summary JSON** adds a `failingEvidence` object: `table`, `rows` (= `failingEvidenceRows`), `completeness`, `perEdgePreviewLimit` (10) and `columns`. The render line now reads `evidence rows N (failing M, all in table failing-evidence)`.

**Per-edge table unchanged.** Its schema and the reason order inside its refs are the same as before. Its `failingEvidenceRefs` is now documented as a bounded preview: the first 10 in sorted order.

**Driver.** No new collect; the driver still gets counts and the bounded lists only.

**Test** (G4RepairSpec "R2"): 11 failing rows on one edge.
- The table holds exactly the 11 references, each with the hand-derived exact reason set.
- The preview holds 10, and the per-edge count is 11.
- The written table reads back 11 rows, and the summary records the table name and 11.

### R3: J11 content pin (CR LOW 3)

**Reader.** `ResolutionReader` (modules/spark) now keeps `ValidatedResolution.completionSha256`. It is the `sha256:`+hex of exactly the completion bytes that read (a) decoded, taken from the same single read with no second read and no second parser. The change is additive: no check, refusal or order in the reader changed, and `CheckedRun` gains the field. This touches the Phase 5 accepted reader; see RISKS.

**Lineage.** `EvidenceLineage` gains `resolutionCompletionSha256` and `dblpExtractCompletionSha256`, with default None so existing `copy` and positional callers keep compiling. `EvidenceLineage.completionPinsOf(mapping)` fills them for a `ResolutionMappingSource`:
- the reader's completion SHA-256;
- the DBLP_EXTRACT upstream `completionSha256` exactly as the completion states it. This is available with no new parsing. It is a recorded statement: no DBLP_EXTRACT run is reopened.

Both are None for any other mapping.

**Manifest v3-g4.** `incompleteWorkPolicy.evidence.lineage` records both keys. `G4Manifest.manifestProblem` requires:
- both keys present, each a string or null;
- each value `sha256:` plus 64 lowercase hex;
- both null exactly when `resolutionSnapshot` is null.

The evidence-row schema is unchanged; the pins are not stamped on rows.

**Verifier.** The new `contentLineageChecks` runs two pin checks, `j11.completionSha256` and `dblpExtract.completionSha256`. It compares each recorded value against `completionPinsOf(bound.mapping)` of the re-opened run.
- The results go in `Summary.contentLineage`, a new field defaulting to empty, rendered as `lineage-content PASS|FAIL ...` and written to JSON as `contentLineage`.
- A failed pin is a lineage failure of the run: status FAIL plus the note `lineage content mismatch: ...`. Per-edge results are unchanged.
- A bound mapping that is not a `ResolutionMappingSource` has a null pin, so it fails closed against a recorded pin.
- The pins are kept apart from `Summary.lineage` because TE R-00 pins the exact 13 lineage roles. That vector is unchanged.

**Tests** (G4RepairSpec "R3 ..." x2):
- The reader's SHA-256 equals the file's.
- The manifest records the reader value and the stated DBLP value, and the verifier reports PASS.
- A second J11 run with the same runId, snapshot, policy and DBLP binding, but a different SOURCE_NORMALIZE upstream SHA: all 13 roles pass and 9/9 edges verify, but `j11.completionSha256` fails and the status is FAIL.
- A DBLP_EXTRACT upstream SHA changed: both pins fail.
- A non-`ResolutionMappingSource` bound mapping fails closed.
- A null, missing or malformed pin is VERIFY_MANIFEST_MALFORMED.
- Fixture-mapping runs record null pins and pass.

### R4: pre-G4 revisions refuse G4 relabels (CR LOW 1)

The new rule `CollabOutputs.preG4RuleProblem` runs under v0, v1 and v2 only. The result is VERIFY_MANIFEST_MALFORMED when either holds:
- `scope.incompleteWorkRule`, where present, is not a value in `PreG4IncompleteWorkRules` (a non-string value included);
- the outputs declare `edge-evidence` or `mention-pair-candidates`.

**DEVIATION, stated.** v1 and v2 accept only `FX-COMPLETE-WORK-1`. v0 also accepts `FX-COMPLETE-WORK-0`, because real historical local-prep v0 manifests carry it. Evidence: runs 60680 to 60683 under ~/ScholarChain-phase06/modules/spark/target/phase06-local-run/{synthetic,s2}. A scan of local collab manifests found the key/value pair `"incompleteWorkRule":"FX-COMPLETE-WORK-0"` 177 times, nearly all in test outputs of that worktree. The literal R4 text would have refused those historical v0 manifests, against the order's "historical manifests must keep verifying unchanged". G4-RESOLVED-PAIRS-v0 is refused under every pre-G4 revision.

**What remains accepted, exactly:**
- a v0 manifest with no `scope` object or no rule key, and no G4-only outputs (its original rules);
- v0 with FX-COMPLETE-WORK-0 or FX-COMPLETE-WORK-1;
- v1 and v2 with FX-COMPLETE-WORK-1 under their earlier rules;
- any manifest whose `schemaVersion` is an unknown string, a non-string or absent, with no block and no projection key. There are still no revision rules for these (CR-6 F3, no allow-list), so a G4 run relabelled `-v9` or with no revision, block removed, still reads VERIFIED. The R4 verifier refuses it as R4_NOT_APPLICABLE.
- a fully consistent downgrade: relabelled v1, rule set to FX, block removed, and the G4 tables removed together with their files. This is the unsigned-manifest class (P-L1).

The last two cases are asserted as tests so that the limit is visible.

**Historical manifests unchanged:**
- FX v1, v1-as-v0, v0 with FX-COMPLETE-WORK-0, and v0 with no rule all verify (G4RepairSpec "R4: historical").
- In the gate: TeG4ManifestSpec F-02/F-03 5/5, Te1ReaderContractSpec 13/13, Te1MappingContentSpec 13/13, ReaderHardeningSpec 17/17, MappingContentSpec 14/14, ResolutionMappingProjectionSpec 19/19.
- The on-disk historical cases (7a)/(7b) and the Run A/B contract stay CANCELED here because the runs are absent from this worktree, as before.

### R5: readVerified count cross-check (TE risk), PARTIAL

**Done.** The new `g4CountProblem` runs for v3-g4 only, after the existing step 10. A mismatch is VERIFY_ROW_COUNT_MISMATCH, an existing code. Each count is recounted from the verified, materialized frame with count jobs only, in VerifyJobGroupId:
- `mentionPairCandidates`: rows of `mention-pair-candidates`;
- `pairsOnExcludedWorks`, `pairsExcludedUnresolvedEndpoint`, `pairsExcludedCanonicalSelfPair` and `pairsKept`: that table's rows by `pairStatus`;
- `worksComplete` and `worksIncomplete`: INCLUDED rows of `work-inclusion` by `resolutionCoverage`.

Test (G4RepairSpec "R5"): four tamperings are refused while the reconciliation still holds:
- worksComplete +1;
- worksIncomplete +1;
- one candidate moved from on-excluded to self-pair;
- candidates +1 with on-excluded +1.

**NOT done (BLOCKED-ON test-engineer).** The `counts.edgeEvidenceRows` check against the `edge-evidence` row count. The conflicting assertion is in `tests/adversarial/spark/src/test/scala/scholarchain/spark/adversarial/g4/TeG4R4VerifierSpec.scala`, helper `tampered` (lines 273-282):
- it fails with `fail("readVerified must still accept the re-sealed copy: " + f)` whenever `readVerified` refuses;
- `TeG4.reseal` (TeG4Support.scala:347-418) rewrites a table's files, digests and `outputs[].rows` but not `incompleteWorkPolicy.counts.edgeEvidenceRows`.

So the check would refuse every re-sealed copy whose evidence row count changes. The affected tests are R-01, R-08, R-09 (the acceptance criterion), R-11, R-12 and R-14.

**Also not cross-checked.** The per-endpoint-status counts, `workContributions` and `consolidatedDuplicateMentionPairs`. These need joins, not a recount of one table.

### R6: NITs

- **NIT 7.** The `CollabOutputs.write` doc now names `revisionOfResult(result)` and the G4 policy-record rule.
- **NIT 8.** The G4 researcher summary now says "%d distinct resolved coauthors (C)". The FX text is unchanged (KnownGraphSpec 27/27; G4RepairSpec "R6: ... resolved").
- **NIT 9.** I changed the text to match the check, not the check. The docstring now says each mention has exactly one DISTINCT J11 mapping (workId, resolution, researcherId). Identical duplicate rows count once, matching the producer's `dropDuplicates`; two different rows are EVIDENCE_MAPPING_AMBIGUOUS. Test: G4RepairSpec "R6: exactly one DISTINCT ...". A duplicated identical row gives PASS; a second distinct row gives EVIDENCE_MAPPING_AMBIGUOUS on both B-C edges.
- **NIT 10.** Left as is, per the disposition.

**Other doc fix.** `ResolutionMappingSource` PINNING doc (doc only): the sentence "the completion's own bytes are not hashed or recorded" became stale with R3 and is updated.

## FILES CREATED
- `/home/namkhanh/ScholarChain-phase06-integration/modules/spark/src/test/scala/scholarchain/spark/collab/G4RepairSpec.scala`, SHA-256 `6998cd41899111667fe2bda174463d068d4912a576c0ea1dbec143649cd5d56a`
- Non-source, under the git-ignored target: `modules/spark/target/phase06-int/g4/mutate-r.py`, logs 12-22 and the mutation logs, and this report.

## FILES MODIFIED (all under modules/spark/src/main/scala/scholarchain/spark/)

| File | SHA-256 | Note |
|---|---|---|
| `ResolutionReader.scala` | `5c7b707ca694e241b7fe3af8b3216a8bb699e4688f99cc4e6dabe9ca47e3a15b` | R3, additive. Tracked; not in the SP-G4-1 12 |
| `collab/ResolutionMappingSource.scala` | `6f22c613e107c862ac7bda047321e048d3f64335cc14aa6ff1232fd7c39c5f9c` | doc only. Tracked; not in the SP-G4-1 12 |
| `collab/CollabEdgeEvidenceVerifier.scala` | `0c0729aceda37f070283e0c7fb2e69e28149a3a76e457eba27d40fba1a680a32` | R1, R2, R3, NIT 9 |
| `collab/CollabOutputs.scala` | `2822e7b8775ace5d01f7bc3b4943f9fdb096b6375a3ad8bd8c36592562168873` | R4, R5, NIT 7 |
| `collab/G4Manifest.scala` | `8e9f746d64c1f12efd11735daff71087bc65193ef377c3b35cf6c54183d8fe9f` | R3 |
| `collab/IncompleteWorkPolicy.scala` | `db070e047802a52911c62919ab07afa314c00fb7955ef3eb46414cf69c28f7fa` | R3: `EvidenceLineage` |
| `collab/CollabGraph.scala` | `b6d54b46723eb627db29ab78df3747a72763d90ca3f696f3f61a7c6c61602339` | NIT 8 text only |

Against pin file 04: 7 entries are OK and 5 differ. The 5 that differ are exactly the files I modified: CollabGraph, CollabOutputs, CollabEdgeEvidenceVerifier, G4Manifest and IncompleteWorkPolicy. The delta is now 15 files: the 12 pinned, plus ResolutionReader, ResolutionMappingSource and G4RepairSpec.

## COMMANDS RUN
JDK 17 throughout, `sbt -java-home /usr/lib/jvm/java-17-openjdk-amd64 ...`, one sbt at a time. Logs are in `modules/spark/target/phase06-int/g4/logs/`.

1. `"sparkAnalytics/compile"`: exit 0 (12-compile-1.log).
2. `"sparkAnalytics/Test/compile"`: exit 1, then exit 0 after adding a missing import in my new spec (13-test-compile-1/2.log).
3. `"sparkAnalytics/testOnly scholarchain.spark.collab.G4RepairSpec"`: exit 0, 10/10 (14-repair-spec-1.log).
4. `"sparkAnalytics/scalafmtOnly <my 6 main files>" "sparkAnalytics/Test/scalafmtOnly <G4RepairSpec>"`: exit 0 (15-fmt-1.log). This touched only my files; no tests/** file was formatted.
5. GATE, as ordered: `checkScalaBoundary "sparkAnalytics/Test/compile" "sparkAnalytics/testOnly scholarchain.spark.collab.* scholarchain.spark.Resolution* scholarchain.spark.adversarial.g1.* scholarchain.spark.adversarial.g4.* scholarchain.adversarial.spark.collab.*" "sparkAnalytics/scalafmtCheckAll"`.
   - Result: exit 0. 31 suites, 464 succeeded, 0 failed, 3 canceled. Took 51 min 45 s (20-gate-1.log).
   - Caveat: after the gate's compile step I made a doc-only rewrap of the ResolutionMappingSource comment. Its final bytes were recompiled and format-checked in step 7.
6. Mutation check: `python3 -I modules/spark/target/phase06-int/g4/mutate-r.py` exited 0 (21-mutation-r-run.log, mutation-r-summary.txt). Pre-run SHA-256s are in 21-mutation-r-pre.sha256, and every source was restored (0 mismatches).
7. Confirmation on the final bytes after restore: `checkScalaBoundary "sparkAnalytics/Test/compile" "sparkAnalytics/testOnly scholarchain.spark.collab.G4RepairSpec" "sparkAnalytics/testOnly scholarchain.spark.adversarial.g4.TeG4R4VerifierSpec -- -z R-09" "sparkAnalytics/scalafmtCheckAll"`. Exit 0: 10/10, R-09 1/1, format clean (22-final-confirm-1.log).

NOT run, per the order: sbt check, full test, any cohort, network or AWS. No commit, stage or push.

## TEST RESULTS (gate 20-gate-1.log, pass/fail/cancel)

| Suite | Pass/fail/cancel |
|---|---|
| G4RepairSpec (new) | 10/0/0 |
| EdgeEvidenceVerifierSpec | 13/0/0 |
| G4ResolvedPairsSpec | 12/0/0 |
| TeG4R4VerifierSpec | 16/0/0 (R-09 passes) |
| TeG4PolicySpec | 21/0/0 |
| TeG4ManifestSpec | 5/0/0 |
| TeG1ResolutionMappingSpec | 18/0/0 |
| TeProjResolutionMappingProjectionSpec | 20/0/0 |
| Te1CoreFixtureSpec | 33/0/0 |
| Te1MappingContentSpec | 13/0/2 |
| Te1ReaderContractSpec | 13/0/1 |
| Te1NewGraphsSpec | 11/0/0 |
| Te1AdversarialInputSpec | 8/0/0 |
| ResolutionReaderSpec | 53/0/0 |
| ResolutionReaderFifoSpec | 15/0/0 |
| ResolutionAcceptanceSpec | 16/0/0 |
| ResolutionMappingSourceSpec | 27/0/0 |
| ResolutionMappingProjectionSpec | 19/0/0 |
| MappingContentSpec | 14/0/0 |
| ReaderHardeningSpec | 17/0/0 |
| KnownGraphSpec | 27/0/0 |
| InputIntegritySpec | 19/0/0 |
| UncertaintySpec | 26/0/0 |
| FailClosedSpec | 8/0/0 |
| S2EndToEndSpec | 8/0/0 |
| CollabGraphJobSpec | 5/0/0 |
| ProvenanceRulesSpec | 6/0/0 |
| CommunityReproducibilitySpec | 4/0/0 |
| RealInputGateSpec | 4/0/0 |
| AqeOnSpec | 2/0/0 |
| NoCollectSpec | 1/0/0 |

The 3 cancels are the old assumption guards for absent historical runs (60690/60691, run pair A/B).

**Mutation (R1-R3).** Each mutant was killed by an assertion, never by a compile error:

| Mutant | What it does | Tests that failed |
|---|---|---|
| M10 | policy ignored (all works included, no exclusion code) | TE R-09 (`Expected "[FAIL]ED", but got "[VERIFI]ED"`, TeG4R4VerifierSpec.scala:670) and G4RepairSpec R1 negative |
| M11 | mention-rejection class removed | R1 negative |
| M12 | EVIDENCE_WORK_EXCLUDED_BY_POLICY removed | R1 negative |
| M13 | failing table limited to 10 | R2 (`Expected 11, but got 10`) |
| M14 | content pin not compared | R3 (`Expected "[FAIL]", but got "[PASS]"`) |
| M15 | pin not recorded in the manifest | R3 |
| M16 | reader hashes other bytes | R3 |

## VALIDATION RESULTS
- Owner fixture, FX and v0-v2 behavior:
  - FX outputs: Te1CoreFixtureSpec 33/33 and KnownGraphSpec 27/27 pass, and FX summary text is unchanged.
  - v0-v2 change only by the R4 tightening.
  - Refusal and exit codes: unchanged. R5 uses the existing VERIFY_ROW_COUNT_MISMATCH.
  - G4 rule: unchanged (TeG4PolicySpec 21/21, G4ResolvedPairsSpec 12/12).
- Output invariants:
  - Every G4 build in the new tests passes its invariants.
  - The honest R1 fixture verifies PASS (2/2 edges).
  - The J11 fixture verifies PASS (9/9 edges).
- Output schemas changed:
  - the new `failing-evidence` table (above);
  - verifier summary JSON adds `failingEvidence` and `contentLineage`, and `reasonCodes` gains one code;
  - v3-g4 manifest `evidence.lineage` adds `resolutionCompletionSha256` and `dblpExtractCompletionSha256`.
  - Unchanged: the edge-evidence, candidates and work-inclusion schemas, and the per-edge `edge-verification` schema.
- Untouched files:
  - `docs/agent-runs/phase-06/integration-01/commit.txt`: sha256 `512d87f5e8b01599af9e24d956087aa7825b82ca0f7c03fc4fb06a8ddabae1d4`.
  - Test-engineer files keep their record-08 SHA-256s: TeG4Support `4c3b013c…cad7a1`, TeG4PolicySpec `2efa2e9c…500a3e`, TeG4ManifestSpec `49559cc3…c67431`, TeG4R4VerifierSpec `c02b8a98…cde3`.
  - No tests/** or docs/** file was edited, and no core or build file.

## ASSUMPTIONS
- "Derive work years only from included works" is read literally, so a row on an excluded work also reports the year, window, J08 and authorship facts it lacks. The root cause is the explicit code plus `workPolicyExclusionReasons`.
- A pre-G4 revision keeps every historically written fixture-rule label; for v0 that includes FX-COMPLETE-WORK-0 (see the R4 deviation).
- The J11 pin is the SHA-256 of the completion file bytes, as `sha256:`+hex, matching the reader's completion format. The DBLP_EXTRACT pin is the J11 completion's own statement.

## RISKS
- **The Phase 5 reader changed.** `ResolutionReader.scala` (phase-05 accepted reader) gained an additive field. No check or refusal changed (ResolutionReaderSpec 53/53, Fifo 15/15, Acceptance 16/16), but its review and acceptance status should be considered.
- **The R1 re-derivation duplicates the producer's integrity rules.** A future producer rule change must be mirrored. The "R1 positive" test compares the two on the fixture.
- **Content-pin limits.** A summary-level pin failure does not mark edges. The DBLP_EXTRACT pin is a statement, not a reopened-run digest.
- **R5 is partial; the edge-evidence count is not cross-checked** (BLOCKED).
- **Unknown or absent revision relabels and full consistent downgrades remain accepted** (CR-6 F3, P-L1).
- **SYNTHETIC fixtures only**; no real-cohort evidence.
- The gate takes about 52 minutes on this host.

## MANUAL ACTION REQUIRED
- **Orchestrator: route R5's first item to test-engineer.** Option (a): re-seal `incompleteWorkPolicy.counts.edgeEvidenceRows`, and the top-level `counts["g4.edgeEvidence.rows"]`, in `TeG4.reseal` when the edge-evidence row count changes. Then spark-engineer adds the check in a follow-up order. Option (b): carry the gap as a stated limit.
- **SP-G4-2 cohort commands: no flag changed** (graph job and verifier CLI flags are identical). Changes to note:
  - the verifier's `--out` now also contains `failing-evidence/`;
  - a cohort graph run must be built with these repaired bytes, because a v3-g4 manifest without the pin keys is now refused;
  - the production opener compares the pins automatically.
- **Stale test marker.** The Stop hook reports `.claude/.last-test-run` as stale. The order forbids `sbt check`, so the marker refresh belongs to the orchestrator's final checks.
- Re-freezing and re-review (code-reviewer, TE-G4 rerun) are needed, because the evidence and manifest bytes changed.

BLOCKED-ON OWNER: test-engineer (R5 item 1 only)

BLOCKED-ON EVIDENCE: TeG4R4VerifierSpec.scala `tampered` (lines 273-282), which requires `readVerified` to accept re-sealed copies. TeG4Support.scala `reseal` (347-418) does not re-seal `incompleteWorkPolicy.counts.edgeEvidenceRows`. Affected tests: R-01, R-08, R-09, R-11, R-12, R-14.

NEXT GATE: orchestrator decision on R5 item 1, then code-reviewer on the 15-file delta, then a TE-G4 focused rerun, then freezing for SP-G4-2.
