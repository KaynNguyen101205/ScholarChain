# Record 467: entity-resolution-engineer 5A-ER-C14 — consult on core A17 (record 465): CHANGES REQUIRED (one clause)

Stored by the orchestrator. Order `466`. Check-only; no file written; no sbt; nothing under the held-out gold directory read. Disclosed owner deviations: one recursive grep entered target directories (moved to background), and a `pkill` that also ended its own shell; no output used; no process left.

**Orchestrator verification (observed):** ResolutionInvariants 0a8e70f4…, policy b70802e6… unchanged after the consult.

**Summary:** core implements A17 exactly except one clause: the model-level `model.researchers.forall(_.groupProblem.isEmpty)` conjunct in T-9 (ResolutionInvariants.scala:747-749) reads recomputed minted components, outside T-9's A17 read set (:212, :239, :486 "its read set is not widened") — domain removes it and adjusts the (ao) S4 test (ResolutionA17Spec.scala:149-162). Owner assumptions (b)-(e) correct. Nit: relabel the "(am)" tests as "Q-3, resolution run (R10)"; optional byte-equal-candidate regression. Policy defect (ER's): (ao) at :739 says "so T-9 fails", which is false for core's producer output once the clause is removed (no written row carries the ID; X-10 still holds through T-1, T-7, T-10, T-14) — options (i) reword, recommended, or (ii) keep the clause and record a second residual.

**Orchestrator disposition:** option (i) follows directly from the human's A17 decision for 441 F-3 ("scope T-9 to written member rows … do not silently expand T-9's read set", record 453 §1), and changes no listing, so the orchestrator proceeds with (i) and reports it: ER wording pass order 468 (also the (c) byte-identical-candidate sentence and the (d) T-9 decision wording); domain fix order after hadoop releases sbt. The accepted-byte hash will be re-based.

## Owner report (verbatim)

STATUS: COMPLETE (consult verdict: CHANGES REQUIRED. Domain has one change to make before review, plus one test to adjust. One policy wording item, which I own, needs a human decision.)
OWNER: entity-resolution-engineer
WORK ORDER: 5A-ER-C14, /home/namkhanh/ScholarChain/docs/agent-runs/phase-05/phase-5a/466-er-consult-core-a17-order.txt. Check-only. The work touches modules/core shared source, built in both variants: core (Scala 3) and core212 (Scala 2.12). Shared source must compile and pass in both. I did not run sbt.

## Summary
Core implements the A17 text almost exactly. X-3/X-4, T-1, T-6, T-7, T-8, every pin from (ai) to (ao) including (an′), record 461 item 4, and the new controls all agree with the policy.

There is one exception. The model-level clause `model.researchers.forall(_.groupProblem.isEmpty)` in T-9 (ResolutionInvariants.scala:747-749) reads data outside T-9's A17 read set, so it is more than the text allows. Domain must remove it and adjust one (ao) test. The other four owner assumptions are correct.

All hashes I checked match the order: policy b70802e6…5d87; ResolutionRules 4c16c542…; ResolutionInvariants 0a8e70f4…; ResolutionA17Spec 393c8b65…; ResolutionInvariantScopeSpec 13fc6d62….

## (1) Does core implement A17 exactly, and nothing more?

**X-3 and X-4 (policy :683-684).** `citedCandidate` returns a candidate only when it is the only one of its kind and canonical pair. That is the :683 reading: "A record cites a candidate only when that candidate is the unique published candidate…".
- X-3 counts records that cite no candidate, or whose `candidateId` is not the ID of the cited candidate.
- X-4 counts candidates that no record cites. Citation is decided by kind and pair, so a `candidateId` mismatch is still a citation, as :683 defines it.
- Count units are unchanged.
- The (an) pin matches :739: counts 1 and 2, [X-3, X-4] once accepted and [X-3, X-4, X-9] while DRAFT. Citing either ID gives the same result.
- The (an′) pin matches: [X-4] with count 2.
- The WORK-kind control is correct.

**T-1 (:478; §2.2 :205).**
- The class, `reasons` and `blockingChecks` check now runs only on rows in B-3 (`forall`).
- The researcher clause compares the multiset of distinct written member sets with the minted components' member sets. Minted components are disjoint and non-empty, so multiset equality is exactly the one-to-one relation in ":… exactly the members of one minted component … each minted component is the member set of exactly one researcher". Researcher IDs are not compared.
- The control (a row outside B-3 with no `researcherId` fails exactly [T-7, T-14]) and the relabel test (T-1 holds) follow the last sentence of :478.

**T-6 (:483, :206).** `memberRows.size` counts rows with a non-null `researcherId`, with multiplicity. Correct.

