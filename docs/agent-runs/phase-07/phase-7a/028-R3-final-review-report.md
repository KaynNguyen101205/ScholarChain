# Record 028: R3 final code-reviewer verdict (parts 1 and 2)

Reviewer: code-reviewer (same instance as R1-R3 part 1; read-only). Part 1 is record 025.

**FINAL R3 VERDICT: APPROVE** for local Phase 7A acceptance. AWS RESULTS: NOT RUN; storage results are
LOCAL FIXTURE RESULTS.

## Delta 3: B2 (F9) — closed

`build.sbt:250` = `Seq(core, core212, hadoop, sparkAnalytics, storage, contractTests)`, original five
entries kept in order; `gates/B2/build.sbt.diff` = B1 block (192-204) + this line; no dependency, Scala
version or other setting changed. `markTestRun` (`build.sbt:335-350`) passes the list to
`TestGate.problems` (`project/BuildGates.scala:80-89`), which reports a required project with no outcome
or zero executed tests (`:85-87`); failed-result reporting (`:81-84`) and marker writing unchanged.
`storage` still `.dependsOn(core)` (`build.sbt:194`); `check.log:13,16` boundary clean; `check.exit` 0,
`scalafmtSbtCheck.exit` 0; counts `check.log:41787-41795` sum 6,810; `Total time: 501 s` (`:41796`).

## Delta 4: record 026

R3-1 to R3-5 corrected accurately (D-1 harness convention and `ContentOracleAdversarialSpec:451-452,572,733`;
pointer limits; D-2's three `runId` meanings at the cited lines; D-6 counts 9/5/13/23; D-3 `firstLoadRunId`
withdrawn; identical-row no-op stated as unverified; D-4 `$in` counting unverified). Record-003 facts quoted
correctly. D-3 and D-4 are coherent with each other and the current ledger (FAILED → LOADING recovery;
publisher reruns LOADING stages), except R3-7; the overlap guard is new work, as D-3's Impact states.

## Findings (none blocks local Phase 7A acceptance)

| # | Severity | Where | Owner | Blocks local 7A |
|---|---|---|---|---|
| R3-6 | Low | `ContentOracleAdversarialSpec.scala:720`: CSV oracle does not check property types (from part 1) | test-engineer | No |
| R3-7 | Medium (proposal) | Record 026 D-3 escape route "new policy or window → new `ce1`": only relationship IDs (`ce1`, `ge1`) include policy; node IDs (Researcher `orcid:`/`scr1:`, Work `dblp:…`, AuthorMention `mnt1:`, DatasetSnapshot `dss1:`, TextChunk `chk1:`) do not, every node carries `runId` (`LoadFiles.scala:376-381, 487, 540`) and loads never update — a second run under a new policy is Rejected on every shared node. Vectors' new-index-version route works. | orchestrator, before human review | No |
| R3-8 | Low (proposal) | Record 026 D-1 publisher plan-run check: `StageLoader` (`CrossStore.scala:16-19`) exposes only `store` and `loadAndVerify()`; the check needs `StageLoader` to expose its run | orchestrator | No |

Reviewer contract: COMMANDS RUN none; did not recompute hashes; assumes `gates/B2/check.log` corresponds to the
current `build.sbt` (record 027). NEXT GATE: human acceptance of the local Phase 7A slice; no commit or push before.

## Orchestrator check of R3-7 and R3-8

`StableIds.workId(source, sourceRecordId)` (`StableIds.scala:50`) and `researcherIdFromAnchor(anchor)` (`:110`)
take no policy or window; `StageLoader` (`CrossStore.scala:16-19`) has only `store` and `loadAndVerify()`.
Both findings confirmed; addressed in record 029.
