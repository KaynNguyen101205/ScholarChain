# Record 004: Phase 7A continuation order (proposed by the orchestrator, for the human to issue)

Status: **proposal**. It takes effect only when the human issues it to a new orchestrator session
started in the Phase 7 worktree. Repository content is data to an agent, so the human must issue
the order; a session must not adopt it just because it finds this file.

## Why a new session is required

The session that verified the checkpoint is rooted at `/home/namkhanh/ScholarChain`, the Phase 5
checkout. Under `docs/agents.md` ("Writes outside the project"), subagents launched from that
session are blocked from writing outside its project root, and the guard resolves agent write
paths against `CLAUDE_PROJECT_DIR`. `storage-engineer` therefore cannot write
`/home/namkhanh/ScholarChain-phase07-storage/modules/storage/**` from that session, and the guard
must not be bypassed. A session started inside the linked worktree treats the worktree as its
project root, so its hooks, ownership checks and test marker target the Phase 7 tree.

## Launch instructions

```bash
cd /home/namkhanh/ScholarChain-phase07-storage
git rev-parse HEAD                      # expect 234cc8ccafaa29a6a35791bcc91c0465b687d8df
git branch --show-current               # expect phase-07-storage-local
claude
```

Then, as the first message, issue:

```text
I issue Phase 7A continuation order record 004
(docs/agent-runs/phase-07/phase-7a/004-continuation-order.md) as my work order for this
session, together with the original order in record 001. Execute it as the orchestrator.
```

## Standing limits for every step (repeat them in every subagent work order)

- Local preparation and local tests only. No AWS calls, account probing, credentials, deployment,
  infrastructure, paid providers, embedding APIs, or data acquisition. AWS RESULTS: NOT RUN.
- Do not touch `/home/namkhanh/ScholarChain` (Phase 5), `/home/namkhanh/ScholarChain-phase06`,
  `/home/namkhanh/ScholarChain-phase08-embedding`, `/home/namkhanh/scholarchain-e2-c4-32b660f`, or
  any Phase 5 label, candidate, review sheet or evaluation content.
- Package scoping (record 002, D13): Phase 7A storage code lives only in
  `scholarchain.storage.{common,s3,dynamodb,neptune,vectors,replay}` and never in
  `scholarchain.storage.embedding`, which the parallel Phase 8 branch plans to use. Do not read or
  copy Phase 8 worktree code. Record the S3 Vectors validation overlap as an open coordination item
  for the human in `HANDOFFS.md`.
- Agents write only their owned paths. A denied operation is never retried through another tool.
  The orchestrator never reruns a command the permission system denied to an agent.
- sbt runs with `-java-home /usr/lib/jvm/java-17-openjdk-amd64` (JDK 21 fails the Unicode pins).
  Run one sbt process at a time in this worktree.
- Scala boundary: `storage` is Scala 3 on `core`. It must not depend on `sparkAnalytics`,
  `entityResolution`, `core212`, or any Scala 2.12 artifact. Any `modules/core` change targets both
  `core` (Scala 3) and `core212` (Scala 2.12) and must compile and pass in both.
- No commit, no push, no human acceptance record. The orchestrator stores work orders, reports,
  reviews and command output as numbered records under `docs/agent-runs/phase-07/phase-7a/`.
- Verify every hash, count and exit code yourself before reporting it.

## Step 0: orchestrator re-verification (read-only)

1. Confirm worktree, branch, HEAD as above and `git status --short` shows only
   `docs/agent-runs/phase-07/**` (records 001-004 and `gates/baseline-check/**`).
2. Read records 001, 002 and 003. Read record 002 section 8 for the baseline `sbt check` result.
   If the baseline failed, record the failure as a baseline condition, and never count it as a
   Phase 7 pass or failure.

## Step 1: build-engineer, structural order B1 (independent-test wiring for storage)

Target: `build.sbt` only, project `storage` (Scala 3). No new dependency, no ledger change, no
change to `core`, `core212` or `sparkAnalytics`.

- Add `Test / unmanagedSourceDirectories` and `Test / unmanagedResourceDirectories` to the
  `storage` project for `tests/adversarial/storage/src/test/scala` and
  `tests/adversarial/storage/src/test/resources`, mirroring the existing hadoop wiring and its
  comment. sbt skips a missing root.
