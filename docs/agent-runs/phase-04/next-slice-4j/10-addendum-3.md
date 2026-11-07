# 4J plan addendum 3: dispositions of review 03 (orchestrator)

**How this addendum works:**
- It supersedes the passages of `04`, `06` and `08` named below. No earlier record is rewritten.
- Where it differs from them, it governs.
- **All findings of `09` are accepted.** The orchestrator re-verified F1 and F5 against source.

## C-1. Comparing export data (F1; replaces the "comparison" paragraphs of `08` B-3 and the determinism wording of `04` §5 criterion 5)

**Why the data is not run-invariant:**
- Every exported row carries `provenance.runId` (`SourceRecords.scala:93`), and criterion 2 requires it.
- J07 and J08 copy it from upstream (`DblpJobs.scala:281`, `:445`).
- Part-file layout varies with the reducer count.

So **file-level SHA-256 values are not run-invariant.** They are removed from the run-invariant content.

**Definitions, frozen at 4J-A and checked by code-reviewer:**
- **The row mask set `M`:** a closed list of row-level JSON paths whose values depend on the run. It contains at least `provenance.runId` at every place it occurs in each exported record type, plus anything else the design finds. A path not in `M` is never masked.
- **The canonical table content:** the table's lines, each with the `M` paths replaced by a fixed token. Sorted by unsigned UTF-8 bytes, joined with `\n`, with a final `\n`.
- **The masked table digest:** the SHA-256 of the canonical table content. It replaces the "per-table SHA-256 of the data files" in the run-invariant manifest content.

**Criterion 5, determinism. All three variants apply:**

| Variant | Compared by |
|---|---|
| (a) The same input with **two different upstream RunIds** | the canonical table content equal for every table, and the run-invariant manifest content equal byte for byte |
| (b) **Reducers 1 against 2 with the same pinned RunIds** | the **unmasked** sorted line multisets equal for every table: no mask is needed, because the RunIds are pinned |
| (c) **The same RunIds, repeated** | as (b) |

**Criterion 13, fixture parity (4J-E, test-engineer).** The parity spec **pins the upstream RunIds to the fixture's recorded values** (`paramsFor` accepts `runId`; `DblpAdversarialSupport.scala:76-78`), and J09's own RunId as well, if J09 is a separate run.
- It then requires the **unmasked** sorted line multisets of every table to equal the fixture's.
- It also requires the run-invariant manifest content to be equal byte for byte.
- The run-variant provenance is compared for shape only.
- **As a cross-check,** the canonical (masked) table digests must also be equal.

## C-2. Raw-extract acceptance: owners, stages and fixture (F2 and F3; replace `08` B-5 and amend `04` §6 D-J4)

**Rationale, corrected (F3).** Identifier runs have accepted `REAL_RAW_EXTRACT` since 4H (`JOBS.md:758`, `:780`). Under (ii), J09 would be **the first consumer of the J07 and J08 outputs of a raw-extract run.** `phase-4f/39:47` records the 4F limitation that applies to it.

**Criterion 15, under D-J2 (ii) only:**

| Part | Owner, stage | Requirement |
|---|---|---|
| 15.1 | hadoop-engineer, 4J-C | J09 accepts a `REAL_RAW_EXTRACT` upstream: a DBLP pipeline run over the tracked S1 raw subset `datasets/samples/dblp-raw/dblp-raw-subset-v1.part-01.xml`. **The 4J-C gate adds this S1 run** |
| 15.2 | hadoop-engineer, 4J-C | The manifest records `REAL_RAW_EXTRACT`. The refusal set of `08` B-5 is tested |
| 15.3 | spark-engineer, 4J-D | The Scala 2.12 reader accepts a **tracked S1-derived export fixture**, under `modules/spark/src/test/resources/graph-export-s1/**` with the provenance sidecar of `08` B-3 |
| 15.4 | test-engineer, 4J-E | The parity spec of C-1 also covers the S1 fixture |

**The accepted set is a pinned, explicit list** in J09's gate, {`REAL_RESERIALIZED`, `SYNTHETIC`, `REAL_RAW_EXTRACT`}, as for identifier runs. It is never derived from `EvidenceClass.values`, following 4F R-3c.

**D-J4, widened.** The human is asked to permit:
- (a) the small tracked S2-derived export fixture;
- (b) **under D-J2 (ii) only,** a small tracked S1-derived export fixture.

Both hold DBLP author names already tracked in S2 and S1. Neither holds an absolute path.

**If (ii) is chosen without D-J4 (b),** criterion 15.3 cannot be met. The human must then choose either (i), or (ii) without 15.3, recorded as an open item.

## C-3. 4J-0 sequencing and bounds (F4; amends `08` B-1)

**When 4J-B starts.** 4J-B starts only after **4J-0 is accepted**, that is:
- code-reviewer APPROVE of both orders' changes;
- the S-1 result recorded, and dispositioned by the human if it was red.

4J-A, which is design only, may still overlap 4J-0.

**S-1's tree.** S-1 runs on the **same pinned tree** as the gate-of-record runs, and is checked by the same path-set snapshot.

**Edits after review.** If code-reviewer requests changes to the 4J-0 changes, the edited tree is a new pinned tree, and **the gate-of-record runs and S-1 are repeated on it.**
- A review-driven attempt does **not** use up the single red-run re-attempt.
- Review-driven attempts are bounded at **two**. After that, the matter goes to the human.

**R1, the bound restated.** R1 requires **20 consecutive passes** and **stops at the first `*** FAILED`**, with a time bound of 60 minutes.
- **If 60 minutes pass before 20 passes,** the item is **not met**, and 4J-0 returns to triage.
- The 50-run figure is withdrawn: it could never be reached.

## C-4. Citation and method fixes (F5 and F6)

**F5.**
- `DEC-1-PORTFOLIO` is at `datasets/dataset-manifest.yaml:42-46`.
- `candidate_scope` is at `:37-39`.
- `08` B-4 should be read with both ranges.

**F6.** The B-2 inventory method adds two things:
- **The patterns** `Files.readAllLines` and `Files.find`.
- **Call-site tracing.** For every helper that reads or lists files, every call site is traced to the path it is applied to. An example is `linesOf`, which calls `readAllBytes` (`DblpAdversarialSupport.scala:188-189`) and is applied, through `physicalLines` (`:218-224`), to the results of the `regularFiles` walk. A helper applied to a live run directory (`06` A-3(e)) is EXPOSED at every such call site.

## Consolidated criteria rows changed by this addendum

The other rows of the `08` table are unchanged.

| # | Criterion | Defined in |
|---|---|---|
| 5 | Determinism, variants (a), (b) and (c), over canonical masked or pinned-unmasked multisets | C-1 |
| 13 | Fixture parity with pinned RunIds: unmasked multisets plus a masked-digest cross-check (4J-E, test-engineer) | C-1 |
| 15 | Raw-extract acceptance, under D-J2 (ii) only: 15.1-15.2 (hadoop-engineer, 4J-C), 15.3 (spark-engineer, 4J-D, needs D-J4 (b)), 15.4 (test-engineer, 4J-E) | C-2 |
