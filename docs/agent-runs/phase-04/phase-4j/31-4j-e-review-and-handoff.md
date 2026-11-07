# 4J-E: fixture parity, F5, variant-(a) determinism, adversarial table, F1, reviews (APPROVE) and handoff (orchestrator)

**Authority:** `30`. **Stop point:** the reviewed 4J-E handoff.

**Preconditions:** all verified against their full recorded hashes (`gates/4j-e/preconditions.txt`):
- the four accepted deltas;
- the frozen expectations;
- the fixture-run pin `aac6e022…` (96);
- the fixture-copy pin `c35e34b1…` (98);
- the `29` handoff pin `a48b1e4b…`.

**The two `fixture-provenance.json` files stay distinct.** They are written by spark-engineer, and they are the only 2 fixture-copy entries outside the 96 source-pinned export files. The pre-repair provenance is preserved.

## 1. Changed paths and pins

**The 4J-E delta:** 7 test files, pinned in `gates/4j-e/delta-4j-e.sha256` (paths in `delta-paths-4j-e.txt`). **No main source changed anywhere.**

| Path | Owner | Kind | SHA-256 |
|---|---|---|---|
| `modules/core/src/test/scala/scholarchain/domain/GraphExportSpec.scala` | domain-engineer | modified (F1). It was `c718c952…` in the 4J-B pin | `28fadfb64ed0392c08111e38368e9b8854760dc9067d1ec1fc07142df6452a5a` |
| `tests/adversarial/hadoop/src/test/scala/scholarchain/adversarial/hadoop/HadoopTestWiringSpec.scala` | test-engineer | modified (wiring). It was `01bf3f38…` in the 4J-0 pin | `d314e23c1e8905690159884cab40eaa8a40ef378bdb15991cc8076503e92da9a` |
| `…/GraphExportIndependentOracle.scala` | test-engineer | new (P2) | `bc400fc33d45245d3fda51ef072620b875676201378661783f4077162317c20e` |
| `…/GraphExportAdversarialSupport.scala` | test-engineer | new | `2a8ff30a1863350f6f4dd3a54ce0c1a399a5609dffc7208907e5c8cc9af912eb` |
| `…/GraphExportFixtureParitySpec.scala` | test-engineer | new (15 tests) | `ea9e9680bab11dd46055726aa8794fe4643ec391c4bb0c220c6b3e92afc287a9` |
| `…/GraphExportMaskedDeterminismAdversarialSpec.scala` | test-engineer | new (4 tests) | `4fb33cf16f2368ba57fe73f818fcfefe36beabd16977de53d86170f89e5c3898` |
| `…/GraphCandidateExportAdversarialSpec.scala` | test-engineer | new (43 tests) | `67ef13505337bf58494e60c0227a28c9801e9b77f8d5eb732526c61f472799b0` |

**The superseded pins:** the 4J-0 and 4J-B delta pins now each mismatch on exactly one path, the two "modified" files above. The 4J-E pin governs those two paths.

