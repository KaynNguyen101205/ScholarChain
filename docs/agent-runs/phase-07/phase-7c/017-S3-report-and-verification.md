# Record 017: S3 report (storage-engineer, WO-7C-2) and orchestrator verification

## 1. S3 report (condensed by the orchestrator, not verbatim)

**Status and scope:**
- STATUS: COMPLETE, received 2026-11-13.
- Files created:
  - `replay/PreWriteGuard.scala` (598 lines);
  - `replay/PreWriteGuardSpec.scala` (930 lines).
- File modified: `STORAGE.md`, which gains a new section "## Pre-write collision guard" (89 lines
  added, 0 deleted).
- No other path was edited, and no visibility change was needed.
- All edits used Write or Edit. No tool call was denied.

**Commands:**
- Development:
  - `storage/compile`: exit 0.
  - `PreWriteGuardSpec` first run: 24/25. The failure was in the agent's own test setup: an unseeded
    index was correctly skipped by the guard. The agent fixed the setup.
- Gates:
  - `scalafmtOnly`: exit 0, with no change.
  - Format checks: exit 0.
  - `PreWriteGuardSpec`: 25/25, exit 0.
  - `storage/test`: 482/482 in 41 suites, exit 0. The baseline was 457 tests in 40 suites.

**API:**
- Plan types: `PreWritePlan(loadRun, graph: Option[NeptuneLoadInput], vectors:
  Vector[VectorPlanPart(spec, documents)])`.
- The guard: `PreWriteGuard(graph: GraphReadPort, vectors: VectorStorePort, objects: ObjectStorePort,
  zones, vectorBucket).check(plan): PreWriteOutcome`.
- Outcomes:
  - InvalidPlan: no read is made;
  - Passed;
  - Refused(findings);
  - ReadFailed(failures, refusals). This takes precedence over Refused.
- There are 12 `FindingKind` values, and `GuardReads` holds the read counts.

**Classification:**
- Run-owned nodes: Researcher, Work, AuthorMention, TextChunk.
- Run-less: DatasetSnapshot, the only one.
- Run-owned relationships: AUTHORED, RESOLVES_TO, COAUTHORED_WITH, DERIVED_FROM, SUPPORTED_BY.
- Unlisted, and refused in both the plan and the store: Venue, Institution, Topic, PUBLISHED_IN,
  AFFILIATED_WITH, HAS_TOPIC.
- A test pins this list to `EdgeClassBindings`.
- Planned rows must agree with the list.

**Plan validation:**
- Graph: the guard reimplements `NeptuneGraphLoader.prepare`'s build, validate and parse steps.
  Calling `prepare` would require holding a `NeptuneLoaderPort`.
- Vectors: `spec.problems`, `VectorLoader.record`, `doc.runId == loadRun`, no duplicate keys, and no
  index bound by two parts.

**Reads:**
- The guard collects every reason, with no early stop and no retry.
- Order:
  1. graph nodes;
  2. graph relationships;
  3. per vector part, in plan order: `getIndex`, then the binding `get`, then `getVectors` in batches
     of 100.
- `getVectors` is skipped only for an index that is absent, incompatible, or whose `getIndex` failed.

**Binding and model rules:**
- An existing index must equal `spec.definition`. If not, it is refused with no `createIndex` and no
  `getVectors`.
- The binding object is read with a read-only `get` and compared with `VectorLoader.bindingBytes`. It
  is read even when the index is absent. The definition alone does not pin the model.
- The record-level model rule mirrors the private `VectorLoader.classify`: a different model or
  configuration gives MODEL_REVISION_MISMATCH.
- For a same-run, same-model record:
  - a different hash gives VECTOR_CONFLICT;
  - an identical record passes as a replay.

**Tests:** 25 module tests (names in the agent's report), covering:
- T1-style late collision: 150 topicId documents, with the foreign key at ordinal 120 in batch 2;
- T2-style late `getVectors` failure and late graph read failure, each for all 4 failure classes;
- graph rules, R8-1 rules and plan validation;
- T5-style clean mixed plan.

**Spies and driver:**
- Spies record at method entry, covering every mutator and every read.
- Fixtures are seeded before the spies exist.
- The driver runs the guard and, only on Passed, one MARKER write step that then runs the real
  Neptune and vector loaders.

**Traces (as reported):**
- **Late collision:**
  - node×14, relationship×17, profile getIndex, binding get, getVectors(2), topic getIndex, binding
    get, getVectors(100), getVectors(50).
  - Refused with FOREIGN_OWNERSHIP on the topic key with ordinal 120.
  - Zero mutator calls.
- **Late getVectors failure:** the same trace. The third getVectors fails, giving ReadFailed. Zero
  mutator calls.
- **Late graph failure:** the COAUTHORED_WITH read fails after 14 successful node reads, giving
  ReadFailed. Zero mutator calls.
- **Clean plan:**
  - 40 reads, ending with getVectors topic (50).
  - Then the MARKER as call #41, then the mutations (putIfAbsent×11, startLoad, createIndex,
    putVectors).
  - Exactly one marker.

**Production orchestration:** PENDING. Nothing calls the guard, locks are not wired, and loads stay
serialized.

**Assumptions the agent stated, for review:**
- The graph part is optional, and an empty plan passes.
- Every vector document must belong to the load run.
- A same-run vector conflict refuses the whole plan. That is stricter than the loader.
- UNEXPECTED_RECORD is a guard-local rule.
- The guard does not retry.

**Risks the agent stated:**
- The reimplemented `prepare` and `classify` logic can drift from the originals.
- The guard holds ports that have mutators, because no read-only sub-traits exist.
- Evidence is fake-only.
- The check is advisory against concurrent loads until locks are wired.
- The D-2 rename of `runId` would affect the guard.

## 2. Orchestrator verification

**Working tree:**
- `git status` shows exactly ` M STORAGE.md`, the two new files, and record 016.
- `STORAGE.md`: 89 lines added, 0 deleted.

**Hashes**, in `gates/S3/s3-files.sha256`:
- `PreWriteGuard.scala` `0b382d0e…6da5`;
- `PreWriteGuardSpec.scala` `b0c0e8ba…84bc`;
- `STORAGE.md` `aaf0fcef…203b`.

**Orchestrator rerun:**
- Command: both format checks, then `storage/testOnly scholarchain.storage.replay.PreWriteGuardSpec`.
- Exit 0. 25 run, 25 succeeded. See `gates/S3/testOnly.log`.
