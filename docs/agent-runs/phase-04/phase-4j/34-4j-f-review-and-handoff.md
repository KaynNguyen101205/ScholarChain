# 4J-F: final integrated gates, whole-slice review and handoff (orchestrator record; `32`)

**Status:** reviewed handoff. **Verdict: code-reviewer APPROVE** for the whole Phase 4J slice, with no HUMAN-STOP and no production defect.

**Decision needed:**
- Phase 4J acceptance.
- Commit authorization, which is a separate decision.

**Repository state:**
- HEAD is `c356db28efa23894bf61fb4f7a0a6973a3db1968` and the index is empty.
- Nothing was staged, committed or pushed.
- There was no network, AWS, acquisition or dataset-cache access.
- The 626 excluded files are untouched.

## 1. Preconditions (`32` item 1)

These are recorded in `gates/4j-f/preconditions.txt`:
- main at `c356db2`, with an empty index;
- the 4J-E handoff pin `gates/4j-e/handoff-package.sha256` verified;
- frozen expectations, the original fixture-run inventory (96), the fixture copies (98, including 2 `fixture-provenance.json`) and their provenance verified.

The cumulative delta was reconciled to **164 paths**. Two documented path supersessions apply (`gates/4j-f/delta-cumulative-supersessions.txt`):
- `GraphExportSpec.scala`: the 4J-B pin is superseded by the 4J-E pin;
- `HadoopTestWiringSpec.scala`: the 4J-0 pin is superseded by the 4J-E pin.

The working-tree change set equals the cumulative delta. All earlier pins (4J-0, B, C, D, E) are preserved unchanged as historical records.

## 2. F-1 and F-2 repairs (`32` item 2; test-engineer, 4J-F-TE-1)

Exactly 3 files changed. They are pinned in `gates/4j-f/delta-4j-f.sha256`:

| File | sha256 |
|---|---|
| `tests/adversarial/hadoop/.../GraphCandidateExportAdversarialSpec.scala` | `160234244377b9c8…` |
| `tests/adversarial/hadoop/.../GraphExportMaskedDeterminismAdversarialSpec.scala` | `e32bd8d6497c31b0…` |
| `tests/adversarial/hadoop/.../GraphExportAdversarialSupport.scala` | `bd090662b28ac151…` |

No production file and no new source file were added. The frozen oracle is unchanged (`gates/4j-f/te1/00-unchanged.sha256`).

### F-1: refused before outcome access. Closed.

- **Recording:** an `AccessRecordingFileSystem` records 0 `run-outcome.json` operations on `EXPORT_MANIFEST_MALFORMED`.
- **Discriminating construction:** with `rebind = false`, the production gate returns MALFORMED, while a G5-first evaluation would return `EXPORT_MANIFEST_MISMATCH`.
- **The wrong order fails:** an outcome-first stub returns the same refusal eventually. The test rejects it in both variants, because of the access assertion.
- **Positive control:** the recorder does see outcome access when the gate reaches G4, so the pass is not vacuous.
- **Limit:** the wrong order is a test-local stub, not a mutated production gate.

### F-2: properties that held only by implication. Closed.

Each property below now has a direct test, with a positive control, on both the pinned and alternate exports:
- **(iii)** the five M paths exist before masking;
- **(i)** no `run-[0-9a-f]{32}` remains after masking;
- **(ii)** `content` has no RunId, no completion digest, no `/`-leading value and no timestamp (the timestamp detector is ISO-like only);
- **(iv)** the synthetic zero-author count is 2.

The five approved mask sites and the unrelated-title negative control are preserved.

### Focused gates

These are in `gates/4j-f/te1/`. Every `sbt` run was isolated behind a preflight.

| Log | Result |
|---|---|
| `01` | scalafmt test, red (format only). Preserved |
| `02` | Format run |
| `03` | scalafmt test, green |
| `04` | Focused 66/66: wiring 8, determinism 13, adversarial 45 |
| `05` | `hadoop/test`: 1734 run, 0 failed, 1 canceled |

All 4J-E test names are preserved.

