# Record 002: orchestrator baseline checkpoint (Phase 7B start)

Factual observations before any Phase 7B change. Not a decision or acceptance.

## Baseline

| Check | Observed |
|---|---|
| Project root (`git rev-parse --show-toplevel`) | `/home/namkhanh/ScholarChain-phase07-storage` |
| Branch | `phase-07-storage-local` |
| HEAD | `e0fb89f71a22ee55f487a171bea2d64b4f332aff` (equals the accepted Phase 7A commit, record 031) |
| Index | empty (`git diff --cached --stat` prints nothing) |
| Working tree | clean (`git status --porcelain=v2 --branch` shows no entries) |
| Other worktrees (read-only `git worktree list`) | `~/ScholarChain` @ `f8dc8b4` [main], `~/ScholarChain-phase06` @ `234cc8c`, `~/ScholarChain-phase08-embedding` @ `234cc8c`, `~/ScholarChain-phase09-rag` @ `234cc8c`, `~/scholarchain-e2-c4-32b660f` @ `32b660f`. None is touched by Phase 7B. |
| JDK | default `java` is 21; Phase 7B gates use `/usr/lib/jvm/java-17-openjdk-amd64` |

No divergence from the expected checkpoint, so no provenance investigation was needed.

## Findings read before implementation (records 022, 025, 028, 029; also 026, 031)

Exact wording is in those records; Phase 7B work orders quote the parts they act on.

| ID | Source | Owner of closure (as recorded) |
|---|---|---|
| N2 | 022 Part 1 | storage-engineer (validator); test-engineer (baseline graph) |
| N3 | 022 Part 1 | storage-engineer |
| N4 | 022 Part 1 | storage-engineer |
| R3-6 | 025, repeated in 028 | test-engineer |
| R3-7 | 028 | orchestrator (proposal); addressed by unreviewed record 029 |
| R3-8 | 028 | orchestrator (proposal); addressed by unreviewed record 029 |

Not in Phase 7B scope and unchanged: N1, N5 (folded into D-1, D-4/D-5), H-1 (hadoop-engineer), D-1..D-6.

## Orchestrator pre-dispatch observations (verified in code, used to scope work orders)

1. N4. `QuerySessionStore` (`modules/storage/src/main/scala/scholarchain/storage/dynamodb/RuntimeTables.scala:217-224`)
   takes `retrier`, `clock`, `ttlSeconds` and only checks `ttlSeconds > 0`. `expiresAt` =
   `floorDiv(nowMillis, 1000) + ttlSeconds` (`:251`); expiry is `expiresAt <= floorDiv(now, 1000)` (`:271`).
   `RetryPolicy` (`common/Retry.scala`) bounds attempts (`maxAttempts`) and a deadline (`maxElapsedMillis`),
   checked as `elapsed + delay > maxElapsedMillis` before each sleep; there is no per-attempt timeout.
2. N4 test configuration. The adversarial default timing
   (`AdversarialStorageSupport.scala:65-69`) is 4 attempts, `maxElapsedMillis` 60 000; three tests in
   `DynamoDbAdversarialSpec.scala` (`:480, :495, :508`) build a store with `ttlSeconds = 60` on that
   timing. A check based on the retry deadline would refuse that configuration. Changing those tests
   is test-engineer's, not storage-engineer's.
3. N3. `NeptuneLoaderPort` (`neptune/BulkLoad.scala:46-65`) has only `startLoad` and `jobStatus(jobId)`;
   `JobState` has only terminal states by contract; a lost `startLoad` acknowledgement leaves no job ID,
   and the loader resubmits RESUME (`:497-510`). There is no port operation to find an existing job.
4. R3-6. The oracle's `csvRows` (`ContentOracleAdversarialSpec.scala:714-726`) strips the `:Type` suffix
   from property headers, so types are not checked independently.
