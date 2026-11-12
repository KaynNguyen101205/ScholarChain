# Record 480: entity-resolution-engineer 5A-ER-C16 — re-consult on domain order 469 (record 476): CONCUR

Stored by the orchestrator. Order `478`. Check-only; no file written; no sbt.

**Summary:** exactly the model-level T-9 clause removed; the (ao), byte-identical-candidate and relabelled Q-3 tests match the A17b/A17c text; nothing for domain to change before the combined review (one cosmetic header-length nit).

## Owner report (verbatim)

STATUS: COMPLETE (consult verdict: CONCUR. Domain has nothing to change before the combined review.)
OWNER: entity-resolution-engineer
WORK ORDER: 5A-ER-C16, /home/namkhanh/ScholarChain/docs/agent-runs/phase-05/phase-5a/478-er-consult-core-a17b-order.txt. This is a check-only re-consult on domain order 469 (record 476). It touches modules/core shared source, which builds in two variants: core (Scala 3) and core212 (Scala 2.12), and both must compile and pass. I did not run sbt and wrote nothing. Policy is the A17c DRAFT, e59ddbe534cea75292c4525b1b3f8c5938a6072b8b9e57321fe4f1809a60f45d.

## Summary
All three items in record 467 §3 are carried out exactly as asked, and against the A17b/A17c text nothing else changes. Every hash I checked matches the order and record 476:
- policy e59ddbe5…f45d
- ResolutionInvariants 2839f600…
- ResolutionA17Spec d605f27c…
- unchanged files: ResolutionRules 4c16c542…, ResolutionModel 65636e58…, ResolutionComputationSpec 96fd77b0…, ResolutionInvariantScopeSpec 13fc6d62…

## (1) ResolutionInvariants 2839f600…: only the model-level T-9 clause is removed
I compared the stored cumulative diffs 465-core-a17.diff and 476-core-a17b.diff section by section.
- **ResolutionInvariants section.** It differs in exactly three places:
  - The conjunct `model.researchers.forall(_.groupProblem.isEmpty) &&` is removed.
  - Its 2-line comment ("Record 380 choice 2 is also checked on the recomputed minted components…") is removed.
  - One sentence is added to the existing T-9 scope comment (:708-710): "Its read set is not widened (A17b, record 467): a minted component whose ID no written row carries … is no input of T-9 either."
  - `val t9 =` now sits on its own line, which is formatting only.
- **T-9 check.** The per-written-researcher check (:749-765) is byte-for-byte the same as in 465. It does `writtenResearchers.forall`, uses `recomputedAnchor` (zero groups gives None, one gives that ID, two or more gives no researcher), compares the rows, and checks each decision's `rightId`.
- **Comment against the policy.** The new comment matches §7.4 T-9 at :486. The Scope paragraph says "its read set is not widened". The "Two or more groups" paragraph says that when no written row carries that researcher's ID, T-9 has no input for that component.
- **Producer refusal.** The refusal at :173 (`groupProblem` gives Left) is unchanged.
- **Other files.** The ResolutionRules, ResolutionComputationSpec and ResolutionInvariantScopeSpec sections are identical between the two diffs. So T-1, T-6, T-7, T-8, T-10, T-12 to T-14, X-3/X-4 and R-2 `authorshipsSafe` are exactly as I confirmed in record 467.

## (2) ResolutionA17Spec d605f27c…, the (ao) S4 test (:165-183): matches the A17b text
- **Kept unchanged.** The pre-computation assertions are still there: S4 with an empty listing, [X-9] while DRAFT, and `researchers.size == 1 && groupProblem.isDefined`.
- **New assertions on `written(m)`:**
  - `w.membership.forall(_.researcherId.isEmpty)`. This is the policy's "when no written row carries that ID, as with the producers of `modules/core`" at :739 (ao).
  - The listing is `[X-10]`, which is the policy's "[X-10] once accepted", since the spec's default `accepted` is `Set(Policy)`.
  - `failedInvariants` does not contain T-9 ("T-9 has no input").
  - `failedInvariants` contains T-1 ("the minted component is the member set of no researcher").
