# SP-G4-2 attempt 2 report (spark-engineer): real cohort graph runs and exhaustive R4, B2 and 4e

STATUS: COMPLETE
OWNER: spark-engineer
WORK ORDER: SP-G4-2 attempt 2, docs/agent-runs/phase-06/integration-02/20-sp-g4-cohort-attempt2-order.txt. It extends record 12's SP-G4-2. Inputs come from record 01, commands from record 03 §12 and record 10, attempt 1 is record 14, the repair is record 17, and the review is record 19.
SCALA BOUNDARY: sbt project `sparkAnalytics`, Scala 2.12, `core212` only. No source was edited or compiled differently, and the 21/21 pins match before and after.

## 0. Headline

| Cohort | Graph run | Graph exit / status | Canonical edges (window) | Evidence rows (R4 summary) | R4 status | R4 coverage | AQE in effect |
|---|---|---|---|---|---|---|---|
| B2 | run-6a400000000000000000000000000b22 | 0 / COMPLETE (138 s) | 280 (1973-2025), total weight 281 | 281, 0 failing | PASS (exit 0) | 280/280 edges VERIFIED, 0 orphan keys, 13/13 lineage roles + 2/2 content pins | `spark.sql.adaptive.enabled=false` |
| 4e | run-6a4000000000000000000000000004e2 | 0 / COMPLETE (122 s) | 14 (1983-2022), total weight 14 | 14, 0 failing | PASS (exit 0) | 14/14 edges VERIFIED, 0 orphan keys, 13/13 + 2/2 | `spark.sql.adaptive.enabled=false` |

- **Deep iteration.** The B2 build completed with coreness at **26 rounds**, the depth that overflowed in attempt 1 (record 14). Attempt 1 ran for 907 s before it threw; this run took 138 s in total.
- **Hand derivation.** Every materialized count equals the attempt-1 hand derivation for both cohorts (section 6).

**AQE (CR-G4-3 finding 2): the premise does not hold for this runner.**
- `CollabGraphLocalRun` and `CollabEdgeEvidenceVerifierLocalRun` both build their session with `LocalSpark.session`. That is `modules/spark/src/test/scala/scholarchain/spark/collab/CollabTestSupport.scala:52`, which hard-codes `.config("spark.sql.adaptive.enabled", "false")`.
- Both graph manifests record `sparkConf["spark.sql.adaptive.enabled"] = "false"`, the session's runtime value.
- **These runs were therefore deep runs with AQE OFF, not the first deep run with AQE on.** Deep iteration with AQE on is still not exercised by any test or run. See RISKS.
- I did not change the setting, because this order forbids source edits and the runner has no flag for it.

## 1. Baseline and pins

