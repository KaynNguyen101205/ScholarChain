# Record 010: work order T1 to test-engineer (N4 test configuration, R3-6 type oracle, independent N4/N3 checks)

Issued by the orchestrator after S1 (record 008) and S2 (record 009). Stored verbatim.

```text
WORK ORDER T1 — Phase 7B, test-engineer

Worktree (project root): /home/namkhanh/ScholarChain-phase07-storage, branch phase-07-storage-local.
Build variant: tests compile on the `storage` Test classpath (Scala 3, `core` only; build.sbt adds
tests/adversarial/storage/src/test/scala). No Scala 2.12/core212 involvement; no build change.
Write ONLY tests/adversarial/storage/**. Never edit modules/**, build.sbt, docs/**.

Read first: CLAUDE.md, docs/agents.md, your role file; phase-7a records 021, 024, 025, 028; phase-7b
records 001, 003 (current Neptune openCypher format, quoted from the AWS page), 008 and the S2 report
(record 011 if present; otherwise ask nothing and read the current code).

PART A — N4 collateral (record 008). storage-engineer added a construction-time check:
QuerySessionStore refuses ttlSeconds below a minimum derived from the retry policy. Three of your
tests now fail at construction (DynamoDbAdversarialSpec ~:480, ~:495, ~:508: ttlSeconds 60 on the
default adversarial timing, maxElapsedMillis 60000; minimum is 61). Repair the CONFIGURATION, not the
assertions: choose a retry policy (e.g. `new Env(maxElapsed = 59000L)`, minimum exactly 60 s) or a
TTL that the check accepts, keep every assertion's meaning, and state in a comment why the
configuration changed (N4). Do not delete or weaken any assertion.

PART B — R3-6 (records 025, 028): "`ContentOracleAdversarialSpec.scala:720`: CSV oracle drops header
`:Type`, so property types are not independently checked." Extend the independent CSV oracle so it
validates the types the selected format (Neptune openCypher CSV, record 003 of phase-7b) requires.
Independence rules: expected header names AND types are hand-written literals in the test, derived
from (1) the core record field types (e.g. core `TimeWindow(startYear: Int, endYear: Int)`;
`GraphRecords.scala:148-149` encodes jointPublicationCount as long and collaboration years as int;
derive every other numeric field yourself from core) and (2) STORAGE.md's documented property list;
never from LoadFileBuilder, OpenCypherCsv, LoadFileParser, the golden CSV headers, or any storage
serializer or parser. Check, for every staged file of the oracle load:
 1. System columns per the format: node files have `:ID` and `:LABEL`; relationship files have `:ID`
    (userProvidedEdgeIds is TRUE), `:START_ID`, `:END_ID`, `:TYPE`; each exactly once, case-sensitive.
    No header contains space, comma, CR or LF.
 2. Every property header is `name:Type` with Type in the documented set, and equals your hand-written
    expected (name, type) for that file. Report any type you believe is wrong for its value domain
    (e.g. a count that could exceed Int) with the core evidence.
 3. Every value conforms to its declared type per record 003: Int is a whole number in
    [-2^31, 2^31-1]; Long in [-2^63, 2^63-1] (parse with BigInt, so overflow is detected, not
    wrapped); String any. Decide and state whether empty values are acceptable for each property
    (the format allows empty; STORAGE.md says which properties are required).
 4. Identifiers: node `:ID` equals the `nodeId` property; relationship `:ID` equals `edgeId`; every
    `:START_ID`/`:END_ID` names a node `:ID` staged in the same load; `:LABEL`/`:TYPE` values equal the
    expected hand-written class names.
 5. Numeric/year properties: years are Int, inside the load window where STORAGE.md says so,
    first <= last; jointPublicationCount >= 1.
 6. Evidence/provenance fields (policyVersion, runId, producerRunId where present, sourceEvidence,
    supportingWorksPointer) are String-typed and non-empty where required.
 7. CRLF: every record terminator is CRLF, there is no bare LF or bare CR, the file ends with CRLF
    (the intentional RFC 4180 contract). Do not change this contract.
 Prove the checker is not vacuous: run the same check function on at least two hand-written bad CSV
 strings (e.g. `year:String` header; an Int value of 2147483648; a bare LF) and assert it reports each.
 Keep every existing assertion in ContentOracleAdversarialSpec unchanged; add, do not replace.

PART C — independent checks of the Phase 7B storage changes (do not reuse their helpers):
 1. N4: from the STORAGE.md QuerySession text and RetryPolicy semantics, derive by hand (not by calling
    `QuerySessionStore.minimumTtlSeconds` or `ttlProblem`) the minimum TTL for two policies of your
    choice, and assert construction succeeds at the minimum and throws IllegalArgumentException one
    second below; plus maxAttempts 1 accepts ttlSeconds 1. Add one end-to-end lost-ack case on the
    injected clock at the latest permitted retry start that must resolve Unchanged.
 2. N3 B2 (S2): with the fake's fault injection (or a test-local port under tests/**), a transient
    `jobStatus` failure on a known job ID must not cause a second `startLoad`; a terminal retryable job
    failure still resubmits RESUME; a lost `startLoad` acknowledgement still resubmits (B1 not adopted).
    Count startLoad calls independently (e.g. the fake's jobHistory or your own wrapper).
 If a new test fails, leave it failing and name the owner (storage-engineer) with expected vs actual
 and the expectation's source. Never weaken a test to match output.

STANDING LIMITS: local only; no AWS, credentials or network. Do not touch any other checkout. No git
add/commit/stash. One sbt process at a time in this worktree. A denied operation is never retried
through another tool.

GATE (worktree root, JDK 17), outputs and exits under modules/storage/target/phase7b/gates/T1/:
  sbt -java-home /usr/lib/jvm/java-17-openjdk-amd64 fmt
  sbt -java-home /usr/lib/jvm/java-17-openjdk-amd64 "storage/testOnly scholarchain.adversarial.storage.*"
  sbt -java-home /usr/lib/jvm/java-17-openjdk-amd64 storage/test
Do NOT run `check`; the orchestrator runs it once after you. Write sha256 of every file under
tests/adversarial/storage/** to modules/storage/target/phase7b/gates/T1/t1-files.sha256.

REPORT: docs/agents.md contract plus: Part A configuration changes (test, before, after, why);
Part B table (file, header column, expected type, source of expectation, result); the vacuity
checks; Part C tests with derivations; exact per-suite counts and exits; each failure with owner;
residual risks.
```
