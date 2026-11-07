# Phase 4J acceptance record and commit proposal (orchestrator record; `38`)

**Human acceptance (`38`, verbatim):** "I accept Phase 4J for the bounded offline, DBLP-only, mention-level J09 export and Spark reader described in record 37. This is my project acceptance of slice 4J. Phase 4 remains open."

**Commit status:** a proposal only.
- Nothing is staged, committed or pushed.
- HEAD is `c356db28efa23894bf61fb4f7a0a6973a3db1968`, and the index is empty.
- Staging, commit and push need a separate human order.

## 1. Preconditions (`38` item 1; `gates/4j-accept/preconditions.txt`, 2026-11-07T02:21:03Z)

| Check | Recorded digest | Result |
|---|---|---|
| HEAD and index | `c356db28…`, 0 entries | OK |
| `gates/4j-f2/handoff-package.sha256` (record 37) | `39537779169d00b68a027b023682d96cd4e6893af7490994673bb468b4d4c658` | Matches the human's digest; 10/10 members OK |
| `gates/4j-f2/delta-cumulative-4j-f2.sha256` (164 paths; record 37 §6 supersessions applied) | `bfe785e618c8fc0a01ff96047eada14d14855051f3d08cf79892226ed1c45f26` | 164/164 OK |
| `gates/4j-f2/tree.4j-f2.sha256` (580 files) | `70126c19d2236f56533467594291682cbd71d53569066502ac6672055ab7c965` | 580/580 OK |
| `gates/4j-f2/final/final.summary.txt` | `42b2dae0cbdfd002961498d6460c103adbc8827f8963ba6ac5fb9bd53e5b42c4` | OK |
| `gates/4j-b/expectations.frozen.sha256` | `1f72c28e4dd6b31686d818e2714c2aeb43628ec88a204d6d3113d63bebd4d009` | 5/5 OK |
| `gates/4j-c/fixture-runs.sha256` | `aac6e022f516fec0e41aeb2d8fc6deb36e35e25441729e687fab7327cfba2358` | 96/96 OK |
| `gates/4j-d/fixture-copy.sha256` | `c35e34b1d170775e3ebaa1edccef84369235d4e8bfec52327d25e96fdfcd4751` | 98/98 OK |

**No drift.** The live tree equals the reviewed tree, so the 4J-F2 final gates are reused. No new `sbt` run was made for this record.

## 2. Final disposition: 11 MET, 4 MET WITH LIMITS (2, 5, 8, 15), 0 NOT MET

The evidence is in `34` §5, as updated by `37` §4.

| # | Criterion | Disposition | Remaining limit |
|---|---|---|---|
| 1 | Counts reconcile | MET | Mention-level units; not evaluated at scale |
| 2 | Provenance on every row | **MET WITH LIMITS** | No J09 test for the sourceProblem "names no source" and "another policy" branches |
| 3 | Partitions | MET | Phase 6 must read through `ValidatedExport` |
| 4 | Mention level only | MET | The `researcherId` and `confidence` disjuncts are equivalent mutants under the current codec, guarded by the reachability tripwire |
| 5 | Determinism | **MET WITH LIMITS** | (b) and (c) cover the seed fixture only; (a) uses 2 reducers; masked equality is not byte identity |
| 6 | Fail closed | MET | I-G11 and the U3-to-commit window are documented only (H-C) |
| 7 | Contract in both variants | MET | `manifestRefused` asserts Left only (INFO) |
| 8 | Spark reads without collect | **MET WITH LIMITS** | N-1; no masked-digest verification; unsigned manifest; `REVOCATION_FAILED` invisible; A2, A3 |
| 9 | Adversarial | MET | Bounded inputs; no chmod-based construction |
| 10 | Repository gate | MET | One canceled permission test |
| 11 | JOBS.md | MET | JOBS.md numbers the residuals 1-7; `36` maps them to H-C (1)-(8) |
| 12 | Review | MET | — |
| 13 | Fixture parity | MET | Run-leaf differences are measured, not asserted |
| 14 | No absolute paths, full provenance | MET | — |
| 15 | Raw-extract acceptance | **MET WITH LIMITS** | The 40-record S1 subset only (32 accepted works), not the pinned dump |

## 3. Precise claims, preserved

