# Record 276: human order (verbatim) — implement the draft contracts, prepare b2, and finish C3 screening

Stored by the orchestrator, 2026-11-09, verbatim as received.

---

# Human order — implement the draft contracts, prepare b2, and finish C3 screening

Read record 275 and verify the current tree. Keep the reviewed gold set at 24 pairs and the shortfall at 176. Keep b1 consumed and its evidence unchanged.

## 1. Obligation 4: implementation authorization, acceptance after verification

I approve the reconciled semantics at draft hash `aaf3c621a68e7154af72764f4642442cf18c192b6d7442344f6278c6c8e5265e` as the implementation specification. Keep the policy DRAFT until the shared-model contracts and frozen wire vectors have passed in both `core` and `core212`.

Proceed now with the bounded local synthetic implementation authorized under order 223:
- domain-engineer builds the additive IDs, digests, decision records, membership, review items, count and completion/outcome codecs;
- hadoop-engineer defines the actual J10/J11 outcome fields, job shapes and operational stops, and implements the required gate behavior;
- ER resolves any discrepancy with the policy before the affected implementation proceeds;
- spark-engineer implements and tests the required typed-field reader behavior while preserving the frozen parser and namespace compatibility;
- test-engineer independently binds the reference vectors to the implementation in both builds;
- code-reviewer checks the actual implementation and its contract boundary.

Use small owner-scoped changes. Classify each discovered discrepancy as implementation defect, wording correction or behavioral decision. Resolve routine implementation choices within the accepted design. Return substantive behavioral changes for my decision.

F-17 is approved: synthetic tests may execute the commit/publication step using a test-only accepted-policy set. Keep that set outside production code and real-run configuration. Add a regression proving the normal DRAFT run remains refused before publication; a real-run flag must not enable the synthetic bypass.

Return the exact final draft hash, implementation tree/commit proposal, frozen wire-vector hashes, core/core212 results, gate tests, reader tests and review verdict. Then present the acceptance status-line change and its resulting hash for approval. Do not claim a real researcher count before an accepted scoring policy and traceable decision/resolution runs exist.

## 2. A2: one bundled pre-b2 repair

Authorize the bundled change described in record 275:
- record 241 findings 1–6;
- raw credit-header copying from record 242;
- batch-ID/order/cache-path generalization.

Keep the NetworkInspection exemption limited to the explicit loopback TLS tests and assert the literal 127.0.0.1 destination. Keep production endpoints and request limits enforced.

Prove independent state for b1 and b2: distinct order, manifest entry, cache directory and consumption markers. Existing b1 files must still prevent a second b1 execution. Test the actual b2 configuration so no hard-coded b1 binding silently remains.

Run focused dataset and independent TLS tests, then code review. Return the final b2 issuance proposal with exact hashes, request/credit bounds, execution day and the treatment of b1's billed 10 credits. No further OpenAlex request, b2 issuance or execution is authorized by this order.

## 3. C3: approved scope, screening before commit

I approve record 227's exact 36-path scope, exclusions and proposed commit message.

I explicitly authorize read-only secret screening of those allowlisted files through the approved permission mechanism. Report only counts and file/line locations; never print matched secret values. Also check private-data and held-out membership exclusions.

If the guard still refuses the screen, preserve the refusal and return the exact manual approval/check needed. Do not bypass it through another tool, shell spelling or subagent.

After the screen passes, reverify all pins and HEAD, stage only the approved 36 paths, verify the staged set and blobs, then make the normal C3 commit. Verify parent, committed paths and hashes, message and empty index. Stop before push. If any allowlisted file differs from record 227, return the changed package before staging.

## 4. Evidence and proof copies

Keep the proof copies excluded and in place for now. Their removal is not a prerequisite.

Prepare separate commit proposals for the reviewed A2 repair and the obligation-4 implementation/evidence when each is ready. Preserve accurate process-deviation records and use permitted owned paths.

Continue the independent local lanes. Return C3 status, b2 readiness and obligation-4 executable contract results separately.
