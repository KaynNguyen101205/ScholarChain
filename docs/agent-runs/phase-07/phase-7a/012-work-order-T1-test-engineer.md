# Record 012: work order T1 to test-engineer (independent adversarial storage tests)

Issued by the orchestrator under record 004 Step 4. Stored verbatim.

```text
WORK ORDER T1 — Phase 7A, test-engineer

Worktree (project root): /home/namkhanh/ScholarChain-phase07-storage, branch phase-07-storage-local.
Build variant: tests compile on the `storage` Test classpath (Scala 3, `core` only) through the B1
wiring: tests/adversarial/storage/src/test/scala and .../resources. Compatibility requirement: no
Scala 2.12 or core212 dependency; no build change.

Write ONLY under tests/adversarial/storage/**. Production code, module-local tests, STORAGE.md and
HANDOFFS.md belong to storage-engineer; never edit them. Do not fix a defect a test exposes: leave
the failing test in place, mark the expected behavior and its source (STORAGE.md section or record
003 row), and name the owner (storage-engineer).

SPECIFICATION: test the published behavior in modules/storage/STORAGE.md and the documented service
facts in docs/agent-runs/phase-07/phase-7a/003-aws-documentation-reference.md. Read the storage public
API to call it, but do not treat implementation reports (records 009, 011) or the module's own tests
as the specification. Use your own adversarial inputs; do not copy the module fixture tests.

Cover at least:
- S3 Vectors: duplicate keys in one request; same key with conflicting content; different model or
  configuration revision for an index; wrong dimension; NaN and +/-Infinity; zero vector under
  cosine; missing required metadata; oversized filterable, total and non-filterable metadata; too
  many metadata keys; more than 500 vectors per put; key length bounds; malformed and unsupported
  filters ($startsWith on a non-ENHANCED index, empty $and/$in, wrong operand types).
- Neptune load files: self-pair; swapped (non-canonical) endpoint order; duplicate relationship ID;
  out-of-window year; first > last year; weight not equal to the supporting-work count; unknown
  supporting work; dangling evidence pointer; missing endpoint node; malformed CSV quoting/headers;
  query templates rejecting unknown parameters and out-of-bounds limit/depth.
- DynamoDB: conditional-create conflicts; invalid and stale RunLedger transitions; PUBLISHED before
  all stages VERIFIED; batch with duplicate keys; batch over 25 requests; persistent UnprocessedItems
  hitting the attempt and elapsed bounds; TTL present only on disposable records.
- S3: same key with different content; checksum-mismatched and missing evidence; completion pointer
  never visible before validation; reader refuses an incomplete run.
- Retry: exhaustion by attempts and by elapsed time with a fake clock (no real sleeps); permanent
  validation failures not retried; lost acknowledgement reported correctly.
- Cross-store: no consumable run after a crash at any stage boundary; recovery skips VERIFIED stages.

STANDING LIMITS: local only; no AWS, credentials, network data, or provider calls. Do not touch
/home/namkhanh/ScholarChain, -phase06, -phase08-embedding, scholarchain-e2-c4-32b660f. No commit or
push. A denied operation is never retried through another tool. Do not write under docs/.

GATE (worktree root, JDK 17, one sbt process at a time here):
  sbt -java-home /usr/lib/jvm/java-17-openjdk-amd64 fmt
  sbt -java-home /usr/lib/jvm/java-17-openjdk-amd64 "storage/testOnly scholarchain.storage.adversarial.*"
      (use the package you choose; report the exact command)
  sbt -java-home /usr/lib/jvm/java-17-openjdk-amd64 storage/test
  sbt -java-home /usr/lib/jvm/java-17-openjdk-amd64 check
Save outputs and exit statuses by shell redirection under the git-ignored
modules/storage/target/phase7a/gates/T1/ (build output; you write no source there). Run `check` in
the background and wait for completion. If a test you wrote fails, `check` will fail: report it
exactly; that is an expected outcome, not a reason to weaken the test.

REPORT: local report contract with exact pass and fail counts per suite, every failing test name
with expected vs actual and the owner, and the coverage list above marked covered / not covered.
```
