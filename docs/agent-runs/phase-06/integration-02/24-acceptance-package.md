# Record 24: acceptance package for G4, local graph production and exhaustive R4 (orchestrator)

**Status:** prepared for owner review under the record 00 order. This record accepts nothing. Nothing is staged, committed or pushed.

## 1. Baseline and inventories

| Item | Value |
|---|---|
| Worktree and branch | `~/ScholarChain-phase06-integration`, `phase-06-integration-local` |
| HEAD | `b8d56b0521e9d3559d5b7f8623dd1fe67e3408d4` (accepted G1 plus DBLP projection). Index empty. |
| `integration-01/commit.txt` | Untracked, byte-identical: `512d87f5e8b01599af9e24d956087aa7825b82ca0f7c03fc4fb06a8ddabae1d4` |
| Successor source inventory | `16-g4-refrozen-files.sha256` (SHA-256 `6218336e82b303504c209687dc6e7a3a8035f3da7636a8260b6db090ba210d8b`): 21 files, verified 21/21 after every later step |
| Diff against HEAD | `16-g4-refrozen.diff`, SHA-256 `1da1a388391f995e46a68f5ec7378001c7a692126a7fc803aeb38ecd452e22bf` |
| Evidence inventory | Record 25 (`25-evidence-inventory.sha256`). It pins every file in this directory except itself. |

**Changed source paths**

17 files under `modules/spark/**`, owned by spark-engineer:
- Modified:
  - `ResolutionReader.scala`: an additive completion SHA-256, on the accepted Phase 5 reader.
  - `CollabGraph`, `CollabGraphJob`, `CollabModel`, `CollabOutputs`, `MappingContent`, `MentionMapping`.
  - `ResolutionMappingSource`: doc only.
  - `GraphAlgorithms`: the SP-G4-3 fix.
- Added, main: `IncompleteWorkPolicy`, `G4Manifest`, `CollabEdgeEvidenceVerifier`.
- Added, test: `G4ResolvedPairsSpec`, `EdgeEvidenceVerifierSpec`, `CollabEdgeEvidenceVerifierLocalRun`, `G4RepairSpec`, `DeepIterationSpec`.

4 files under `tests/adversarial/spark/.../g4/`, owned by test-engineer: `TeG4Support`, `TeG4PolicySpec`, `TeG4ManifestSpec`, `TeG4R4VerifierSpec`.

Not touched: core, the build files, the Hadoop source, and any shared contract.

## 2. Policy and manifest

- **Policy `G4-RESOLVED-PAIRS-v0`.** It is Spark-local and owner-authorized by record 00. It is selected only explicitly, with `--incomplete-work-policy`. There is no silent default, and it cannot be combined with the fixture authorization.
  - Per DBLP work, a pair is kept only when both endpoints are ACCEPTED and map to two different J11 researcher IDs, unchanged from J11.
  - A non-ACCEPTED endpoint excludes only the pairs it is part of; the work is counted incomplete.
  - Canonical self-pairs are dropped. Duplicates within a work are consolidated, and weight is the number of distinct works.
  - Malformed mappings are still refused. Integrity-rejected rows exclude the whole work. The rejected-J08-pair-row rule is a G4-only policy choice for the owner to note.
  - `FX-COMPLETE-WORK-1` is unchanged.
  - Status table: record 03.
- **G3.** DBLP workIds only (identity-v0). `workLinkV1Applied=false` and `crossSourceWorkDeduplication=false`, as recorded in the manifest.
- **Metrics.** Team size, coauthor and degree metrics are over the resolved subset (`teamSizeBasis=RESOLVED_SUBSET`) and are never complete author-team sizes. Unresolved-mention evidence and coverage counts are retained.
- **Manifest `collab-graph-run-manifest-v3-g4`.** A Spark-local DRAFT, written only for G4 runs.
  - v0, v1 and v2 read under their old rules. They are tightened only against G4 downgrades; v0 still accepts `FX-COMPLETE-WORK-0`.
  - No shared-contract acceptance is claimed.
- **Evidence `edge-evidence-v0`.** A Spark-local DRAFT. It has one row per (window, edge, supporting work, contributing J08 pair), with full lineage, including the J11 completion SHA-256 content pin.

## 3. Inputs and run IDs (equal before and after every run)

