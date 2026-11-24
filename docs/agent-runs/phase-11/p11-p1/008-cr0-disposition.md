# Record 008: disposition of CR-0 findings (record 007)

Author: orchestrator, 2026-11-13. All nine findings were minor and concerned orchestrator-owned
records. Each was applied in place; the pre-fix texts are kept as
`logs/002-rev1.snapshot.md` (SHA-256 `a5cb942fa77884b7ec680451066c5852269886549b436f835583da707705c2d7`)
and `logs/005-rev1.snapshot.md` (SHA-256 `6c498125948ba7d36c501c610eecddab001cb9d337e3f396e201293d71b37bb7`).
Record 002 is now revision 1a and record 005 revision 1a. Records 001, 003, 004 and 006 are
unchanged by this disposition.

| Finding | Applied change |
|---|---|
| F-1 | 002: B10 (record part), B19 and D01 marked EXISTING with `RuleContractSpec.scala:82-169,545-572`, `PairOrderSpec.scala:77`, `ValidationSpec.scala:1365`; summary states they are not P1 coverage. 005 §5: the record-contract spec no longer re-asserts these rules; they are cited instead. |
| F-2 | 002: D01 states it cannot detect a dangling evidence ID; CL-4 moved to D08 (BLOCKED D-P9); D02 limited to CL-1/CL-2. |
| F-3 | 002 A02: W-1 restated (line 168 asserts; the two other cases and the `:209` test do not). |
| F-4 | 002 A07: INV:6 removed; A07 labeled an artifact well-formedness check, not value correctness; B19 records the unconstrained invariants as a contract observation. |
| F-5 | 002 C03: provenance citation corrected to README:668. |
| F-6 | 002 A07 and 005 §5: P11-A07 must load `g1-expected.independent.json`, build and validate every row, and check that the artifact equals the record 003 values. |
| F-7 | 005 §5 P11-A04: positive control added (byte-identical and NFD-equivalent names give equal normalized names and blocking keys). |
| F-8 | 005 §5 gate: the repository-wide `fmt` alias replaced by `hadoop/Test/scalafmt contractTests/Test/scalafmt`; any formatting problem in a non-owned file is reported, not fixed. Task keys verified to exist by running the check-only variants: `sbt -batch -java-home /usr/lib/jvm/java-17-openjdk-amd64 "hadoop/Test/scalafmtCheck" "contractTests/Test/scalafmtCheck"`, exit 0, no file changed. |
| F-9 | 002 A09 and B09: P11:3 removed; cited README:1134,1161 and README:1276 instead. |

Record 005 also renumbers the downstream records for the worktree session: 009 checkpoint, 010
test-engineer report, 011 orchestrator verification, 012 code-reviewer report.

A fresh review of these edits was not requested: they narrow claims and remove duplicated coverage,
and the next gate (review of the `tests/**` diff, record 012) rereads records 002-005 in full.