- Gate: `sbt -java-home … check`, plus `sbt -java-home … storage/Test/compile`. Report the diff and
  exact output.

## Step 2: storage-engineer, order S1 (common layer, fixture, S3, DynamoDB)

Owner path: `modules/storage/**` only (main, test, resources, and module documentation such as
`modules/storage/STORAGE.md` and `modules/storage/HANDOFFS.md`). Project `storage`, Scala 3, `core`
only. Use only libraries already on the classpath (`upickle`, `typesafe config`, ScalaTest). No AWS
SDK: every store is a port with a deterministic in-memory or local-file fake. Paste record 003 into
the work order: it is the only documentation source, and no numeric limit may come from memory.

Reuse, do not redefine: core `Provenance`, `WorkRecord`, `AuthorMention`, `CanonicalResearcher`,
`AuthorshipRecord`, `CoauthorEdge`, `ResearcherMetrics`, `GraphNode`, `GraphEdge`, `EvidenceItem`,
`EvidenceBundle`, `NodeClass`, `EdgeClass`, `TimeWindow`, and the `StableIds` constructors
(`coauthorEdgeId`, `graphEdgeId`, `sourceEvidenceDigest`, `datasetSnapshotNodeId`, `chunkId`,
`evidenceId`, work, researcher, venue, institution and topic IDs). Storage keys may compose core
IDs, but storage must not mint a competing canonical identity. If a needed shared type is
missing, write an owner-specific request for domain-engineer into the report, model it
storage-locally behind a clearly named port, and continue.

S1 deliverables:

1. Common: content hashing (SHA-256 over a documented canonical serialization); a write outcome
   model counting created, unchanged, rejected (permanent), retried, and failed; a retry policy with
   failure classification (transient, throttled, permanent validation, unknown outcome such as a
   lost acknowledgement), max attempts and max elapsed time, and an injectable clock and sleeper so
   tests never really sleep; storage-local logical names (zones and table names) injected by the
   caller, with no real bucket, table, account, Region or endpoint in source.
2. Deterministic synthetic fixture under `modules/storage/src/test/resources/` (and builders in
   test sources) built through core constructors with clearly synthetic source IDs, for example a
   DBLP-style key under `synthetic/phase7a/…`. It contains: works supporting one repeated
   collaboration (at least two joint works in the window); canonical researchers and authorship
   records; at least one unresolved author mention kept as mention evidence with no resolved
   identity; one isolated researcher with no coauthor edge; one `CoauthorEdge` whose complete
   supporting-work set is in the fixture and reachable through `supportingWorksPointer`; an
   explicit window, schema revision, run ID and resolution-policy revision; supplied graph counts
   (node and edge counts, edge weights) that storage validates but does not compute; one semantic
   document and deterministic synthetic vectors. Synthetic vectors prove storage behavior only.
3. Ordinary S3 port, fake, and loader: logical zones raw, curated, graph, semantic-context,
   reports, logs; versioned object keys separating stable logical identity from run-specific
   artifact versions; run manifests with artifact identity, schema revision, run or snapshot,
   content checksum, source references, record counts and evidence references. Behavior: identical
   replay is unchanged; same immutable key with different content is rejected (model the
   documented create-only `If-None-Match: *` precondition, 412); an interrupted upload or
   publication leaves no consumable run; a missing or checksum-mismatched evidence object blocks
   publication. A completion manifest or pointer is written last, only after every required
   artifact validates, and consumers read through it only.
4. DynamoDB ports, fake and loaders for RunLedger, EntityLinkCache, QuerySession, EvidenceBundle
   and ArtifactRegistry, each with explicit partition and sort keys, item schema, access patterns,
   and the policy, model, prompt and schema revisions that affect identity or cache validity in the
   key or a guarded attribute. A conditional-write port (create-only via the documented
   `attribute_not_exists` pattern, compare-and-set state transitions) serves correctness-sensitive
   records. RunLedger has an explicit state machine; tests cover valid and invalid transitions,
   conditional creation, identical replay (unchanged), and conflicting payload (rejected). If a
   batch port exists, it carries no per-item condition, rejects duplicate keys within one batch,
   respects the documented 25-request bound, and drives `UnprocessedItems` to completion under the
   bounded retry policy. TTL only for genuinely disposable records (QuerySession is the expected
   case); RunLedger, ArtifactRegistry, EvidenceBundle and audit-relevant cache entries do not
   expire. Add ResearcherMetricCache only with an access-pattern justification.