- **No exact set is pinned.** This agrees with "no exact failing set stated for that output" (:739, :486).
- **Negative control.** In record 476 the owner put the clause back temporarily, and this test failed on "T-9". So the test does detect the clause.
- **g/h/null variant (:185-199).** It is unchanged and still asserts that T-9 fails when written rows carry the ID, as :739 says ("whatever `anchorGroupId` they carry").

## (3) Byte-identical-candidate regression (:116-127): matches (an) and X-3
- The test appends a second `candidate(d1o1)`, the same value with the same candidate ID, and asserts that the record cites that ID.
- It asserts S4, the listing [X-3, X-4], and counts X-3 → 1 and X-4 → 2.
- This matches §11 X-3 at :683: "counted as the published candidate lines that PC reads … two or more byte-identical candidates, which carry one candidate ID, count as two or more and neither is cited". It also matches the (an) sentence at :739: "With the two candidates byte-identical … the listing is the same".
- It does not also assert the DRAFT listing [X-3, X-4, X-9]. The order does not ask for that, and the X-9 path is already covered by the (an) test at :98.

## (4) The relabelled Q-3 tests (:38-78): correct
- The titles are now "Q-3, resolution run (R10)" and "… control", and the section header and scaladoc are renamed the same way. The scaladoc now says the (am) input is the decision run's and J10's rule is `hadoop-engineer`'s.
- What the tests assert is the resolution-run clause of A17c §7.6 :542 ("For a resolution run, (2) is the shared codec's rule … an outcome that cannot be read"). They check refusal on decode, with an `R10:` message on path `jobs`, and on encode. The control shows that two different job names still decode.
- The A17c narrowing ("in no other outcome") holds in core. `git grep '"R10'` under modules/core/src/main finds only ResolutionRunOutcome.scala:475. The cumulative diff touches no other outcome codec.
- The scaladoc's new (ao) wording ("T-9 fails for a written researcher whose rows carry the ID; when no written row carries it, T-9 has no input") matches the A17b text.

## Anything domain must change before the combined review
Nothing.
- Optional cosmetic nit, not blocking: the section header comment at ResolutionA17Spec.scala:26 is 109 characters long and its dashes overrun the 100-column style of the neighbouring headers. scalafmt passed inside the owner's `sbt check`.

FILES CREATED: none
FILES MODIFIED: none
COMMANDS RUN:
- `sha256sum`, `git status --short`, `grep`, `sed -n`, `awk`, `fold`, `cut`, `wc`, `cat -n` and `diff` on process substitutions of the stored diffs 465 and 476, all inside /home/namkhanh/ScholarChain.
- `git grep` limited to modules/core/src/main, excluding target directories.
- Read tool on the work order and on records 467, 470, 475 and 476.
- No sbt, no writes, no background command, nothing under target directories, and nothing under the held-out gold directory.
TEST RESULTS: none run, because the order forbids sbt. I did not run the owner's tests myself; I rely on the results stored in record 476: core and core212 `Resolution*` 629/0 each, `sbt check` exit 0, generator `--check` 27 files with 0 differing.
VALIDATION RESULTS:
- All seven file hashes match the order and record 476.
- The section-by-section diff from 465 to 476 confirms the scope of the changes.
- Precision, recall, F1, coverage and unresolved rate are N/A: no decision run exists, no threshold changed, and the held-out gold pairs are not used in this lane.
ASSUMPTIONS:
- The working-tree files equal what diff 476 shows, as their matching hashes indicate.
- `candidate(d1o1)` is deterministic, so appending it gives a published line with the same bytes and the same candidate ID, as the test's own `contains` assertion confirms.
RISKS:
- The hadoop and test-engineer pins (1637cd05… / b70802e6…) are stale against e59ddbe5…, as record 475 notes. No clause they implement changed in A17c.
- End-to-end (ao) checks downstream that use core producer output must expect T-9 to be missing from `failedInvariants`. The listing [X-10] is not affected.
- The accepted-byte hash 7e034a19… will change if any later pass touches the policy.
MANUAL ACTION REQUIRED: none from this consult. The human's approval of the accepted bytes, 7e034a19…a3dc, is still pending, as records 470 and 475 say.
BLOCKED-ON OWNER: none
BLOCKED-ON EVIDENCE: none
NEXT GATE: the remaining orders: spark (order 477), the hadoop and test-engineer re-pins to e59ddbe5…, then one combined code-reviewer review and human acceptance.