**T-7 (:484, :210).** Exactly one-to-one with B-3. "No mention in two researchers" and the C-4/C-5 checks use distinct member sets. Correct.

**T-8 (:485, :211).** Correct; see the multiplicity answer below. T-3 (:480) already counts UNCOVERED rows with multiplicity (ResolutionInvariants.scala:633-634), as :477 requires.

**T-9 (:486, :212).** The per-written-researcher check implements the text:
- Rung 2 when the members carry exactly one distinct normalized `openalex-author` value, otherwise no researcher may exist.
- The `scr1` ID through `AnchorKey`, `rulesFired`, and Q as the sorted, distinct set of all matching observations.
- Group: zero gives null, one gives that ID, two or more gives a failure. That is record 380 choice 2.
- The rows' `researcherId` and the decisions' `rightId` (W-e6) are checked.
- Its reads are exactly the :212 columns plus OBS `openalex-author` and GRP.

The T-9 failure inputs (A) to (E) still fail. (aj), (ak), (al) and item 4 follow :739 and record 461 item 4. The (ao) g/h/null test (written rows carrying the ID) fails T-9 through the per-researcher check alone.

**Q-3 and R10 (:542).** Confirmed: the codec refuses a repeated `jobs[].job` when decoding and when encoding.
- Nit: the tests at ResolutionA17Spec.scala:36 and :56 are labelled "(am)". The (am) input at :739 is the decision run's outcome, which is J10 and hadoop's, with "the listing of (ac)".
- What core tests is the resolution-run clause of :542 ("For a resolution run, (2) is the shared codec's rule…"). Please relabel them, for example "Q-3, resolution run (R10)", so no reviewer reads them as the (am) pin. This is not a blocker.

**Nothing more, except the T-9 clause below.** R-2's `authorshipsSafe` is unchanged (:741), and T-10 and T-12 to T-14 still recompute from minted components (:477, last sentence).

## (2) Owner's assumptions

**(a) Model-level `groupProblem` clause in T-9: OUTSIDE the A17 read set. It must be removed.**
- `model.researchers` are the recomputed minted components. Building them needs DR, PC, ML and OBS `orcid` (the §4.3 checks).
- T-9's row (:212) names only these inputs: OUT rows that carry a `researcherId`; emitted decisions whose `leftId` is a written member; OBS `openalex-author`; GRP.
- :486 says "its read set is not widened". The Closed paragraph (:239) says no rule reads a member that is not named for it.

The correct behaviour is that T-9 judges only written researchers (:477). "T-9 fails for that researcher whatever is written" (:486) covers any written `anchorGroupId`, null included, on rows that carry the researcher's ID. The per-researcher check already does that.

When no row carries the ID, there is no researcher for T-9, and T-9 has no input for that component. This happens with core's own producers, which refuse those rows (ResolutionInvariants.scala:173), and in the J11 run those rows become encode refusals. X-10 still holds, so the listing does not change; only `failedInvariants` changes, and that is diagnostic only (:741). In that case X-10 holds through:
- T-1: a minted component that is no researcher's member set.
- T-7: missing rows.
- T-14: the Membership refusal or missing rows.
- T-10, where the producer also refuses the decisions.

**(b) T-1 against every minted component: correct.**
- A component with an anchor key that cannot be built is still rung 2 and MAPPED (:478, :486). X-15 refuses that run before X-10 is evaluated, so the listing never depends on it.
- An (ao) component with two groups is also rung 2 and minted, so including it is right. T-1 holds for the g/h/null variants.

**(c) Two byte-identical candidates count as "two or more": correct.**
- :683 counts "candidates" that the bound candidate run publishes. PC reads them as published lines (:178).
- The candidate gate has no duplicate check (`git grep` of CandidatePublication.scala found none).
- T-5 counts `co.candidates.size` with multiplicity, and core's X-4 counts the Vector, so the count is 2.
- The text does not pin this exact case. I will add an explicit sentence in my next policy pass (wording, B).
- Optional for domain, not blocking: one regression in ResolutionA17Spec (two byte-equal candidates plus one record gives X-3 count 1 and X-4 count 2).

**(d) T-9 does not filter on `outcome`: correct.**
- :212 and the Scope sentence of :486 read "the emitted decisions whose `leftId` is a written member", and the read columns exclude `outcome`. Under :239, T-9 cannot see the outcome.
- The word "ACCEPTED" in :486 ("every ACCEPTED AuthorMention→Researcher decision…") describes what §6.3 emits. T-10 (d) judges `outcome` (:487). The listing is unchanged either way.
- This is a policy wording item for me (B): "every emitted MENTION_RESEARCHER decision (§6.3 emits each ACCEPTED; T-10 judges `outcome`)".

