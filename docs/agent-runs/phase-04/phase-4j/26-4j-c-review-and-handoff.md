# 4J-C: J09 implementation, pinned fixture runs, reviews (APPROVE) and handoff (orchestrator)

**Authority:** `24`. **Stop point:** the reviewed 4J-C handoff.

**Preconditions:** all verified against their full recorded hashes (`gates/4j-c/preconditions.txt`).

## 1. Changed paths and pins

**The 4J-C delta:** 19 paths, all under `modules/hadoop/**` and owned by hadoop-engineer. They are pinned in `gates/4j-c/delta-4j-c-r1.sha256` (paths in `delta-paths-4j-c-r1.txt`). That supersedes the pre-repair pin `delta-4j-c.sha256`.

| Path | Kind | SHA-256 (final) |
|---|---|---|
| `modules/hadoop/src/main/scala/scholarchain/hadoop/GraphExportPublication.scala` | new | `cde6aac5d3ef1f327db84862e64c34e008fa0ea5736f0df5916a2404798ccb53` |
| `modules/hadoop/src/main/scala/scholarchain/hadoop/GraphExportJob.scala` | new | `54f601ef2615b215484666ed65dd054d11996b523c5ea25bc69416babef7c936` |
| `modules/hadoop/src/main/scala/scholarchain/hadoop/GraphExportPipeline.scala` | new | `bfc467481f54b963a79968d47f99dbb995e402c2fc76b1061e472072cce0226e` |
| `modules/hadoop/src/main/scala/scholarchain/hadoop/PublicationGate.scala` | modified, additive | `750048fe35a69f605437faa4b1d42494501eea656bc2eee4adb665181f0ddc5a` |
| `modules/hadoop/src/main/scala/scholarchain/hadoop/IdentifierPublication.scala` | modified, B-13 comment only | `9f46cef579b4b437eece5cb1adce5a48191b8e8d774868f5a3bccebeedeae861` |
| `modules/hadoop/JOBS.md` | modified | `f2667f0f052ca2fba576a1bcff849fbee4039c295f9c1874bf6e9b162fd192b8` |
| 13 test files under `modules/hadoop/src/test/scala/scholarchain/hadoop/` | new | in `delta-4j-c-r1.sha256` |

**The 13 test files:** `GraphExport{EvidencePin,Refusal,CountIdentity,Gate,Bound,Publication,Job,Determinism,Expected,Race}Spec`, `GraphExportTestSupport`, `LocalGraphExportRunner` and `LocalGraphExportRunnerSpec`.

**Diff evidence:** the tracked diff of the three tracked files against HEAD is in `gates/4j-c/tracked-files.diff`.

**Unchanged:**
- `modules/core/**`, `modules/spark/**`, `tests/**`, `build.sbt`, `project/*` and `.claude/**`, beyond the accepted 4J-0 and 4J-B deltas. The orchestrator checked this with `git status`.
- The frozen oracle (5 of 5 OK).
- The 4J-B delta (8 of 8) and the 4J-0 delta (32 of 32).
- No path outside the 19 differs between the pre-repair and repaired tree pins.

## 2. Gate results (OBSERVED; each sbt run alone, G-1)

| Gate | Result | Evidence |
|---|---|---|
| Initial implementation, `hadoop/test` | 1652 run, 0 failed, 1 canceled. One red focused test, preserved and classified as a test-setup artifact of kept capabilities; fixed in the test only | `gates/4j-c/he1/`, including `focused-all-1.out.txt` |
| First gate-of-record `sbt check` (pre-repair tree, 474 files) | exit 0, 0 `*** FAILED`; hadoop 1652 | `gates/4j-c/check/` |
| Repair (4J-C-HE-2): focused 39/39; `hadoop/test` 1661, 0 failed, 1 canceled; `GraphExportExpectedSpec` 5/5 | green | `gates/4j-c/repair/` |
| **Final gate-of-record `sbt check`** (repaired tree, `tree.4j-c-r1.sha256`, 475 files) | **exit 0, 0 `*** FAILED`.** contractTests 912, core 1663, core212 1663, **hadoop 1661** (1569 before 4J-C, plus 92 new), sparkAnalytics 5, all Passed. **Canceled 1:** the 4J-0 permission test, which is **not live AccessDenied coverage**. 0 `HADOOP-WALK-VANISHED` lines. Tree pins 475/475 before and after. Marker `2026-11-06T20:49:34.181593930Z` | `gates/4j-c/check-r1/` |

**Each failing result was preserved:** the one red focused test (above) and the two scalafmt format-only reds, in the agent logs.

## 3. The fixture-run evidence (the pinned Hadoop outputs for the later Spark owner)

