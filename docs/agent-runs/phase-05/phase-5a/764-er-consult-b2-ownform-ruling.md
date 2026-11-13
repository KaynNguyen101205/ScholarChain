# Record 764: entity-resolution-engineer consult 5A-ER-CONSULT-B2 (order 762): ACCEPT, with conditions C1 to C4

Stored by the orchestrator. It condenses the policy owner's ruling and keeps its substance verbatim.

The owner wrote nothing. It opened no gold-root file, no input file, no membership file and no decision part file, and read no identifier or label. It recomputed the tool hash `1aba7d2b…` itself.

## Q1. Does the own form satisfy EV §1.1 and §2? Yes.

**§1.1.**
- §1.1 fixes the source of the b2 K and P: "the issued package manifest (record 550)". It does not require that the frozen reader parse that file directly.
- Each link of the chain is checked by a hash: ZIP `9c632e4d…`, then member `712016ba…` (tool `09395dd5…`, reviewed in 760 Part B), then own form `2787c76d…` (tool `1aba7d2b…`).
- K is copied byte for byte. The key-line and membership digests equal §1.1 and the freeze manifest.
- P is projected from K, the same projection as the issued reader's `readK` and record 535 §2. Positions are mapped by sourceType, the same as the issued reader's `card()`.
- This is a declared, reviewed mapping, not column guessing (A-2). The frozen tool rechecks every value at E3.

**§2.** Items 1 to 4 run unchanged for the own form in the frozen jar: one entry per ID, exactly one decision, `provenance.sources` equal to the SourceRefs, and K/P recomputed. Traceability survives, and card numbers are kept.

## Q2. Is anything the issued form checks left unchecked? No unmitigated verification is lost.

- **(a) (leftId, rightId).** For MENTION this is the only tie between the card and the decision's mention pair. The orchestrator's check 3 reinstates it, 176 of 176, on freeze-pinned decision bytes. Because both inputs are immutable and the evaluator binds the entries by SHA, checking before the run is equivalent to checking inside the attempt. The only difference is where the check runs (C2).
- **(b) `schema` and the presence of the other members.** These were presence checks only. The SHA `712016ba…` bound to the ZIP is stronger evidence.
- **(c) The `cardSha256` format.** It was syntax only and never recomputed.
- **(d) Positions.** The own form is stricter.
- **Residual in both forms (INFO).** K slot positions are not cross-checked against the decision's mention IDs, except through the indirect (leftId, rightId) tie.

## Q3. Is this tuning (§9) or a frozen-byte change (§8)? No to both.

- Nothing in §9 item 2's tuning list changes. The jar `72ed5638…` and all its guards are unchanged. The own form is one of the two input forms the frozen code accepts, and 4e already uses it.
- The package-entries file is an E1 input cited by the authorization, not a freeze-manifest member. The freeze pins for b2 (ZIP, membership, key line) are unchanged and reproduced.
- No label has been read and no attempt exists. Nothing has been published, so §9 item 1 is unaffected. E9 holds.

## Q4. Conditions

- **C1.** Recompute the membership and key-line digests from `b2-entries.json` (`2787c76d…`) itself, label-free, and record that they equal `6f5902db…` and `0a29a47b…`.
- **C2.** The E8 record states:
  - b2 was presented in the own form, from `712016ba…` (a member of ZIP `9c632e4d…`), by tool `1aba7d2b…`;
  - the (leftId, rightId) check was made outside the evaluator, before the run, 176 of 176;
  - the base-run fields come from the freeze binding;
  - the root cause is 760 B-1: order 606 item 5's member list missed three members.
- **C3.** r2 names the same private directory as the unused r1. Immediately before running r2, re-record the listing showing the private directory absent or empty and nothing at the report location. Code-reviewer 763 must accept first; record 765 is APPROVE.
- **C4.** The own form is for this freeze only. Fixing `IssuedPackageManifest.TopKeys` changes a frozen tool source. That needs a new freeze manifest and authorization (§8), is not tuning, and must not be made in this evaluation order (E9).

If `evaluate` still refuses at E3, the refusal is label-free and retryable under EV "Attempts and retries".
