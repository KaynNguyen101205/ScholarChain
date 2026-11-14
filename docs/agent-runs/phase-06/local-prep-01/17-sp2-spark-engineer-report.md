# SP-2 final report (PHASE-06-LOCAL-PREP-01), including the addendum (spark-engineer)

```text
STATUS: COMPLETE, with one expected failure in a TE-1 suite (routed below)
OWNER: spark-engineer
WORK ORDER: PHASE-06-LOCAL-PREP-01 / SP-2 (record 15: B1, B2, B3, N1, N2, N6; optional N3, N4, N9, N10)
  plus the SP-2 addendum (items 1-4).
  Target sparkAnalytics, Scala 2.12, core212 only. No modules/core change (git diff --quiet -- modules/core passes).
  No commit, no marker, no full sbt check. No value from records 02, 08 or 13 was changed.
```

## Formatting question (BE-2's finding at about 02:20)
- My last edits to InputIntegritySpec.scala and KnownGraphSpec.scala were made just before 02:20:58.
- The `fmt` step of my targeted run then reformatted both files. It logged "Reformatted 2 Scala sources" and finished at 02:21:12. The files' last-write times are 02:20:58.712 and 02:20:58.701.
- My final gate `sbt fmt` (exit 0, finished 02:25:07 and 02:25:09) ran after that, reformatted nothing, and left no file under modules/spark newer than its log.
- So BE-2 caught both files mid-edit. My final `sbt fmt` ran after my last edit to them and found them formatted.

## Repairs
**B1: works with an integrity-rejected mention.**
- A work is now excluded entirely when any of its mention rows is rejected for integrity, with reason `INCOMPLETE_INTEGRITY_REJECTED_MENTION`.
  - I named it that, not the suggested INCOMPLETE_REJECTED_MENTION, because addendum item 2 adds a mapping class REJECTED.
  - A work whose mentions are all rejected is excluded the same way.
- A work with no mention rows is excluded as `NO_AUTHOR_MENTIONS`. This is my own choice under the same rule, so no work is ever INCLUDED with mentionCount 0.
- Rows stay in mention-evidence and rejected-records, and counts appear as `works.excluded.<reason>`.
- A new invariant checks that no INCLUDED work has a rejected, non-ACCEPTED or zero mention count.
- Code comments and the manifest field `scope.incompleteWorkRuleDetail` label this as an orchestrator implementation choice within the fixture-only FX-COMPLETE-WORK-0, pending human confirmation.

**Addendum item 2: one reason per mapping class.**

| Mapping class | Exclusion reason |
|---|---|
| UNRESOLVED | `INCOMPLETE_UNRESOLVED_MENTION` (unchanged, so w7 is unchanged) |
| CONFLICT | `INCOMPLETE_CONFLICT_MENTION` |
| REJECTED | `INCOMPLETE_MAPPING_REJECTED_MENTION` |
| UNCOVERED | `INCOMPLETE_UNCOVERED_MENTION` |

- When several reasons apply, the first wins, in this order: integrity, UNRESOLVED, CONFLICT, REJECTED, UNCOVERED, no mentions.
- work-inclusion gains per-class counts: unresolvedMentionCount, conflictMentionCount, mappingRejectedMentionCount, uncoveredMentionCount and integrityRejectedMentionCount. nonAcceptedMentionCount is kept.

**B2: row provenance.**
- All 19 output tables carry graphRunId, mappingKind, mappingLabel, mappingPolicyVersion, mappingRunId and evidenceClass.
- The 15 graph-derived tables also carry metricVersion.
- Every summary text ends with the evidence class, the mapping kind, label and policy, "excluded by fixture-only rule FX-COMPLETE-WORK-0", and the run ID.
- WINDOW summary rows list their included works in evidenceWorkIds.
- The test helper `provenanceProblems` asserts the columns are present and non-null on the w7 run (UncertaintySpec) and the S2 run (S2EndToEndSpec).

**B3: new FailClosedSpec.**
- ITERATION_LIMIT for components, for coreness, and for the path walk. The walk limit uses a new optional config field `maxPathWalkSteps`, since it was previously unreachable.
- BEYOND_MAX_DEPTH for A→F with maxPathDepth 1, while A→C stays REACHABLE in 1 hop.
- Label propagation stopped after 1 update reports converged=false and updates=1.
- INVARIANT_FAILED and READBACK_FAILED statuses, each with CLI exit code 1.