**Reducer comparison.** This is variant (b) in `GraphExportDeterminismSpec`, run with fixed run IDs on the seed fixture. With reducers 1 and 2, the unmasked line multisets are equal per table and partition, and `content` is byte-equal. Variant (c), a repeat with equal reducers, gives byte-identical part files.

**Masking comparison.** This is variant (a) in `GraphExportMaskedDeterminismAdversarialSpec`, run with alternate run IDs on S2, S1 and the synthetic input with 2 reducers.
- Rows are equal after masking the 5 M sites. These are `provenance.runId` in the 4 tables, plus `works:authors[*].provenance.runId`.
- An unrelated title change is still detected.
- The manifests are asserted to differ.
- Masked equality is not byte identity.

**Fixture parity.**
- The repaired J09 reproduced the fixture part files and `files[]` byte for byte. This is asserted in `GraphExportFixtureParitySpec`.
- Two manifest hash fields differed: `run.upstream.runOutcomeSha256` and `run.upstream.runManifestSha256`. These differences were observed in measure lines, not asserted.

**Graph counts (mention-level).**

| Fixture | Works | Mentions | Mention-to-work edges | Mention-pair edges |
|---|---|---|---|---|
| S2 | 10 | 25 | 25 | 38 |
| S1 | 32 | 43 | 43 | 239 |

**Fixture provenance.** The authorized fixture set holds 98 files under `modules/spark/src/test/resources/graph-export/` (S2, 37) and `graph-export-s1/` (S1, 61). The permission covers this set only, under H-A and D-J4 (`18`, `00`).
- 96 are export files, byte-equal to the pinned 4J-C fixture runs (`4j-c/fixture-runs.sha256`). The run trees themselves stay outside Git, under the ignored `modules/hadoop/target/4j/fixture-runs/`.
- 2 are `fixture-provenance.json` files, kept separate from the 96:

| File | sha256 |
|---|---|
| `graph-export/fixture-provenance.json` | `35ea2d2dfca7497e72d31b5d075a8d85658eba890ae887a707d634162917d9bd` |
| `graph-export-s1/fixture-provenance.json` | `77ee72ed30155c08caff916252e48f73e50705792ee808bb510596d63a09e5f6` |

- Each provenance file records `writtenBy`, `workOrder`, `authority`, `source`, `declarations`, `evidenceClass`, `snapshot`, `level` and `upstreamRunId`.
- `REAL_RAW_EXTRACT` is accepted only at J09 (D-J2).

**Mutation-test limits** (`37` §2):
- M1 (guard removed): 9 targeted tests failed.
- M2 (`resolution` disjunct removed): 3 failed.
- M3 and M4 (`researcherId` or `confidence` disjunct removed): all green. These are equivalent mutants, because the codec allows those fields only together with a resolution. The reachability test is the tripwire if the codec is ever loosened.
- CONFLICT shares one test with REJECTED, so it was not run against a mutant.
- The production source was restored to `54f601ef2615b215484666ed65dd054d11996b523c5ea25bc69416babef7c936`.

**Canceled permission test.** `VanishToleranceSpec` "an unreadable directory is rethrown, even under the vanishable root" is canceled under the offline wrapper's `--keep-caps`. It is not live AccessDenied coverage. It is accepted in `09` §6 and `10`; owner test-engineer.

**Carried assumptions:**
- Spark trusts the unsigned manifest.
- Spark does not verify the masked digest.
- The in-memory export sort runs within the 64 MiB bound.
- The historical I6 cause is unproven (INFERRED). D-J6 leaves the I6 raw log unopened.
- DEC-3 is pending. DEC-1, D-5b and D-8 are unchanged.

## 4. Gate observations by the agent that ran them