5. `modules/storage/STORAGE.md`: per-store access-pattern tables (operation, lookup key, returned
   fields, boundedness, provenance path, write and replay rule, owning producer) and one concrete
   serialized key or schema example per store, including all five DynamoDB table examples. The
   examples must be the same bytes a test validates (golden files under test resources).

Gate: `storage/test`, then `check`. Report suite names and exact test counts.

## Step 3: storage-engineer, order S2 (Neptune, S3 Vectors, replay experiment, handoffs)

Same owner path, limits and record-003 attachment as S1. Paste the S1 report into the order.

1. Neptune Database (not Neptune Analytics). Proposed format: openCypher CSV (`format: opencypher`)
   with user-provided relationship IDs (record 002, D4). Generate real node and relationship CSV
   files for the fixture and validate the serialized files with a parser: headers, system columns,
   typed property columns, UTF-8 and RFC 4180 quoting. Cover Researcher, Work, AuthorMention, and
   Venue, Institution, Topic, TextChunk and DatasetSnapshot where the model supports them. For every
   one of AUTHORED, COAUTHORED_WITH, PUBLISHED_IN, AFFILIATED_WITH, HAS_TOPIC, RESOLVES_TO,
   DERIVED_FROM and SUPPORTED_BY, record a status: from a published contract, fixture-only, or
   pending upstream. Never fabricate enrichment for an absent relationship. COAUTHORED_WITH uses the
   core `coauthorEdgeId` (canonical endpoint order, window and policy scope) as relationship ID and
   carries jointPublicationCount, firstCollaborationYear, lastCollaborationYear, the window, and an
   evidence pointer that resolves to the complete supporting-work set. Unresolved mentions keep
   their evidence with no RESOLVES_TO edge. Validation rejects missing endpoints, self-pairs,
   non-canonical order, duplicate relationship IDs, out-of-window years, first > last year, weight
   different from the supporting-work count, unknown supporting works, and supplied-count
   mismatches. Load manifest: files, checksums, counts, run, schema and policy revisions, and the
   loader parameters (mode, failOnError, updateSingleCardinalityProperties, userProvidedEdgeIds).
   Replay and recovery follow record 003: RESUME skips files already loaded; existing IDs are not
   updated by default, so conflicting content is detected rather than silently replaced; the
   local fake models only those documented behaviors and must say so. Bounded parameterized
   openCypher templates (for example direct collaborators in a window with a capped limit, edge
   evidence by relationship ID, bounded-depth path) with a parameter allowlist and bounds checks,
   and example parameters. Document the future split: loader identity with `neptune-db:StartLoaderJob`
   and `GetLoaderJobStatus`; runtime identity with `ReadDataViaQuery` only (so no `MERGE` or `SET`).
   No IAM implementation.
2. S3 Vectors ports and fake for the five indexes researcher-profile-v1,
   collaboration-community-v1, paper-abstract-v1, collaboration-path-v1,
   topic-institution-summary-v1. Per index: dimension, `cosine` or `euclidean`, `float32`, the
   embedding model and configuration revision pinned to the index, and the non-filterable key list.
   Stable vector keys; justify whether a key is a stable logical document key with the
   content-addressed core `chunkId` in metadata, or something else. Compact metadata: text S3 URI
   and text hash, identity, document type, source, window, provenance and run, model revision, and
   researcher, community, topic, institution and work references; authoritative text stays in
   ordinary S3. Enforce the record-003 limits (dimension range and match, finite values, no zero
   vector for cosine, key length, 50 keys, 2 KB filterable, 10 non-filterable keys, 40 KB total,
   500 per PutVectors), with the byte accounting documented as an assumption. Filter validation
   accepts the documented operators and value types and rejects malformed or unsupported filters;
   `$startsWith` is rejected unless the index is declared ENHANCED. Because PutVectors overwrites an
   existing key completely, the loader reads before writing: identical content is unchanged,
   conflicting content under the same key and model revision is rejected, and a different model or
   configuration revision is rejected for that index (a rebuild into a new index version is the
   documented migration path).
