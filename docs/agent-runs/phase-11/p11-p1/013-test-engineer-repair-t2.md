# Record 013: test-engineer repair P11-P1-T2 for CR-1 findings (stored by the orchestrator)

Author of the report: test-engineer. Stored by the orchestrator, 2026-11-13. Human acceptance is not
recorded here.

## 1. Dispatch

- Work order text, verbatim: `logs/013-t2-dispatch.md` (SHA-256 `b59c2d31…d348`). The T1 and T1a
  texts are now archived verbatim in `logs/010-dispatch-texts.md` (CR-1 F-5).
- Routed findings: F-1, F-2, F-4, F-7, and the spec-comment and report parts of F-3 and F-6. Allowed
  paths: the three P11 specs, the expected-value JSON (citation only), `tests/target/p11-p1/**`.
- Record numbering: record 012's routing table named 016 for map revision 2. The records are numbered
  in the order they are written instead: 013 this report, 014 verification, 015 map revision 2, 016
  CR-2 review, 017 handoff.

## 2. Report

Full text: `logs/013-test-engineer-report-t2.md` (SHA-256
`8e5105b40919d963cfa05f8867548b4ab0a9dc8450d71228c78740036f4f6325`), section "T2 repair" (line
178 onward); the T1 and T1a sections precede it unchanged. STATUS COMPLETE.

| Finding | Change reported (verified in record 014) |
|---|---|
| F-1 | `P11IdentityAdversarialSpec`: every non-ASCII literal now a `\uXXXX` escape (the file is pure ASCII); new premise assertions: the confusable differs from the Latin name at exactly indices {0,2,4,9,11} by U+0410/U+0435/U+0435/U+0430/U+043E with script CYRILLIC, all other letters LATIN; NFC = `José Müller`, NFD = `José Müller`, different UTF-8 bytes. Header comment corrected. Agent's note: the Write tool had decoded its `\u` escapes on save, which caused the original defect. |
| F-2 | `P11GraphFixtureAdversarialSpec`: `RunIdPaths` per output (works: `provenance.runId`, `authors[*].provenance.runId`; mentions, teams, authorships, pairs: `provenance.runId`), citing `SourceRecords.scala:10,26,257-259`, `JOBS.md:1534`, `JOBS.md:1400`. `maskedProblems` now also requires the RunId only as a whole value at allowed paths, every allowed path to hold the RunId, and text-occurrence count = allowed-value count. New test "P11-E06 negative control: a RunId copied into a non-provenance mentions field is reported". |
| F-4 | B03 negative-control test gains two corruptions through `exportProblems`: authorship with non-null `researcherId` ("authorship researcherId is not null"); pairs line with `schemaVersion` `coauthor-edge-v1` ("pairs holds a coauthor-edge-v1 line"). |
| F-7 | Citations corrected: `JOBS.md:1432`, `JOBS.md:1436`, `blocking-key-v1.md:33`, JSON `README:74`. |
| F-3 | `P11GraphFixtureRecordContractSpec.scala:22-26` cites `AdversarialContractSpec.scala:33-83`, `IndependentIdVectorSpec.scala:166`, `PairOrderSpec.scala:77`; `RuleContractSpec.scala:82-169` for edge window and representative works. |
| F-6 | Report states the B03 export is regenerated per run in a fresh UUID directory with new RunIds, uncommitted, removed by `sbt clean`; not a kept fixture. |

## 3. Raw gate logs (copies)

| Step | Command (`sbt -batch -java-home /usr/lib/jvm/java-17-openjdk-amd64 …`) | Exit | Log | SHA-256 |
|---|---|---|---|---|
| T2-20 | `hadoop/Test/scalafmtCheck contractTests/Test/scalafmtCheck` | 0 | `logs/013-t2-20-scalafmtCheck.log` | `b808fce4…ad45` |
| T2-21 | `"hadoop/testOnly …HadoopTestWiringSpec …P11GraphFixtureAdversarialSpec …P11IdentityAdversarialSpec"` | 0 | `logs/013-t2-21-hadoop-testOnly.log` | `3cc81e0b…a342` |
| T2-22 | `"contractTests/testOnly scholarchain.contracts.P11GraphFixtureRecordContractSpec"` | 0 | `logs/013-t2-22-contract-testOnly.log` | `e2aef8f4…98cc` |
| T2-23 | `check` | 0 | `logs/013-t2-23-check.log` | `42db9f54b39205d5cb28c94a1a28a0513b36026cddc5a01bf6a85fca95db335d` |
