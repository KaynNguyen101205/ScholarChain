# 4J-A design addendum 2: dispositions of review 02 (orchestrator)

**How this addendum works:** it supersedes the named passages of `12` and `14`. Neither is rewritten. **All findings of `15` are accepted.**

## C-1. `openGraphExport` verifies content, and the Spark trust anchor is disclosed (N1; amends `12` §6.2 and `14` B-2.3 and B-16)

**`PublicationGate.openGraphExport`** (the Hadoop-side public J09 gate) additionally requires, after the checks in `12` §6.2:
- **a recount:** every listed file, read once and checked against its listed bytes and SHA-256. The line count per table and per partition must equal the manifest's `rowCount` and partition counts. Otherwise `EXPORT_COUNT_MISMATCH` (counts) or `EXPORT_FILE_MISMATCH` (bytes or hash);
- **a masked-digest recomputation:** each table's masked canonical digest, recomputed with `GraphExportCanonical` from the listed files, must equal `maskedDigest`. Otherwise `EXPORT_DIGEST_MISMATCH`;
- **the manifest's internal validator** (`14` B-15).

**The Spark reader is unchanged.** It recounts (stage 5) and checks per-file SHA-256 values (stage 3), but **does not verify `maskedDigest`** (SP-5).

**The "Tampered export manifest" row of `14` B-2.3 is replaced by:**

