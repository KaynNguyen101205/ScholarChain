# 4J-A: design review 03 (APPROVE), the carried items, and the handoff (orchestrator)

## 1. Review 03 (code-reviewer, work order 4J-A-DESIGN-REREVIEW-2): APPROVE

**Target:** `16-design-addendum-2.md`, read with `12`, `14`, `15`, `13`, `11`, `10`, `00` and the plan.

**Reviewer's report contract:**
- STATUS: COMPLETE;
- FILES CREATED: none, FILES MODIFIED: none;
- no command run;
- no forbidden path read.

**The verdict:** "The design (`12` as amended by `14` and `16`) is ready for the 4J-A handoff." Nothing remaining misleads the human, makes a criterion unmeetable, or silently decides a human-reserved choice.

**Closure of review 02:**

| Status | Findings |
|---|---|
| **CLOSED** | N3-N10 |
| **PARTIAL, not blocking** | N1 → M2, and N2 → M1 |

**Verified by the reviewer:**
- **C-3** matches the implemented opener order exactly (`PublicationGate.scala:880-926`).
- **Every C-4 identity holds in an honest run,** and layer 4 leaves only `L5_PAIRS_REDERIVED` broken (`PipelineDriver.scala:760-788, :836-868`; `DblpJobs.scala:161-167, :336-337`).
- **The C-2 move of the JVM temporary directory** fits `LocalRunSupervisor`'s containment check (`:211-231`). No supervisor change is needed.
- **H-C (7)** is stated accurately.
- **The seed token `9999-9999-9999-0001`** is not checksum-valid and is already tracked synthetic data, so H-D stays withdrawn.

## 2. Items carried into the stage work orders (they amend `12`, `14` and `16` as stated)

| ID | Severity | Carried to | Required in that work order |
|---|---|---|---|
| **M1** | LOW-MEDIUM | 4J-C (hadoop-engineer) | "Run root" in `16` C-2 means **the J09 run directory**, `<runRoot>/snapshot=<label>/run=<runId>`. The runner's `--log-dir` **must lie outside that run directory**, and the JVM temporary directory goes under it. **Test assertions:** after each refusal case, the J09 run directory is **absent**. For the Occupied case, its listing and bytes are **unchanged**. The "criterion 6 met literally" statement is about the run directory |
| **M2** | LOW-MEDIUM | 4J-B (domain-engineer), 4J-D (spark-engineer), 4J-E (test-engineer) | **Decoding `graph-export-manifest-v1` includes its validator,** following the core convention that `ValueCodec.read` parses, decodes **and validates** (`Wire.scala:426-428`). So `16` C-1's separate "validator" step is part of the decode. **Spark stage 1:** a decode or validator failure is `MANIFEST_MALFORMED`. **`openGraphExport`:** a decode or validator failure is the new code `EXPORT_MANIFEST_MALFORMED`, checked **before** the hash check against the outcome. **The `16` C-1 adversarial rows** must use constructions that **keep the manifest valid.** Example: `pairs.rowCount`, one `pairs` partition count and `mentionPairEdgeCount` each + 1, for the counts row; a `maskedDigest` edit on a non-empty table, for the digest row. An edit that makes the manifest invalid expects `MANIFEST_MALFORMED` or `EXPORT_MANIFEST_MALFORMED` |
| **L1** | LOW | 4J-C | Step-7 and step-10 identities are **evaluated in their listed order, and the first failure is reported.** So duplicate layer 3, which breaks L4 and L5, reports `L4_PAIRS_LINES` |
| **L2** | LOW | 4J-C | **Name the remaining codes:** see the list below |
| **L3** | INFO | 4J-E | `StrictJson.exactly` requires every `DblpFields` key (`PublicationGate.scala:275-281`). So an **absent** outcome `teams` or `pairBudget` is refused at step 5 with `OUTCOME_NOT_SUCCEEDED`. Only a **null** value reaches `C2` or `C5`, and tests use null |
| **L4** | LOW | 4J-C | Only `FileAlreadyExistsException` from the leaf `createDirectory` maps to REFUSED `RUN_DIRECTORY_OCCUPIED`. **Every other I/O error stays visible,** as a FAILED or REFUSED code with the exception class. It is never folded into "occupied" |
| **L5** | LOW | the H-C update below | `openGraphExport` recomputes masked digests, which needs sorted lines, on the consumer side. **It has the same bound as J09:** a manifest whose listed bytes exceed 64 MiB is refused with `EXPORT_LIMIT_EXCEEDED`, before any read. **H-C (5) is extended** to say that both the J09 driver and the gate sort in memory within that bound, until the pre-100k change (R-4J-A-1) |
| **I1** | INFO | 4J-E | See the list below |

**L2, the codes to name in 4J-C:**
- **`12` §2.2 step 2:** the run-completion re-read hash and the J07/J08 `completionSha256` comparison give `UPSTREAM_REFUSED` / `UPSTREAM_CHANGED_DURING_GATE`.
- **Step 4:** the outcome re-read hash gives the same code.
- **Step 5:** `run-manifest.json` absent gives `MISSING_RUN_MANIFEST`; malformed, or with a wrong schema, runId or snapshot, gives `RUN_MANIFEST_MISMATCH`.
- **`openGraphExport`'s base checks:** a listed file missing, or with wrong bytes or SHA-256, gives `EXPORT_FILE_MISMATCH`. That code is shared with the C-1 recount, whose own code is `EXPORT_COUNT_MISMATCH` for line counts only. An outcome that is not SUCCEEDED, or not COMMITTED, gives `EXPORT_NOT_COMMITTED`.

