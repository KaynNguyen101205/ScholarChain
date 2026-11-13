# Record 792: hadoop-engineer 5A-HE-RB11-2 (order 786): COMPLETE. Fixes for review 785 F1 to F4

Stored by the orchestrator. The report is condensed here. Nothing was committed, and no S3, AWS or network was used.

## Files

| File | SHA-256 | Was |
|---|---|---|
| `DecisionExport.scala` | `c0f30872949df8222b59d74f910cd5399d0fd6dba8ee1b44a0394c167b1256ca` | `f0cfebb0…` |
| `DecisionExportSpec.scala` | `d19e41b3736b9cfaa91ac39cc6d5764f8634772c23ae14914e2a096ba42456bf` | `336d1a97…` |
| `modules/hadoop/JOBS.md` | `30b124346567f90b689fd1c00613a260986ffc4cba4b113d4b5486518bad1892` | `8af04475…` |
| `LocalDecisionExportRunner.scala` | `c285950a…` | unchanged |

## Fixes

- **F1 (a target that appears during the rename).** After any failed move, step 12 re-checks the target.
  - If anything exists there, including a dangling link, the result is REFUSED `EXPORT_TARGET_EXISTS`. Otherwise it is FAILED `EXPORT_PUBLISH_FAILED`.
  - Staging is cleaned up, and an object that appeared at the target is never touched.
  - The owner chose this over claiming the target first. A claimed target would be a visible empty directory, and a crash would leave it blocking every later export.
  - Documented residuals: an empty directory that appears before the rename is still replaced (pinned by a test), and the re-check itself can race. Nothing is overwritten either way.
- **F2 (overlapping paths).** Both new checks refuse with `UNSAFE_RUN_PATH`.
  - Step 2 compares real paths in both directions, using `toRealPath` on each path's deepest existing ancestor. It refuses on overlap, or on any symbolic link among the existing prefixes of either path, a dangling one included.
  - Step 8 adds a link check on `<exportRoot>/match-decisions/policy=<p>`.
  - Residual: a link or bind mount created after the checks is not detected.
- **Also fixed:** a non-directory blocking the parent path is now FAILED `EXPORT_DIRECTORY_CREATE_FAILED`, not REFUSED `EXPORT_STAGING_OCCUPIED`.
- **Test seams:** `DecisionExportSeams`. Production uses only no-op seams; tests reach them through `runWith`. An exception after the rename is now FAILED `EXPORT_VERIFY_FAILED`.
- **F3 (codes without tests).** Every REFUSED and FAILED code that review 785 listed now has a test, plus a live and a dangling link at the target. Untested, with the reason stated in the spec header:
  - `PRECONDITION_FAILED`: no input or seam raises it.
  - One branch of `UNSUPPORTED_SOURCE_PATH`: unreachable.
- **F4 (JOBS.md).** The line-1885 wording now names the real runs of record 735. The files-order wording now names the gate's UnsignedUtf8 listed-path order. The steps table and the residuals are updated.

## Gates and evidence

- **`hadoop/scalafmtCheckAll` and `hadoop/test`:** exit 0. **2,375 passed**, 0 failed, 2 canceled (existing permission-dependent tests). `DecisionExportSpec` has 32 tests: 14 existing and 18 new.
- **Mutation run:** with the step-12 re-check disabled, step 2 reverted to the textual check, and step 8 skipped, 4 of 32 tests fail (the F1 test and the three F2 tests). The file was restored and confirmed with `sha256sum -c`.
- **Real runs re-exported** into `modules/hadoop/target/5a/export-768-r2/`:
  - b2: 2,347 records, 392/1,353/582/20.
  - 4e: 24 records, 19/0/4/1.
  - Manifests `fab602cf…` and `c9a33408…`, the same as before.
- **Orchestrator `diff -r`:** `export-768` and `export-768-r2` are byte-identical. The evidence in `export-768` is unchanged.
