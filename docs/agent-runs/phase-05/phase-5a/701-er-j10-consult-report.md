# Record 701: entity-resolution-engineer 5A-ER-J10-CONSULT (order 700): CONSULT-CHANGES (documentation and test evidence only)

Stored by the orchestrator. The consult was read-only. All six input hashes match order 700.

## Rulings

- **Choice 1: APPROVED.** In J10 the SD-13 guard runs before SCORING_POLICY_NOT_ACCEPTED; in J11 it runs after X-9.
  - "Symmetric" in MS §9.1 means the guard mirrors the existing reverse guard and applies in both jobs. It does not require the same position.
  - J11 must stay after step 8. The step 8 listing is RR semantics, F-17 keeps the [X-9] DRAFT regression, and §7.1 derives the class only after the listing.
  - The J10 policy refusal is Hadoop's own operational code, not an RR listing. Both refusals stop before any directory exists.
- **Choice 2: APPROVED.** A decode failure or core Left maps to DECISION_NOT_PRODUCED with the inner cause. MS §0 and §9 require this mapping, and it is never a skip.
- **Choice 3: APPROVED.** The counter ADJUDICATIONS_OFFLINE_STUB equals MATCH_PATH_LLM_ADJUDICATED. That is valid under this label, where the stub is the only adjudicator. A successor label that authorizes live adjudication must split it (A3).
- **Choice 4: APPROVED.** The queue run is driver-only. It reads through the decision-run gate, has its own RunId and writes nothing into the decision run.
- **Choice 5: APPROVED.** Only acc-public-live changes, plus a control. Checked against `git diff HEAD`.
- **Further choices: APPROVED.**
- **MS §9: implemented.** One record per candidate, enforced by the invariants. A closed counter catalog of 12. The Production set is empty, and nothing in main source names the DRAFT hash or the test-only set.
- **MS §8: implemented in code.** Only CONFLICT and UNRESOLVED are queued. Items are built by core. The `reviewItemId` order is endorsed and must not change to score order.
- **RR: unchanged. The owner's argument is accepted.** The guard lists no X-ID, the DRAFT control still gives [X-9], and RR §11 "Operational stops" covers it.

## Required changes (hadoop-engineer)

- **R1.** JOBS.md, J10 "After the run directory exists": the failure list still names UPSTREAM_DECODE_FAILED and UNSUPPORTED_UPSTREAM_POLICY as INTEGRITY reasons, which contradicts choice 2 and the code. Correct it, and state UPSTREAM_DECODE_FAILED as an innerReason.
- **R2.** DecisionChainSpec "the queue run: one item per CONFLICT or UNRESOLVED decision …" runs over 0 items, so its sort and no-lean checks are vacuous.
  - Add a decision run with at least 4 decisions and distinct IDs, spread over at least 2 part files, listed out of order. It must include:
    - a CONFLICT;
    - a stub-band UNRESOLVED;
    - a near-neutral UNRESOLVED;
    - an X-M-ORCID-SHARED-NAME-UNCOMPARABLE MENTION.
  - Over that run, assert:
    - the sort order;
    - all three queue reasons and all seven counters;
    - the no-lean check on non-empty bytes;
    - the band item's null modelVersion and promptVersion, and its producer.

## Advisories (owner's discretion)

- **A1.** The queue completion's evidenceClass comes from the decision outcome. Use Dc's instead, or refuse on a mismatch.
- **A2.** The queue run should fail closed on a repeated decisionId or reviewItemId.
- **A3.** The stub counter must be split under a live label.
- **A4.** When an accepted MS hash is added later, add a J10 control test showing REAL input under Production passes the guard.

## Next

hadoop-engineer follow-up order 702: R1, R2, and A1 and A2 adopted as fail-closed. Then a narrow ER confirmation of R1 and R2, then code-reviewer.