| Role | B2 | 4e |
|---|---|---|
| Graph run (attempt 2) | `run-6a400000000000000000000000000b22` | `run-6a4000000000000000000000000004e2` |
| J09 export run; manifest SHA-256 | `run-6e09000000000000000000000000b201`; `7878b4e7c6506bf8f2729ecdd9aad1f11196f2a4483f5cb73562df6bc7332534` | `run-6e090000000000000000000000004e01`; `1153418fbaf95b0b1de8d94b7b2abd23054c21c91951a6a597fda3e1f3bc9256` |
| DBLP_EXTRACT run / snapshot | `run-5ab20000000000000000000000000d01` / `2026-10-03` | `run-4e000000000000000000000000000d01` / `2026-10-03` |
| J11 run / composite snapshot; completion SHA-256 | `run-5a72800000000000000000000000b2c0` / `2026-10-03__openalex-venue-year-2026-11-11`; `b59349f3d2ef5ad8f280cecc4aba7ce32743e7cd3cc4b9fb3834bffcb6de9640` | `run-5a728000000000000000000000004ec0` / `2026-10-03__api-pilot-2026-11-02`; `3a1c6feee2aba6cc300e1ec92257d60c9206e91157d4d0a84dd8be094de0a601` |
| Input tree fingerprints (J11 / J09) | `9c1287c7…` / `78575ca2…` | `17566fd3…` / `9ebf8e3f…` |
| Window | 1973–2025 (consistent with the inputs) | 1983–2022. The 3 works outside it (Shenkman73, Gianfagna78, Ruehli81) each have a single mention, so no pair is lost. |

## 4. Commands, exit codes and outputs

| Step | Evidence | Exit and result |
|---|---|---|
| SP-G4-1 gate | `logs/g4/10-gate.log` | 0: 412 passed, 0 failed, 3 canceled |
| TE-G4-1 gate | `logs/te-g4/03-gate-1.log` | 1: R-09 defect, repaired |
| SP-G4-1R gate | `logs/g4/20-gate-1.log` | 0: 464 passed, 0 failed, 3 canceled. R-09 passes unchanged. |
| Cohort attempt 1 (B2) | `logs/sp-g4-2-attempt1/30-b2-graph-1.log` | 1: BigInteger overflow in coreness. Preserved. |
| SP-G4-3 regression | `logs/g4-iter/30, 31, 32` | Unfixed fails, fixed passes 6/6, reverted fails |
| SP-G4-3 gate | `logs/g4-iter/40-gate-3-teoNZT.log` | 0: 470 passed, 0 failed, 3 canceled (gate 39 interrupted by the restart) |
| **Final `sbt check`, on the frozen 21 files** | `logs/18-sbt-check.log` (`f10a3ee75f5fe4df85e4ae49af28c0f3197478a943d5b196f3bbf24e615ca704`) | **0.** Boundary clean. contractTests 2218, core 2808, core212 2808, entityResolution 160, hadoop 2402, sparkAnalytics 567, all Passed. 3 canceled historical guards. Pins 21/21 before and after. |
| B2 graph, attempt 2 | `logs/attempt2/30-b2-graph-1.log` | 0. COMPLETE, 40/40 invariants, 26 coreness rounds |
| B2 R4 | `logs/attempt2/31-b2-r4-1.log`, `b2-r4-verification-summary.json` | 0. **PASS** |
| 4e graph, attempt 2 | `logs/attempt2/32-4e-graph-1.log` | 0. COMPLETE, 40/40 invariants |
| 4e R4 | `logs/attempt2/33-4e-r4-1.log`, `4e-r4-verification-summary.json` | 0. **PASS** |
| TE-G4-2 independent recomputation | `logs/te-g4-2/`, record 23 | 0 differences. 9/9 planted changes detected. |

- **Command form:** `sbt -java-home /usr/lib/jvm/java-17-openjdk-amd64 "sparkAnalytics/Test/runMain scholarchain.spark.collab.CollabGraphLocalRun … --incomplete-work-policy G4-RESOLVED-PAIRS-v0 …"`, then `CollabEdgeEvidenceVerifierLocalRun`. The full commands are in records 03, 20 and 21. The fixture authorization was never passed.
- **Output locations (git-ignored):** `modules/spark/target/phase06-int/g4/attempt2/{b2,4e}/{graph,checkpoint,r4}/`.

## 5. Fixture evidence and real-cohort execution

- **Fixtures (SYNTHETIC only).** The owner's A/B/U fixture is covered in both the implementer's and test-engineer's specs: A–B is kept and supported by the work, A–U and B–U are excluded, with 1 incomplete work and 2 unresolved-endpoint exclusions. The fixture tests also cover:
  - self-pair removal and consolidation;
  - every resolution status;
  - malformed data refused, and no silent default;
  - FX behaviour unchanged;
  - R4 negatives: missing evidence, wrong run binding, wrong endpoint, wrong window or year, tampered weight or first/last year, duplicates, orphans, an excluded work, and a content-pin mismatch;
  - zero edges never PASS;
  - deep-iteration regressions.
- **Real cohorts.**
  - The actual graph entry point ran on B2 and 4e.
  - R4 then verified every exported edge from the materialized output, re-opening the bound J09 and J11 inputs.
  - TE-G4-2 recomputed both cohorts independently from the inputs and confirmed edge-set completeness, which R4 alone does not check.

## 6. Per-cohort counts

Each figure is labelled by count family. "Candidates" are mention-pair candidates; "edges" are canonical edges.