**(e) T-8 counts rows with multiplicity: correct.**
- :477 explicitly names "T-8's members" among the counts taken with multiplicity.
- :211 gives each written member a run of origin from ML, and a member outside B-3 has none.
- Core's `rows.size >= 2` with origins from `b3` matches. A repeated row adds to the count but not to the set of origins, which is right. The (aj) and (ak) results "T-8 holds" agree.

## (3) What domain must change before review
1. Remove the `model.researchers.forall(_.groupProblem.isEmpty) &&` conjunct and its comment at ResolutionInvariants.scala:747-749. Keep the per-written-researcher check unchanged.
2. Adjust ResolutionA17Spec.scala:149-162 (the "(ao) … S4, no rule before computation" test). Keep the pre-computation assertions and `groupProblem.isDefined` on the model. With `written(m)` (the producers refuse the researcher's rows), assert listing [X-10] and that T-9 does not fail because no written row carries the ID, and optionally that T-1 fails. Do not pin an exact set, because the policy states none for that output.
3. Optional and not blocking: relabel the "(am)" tests (:36, :56) and add the byte-equal-candidate regression.

After the change, both variants must compile and pass, followed by `sbt check`.

## Policy text defect, mine (needs a human decision)
(ao) at :739 says "this label selects no group (§7.4 T-9), so T-9 fails". With the normative read set (:212, :239), that sentence is false for the output core's producers actually write, because no row carries the ID. The two options are:
- **(i) Recommended.** Remove the clause as above, then a policy wording pass of mine: "T-9 fails for each written researcher whose anchor value has two or more groups; when no written row carries it, T-9 has no input and X-10 holds through T-1, T-7, T-10 and T-14". This follows the human's "read set is not widened" (order 453 §1). It changes no listing, so it is class B, but it should be batched before acceptance so the accepted bytes do not state a false consequence.
- **(ii)** Keep the clause and record it in :741 as a second recorded diagnostic residual next to R-2. This also needs a policy pass of mine.

Either option changes the policy bytes, so the proposed accepted-byte hash 62dd0a20… would be re-based. The human chooses.

FILES CREATED: none
FILES MODIFIED: none
COMMANDS RUN:
- `sha256sum`, `wc`, `sed -n`, `grep`, `fold`, `cut`, `awk`, `git grep`, `git ls-files` and `pgrep` inside /home/namkhanh/ScholarChain only.
- Read tool on the order, records 461 and 465, and diff 465.
- No sbt and no writes.
- Disclosed deviation 1: one `grep -rln … modules | grep -v /target/` entered target directories. The harness moved it to the background after 120 s.
- Disclosed deviation 2: I ran `pkill -f "def openCandidate"`, which also matched its own shell and exited 144. The background grep ended at the same time with exit 144. `pgrep` then showed no process left. That grep wrote nothing; the harness kept its output file, which I did not use. I re-ran the search with `git grep`.
TEST RESULTS: none run; the order forbids sbt.
VALIDATION RESULTS:
- All five input hashes match the order.
- Precision, recall, F1, coverage and unresolved rate: N/A. No decision run exists, the held-out gold pairs are not used in this lane, and no threshold changed.
ASSUMPTIONS:
- The current file content equals diff 465, as the matching hashes indicate.
- GroupRead covers only family-G groups (ResolutionRules.scala:109).
- `sortedStable` deduplicates group IDs by value, so two byte-identical group lines count as one group in both the model and T-9. That is consistent with "another group ID" in (ao).
RISKS:
- Until the wording item for (ao) is settled, a reference or hadoop end-to-end test of (ao) that uses core's producer output will see T-9 missing from `failedInvariants`. The listing [X-10] is unaffected.
- The test-engineer reference must use the per-written T-9 and the literal X-3/X-4, without the model-level group clause.
MANUAL ACTION REQUIRED:
- The human chooses (i) or (ii) for the (ao) consequence wording.
- After that, the orchestrator issues me a policy wording order, which also covers the (c) and (d) wording items, and re-bases the acceptance hash.
BLOCKED-ON OWNER: none. The next step is domain-engineer's change.
BLOCKED-ON EVIDENCE: ResolutionInvariants.scala:747-749 against policy :212, :239 and :486 ("its read set is not widened").
NEXT GATE: domain-engineer removes the clause and adjusts ResolutionA17Spec.scala:149-162, then runs both variants and `sbt check`. Then a short ER re-consult on that delta, the ER policy wording pass after the human's choice, the hadoop, spark and test-engineer orders, and one combined code-reviewer review.