**Location:** `modules/hadoop/target/4j/fixture-runs/{s2,s1}/{dblp,export}/`. These are full run trees, git-ignored, and kept outside Git.

**The export-file pins:** `gates/4j-c/fixture-runs.sha256`, SHA-256 `aac6e022f516fec0e41aeb2d8fc6deb36e35e25441729e687fab7327cfba2358`. It holds 96 entries: 94 part files and 2 manifests, **all OK at handoff**.

| Run | Upstream RunId | J09 RunId | Snapshot | Class | Manifest SHA-256 | Export bytes | Listed files |
|---|---|---|---|---|---|---|---|
| S2 | `run-0000000000000000000000004a020d01` | `run-0000000000000000000000004a020e01` | `2026-10-03` | REAL_RESERIALIZED | `ea14826e85a056282dadd978170b7314d429bc7c3c65c8dfb17bb25b132d67c5` | 63,993 | 35 |
| S1 (declarations `dblp-2023-06-28.char-entities.dtd`) | `run-0000000000000000000000004a010d01` | `run-0000000000000000000000004a010e01` | `2026-10-03-raw-s1` | REAL_RAW_EXTRACT | `9a6660bee3e8fdb7d02221e42639a8526ede69074f19fb5bd25b451e60e760a4` | 240,257 | 59 |

Both runs ended SUCCEEDED and COMMITTED.

### 3.1 Count reconciliation (all mention level)

Equal to the frozen oracle and to the upstream counters. Checked by hadoop-engineer's in-process spec **and** by the orchestrator's independent verifier (`gates/4j-c/orch_verify_4jc.py`, output `orch-verify.out.txt`: ALL CHECKS PASSED, re-run after the repair).

| Run | Works | Mentions | Mention-to-work edges | Mention-pair edges | Isolated mentions | Zero-author works | Partitions (works/teams/authorships/pairs) |
|---|---|---|---|---|---|---|---|
| S2 | 10 | 25 | 25 | 38 | 5 | 0 | 10/10/10/5 |
| S1 | 32 | 43 | 43 | 239 | 13 | 15 | 17/17/12/4. The null year appears in works and teams only |

### 3.2 Byte preservation (OBSERVED by both checks)

**The check:** the exported lines equal the upstream J01, J07 and J08 lines as exact byte multisets, per table.

| Run | works | teams | authorships | pairs |
|---|---|---|---|---|
| S2 | 10 | 10 | 25 | 38 |
| S1 | 32 | 32 | 43 | 239 |

**Every partition's line multiset equals the frozen predicted lines.** Manifest `content` equals the frozen predicted content.

### 3.3 File-list order (F4)

The manifest `files` are in strictly ascending unsigned-UTF-8 path order: `authorships/…`, then `pairs/…`, then `teams/…`, then `works/…`. This was verified by the orchestrator's script and asserted as written in `GraphExportGateSpec`.

### 3.4 Determinism

Only the comparisons actually performed are reported, all on the seed fixture with pinned RunIds:
- **(b) Reducers 1 against 2, for both the upstream and J09:** equal unmasked line multisets per table and partition; `content` byte-equal; `run` equal in shape.
- **(c) A repeat with 2 reducers:** byte-identical part files, equal `files`, equal job-completion hashes, and byte-equal `content`.
- **Not compared byte for byte:**
  - `run.upstream.runOutcomeSha256` and `run.upstream.runManifestSha256`, which cover clock and path values;
  - in (b), `run.files`, whose part split depends on the reducer count.
- **Variant (a), with masking of `provenance.runId`, is not performed here.** It belongs to 4J-E.

### 3.5 What the fixture runs do and do not show

**Shown:** the stored S2 and S1 run outputs match the frozen oracle.

**The fixture runs were produced by the pre-repair code.** The repair did not touch the success path. Its changes were:
- a catch-and-rethrow in the reducer;
- a no-op seam;
- a pre-creation refusal code;
- documentation and tests.

**The repaired code reproduces the frozen oracle in-process** (`GraphExportExpectedSpec` 5/5, inside the final `sbt check`). So the repaired code and the stored fixtures agree with the same oracle. That the repaired code would write byte-identical fixture files is INFERRED: the runs were not regenerated.

## 4. Reviews

**Review 01** (4J-C-REVIEW-FINAL, `25`): **APPROVE**, with no human-stop items.
- **Rulings:** hadoop-engineer's new names, interpretations and extra reducer check were accepted, and the red-test fix was ruled legitimate.
- **Findings:** LOW-1 to LOW-4 and INFO-5 to INFO-9, all dispositioned.