| Case | Construction | Expected |
|---|---|---|
| Manifest rewritten, outcome not | any manifest edit | `openGraphExport`: `EXPORT_MANIFEST_MISMATCH` (hash ≠ the outcome's `exportManifestSha256`). Spark: decided by the field edited, as in the next three rows |
| Counts rewritten, outcome rewritten to match | `rowCount` or a partition count + 1 | `openGraphExport`: `EXPORT_COUNT_MISMATCH`. Spark: `COUNT_MISMATCH` |
| A file's listed SHA-256 rewritten, outcome rewritten to match | one `files[].sha256` | `openGraphExport`: `EXPORT_FILE_MISMATCH`. Spark: `FILE_DIGEST_MISMATCH` |
| Only `maskedDigest` rewritten, outcome rewritten to match | one table's `maskedDigest` | `openGraphExport`: `EXPORT_DIGEST_MISMATCH`. **Spark: accepted.** This is a recorded residual (H-C (7)) |

**The residual, added to H-C.** Spark's trust anchor is the manifest itself, which is unsigned. Spark does not verify `maskedDigest`. **A consistent rewrite of the data files together with the manifest's file list, counts and digests is undetectable by Spark.** `openGraphExport` also catches such a rewrite only if `run-outcome.json` is left untouched, and that file is unbound text.

## C-2. Criterion 6: nothing is written under the run root, harness included (N2; amends `14` B-6 and B-16)

**The J09 driver** (`GraphExportPipeline`) writes nothing under the J09 run root before every refusal check has passed.

**The J09 local runner,** `LocalGraphExportRunner`, **must place its child-JVM temporary directory outside the run tree,** under its own `--log-dir`. That departs from `LocalRunSupervisor`'s `<runDir>/jvm-tmp` precedent (`LocalRunSupervisor.scala:192-198`). With that departure, a refused run leaves **no path** under the J09 run root. A test asserts this: after each refusal case, the run root does not exist.

**"Criterion 6 met literally" now holds** for both the driver and the harness.

## C-3. Gate order, corrected (N3; replaces step 5 of `14` B-8)

**Step 5, `UPSTREAM_REFUSED`.** The inner reasons appear in the **actual** order:

**(a) The unchanged `openDblpExtractEvidenceAccepting`,** in its implemented order (`PublicationGate.scala:869-928`):
1. `MISSING_RUN_COMPLETION`;
2. `MALFORMED_RUN_COMPLETION`;
3. `WRONG_RUN_ID`, then `WRONG_SNAPSHOT`;
4. `COMPLETION_MISMATCH`, covering the job list and the J07 and J08 completion-text digests;
5. the J01 `openJob` reasons and the J01 digest;
6. the outcome rule, `OUTCOME_NOT_SUCCEEDED` (outcome or class).

**(b) Then `12` §2.2 steps 2-5:**
1. the J07 and J08 `openJob` reasons;
2. `CHAIN_MISMATCH`;
3. `OUTCOME_NOT_SUCCEEDED`, for the `jobs[]` check;
4. `EVIDENCE_CLASS_MISMATCH`;
5. `UNSUPPORTED_UPSTREAM_POLICY`.

**Combined-fault tests** expect the earliest reason in this order. For example, a missing J08 part file together with outcome class `REAL_API_SAMPLE` gives `OUTCOME_NOT_SUCCEEDED`.

## C-4. Count identities closed, with a typed discriminator (N4; replaces steps 7 and 10 of `14` B-8)

**`UPSTREAM_COUNT_MISMATCH` carries a typed `identity` field.** Tests assert both the code and the identity.

**Step 7: counter, completion and outcome identities. Closed list; no file contents:**

| Identity | Check |
|---|---|
| `C1_BUDGET_EMITTED` | completion `pairBudget` = completion `emittedPairs` |
| `C2_OUTCOME_BUDGET` | outcome top-level `pairBudget` = completion `pairBudget` |
| `C3_EMITTED_PAIR` | J08 `EMITTED_PAIR` = completion `emittedPairs` |
| `C4_TEAMS_WORKS` | J07 `TEAMS` = J01 `PUBLISHED_WORKS` |
| `C5_OUTCOME_TEAMS` | outcome top-level `teams` = J07 `TEAMS` |
| `C6_SOLO_ZERO` | J07 `TEAMS_SOLO` + `TEAMS_ZERO_AUTHOR` ≤ J07 `TEAMS` |

Absent counters read as 0 (`14` B-3).

**The outcome's top-level `teams` and `pairBudget` are optional in `run-outcome-v1`** (`Enc.optional`, `PipelineDriver.scala:1045, :1048`). Both are present for every SUCCEEDED DBLP run. In an upstream accepted by step 5, a null or absent value **fails `C2_OUTCOME_BUDGET` or `C5_OUTCOME_TEAMS`**. It is never read as 0. The read-as-0 rule applies to job counters only.

**Step 10: line-count and re-derived identities, from the pre-scan. Closed list:**

| Identity | Check |
|---|---|
| `L1_WORKS` | `works` lines = J01 `PUBLISHED_WORKS` |
| `L2_TEAMS` | `teams` lines = J07 `TEAMS` |
| `L3_AUTHORSHIPS` | `authorships` lines = Σ `teamSize` over `teams` rows = J01 `PUBLISHED_MENTIONS` = J01 `mentions` lines |
| `L4_PAIRS_LINES` | `pairs` lines = completion `emittedPairs` |
| `L5_PAIRS_REDERIVED` | `pairs` lines = Σ n(n−1)/2 over `teams` rows |
| `L6_SOLO` | count of `teams` rows with `teamSize` 1 = `TEAMS_SOLO` |
| `L7_ZERO` | count of `teams` rows with `teamSize` 0 = `TEAMS_ZERO_AUTHOR` |

**The two duplicate layers are now pinned:**
- **Layer 3** (pairs restored by `tamper`; counters, completion and outcome untouched): expects `UPSTREAM_COUNT_MISMATCH` with identity `L4_PAIRS_LINES`.
- **Layer 4** raises **all** of: completion `pairBudget` and `emittedPairs`, J08 `EMITTED_PAIR`, and the outcome's top-level `pairBudget`. It expects `UPSTREAM_COUNT_MISMATCH` with identity **`L5_PAIRS_REDERIVED`**, the only identity left broken.

## C-5. The Spark no-`collect` proof (N5; replaces `14` B-11's runtime predicate)

**The runtime predicate is an allow-list.** The read API is pinned to explicit-path RDD `textFile` or `binaryFiles`, with no directory reads, globs or partition discovery. So **every job in the reader's job group must have a call site starting `count at`.** A positive control in a separate group must be seen as `collect at`.

**The grep backstop** over `modules/spark/src/main`, adjudicated line by line by code-reviewer. The deny-list is extended to:
- `collect`, `collectAsList`, `collectAsMap`, `collectAsync`, `toLocalIterator`;
- `take`, `takeAsync`, `takeOrdered`, `takeSample`, `top`, `first`, `head`, `tail`, `show`, `isEmpty`;
- `countByKey`, `countByValue`, `countApprox`, `countApproxDistinct`, `lookup`;
- `reduce`, `fold`, `aggregate`, `treeReduce`, `treeAggregate`;
- `max`, `min`, `sum`, `mean`, `stats`, `histogram`;
- `zipWithIndex`, `sortBy`, `sortByKey`.

**`spark.driver.maxResultSize` is dropped as evidence.** It does nothing at fixture scale.

## C-6. Aligned codes for an absent manifest (N6; amends `14` B-2.2 stage 1)

**Spark returns `NOT_PUBLISHED` whenever the final `graph-export-manifest.json` is absent,** whether or not a `.tmp` or `.revoked` is present. `MANIFEST_MISSING` is removed. `openGraphExport` uses the same code.

**The "consumer before publication" row of `14` B-2.3** applies at the `afterJob`, `beforeStage` and `beforeFinalSample` seams alike. Both consumers expect `NOT_PUBLISHED`.

## C-7. The seed-fixture case, now assigned (N7; amends `12` §7.1 and `14` B-5)

**The expected-values tool** adds `datasets/samples/fixtures/dblp-seed-works.synthetic.xml` (SYNTHETIC) as an input. Its expected file records:
- the per-work mention IDs;
- for work-0001 and work-0002, the "Fixture Author Alpha" mentions: **distinct `mentionId`s**, each with `sourceAuthorIds` = `["9999-9999-9999-0001"]`, and **no pair between them**.

test-engineer asserts this in **4J-E**, in `GraphCandidateExportAdversarialSpec`, through a J09 run over the seed fixture. That is the "same DBLP-asserted ORCID on two works" case.

## C-8. The occupancy race (N8; amends `14` B-6 and B-16)

**J09's first write** is `Files.createDirectory` on the run-directory leaf, which **fails if the directory exists**. Parent directories are created first and may already exist. A failure there returns **REFUSED `RUN_DIRECTORY_OCCUPIED`**, and nothing is written. That is the same code as the step-4 occupancy check.

**The window** between the step-4 check and that creation spans the pre-scan. It is now closed by fail-if-exists. RunIds are fresh per attempt, so a collision needs two runs to share one. **This is recorded in H-C (8)** as a closed race, for completeness.

## C-9. Outcomes of the step-9 codes (N9)

**Before the run directory exists,** every pre-scan code of `14` B-8 step 9 is **REFUSED**, with nothing written. That includes `UPSTREAM_CHANGED` when a pre-scan read differs from its listed hash.

**After the run directory exists,** an upstream change found at U2 or U3 is **FAILED `UPSTREAM_CHANGED`**, with a written outcome and nothing published. That follows the precedent at `IdentifierPipeline.scala:1281-1289`.

## C-10. Wording (N10)

- **(a) B-1.** The 4J-C gate record holds the SHA-256 of each pinned run's **export files**: the four tables' part files and `graph-export-manifest.json`. `fixture-provenance.json` is written and hashed by spark-engineer in **4J-D**.
- **(b) Non-DBLP upstream.** The construction is a directory holding only a `run-manifest.json`. Expected: `UPSTREAM_REFUSED` / `MISSING_RUN_COMPLETION`. **Tampered manifest:** resolved in C-1.
- **(c) Occupied** is the typed REFUSED `RUN_DIRECTORY_OCCUPIED` (C-8).
- **(d) Mixed snapshots (c)** edits a **`pairs`** row's `provenance.sources[].snapshot`, then `tamper` restores the J08 completion and digests. J08's inputs, the teams listing, are unchanged, so the chain holds. Expected: REFUSED `UPSTREAM_SOURCE_MISMATCH`.
- **(e) Mixed snapshots (a).** J09's `upstream` parameter carries only the run directory and the upstream `runId`. The snapshot comes only from J09's own `snapshot` parameter, which is passed to the gate. Expected: `UPSTREAM_REFUSED` / `WRONG_SNAPSHOT`.
- **(f) Relative paths.** J09 absolutizes its paths first, as the precedent does (`IdentifierPipeline.scala:537`). So a relative path is not a refusal case. **The relative-path row of `14` B-2.3 is withdrawn.** `UNSAFE_RUN_PATH` keeps its unsafe-character cases.

## C-11. Updated decisions for the human (replaces `14` B-16)

| ID | Kind | Decision | Recommendation |
|---|---|---|---|
| **H-A** | Retention (D-J4 scope) | Confirm that the tracked S2 and S1 fixtures may hold the **full reviewed `work-v1` fields**: titles, normalized titles, DOIs, source URLs, venue IDs, record types, names, and **13 (S1) and 1 (S2)** DBLP-asserted ORCID iDs, all derived from tracked samples. The alternative is a projected works table, which needs a new row contract and loses byte-for-byte parity | Confirm |
| **H-B** | Graph semantics (acknowledge) | The mention-level graph is a disjoint union of per-work cliques. Phase 6 measures on it are work and team measures. A repeated name inside one work yields a mention pair. **No name-key aggregation** | Acknowledge |
| **H-C** | Residuals (accept) | See the list below | Accept |

**The H-C residuals:**
1. Spark cannot see `REVOCATION_FAILED` (the I-G11 class).
2. No post-success upstream re-check (the I-G13 analog).
3. An upstream withdrawn right after the commit is not detected (the I-G16 analog), nor is the U3-to-commit window.
4. The pre-existing `run-outcome.json` binding gap.
5. The masked digest is computed in driver memory within the 64 MiB bound (R-4J-A-1, before the 100k experiment).
6. Upstream refusals leave no run-tree record.
7. **Spark's trust anchor is the unsigned manifest.** Spark does not verify `maskedDigest`, and a consistent rewrite of files plus manifest is undetectable by Spark (C-1).
8. **The occupancy race is closed** by fail-if-exists (C-8). Recorded for completeness.

**Not decisions, recorded:**
- **Criterion 6 is met literally** for the driver and the harness (C-2).
- **The fixture ownership follows the plan** (`14` B-1).
- **J09 is standalone.**
- **H-D is withdrawn** (`14` B-5).
