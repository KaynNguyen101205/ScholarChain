# 4K-0 handoff: N-1, the bounded per-file read in the Spark reader (orchestrator; reviewed)

**Status:** code-reviewer **APPROVE**. It was conditional on C1 (the gate summary) and C2 (the scope of changed paths). The orchestrator has verified both. **N-1 meets its exit criterion, as tightened by K-N1.**

**Repository state:** HEAD `27ec5676484d3271131636e5fd6297ff1f773872`, with 0 staged. Nothing is committed or pushed. The 644 excluded files are untouched.

## 1. Changed paths (`gates/delta-4k-0.sha256`)

| Path | Change | sha256 |
|---|---|---|
| `modules/spark/src/main/scala/scholarchain/spark/GraphExportReader.scala` | modified (was `a20ee09f…`) | `ab0ed072e5b4df4177c0c6ceb43b356a666238cd8280190a946ef2274b72926b` |
| `modules/spark/src/test/scala/scholarchain/spark/GraphExportReaderBoundSpec.scala` | new | `03d0d5a63ba249843f661a469fd9c2a5a174a63440b97a32c7f0698f49b56943` |
| `modules/spark/src/test/scala/scholarchain/spark/GraphExportReaderSpec.scala` | unchanged | `5f7d1a58f4efa0091cc195556798e18348297ef551b351831acdb59ddfc4ac52` |

**C2, observed:** `git status --porcelain -- modules build.sbt project` lists exactly the two changed paths. No other module, contract, build file or fixture changed.

**What changed:**
- **`readAllowance`** returns `bytes + 1`. It saturates at `Long.MaxValue` and clamps a negative value to 0 (fail-closed).
- **`BoundedStream`** sits between `stream.open()` and `DigestingStream`.
  - Each request it makes is `min(len, remaining)`.
  - It overrides `skip` (throws), `mark` (no-op), `reset` (throws), `markSupported` (false) and `available`.
- **`decodeFile`:**
  - The allowance is `readAllowance(listed bytes)`, or 0 when the path has no expected entry.
  - A file whose digest mismatches emits **only its `FileDigest`**, with no rows.
- Refusal codes and stage order are unchanged.

## 2. Measured byte counts

**Measurement point (K-N1):** a test-only `CountingLocalFileSystem` under the scheme `countfs`. It counts the bytes delivered by the stream that `FileSystem.open` returns, across all reads and opens. The fixture is the S2 copy. The target file is `works/year=2017/part-r-00000`, listed at **2,715** bytes.

| Case | Old reader (a01, red) | Fixed reader (a03/a04) | Rows of the refused file | Result |
|---|---|---|---|---|
| (a) oversized, actual 2,101,410 bytes | **2,101,410** delivered | **2,716** = listed + 1, 1 open | 0 | `FILE_DIGEST_MISMATCH`; 1 reader job (stage 3) before the refusal |
| (b) exact size | passed | 2,715. All 35 S2 files delivered exactly their listed bytes (63,993 total), 1 open each | — | accepted: works 10, pairs 38 |
| (c) +1 byte | 2 rows emitted | **2,716** exactly | 0 | `FILE_DIGEST_MISMATCH` |
| (d) −1 byte | 1 row emitted | 2,714 | 0 | `FILE_DIGEST_MISMATCH` |
| (e) same-size tamper | 1 row emitted | 2,715 | 0 | `FILE_DIGEST_MISMATCH` |
| (f) `Long.MaxValue` in the manifest text | — | 0 opens | — | `MANIFEST_MALFORMED` (stage 1) |
| (f) listed 2^53, the contract maximum | — | 2,715 | 0 | `FILE_DIGEST_MISMATCH` |
| (f) `Long.MaxValue` in `expected` | — | 2,715; the allowance saturates | 0 | digest only |
| (g) no expected entry | 5,430 (two reads) | **0**, 1 open | 0 | empty-SHA digest. An extra file gives `UNLISTED_FILE` (stage 2) with 0 opens |
| (j) S2 and S1 | passed | — | — | both accepted, with the frozen counts |
| (j) recompute after an oversized rewrite | 2,101,410 | 2,716, 1 open | — | `ListedFileChangedException` |

Wrapper unit tests (h) cover every read variant, every override and the saturation.

**Unchanged behaviour (a03/a04):**
- the 22 count-only reader jobs;
- the class-load probe;
- the F-2 recompute binding;
- every refusal case;
- the fixtures-unchanged check.

## 3. Gate results

| Gate | Run by | Result |
|---|---|---|
| a01, test-first red run on the unchanged reader (`a20ee09f…` confirmed) | spark-engineer | exit 1: 2 passed, 7 failed. **Classified (review F1):** <ul><li>(a), (c), (d), (e), (g) and (j-recompute) failed because the old reader had no bound or emitted rows. That is the discrimination.</li><li>(f) failed through a test-construction error: the core contract rejects `Long.MaxValue` bytes. It was rewritten.</li><li>a01 ran an **earlier, unpinned version** of the spec, so its line numbers differ from `03d0d5a6…`. Discrimination by the final spec holds by analysis (review check 4).</li></ul> |
| a02, scalafmt check | spark-engineer | exit 0 |
| a03, focused reader specs | spark-engineer | 92 of 92 |
| a04, `sparkAnalytics/test` | spark-engineer | 97 of 97 (BoundSpec 15, ReaderSpec 77, Compatibility 5) |
| `sbt check`, run alone (`gates/run-check-4k0.sh` → `gates/check/`, 03:28:26Z to 03:36:18Z) | orchestrator | **exit 0, 0 `*** FAILED`**. contractTests 912, core 1668, core212 1668, hadoop 1746, **sparkAnalytics 97**. 0 HADOOP-WALK-VANISHED. Tree pin (`gates/tree.4k-0.sha256`) OK before and after. Fixtures 98/98 OK |
| Canceled, reported separately | — | 1: "an unreadable directory is rethrown, even under the vanishable root". Known; not live AccessDenied coverage |
| code-reviewer | read-only | APPROVE on C1 and C2, both now verified |

