# Owners of the H-C residuals and other carried items (orchestrator record; `35` item 4)

**Status:** this record names owners for the carried items. The human made the assignments in `35` item 4, and this record applies them.
- It does **not** change an accepted boundary, a disposition or an exit criterion.
- Where no exit criterion has been recorded, the item is marked **REQUIRES FUTURE DESIGN**.
- No implementation is authorized by this record.

## Identifiers

The identifiers are H-C (1) to (8), as the human accepted them in `18`, which accepted "the eight residuals in record 17 §4". The text is `17` §4, which matches `16` C-11.

`modules/hadoop/JOBS.md:1374-1382` numbers the same residuals 1 to 7. It merges H-C (2) and (3), so its numbers do not match H-C's. This record uses the H-C numbers and gives the JOBS.md number for reference.

## Common trigger (DERIVED by the orchestrator; not set by the human)

No record sets a trigger for most H-C items. The orchestrator derives this one from the scope of the acceptance and proposes it for the human to confirm at acceptance. The human accepted H-C "for the bounded offline J09 slice" (`18`). On that reading, every H-C item is due for **re-evaluation by its owner** before the export leaves that slice, meaning before any of the following:
- any Phase 6 Spark consumer reads a J09 export;
- any cloud or S3 run;
- the 100k run.

`18` also states that the 100k run needs a separate scalability decision. Item-specific triggers are given below where a record names one.

## H-C residuals

| H-C | JOBS.md | Residual | Owner (consult) | Current disposition | Trigger | Existing exit criterion |
|---|---|---|---|---|---|---|
| (1) | 1 | Spark cannot see `REVOCATION_FAILED` (I-G11 class). The reader does not read `run-outcome.json` (`29` §4) | **spark-engineer**, as the responsible component is the Spark reader's visibility (consult hadoop-engineer, which owns the publication state). **For the human to confirm or reassign:** the reader is limited to `core212` contracts and "cannot read the Hadoop-local outcome" (`12:292`). A fix may therefore need a J09 publication-side change (hadoop-engineer) or a core contract (domain-engineer) | Accepted residual (`18`) | Common trigger | None recorded. **REQUIRES FUTURE DESIGN** |
| (2) | 2 | No post-success upstream re-check (I-G13 analog; `12:295`) | **hadoop-engineer** (J09 publication side) | Accepted residual (`18`) | Common trigger | None recorded. **REQUIRES FUTURE DESIGN** |
| (3) | 2 | An upstream withdrawn right after the commit is not detected (I-G16 analog), nor is the window between U3 and the commit (`14` B-9) | **hadoop-engineer** (J09 publication side) | Accepted residual (`18`); documented only (`34` §5, criterion 6) | Common trigger | None recorded. **REQUIRES FUTURE DESIGN** |
| (4) | 3 | The pre-existing `run-outcome.json` binding gap. No upstream completion digest binds the outcome. J09 records its hash and cross-checks it against the manifest, the completion and the line counts (`12:297`) | **hadoop-engineer** (publication gate; the gap predates 4J) | Accepted residual (`18`), narrowed but not closed | Common trigger | None recorded. **REQUIRES FUTURE DESIGN** |
| (5) | 4 | **R-4J-A-1.** J09's driver and `openGraphExport` sort masked lines in memory, within a 64 MiB bound on listed export bytes (`19` S-5; `21`). Heap use is a multiple of that bound | **hadoop-engineer leads** R-4J-A-1 and the export-sorting scalability prerequisite (**consult spark-engineer**) | Accepted residual (`18`; wording as settled in `19:91`). The bound is enforced at both ends:<br>• **Gate (`19` S-1 G6, :47):** `EXPORT_LIMIT_EXCEEDED` before any listed file is opened or stat-ed. The manifest and outcome texts are read whole before G6 (`19:86`). S-5 replaces `17` L5.<br>• **J09 (`19` S-5):** FAILED `BOUND_EXCEEDED` (`MAX_EXPORT_BYTES`) before the masked digest is computed. | **Before the 100k experiment or any corpus-scale run** (`12:311`), plus the separate scalability decision (`18`) | **J09 driver:** the in-memory sort "must move to a single-reducer MapReduce sort stage" (`12:311`).<br>**`openGraphExport` (gate side):** the settled H-C (5) wording (`19:91`) names no replacement for the gate's in-memory sort, so this part **REQUIRES FUTURE DESIGN**.<br>**The scalability decision itself:** a human decision (`18`). |
| (6) | 5 | Upstream refusals leave no run-directory record (`14` B-6) | **hadoop-engineer** (upstream-refusal observability) | Accepted residual (`18`). Carried into the handoffs as `18` required | Common trigger | None recorded. **REQUIRES FUTURE DESIGN** |
| (7) | 6 | Spark's trust anchor is the unsigned manifest. Spark does not verify `maskedDigest`. A consistent rewrite of the files plus the manifest is undetectable by Spark (`16` C-1). `openGraphExport` catches a digest-only rewrite only while `run-outcome.json` is left untouched | **spark-engineer** (both the unsigned-manifest trust and the missing masked-digest verification) | Accepted residual and boundary (`18`) | Common trigger, especially any export stored where another writer could rewrite it | None recorded. **REQUIRES FUTURE DESIGN** |
| (8) | 7 | The occupancy race. J09's first write is a `createDirectory` that fails if the directory exists, giving REFUSED `RUN_DIRECTORY_OCCUPIED` (`16` C-8) | **hadoop-engineer** | **CLOSED** by design (C-8). Recorded for completeness | None | Not applicable: closed. This record does not re-verify test coverage |

