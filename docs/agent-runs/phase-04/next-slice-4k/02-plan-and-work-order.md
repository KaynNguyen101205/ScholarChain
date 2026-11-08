# 4K plan: the offline slice while DEC-3 is pending, the ORCID path after it, and the recommended work order (orchestrator; proposal; nothing authorized)

**Authority:** `00-order.txt`. **Input:** `01` (checkpoint, the DEC-3 proposal, the replacement comparison).

## 1. Shape of the plan

There are two tracks. Only the first needs no dataset decision.

| Track | Work | Starts | Ends at |
|---|---|---|---|
| **A, offline now** | **4K-0: N-1**, the bounded per-file read in the Spark reader (spark-engineer) | on the human's authorization of this work order | the N-1 exit criterion met, with code-reviewer APPROVE |
| **B, the third dataset** | 4K-A to 4K-F: official reads, the ORCID contract, the batch, J02 to J04, tests and review (§4) | **only after the human decides K-3** (`01` §6) | N2 closed for ORCID, with coverage reported |

Track A does not touch any file that Track B touches. The two can run in parallel. Their sbt runs stay isolated (G-1).

## 2. Track A: 4K-0, N-1 evaluated against its exit criterion

**The criterion** (`phase-4j/33`; the human's restatement in `00` item 3): on an oversized part file, Spark stops reading after **at most the declared byte count plus one**, and refuses with `FILE_DIGEST_MISMATCH` before the whole file is loaded.

### 2.1 Feasibility (read-only code assessment, at HEAD `27ec567`)

`GraphExportReader.decodeFile` (`modules/spark/src/main/scala/scholarchain/spark/GraphExportReader.scala:673`) has what the fix needs:
- **The expected size is already available.** It receives `expected`, the manifest's `(bytes, sha256)` per relative path, captured at `open` (:669, :721).
- **The read is not bounded today.** It wraps `stream.open()` in `DigestingStream` (:688, :499) and calls `framedLines(in, MaxRowBytes)` (:690, :553). That reads to EOF and frames every line before the digest comparison at :699.

**The proposed change.** A bounded wrapper is placed between `stream.open()` and `DigestingStream`:
- It returns EOF once `expected.bytes + 1` bytes have been delivered.
- It never asks the underlying stream for more than the remaining allowance in a single `read`.

**The effects, reached in stage order:**
- A file longer than listed then yields `bytes + 1` counted bytes, so its digest cannot equal the listed one, and `FILE_DIGEST_MISMATCH` follows.
- A file of the listed size reads to its real EOF, exactly as now.
- **Today, `decodeFile` decodes and emits every row even when the digest mismatches** (:697-711, `digest +: rows`). The refusal comes later, at stage 3. The change therefore also makes `decodeFile` emit **only the `FileDigest` when the digest differs from `expected`**, so a mismatching file contributes **no decoded row**. spark-engineer must show that no stage before stage 3 consumes rows, so that refusal codes and the stage order are unchanged.

**A side effect on F-6.** Memory held per file becomes bounded by its listed `bytes` + 1, and the 64 MiB rule bounds the listed total. F-6 is not closed: one file is still held in memory.

### 2.2 Where the bound is measured

The criterion's "+ 1" is met **at the stream API the reader consumes**: the `InputStream` returned by `stream.open()`, which is the Hadoop `FileSystem.open` stream.

Hadoop's checksum layer below that API may read ahead internally, for example in checksum chunks. That is outside the reader's control and is not counted.

**Record `33` item 2 allowed "bytes + one read buffer".** The human's restatement is stricter, so this plan adopts **≤ bytes + 1 at the stream API** and asks the human to confirm it (K-N1).

**How it is measured.** The test counts the bytes delivered through `open()`, using either:
- a test-registered counting `FileSystem`, a `FilterFileSystem` wrapping the local one under a test scheme; or
- a test seam on the stream factory.

spark-engineer chooses one. A seam must stay test-only.

### 2.3 4K-0 acceptance checks

1. **Feature test (new):**
   - **Setup:** a temporary copy of the S2 fixture in which one listed part file is replaced by a file **much larger** than its listed `bytes`, at least 1 MiB larger. The manifest stays valid.
   - **Assertions:**
     - `open` returns `Left(FILE_DIGEST_MISMATCH)`;
     - the bytes delivered through `open()` for that file are **≤ listed bytes + 1**;
     - no row of that file is decoded, emitted or cached;
     - the earlier stages still run in order.
2. **Boundary tests:**
   - a file of exactly the listed size is accepted, unchanged;
   - a file one byte longer is refused, with exactly listed + 1 bytes delivered;
   - a file one byte shorter is refused as before.
3. **Wrong-implementation check.** A reader without the bound must fail the feature test. This is shown by a test-local stub or by an isolated, restored mutation, as 4J-F2 did. The mutation is preserved as evidence and production is restored to its pin.
4. **Unchanged behaviour:**
   - the post-`open` binding, where a recompute throws `ListedFileChangedException`;
   - the no-`collect` proof;
   - the class-load probe;
   - every existing 4J-D test.
5. **The Scala boundary.** Only Scala 2.12 `sparkAnalytics` changes, using `core212`. There is no `modules/core`, build or fixture change. The 98 tracked fixture files stay byte-identical to `phase-4j/gates/4j-d/fixture-copy.sha256`.
6. **Gates:**
   - focused `sparkAnalytics/testOnly`;
   - `sparkAnalytics/test`;
   - then one isolated `sbt check` with exit 0 and 0 `*** FAILED`. The known permission-test cancel is reported separately.
   - code-reviewer APPROVE.
7. **Records.** Record `33` is marked MET by a new orchestrator record. `33` itself is not edited.

### 2.4 The 100k prerequisites, kept separate and still open

N-1 is the **only** item that 4K-0 closes. Before the 100k run, these remain:

| Item | Owner | Exit, as recorded | Status after 4K-0 |
|---|---|---|---|
| **R-4J-A-1, driver side:** J09's in-memory masked-line sort | hadoop-engineer (spark-engineer consulted) | move to a single-reducer MapReduce sort stage (`phase-4j/12:311`) | OPEN |
| **R-4J-A-1, gate side:** `openGraphExport`'s in-memory sort | hadoop-engineer | **REQUIRES FUTURE DESIGN** (`phase-4j/36` row (5)) | OPEN; the design is due |
| F-6: `framedLines` holds one file | spark-engineer | revisit with the 100k decision | OPEN; memory per file bounded by 4K-0 |
| The 100k scalability decision | human | `phase-4j/18` | OPEN |
| Dataset-cache access for the pinned dump | human | a new order | not granted |
| The H-C common trigger | the owners in `phase-4j/36` | re-evaluate each open H-C item before Phase 6, a cloud run or the 100k run (`phase-4j/39` §6) | in force |

## 3. Other outstanding Phase 4 deliverables (by reference; none changed by this plan)

| Item | Record | Status |
|---|---|---|
| N2, the third enrichment dataset | `next-slice-4j/01` §3; `01` here | OPEN. Track B |
| N3, abstracts and venues | `next-slice-4j/01` §3 | OPEN |
| N4, arXiv and Semantic Scholar identifiers | the same; `01` §4 here | OPEN. ORCID claims could carry arXiv external-id types later |
| N5, venue and affiliation blocking inputs | `next-slice-4j/01` §3 | OPEN |
| N6, J09 enrichment tables (topic, institution) | `phase-4j/39` (mention-level part accepted) | partially OPEN |
| N7, the bounded EMR smoke script | `next-slice-4j/04` §1 | OPEN; Phases 12-13 |
| E2, representative team, pair and block sizes; the run of at least 100,000 works | `next-slice-4j/01` §3; §2.4 here | OPEN. Needs the 100k prerequisites and cache access |
| G1, residual raw DBLP shapes | `phase-4f` scope | OPEN for the residual |
| G2-R, the ORCID record and person envelope | `phase-4i/14`; `01` §3.4 here | OPEN; out of K-3 unless K-3d widens it |
| Crossref `authenticated-orcid` preserved on the assertion (row B) | `next-slice-4j/02` §2 | candidate; small |
| The 4J residuals: H-C (1)-(7), N-2, A2, A3, F-6, INFO-D | `phase-4j/36`, `39` §6 | carried, with owners |
| The final Phase 4 code-reviewer APPROVE | `next-slice-4j/01` §3 | OPEN |

## 4. Track B: the ORCID path after K-3 (outline; each stage needs its own order)

| Stage | Owner | Work | Gate |
|---|---|---|---|
| 4K-A | human; reader per K-3f | Verbatim reads of Q1-Q6, Q5 above all (the v3.0 works-summary schema). A dataset-engineer record of the quotes | the field list in `01` §3.3 is confirmed or corrected against the schema; code-reviewer |
| 4K-B | domain-engineer (**`core` and `core212`**, shared source) | `orcid-work-claim-v1` contract and codec; a closed `sourceClass` vocabulary | contract tests in both variants; test-engineer vectors; code-reviewer |
| 4K-C | dataset-engineer | Recompute the 14-iD cohort from the five pinned samples (or 12 under K-3e). A new order record and manifest batch (ISSUED). Capture-script limits for N; the anchor-projection tool and its sidecar (K-3c) | the dataset suite; code-reviewer; the human issues the batch |
| 4K-D | **human**, the single run, as in 4I | The bounded batch | the accounting identity; the human reports the outcome |
| 4K-E | dataset-engineer, then hadoop-engineer | The tracked anchor projection. J02 `orcid` normalizer; J03 and J04 integration | the J02 to J04 module tests on the tracked projection; the coverage tables of `01` §3.6 |
| 4K-F | test-engineer, then code-reviewer | Adversarial cases: visibility, iD echo, multi-DOI CONFLICT, the same DOI under two iDs, null DOI. Final integrated `sbt check`. Review | APPROVE, then human acceptance. Retention deletion is a later approved step |

**entity-resolution-engineer** is consulted at 4K-B and 4K-E. It confirms that no claim is an identity or match verdict, and it versions the listing policy if J04 uses it.

## 5. The recommended work order (authorizes Track A only)

> **WORK ORDER 4K-0: N-1 bounded per-file read in the Spark reader.**
>
> **Scala boundary:** the target is Scala 2.12 `sparkAnalytics` (depends on `core212` only). There is no change to `modules/core`, `core`, `core212` or any build definition. Shared contracts stay unchanged in both variants.
>
> **Owner:** spark-engineer, for `modules/spark/src/main/scala/scholarchain/spark/GraphExportReader.scala` and `modules/spark/src/test/scala/scholarchain/spark/GraphExportReaderSpec.scala`. A new spark test file is acceptable if needed. **Reviewer:** code-reviewer, read-only. **Orchestrator:** the gate runs and the records under `docs/agent-runs/phase-04/phase-4k/`.
>
> **Scope:** the bounded wrapper and its stage-order handling (§2.1), and the tests in §2.3. **Out of scope:**
> - F-6 beyond the per-file bound;
> - R-4J-A-1 on either side;
> - masked-digest verification in Spark;
> - any fixture, manifest, contract or Hadoop change;
> - any ORCID work.
>
> **Acceptance checks:** `02` §2.3, items 1-7, with the bound measured as in §2.2.
>
> **Dependencies:**
> - the accepted 4J reader at `27ec567`;
> - the tracked S2 fixture;
> - gate rules G-1 to G-3;
> - no network, cache, AWS or Terraform.
>
> **Failure handling:**
> - preserve every red attempt and classify it before rerunning;
> - if the test exposes a production defect beyond N-1, preserve the reproducer and stop for a ruling;
> - stop for the human if the change would alter a refusal code, the stage order, the fixture or an accepted boundary.
>
> **Ends at:** a reviewed 4K-0 handoff. N-1 is recorded MET or not. The 100k prerequisites in §2.4 stay visible.

## 6. Decisions needed from the human

1. **Authorize work order 4K-0** (§5).
2. **K-N1:** confirm that "≤ declared bytes + 1" is measured at the `FileSystem.open` stream API (§2.2). This tightens `33` item 2's "+ one read buffer".
3. **The dataset route:** either:
   - **DEC-3 as K-3a to K-3f** (`01` §6; recommended); or
   - **the DEC-1 amendment for OpenCitations** (`01` §6, alternative), with Course HQ confirmation sought first.

   Track B starts only after this decision, through its own orders.
4. **K-3e and K-3c's retention date**, if DEC-3 is chosen.