**N1:** an input of evidence class SYNTHETIC now gives class SYNTHETIC, including through a J09 export. The evidenceNote states the input's and the mapping's own classes, so synthetic input is never called "real".

**N2 and addendum item 1:**
- A FIXTURE mapping needs label = policyVersion = `spark-fixture-mapping-v0`, no SHA-256, and class SYNTHETIC.
- A RESOLUTION mapping needs label = policyVersion = `researcher-resolution-v1` and the accepted SHA-256.
- Anything else is refused with MAPPING_LABEL_INVALID.

**N6:** duplicate path queries are refused with INVALID_CONFIG.

## Optional items
| Item | Status |
|---|---|
| N3 | Partly done. The CLI accepts `--max-component-iterations`, `--max-coreness-rounds` and `--max-path-walk-steps`. An idle coreness round still raises k by 1 only; this stays an open risk. |
| N4 | Done. `spark.sql.adaptive.autoBroadcastJoinThreshold=-1` is set and recorded. |
| N9 | Not done. It needs a GraphExportReader change; it stays an open risk. |
| N10 | Done. A spec checks that no data file is newer than the manifest. |
| Addendum 3 | Done: a new verifying reader, `CollabOutputs.readVerified`. |

How `CollabOutputs.readVerified` works:
- It checks, in order: the manifest is present, the file set matches exactly, then every file's bytes and SHA-256.
- Only then does it read the tables, using the schema recorded in the manifest.
- It refuses with VERIFY_NOT_PUBLISHED, VERIFY_MANIFEST_MALFORMED, VERIFY_MISSING_FILE, VERIFY_UNLISTED_FILE or VERIFY_DIGEST_MISMATCH. A stale checksum sidecar counts as a digest mismatch.
- KnownGraphSpec covers an intact run and each failure case:
  - a changed part file, with and without its checksum sidecar;
  - a deleted file;
  - a forged extra part file;
  - a missing manifest.

## B1 hand calculation (InputIntegritySpec): expected versus actual
New cases: x8 (2020), whose only mention F claims 2021 (YEAR_MISMATCH), and x9 (2020), with no mentions. Every value below is asserted and passing (expected = actual).

| Item | Before SP-2 | Now |
|---|---|---|
| Work rows / distinct / valid / rejected | 9 / 8 / 5 / 3 | 11 / 10 / 7 / 3 |
| Included works | 5 (x1–x5) | 4 (x1, x2, x4, x5) |
| Excluded works | 0 | 3: x3 and x8 INCOMPLETE_INTEGRITY_REJECTED_MENTION, x9 NO_AUTHOR_MENTIONS |
| (mentionCount, integrityRejectedMentionCount) | — | x3 (2,1), x8 (0,1), x9 (0,0) |
| Mention rows / distinct / valid / rejected | 16 / 15 / 11 / 4 | 17 / 16 / 11 / 5 |
| Mentions on included / excluded works | — | 9 (3+2+2+2) / 2 (A, C on x3) |
| YEAR_MISMATCH | 1 | 2 (E on x3, F on x8) |
| Rejected records | 9 | 10 |
| Canonical authorships | 10 | 8 |
| 2019-2021 edges | A-B (2), A-C (1, x3) | A-B (2, 2020-2021, x1 x2) only |
| A in 2019-2021: P, C, T, M, team, W | 3, 2, 3, 1, 2, 3; M on x1 x2 x3 | 2, 1, 2, 1, 2, 2; M on x1 x2 |

Per window, as input / included / excluded / nodes / edges:

| Window | Input | Included | Excluded | Nodes | Edges |
|---|---|---|---|---|---|
| 2019-2021 | 5 | 2 | 3 | 2 | 1 |
| 2020-2020 | 3 | 1 | 2 | 2 | 1 |
| 2021-2021 | 1 | 1 | 0 | 2 | 1 |
| 2022-2022 | 1 | 1 | 0 | 2 | 1 |
| 2018-2018 | 0 | 0 | 0 | 0 | 0 |

- Identity: x3 and x4, which share the team {A, C}, stay two rows in work-inclusion. C has 1 work in 2022-2022.
- New mapping-class case, window 2020-2020:

  | Work | Mapping | Result |
  |---|---|---|
  | y1 | B mapped REJECTED | INCOMPLETE_MAPPING_REJECTED_MENTION |
  | y2 | D mapped CONFLICT | INCOMPLETE_CONFLICT_MENTION |
  | y3 | F mapped UNCOVERED | INCOMPLETE_UNCOVERED_MENTION |
  | y4 | A, C both ACCEPTED | Included; the only edge is A-C |

