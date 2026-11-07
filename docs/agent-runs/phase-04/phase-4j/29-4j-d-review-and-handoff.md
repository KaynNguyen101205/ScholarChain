# 4J-D: Spark reader, fixture copies, reviews (APPROVE) and handoff (orchestrator)

**Authority:** `27`. **Stop point:** the reviewed 4J-D handoff.

**Preconditions:** all verified against their full recorded hashes (`gates/4j-d/preconditions.txt`):
- the 4J-0, 4J-B and 4J-C deltas;
- the design and delta-text packages;
- the frozen expectations;
- the 4J-B and 4J-C handoffs;
- `fixture-runs.sha256` `aac6e022…`, 96 of 96 OK.

## 1. Changed paths and pins

**The 4J-D delta:** 100 paths, all under `modules/spark/**` and owned by spark-engineer. They are pinned in `gates/4j-d/delta-4j-d-r1.sha256` (paths in `delta-paths-4j-d.txt`), which supersedes the pre-repair pin `delta-4j-d.sha256`. The path set is unchanged.

| Path | SHA-256 |
|---|---|
| `modules/spark/src/main/scala/scholarchain/spark/GraphExportReader.scala` | `a20ee09f0c868960617cadd90e3722b6fdc5f58aa9fb13e1f3a7225fdf47f81a` |
| `modules/spark/src/test/scala/scholarchain/spark/GraphExportReaderSpec.scala` | `5f7d1a58f4efa0091cc195556798e18348297ef551b351831acdb59ddfc4ac52` |
| `modules/spark/src/test/resources/graph-export/**` (S2) | 37 files: 35 part files, `graph-export-manifest.json` (`ea14826e…67c5`), `fixture-provenance.json` (`35ea2d2d…d9bd`) |
| `modules/spark/src/test/resources/graph-export-s1/**` (S1) | 61 files: 59 part files, `graph-export-manifest.json` (`9a6660be…60a4`), `fixture-provenance.json` (`77ee72ed…e5f6`) |

**The fixture-copy hashes:** `gates/4j-d/fixture-copy.sha256` (98 entries; SHA-256 `c35e34b1d170775e3ebaa1edccef84369235d4e8bfec52327d25e96fdfcd4751`). All 98 OK at the handoff.

**Unchanged:** no change to `modules/core`, `modules/hadoop`, `tests/**`, `build.sbt`, `project/*` or `.claude`. The 4J-0, 4J-B and 4J-C deltas, the frozen oracle and the 96 fixture-run files are all OK.

## 2. The fixture copies (closed set, `14` B-7 (c))

**Copied from the pinned pre-repair 4J-C runs.** No Hadoop rerun and no substitution.
- **Copied:** only each run's manifest-listed part files, at their relative paths, plus `graph-export-manifest.json`.
- **Written by spark-engineer:** `fixture-provenance.json`. Its contents:
  - the source sample IDs and SHA-256 values, with the S1 DTD's SHA-256;
  - the RunIds, snapshot and class;
  - the policy versions;
  - the producing commit `c356db2`, **on an uncommitted tree, by the pre-repair 4J-C J09 code**;
  - the pin `aac6e022…` and record `26`;
  - the H-A attribution note for the DBLP-asserted ORCID iDs (S2 1, S1 13), and the H-B note.

  It uses repository-relative paths only.
- **Not copied:**
  - **the export driver's `run-manifest.json` and `run-outcome.json`, which hold absolute paths;**
  - `job-completion.json`, `_SUCCESS`, `.crc`, `_*.tmp`, `_*.revoked`;
  - the upstream `dblp/` tree, `hadoop-tmp`.
- **`graph-export-manifest.json`** is the reader's input. It is distinct from the drivers' run manifests.

**The orchestrator's independent check** (`gates/4j-d/`; script inline in the session) passed:
- **exact membership:** S2 37, S1 61;
- **byte equality:** every copy is byte-equal to its source run file **and** to its `fixture-runs.sha256` entry;
- **no absolute path** anywhere.

The tests never mutate the tracked fixtures; they use temporary copies under `target/`, and a hash-before-and-after test proves it.

## 3. Reader results (OBSERVED; normal entry point `GraphExportReader.open`, both fixtures accepted)

| Fixture | Works | Mention nodes | Mention-to-work edges | Mention-pair edges | Isolated / zero-author |
|---|---|---|---|---|---|
| S2 | 10 | 25 | 25 | 38 | 5 / 0 |
| S1 | 32 | 43 | 43 | 239 | 13 / 15 |

**Every count is a distributed `count()`.** Only `Long`s reach the driver.

