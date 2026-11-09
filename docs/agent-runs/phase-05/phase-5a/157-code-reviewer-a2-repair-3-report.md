# Record 157: code-reviewer 5A-CR-19 — U4 A2 third repair re-review (record 153): APPROVE

Stored by the orchestrator. Order `154`. Read-only (Read, Grep); nothing under `datasets/cache/**` or the gold directory read. **The A2 local preparation package is approved by code review.** The order stays DRAFT, NOT ISSUED.

**Orchestrator post-review check (observed):** package hashes unchanged since review (diff `42336b06…`, transport `ce080e84…`, capture `72bdedad…`, order yaml `9f5002c6…`, policy `1c010d5c…`); local runtime `Python 3.12.3` (reviewer risk 4 requires ≥ 3.10).

## Confirmed

- **A. Record 143 finding 1 closed by tested code:** `sending` set at transport :245 just before `connection.request()` :246 (nothing between `connect()` :237 and :245 can raise OSError; deadline check :238-239 raises TimeoutError); except order HTTPException → TransportFailure (:248-250), TimeoutError re-raised (:251-253), other OSError → `RequestSentFailure` if sending else raw (:254-258); `RequestSentFailure` kind `protocol` (:88-91) → PROTOCOL_ERROR (capture :440-441); `RemoteDisconnected` caught as TransportFailure. No loop, retry or new network path; `gate`, `main`, `build_real_transport` untouched. Tests (`fake_https_connection` :382: real `HTTPSConnection`, only `connect()` replaced, no socket; not a NetworkInspection evasion) at :1248, :1262, :1274, :1283, end to end :829; they would kill flag-before-connect, flag-after-request and dropped-TimeoutError mutations.
- **B. NITs 2-5 closed:** `begin` refuses any entry (:389-392), test :805; `stopped_by_stop` (:580-583) detail only for INTERNAL_ERROR (`type(exc).__name__`, :446, :521), tests :739, :759, :767, :829, api-capture.md :129-134; api-capture.md :116-124 limit matches :528-543; item (2) and yaml :45 disclose the group_by dependency (~21 credits at R3, ~22 at R4).
- **C. "Whether the stopping request was sent" verified stop by stop** (pre-request caps :409-414; TRANSPORT_REFUSED transport :219-231; CONNECT_FAILED pre-`sending`; connect TIMEOUT :238-239; PROTOCOL_ERROR :434-443, :468-471; post-connect TIMEOUT :431-433, :455-457, :465-467; INTERNAL_ERROR :444-446, :519-521; answer-following stops; between-request checks :623, :711, :714, :718, :638, :686).
- **D. Credit sentence:** `parse_credits` only after the full read loop (:476); finalizer sums integer `credits_used` only (:94); pre-request CREDIT_CAP (:413) reserved the stopping request's planned credits; a stopped Stage R cannot lead to Stage F (`confirmed_plan` :823). Worst case 112 + one request's excess holds.
- **E. Record 153 order text item by item:** no order/code mismatch (items (1)-(9)).

## Findings (all non-blocking)

1. NIT (provenance): a request-phase TIMEOUT is logged with `http_status` null and detail "connect or response headers", and the detail is dropped (:431-433, :583); the log cannot show whether a TIMEOUT was during connect (no byte) or after (maybe billed); a PROTOCOL_ERROR line loses its original exception type. Credit worst case unchanged. Optional.
2. NIT: the "whether sent" sentence does not classify an INTERNAL_ERROR outside a request (:645-647, :736-738), which sends nothing. Optional wording.
3. NIT: "Credits are counted only from an answer that stated them before the stop" is loose: a 200 with `X-RateLimit-Credits-Used: 1` whose body read then times out logs `credits_used_header` (:450) but is not counted (:476). Conclusion correct, reason imprecise. Optional.
4. Risk: no Python version pin under `datasets/**`; before 3.10 `socket.timeout` is not `TimeoutError` (pre-existing). Run on Python ≥ 3.10 (local: 3.12.3).

**Standing risks:** CA-store failure labelled CONNECT_FAILED (no byte sent still true); nested group_by shape and sample price undocumented; OA-D7 unread; OA-API-KEY-DECISION open; records 90, 94, 110, 111, 127, 128, 143, 144, 153, 154 (and this record) to be committed with the package; yaml header comment cites order 128; the subprocess gate refusal last observed in record 139 (covered by AST identity and the in-process test).

NEXT: the human's issuance decision under a separate execution order (record 153 order text), with NITs 1-3 optional.