| Gate | Run by | Evidence |
|---|---|---|
| 4J-0 harness gates (S-1, check-1 to check-3) | orchestrator; test-engineer and hadoop-engineer for the focused runs | `08`, `09`; `gates/check-*`, `gates/s1`, `gates/te*`, `gates/he*` |
| 4J-B contract and vectors | domain-engineer (`gates/4j-b/domain`); test-engineer (`gates/4j-b/te*`); orchestrator `sbt check` (`gates/4j-b/check`) | `23` |
| 4J-C J09 and fixture runs | hadoop-engineer (`gates/4j-c/he1`, `/repair`); orchestrator `sbt check` and `orch_verify_4jc.py` (`gates/4j-c/check*`) | `26` |
| 4J-D Spark reader and fixture copy | spark-engineer (`gates/4j-d/se1`, `/repair`); orchestrator `sbt check` (`gates/4j-d/check*`) | `29` |
| 4J-E F1, parity, adversarial and determinism | domain-engineer (`gates/4j-e/domain-f1`); test-engineer (`gates/4j-e/te1`); orchestrator `sbt check` (`gates/4j-e/check`) | `31` |
| 4J-F F-1 and F-2 repairs | test-engineer (`gates/4j-f/te1`); orchestrator final gate (`gates/4j-f/final`) | `34` |
| 4J-F2 LOW-1 and LOW-2 repairs | test-engineer (`gates/4j-f2/te1`, focused 73/73); hadoop-engineer (`gates/4j-f2/he1`: focused 66/66, M1-M4, restore, final focused 73/73); orchestrator final gate (`gates/4j-f2/final`) | `37` |
| Gate of record (`gates/4j-f2/final`) | orchestrator | `sbt check` exit 0, 0 FAILED. contractTests 912, core 1668, core212 1668, hadoop 1746, sparkAnalytics 82. 1 canceled (above) |
| Reviews | code-reviewer, read-only: design APPROVE (`17`); whole-slice APPROVE (`34` §5); focused re-review APPROVE (`37` §4) | — |

## 5. Corrected citations, verified against their targets

The three corrections are in `36` row (5) and in `36`'s identifier note.

| # | Correction | Target checked | Result |
|---|---|---|---|
| 1 | The gate bound is cited as `19` S-1 G6 (:47) | `19:47`, under S-1: "**G6.** Sum `files[].bytes` as listed … `EXPORT_LIMIT_EXCEEDED` … No listed file has been opened or stat-ed at this point." | Correct |
| 2 | "Before any read" (from `17` L5) became "before any listed file is opened or stat-ed", citing `19:86` and `19:91`. `19:83` states that S-5 "replaces 17 L5" | `19:86`: "The manifest and outcome texts are read whole before G6". `19:91`: the settled H-C (5) wording | Correct |
| 3 | The JOBS.md residual range is `:1374-1382` (was `:1374-1384`) | `modules/hadoop/JOBS.md`: heading at :1374, items 1-7 at :1376-1382; the file has 1382 lines | Correct |

**Sequence.** These edits **followed** the code-reviewer APPROVE of 4J-F2. The re-review flagged them as finding 1 (LOW) against the pre-correction text of `36`. The orchestrator then applied them as citation-only changes, recorded them in `36`'s revision note, and did not send them for re-review.

The post-correction `36` (`99b86520879eb6b63551685a150226499965d2cebf973c8a5d4dc4a22d0af12c`) is the version pinned in the record-37 handoff package that the human accepted.

## 6. Human confirmations recorded (`38`)

- **H-C (1):** spark-engineer is confirmed as owner, consulting hadoop-engineer. Bring in domain-engineer if a proposed fix changes the shared manifest contract.
- **Common trigger, confirmed.** Before any of the following, the owners must re-evaluate each open H-C item for that use and record its disposition:
  - the first Phase 6 consumer of this export;
  - a cloud run that uses it;
  - the 100k run.

  This replaces the "derived" label in `36`.
- **Blockers preserved:**
  - **N-1** (spark-engineer) blocks Phase 6 and the 100k run. Its exit criterion is in `33`.
  - **The export-sorting prerequisite** (R-4J-A-1; hadoop-engineer leads, consulting spark-engineer) blocks the 100k run. The gate-side design is still due.
- **H-C (8)** stays CLOSED.

Every other owner, disposition and exit is as recorded in `36` and summarized in `37` §5.

## 7. Commit proposal (`38` items 3 and 4)

**Files:**
- **Allowlist:** `39-commit-allowlist.txt` lists literal paths, one per line, sorted.
- **SHA-256 inventory:** `39-commit-inventory.sha256` covers every allowlisted path except two: the inventory itself, and the package pin `gates/4j-accept/proposal-package.sha256`.
- **Package pin:** `gates/4j-accept/proposal-package.sha256` pins the allowlist, the inventory and the proposal files.
- **Proposed message:** `gates/4j-accept/commit-message.txt`, reproduced in §7.4.