**I1, notes for the 4J-E work order:**
- "Tampered upstream counts" maps to identity `C4_TEAMS_WORKS`.
- "Changed during J09" is constructed at the U2 or U3 seam, after the run directory is created. Otherwise it is REFUSED (C-9).
- C-10 (f) withdraws only the relative-path part of the Unsafe-path row.
- `runJob` and `takeAsList` are added to the grep backstop.
- J09's step-4 occupancy check need not keep the precedent's `jvm-tmp` exemption (`IdentifierPipeline.scala:544-548`).

## 3. The governing records (reading order)

1. **`00-order.txt`:** D-J1 to D-J5, and 4J-0. **`10-order-4j-a.txt`:** the 4J-0 acceptance and the 4J-A authority.
2. **`11-4j-a-consults.md`:** summaries of the five consults.
3. **`12-design-freeze.md`:** the base design.
4. **`13`,** review 01, then **`14-design-addendum-1.md`:** supersedes named passages of `12`, and holds the frozen tables in B-2.
5. **`15`,** review 02, then **`16-design-addendum-2.md`:** supersedes named passages of `12` and `14`. Its C-11 replaces the decision table.
6. **This record:** review 03 APPROVE, the items carried into stages (§2), and the final decisions (§4).

**Gate evidence:** `gates/4j-a/preconditions.txt`, and the pins in `gates/4j-a/design-package.sha256`.

## 4. Remaining decisions for the human

| ID | Kind | Decision | Recommendation |
|---|---|---|---|
| **H-A** | Retention (D-J4 scope) | Confirm that the tracked S2 and S1 fixtures may hold the **full reviewed `work-v1` fields**: titles, normalized titles, DOIs, source URLs, venue IDs, record types, names, and **13 (S1) and 1 (S2)** DBLP-asserted ORCID iDs, all derived from tracked samples. The alternative is a projected works table, which needs a new row contract and loses byte-for-byte parity | Confirm |
| **H-B** | Graph semantics (acknowledge) | The mention-level graph is a **disjoint union of per-work cliques**. Phase 6 measures on it are work and team measures (components = works). A repeated name inside one work yields a mention pair. **No DBLP name-key aggregation:** that would be an unevaluated match path against README :513 and :1208, needing an ER policy and the gold set | Acknowledge |
| **H-C** | Residuals (accept) | See the list below | Accept |

**The H-C residuals:**
1. Spark cannot see `REVOCATION_FAILED` (the I-G11 class).
2. No post-success upstream re-check (the I-G13 analog).
3. An upstream withdrawn right after the commit is not detected (the I-G16 analog), nor is the window between U3 and the commit.
4. The pre-existing `run-outcome.json` binding gap.
5. **J09's driver and `openGraphExport` sort masked lines in memory, within a 64 MiB bound** (R-4J-A-1, to change before the 100k experiment).
6. Upstream refusals leave no run-directory record.
7. Spark's trust anchor is the unsigned manifest. Spark does not verify `maskedDigest`, and a consistent rewrite of files plus manifest is undetectable by Spark.
8. The occupancy race is closed by fail-if-exists. Recorded for completeness.

**Not decisions, recorded:**
- J09 is standalone. An in-pipeline J09 would change the ratified `run-completion-v1`.
- Criterion 6 is met literally, for the J09 run directory (M1).
- The fixture ownership follows the approved plan.
- H-D is withdrawn.

## 5. The first implementation step (after the human accepts this handoff and decides H-A to H-C)

**4J-B. No J09 code yet.**
- **test-engineer** writes the independent tool `tests/adversarial/hadoop/tools/expected_graph_export.py`. Its inputs are S2, S1 (with declarations), the new synthetic XML and the seed fixture. It freezes `graph-export.expected.json` and the synthetic XML, using the pinned fixture RunIds chosen in that order. It also writes the contract-vector generator and vectors.
- **domain-engineer** implements `graph-export-manifest-v1` (whose decode includes the validator, M2) and `GraphExportCanonical` in `modules/core`, compiled and tested in both `core` and `core212`.

The SHA-256 values of the expected file and the synthetic XML are recorded in a 4J-B gate record **before any J09 code (4J-C).**

## 6. State at this handoff

- **HEAD** `c356db28efa23894bf61fb4f7a0a6973a3db1968`. 0 staged.
- **The accepted 4J-0 delta** is unstaged and unchanged: 32 paths, all OK against `gates/delta.gate.sha256`.
- **The 626 excluded files** are unchanged.
- **Records this stage added:** `phase-4j/10` to `17`, and `gates/4j-a/`.
- **Not done:** no implementation, fixtures, test runs, dataset-cache access, acquisition, AWS, Terraform apply, cleanup, staging, commit or push.
- **Access:** every consult and review used only tracked-file searches and explicit paths. None reported a traversal of `/` or of `datasets/cache`.