**Note on scripts:** `te1/fmt.sh` and `te1/run-sbt.sh` are test-engineer's scratchpad scripts. The orchestrator copied them into `gates/` together with the logs; every file there has the same 19:15 copy time.

## 3. N-1 (`32` item 3)

N-1 is recorded in `33`:
- **Owner:** spark-engineer.
- **Status:** OPEN, blocking before any Phase 6 Spark consumer or the 100k run.
- **Exit criterion:** bounded reading, at `bytes` + 1, of a tampered oversized file, plus a feature test showing `FILE_DIGEST_MISMATCH` before the whole file is loaded.

There was no N-1 implementation and no scale run.

## 4. Final integrated gate (`32` item 4)

**Script:** `gates/4j-f/run-final-4jf.sh`. **Output:** `gates/4j-f/final/`. It ran from 2026-11-07T01:16:08Z to 01:23:41Z.

| Check | Result |
|---|---|
| G-1 preflight | No other `sbt` or dataset suite running |
| Tree pin `tree.4j-f.sha256` | 580/580 OK, both before and after |
| Delta pre-check `delta-cumulative-final.sha256` | 164/164 OK |
| Frozen expectations / fixture runs / fixture copies | 0 not OK each |
| `expected_graph_export.py --check` | Exit 0: identical (2 files), 13 cross-checks |
| `gen_graph_export_vectors.py --check` | Exit 0: identical, 161 vectors |
| `orch_verify_4jc.py` | Exit 0: ALL CHECKS PASSED |
| `sbt check` (alone) | **Exit 0, `*** FAILED` count 0**. `markTestRun`: contractTests 912, core 1668, core212 1668, hadoop 1734, sparkAnalytics 82 (entityResolution, rag, services and storage have 0). Marker refreshed 19:23:40 local |
| HADOOP-WALK-VANISHED | 0 |

**Canceled test, reported separately:** 1 test, `VanishToleranceSpec` "an unreadable directory is rethrown, even under the vanishable root".
- It is canceled under the offline wrapper's `--keep-caps`, where the directory is still readable.
- It is **not** live AccessDenied coverage. It was accepted in `09` §6 and `10`; the owner is test-engineer.

**Failed attempts preserved:** `te1/01` (format only). The final gate had no failed attempt. The `ChecksumException` stack at `final/check.out.txt:21318` comes from a Spark tamper test; `GraphExportReader.decodeFile` catches it, so it is not a failure.

## 5. Whole-slice review: code-reviewer APPROVE

The reviewer was read-only. It reviewed all 164 paths and saw the final gate before giving its verdict.

