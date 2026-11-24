# Record 007: work orders P9-B1 (build wiring) and P9-R1 (runtime slice)

Author: orchestrator, 2026-11-13. Evidence only. Not an acceptance.

## 1. P9-B1, build-engineer: wire `tests/adversarial/rag-runtime` into `rag` Test

Reason: the human's continuation message asks for test-engineer use and says to "route build wiring
changes to their owner". The choice in record 003 IR-B-1 therefore goes to the P9-B1 + P9-T1 path
(record 006 §6).

Order (summary): edit only the `rag` block of `build.sbt`, following the `hadoop` adversarial-test
pattern. No dependency, version, alias, `markTestRun` or `requiredTestProjects` change. Create no
directory under `tests/`. Validate with `scalafmtSbtCheck` and `show rag/Test/unmanaged{Source,Resource}Directories`.
Do not run `sbt check` yet.

Report (build-engineer, STATUS COMPLETE):
- Command `sbt -java-home /usr/lib/jvm/java-17-openjdk-amd64 scalafmtSbtCheck "show rag/Test/unmanagedSourceDirectories" "show rag/Test/unmanagedResourceDirectories"`
  exited 0. Both settings include `tests/adversarial/rag-runtime/src/test/{scala,resources}`.
- Diff (re-observed by the orchestrator with `git diff -- build.sbt`): `build.sbt | 11 ++++++++++-`.
  `.settings(scala3Project, testedProject)` became a multi-line `.settings(...)` with the two
  `+=` roots and a two-line comment. `build.sbt` SHA-256 after the edit:
  `b67bea75a29b4ed8389999db77c7aa310b129501dd9a0b470242212f943cca49`.
- Risk carried forward: Phase 8 (uncommitted) rewrites the same `rag` `.settings(...)` line for
  `tests/adversarial/embedding`, so a merge needs manual reconciliation listing both roots.
- Module graph and version ledger are unchanged. `rag` stays Scala 3, with no 2.12 exposure.

## 2. P9-R1, rag-engineer: runtime slice (issued 2026-11-13)

Order (summary of the issued text; it implements record 004 §4 Step 2 with these clarifications):
- Write scope is exactly as in record 004 §4. It never writes `scholarchain.rag.embedding`,
  `prompts/embedding`, `tests/**`, `docs/**`, the build or core.
- Oracle rule: record 002 rev 7 (SHA-256 `0629dbf0…47ec9`, full value in record 006) is encoded as
  literals. An implementation-revealed defect is reported as `ORACLE-DEFECT-n`, with the test marked
  pending. The oracle is never altered.
- Stages: QueryPlanner, ResearcherResolver, metric/path/community ports with SYNTHETIC_FIXTURE
  stores (RUN-OLD and WALL traps present), the `SemanticContextSource` consumer port (IR-P8-1) with a
  fake only, EvidenceBuilder (64-item bound; synthetic provenance visible in producer/sourceUri),
  the offline AnswerSynthesis fake with an injection hook and N = 2 malformed-output retries,
  ClaimVerification per §8, the local `p9-query-audit-v1` audit, and typed §9 failures.
- The synthesis prompt quotes Phase 8's "Rules for the consumer" with attribution to
  `/home/namkhanh/ScholarChain-phase08-embedding/prompts/embedding/semantic-context-v1.md` lines
  41-56, SHA-256 `219082533a38ead8ed1b99a9ef302509b615348d253364f0384f0d91ec5acbbc` (observed
  10:24), UNCOMMITTED and NOT ACCEPTED. No Phase 8 code is read or copied.
- Replay: `rag/runMain scholarchain.rag.runtime.FixtureTraceMain --question <ID> [--inject <case>] --out <dir under target/>`,
  plus a case → host-question table.
- Gate: `fmt`; `rag/test`; RQ1-F and RQ1-F `--inject INJ-1`, each run twice in fresh processes
  with a deterministic-field diff; then `sbt check` with per-project counts. Logs go under
  `target/p9l1-gates/R1/`.

The report will be summarized in a successor record.
