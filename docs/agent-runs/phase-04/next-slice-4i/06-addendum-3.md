# 4I planning addendum 3: resolution of plan review 03 (orchestrator)

**Review:** code-reviewer 4I-PLAN-REVIEW-3, verdict **REQUEST_CHANGES** (3 LOW, 1 INFO).

**What the reviewer confirmed:**
- B-1 covers every tracked surface, redefines the skeleton without counts, routes C1 to C6 outside Git, and makes exceptions explicit.
- B-3 and B-4 resolve review 02's F3 and F4.
- No raw ORCID iD.

**This addendum amends `05`, and wins where they differ.**

## C-1 (F1): connect-stage failures

**Attempted is redefined, the conservative choice:** a request is **attempted** once **a connection attempt to the ORCID host began**, meaning DNS resolution of the ORCID host or a TCP connect was started. Any TLS ClientHello reaches ORCID's infrastructure.

**Consequences:**
- **Pre-connect stops are SKIPPED,** with STOPPED unaffected. The reasons:
  - `CUMULATIVE_CAP_PRECHECK`;
  - `INTERRUPTED_BEFORE_CONNECT`;
  - `INTERNAL_ERROR_BEFORE_CONNECT`;
  - `AFTER_STOP`.
- **Connect-stage failures are STOPPED**, as attempted requests:
  - `DNS_FAILED`;
  - `CONNECT_FAILED`;
  - `CONNECT_TIMEOUT`;
  - `TLS_VERIFY_FAILED`.

  They head the precedence group 1 list, before the post-send transport failures.
- **`05` B-2's "attempted = first byte written to a connected socket" is withdrawn.** So are its reasons `INTERRUPTED_BEFORE_SEND` and `INTERNAL_ERROR_BEFORE_SEND`; the `*_BEFORE_CONNECT` reasons replace them.

## C-2 (F2): the STOPPED value is per run, not per reason

**STOPPED is a run-level count, 0 or 1:**
- it is **1** if some attempted request ended in a stop outcome;
- otherwise it is **0**.

**Each SKIPPED request has exactly one reason:**
- `AFTER_STOP` follows a STOPPED request, so the run has STOPPED = 1;
- `CUMULATIVE_CAP_PRECHECK` and the `*_BEFORE_CONNECT` reasons can occur with STOPPED = 0, when no request was attempted or every earlier one was OK_RECORDED.

**Valid N = 2 example:** request 1 is HTTP 404, so HTTP_STATUS_STOP and STOPPED = 1. Request 2 is SKIPPED with `AFTER_STOP`. Then OK_RECORDED 0 + STOPPED 1 + SKIPPED 1 = 2, and attempted = 0 + 1 = 1.

**`05`'s "STOPPED is 0 in each case" is withdrawn.**

## C-3 (F3): N = 1 and the G2 status

**The problem:** with **N = 1**, B-1 item 1 ("G2-W evidenced: yes or no") **is slot A's outcome class.** With N = 2, "no" combined with a stop on request 1 is also slot A's outcome.

**Therefore B-1 item 1 is no longer tracked by default.** It is tracked **only if D-8 names it**. Otherwise the tracked G2 record states only:
- "G2-W pilot executed; closure status recorded outside Git; see the human-held record";
- the cohort and policy hashes.

**D-8 recommendation:** name item 1, so that the G2 closure status (closed for G2-W, partly closed overall, or still open) can be tracked. The fact disclosed is coarse: whether a public works summary was retrievable for a pilot iD whose raw value is already tracked in S1. It is a decision under D-5b. The human may instead keep it outside Git.

## C-4 (F4, INFO): carry B-1 into the later orders

**The I1, H-OR-5, I3 and I4 work orders must state** that B-1 applies to **every** tracked surface:
- the stored code-reviewer reports;
- captured stdout and gate logs under `docs/agent-runs/**`;
- commit messages;
- **the D-7 batch-kind manifest record.**

**The new checker must not copy the 3I pattern** that records a per-request outcome in the manifest (`validate_manifest.py:4352`; DEC-3 text at `manifest:56`). The new kind's manifest record holds only the B-1 items.

**The H-OR-5 review checks this explicitly.**