| Item | Before | After |
|---|---|---|
| HEAD | b8d56b0521e9d3559d5b7f8623dd1fe67e3408d4 | same |
| Index (staged paths) | 0 | 0 |
| `git status --porcelain` entries | 20 | 20 |
| Pin file 16-g4-refrozen-files.sha256 | sha256 6218336e82b303504c209687dc6e7a3a8035f3da7636a8260b6db090ba210d8b | same |
| `sha256sum -c 16-g4-refrozen-files.sha256` | 21/21 OK, exit 0 | 21/21 OK |
| integration-01/commit.txt | 512d87f5e8b01599af9e24d956087aa7825b82ca0f7c03fc4fb06a8ddabae1d4 | same |
| sbt or java process at start and end | none | none |
| Files under docs/**, modules/spark/src, tests/** newer than the pre-run snapshot | n/a | 0 |
| attempt2 directory before the runs | did not exist | n/a |

## 2. Input checks (step 1), before and after

- **Script.** `attempt2/fingerprint.sh` is a byte copy of attempt 1's script (sha256 c32c22b7b58a6685ffe963c74017e588a7eb0e3052a020545ec4b291773d3017).
- **Outputs.** `attempt2/pre/` and `attempt2/post/`. All 5 files are byte-identical pre against post (`cmp`). summary.txt sha256 is 73b2c04948b7c215aa6c8cae5b2740c11205104eff17118d7eb41755b189047e for both.
- **Comparison with attempt 1.** The pre summary is also identical to attempt 1's `sp-g4-2/pre/summary.txt` on its first three fields.

| Input | Expected (record 01) | Pre | Post |
|---|---|---|---|
| B2 J11 completion | b59349f3d2ef5ad8f280cecc4aba7ce32743e7cd3cc4b9fb3834bffcb6de9640 | equal | equal |
| 4e J11 completion | 3a1c6feee2aba6cc300e1ec92257d60c9206e91157d4d0a84dd8be094de0a601 | equal | equal |
| B2 J09 graph-export-manifest | 7878b4e7c6506bf8f2729ecdd9aad1f11196f2a4483f5cb73562df6bc7332534 | equal | equal |
| 4e J09 graph-export-manifest | 1153418fbaf95b0b1de8d94b7b2abd23054c21c91951a6a597fda3e1f3bc9256 | equal | equal |

| Tree | Files | Fingerprint (pre = post) |
|---|---|---|
| B2 J11 run dir | 30 | 9c1287c7d8b7051b5b46c9f49bfce65a38fce8184dca9cf2e0beffcbbf3c9eeb |
| 4e J11 run dir | 26 | 17566fd3f3703e251526b59323c2b3c1c47883b4d2eddc328c5a89ef4bcb92d4 |
| B2 J09 export dir | 426 | 78575ca2ea6cc0c923eb41c4ed26bbe540bb5930b6c9f7dc5a0dae25e55d0176 |
| 4e J09 export dir | 74 | 9ebf8e3f2fc1b285571e6cf1998653fb9a6dc255520c86ce8ef032b168e294a3 |

J09 and J11 were not regenerated.

## 3. Commands and exit codes (one sbt at a time, run sequentially)

Every command was run from /home/namkhanh/ScholarChain-phase06-integration with `sbt -java-home /usr/lib/jvm/java-17-openjdk-amd64`. Let R = /home/namkhanh/ScholarChain-phase06-integration and A = R/modules/spark/target/phase06-int/g4/attempt2. I wrote the commands with these as shell variables and they were expanded to absolute paths, as each log's `running (fork)` line shows. `--authorize-fixture-rule-on-real-input` was never passed.

| # | Log (A/logs/) | sha256 | Command | Exit | UTC |
|---|---|---|---|---|---|
| 1 | 30-b2-graph-1.log | bae941957aefdfedba611584dc0ed12a73e359531322fd0e41475533651b5c2c | `sparkAnalytics/Test/runMain scholarchain.spark.collab.CollabGraphLocalRun --export R/modules/hadoop/target/phase06-int/j09/b2/runs/snapshot=2026-10-03/run=run-6e09000000000000000000000000b201/GraphCandidateExportJob/output --mapping-kind resolution --resolution-run /home/namkhanh/ScholarChain/modules/hadoop/target/5a/real-728/b2/j11/runs/snapshot=2026-10-03__openalex-venue-year-2026-11-11/run=run-5a72800000000000000000000000b2c0 --resolution-run-id run-5a72800000000000000000000000b2c0 --resolution-snapshot 2026-10-03__openalex-venue-year-2026-11-11 --windows 1973-2025 --incomplete-work-policy G4-RESOLVED-PAIRS-v0 --graph-run-id run-6a400000000000000000000000000b22 --checkpoint-dir A/b2/checkpoint --out A/b2/graph` | 0 ("CollabGraphLocalRun: exit 0; status COMPLETE") | 19:35:29-19:38:06 |
| 2 | 31-b2-r4-1.log | 09501a8a11d41c577c8bf6d7c8a35782fd1067bb126bac62c4417c4a6f718fff | `sparkAnalytics/Test/runMain scholarchain.spark.collab.CollabEdgeEvidenceVerifierLocalRun --graph-run A/b2/graph/run=run-6a400000000000000000000000000b22 --export <B2 J09 as above> --resolution-run <B2 J11 as above> --resolution-run-id run-5a72800000000000000000000000b2c0 --resolution-snapshot 2026-10-03__openalex-venue-year-2026-11-11 --out A/b2/r4` | 0 (PASS) | 19:38:32-19:40:48 |
| 3 | 32-4e-graph-1.log | cddcc43d42ea3d1d41c544d97395f12f4cda337e25c3d74f1f5c52909271f1e5 | `... CollabGraphLocalRun --export R/modules/hadoop/target/phase06-int/j09/4e/runs/snapshot=2026-10-03/run=run-6e090000000000000000000000004e01/GraphCandidateExportJob/output --mapping-kind resolution --resolution-run /home/namkhanh/ScholarChain/modules/hadoop/target/5a/real-728/4e/j11/runs/snapshot=2026-10-03__api-pilot-2026-11-02/run=run-5a728000000000000000000000004ec0 --resolution-run-id run-5a728000000000000000000000004ec0 --resolution-snapshot 2026-10-03__api-pilot-2026-11-02 --windows 1983-2022 --incomplete-work-policy G4-RESOLVED-PAIRS-v0 --graph-run-id run-6a4000000000000000000000000004e2 --checkpoint-dir A/4e/checkpoint --out A/4e/graph` | 0 (COMPLETE) | 19:40:54-19:43:09 |
| 4 | 33-4e-r4-1.log | 48252afcb6b70bc5b6da220f01353c96a6267a8e882683923a5616bedccdc7ef | `... CollabEdgeEvidenceVerifierLocalRun --graph-run A/4e/graph/run=run-6a4000000000000000000000000004e2 --export <4e J09> --resolution-run <4e J11> --resolution-run-id run-5a728000000000000000000000004ec0 --resolution-snapshot 2026-10-03__api-pilot-2026-11-02 --out A/4e/r4` | 0 (PASS) | 19:43:14-19:44:56 |

- **Exit code source.** Exit codes come from the `EXIT=` line that the wrapper appended after sbt returned.
- **Run IDs.** The fresh IDs of record 20 were accepted, with no rejection.
- **Target paths.** Each target directory (A/b2, A/b2/r4, A/4e, A/4e/r4) was checked not to exist (`test ! -e`) before its command ran.

## 4. Lineage IDs per role (as recorded in the manifests and re-checked by R4)

| Role | B2 | 4e |
|---|---|---|
| Graph producer run | run-6a400000000000000000000000000b22 | run-6a4000000000000000000000000004e2 |
| Manifest | collab-graph-run-manifest-v3-g4, sha256 9a0ee7beca9059955f0ce1fa5fb317ba1c444bb805d7d40fe897115f979dcf5f | v3-g4, sha256 ac3fe39c9ab0b0d4d701684435527e21e54a1810f31399ee039f1eff279cb147 |
| J09 export run / manifest | run-6e09000000000000000000000000b201 / sha256:7878b4e7...2534 | run-6e090000000000000000000000004e01 / sha256:1153418f...9256 |
| DBLP_EXTRACT run / snapshot | run-5ab20000000000000000000000000d01 / 2026-10-03 | run-4e000000000000000000000000000d01 / 2026-10-03 |
| DBLP_EXTRACT completion (as J11 states it) | sha256:249c7a6f44eaa9ec8bd53a25fb3676653d94b0b21ebe80b2de82cb397d748289 | sha256:25e6d04a1a4fd399db7724f413fb72ba9e27e5b0951229e23e71781ad6d9e7bd |
| J11 resolution run / composite snapshot | run-5a72800000000000000000000000b2c0 / 2026-10-03__openalex-venue-year-2026-11-11 | run-5a728000000000000000000000004ec0 / 2026-10-03__api-pilot-2026-11-02 |
| J11 completion | sha256:b59349f3...9640 (= record 01) | sha256:3a1c6fee...0601 (= record 01) |
| J11 policy | sha256:d537eacdb6ce12a20fde78641c1ed4e344361cffc95a3cbdfa6168d78debfe53 | same |
| Projection rule | dblp-source-projection-v0 | dblp-source-projection-v0 |
| Incomplete-work policy | G4-RESOLVED-PAIRS-v0 (OWNER_AUTHORIZED_LOCAL_DRAFT) | same |
| Integration level / fixture flag | LOCAL_REAL_INPUT_G4_DRAFT / fixtureRuleOnRealInputAuthorized=false | same |

## 5. Graph run outcomes

| Item | B2 | 4e |
|---|---|---|
| Manifest status | COMPLETE | COMPLETE |
| Invariants | 40/40 passed | 40/40 passed |
| Publication | verified=true, 2 listings, unexpectedFiles [], changedAfterReadback [] | same |
| Coreness rounds | 26 | 8 |
| Components iterations | 3 (converged) | 2 (converged) |
| LPA updates | 8 (converged, seed 0, max 50) | 3 (converged) |
| Paths | 0 BFS layers, 0 walk steps (no path pairs selected) | same |
| Nodes in window | 113 | 12 |
| Session (from manifest sparkConf) | local[2], shuffle.partitions 3, autoBroadcastJoinThreshold -1, adaptive.autoBroadcastJoinThreshold -1, runtime bloomFilter false, **adaptive.enabled false**, codegen.wholeStage false | same |

The B2 rounds (26) and nodes (113), and the 4e rounds (8) and nodes (12), equal attempt 1's peel-sim replay.

**Output table rows (manifest `outputs[].rows`):**

| Table | B2 | 4e |
|---|---|---|
| mention-evidence | 314 | 25 |
| unresolved-mentions | 199 | 13 |
| work-inclusion | 100 | 10 |
| canonical-authorships | 115 | 12 |
| rejected-records | 0 | 0 |
| coauthor-edges | 280 | 14 |
| researcher-metrics | 113 | 12 |
| components | 113 | 12 |
| component-summary | 41 | 5 |
| communities | 113 | 12 |
| community-summary | 41 | 5 |
| bridge-metrics | 113 | 12 |
| paths | 0 | 0 |
| path-hops | 0 | 0 |
| window-summary | 1 | 1 |
| semantic-summaries | 394 | 27 |
| mention-pair-candidates | 666 | 38 |
| edge-evidence | 281 | 14 |

**Independent footer check.** A read-only Parquet footer reader (`attempt2/parquet-rows.py`, sha256 c1374e29...642c; it sums FileMetaData.num_rows and uses no Spark) agrees on every table it read:

| Table | B2 | 4e |
|---|---|---|
| coauthor-edges | 280 | 14 |
| edge-evidence | 281 | 14 |
| mention-pair-candidates | 666 | 38 |
| work-inclusion | 100 | 10 |

## 6. Counts (step 4), per cohort and family, from the materialized manifests, with the attempt-1 hand-derivation cross-check

- **Sources.** The hand derivation is docs/agent-runs/phase-06/integration-02/logs/sp-g4-2-attempt1/oracle-b2.txt (sha256 3015cba0...0ec5) and oracle-4e.txt (sha256 0206ba44...0b0a).
- **Status of the comparison.** It is a cross-check, not an assertion.
- **Evidence rows** are taken from the R4 summary (`evidenceRows`), per P-G4-L1, not from the manifest block. The two agree anyway.

| Family | Count | B2 graph | B2 oracle | 4e graph | 4e oracle |
|---|---|---|---|---|---|
| Works | input works (J09) | 100 | 100 | 10 | 10 |
| Works | valid / rejected | 100 / 0 | n/a | 10 / 0 | n/a |
| Works | included / excluded | 100 / 0 | n/a | 10 / 0 | n/a |
| Works | excluded by reason: INTEGRITY_REJECTED_MENTION / _PAIR / NO_AUTHOR_MENTIONS | 0 / 0 / 0 | noMentions 0 | 0 / 0 / 0 | noMentions 0 |
| Works | complete / incomplete (>=1 non-ACCEPTED) | 22 / 78 | 22 / 78 | 1 / 9 | 1 / 9 |
| Works | excludedWithNonAcceptedMention | 0 | n/a | 0 | n/a |
| Mentions | input / valid / rejected | 314 / 314 / 0 | 314 | 25 / 25 / 0 | 25 |
| Mentions | ACCEPTED on included works | 115 | 115 | 12 | 12 |
| Mentions | UNRESOLVED / CONFLICT / REJECTED / UNCOVERED | 77 / 6 / 16 / 100 | 77 / 6 / 16 / 100 | 7 / 0 / 0 / 6 | 7 / 0 / 0 / 6 |
| J11 mapping rows | rows / distinct / accepted / nonAccepted | 314 / 314 / 115 / 199 | 314 mapped, 0 without row, 0 ambiguous | 25 / 25 / 12 / 13 | 25, 0, 0 |
| J08 pairs | input rows / distinct normalized / valid | 666 / 666 / 666 | 666 | 38 / 38 / 38 | 38 |
| Mention-pair candidates | candidates | 666 | 666 | 38 | 38 |
| Mention-pair candidates | kept | 281 | 281 | 14 | 14 |
| Mention-pair candidates | unresolved endpoint | 385 | 385 | 24 | 24 |
| Mention-pair candidates | by endpoint status UNRESOLVED / CONFLICT / REJECTED / UNCOVERED (a pair can count twice) | 163 / 27 / 50 / 200 | 163 / 27 / 50 / 200 | 23 / 0 / 0 / 1 | 23 / 0 / 0 / 1 |
| Mention-pair candidates | canonical self-pair | 0 | 0 | 0 | 0 |
| Mention-pair candidates | on excluded work | 0 | not derived | 0 | not derived |
| Mention-pair candidates | j08Matched | 666 | n/a | 38 | n/a |
| Work contributions | contributions | 281 | 281 | 14 | 14 |
| Work contributions | consolidated duplicate mention pairs / works with consolidation | 0 / 0 | 0 / 0 | 0 / 0 | 0 / 0 |
| Canonical authorships | canonical authorships | 115 | n/a | 12 | n/a |
| Window | window | 1973-2025 | 1973-2025 | 1983-2022 | 1983-2022 |
| Window | input works / included works / excluded works in window | 100 / 100 / 0 | n/a | 7 / 7 / 0 | n/a |
| Window | nodes | 113 | 113 (peel-sim) | 12 | 12 (peel-sim) |
| Window | exported canonical edges | 280 | 280 | 14 | 14 |
| Window | total weight | 281 | 281 | 14 | 14 |
| Evidence rows | R4 summary `evidenceRows` | 281 | 281 | 14 | 14 |
| Evidence rows | manifest `g4.edgeEvidence.rows` | 281 | n/a | 14 | n/a |
| Comparison | FX-complete-work edges (oracle only) | n/a | 77 | n/a | 0 |

**Reconciliation checks.** Both manifests pass both checks:
- candidates = onExcluded + unresolvedEndpoint + selfPair + kept: 666 = 0+385+0+281 for B2, and 38 = 0+24+0+14 for 4e;
- kept = contributions + consolidated: 281 = 281+0 for B2, and 14 = 14+0 for 4e.

**Differences from the hand derivation: none.**
- The oracle did not replicate the producer's integrity-rejection rules. The producer rejected 0 rows of every class in both cohorts (`rejected.total` 0, every `works.excluded.*` 0). So that omission had no effect here, and the "on excluded work" family is 0.

**Works outside the window (4e).**
- The manifest's 10 input works against 7 works in window 1983-2022 gives 3 outside, all included in the run and in no window.
- The oracle identifies them as dblp:conf/dac/Shenkman73 (1973), dblp:conf/dac/Gianfagna78 (1978) and dblp:conf/dac/Ruehli81 (1981).
- Each has exactly one author mention, so it has no candidate pair and no J08 pair, and could form no edge in any window.
- The per-work identities come from the oracle. I did not decode the work-inclusion Parquet rows, because there is no Parquet reader on this host beyond the footer counter. The count of 3 comes from the manifest.

**B2.** No work falls outside the window (100 input works = 100 in the window).

**The 77/0 and 280/14 probes.**
- Under G4-RESOLVED-PAIRS-v0 the materialized edges are 280 / 14, equal to the resolved-subset probe.
- B2 has 281 contributions over 280 edges: one edge is supported by 2 works, so its weight is 2 and the total weight is 281.
- The 77 / 0 figures are the FX-COMPLETE-WORK-1 (complete works only) counts. They differ because FX excludes every work with any non-ACCEPTED mention: 78/100 works in B2 and 9/10 in 4e.
- G4 keeps those works' fully ACCEPTED pairs.

## 7. R4 (step 3) and readVerified (step 5)

| Item | B2 | 4e |
|---|---|---|
| Verifier | r4-edge-evidence-verifier-v0 | same |
| Status / exit | PASS / 0 | PASS / 0 |
| Edges verified / total | 280 / 280 | 14 / 14 |
| Failed edges / orphan evidence keys | 0 / 0 | 0 / 0 |
| Evidence rows / failing rows | 281 / 0 | 14 / 0 |
| `edge-verification` table rows (summary; footer count) | 280; 280 | 14; 14 |
| `failing-evidence` table rows (summary; footer count) | 0; 0 | 0; 0 |
| Violations | [] | [] |
| EVIDENCE_WORK_EXCLUDED_BY_POLICY rows | 0, so no attribution by workPolicyExclusionReasons is needed | 0 |
| Lineage roles | 13/13 PASS | 13/13 PASS |
| Content pins: j11.completionSha256, dblpExtract.completionSha256 | 2/2 PASS | 2/2 PASS |
| Summary JSON | A/b2/r4/r4-verification-summary.json, sha256 77d0965bef6c7f6d1591fcc819d84cae838810e736ca264496e126b8fb8de636 | A/4e/r4/r4-verification-summary.json, sha256 7c552b8a0a107412707fcb7a0c1fd65eeee21a2db9b2760d841d26e15c30b970 |
| readVerified | The verifier read the run through CollabOutputs.readVerified, with manifest bytes identical before and after (summary note). Revision collab-graph-run-manifest-v3-g4, policy G4-RESOLVED-PAIRS-v0 | same |
| Notes | "every exported edge and every evidence row was checked; nothing was sampled" | same |

- **Full summary JSON.** It is preserved at the paths above.
- **Fields not listed above.** The fixed 30-code `reasonCodes` list and the `failingEvidence` column schema. They are identical in both cohorts.

**R4 limits (restated from record 03 §7 and record 10).**
- Inputs are trusted as their readers validated them.
- Manifest and graph files are unsigned.
- Completeness (every derivable contribution exported) is a build-time invariant, which passed here, not an R4 check.
- The DBLP_EXTRACT pin is J11's statement, not a reopened run.
- P-G4-L1: readVerified does not cross-check `counts.edgeEvidenceRows`. That is why the evidence-row count above is taken from the R4 summary.

## 8. Output locations (all git-ignored; under A = /home/namkhanh/ScholarChain-phase06-integration/modules/spark/target/phase06-int/g4/attempt2)

- A/b2/graph/run=run-6a400000000000000000000000000b22/: 18 tables plus the manifest.
- A/b2/r4/: edge-verification, failing-evidence and r4-verification-summary.json.
- A/4e/graph/run=run-6a4000000000000000000000000004e2/ and A/4e/r4/: the same layout.
- A/b2/checkpoint, A/4e/checkpoint: 474 files together. They are preserved.
- A/pre, A/post, A/fingerprint.sh, A/parquet-rows.py, and A/logs/30-33.
- Attempt-1 paths were not written: no file under g4/b2 or g4/sp-g4-2 is newer than the pre snapshot, and g4/b2/checkpoint still has 174 files. Nothing was deleted.

## 9. Report-contract fields

FILES CREATED: everything listed in section 8, plus this report (docs/agent-runs/phase-06/integration-02/21-sp-g4-cohort-attempt2-report.md). All are git-ignored outputs and helper scripts. There is no source, test or docs file among them.

FILES MODIFIED: none.

COMMANDS RUN:
- Section 3, commands 1-4: exit 0, 0, 0, 0.
- Read-only checks:
  - `git rev-parse HEAD`, `git diff --cached --name-only`, `git status --porcelain`;
  - `sha256sum -c 16-g4-refrozen-files.sha256` (21/21 before and after);
  - sha256 of the pin file and commit.txt;
  - `fingerprint.sh` pre and post (exit 0), `cmp` pre/post;
  - `python3 -I` manifest and summary extraction;
  - `python3 -I parquet-rows.py`;
  - `find -newer` checks, process checks.

TEST RESULTS:
- No test suite was run; this order has no test step, and `sbt check` is the orchestrator's (logs/18).
- Both graph runs: invariants 40/40 passed, status COMPLETE.
- R4: B2 PASS 280/280, 4e PASS 14/14.

VALIDATION RESULTS:
- Input hashes: 4/4 equal to record 01, before and after.
- Tree fingerprints: 4/4 identical before and after.
- Pins: 21/21 before and after.
- commit.txt unchanged. HEAD b8d56b0, index empty, porcelain 20 entries before and after.
- Fixture authorization flag never used; manifests record fixtureRuleOnRealInputAuthorized=false.
- All materialized counts equal the hand derivation.
- Footer row counts equal the manifest and summary counts.

ASSUMPTIONS:
- "AQE setting actually in effect" is read from the manifest's `sparkConf["spark.sql.adaptive.enabled"]`. The writer records the session's runtime value there (CollabOutputs.scala, the sqlKeys block).
- The verifier runs on the same `LocalSpark` session builder, so it is AQE off as well. The verifier summary does not record this; the conclusion comes from the source (CollabEdgeEvidenceVerifierLocalRun calls LocalSpark.session).
- The names of the 3 out-of-window 4e works are the oracle's. The manifest confirms the count of 3.

RISKS:
- **CR-G4-3 finding 2 stays open, in a different form.** No deep-iteration run or test has had AQE enabled. The local runners hard-code AQE off (CollabTestSupport.scala:52), so this cohort run is not the AQE-on evidence the review expected. An EMR or spark-submit run through `CollabGraphJob.main` would use the cluster default, which is AQE on in Spark 3.5.
  - Closing this needs one of two things: a runner flag or session option (spark-engineer source change, its own order), or an AQE-on deep test.
- **The cohorts are small.** B2 has 113 nodes and 280 edges; 4e has 12 nodes and 14 edges. No path pairs were selected (0 BFS layers), so shortest paths were not exercised on real input.
- **The verifier is a draft.** The `edge-evidence-v0` and v3-g4 revisions are Spark-local DRAFTs, and G4 acceptance is pending with the owner.
- **Unchanged earlier limits.** CR-G4-3 findings 1, 3 and 4 and P-G4-L1 still apply.

MANUAL ACTION REQUIRED:
- Orchestrator: decide how to dispose of the AQE-on deep-iteration gap.
- Orchestrator: route TE-G4-2, the independent result checks of these materialized outputs.

BLOCKED-ON OWNER: none
BLOCKED-ON EVIDENCE: none
NEXT GATE: TE-G4-2 (independent result checks on A/b2 and A/4e), then code-reviewer, then the owner's acceptance of G4 and the byte-identity decision (record 16).


## Path corrections (added 2026-11-25)

Only path strings were corrected so that each points to the real repository path; no other word of this report was changed. Old string to real path:

- `A/sp-g4-cohort-attempt2-report.md` -> `docs/agent-runs/phase-06/integration-02/21-sp-g4-cohort-attempt2-report.md`
