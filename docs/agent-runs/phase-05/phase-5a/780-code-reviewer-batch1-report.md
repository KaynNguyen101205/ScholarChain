# Record 780: code-reviewer 5A-REVIEW-768-B1 (order 779)

Parts 1 and 2: APPROVE. Parts 3 and 4: REQUEST_CHANGES (LOW findings only).

Stored by the orchestrator. The report is condensed here, with the findings verbatim in substance. The reviewer had no Bash and opened no forbidden path. From pool/ it read only lines 540–600 of the builder, and it copied no identifier.

## Part 1. Successor evaluator r8, parts A and C (record 775): APPROVE

The reviewer verified the following:
- **Member set.** The builder dict (lines 544–560) has exactly the 17 members of the new `TopKeys`, and the 9 card keys equal `CardKeys`.
- **Membership digest.** The builder appends LF and sorts by code point. The reader sorts by UTF-8 bytes, which gives the same order.
- **Key-line digest.** The text is `join(US, K)` + LF over string K positions, the same as the builder writes.
- **Digest form.** The form checks and the refusals are tested, and refusal messages never echo a value.
- **The 14-member refusal is sound.** The builder never writes that shape, and both sets were evaluated in the own form.
- **Revision marker.** It is tested in the help text, the markdown and the JSON.
- **Frozen bytes.** Nothing touches the freeze, the policies or core. No module test binds the main tree to 2ccedbb5, so the frozen evaluation stays reproducible.

Findings:
- **P1-1 (LOW).** r8's `RevisionStatement` says a report on the 200 pairs "is not held-out". The banner logic still prints HELD-OUT when an authorization wrongly gives null and false. Fix: r8 refuses that combination, or forces the not-held-out banner. Owner: ER.
- **P1-2 (LOW).** The L2 black-box suite has not been shown against the r8 jar. Owner: the orchestrator.
- **P1-3 (INFO).** Scaladoc names `MembershipLines` and `KeyLines`; the methods are `membershipLines` and `keyLines`. Owner: ER.
- **P1-4 (INFO).** The post-hoc command and its labeling are to be in the return record.
- **P1-5 (INFO).** The Python-computed constants could not be recomputed without a shell. `fileBytes` and `membershipLines` agree for all real ID forms.

## Part 2. A-1 test (record 774): APPROVE

The three cases exercise both WO-RETURN alternatives and a line number greater than 1. The helper's preconditions make the `lost` branch the only reporter. This agrees with the mutation result.

## Part 3. D07 and final-report §8 (record 777): REQUEST_CHANGES

Every number checked equals the published report or the cited record. That covers all metric cells and Wilson bounds, the stub table, path counts, R-G1, the grid observations, records 735, 744, 747, 748, 751, 753, 757, 760, 761, 764, 765 and 552, EV §4.6, MS §6, CF and the freeze. The derived percentages were recomputed, every required topic is present, the links resolve, and the files hold no identifier.

Findings:
- **P3-1 (LOW).** D07 line 268 says "N-1 to N-5 stand". Record 751 closed N-4 and addressed N-3 empirically.
- **P3-2 (LOW).** D07 line 95 states schema hashes `a0a1e61e…` and `b6e6bf40…` without a citation. Cite record 736, or replay them in §12.
- **P3-3 (LOW).** final-report.md line 163 quotes the recorded command with a relative `--report-dir`. It must be the absolute path or an `<abs …>` placeholder.
- **P3-4 (INFO, for the human).** The R-X7 tension: D07 documents the policy and thresholds, as R-X4 requires.

## Part 4. DRAFT spec match-decision-v3 (record 776): REQUEST_CHANGES

The reviewer verified that:
- the 25 members are v2's 24 in order, plus `decidedAt` placed before `provenance`;
- the md2 ID is kept, and `decidedAt` enters no ID or digest;
- the pins are correct and the RR §9.1 and MS §7/§7.2 quotes are accurate;
- determinism holds: a declared per-run value, no clock;
- the format and round-trip rule is sound in both build variants;
- the projection and lift identities hold;
- O-1 to O-3 are correctly the human's decisions.

Findings:
- **P4-1 (LOW).** §6 item 4 defers a "human decision (§7)" that §8 does not list. Add it as O-4.
- **P4-2 (LOW).** §2.4 (line 66) and §3 rule 4 (line 82) point to §6 item 4. They should point to §6 item 5.
- **P4-3 (INFO).** The spec places the codec "after acceptance", but order 778 Part B orders it now, against the DRAFT bytes.

## Orchestrator dispositions

- **P1-1 and P1-3:** folded into ER's part-B order.
- **P1-2:** the orchestrator runs the black-box suite against the final r8 jar in the final gate.
- **P1-4:** the return record carries the post-hoc command.
- **P3-1 to P3-3:** folded into the documentation follow-up that adds the workstream results.
- **P4-1 and P4-2:** ER makes a D2 revision of the spec. The fixes are editorial: a cross-reference and an open-items list, with no change to members, format or semantics. So the codec of order 778 still conforms, and the orchestrator re-pins it to the D2 hash in the consult review.
- **P4-3:** human order 768 item 3 ("for `decidedAt` … implement an additive successor if required") authorizes implementing the codec before acceptance. It is a DRAFT contract in new files, not adopted by J10, J11 or the evaluator. Adoption stays the human's decision, under O-1 to O-4.