### 7.1 Reconciliation with `git status`

`git status --porcelain --untracked-files=all` shows 1490 entries (31 ` M` and 1459 `??`), before the files added for this record. They reconcile as follows:

| Group | Count | Disposition |
|---|---|---|
| The 626 prior exclusions (`gates/pre/excluded-626.txt`, sha256 `010a5043afa3c1b6219ea4aac186892ab3deecf5e2b7de22f068772cdb22a9cf`) | 626 | All still present as recorded. Untouched. **Excluded** |
| Technical delta: `gates/4j-f2/delta-cumulative-4j-f2.sha256` | 164 | **Proposed**: 31 modified tracked files and 133 new files (these include the 98 fixture files) |
| Planning records `docs/agent-runs/phase-04/next-slice-4j/**` | 13 | **Proposed** |
| Phase 4J records, evidence and gate files `docs/agent-runs/phase-04/phase-4j/**`, existing before this record | 687 | **Proposed: 669. Excluded: 18** (§7.2) |
| Added by this record: `39-acceptance-and-commit-proposal.md`, `39-commit-allowlist.txt`, `39-commit-inventory.sha256`, and `gates/4j-accept/` (`commit-message.txt`, `commit-proposal-check.txt`, `make-retention-summaries.sh`, `new-exclusions.txt`, `proposal-package.sha256`, `raw-log-paths.txt`, `raw-log-retention-summaries.txt`, `raw-log-retention.sha256`, `whitespace-exceptions.txt`) | 12 | **Proposed**. `38` and `gates/4j-accept/preconditions.txt` are already counted in the 687 above |

Every proposed path lies under `modules/`, `tests/` or `docs/agent-runs/phase-04/`. No candidate path lies outside those roots.

**Proposed totals: 31 modified, 827 added, 0 deleted, 858 paths** (164 + 13 + 669 + 12). The counts are rechecked against the allowlist in `gates/4j-accept/commit-proposal-check.txt`.

### 7.2 New exclusions (18; listed in `gates/4j-accept/new-exclusions.txt`)

Each file stays in place, untracked and unmodified, next to the 626.

| Files | Why | What stays verifiable in Git |
|---|---|---|
| **12 raw `sbt` logs over 1 MiB (45,545,151 bytes):**<br>• `4j-d/check/check.out.txt`<br>• `4j-d/check-r1/check.out.txt`<br>• `4j-d/repair/r1-testOnly`, `r2-test`, `r3-testOnly`, `r4-test`, each `sbt.out.txt`<br>• `4j-d/se1/r1-testOnly`, `r2-testOnly`, `r3-test`, each `sbt.out.txt`<br>• `4j-e/check/check.out.txt`<br>• `4j-f/final/check.out.txt`<br>• `4j-f2/final/check.out.txt` | These are the Spark-era logs, each 2.9 to 4.4 MB. That is about 8× the largest raw log already tracked (529 KB, phase 4F). Every other 4J evidence file is 560 KB or less | `gates/4j-accept/raw-log-retention.sha256` (exact sha256 of each log). `raw-log-retention-summaries.txt`, extracted mechanically by `make-retention-summaries.sh`: bytes, lines, exit, FAILED, CANCELED and `[error]` counts, the canceled-test line, test totals, `markTestRun` lines. The existing `*summary*.txt` and exit files beside each log |
| **6 source copies in `gates/4j-f2/he1/`:**<br>• `GraphExportJob.scala.orig`<br>• `GraphExportJob.scala.M1` to `.M4`<br>• `11-determinism-reconstructed.scala` | Working copies made for the mutation run and the comment-only proof. Each can be rebuilt from committed files | `.orig` equals the committed `GraphExportJob.scala` (`54f601ef…`). The mutants are `.orig` plus the committed `20-mutation-M{1..4}.diff`, `03b`/`04`/`05`/`06-*.applied.diff` and `20-mutants.sha256`. The reconstruction is the committed spec plus `10-spec-header.before.txt`, with its hash in `11-determinism-comment-only.txt` |