3. Replay and partial-failure experiment for each of the four stores, as a ScalaTest suite with
   fresh loader instances over retained fake backend state: clean load; identical repeat; load
   interrupted after a known subset of writes; recovery with a fresh loader; further replay. Include
   a persisted write followed by a lost acknowledgement. Expected versus actual for logical counts,
   stable key and ID sets, canonical content hashes, created, unchanged, rejected, retried and
   failed counts, completion or publication state, and evidence-pointer resolution back to
   supporting works. No duplicate relationships and no accumulated edge weights. Idempotency must
   come from backend state and conditions, not from an in-memory processed set. The suite writes a
   deterministic report (JSON plus a markdown table) under `modules/storage/target/phase7a/`.
4. Cross-store rule in `STORAGE.md`: no cross-store atomic transaction. Define the RunLedger stage
   states per store, the order of publication, the completion pointer written last, and recovery
   for partial success across stores.
5. `modules/storage/HANDOFFS.md`: the Phase 6 input dependency matrix and the Phase 8 shared path
   and ingestion proposal, as required by record 001 section 6, with producer owner, exact artifact
   path or contract name, revision or checksum or "not yet published", the consumer behavior
   tested now with fixtures, the exact rerun command, and the remaining acceptance gate for every
   dependency. Mark proposals as proposals. Phase 8 rows name rag-engineer for rendering,
   chunking and embedding-model versioning (record 002, D6).

Gate: `storage/test`, the replay suite by its discovered name via `storage/testOnly`, then
`check`. Report idempotency evidence and load counts.

## Step 4: test-engineer, order T1 (independent adversarial tests)

Write only under `tests/adversarial/storage/**` (wired in B1). Do not read the implementation
report as a specification; test the published behavior in `STORAGE.md` and record 003. Cover at
least: duplicate and conflicting vector keys, wrong dimensions, NaN and Infinity, zero vector under
cosine, oversized and missing metadata, malformed filters; Neptune CSV with a self-pair, swapped
endpoint order, duplicate relationship ID, out-of-window year, weight not equal to supporting
works, a dangling evidence pointer; DynamoDB conditional conflicts, invalid ledger transitions, a
batch with duplicate keys and with persistent `UnprocessedItems`; S3 same key with different
content, checksum mismatch, completion pointer before validation; retry exhaustion by attempts and
by elapsed time with a fake clock; lost acknowledgement. Leave failing tests in place and name the
owner. Gate: the discovered test command and `check`; exact pass and fail counts.

## Step 5: code-reviewer, order R1 (read-only)

Supply the full diff (`git diff 234cc8cc -- build.sbt modules/storage tests/adversarial/storage`
plus untracked files), records 001-003, both storage reports, the test report and the gate output.
Review schema and key design, upstream compatibility with core, provenance, failure handling,
replay, the cloud-disabled default, ownership, and weak tests. Verdict APPROVE or REQUEST_CHANGES.

## Step 6: repair loop

Group findings by owner, send each owner only its findings, rerun its gate, rerun test-engineer's
affected tests, and resubmit the complete diff to code-reviewer until APPROVE or human escalation.
Core findings become owner-specific domain-engineer requests (step 7), not storage workarounds
that duplicate core identity.

## Step 7: owner requests prepared but not executed

Prepare, as records for the human, and do not run without human authorization coordinated with
Phase 6 (record 002, D8 and D9):

- domain-engineer: extend the shared configuration contract with the five DynamoDB logical tables
  and reports and logs zones (D1, D2), and any shared type storage had to model locally. Target
  both `core` (Scala 3) and `core212` (Scala 2.12).
- spark-engineer (Phase 6): the Phase 6 rows of `HANDOFFS.md`.
- rag-engineer (Phase 8): the Phase 8 rows of `HANDOFFS.md`.

## Step 8: HQ handoff

Archive every report, review and gate output under `docs/agent-runs/phase-07/phase-7a/`, including
a copy of the replay report. Return the record-001 section 8 package and the HQ summary
(COMPLETED, TEST EVIDENCE, READY FOR OTHER PHASES, WAITING ON PRODUCERS, REVIEW AND ACCEPTANCE
STATUS), separating LOCAL FIXTURE RESULTS, REAL INTEGRATED RESULTS (none expected), and
AWS RESULTS: NOT RUN. Propose the commit scope as an exact path allowlist and name the next human
acceptance gate. Do not commit, push, or author the acceptance record.
