# Record 127: code-reviewer 5A-CR-11 — U4 A2 repair re-review (record 123): REQUEST_CHANGES (text only)

Stored by the orchestrator. Order `124`. Read-only; Read and Grep only; nothing under `datasets/cache/**` or the gold directory read.

**Summary:** all 11 record-110 findings closed by code a test exercises (M1 capture :297-319, :378, :451-469, :530-531, :607-608, :768-776, validator :4877-4882, tests :480-500, :622-656, :914-943, :1171-1204; M2 no code path, text removed; M3 finalizer :107-150, :204-218, test :758-785; M4 capture :632-637, tests :859-873; M5 tests :564-615, :875-912; L6 :234-245, :501-514 etc., tests :816-848, :684-696, :1101-1116; L7 finalizer :185-202, tests :787-814; L8 transport :106-139, :218-226, capture :409-417, tests :587-599, :952-1048; L9 capture :716-717, validator :6323-6324, tests :176-182, :1092-1099; L10 capture :543-544, :556-561, :765-767, tests :658-682, :1153-1161; N11 capture :200-206, transport :49, :55, tests :281-294, :1193-1204). Six independent questions: no unsafe path (gate before transport build :813-821; caps prechecked, no retry, create-exclusive marker; no publication after a stop; no response text echoed; transport refuses `api_key`, `mailto`, `email`, `cursor`; capture writes only under the cache dir).

## Findings

1. **LOW, blocking (order/code mismatch):** WRONG_MEDIA_TYPE (capture :448-450, test :552) is reachable but missing from draft order item (6) (record 123), the order yaml stops (:47, despite :7-8 claiming the list is what the code enforces), policy `stops` (:113) and the capture docstring (:28-38). PLAN_REFUSED (capture :580-582, :671-673) is also unlisted; unreachable under the bound policy (30 × 3 = 90 GETs, ≤ 9,000 records, seed bound) — one sentence suffices. Failure input: R1 answered 200 `text/html` → Stage R stops WRONG_MEDIA_TYPE under an order that does not name it. No safety impact (code stricter than text). Fix: add both, re-pin policy and order.
2. LOW: docstring :35 names CREDITS_DISAGREE, which nothing implements (`parse_credits` :301-305 never compares header and `meta.cost_usd`).
3. LOW: an internal error in `Capture.get` after the transport returns (e.g. `int(response.status)` :404) leaves the request unlogged (test :684-696: `get_attempts` 1, no log line; `amend_open` :495-498 may append a `content_outcome` for an unlogged seq). Publication still refused. Fix: catch-all in `get` calling `finish(entry, …, "INTERNAL_ERROR")`; test asserts the log.
4. LOW: `grouped_counts` (:269-285) never checks an outer group count against the sum of inner year counts; a partial inner level would make a stratum 0 pages, never requested, and PLAN_DRIFT could not fire. Fix: stop INVALID_ENVELOPE (or flag) on mismatch.
5. NIT: item (7) "Otherwise it records publication REFUSED" — when Stage F never started, finalizer :185 writes no `stage_f` section.
6. NIT: publication not atomic (minimized file :217 before sidecar :218); fails closed on rerun (:166).
7. NIT: validator `check_venue_year_order` (:900-926) does not bind `executor`; an ISSUED order could still read NOT_CHOSEN (yaml :29).
8. NIT: header-phase `TransportFailure` from `request()` recorded as CONNECT_FAILED (:398-401), not PROTOCOL_ERROR.

**Strata-order risk (reviewer):** order does not change the outcome — a higher sample price stops Stage F with CREDITS_OVER_PLAN and consumes the batch unpublished whether sampled strata run first or last; running them first saves only wasted list GETs (≤ ~89 credits, ~$0.009), time, and retained unused raw bodies. Not blocking. Mitigation: the Stage R plan shows which strata are sampled and the human can decline Stage F at pin confirmation; item (1) should say so.

**Risks (reviewer):** deleting the ignored marker between Stage R completion and pin CONFIRMED would let Stage R run again (order forbids; code does not prevent); sample price undocumented; records 90, 94, 110, 111 must be committed with the package; OA-D7 unread; OA-API-KEY-DECISION open.

NEXT: dataset-engineer repair (order `128`), then a narrow code-reviewer re-review, then the human's issuance decision.
