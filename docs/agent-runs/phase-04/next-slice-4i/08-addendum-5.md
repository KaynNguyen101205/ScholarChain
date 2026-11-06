# 4I planning addendum 5: resolution of plan review 05 (orchestrator)

**Review:** code-reviewer 4I-PLAN-REVIEW-5, verdict **REQUEST_CHANGES** (2 LOW, 1 INFO).
- **Confirmed:** §E-C's outcome model is complete. Every N ≤ 2 sequence satisfies the identity and FC-5; every outcome maps to exactly one term; the Git default discloses no per-iD outcome; it is consistent with A-1, A-2, A-12, B-3 and C-4; no raw ORCID iD.

**This addendum amends `07`, and wins where they differ.**

## F-1 (F1, LOW, blocking): what §E-C supersedes, and what D-6 ratifies

**The supersession clause** of `07` (its line 9) is narrowed. **§E-C supersedes only:**
- `03` §5's stop list and accounting identity (`03-plan.md:134-149`);
- `03` §7's reporting;
- `04` A-6 and A-8;
- `05` B-1 and B-2;
- `06` C-1 to C-3.

**`03` §5's request, timeout and byte limits stay governing** (`03-plan.md:119-132`):
- at most N GETs, one per iD;
- concurrency 1, at least 5 s between request starts;
- no retries, pagination, redirects, cookies, credentials or tokens;
- a generic User-Agent with no contact address;
- verified HTTPS to the ORCID public-API host only, with path and media type OPEN until D-4;
- timeouts: connect 15 s, read 30 s, overall deadline 60 s;
- 1,048,576 B per body and 2,097,152 B cumulative, with the pre-check and the allowance enforced on every read.

**Two outcomes named in §E-C C.2 are defined as follows:**
- **`FORBIDDEN_KEY`** (from `03-plan.md:142`): any person-section key; any visibility value other than public; any credential or token key. The exact key names are OPEN until Q5.
- **`ERROR_ENVELOPE`:** an HTTP 200 whose JSON is the provider's documented error object rather than a works summary. The exact shape is OPEN until Q1 or Q2. Until it is documented, a 200 body that lacks the documented works-summary top-level keys is `ERROR_ENVELOPE`.

**D-6 now reads:** "the `03` §5 limits (`03-plan.md:119-132`) and the `FORBIDDEN_KEY` and `ERROR_ENVELOPE` definitions of `08` F-1, plus the §E-C outcome model (C.1 to C.3)."

## F-2 (F2, LOW): records that survive stage I6

**D-5c now covers both outside-Git records:**
- the ignored-cache batch record, raw bodies and `requests.jsonl`;
- **any human-held record of per-iD results** (C1 to C7).

Both get a concrete retention period and deletion trigger, **or** the human states an exemption and its reason.

**I6 also produces one minimized surviving record,** kept outside Git under D-5c's rule. It holds:
- the deletion scope (paths and hashes of what was deleted);
- the deletion date and approver;
- the batch-record hash;
- the G2 closure status, if D-8(a) tracked it;
- **no raw body, no raw iD, no name.**

This satisfies the data-destruction rule ("named scope and retained evidence", `docs/agents.md`), and gives the D-8(a) G2 status and the Git deletion confirmation a surviving referent. Its hash may be added to the I6 Git confirmation **only if D-8 names it**.

**Carry forward:** the D-5c decision text and the I1 order state this.

## F-3 (F3, INFO): wording and batch-record entropy

- **C.4 item 1 now reads:** "**The 4I execution order was run; closure status recorded outside Git**". This holds even if no request was attempted.
- **The I1 order requires** the batch record to contain a random **128-bit nonce**, generated at execution and never in Git, plus exact timestamps. That keeps the single tracked batch-record hash opaque even for a minimal or deterministic outcome.
- dataset-engineer owns the batch-record format.