**The repair,** 4J-C-HE-2 (`gates/4j-c/repair/`), closed every finding:

| Finding | Fix |
|---|---|
| LOW-1 | A reducer `Throwable` marks failure, so it no longer reports a false `EXPORT_ROW_MISMATCH`. Tested |
| LOW-2 | Deterministic `GraphExportRaceSpec` tests for every reachable `UPSTREAM_CHANGED_DURING_GATE` site, and a `beforePrescan` seam test for the pre-scan `UPSTREAM_CHANGED`. **Residual 8 is removed, so no new residual is put to the human** |
| LOW-3 | The `JOBS.md` wording is corrected. The runner's `--log-dir` stays outside the run directory |
| LOW-4 | Two tracked `dblp-slice-v1` run manifests, SHA-pinned, are accepted, with one field more or fewer refused. Acceptance is not widened |
| INFO-5 | A new REFUSED `PRECONDITION_FAILED`. Nothing is written |
| INFO-6 | The documentation is now accurate |
| INFO-7 | Two combined-order tests |

**Re-review** (4J-C-REVIEW-REPAIR): **APPROVE**, conditional on the final `sbt check`. **That condition is met (§2).**
- The reviewer confirmed that the one untested re-read site (`PublicationGate.scala:1295-1297`) is **unreachable** without a SHA-256 collision.
- It confirmed that `PRECONDITION_FAILED` arises only before creation and writes nothing.
- It found no weakened assertion and **no human stop.**

**Its INFO items:**
- **A:** the diff is attached (`tracked-files.diff`).
- **B:** no drift outside the delta between the tree pins (checked by the orchestrator).
- **C:** a full audit of the 38 + 9 manifests was not reproduced. It is optional, and the exact-set check fails closed.
- **D (pre-existing):** steps 5-10 map any non-fatal exception to `UPSTREAM_REFUSED`/`READ_FAILED`. It fails closed and writes nothing. **Carried as a later hadoop-engineer item.**
- **E:** the gate condition, now met.

## 5. Unresolved findings and carried items

- **F1** (domain-engineer): **due before 4J-F.** A feature test for a signed-byte sort regression in `GraphExportCanonical`. Untouched.
- **F5** (test-engineer): **assigned to 4J-E.** The three-way masked-digest check. Untouched.
- **INFO-9 → 4J-D** (spark-engineer): `run-manifest.json` and `run-outcome.json` hold absolute paths. The fixture copy must keep **strictly** to the closed file set of `14` B-7 (c): the four table directories with the listed part files, `graph-export-manifest.json`, and `fixture-provenance.json` written by spark-engineer. Copied files must be verified against `gates/4j-c/fixture-runs.sha256`.
- **INFO-D:** a later hadoop-engineer item. Not blocking.
- **INFO-C:** optional.
- **The H-C residuals still apply:**
  - Spark trusts an unsigned manifest;
  - the masked digest is not verified on the Spark side;
  - the in-memory sort is bounded at 64 MiB of listed export bytes, with heap use a multiple of that (R-4J-A-1);
  - upstream refusals leave no run-directory record.

  **The 100k run needs a separate scalability decision.**
- **Process note:** permission-based fault injection does not work under the offline wrapper's kept capabilities. Later stages should not use chmod-based constructions.

## 6. State at the handoff (OBSERVED)

- HEAD is `c356db28efa23894bf61fb4f7a0a6973a3db1968`, with 0 staged.
- **Unstaged:** 4J-0 (32), 4J-B (8) and 4J-C (19) deltas, all OK against their pins.
- The 626 excluded files are unchanged.
- No change to `.claude`, the build or `modules/spark`.

**Not done in this order:**
- no Spark fixture copying or reader;
- no 100k run;
- no network, dataset-cache traversal, acquisition, AWS or Terraform apply;
- no cleanup, staging, commit or push.

**Logs:** each owner had one location.

| Owner | Location |
|---|---|
| hadoop-engineer | `modules/hadoop/target/4j-c/` and `/repair/` |
| orchestrator | `gates/4j-c/` |
| code-reviewer | wrote nothing |

The full run trees stay git-ignored under `modules/hadoop/target/4j/`.

## 7. Next decision

**The human decides whether to authorize 4J-D:** spark-engineer's Scala 2.12 `GraphExportReader` and `GraphExportReaderSpec`, plus copying the S2 and S1 fixtures from the pinned runs (§3) into `modules/spark/src/test/resources/graph-export{,-s1}/**`, under the closed file set and INFO-9. Per `12` §8 and `14` B-2.2, B-11, B-12 and B-14, `16` C-5 and C-6, and `19` S-3.
