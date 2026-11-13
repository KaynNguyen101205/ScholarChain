# Record 038: work order P8-S5 to storage-engineer (PB3 crash recovery and generation completeness)

Stored verbatim.

```text
WORK ORDER P8-S5 — Phase 8 local preparation P8-L1, storage-engineer, PB3 repair

Worktree / project root: /home/namkhanh/ScholarChain-phase08-embedding. Build variant: `storage`
(Scala 3) on `core` only; no dependency on rag, services, sparkAnalytics, entityResolution, core212
or any Scala 2.12 artifact. Write only modules/storage/** . No change to tests/adversarial/**
(test-engineer), modules/rag/**, build.sbt, project/*, modules/core or docs/**.

READ: docs/agent-runs/phase-08/p8-l1/036-human-order-pb3-pb4-and-plan.md (order and orchestrator
analysis), 037 and the test-engineer T3 outcome appended to it (the independent reproduction and
its observed failure), 032 section 4, modules/storage/EMBEDDING-LOCAL.md.

REPAIR (smallest sound change consistent with the existing design):
1. Define and enforce a generation-completeness invariant, documented in EMBEDDING-LOCAL.md:
   a generation may be selected only if its persisted contents (live.json and every live vector)
   match its intended manifest — the membership the committing run intended (the expected set of
   (logical chunk, vector key, content revision)), its fingerprint, and the expected membership for
   the switch. Record the intended manifest durably at commit (for example a membership digest and
   the committing run ID in generation.json, or an equivalent), and make `select` refuse a
   generation whose persisted live set does not match it (covers a crash between the live.json
   and generation.json writes too).
2. Recovery must not merge leftover chunks into a generation that can later be selected. When the
   target generation is not the selected one, the candidate's membership is exactly: this run's
   eligible input units, plus chunks live in the currently selected generation that are absent from
   this run's input (which must already be present in the target at the selected revision, as the
   F1 rule requires). Chunks in the target's persisted live.json that are in neither set are
   excluded from the candidate (not served; files kept on disk, nothing deleted), with a recorded
   event. When there is no selection, the membership is exactly this run's eligible input. The
   selected generation's own in-place update keeps the documented retention of absent units.
3. Preserve the prior valid selection whenever recovery, validation or the manifest check fails
   (typed block code, non-zero exit), and keep unrelated indexes byte-identical.
4. A resume of an interrupted run (same run ID, same input) must complete the switch with exactly
   that run's membership; a later successful rebuild must select with exactly its expected
   membership.

TESTS (module-local, modules/storage/src/test/**): a deterministic interruption at the commit/select
boundary (a package-private hook or an equivalent deterministic seam is acceptable if documented as
test-only; prefer reusing the injectable EventClock), restart with fresh store/queue instances, the
stale-chunk scenario (must not be served), interrupted-rebuild recovery, a successful subsequent
rebuild, crash between live.json and generation.json (select refused or rebuilt correctly), prior
selection preserved on failure, unrelated indexes unchanged, Runs A-D counts unchanged.
The independent T3 PB3 tests under tests/adversarial/embedding must pass after your repair; do not
edit them. If you believe one of them asserts something the contract should not say, report it.

GATE (worktree root, JDK 17, one sbt process at a time; you are the only agent running sbt now):
  sbt -java-home /usr/lib/jvm/java-17-openjdk-amd64 fmt
  sbt -java-home /usr/lib/jvm/java-17-openjdk-amd64 storage/test
  sbt -java-home /usr/lib/jvm/java-17-openjdk-amd64 "rag/testOnly scholarchain.adversarial.embedding.*"
Do NOT run `sbt check` (the orchestrator runs one integrated check after the rag repair). Outputs
under target/p8l1-gates/S5/. If the SubagentStop hook reports a stale marker, quote it; do not work
around it.

No AWS, network, credentials, data acquisition or spending. Do not touch other checkouts. Do not
commit or push. Never hand-edit the generated test marker. A denied operation is never retried
through another tool.

REPORT: the repository report contract plus the invariant as implemented (file:line), every
changed file, new tests, exact per-suite counts, and the T3 PB3 tests' before/after status.
```

## Outcome (orchestrator verification; report text is model output)

STATUS COMPLETE. Modified `LocalGenerationStore.scala`, `EmbeddingIngestion.scala`,
`EMBEDDING-LOCAL.md` (new section "Generation-completeness invariant (PB3)"); new
`GenerationCompletenessSpec.scala` (11 tests). Invariant: commit records an intended
`GenerationManifest(committedByRunId, fingerprintId, liveCount, membershipDigest)` in
generation.json (schema `p8l1-local-generation-v2`); `select(id, runId, expected)` refuses with
`manifest-mismatch:` unless a manifest exists, matches the fingerprint, live.json's count and digest,
equals the intended manifest, and every live vector validates. Recovery: a non-selected target's
candidate is exactly this run's eligible input plus selected-generation chunks absent from the input
(taken from the target at the selected revision); other leftovers are excluded with a
`leftover-excluded` event, files kept. Selected generation's own update keeps documented retention;
`Unchanged` also requires the manifest to hold. The EventClock boundary between commit and select is
preserved.
Gate logs re-read by the orchestrator: baseline before repair
`rag/testOnly ...Pb3CommitSelectCrashSpec` succeeded 3, failed 2; `storage/test` succeeded 75,
failed 0; `rag/testOnly scholarchain.adversarial.embedding.*` succeeded 164, failed 0 (both PB3
claims FAILED -> PASSED). `sbt check` not run (by order). Archived under `gates/S5/`.
Risks recorded: generation.json bytes differ from earlier evidence (counts unchanged); a v1
generation.json without a manifest is refused by select until recommitted (clean state required for
replay); the query path does not check the manifest; the real S3 Vectors adapter needs an
equivalent manifest-checked selection.
