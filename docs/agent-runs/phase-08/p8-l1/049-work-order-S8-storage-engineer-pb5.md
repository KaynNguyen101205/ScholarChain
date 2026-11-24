# Record 049: work order P8-S8 to storage-engineer (PB5 identity-aware carried chunks)

Stored verbatim.

```text
WORK ORDER P8-S8 — Phase 8 local preparation P8-L1, storage-engineer, PB5 repair

Worktree / project root: /home/namkhanh/ScholarChain-phase08-embedding. Build variant: `storage`
(Scala 3) on `core` only; no dependency on rag, services, sparkAnalytics, entityResolution, core212
or any Scala 2.12 artifact. Write only modules/storage/** . No change to tests/adversarial/**,
modules/rag/**, build.sbt, project/*, modules/core or docs/**.

READ: docs/agent-runs/phase-08/p8-l1/047-human-order-pb5-and-plan.md (order and code analysis),
048 and its Outcome (independent PB5 reproduction and its observed failure), 043 (PB5 as recorded),
modules/storage/EMBEDDING-LOCAL.md.

REPAIR
1. First show, from the actual key construction (VectorKey.derive / core StableIds.chunkId) and the
   reproduction's records, that the vector key distinguishes the conflicting records (same logical
   chunk and content revision, different documentType). If it does not, stop and report.
2. Require the correct vector identity as well as text compatibility when a chunk is accepted as
   carried into a switch: a chunk absent from this run's input may be carried only if the
   target holds it at the selected generation's vector key (which implies the same revision);
   otherwise the switch is blocked (typed code, previous selection unchanged, exit 2). Inspect the
   reuse path, the "already current" check, the carried-chunk path for both the non-selected target
   and the selected generation's in-place update, coverage, validation and select, and state for
   each whether it is identity-aware after your change.
3. Preserve: PB3 manifest-membership and fingerprint validation; the previous valid selection on
   failure; unrelated indexes; no deletion of historical generations; Runs A-D semantics. Do not
   address PB1 (same-identity metadata-only changes) or PB2.
4. Update EMBEDDING-LOCAL.md: PB5 resolved locally (state the rule and its limits), keep PB1 and PB2
   unchanged, and fix the two P8-CR7 INFO wording notes in the resume description (record 043:
   "another generation" not "newer"; branch 2 states that this run's units replace the target's
   entries and that a validation-failed block is possible).

TESTS (module-local): the PB5 scenario (blocked or identity-correct outcome as you implement, with
exact keys and documentType), a positive switch where carried chunks match by key, the PB1 control
unchanged, PB3 tests unchanged and passing.
The independent T4 PB5 test must pass after your repair; do not edit it. If you believe it asserts
something the contract should not say, report it.

GATE (worktree root, JDK 17, one sbt process at a time; you are the only agent running sbt):
  sbt -java-home /usr/lib/jvm/java-17-openjdk-amd64 fmt
  sbt -java-home /usr/lib/jvm/java-17-openjdk-amd64 storage/test
  sbt -java-home /usr/lib/jvm/java-17-openjdk-amd64 "rag/testOnly scholarchain.adversarial.embedding.*"
Do NOT run `sbt check`. Outputs under target/p8l1-gates/S8/. Quote any SubagentStop stale-marker
message; do not work around it.

No AWS, network, credentials, data acquisition or spending. Do not touch other checkouts or /tmp.
Do not commit or push. Never hand-edit the generated test marker. A denied operation is never
retried through another tool.

REPORT: the repository report contract plus the key-distinguishes evidence, the rule as implemented
(file:line), per-path identity-awareness, changed files, new tests, exact per-suite counts, and the
T4 PB5 test's before/after status.
```

## Outcome (orchestrator verification; report text is model output)

STATUS COMPLETE. Key evidence: `VectorKey.derive` -> core `StableIds.chunkId(logicalDocumentId,
logicalIndex.name, documentType, Some(ordinal), contentRevision)`, length-prefixed preimage; the T4
records give `chk1:f9f5e501...` (documentType `researcher-profile`) and `chk1:ee5723dd...`
(`researcher-profile-pb5-alt`), pinned by CarriedIdentitySpec "PB5 key evidence"; sourcePointer does not
change the key. Rule: `coverageProblems` now also blocks (`incomplete-relative-to-selected`, exit 2,
previous selection and committed live sets unchanged) when a chunk absent from the input is carried
under a vector key different from the selected generation's. Per-path identity: reuse and
already-current (already by key), carried for non-selected target (new), in-place update (by
construction), coverage (new), validation (by key), select (PB3 manifest digest covers keys).
Changed: `EmbeddingIngestion.scala`, `EMBEDDING-LOCAL.md` (PB5 "resolved locally"; PB1/PB2 text
unchanged; P8-CR7 INFO notes fixed); new `CarriedIdentitySpec.scala` (7). Gate logs re-read: before
repair `Pb5CarriedIdentitySpec` failed (1 of 4); `storage/test` 82/82; adversarial 168/168
(Pb5CarriedIdentitySpec 4/4 via the blocked branch; PB1 control unchanged; PB3 suites pass). `sbt
check` not run (by order). A guard text-match denial on a grep containing a key-like identifier was
not retried. Archived under `gates/S8/`.
