# 4E delta check 2: code-reviewer (verbatim report, APPROVE) (stored verbatim by the orchestrator)

Extracted byte-exact from the agent's SubagentHandback report.

````text
STATUS: COMPLETE
OWNER: code-reviewer
WORK ORDER: Short read-only delta check of 14-design-addendum-1.md part 2 (A-10 to A-16) and the three in-place corrections to 15-implementation-work-order.md. Build variants: shared `modules/core` (`core` Scala 3, `core212` Scala 2.12) and `modules/hadoop` (Scala 3 against `core`).
FILES CREATED: none
FILES MODIFIED: none
COMMANDS RUN: none (Read, Grep, Glob only)
TEST RESULTS: none run
VALIDATION RESULTS: All seven findings from 16 are fixed.
- **Finding 1, closed list (A-10).** 15:43 now cites it. The named anchors are right: `IdentifierGateRequired` is at PublicationGate.scala:49, and `object ConfigBounds` is at ConfigProblem.scala:74, next to `MaxCandidatesPerMention` at :83.
  - The list covers 12 §6 and 14 A-3, and `domain/README.md` exists.
  - The new environment variable needs no extra file, because `EnvironmentTable.rows` is derived from `ConfigFields.all` (ConfigFields.scala:785-790).
  - ConfigReference is derived the same way, and ConfigDefaultsSpec, which checks it (:236, :254-255), is on the list.
- **Finding 2, build variants (A-11).** 15:12 now matches CLAUDE.md: only step 2a is shared `core`/`core212` source, and steps 2b and 6 are Scala 3 test code against `core`, plus Python.
- **Finding 3 (A-12).** Link lines are now in the projection, with a new explicit bound, `maxLinkLineBytes`.
- **Finding 4 (A-13).** The residual risk is recorded as R-14 and as an RR entry.
- **Finding 5 (A-14).** The four link cases are added, and 15:62 cites them.
- **Finding 6 (A-15).** The wording is corrected, and the total of 6 is unchanged.
- **Finding 7 (A-16).** The mention-count check is now an unconditional INTEGRITY check, based on JOBS.md:37 and :505.
- **Order constraints.** These still hold: 15 is not authorized, nothing is recorded as approved, G1 and G2 stay open, and there is no external-review content.
ASSUMPTIONS: none
RISKS: See finding 1.
MANUAL ACTION REQUIRED: none from me
BLOCKED-ON OWNER: none
BLOCKED-ON EVIDENCE: none
NEXT GATE: The human decides D1, D4 and P1-P4, then factory-engineer prepares the D1 path refinement (step 0).

VERDICT: APPROVE

FINDINGS

1. LOW. 14 A-10, Core (step 2a).
Evidence: The closed list does not name `modules/core/src/test/scala/scholarchain/config/ConfigLoaderSpec.scala`. That spec is certain to break, because it hard-codes `requiredPaths` (:17, used at :140, :154 and :589) and `assertResult(46)(cfg.flatten.size)` (:48). It is also the natural place for the new field's range case, in the `bounds` table at :376-400. The catch-all at 14:121 does cover it, but only through the deviation-and-acceptance path.
Fix: Name ConfigLoaderSpec.scala explicitly in A-10 (requiredPaths, the count of 46 at :48, and one new `bounds` row). This does not block approval.

2. LOW, informational. 14 A-12.
Evidence: `maxLinkLineBytes` is set to 512 B. That is tight for a staged link line, which carries a 69-character mc1 ID, a 69-character cbk1 ID, leftId, family, level and provenance with two SourceRefs. If a line exceeds it, the run fails explicitly as BOUND_EXCEEDED rather than truncating, so this is not a defect.
Fix: Have hadoop-engineer measure the real staged link line size at step 5, and add `maxLinkLineBytes` to the 12 §6 and §5.3 tables.

Relevant files:
/home/namkhanh/ScholarChain/docs/agent-runs/phase-04/next-slice-4e/14-design-addendum-1.md
/home/namkhanh/ScholarChain/docs/agent-runs/phase-04/next-slice-4e/15-implementation-work-order.md
/home/namkhanh/ScholarChain/modules/core/src/test/scala/scholarchain/config/ConfigLoaderSpec.scala
````
