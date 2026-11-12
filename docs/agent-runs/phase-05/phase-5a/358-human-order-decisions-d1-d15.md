# Record 358: human order (verbatim) — decisions D1–D15: finish implementation and prepare b2 issuance

Stored by the orchestrator, 2026-11-09, verbatim as received. Tree verified at storing: HEAD `96372a83d1b65543f0aa18bcaacf2d25947b051b`, index empty, `main` ahead of `origin/main` by 4; policy `aaf3c621…`, JOBS.md `46775a8d…`.

---

# Human decisions D1–D15 — finish implementation and prepare b2 issuance

Read record 357 and verify the current tree. Preserve C3 and all held-out data. These decisions authorize the local work below. b2 execution still requires my separate issuance order.

## A. Obligation 4 decisions

- D1: choose R-W3. Configuration run paths must be absolute and contain no dot or dot-dot components. Document the operational stop and prove that no input read occurs.
- D2: choose Option A and BH-1. Pin the strict configuration structure and 64-level nesting limit, with the stated operational-stop behavior.
- D3: approve H2, BD-RDL and H4. Apply the pre-check consistently to both readers, permit the reviewed link-following behavior, and accurately document the remaining swap race.
- D4: do not adopt BD-1 or BD-2 in this version. State exactly which outcome/completion relationships the public readers verify and which they do not.
- D5: retain the current documented public-reader scope for this local version. Preserve the producer's post-commit checks. Track the effect of post-publication mutation as a reader limitation.
- D6: keep the staged-hash requirement as proposed. Pin the expected behavior for a run that stopped before staging.
- D7: adopt both BD-W9 and BD-W11. A run that never staged must not claim publication, and outcome job names must be distinct. Resolve any existing field-state ambiguity with ER and Hadoop before changing the codec.
- D8: accept the documented local BH-S1 difference, defer S3/EMR support to an explicit Phase 6 task, and adopt BH-S3 checksum-sidecar type checking.
- D9: authorize strict UTF-8 decoding in the affected existing Hadoop gate reads. Scope the patch to those reads. Preserve valid-input bytes and behavior, and add regressions demonstrating refusal of malformed bytes. Record the malformed-input behavior change explicitly.
- D10: preserve the frozen authorship-v1 validator for this package. Validate nulls at the new producer/gate boundaries before invoking that contract, including a regression preventing null confidence from silently becoming zero. If an existing caller remains vulnerable, return a separate compatibility-aware fix proposal.
- D11: bind test-engineer's independent reference in Scala 3 now. Keep domain-engineer's equivalent wire and behavior tests running in both builds. Record the independent Scala 2.12 binding gap. Do not expand the constitutional change in this order.

Apply these decisions through one ER policy reconciliation pass. Keep the resulting policy DRAFT while implementation and reference tests are updated. Complete I2b, the pure resolution/invariant functions and I3 using the existing test-only accepted-policy mechanism. Finish the deferred F-17 regressions as their entry points become available.

The independent reference must exercise the implemented functions and outputs, including refusal and publication behavior. Clearly distinguish independently derived expectations from implementation self-consistency checks.

Return the final draft hash, source delta, core/core212 results, independent binding results, Hadoop/Spark results and code-review verdict for acceptance. Escalate only a substantive unresolved semantic choice or a demonstrated defect.

## B. A2/b2 decisions

- D12 BD-1 and authority reuse: each batch must reference its own issuance authority. Reject b2 when it cites b1's authority.
- D12 BD-2: count billed credits against the UTC day on which the request occurred. A same-day b2 is permitted by the intended execution plan if its approved ceiling plus known usage fits the daily allowance and the runtime headroom checks pass. Preserve the distinction between b1's observed billed 10 credits and its old capture-accounted zero.
- D12 BD-3: use the actual UTC issuance date for b2's new batch ID and order. Report the exact proposed values before issuance.
- D12 BD-4: record b1's executed/consumed state through the reviewed manifest change. Preserve its immutable issuance record and cached evidence.
- D12 BD-5: retain the current structural-validation rule.
- D13: validate real calendar dates and canonical positive batch numbers consistently in capture, finalizer and validator. Preserve valid existing b1 identifiers.

Prepare the final b2 issuance package and pins after these local changes pass review. Do not issue or execute b2 under this order.

## C. Network guard and independent testing

- D14a BC-R4-1: allow GIT_* values matching the trusted startup snapshot, as proposed. Add ordinary regressions for the intended git-show workflow and for rejecting changed values. Document that startup configuration remains trusted.
- D14a BC-R4-2: allow the three exact certificate-generation command forms used by the reviewed TLS helper, with constrained executable, arguments, working directory and output paths.
- D14b: accept the listed N5–N12 residuals for this test guard. State its operational scope accurately.
- D14c: accept the other reviewed choices as implemented, subject to the final delta review.
- D15: choose option (b). Do not reissue order 347 or conduct new bypass attempts. Use read-only code review, existing recorded findings and ordinary allowed/denied-operation regressions. Restore and run the independent TLS suite.

Have code-reviewer re-review the final guard delta, then rerun the affected independent tests. Avoid further speculative hardening outside a demonstrated defect.

## D. Return and commit preparation

Continue the independent obligation-4 and A2 lanes. Keep the proof copies excluded and in place.

Return:
1. obligation-4 acceptance package, with implementation and independent-test evidence;
2. b2 issuance text, actual proposed identity, exact hashes, bounds and credit accounting;
3. separate explicit commit proposals for the reviewed implementation, A2 changes and their evidence.

Reuse passing checks for unchanged code. Keep the 24 gold labels held out and the supply shortfall at 176. Stop before new commits, push or external acquisition unless separately authorized.