| # | Criterion | Disposition | Principal evidence | Remaining limit |
|---|---|---|---|---|
| 1 | Counts reconcile | MET | `GraphExportExpectedSpec.scala:189-201`; `GraphExportCountIdentitySpec.scala:37-152` (C1-C6, L1-L7); adversarial duplicate layers; `final/orch-verify.out.txt` | Mention-level units; not evaluated at scale |
| 2 | Provenance on every row | MET-WITH-LIMIT | Guard `GraphExportJob.scala:215-239`; codec `SourceRecords.scala:761-770`; `GraphExportExpectedSpec.scala:154-179`; F-2 (iii) | No J09 test for the "names no source" and "another policy" branches (INFO) |
| 3 | Partitions | MET | `GraphExportJobSpec.scala:66-77`; `GraphExportReaderSpec.scala:566-586, 1011-1064`; G7 | Phase 6 must read through `ValidatedExport` (the `year=` directory shadows the row's year) |
| 4 | Mention level only | MET-WITH-LIMIT | Spark: `GraphExportReaderSpec.scala:1170-1175, 1216-1229`. Hadoop: guard `GraphExportJob.scala:315-316` | **LOW-1** |
| 5 | Determinism | MET-WITH-LIMIT | (a) `GraphExportMaskedDeterminismAdversarialSpec.scala:58-170, 227-403`; (b) and (c) `GraphExportDeterminismSpec.scala:65-93` | (b) and (c) cover the seed fixture only; (a) uses 2 reducers; masked equality is not byte identity; **LOW-2** |
| 6 | Fail closed | MET | `GraphExportRefusalSpec.scala:93-229`; `GraphExportPublicationSpec.scala:46-263`; adversarial S-8 harness | I-G11 and the U3-to-commit window are documented only; H-C residuals |
| 7 | Contract in both variants | MET | core and core212 1668 each; vectors identical; `GraphExport.scala` in the shared root | `manifestRefused` asserts Left only (INFO) |
| 8 | Spark reads without collect | MET-WITH-LIMIT | `GraphExportReaderSpec.scala:766-815` (22 `count at` jobs, collect control, class-load probe) | N-1; no masked-digest verification; unsigned manifest; REVOCATION_FAILED invisible; A2, A3 |
| 9 | Adversarial | MET | 45/45 in `4j-f/te1/04-focused-1.out.txt:113-157`; final gate | Bounded inputs; no chmod-based construction |
| 10 | Repository gate | MET | §4; G-3 tolerant helpers | One canceled permission test; two `Files.list` streams left unclosed (INFO) |
| 11 | JOBS.md | MET-WITH-LIMIT | `modules/hadoop/JOBS.md:1195-1383` | **LOW-2** at :1359 |
| 12 | Review | MET | Design APPROVE `17` §1; this APPROVE | — |
| 13 | Fixture parity | MET | `GraphExportFixtureParitySpec.scala:368-429`; F5 :468-493 | Run-leaf differences are measured, not asserted |
| 14 | No absolute paths, full provenance | MET | `GraphExportFixtureParitySpec.scala:208, 291, 341-361`; `GraphExportReaderSpec.scala:712-762` | — |
| 15 | Raw-extract acceptance | MET-WITH-LIMIT | `GraphExportEvidencePinSpec.scala:17-66`; `GraphExportReaderSpec.scala:596-619` (S1 `REAL_RAW_EXTRACT`); parity S1 cases | The 40-record S1 subset only (32 accepted works), not the pinned dump |

### Findings

The orchestrator spot-checked both LOW findings against source and confirmed them.

**LOW-1** (owner hadoop-engineer; or test-engineer for an adversarial case):
- The J09 reducer's mention-level guard (`GraphExportJob.scala:315-316`, "an authorship carries a researcherId, resolution or confidence") has no Hadoop-side test. `git grep` finds no test that names its message.
- Deleting the guard would leave every existing test green, because every upstream fixture carries nulls.
- Spark still refuses such rows (`NOT_MENTION_LEVEL`).

**LOW-2** (owner hadoop-engineer):
- `JOBS.md:1359` and `GraphExportDeterminismSpec.scala:11-13` credit `GraphExportExpectedSpec` with variant (a).
- That spec pins RunIds (`GraphExportExpectedSpec.scala:93-106`) and never varies them.
- Only 4J-E's `GraphExportMaskedDeterminismAdversarialSpec` performs variant (a). The wording conflates the two comparisons that `32` item 5 keeps separate.

**INFO:**
- unclosed `Files.list` streams;
- untested sourceProblem branches;
- F-1 wrong order shown against a stub;
- ISO-only timestamp detector;
- parity leaf differences measured, not asserted;
- G3 reads the manifest uncapped (accepted in `19` S-5).

### Cross-slice checks

- **Scala boundary:** holds. Shared `GraphExport.scala`; no hadoop reference from Spark main code; class-load probe green; `checkScalaBoundary` green; no build change.
- **Ownership:** all 164 paths are within their owners' territory.
- **Weakened assertions:** none found.
- **Production defects:** none. The tracked main changes are additive or comment-only.

## 6. Precise evidence claims (`32` item 5)

**Fixture reproduction.** Repaired J09 reproduced the fixture part files and the `files[]` lists byte for byte (`GraphExportFixtureParitySpec.scala:408-422`). Two manifest hash fields differed: `run.upstream.runOutcomeSha256` and `run.upstream.runManifestSha256`. These were observed in measure lines (`4j-e/te1/05-focused-2.out.txt:20,23`), not asserted.

**Variant (b), the fixed-RunId reducer comparison** (4J-C, `26` §3.4):
- seed fixture with pinned RunIds;
- reducers 1 against 2;
- unmasked line multisets equal per table and partition.

**Variant (a), the alternate-RunId comparison** (4J-E, `31` §5):
- equality after masking the five M sites;
- the unrelated-title change is still detected;
- the manifests are asserted to differ.

Masked equality is not byte identity. Because of LOW-2, two in-tree comments currently blur this separation.

**Graph counts** (mention-level):

| Fixture | works | mentions | mention-to-work edges | mention-pair edges |
|---|---|---|---|---|
| S2 | 10 | 25 | 25 | 38 |
| S1 | 32 | 43 | 43 | 239 |

The graph is a disjoint union of per-work cliques (H-B). These are not researcher counts.

**Carried forward:**
- the unsigned-manifest trust assumption (Spark trusts it);
- Spark's lack of masked-digest verification;
- the in-memory export sort limit (64 MiB bound on listed export bytes; R-4J-A-1);
- the **unproven** historical I6 cause (INFERRED, `09` §4).

## 7. Residual owners

| Item | Owner | Status / exit |
|---|---|---|
| N-1 | spark-engineer | OPEN, **blocking** before Phase 6 or the 100k run; exit in `33` |
| N-2 | spark-engineer | Optional INFO (`29` §7) |
| A2, A3 | spark-engineer (by module ownership) | Carried Spark-local behaviour (`29` §7) |
| F-6 (`framedLines` holds one file) | spark-engineer | Revisit with the 100k decision |
| INFO-D (`26`) | hadoop-engineer | Later item, not blocking |
| H-C (1)-(8) | Human-accepted in `18` | Only R-4J-A-1 has an exit: a single-reducer MapReduce sort stage before the 100k run (`12` §6.3). It has no named owner (hadoop-engineer by module) |
| LOW-1 | hadoop-engineer or test-engineer | New; carry or fix (tests only) |
| LOW-2 | hadoop-engineer | New; carry or fix (comment and documentation only) |
| Canceled permission test | test-engineer | Accepted (`09` §6, `10`); not live AccessDenied coverage |
| Historical I6 cause | none (historical) | INFERRED, unproven; acknowledged in `10` |

## 8. Final delta and evidence pins

| Pin | sha256 |
|---|---|
| `gates/4j-f/delta-cumulative-final.sha256` (164 paths) | `39f35a2cf737b6973cd453ab57d82148fd99a43e8aafc58e9247dd334565a0fa` |
| `gates/4j-f/delta-4j-f.sha256` (3 paths) | `8ab39af7913039935f1a76e59cd0241f8b3f3ffbc77e943855f839d9812a258e` |
| `gates/4j-f/delta-cumulative-supersessions.txt` | `9b973380ed61392aa5b89d3d6b911c3bf417e2a4ab165f9261ead978d3dede56` |
| `gates/4j-f/tree.4j-f.sha256` (580 files) | `9f388494f148d2cb601810cc4156af8ae235cd4ef5593d05b416b9efb6a0f9de` |
| `gates/4j-f/final/final.summary.txt` | `da9425ed4e785217312d1a0326b77d1d34e7d43fdea6dcde34e5abc695f7d206` |
| `32-order-4j-f.txt` | `f342f718d5f4a3ccace89900e2aa8350ea0684bd42c86af41c97ab8c648b8ca3` |
| `33-n1-blocking-prerequisite.md` | `fffd515f7fd98e082e89aaf8654b898651406008bb9f0a17258414075298d871` |

The handoff package, including this record, is pinned in `gates/4j-f/handoff-package.sha256`.

## 9. Decisions for the human

1. **Accept Phase 4J** within the limits in §5 and §7, or do not.
2. **LOW-1 and LOW-2:** carry them with the owners above, or authorize a small fix order first. A fix order would touch tests and documentation only, and would need a re-run of `sbt check` and a re-review.
3. **Owners for H-C:** whether to name owners for the H-C residuals, in particular R-4J-A-1, in the acceptance record.
4. **Commit authorization:** a separate decision. N-1 remains blocking before Phase 6 or the 100k run in any case.