**Also matching the frozen expectations:**
- every per-year count;
- the partition directories: S2 10/10/10/5, S1 17/17/12/4. S1's null-year partition is in `works` and `teams` only;
- the team-size histograms;
- the ChenHW17 trace.

**The per-work mention semantics are proved:**
- distinct mentions per occurrence;
- one work per mention;
- pairs within one work, with no cross-work pair;
- canonical order;
- multiplicity 1;
- C(n,2) pairs per work.

**The no-collect proof (`16` C-5):**
- 22 reader-group jobs (two opens), all `count at GraphExportReader.scala:…`, at 11 distinct call sites;
- the positive control was seen as `collect at`;
- a bounded wait.

**The grep backstop:** the literal C-5 pattern, run with `--untracked`, finds only 3 comment words. The reviewer's `\.`-prefixed grep found only a local `Vector.foreach`.

**The class-load probe:** `scholarchain.hadoop.PublicationGate` does not load, on the driver or in 4 tasks, with positive controls. `sparkAnalytics` depends only on `core212`, which `checkScalaBoundary` confirms.

## 4. The manifest and file checks the reader actually performs

The reader is fail-closed; each stage runs only if the earlier ones passed.

| Stage | Checks |
|---|---|
| **1, on the driver** | `NOT_PUBLISHED` (root or final manifest absent, whatever else is present). `AMBIGUOUS_COMPLETION` (any `_*.tmp` or `_*.revoked`). `UNSUPPORTED_MANIFEST_SCHEMA` (on the `WireJson` tree). `MANIFEST_MALFORMED` (strict UTF-8, at most 16 MiB, and `core212` decode **including the core validator**) |
| **2, by name listing only, on the raw filesystem** | The B-7 (b) allow-list. `MISSING_PARTITION` > `EXTRA_PARTITION` > `MISSING_FILE` > `UNLISTED_FILE`. `fixture-provenance.json`, `_SUCCESS`, `job-completion.json` and their `.crc` files are permitted and never read |
| **3** | **Each listed file's byte count and SHA-256, computed over exactly the bytes that are framed and decoded, in one read per file.** A full outer join against the manifest's `(bytes, sha256)`. `FILE_DIGEST_MISMATCH` |
| **4** | Strict LF framing and UTF-8; canonical `core212` decode per table; the year equal to the directory; the B-12 mention-level rules. `ROW_DECODE_FAILED` > `ROW_PARTITION_MISMATCH` > `NOT_MENTION_LEVEL` |
| **5** | `COUNT_MISMATCH`: per-partition rows, isolated mentions, zero-author works |
| **6** | `CROSS_TABLE_MISMATCH`. Six checks, **each isolated by a test**: workId sets; works and teams triples; teams and authorships triples; pairs re-derived; multiplicity; per-work year |
| **After `open`** | Every recompute of the exposed handles re-hashes each file and **throws `ListedFileChangedException` on a mismatch, before any row of that file is yielded** |

**Not checked, as H-C accepts:**
- **`maskedDigest` is not computed or verified.** A `maskedDigest`-only rewrite is accepted (tested).
- **The manifest is trusted as the anchor.** A consistent rewrite of files plus manifest is undetectable.
- **`run-outcome.json` is not read,** so `REVOCATION_FAILED` is invisible (H-C (1)).

## 5. Gate outcomes (OBSERVED; each sbt run alone, G-1)

| Gate | Result | Evidence |
|---|---|---|
| spark-engineer, initial: spec 65/65; `sparkAnalytics/test` 70/70 | green | `gates/4j-d/se1/` |
| Pre-repair gate of record, `sbt check` (575-file tree) | exit 0, 0 `*** FAILED`, sparkAnalytics 70 | `gates/4j-d/check/` |
| Repair (4J-D-SE-2): spec 77/77; `sparkAnalytics/test` 82/82; fixtures 98 OK | green | `gates/4j-d/repair/` |
| **Final gate of record, `sbt check`** (`tree.4j-d-r1.sha256`, 575 files) | **exit 0, 0 `*** FAILED`.** contractTests 912, core 1663, core212 1663, hadoop 1661, **sparkAnalytics 82**. Canceled 1: the 4J-0 permission test, **not live AccessDenied coverage**. Tree 575/575 before and after. Marker `2026-11-06T23:01:37.214884442Z` | `gates/4j-d/check-r1/` |

**No red sbt result occurred.** One scalafmt parse error was caught and fixed before any sbt run. The R6 note: scalafmt `--test` exited 0 on a parse error, so later format gates also checked the output text.

## 6. Reviews

**Review 01** (`28`): **REQUEST_CHANGES.**
- **F-1 (MEDIUM):** two stage-6 checks had no isolating test.
- **F-2 (MEDIUM):** the exposed rows were not bound to the hashed bytes. **HUMAN-STOP-1, if it had been carried.**
- **F-3 to F-5:** LOW and INFO.
- **Rulings:** A1 to A8 and R5 accepted, with no contract, semantic or permission change.