**Outside the proposal in any case:**
- the full run trees under the ignored `modules/hadoop/target/**`, including `4j/fixture-runs/`;
- `tests/adversarial/hadoop/target/**`, `target/`, `.variants/` and `.bsp/`;
- `.claude/.last-test-run`;
- the session scratchpad;
- `datasets/cache/**`, which was never read in 4J beyond the two recorded directory-name walks (`02`, `08`);
- the I6 raw log, which stays unopened.

### 7.3 Content and whitespace checks on the proposed set

The results are in `gates/4j-accept/commit-proposal-check.txt`:
- **No disallowed paths.** No path is under `datasets/cache`, `/runs/` or `target/`. No path is a symlink, ignored by Git, a `.pyc` file or a `__pycache__` directory.
- **Secrets.** No AWS-key-shaped value was found. The other pattern matches are test names and tracked file names in logs, such as `ConfigSecretsSpec.scala` and "a secret-shaped value in the secret NAME field is rejected". No secret values were found.
- **Largest file.** The largest proposed file is the frozen contract vectors file `tests/contracts/src/test/resources/contracts/graph-export-vectors.independent.json` (1,729,324 bytes). It is part of the technical delta and is pinned by `4j-b/expectations.frozen.sha256`. The 1 MiB retention cut-off applies only to raw logs.
- **ORCID-shaped values.** The proposed files hold 20 distinct ORCID-shaped values. 19 already appear in tracked HEAD content. The 20th, `6829-7783-4949-8843`, is a fragment of a UUID in a temporary path in `gates/te3/focused.out.txt`, not an iD. The DBLP-asserted iDs in the fixtures are authorized by D-J4.
- **Local paths and times.** Absolute local paths and local times of day appear in logs. This follows tracked precedent: 1406 tracked files under `docs/agent-runs` contain the home path.
- **Empty files.** 8 evidence files are empty, all scalafmt or preflight outputs that produced nothing. They are kept as evidence.
- **CR characters.** None.
- **`git diff --check`.** Clean on the 31 modified tracked files.
- **Whitespace exception, for the human to decide.** 27 evidence files have trailing whitespace, listed in `gates/4j-accept/whitespace-exceptions.txt`. They are raw logs and diffs, and none is in the technical delta or a record.
  - Proposal: commit them byte-for-byte to preserve the evidence. There is precedent: 202 tracked files under `docs/agent-runs` have trailing whitespace. No git hook or `core.whitespace` setting is active.

### 7.4 Proposed commit message (`gates/4j-accept/commit-message.txt`)

```text
phase-04: add accepted 4J mention-level graph export (J09) and Spark reader

- J09 GraphCandidateExportJob: standalone, DBLP-only, mention-level
  export of work, authorship, team and coauthor-pair candidate rows,
  partitioned by year and published by an atomic manifest rename
  (graph-export-manifest-v1); openGraphExport gate G1-G10.
- core/core212: graph-export-manifest-v1 contract and canonical masked
  digest (5 runId mask sites, unsigned UTF-8 order, SHA-256), checked
  against independent contract vectors in both variants.
- sparkAnalytics: GraphExportReader validates a published export
  without collect; S2 and S1 (REAL_RAW_EXTRACT) fixtures with
  provenance under H-A and D-J4.
- Tests: frozen independent oracle, fixture parity, adversarial table,
  masked determinism, mention-level guard tests; 4J-0 test-harness
  hardening (tolerant walks).
- Acceptance: 11 MET, 4 MET WITH LIMITS (2, 5, 8, 15). N-1 blocks
  Phase 6 and the 100k run; the export-sorting prerequisite (R-4J-A-1)
  blocks the 100k run. Spark trusts the unsigned manifest and does not
  verify masked digests.
- 12 raw sbt logs over 1 MiB stay outside Git with verifiable summaries.

Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>
```

## 8. Decisions for the human

1. **New exclusions:** approve the 18 in §7.2 (12 raw logs replaced by verifiable summaries, 6 source copies), or choose a different retention for them.
2. **Whitespace exception:** approve committing the 27 evidence files with trailing whitespace byte-for-byte.
3. **Commit:** a separate order is needed to stage the literal allowlist, verify it against the inventory, and make one local commit with hooks enabled. Push is a further separate decision.
