# 4J-C final review 01 (code-reviewer, 4J-C-REVIEW-FINAL): APPROVE, with LOW findings; stored by the orchestrator

**Target:** the 18-path J09 delta (`gates/4j-c/delta-paths-4j-c.txt`, `delta-4j-c.sha256`), with the evidence in `gates/4j-c/`.

**Report contract:** STATUS: COMPLETE; FILES CREATED: none, FILES MODIFIED: none; no command run; no forbidden path read.

**Verdict: APPROVE.** **No HUMAN-STOP items.**

**Verified at file:line:**
- `openGraphExport` G1-G10;
- the S-7 inner order;
- the B-8 order and the C-4 identities (first failure wins, typed `identity`);
- S-4 creation;
- S-8 and B-6: nothing written on refusal;
- S-5 on both sides;
- C-2: `jvm-tmp` under `--log-dir`; a log dir inside the run directory is refused;
- the B-7 (a) allow-list;
- F4 (`UnsignedUtf8.sorted`), with the order tested as written;
- publication only by rename after U3, staging, the final sample and the outcome bound;
- `settle`, `.revoked`;
- J09-only evidence classes, with the other sets pinned;
- the B-13 comments.

**Also confirmed:**
- **The job:** a real MapReduce job (S2: 16 splits, 2 reducers); byte-for-byte pass-through with a fingerprint invariant; complete reducer checks; no empty directories; determinism (b) and (c) with the excluded fields named; memory bounded by `maxExportBytes`.
- **The guarantee analogs** I-G1 to I-G10, I-G12, I-G14, I-G15 and I-G17 are re-proved. I-G11, I-G16 and the window between U3 and the commit stay documented only, as approved.
- **Rulings on hadoop-engineer's assumptions: all accepted, and none needs a human stop.**
  - (1) the new names (`INVARIANT_MISMATCH`, `EXPORT_CHECK_REFUSED`, `MAX_WORK_DIR_BYTES`, the outcome fields, `graph-export-run-manifest-v1`);
  - (2) the interpretations;
  - (3) the extra reducer check;
  - the red-test fix is legitimate, and coverage of `REVOCATION_FAILED` and G4 is kept.
- **The boundary tests are real** on both sides: equality, plus one, the `Math.addExact` overflow, and `INVALID_PARAMETER`.
- **The frozen oracle** is read-only and SHA-pinned in `GraphExportExpectedSpec`.
- **Scope:** nothing under `modules/spark/**`; F1 and F5 untouched.

## Findings

| # | Severity | Finding | Disposition |
|---|---|---|---|
| LOW-1 | LOW | A reducer I/O exception mid-work is reported as `EXPORT_ROW_MISMATCH`, an integrity claim, because `cleanup` runs `close`. It still fails closed. **Fix:** set `failed = true` on any `Throwable` in `reduce` (`GraphExportJob.scala:442-444, :461-462, :539-541`), with a test | **Repair** (4J-C-HE-2) |
| LOW-2 | LOW | **The race-only codes have no test:** `UPSTREAM_CHANGED_DURING_GATE` (`PublicationGate.scala:1232-1243, :1295, :1304, :1312`) and the pre-scan `UPSTREAM_CHANGED` (`GraphExportPipeline.scala:607-608, :730-736`). `JOBS.md:1379` lists them as residual 8, which the human **did not accept** in H-C. A deterministic test is feasible: a test-only `FilterFileSystem` serving different bytes on the second read, plus a seam between U1 and the pre-scan | **Repair (add the tests).** The orchestrator does not accept a new residual on the human's behalf |
| LOW-3 | LOW | `JOBS.md:1277`'s "a refused run writes nothing at all, harness included" is too broad. The default `--log-dir` is under `runRoot` | **Repair:** reword to the run directory, or move the default log dir outside `runRoot` |
| LOW-4 | LOW | `dblp-slice-v1` acceptance is unverified against the strict 28-field `run-manifest-v1` reader (`GraphExportPublication.scala:177-220`, `JOBS.md:1239`) | **Repair:** verify against a tracked v1-era run manifest if one exists, by explicit path, or document that the exact set excludes v1-era manifests. Fail-closed either way |
| INFO-5 | INFO | Unexpected pre-creation exceptions become `INVALID_PARAMETER` (`GraphExportPipeline.scala:1509-1513`) | **Repair:** a distinct code, nothing written |
| INFO-6 | INFO | The G8 read cap is documented as `bytes` + 1, but the reader can read up to `bytes` + 64 KiB | **Repair:** make the docs accurate |
| INFO-7 | INFO | Two order gaps: G6 against G7 (an unlisted name plus an above-bound sum gives `EXPORT_LIMIT_EXCEEDED`), and `RECORD_LIMIT_EXCEEDED` against `UPSTREAM_LINE_TOO_LARGE` | **Repair:** add both combined tests |
| INFO-8 | INFO | `.claude/**`, `build.sbt`, `project/*`, `tests/**`, `modules/core/**` and `modules/spark/**` cannot be verified by the reviewer | **Checked by the orchestrator:** no change in `.claude`, `build.sbt`, `project` or `modules/spark`, and no change in `modules/core` or `tests/**` beyond the accepted 4J-0 and 4J-B deltas |
| INFO-9 | INFO | `run-manifest.json` and `run-outcome.json` hold absolute paths | **Carried to 4J-D:** the fixture copy keeps strictly to the closed set of B-7 (c) |

**None of the repairs changes** the frozen contract, evidence permissions, graph semantics or publication guarantees.
