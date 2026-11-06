# 4I planning addendum 4: resolution of plan review 04, and the consolidated final definitions (orchestrator)

**Review:** code-reviewer 4I-PLAN-REVIEW-4, verdict **REQUEST_CHANGES** (2 LOW, 2 INFO). The reviewer found no other contradiction across `00`-`06`.

**This record has two parts:**
- **E-1 to E-4** resolve the findings.
- **§E-C states the final request-outcome model and the Git defaults in one place.**

§E-C supersedes every earlier statement of the same rules: `03` §5 and §7 reporting, `04` A-6 and A-8, `05` B-1 and B-2, and `06` C-1 to C-3. Where any earlier text differs, **§E-C governs.**

## E-1 (F1, LOW): no outcome leak through integrity pins, deletion records or timing

- **B-1 item 4 is withdrawn,** together with any other pin per raw body. The count of per-body pins equals OK_RECORDED.
- **The outside-Git record is pinned by one hash** of the **batch record**, which exists whatever the outcome.
- **The stage I6 deletion record in Git** carries only that batch-record hash and the deletion confirmation (date, approver). No per-file list or hashes.
- **Times in Git are dates only,** with no start, finish or duration. Exact times stay in the outside-Git record.
- Each of these may enter Git only if D-8 names it.

## E-2 (F2, LOW): skipped reasons after a pre-connect stop

**`AFTER_STOP`** now means: *a request not sent because an earlier request in the same run ended the run.* The earlier request may have:
- **stopped** (STOPPED = 1);
- or been **refused before connecting** with `INTERRUPTED_BEFORE_CONNECT` or `INTERNAL_ERROR_BEFORE_CONNECT`, in which case STOPPED stays 0.

**Its STOPPED value** is whatever the earlier event set.

**Valid example:** N = 2; request 1 is `INTERNAL_ERROR_BEFORE_CONNECT` (SKIPPED); request 2 is `AFTER_STOP` (SKIPPED). Then 0 + 0 + 2 = 2, with attempted 0.

## E-3 (F3, INFO): the precedence lead-in

**`05` B-2's** "after a send starts" becomes **"after a connection attempt began"**. It is restated in §E-C.

## E-4 (F4, INFO): D-6's pointer

**D-6 ratifies the outcome model and stop list of §E-C below,** not the superseded A-6 text.

## §E-C: consolidated final definitions (governing)

### C.1 Terms

| Term | Definition |
|---|---|
| **Attempted** | a request for which a connection attempt to the ORCID host began: DNS resolution of the host or a TCP connect started |
| **OK_RECORDED** | an attempted request with HTTP 200, the allowed media type, a body within the per-body cap, a parseable JSON object, **not an error envelope**, an iD echo equal to the requested iD, and no forbidden key. The body is stored in the ignored cache |
| **STOPPED** | **run-level, 0 or 1.** It is 1 if some attempted request ended in a stop outcome (C.2). The body of a stopped request is **never stored** |
| **SKIPPED** | a request not attempted. **Exactly one reason** each (C.3) |

**Identity:** OK_RECORDED + STOPPED + SKIPPED = N, and attempted = OK_RECORDED + STOPPED.
- **Attempted and skipped are always distinguished** (FC-5).

### C.2 Stop outcomes (attempted requests), in precedence order

After a connection attempt began, the **first** applicable outcome is the STOPPED outcome:
1. `DNS_FAILED`, `CONNECT_FAILED`, `CONNECT_TIMEOUT`, `TLS_VERIFY_FAILED`;
2. `INTERRUPTED`, `INTERNAL_ERROR`, `TIMEOUT`, `PROTOCOL_ERROR`, `TRUNCATED_BODY`;
3. `HTTP_STATUS_STOP` (any status other than 200, including 3xx not followed);
4. `BODY_OVER_CAP` (declared or received);
5. `WRONG_MEDIA_TYPE`;
6. `MALFORMED_JSON`;
7. `NON_OBJECT_TOP_LEVEL`;
8. `ERROR_ENVELOPE`;
9. `ID_MISMATCH`;
10. `FORBIDDEN_KEY`.

### C.3 Skipped reasons (requests not attempted)

| Reason | Meaning | Effect on STOPPED |
|---|---|---|
| `CUMULATIVE_CAP_PRECHECK` | the pre-check refused the request | does not change it |
| `INTERRUPTED_BEFORE_CONNECT` | interrupted before any connection attempt | does not change it |
| `INTERNAL_ERROR_BEFORE_CONNECT` | an internal error before any connection attempt | does not change it |
| `AFTER_STOP` | an earlier request in the run ended the run, by a stop **or** a pre-connect refusal | inherits the earlier value |

**The first event that ends the run** (a stop, a pre-check refusal or a pre-connect refusal) makes every later request `AFTER_STOP`.

### C.4 What may enter Git (every tracked surface)

**Surfaces:** data files, manifest entries (including the D-7 batch-kind record), test fixtures, reports and records under `docs/agent-runs/**`, captured stdout and gate logs, stored reviewer reports, and commit messages.

**Default, without any D-8 naming:**
1. **"G2-W pilot executed; closure status recorded outside Git"**;
2. the cohort SHA-256, and the order and policy hashes;
3. **dates only**, with no times or durations;
4. **one hash of the outside-Git batch record**;
5. at stage I6, the deletion confirmation (date, approver) with that same hash.

**Only if D-8 names it, under D-5b:**
- (a) the G2 closure status (G2-W closed or not; G2 partly closed or still open);
- (b) the shape skeleton: key paths, JSON types, and the **set** of observed schema vocabulary values. No counts, lengths, identifiers, names, titles, URLs or dates;
- (c) any C1 to C7 figure, per-term accounting value or exact time.

**Never in Git:**
- a raw iD;
- any name (including source names), title, URL or put-code;
- contributor or affiliation content;
- a raw body;
- a per-body hash;
- any per-slot figure not named under D-8.

**Outside Git only** (a human-held record, or the ignored cache's batch record): every per-request and per-record result, C1 to C7 (`03` §7), the per-term values, and exact times.

## Decisions, final list (unchanged in order; recommendations per `05` B-4)

| # | Decision |
|---|---|
| D-1 | DEC-3 scope |
| D-2 | N |
| D-3 | Slot B (with D-2: one cohort SHA-256, `04` A-12) |
| D-4 | The official read |
| D-5a | Terms and license questions 1-3 |
| D-5b | License question 4 |
| D-5c | Retention period and deletion trigger |
| D-6 | **§E-C** caps, limits and outcomes |
| D-7 | Validator approach, with the checker holding only §E-C C.4 items (`06` C-4) |
| D-8 | **Which of C.4 (a) to (c) may enter Git.** Recommendation: (a) |
| D-9 | ER listing-check policy, and the `ORCID_WORK_CONFIRMED` rename |
| D-G2 | G2 closure scope |
| D-10 | Ratify H-OR-1 to H-OR-5 as amended. Execution only by a separate later order after the H-OR-5 APPROVE |
