# Record 493: code-reviewer 5A-CR-66 — narrow re-review of the A17d delta: APPROVE

Stored by the orchestrator. Order `492`. Read-only; vectors JSON read only at named lines.

**Verdict: APPROVE** — record 486 F-1, F-2 and F-3 closed; acceptance template on cf75487f changes only lines 7 and 749; record 486's other conclusions stand. NIT N-1 (domain-engineer, optional): stale doc comment at ResolutionModel.scala:72-73. O-1 (optional): no (ao′) regression inside core (core212 not covered; D11). O-2: the A.11 "to be added" tests column will be stale in the accepted bytes (76 occurrences; descriptive). Open per the reviewer: ER consult on (ao′) and test-engineer's F-3 choice (order 494); hadoop/spark pin literals re-pinned to cf75487f before acceptance.

## Reviewer report (verbatim)

VERDICT: APPROVE

I found no blocking finding. The A17d delta closes record 486 F-1, F-2 and F-3, and the acceptance template on cf75487f changes only the two status lines. I have one NIT and two observations; none of them blocks acceptance.

STATUS: COMPLETE
OWNER: code-reviewer
WORK ORDER: 5A-CR-66, /home/namkhanh/ScholarChain/docs/agent-runs/phase-05/phase-5a/492-code-reviewer-a17d-order.txt. This is a narrow re-review of the A17d delta. Build variants: `core` (Scala 3) and `core212` (Scala 2.12) share one source set, and core is unchanged since record 476. `contractTests` binds on `core` only, so the D11 gap for Scala 2.12 is unchanged. I worked read-only.

## Checks

**(1) F-1: closed.**
- **Policy text**
  - §2.2 GRP (policy :179) states that a group is its `eig1` group ID. Lines that carry one group ID are one group, byte-identical lines included. Every rule that asks whether or how many groups exist (§6.3, §7.5, §7.4 T-9) counts distinct group IDs.
  - T-9 (:486) now says "(counted as §2.2 GRP states)". Appendix A.11 (:957) points to §2.2.
- **No conflicts found**
  - The statement matches T-9's "that group's ID" and (ao)'s "with another group ID" (:739).
  - It does not conflict with X-3. It says explicitly that published candidates are counted as lines instead.
  - It matches the baseline premise at :715 (exactly one family-G group per value): a repeated line is still one group.
  - GRP has no cross-line X-7 check. Its only validation is the codec (:687, :957), so (ao′)'s "both lines decode, X-7 does not hold" is consistent.
  - The ID claim checks out. `ExactIdentifiers.scala:814` defines `groupId = eig1:H(namespace, normalizedValue, memberCount, memberDigest)`, and the codec enforces it at `:1093-1106`. So one ID cannot carry two namespaces or values.
- **Core counts distinct group IDs**
  - `ResolutionModel.scala:452`: `sortedStable` (`:156-159`, a toMap keyed by value) removes duplicates. So `groupProblem` (`:77-80`) fires only for two or more distinct IDs.
  - `ResolutionInvariants.scala:729`: T-9 uses `.distinct` on group ID values.
  - The producer refusal path (`ResolutionInvariants.scala:173`) is consistent with that.
- **The reference counts distinct group IDs**
  - `group_counts` counts distinct IDs, with `grp_counts_lines` as the wrong reading.
  - All three call sites use it: the producer in `compute_core`, `recompute_all`, and T-9 in `check_invariants`.
  - `--control` flips `DEFAULT_RULES` (`researcher_resolution_expected.py:10848`), so `recompute_all` and the `R`-driven paths agree under the control.
- **The (ao′) vector follows from the text**
  - JSON :320416-320418 and :321407-321427 hold two identical family-G lines (`eig1:92680be1…`, A1801). The expected result is `failedInvariants` [] with X8's outputs, and the DRAFT listing is [X-9].
  - The STATED item quotes :739.
- **The new control discriminates**
  - Selftest flips `grp_counts_lines`, and (ao′) then becomes [X-10]. The 32-control run reports DIFFERS.
  - Binding spec :1888-1897 catches an (ao′) expected of [X-10] as INDEPENDENT.
  - Binding spec :1873-1886 binds (ao′) as Bound and clean, with outputs equal to x8's. That means core itself produces [] with every invariant holding.

**(2) F-2: closed.**
- `**Proposed contracts**` and "Proposed `match-decision-v2`" now occur only as quotations inside the §12 A17d note (:759).
- §9 now reads "Contracts this label defines …" (:600).
- The remaining "propos…" hits are at :7, 27, 130, 354, 421, 521, 542, 612, 749, 758 and 759. Each is historical, names who proposed an adopted choice, or is :421's "(it is not a proposal…)". None says an implemented contract is still proposed.

**(3) F-3: closed.**
- **The producer selects no winner:** `compute_core` deletes the anchor key when two or more distinct IDs exist.
- **`derive()` (`:4137-4144`) stores only the listing:** it returns just `{refused, state, refusals: [X-10]}`.
  - That return comes after the pre-gate, gate, copy-pass, X-15 and encoder-suppression branches, in the same precedence as the general X-10 path.
