# Record 016: T1 report (test-engineer) and orchestrator verification

## 1. test-engineer report (contract fields, condensed; numbers verbatim)

STATUS FAILED (expected outcome per record 012: tests expose production defects; no test weakened).
OWNER test-engineer. WORK ORDER T1 (record 012). FILES CREATED: 7 files under
`tests/adversarial/storage/src/test/scala/scholarchain/adversarial/storage/` (AdversarialStorageSupport,
VectorStoreAdversarialSpec, NeptuneAdversarialSpec, DynamoDbAdversarialSpec,
S3PublicationAdversarialSpec, RetryAdversarialSpec, CrossStoreAdversarialSpec); SHA-256 in
`gates/T1/t1-files.sha256`. FILES MODIFIED: none.

Per suite (`storage/testOnly scholarchain.adversarial.storage.*`, 114 tests, 112 passed, 2 failed):
CrossStore 10/0, DynamoDb 19/1, Neptune 35/1, Retry 14/0, S3Publication 11/0, VectorStore 23/0.

Failures (owner storage-engineer):
1. NeptuneAdversarialSpec "the load manifest row count equals the parsed data rows when a field holds a
   line break": manifest rowCount 3, parsed rows 1 (`nodes-Work.csv`). Source: STORAGE.md load manifest
   + RFC 4180 quoting. Cause per agent: `BulkLoad.scala` rowCount = LF count − 1. Same as R1 F6.
2. DynamoDbAdversarialSpec "re-creating an expired session does not report success for a session
   readers cannot see": create → `Unchanged` while `get` → None. Source: STORAGE.md TTL policy read with
   the Write-outcomes table; the case is not stated explicitly, so the agent flags it as an
   interpretation. Same as R1 F11.

Coverage: every item in record 012 marked covered (S3 Vectors, Neptune files and templates, DynamoDB,
S3, retry with fake clock, lost acknowledgement, cross-store crash sweep).

RISKS (agent): failure 2 rests on interpretation; limits checked against fakes only; `LoadValidation`
checks only that `supportingWorksPointer` is present, not that it resolves (STORAGE.md does not promise
more; possible gap). Hadoop H-1 did not appear in this `check`.

## 2. Orchestrator verification (observed; copies in `gates/T1/`)

| Command (worktree root, JDK 17) | Exit | Observed |
|---|---|---|
| `sbt … fmt` | 0 | no file changed (status and md5 identical) |
| `sbt … "storage/testOnly scholarchain.adversarial.storage.*"` | 1 | 114 run, 112 passed, 2 failed |
| `sbt … storage/test` | 1 | `Total number of tests run: 321`, `succeeded 319, failed 2` |
| `sbt … check` | 1 | 6,784 result lines, 2 FAILED; `markTestRun failed, marker not written`; `Total time: 4165 s`, 05:21:03 |

Working tree outside docs and `modules/storage`: ` M build.sbt` (B1) and `?? tests/adversarial/storage/`.

## 3. Disposition

Both failures coincide with R1 findings found independently (F6, F11). They go to storage-engineer in
SR1 (record 015). For failure 2 the order permits storage-engineer to contest it with evidence rather
than change behavior; any contested ruling is then a human decision, not an orchestrator one.

The Stop hook in this worktree now reports a stale marker. It is correct: `markTestRun` writes the
marker only when every test passes, and two tests fail by design until repair. The marker is not
edited and the hook is not bypassed; it clears when a repaired `check` passes.
