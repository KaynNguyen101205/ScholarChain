# Record 583: code-reviewer 5A-CR-ACC: APPROVE, acceptance propagation of researcher-resolution-v1 (order 581)

Stored by the orchestrator. Read-only review; the reviewer has no Bash, and the orchestrator verified the hashes earlier (records 562, 568, 573, 580).

## Verified

1. **Policy edit.** Only lines 7 and 749 differ from the DRAFT fixture (963 lines each). Mechanical proof is in the passing gate: the fixture and live hashes are asserted in hadoop and spark, the reference selftest requires `changed == [7, 749]`, and record 562 shows a `cmp`-equal reproduction.
2. **Both production sets are exactly {sha256:d537eacd…}**, in each reader's comparison form:
   - hadoop: `ResolutionAcceptance.scala:45-48`; `ResolutionPipeline.scala:833`; X-9 at `ResolutionRules.scala:541`; gate `ResolutionPublication.scala:721`; public entries 595/226;
   - spark: `ResolutionAcceptance.scala:43-49`; `ResolutionReader.scala:353`, `285-291`.
3. **No full DRAFT digest in main source.** The accepted digest is only in the two `ResolutionAcceptance.scala` files.
4. **ACC cannot be changed** by a flag, property, environment variable, configuration member or file.
5. **DRAFT refusal regressions** read hash-pinned fixtures and still bite (hadoop, spark and contractTests). The method of spark's negative controls was checked.
6. **The test-only sets** stay test-only and disjoint from Production.
7. **JOBS.md:** the five hadoop hunks are accurate and are ACC-only relative to the A17 snapshot.
8. **No behavior change** beyond the accepted bytes now passing X-9 / POLICY_NOT_ACCEPTED. The method of the reference's reverted-literal equivalence proof was checked.

## Findings (owner hadoop-engineer)

1. **MINOR (fix next).** No hadoop test exercises the accepted hash through a public entry point. Swapping the set passed at `ResolutionPipeline.scala:595` or `ResolutionPublication.scala:226` would go undetected. Fix: a ResolutionPipelineSpec case with `LivePolicy` asserting that X-9 is absent, and a ResolutionGateSpec case where an RRC naming d537eacd is not refused POLICY_NOT_ACCEPTED. Neither needs to assert a commit, so neither pins SD-13.
2. **NIT.** `JOBS.md:1647` (the J10/J11 header still pins cf75487f… "DRAFT, not effective") and `:1981` ("Production is empty") are covered only by the superseding paragraph at `:1989`. Re-pin them.
3. **NIT.** hadoop's main-class DRAFT-digest scan (`ResolutionAcceptanceSpec.scala:237-243`) has no positive control. Assert that the accepted hex appears in `ResolutionAcceptance$Production$.class`, as spark does.

## SYNTHETIC under Production

A pre-existing design gap, not a defect of this change. Policy §7.1 allows SYNTHETIC; X-8 refuses only mixed classes; F-17 constrains only the test-only set. The ACC change makes the gap reachable: `LocalResolutionRunner`'s default (the live file) over SYNTHETIC upstreams now commits under Production. Decide SD-13 before any downstream consumer reads resolution runs; until then, consumers must check `evidenceClass`.

**Next:** hadoop follow-up for finding 1 and NITs 2–3 (order 584), after the P5 gate releases sbt.