## 4. N-1 against its exit criterion (`phase-4j/33`, with K-N1)

| Item | Status |
|---|---|
| 1. Bounded reading; a mismatching digest with no rows; the typed refusal in stage order | **MET** |
| 2. Feature test: oversized file, `Left(FILE_DIGEST_MISMATCH)`, bytes ≤ listed + 1 at the open stream, no row decoded or cached | **MET**, at the stricter K-N1 bound: 2,716 for 2,715 listed |
| 3. Existing behaviour intact | **MET** |
| 4. Gates: `sparkAnalytics/test`, `sbt check` alone, code-reviewer APPROVE | **MET** |

**N-1 is MET.** Record `33` is not edited; this record carries the status.

**Interpretation, recorded (review F2).** The bound applies **per opened stream**, as K-N1 states it ("from that stream"). A task retry or a recompute reopens the file with a fresh allowance of listed + 1.

**INFO, optional, owner spark-engineer:**
- `readAllowance(-1)` has no test (F3).
- Spec temporary copies accumulate under the ignored `modules/spark/target/` (F4). Cleanup is not authorized.

## 5. The 100k prerequisites, still open

| Item | Owner | Status |
|---|---|---|
| R-4J-A-1, driver side (J09's in-memory sort becomes a single-reducer MR sort) | hadoop-engineer (spark-engineer consulted) | OPEN |
| R-4J-A-1, gate side (`openGraphExport`'s sort) | hadoop-engineer | OPEN; REQUIRES FUTURE DESIGN |
| F-6 (`framedLines` holds one file) | spark-engineer | OPEN. Each file is now bounded by its listed size + 1. The Spark reader does not enforce 64 MiB, and the unsigned manifest can list up to 2^53 bytes |
| The 100k scalability decision | human | OPEN |
| Dataset-cache access for the pinned dump | human | not granted |
| The H-C common trigger | the owners in `phase-4j/36` | in force |

**N-1 no longer blocks Phase 6 or the 100k run.**

## 6. Next step for the ORCID execution package

This is under DEC-3 as decided in `01` (K-3e (i), N = 12; K-3c (a); retention cutoff 2026-11-30 23:59 America/Chicago).

**Offline work that a single order can authorize now** (no network):
- **4K-B,** domain-engineer: the `orcid-work-claim-v1` contract in shared `modules/core`, compiled for `core` and `core212`. It covers:
  - the closed `sourceKind` and `assertionOriginKind` vocabularies;
  - the key (holder iD, put-code ordinal);
  - no `lastModified`.

  test-engineer writes contract vectors. code-reviewer reviews.
- **4K-C preparation,** dataset-engineer:
  - record DEC-3 as decided in `datasets/dataset-manifest.yaml`;
  - recompute the 12-iD cohort from the five pinned files, with the B-3 pilot-exclusion check against `bf0020a7…`;
  - draft the new batch order record, with the batch kind, N, the N × 1 MiB cap and the retention cutoff;
  - draft the capture-script changes and the `orcid-anchor-projection-v1` tool.

  The dataset suite runs and code-reviewer reviews. **The batch stays un-ISSUED.**

**Steps that need separate human orders:**
1. **K-3f, the official-documentation reads.** Who reads and whether an agent may fetch. This needs network authorization.
2. **Issuing the batch, and the single run** (by the human, as in 4I).
3. **The scoped deletion step,** brought to the human by the 2026-11-30 cutoff.

**Remaining official-documentation questions** (`next-slice-4k/04` A-3 plus `05` B-4; the documented answers in `phase-4i/03` and `06` stand):

| # | Question |
|---|---|
| D1 | The top-level shape of the standalone `/works` JSON response |
| D2 | The JSON error-envelope keys. Only the XML `error` is documented |
| D3 | The `external-id-type` vocabulary |
| D4 | The status codes for **deactivated** and **nonexistent** iDs |
| D5 | The read-side status and envelope for a **locked** record. Only 409 is documented, and the read-side behaviour is unresolved |
| D6 | The Accept type actually served for JSON on the anonymous route |
| D7 | The Q4 reading: whether anonymous direct reads are within the documented terms. The route is still undocumented |

Q7 (Crossref `authenticated-orcid`) and Q8 (DBLP `orcid`) stay OPEN. They are not needed for this path.

## 7. Logs

| Owner | Location |
|---|---|
| spark-engineer | `modules/spark/target/4k-0/se1/`, copied to `gates/se1/` |
| orchestrator | `gates/` |
| code-reviewer | wrote nothing |

**Process note.** spark-engineer began before records `00` and `01` were written. The first write attempt was stopped by the guard hook, which matched the human's quoted wording. spark-engineer worked from the K-N1 text quoted in its work order, which `01` matches word for word in substance.
