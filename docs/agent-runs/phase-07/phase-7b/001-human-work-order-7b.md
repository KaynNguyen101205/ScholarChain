# Record 001: human work order, Phase 7B (stored verbatim)

Received 2026-11-13 by the orchestrator in `/home/namkhanh/ScholarChain-phase07-storage`.
Stored as received; the orchestrator authored none of the text below.

```text
SCHOLARCHAIN PHASE 7B — INDEPENDENT LOCAL FOLLOW-UPS

Execute the independent local work below while Phase 6/8 contracts
remain pending. Do not stop after producing a plan.

ACCEPTED BASELINE

- Worktree: ~/ScholarChain-phase07-storage
- Branch: phase-07-storage-local
- Accepted Phase 7A commit:
  e0fb89f71a22ee55f487a171bea2d64b4f332aff
- Acceptance: phase-7a record 031.
- Accepted gate: B2 check, 6,810 tests including 347 storage tests.
- Full Phase 7 remains OPEN.
- D-1 through D-6 remain unapproved.
- Record 029 has not yet been reviewed.

Verify the actual root, branch, HEAD, index, and working tree first.
If HEAD or existing changes differ from the expected checkpoint,
identify their provenance without resetting, overwriting, or staging them.

Preserve the accepted commit and all archived Phase 7A evidence.
Create new records under:
docs/agent-runs/phase-07/phase-7b/

Read applicable ownership instructions and the exact findings in
records 022, 025, 028, and 029 before implementation.

AUTHORIZED SCOPE

Local implementation, deterministic fixtures, independent tests,
documentation, and read-only public documentation lookup only.

No AWS execution, credential discovery, paid providers, new dataset
acquisition, merge, rebase, push, or edits/builds in ~/ScholarChain.
The USD 25 project ceiling is not spending authorization.

Use the orchestrator and existing specialist roles:
- storage-engineer: modules/storage/**, including module-local tests/docs;
- test-engineer: independent tests under tests/**;
- build-engineer: build changes only if genuinely necessary;
- code-reviewer: read-only review.

Do not modify core contracts, constitutional files, or another phase's
checkout. Do not implement a pending cross-phase decision implicitly.

WORK ITEM 1 — N4: SESSION TTL VERSUS RETRY WINDOW

Have storage-engineer inspect the actual expiry and retry configuration.

Implement the existing finding's construction-time validation using
the current contract and units. Account explicitly for the retry
deadline and existing backoff/attempt bounds.

Test valid and invalid boundaries using an injected clock where
appropriate. Keep the accepted QuerySession TTL policy and the
retention of evidence/audit records unchanged.

If resolving the finding requires a new shared contract or policy
decision, name that dependency precisely and continue other items.

WORK ITEM 2 — R3-6: INDEPENDENT NEPTUNE TYPE ORACLE

Have test-engineer extend the independent CSV oracle to validate the
property types required by the current selected Neptune load format.

Use independently written expected values/types and current official
format documentation. Do not generate the expected schema through
the production serializer under test.

Check the relevant identifiers, endpoints, numeric/year properties,
and evidence/provenance fields according to the actual file format.
Preserve the intentional CRLF contract.

If the oracle exposes a production defect, storage-engineer repairs it.
Do not weaken tests to match incorrect output.

WORK ITEM 3 — REMAINING INDEPENDENT FINDINGS

Extract the exact wording and closure conditions of R3-7 and R3-8.
Also inspect N2 and N3 against the current implementation.

Classify each item:
A. independent local repair;
B. contract/owner decision required;
C. AWS-only behavior requiring later verification.

Complete category A items within existing ownership and accepted
semantics. Do not choose D-1–D-6 to make an item appear resolved.

For N3, exercise running/succeeded/failed load-job recovery locally
if the existing ports support it. Avoid duplicate resubmission where
the current contract permits checking an existing job.

Do not add a competing job-identity contract.
If the necessary service behavior is not locally provable, retain it
as an explicit AWS verification requirement. A fake's result is not
evidence of Neptune's real behavior.

WORK ITEM 4 — REVIEW THE UNREVIEWED PROPOSALS

Have code-reviewer review record 029 together with record 026 and
the implemented Phase 7A contracts.

Check particularly:
- producer run versus loader run and pinned evidence lineage;
- the assumption that shared nodes have policy-independent identity
  and attributes;
- snapshot isolation and replay without duplicate edge weights;
- vector key/model/index version compatibility;
- serving-run filtering;
- actual index-mode APIs versus bucket defaults;
- canonical adapter ownership and Phase 8 consumption.

Archive the read-only verdict. Produce a successor proposal or
addendum if needed; preserve original records.

Do not turn reviewer approval into human approval, owner adoption,
or authorization to implement the proposals.

WORK ITEM 5 — UPSTREAM VALIDATION HANDOFF

Using the existing storage input contracts and fixtures, prepare a
small consumer-facing package with:
- exact current input/schema references;
- a valid synthetic example;
- relevant malformed-input examples;
- precise existing validation/test commands;
- expected acceptance or rejection;
- upstream fields still missing;
- required producer owner and revision.

Reuse existing validators and tests instead of creating a second
schema implementation or an unnecessary new CLI.

Mark which checks are ready now and which need accepted Phase 6/8
contracts. Do not label proposals as published cross-phase contracts.

VALIDATION AND REVIEW

During repairs run focused affected tests.
After source, resources, tests, and build files stabilize, run the
required full check once with the pinned JDK, for example:

sbt -java-home /usr/lib/jvm/java-17-openjdk-amd64 check

Use the actual repository commands and record outputs honestly.
Do not repeat full successful checks without a relevant change or
unresolved concern. Documentation-only changes do not independently
require a full code test rerun.

Obtain independent test evidence and code-reviewer review of the
final Phase 7B delta. Route repairs to the correct owner.

DELIVERABLE

Return:
- baseline and changed-file inventory;
- each finding: fixed, still pending, or AWS-only, with evidence;
- test commands, exit codes, and counts;
- reviewer verdict;
- the Phase 6/8 validation handoff;
- decisions still needed, with exact proposed wording;
- proposed Phase 7B commit scope.

Keep synthetic results and future AWS checks separate.
Do not claim real integration or full Phase 7 completion.

Do not stage, commit, or write human acceptance.
Prepare a reviewable local Phase 7B package for the next acceptance gate.
```