**Unchanged:**
- every other pinned path;
- the frozen oracle (5/5);
- the 96 fixture runs and the 98 fixture copies;
- the 4J-C and 4J-D deltas;
- all main sources (re-verified by the tree pins and by the reviewer's spot check).

## 2. F1, closed (domain-engineer; tests only)

**The discriminating case.** Two valid `works` rows whose masked forms first differ at **byte 149: `0x7E` (signed 126) against `0xC3` (signed −61)**. The titles are "Sort Trap ~" and "Sort Trap é".

**What the tests show:**
- **Unsigned order** puts the `~` row first: core `compareBytes`, `canonicalLines` from either input order, and the `Builder` all accept it.
- **Signed order** (`java.util.Arrays.compare`, or a local signed loop) **reverses the pair**:
  - the `Builder` refuses it at the second `add`, and stays refused;
  - its digest is `sha256:44239c44550398c61855268b679d40af6cc4b4ed4a2973a28604cccf985710a1`;
  - core's digest is `sha256:00374ad25f7154e0f7aa7aa6c1013aacee109ef3b8a4ad42022bdd94ae2bfc34`, equal to an independent unsigned SHA-256.
- **A test-local signed copy** of the canonical sort fails the order, builder and digest checks.
- **The reviewer confirmed:** a signed `compareBytes` in main would fail tests `:496`, `:526`, `:538` and `:565`. A partial regression fails `:526` or `:538`.

**Results:** focused 182/182 in **both** `core` and `core212`; `core/test` 1668 in each. An independent Python oracle reproduces the bytes and digests. **Evidence:** `gates/4j-e/domain-f1/`.

## 3. F5: the three-way masked digest (OBSERVED; `te1/05-focused-2.out.txt`, `ADVERSARIAL-MEASURE 4J-E F5`)

**The three calculation paths:**
- **(P1)** core `GraphExportCanonical.digest`;
- **(P2)** `GraphExportIndependentOracle`: its own JSON reader, tree-walk mask over the hard-coded M, hand-written unsigned sort and SHA-256. It uses no core masking, sorting or rendering;
- **(P3)** the frozen `graph-export.expected.json` (Python, frozen before the core code).

**For every table of every input, P1 = P2 = P3.** They also equal the run's manifest `maskedDigest`, and for S2 and S1 the fixture manifest's. Per-line P1/P2 masking agreed too. That discharges `22`'s inferred renderer risk for these inputs.

| Input | authorships | pairs | teams | works |
|---|---|---|---|---|
| S2 | `f013a295…80c9` | `671613bc…ea74` | `b757d54d…120e` | `980f94be…8cc9` |
| S1 | `ff5f2f8c…48dc` | `6eb76d18…50fe` | `7383ce93…6db9` | `2904c1b2…f6d1` **[non-ASCII, 4 rows]** |
| Synthetic (no fixture) | `10338df9…8389` | `bb91a256…b1e` | `27b52a53…80dc` | `15c91049…2b42` **[non-ASCII: NFD, CJK, U+1D504, U+FF21, Greek; 4 rows]** |

**Limit (reviewer F-3).** On these real inputs a signed sort gives the same digests (`signedSortWouldDiffer=false` everywhere). **The evidence for unsigned ordering is F1, not F5.**

## 4. Fixture parity (criteria 13, 14, 15.4; OBSERVED)

The pinned S2 and S1 runs were rerun with the **current, repaired** DBLP pipeline and J09, read only through `openGraphExport`. Bounded local runs.

**Results:**
- **Unmasked sorted multisets** equal the fixture's and the frozen lines for every table and partition: S2 35 partitions, 83 lines; S1 50 partitions, 346 lines.
- **`content`** is byte-equal to the fixture's and to the frozen text.
- **`run`** has the same shape.
- **Part files and `files[]` are byte-identical to the pre-repair fixtures:** path, bytes and SHA-256 for all 35 + 59. **This turns `26` §3.5's inferred claim into an observed one.**
- **The manifest file is not byte-identical.** Only `run.upstream.runOutcomeSha256` and `runManifestSha256` differ, and those cover clock and path values.
- **Criterion 14:** the exact fixture file sets (37 and 61); no absolute path (4,152 and 13,573 JSON strings checked); `fixture-provenance.json` read strictly, with its inputs re-hashed.

## 5. Variant-(a) determinism (OBSERVED; `GraphExportMaskedDeterminismAdversarialSpec`)

**The setup:** pinned RunIds (`…0d01`/`…0e01`) against alternates (`…0d02`/`…0e02`), with the same snapshot and 2 reducers for both the upstream and J09. Inputs: S2, S1 and the synthetic input.

**Compared, and found equal:**
- **Masked equality, five ways, for every table:** core `canonicalLines`; P2 canonical bytes; P1 digests; P2 digests; manifest `maskedDigest`. **The per-table masked digests are the §3 values,** which the pinned run's manifest carries. (reviewer F-4)
- **Manifest `content`:** byte-equal.
- **The `run.files` (table, path, bytes) lists:** equal.

**Compared, and found different:**
- **Unmasked rows:** every partition and every row differs (S2 83/83, S1 346/346, synthetic 108/108), **only at the five M sites**. Each value moves from upstream RunId `…0d01` to `…0d02`.

  | Site | S2 | S1 | Synthetic |
  |---|---|---|---|
  | `authorships:provenance.runId` | 25 | 43 | 21 |
  | `pairs:provenance.runId` | 38 | 239 | 71 |
  | `teams:provenance.runId` | 10 | 32 | 8 |
  | `works:provenance.runId` | 10 | 32 | 8 |
  | **`works:authors[*].provenance.runId` (embedded author)** | 25 | 43 | 21 |

  **Zero-author works** match `authors[*]` vacuously and differ only at `works:provenance.runId` (S1 15, asserted; synthetic 2, measured).
- **Every file's SHA-256.** The `run` leaves that differ: `exportRunId`, `upstream.runId`, the completion, outcome and manifest hashes, `files[*].sha256` and `provenance.runId`.
- **The manifests are asserted NOT byte-identical.**

**The negative control:** an unrelated row change (a works title prefixed "Altered ", kept valid and canonical) changed the masked digest from `980f94be…` to `a5f42cf2…`, with P1 = P2. On disk, the gate refuses with `EXPORT_FILE_MISMATCH`.

**Masked equality is NOT byte identity.** Variant (a) varies only the RunIds and shows equality **after masking**. The earlier **4J-C variant (b)** held the RunIds fixed, varied the reducers (1 against 2), and compared **unmasked** multisets.

## 6. The adversarial table (OBSERVED; `GraphCandidateExportAdversarialSpec`, 43 tests, every case matching)

**Sources:** `14` B-2.3, as amended by `16` C-1, C-3, C-4, C-6, C-7, C-9 and C-10, `19` S-6 and `20` E1/E3.
- **Constructions are independent:** only hadoop main APIs plus test-engineer's own helpers.
- **No chmod.**
- **Typed fields only.**
- **S-8 holds for every refusal:** the runRoot listing is unchanged; the run directory is absent, except for Occupied; no job ran.

| Area | Results |
|---|---|
| Success cases | Giant team 101 (5050 pairs) and n = 300 (44,850 pairs). A bound breach gives `BOUND_EXCEEDED` (exit 4, `MAX_EXPORT_BYTES`). Unicode preserved byte for byte. Missing year goes to the null partition. **Seed C-7:** two distinct Alpha mentions, each `["9999-9999-9999-0001"]`, 0 pairs between them |
| Duplicate layers | L1 → `WRONG_SIZE` / `WRONG_HASH`; L2 → `COMPLETION_MISMATCH`; L3 → `L4_PAIRS_LINES`; L4 → `L5_PAIRS_REDERIVED`; L5 → `UPSTREAM_DUPLICATE_PAIRS`. Tampered counts → `C4_TEAMS_WORKS` |
| Upstream refusals | Mixed snapshots (a), (b) → `WRONG_SNAPSHOT`; (c) → `UPSTREAM_SOURCE_MISMATCH`. Evidence class → `OUTCOME_NOT_SUCCEEDED` / `EVIDENCE_CLASS_MISMATCH`. The C-3 combined case. Unsafe paths ×6. Nested both ways. Occupied. Incomplete, revoked and foreign upstreams. Changed at U2 or U3 → FAILED `UPSTREAM_CHANGED` |
| Gate and publication | The seams → `NOT_PUBLISHED` or `EXPORT_NOT_COMMITTED`. A post-commit stray file → `EXPORT_CHECK_REFUSED`, then revoked. The S-6 rows: `EXPORT_MANIFEST_MISMATCH`, `EXPORT_COUNT_MISMATCH`, `EXPORT_FILE_MISMATCH`, `EXPORT_DIGEST_MISMATCH`, `EXPORT_MANIFEST_MALFORMED` |
| The 64 MiB boundary | 67,108,865 → `EXPORT_LIMIT_EXCEEDED`; exactly 67,108,864 passes G6, then fails at G8; 1,024 × 2^53, the overflow path; 2 × 2^53 above the bound |
| Controls | Zero pairs (absent counters read as 0). Zero works (empty tables, no directories) |

**No production defect was found. No HUMAN-STOP.**

**The Spark column** of C-1 and C-6 is Scala 2.12 code and is covered by `GraphExportReaderSpec` (4J-D).

**`HadoopTestWiringSpec`:** the 5 new sources were added. The set-equality and TASTy checks pass.

## 7. Gate outcomes (OBSERVED; sbt runs isolated, G-1)

| Gate | Result | Evidence |
|---|---|---|
| domain-engineer F1: focused (`core` and `core212`), then `core/test` and `core212/test` | 182/182 each; 1668 each | `gates/4j-e/domain-f1/` |
| test-engineer: focused (70), then `hadoop/test` | 70/70; 1723 passed, 0 failed, 1 canceled | `gates/4j-e/te1/` |
| **Gate of record, `sbt check`** (`tree.4j-e.sha256`, 580 files) | **exit 0, 0 `*** FAILED`.** contractTests 912, **core 1668, core212 1668, hadoop 1723**, sparkAnalytics 82. **Canceled 1:** the 4J-0 permission test, **not live AccessDenied coverage**. Tree 580/580 before and after. Marker `2026-11-06T23:47:36.747180128Z` | `gates/4j-e/check/` |

**Failed attempts were preserved.** All are test-authoring errors:
- test-engineer's `export` keyword ParseError (`te1/01`; note that scalafmt `--test` returned exit 0 on it, per reviewer F-5);
- a `Path + String` compile error (`te1/03`);
- an sbt probe given the invalid command `true` (`te1/02`).

**No gate run was red.**

**Disclosure:** test-engineer ran `find / -maxdepth 0` once inside a listing command. It stats `/` and traverses nothing. **No traversal of `datasets/cache`.** The reviewer raised no concern.

## 8. Review (code-reviewer, 4J-E-REVIEW-FINAL): APPROVE

**The condition was that `sbt check` pass. It is met (§7).** No HUMAN-STOP.

**The reviewer confirmed:**
- F1 is sound;
- P1, P2 and P3 are independent;
- the parity conclusion is justified, **limited to part files, `files[]` and `content`**;
- variant (a) is correct;
- the adversarial table is complete and correctly coded;
- the wiring is correct;
- the frozen oracle, fixtures and production code are unchanged, with nothing hidden.

**Findings:**

| # | Severity | Finding | Disposition |
|---|---|---|---|
| F-1 | LOW | **Weak test.** The adversarial test titled "`EXPORT_MANIFEST_MALFORMED` before the outcome is read" (`GraphCandidateExportAdversarialSpec.scala:481-491`) rebinds the outcome, so it **does not test** the G3-before-G5 order. A gate that ran G5 first would still pass. The S-6 requirement itself is met | **Carried to 4J-F** (test-engineer): use `rebind = false`, or drop the ordering claim. **This handoff makes no claim that the G3-before-G5 order is tested in 4J-E.** The order is implemented (`25`) and tested in hadoop-engineer's module specs |
| F-2 | LOW | **Weak test.** The variant-(a) after-mask checks of `12` §6.3 / Q5 (no `run-[0-9a-f]{32}` after masking; no RunId or path in `content`) hold by implication only. The synthetic zero-author count (2) is measured but not asserted | **Carried to 4J-F** (test-engineer): add the explicit regex and the assertion |
| F-3 | INFO | F5 inputs do not discriminate signed from unsigned order | Stated in §3. F1 covers it |
| F-4 | INFO | Cite the per-table digests compared in variant (a) | Cited in §5 (the §3 values) |
| F-5 | INFO | scalafmt `--test` returned exit 0 on a ParseError | Noted. The `sbt check` format step is the authority |
| F-6, F-7 | INFO | No change needed | — |

## 9. Remaining issues and carried items

- **N-1 (spark-engineer): a prerequisite before Phase 6 or the 100k run.** The reader's stage 3 decides on a digest computed after the whole file is framed and cached. A tampered, oversized file could exhaust executor memory before `FILE_DIGEST_MISMATCH` (fail closed). **The fix:** stop reading at the listed `bytes` + 1.
- **F-1 and F-2 (test-engineer):** to 4J-F.
- **The H-C limits stay explicit:**
  - **Spark's trust in the unsigned manifest;**
  - **no Spark-side `maskedDigest` verification** (the digest is verified only on the Hadoop side, by `openGraphExport` G10 and the 4J-E three-way check);
  - **`REVOCATION_FAILED` is invisible to Spark;**
  - the 64 MiB in-memory limits (R-4J-A-1);
  - no record of upstream refusals.
- **The canceled permission test** (4J-0) stays canceled under the offline wrapper's kept capabilities. **It is not live AccessDenied coverage.**
- **Earlier carried items still open:** `29` §7 (N-2, A2, A3, F-6 memory) and `26` INFO-D. **The 100k run needs a separate scalability decision.**
- **Test outputs accumulate** under the ignored `modules/*/target/`. No cleanup was authorized.

## 10. State at the handoff (OBSERVED)

- HEAD is `c356db28efa23894bf61fb4f7a0a6973a3db1968`, with 0 staged. Nothing was committed or pushed.
- **Unstaged:** the 4J-0, 4J-B, 4J-C, 4J-D and 4J-E deltas. The 4J-E pin supersedes two paths of the 4J-0 and 4J-B pins.
- The frozen oracle, the fixture runs and the fixture copies are intact.
- The 626 excluded files are unchanged.

**Logs:**

| Owner | Location |
|---|---|
| domain-engineer | the scratchpad, copied to `gates/4j-e/domain-f1/` |
| test-engineer | the scratchpad, copied to `gates/4j-e/te1/` |
| orchestrator | `gates/4j-e/` |
| code-reviewer | wrote nothing |

## 11. The decision needed for 4J-F

**The human decides whether to authorize 4J-F, the final integrated check and review of the whole 4J slice.** The plan's 4J-F (`next-slice-4j/04` §4):
- the orchestrator's final integrated check under G-1 to G-3 on the combined tree;
- a final code-reviewer verdict across 4J-0 to 4J-E against all 15 acceptance criteria (`next-slice-4j/08` consolidated, as amended).

**Suggested inclusions:**
- **the F-1 and F-2 test fixes** (test-engineer, small);
- an end-to-end acceptance record.

**The human also decides whether N-1 is fixed within 4J-F or deferred** as the stated prerequisite before Phase 6 or the 100k run.

**After 4J-F: the human's acceptance of Phase 4J, and any commit authorization.** Neither is requested here.