| Count | B2 | 4e |
|---|---|---|
| Input works / mentions / J08 pairs | 100 / 314 / 666 | 10 / 25 / 38 |
| Mention status ACCEPTED / UNRESOLVED / CONFLICT / REJECTED / UNCOVERED | 115 / 77 / 6 / 16 / 100 | 12 / 7 / 0 / 0 / 6 |
| Works with ≥1 non-ACCEPTED mapping (incomplete) / complete / excluded | 78 / 22 / 0 | 9 / 1 / 0 |
| Candidates: kept | 281 | 14 |
| Candidates: excluded for an unresolved endpoint | 385 | 24 |
| ″ by endpoint status, counting candidates with ≥1 endpoint of that status (U / C / R / UNCOV) | 163 / 27 / 50 / 200 | 23 / 0 / 0 / 1 |
| ″ counting endpoints instead (TE-G4-2 convention) | 214 / 29 / 63 / 355 | 26 / 0 / 0 / 2 |
| Canonical self-pair removals / candidates on excluded works | 0 / 0 | 0 / 0 |
| Work contributions / within-work consolidations | 281 / 0 | 14 / 0 |
| **Exported canonical edges / total weight** | **280 / 281** | **14 / 14** |
| Evidence rows (from the R4 summary) | 281 | 14 |
| **R4: verified edges / total** | **280 / 280, PASS** | **14 / 14, PASS** |
| Evidence violations / failing-evidence rows / orphan keys | none / 0 / 0 | none / 0 / 0 |

- **B2 weight against edges:** 281 contributions fall on 280 edges because one edge (`ce1:604e51ed1eb07be17f47f4100c0a5cee`) is supported by 2 works.
- **The 280/14 and 77/0 probes:** 280/14 is reproduced by this resolved-subset policy. 77/0 is the old FX-COMPLETE-WORK-1 count, which drops every work with any non-ACCEPTED mention: 78 of 100 works in B2 and 9 of 10 in 4e. The outputs were not forced to match either figure.
- **Real data does not exercise** self-pairs, consolidation, integrity rejection or excluded works. Only the fixtures cover those paths.

## 7. Independent reviews

| Review | Verdict | Remaining findings |
|---|---|---|
| CR-G4-1 (record 07) | APPROVE | LOW 1–4 and NIT 7–9 repaired in SP-G4-1R |
| TE-G4-1 (record 08) | 1 defect (R-09) | Repaired |
| CR-G4-2 (record 13) | APPROVE | P-G4-L1; NIT on secondary reason codes for excluded works (none occurred); INFO items |
| CR-G4-3 (record 19) | APPROVE | LOW: the LPA deep test relies on a heap-dependent OOM. LOW/INFO: no AQE-on deep coverage. INFO: cause of the byte variance not diagnosed; scalafmt cache. |
| TE-G4-2 (record 23) | 0 differences | Counting-convention note (both conventions are shown above) |

## 8. Open items (none closed silently)

- **Owner decision, byte identity (record 16).** Accept "identical rows, row order, counts, invariants, iteration counts and shuffle evidence" in place of raw Parquet byte identity. Raw bytes vary between runs of identical code (45/47 files). The cause of that variance is not diagnosed.
- **AQE-on deep iteration is unexercised.** The local runners hard-code AQE off (`CollabTestSupport.scala:52`), and both cohort runs had AQE off. Production defaults to AQE on. Closing this needs a source order.
- **P-G4-L1.** `readVerified` does not recount `edgeEvidenceRows`. R4 counts the rows directly.
- **R4 scope.** R4 covers `edge-evidence-v0` only. The Phase 5 record 881 residual on GraphEdge/`sev1` evidence is not closed.
- **Unverified metric tables.** TE did not independently verify components, communities, bridges or paths. Shortest paths were not exercised on real input (0 path pairs).
- **Phase 5 reader change.** The accepted Phase 5 `ResolutionReader` gained the additive field `completionSha256`.
- **Pin semantics.** The DBLP_EXTRACT pin is the J11 completion's own statement. The DBLP run is not re-opened.
- **No entity-resolution-engineer review of G4.** A consult is recommended.
- **Carried open:** P-L1, P-N1 and P-N2; CR-6 F1–F7, with F3 extended; the earlier input-binding limits.
- **Not claimed:** G3 (work-link-v1), shared contracts (G5), cloud or EMR execution, full Phase 6.

## 9. Recommendation

The orchestrator recommends **owner acceptance as LOCAL work only**:
- the G4-RESOLVED-PAIRS-v0 implementation;
- the SP-G4-3 iteration fix;
- the edge-evidence representation and verifier;
- the B2 and 4e local graph runs with exhaustive R4 PASS.

The scope is the 21-file snapshot of record 16. It is subject to:
1. the byte-identity decision above;
2. an explicit choice to carry the AQE-on gap as a limit, or to order a fix before any EMR run;
3. noting the G4-only whole-work exclusion on an integrity-rejected J08 pair row.

Commit preparation remains a separate owner decision.