- **Stored vector:** JSON :318615-318621 holds only `refusals` [X-10], `refused` and `state` S4.
- **The REFERENCE-CONSISTENCY check is sound**
  - It runs only for names in `NoStatedFailingSet`, which is exactly `a17-ao-two-groups` (spec :1257). It asserts that both `failedInvariants` and `failureMessages` are absent (:1037-1044).
  - Core's T-9 consequence is still checked independently (:1050-1057): T-9 fails when a written row carries the ID; otherwise T-1, T-10 and T-14 fail.
  - The negative control at :1898-1906 detects a re-added `failedInvariants`.
  - Making `expFailed` lazy is safe. Any other X-10 vector without a stored set would throw loudly, not pass.
- **Blast radius:** per record 491's leaf accounting, only the 8 (ao) leaves were removed. No other vector reaches the new early return.

**(4) Acceptance template: confirmed.**
- `488-policy-acceptance-a17d.diff` has exactly two hunks: line 7 (the status cell) and line 749 (the §12 opening paragraph).
- I checked that the current policy carries each DRAFT "-" text once.
- I did not hash the bytes myself. The value d537eacd… is the orchestrator's observation.

**Record 486's other conclusions stand.** Nothing in this delta touches the Q-3, X-3 (an)/(an′), T-1/T-6/T-7/T-8, T-9 scope, H-1, W-5 or W-6 conclusions.

## Findings

- **N-1 (NIT, non-blocking).**
  - **Where:** `/home/namkhanh/ScholarChain/modules/core/src/main/scala/scholarchain/domain/ResolutionModel.scala:72-73`.
  - **Problem:** the doc comment says two or more groups for one value is "input this label does not state; it is refused by `groupProblem`". Since A17, §11 (ao) states that input. The code behaviour is correct; only the comment is stale.
  - **Effect:** none on behaviour. A reader of the comment is misled.
  - **This is not new in A17d.** Core has not changed since record 476.
  - **Owner:** domain-engineer. If it is fixed, the change goes in shared source and must compile and pass in both `core` and `core212`.

## Observations (no action required before acceptance)

- **O-1. (ao′) has no regression inside core.** The byte-identical group collapse is pinned only by the Scala 3 `contractTests` binding. No test in shared `modules/core/src/test` covers it, so `core212` is not covered (the D11 gap). There was no behaviour change, so this is optional. Owner: domain-engineer.
- **O-2. A.11 tests column will be stale.** The tests column at :957 still reads "to be added: … A17d (ao′)", but test-engineer has now added the vector. The same "to be added" wording appears 76 times in the policy, and the column is descriptive, so I am not raising a finding. The human should know these columns will be stale in the accepted bytes.

FILES CREATED: none
FILES MODIFIED: none
COMMANDS RUN:
- Read, Grep and Glob only; no shell.
- Records and diffs read: order 492, records 486, 488 and 491; diffs 488-researcher-resolution-a17d, 488-policy-acceptance-a17d and 491-reference-tool-te23-cumulative; the hunk list of 484.
- Current files: the policy, read by grep windows only; `ResolutionModel.scala`, `ResolutionInvariants.scala` and `ExactIdentifiers.scala` (named ranges); `researcher_resolution_expected.py` (`derive`, `main`); `ResolutionReferenceBindingSpec.scala` (named ranges).
- Vectors JSON: never read whole. I read only lines 318614-318633, 320416-320427 and 321407-321496. I also ran one `"groups": [` line-number grep over the whole file; it returned only line numbers.
TEST RESULTS: none run by me. I relied on test-engineer's observed `sbt check` exit 0 in record 491 (contractTests 2206, core 2526, core212 2526, hadoop 2212, sparkAnalytics 178). Record 491 says the orchestrator's own binding rerun and control runs were "appended below when observed", but they are not appended yet.
VALIDATION RESULTS: I verified F-1, F-2, F-3 and the template against the current files, as cited above. The reference behaviour was traced by reading the code, not executed.
ASSUMPTIONS: The working tree matches the hashes the orchestrator recorded (policy cf75487f…, tool 4859f957…, vectors 5b1e47cb…, spec d85b6b17…).
RISKS:
- Record 491's NEXT GATE item 1 is still open: the entity-resolution-engineer consult on the (ao′) vector and on test-engineer's F-3 choice (store the listing only). Order 492 does not mention it.
- The hadoop `DraftSha256` and spark pin literals are stale against cf75487f… and are not compared with the policy file, so `sbt check` passes regardless. They must be re-pinned before acceptance.
- Still awaiting the human: the ER's F-1 reading itself (record 488 RISKS), record 461 items 1 and 2, and the record 473 H-ITEM.
- D11 is unchanged: there is no independent Scala 2.12 binding.
MANUAL ACTION REQUIRED: none from me. The orchestrator routes the pending ER consult (record 491) and the hadoop and spark re-pins. Then it presents the F-1 reading and accepted-byte SHA-256 d537eacd… to the human. N-1 and O-1 are optional work for domain-engineer.
BLOCKED-ON OWNER: none
BLOCKED-ON EVIDENCE: none
NEXT GATE:
1. The entity-resolution-engineer consult on (ao′) and F-3.
2. The hadoop and spark pin re-pins against cf75487f…, with `sbt check`.
3. Human acceptance of the d537eacd… bytes.