**The repair, 4J-D-SE-2. F-2 took the preferred fix, so no human stop arose.**

| Finding | Fix |
|---|---|
| F-2 | A single-read digest per file. After `open`, the handles fail closed on a recompute |
| F-1 | Isolating year and multiplicity cases, with isolation shown by running all six checks |
| F-3 | The A5 test and the scaladoc |
| F-4 | The A3 case and the combined-order cases |
| F-5 | Literal-pattern grep evidence |

**Re-review: APPROVE, conditional on `sbt check`, and that condition is met (§5).** The reviewer:
- closed F-1 to F-5;
- **ruled the F-1 year-case substitution faithful.** The literal teams 2017→2016 move cannot exist under the core validator, which requires identical works and teams partitions. The year swap between 2017 and 2022 is caught only by the year check;
- accepted "open may throw on a file changed mid-validation" as an A6-class fail-closed behaviour;
- found no weakened assertion and no HUMAN-STOP.

## 7. Residuals and carried items

**The H-C limits are retained (accepted by the human in `18`):**
- **(7)** Spark's trust anchor is the unsigned manifest. **The reader does not verify `maskedDigest`,** and a consistent rewrite of files plus manifest is undetectable.
- **(1)** `REVOCATION_FAILED` is invisible to Spark.
- **(5)** the in-memory limits (R-4J-A-1).
- **(6)** upstream refusals leave no run-directory record.
- **The 100k run needs a separate scalability decision.**

**Carried to the stages named:**
- **F1** (domain-engineer): **due before 4J-F.** The signed-byte sort test in `GraphExportCanonical`. Untouched.
- **F5 and the masked-field determinism comparison** (variant (a)): **4J-E** (test-engineer). Untouched.
- **N-1 (LOW; spark-engineer; before Phase 6 or the 100k run):** stage 3 now decides on a digest computed after the whole file is framed and cached. So a tampered file far larger than its listed `bytes` could exhaust executor memory before `FILE_DIGEST_MISMATCH` is decided. It fails closed; this is a robustness regression, not a safety one. **The fix:** stop reading at the listed `bytes` + 1, as the gate does in S-1 G8.
- **N-2 (INFO; spark-engineer; optional):** the authorships and pairs branches of the year comparison are untested.
- **A2 (carried):** for trailing bytes or CRLF, the reader gives `ROW_DECODE_FAILED` where `openGraphExport` gives `EXPORT_COUNT_MISMATCH`. The codes are Spark-local.
- **A3 (carried):** the reader's `AMBIGUOUS_COMPLETION` is wider than S-1 G2.
- **F-6 (carried):** `framedLines` memory, to revisit with the 100k decision. Spec temporary copies accumulate under the ignored `target/`; cleanup is not authorized.
- **R3:** the fixtures come from the pre-repair 4J-C code. That the repaired J09 code would write byte-identical files is INFERRED (`26` §3.5).
- **R4:** two call sites are attributed to the line before `.count()` (JVM line attribution in chained expressions). The predicate is unaffected.

## 8. State at the handoff (OBSERVED)

- HEAD is `c356db28efa23894bf61fb4f7a0a6973a3db1968`, with 0 staged.
- **Unstaged, all OK against their pins:** 4J-0 (32), 4J-B (8), 4J-C (19) and 4J-D (100).
- The frozen oracle is 5/5 OK, and the fixture runs 96/96 OK.
- The 626 excluded files are unchanged.
- No change to `.claude`, `build.sbt` or `project`.

**Not done in this order:**
- no Hadoop rerun;
- no network, dataset-cache traversal, acquisition, AWS or Terraform apply;
- no 100k run;
- no cleanup, staging, commit or push.

**Logs:** each owner had one location.

| Owner | Location |
|---|---|
| spark-engineer | `modules/spark/target/4j-d/` and `/repair/`, copied to `gates/4j-d/se1/` and `/repair/` |
| orchestrator | `gates/4j-d/` |
| code-reviewer | wrote nothing |

## 9. Next decision

**The human decides whether to authorize 4J-E** (test-engineer). Its scope:
- `GraphExportFixtureParitySpec`, criteria 13, 14 and 15.4, including **F5**, the three-way masked-digest check;
- `GraphCandidateExportAdversarialSpec`, the `14` B-2.3 table as amended by `16` C-1, `19` S-6 and `20` E1;
- **the masked-field determinism comparison, variant (a);**
- the seed C-7 case;
- the `HadoopTestWiringSpec` list update.

**F1 stays due before 4J-F.**