## Other carried items (unchanged from `34` §7, except LOW-1 and LOW-2, now closed)

| Item | Owner | Disposition | Trigger | Exit criterion |
|---|---|---|---|---|
| **N-1** | **spark-engineer** | OPEN, **blocking** | **Before Phase 6 or the 100k run** | `33`: bounded read at `bytes` + 1, plus a feature test showing `FILE_DIGEST_MISMATCH` before the whole file is loaded, with no rows decoded; existing behaviour intact; `sparkAnalytics/test`, `sbt check` alone, code-reviewer APPROVE |
| N-2 | spark-engineer | Optional INFO (`29` §7) | None | None recorded. Optional: test the authorships and pairs branches of the year comparison |
| A2 | spark-engineer | Carried; codes are Spark-local (`29` §7) | Common trigger | None recorded. **REQUIRES FUTURE DESIGN** |
| A3 | spark-engineer | Carried (`29` §7) | Common trigger | None recorded. **REQUIRES FUTURE DESIGN** |
| F-6 | spark-engineer (consult hadoop-engineer on R-4J-A-1) | Carried: `framedLines` holds one file in executor memory | The 100k decision (`29` §7) | None recorded. **REQUIRES FUTURE DESIGN**, together with the 100k decision |
| INFO-D | hadoop-engineer | Later item, not blocking (`26`) | None recorded | None recorded |
| LOW-1 | hadoop-engineer and test-engineer | **CLOSED in 4J-F2** (`37` §2; code-reviewer APPROVE). Note: under the current codec, the `researcherId` and `confidence` disjuncts are equivalent mutants. The reachability test is the tripwire if the codec is loosened | — | Met |
| LOW-2 | hadoop-engineer | **CLOSED in 4J-F2** (`37` §3; code-reviewer APPROVE) | — | Met |
| Canceled permission test (`VanishToleranceSpec` "an unreadable directory is rethrown, even under the vanishable root") | test-engineer | Accepted (`09` §6, `10`). It is not live AccessDenied coverage | Any environment without `--keep-caps` | None recorded |
| Historical I6 cause | None (historical) | INFERRED, unproven (`09` §4); acknowledged by the human in `10` | None | None. The I6 raw log stays unopened (D-J6) |

## Accepted boundaries preserved

This record does not change any of the following:
- the H-A, H-B or H-C acceptance in `18`;
- the 64 MiB bound;
- the mention-level graph semantics (H-B);
- the publication guarantees;
- the requirement that the 100k run gets a separate scalability decision;
- DEC-1, D-5b, D-8 or the pending DEC-3.

## Revision after the 4J-F2 re-review

The orchestrator applied these corrections after the code-reviewer APPROVE in `37` §4. They change citations and labels only. Ownership, dispositions and exit criteria are unchanged, and the corrections were not re-reviewed.
- **Finding 1 (LOW), citations.**
  - Row (5) now cites the governing `19` S-1 G6 (:47) and S-5 (:86, :91) instead of the superseded `17` L5.
  - "Before any read" now reads "before any listed file is opened or stat-ed".
  - The JOBS.md range is corrected to `:1374-1382`.
- **Finding 2 (INFO), labels.**
  - The common trigger is labelled DERIVED by the orchestrator, for the human to confirm.
  - The H-C (1) owner is flagged for the human to confirm or reassign.
- **LOW-1 and LOW-2** are marked closed.