## TE-1 effects
I edited no TE-1 file, and TE-1 still compiles.
- **Te1AdversarialInputSpec L164**, "refusal: a FIXTURE mapping that claims the production policy version and policy hash", now PASSES with MAPPING_LABEL_INVALID.
- **Broken by item 2:** Te1NewGraphsSpec.scala:467. It expects INCOMPLETE_UNRESOLVED_MENTION for i3, but i3's mention !I5 is mapped REJECTED, so the reason is now INCOMPLETE_MAPPING_REJECTED_MENTION. Route to test-engineer.
- **No other TE-1 reason-string assertion is affected.**
  - Their other reason assertions are on UNRESOLVED works.
  - Their rejected mentions on q6 and q7 sit on works that are themselves rejected.

## COMMANDS RUN
All sbt calls used `-java-home /usr/lib/jvm/java-17-openjdk-amd64`. Before each call I waited until no java process had this worktree as its cwd (`pgrep -x java` plus `/proc/<pid>/cwd`).

| # | Command | Exit | Outcome |
|---|---|---|---|
| 1 | `sbt fmt "sparkAnalytics/Test/compile"` | 0 | |
| 2 | `sbt "sparkAnalytics/test"` | stopped by me | Superseded to fold in the addendum |
| 3 | `sbt fmt "sparkAnalytics/testOnly scholarchain.spark.collab.InputIntegritySpec scholarchain.spark.collab.FailClosedSpec scholarchain.spark.collab.ProvenanceRulesSpec scholarchain.spark.collab.KnownGraphSpec"` | 0 | 52 passed, 0 failed |
| 4 | Gate 1: `sbt fmt` | 0 | Nothing reformatted |
| 5 | Gate 2: `sbt "sparkAnalytics/test"` | 1 | 239 run, 238 passed, 1 failed, 0 pending, 15 suites, 1h44m at host load about 30 |
| 6 | Gate 3, run A: `sbt "sparkAnalytics/Test/runMain scholarchain.spark.collab.CollabGraphLocalRun --synthetic-known-graph w7 … --graph-run-id run-00000000000000000000000000060682 --checkpoint-dir …/checkpoints/synthetic-60682 --out …/phase06-local-run/synthetic"` | 0 | |
| 7 | Gate 3, run B: `sbt "sparkAnalytics/Test/runMain scholarchain.spark.collab.CollabGraphLocalRun --export …/graph-export --mapping-kind fixture --fixture-mapping …/s2-fixture-mapping.tsv … --graph-run-id run-00000000000000000000000000060683 --checkpoint-dir …/checkpoints/s2-60683 --out …/phase06-local-run/s2"` | 0 | |

## TEST RESULTS (gate 2, per suite)
| Suite | Tests | Failed |
|---|---|---|
| KnownGraphSpec | 24 | 0 |
| UncertaintySpec | 25 | 0 |
| InputIntegritySpec | 16 | 0 |
| FailClosedSpec | 8 | 0 |
| ProvenanceRulesSpec | 4 | 0 |
| S2EndToEndSpec | 7 | 0 |
| CollabGraphJobSpec | 4 | 0 |
| CommunityReproducibilitySpec | 4 | 0 |
| NoCollectSpec | 1 | 0 |
| GraphExportReaderSpec | 77 | 0 |
| GraphExportReaderBoundSpec | 15 | 0 |
| SparkCompatibilitySpec | 5 | 0 |
| **Mine, total** | **190** | **0** |
| TE-1 Te1CoreFixtureSpec | 31 | 0 |
| TE-1 Te1AdversarialInputSpec | 7 | 0 |
| TE-1 Te1NewGraphsSpec | 11 | 1 (L467) |
| **TE-1, total** | **49** | **1** |

## VALIDATION RESULTS (local runs, Spark local[2])
The earlier manifests 60680 and 60681 are unchanged; I re-hashed them and they match.

**Run A** (SYNTHETIC known graph w1–w7)
- Manifest: /home/namkhanh/ScholarChain-phase06/modules/spark/target/phase06-local-run/synthetic/run=run-00000000000000000000000000060682/collab-graph-run-manifest.json
- SHA-256: a8864075d787311950a5b6863ecc37defa082d9832bba39970acf262f5b50fc5
- Status COMPLETE, evidence class SYNTHETIC, invariants 32/32, readback 19/19.
- 1 work excluded: w7, INCOMPLETE_UNRESOLVED_MENTION.

**Run B** (S2 export with the SYNTHETIC fixture mapping)
- Manifest: /home/namkhanh/ScholarChain-phase06/modules/spark/target/phase06-local-run/s2/run=run-00000000000000000000000000060683/collab-graph-run-manifest.json
- SHA-256: 01c25a6e3e4bdfb73816d51783d3b8c941d19e655d291168b24c477e20b104dd
- Status COMPLETE, evidence class SYNTHETIC_DERIVED, invariants 32/32, readback 18/18.
- evidenceNote: "input J09_EXPORT of evidence class REAL_RESERIALIZED; mapping FIXTURE spark-fixture-mapping-v0 of evidence class SYNTHETIC; real-derived mention rows with a SYNTHETIC mapping: not real integration and no real researcher identity".

Both manifests record both broadcast thresholds at -1 and the runtime bloom filter off.

## Files
FILES CREATED:
- /home/namkhanh/ScholarChain-phase06/modules/spark/src/test/scala/scholarchain/spark/collab/FailClosedSpec.scala
- /home/namkhanh/ScholarChain-phase06/modules/spark/src/test/scala/scholarchain/spark/collab/ProvenanceRulesSpec.scala
- this report file

FILES MODIFIED (paths relative to /home/namkhanh/ScholarChain-phase06/modules/spark/src/):

| Path | Change |
|---|---|
| main/scala/scholarchain/spark/collab/CollabModel.scala | Exclusion reasons, the `maxPathWalkSteps` field, VERIFY_* codes |
| main/scala/scholarchain/spark/collab/CollabGraph.scala | B1, item 2, B2, N1, N4, N6 |
| main/scala/scholarchain/spark/collab/GraphAlgorithms.scala | Walk limit |
| main/scala/scholarchain/spark/collab/CollabOutputs.scala | Evidence note, rule detail, conf keys, `readVerified`, checksum-tolerant digests |
| main/scala/scholarchain/spark/collab/MentionMapping.scala | N2 |
| main/scala/scholarchain/spark/collab/CollabGraphJob.scala | Limit flags |
| test/scala/scholarchain/spark/collab/CollabTestSupport.scala | |
| test/scala/scholarchain/spark/collab/InputIntegritySpec.scala | |
| test/scala/scholarchain/spark/collab/UncertaintySpec.scala | |
| test/scala/scholarchain/spark/collab/S2EndToEndSpec.scala | |
| test/scala/scholarchain/spark/collab/KnownGraphSpec.scala | |

Not mine and not touched: `build.sbt` and `.scalafmt.conf` (build-engineer), and `tests/adversarial/spark/**` (test-engineer).

## Remaining contract fields
**ASSUMPTIONS**
- The integrity reason name INCOMPLETE_INTEGRITY_REJECTED_MENTION.
- NO_AUTHOR_MENTIONS and the reason precedence are my choices; the per-class counts keep every case recoverable.
- `maxPathWalkSteps` is optional and defaults to maxPathDepth, so it stays compatible with TE-1's CollabConfig calls, which use named arguments.

**RISKS**
- WINDOW evidenceWorkIds is one large array per window at real scale.
- An idle coreness round still raises k by 1 only.
- N9: the input manifest hash still comes from a second read.
- `readVerified` trusts the unsigned manifest.
- N5, N7 and N8 stay open.
- The full test run takes about 1h44m under load.
- The Stop hook asks for `sbt check`. I did not run it, per the order, and the marker cannot be written while L467 fails.

**MANUAL ACTION REQUIRED**
- Route the Te1NewGraphsSpec:467 update to test-engineer.
- Get human confirmation for the B1 integrity exclusion and NO_AUTHOR_MENTIONS.

**BLOCKED-ON OWNER:** test-engineer, for Te1NewGraphsSpec:467 only.

**BLOCKED-ON EVIDENCE:** `Expected "INCOMPLETE_[UNRESOLV]ED_MENTION", but got "INCOMPLETE_[MAPPING_REJECT]ED_MENTION" (Te1NewGraphsSpec.scala:467)`

**NEXT GATE:** test-engineer updates L467, then a rerun of `sparkAnalytics/test`, then the full `sbt check`, then code-reviewer CR-2.
