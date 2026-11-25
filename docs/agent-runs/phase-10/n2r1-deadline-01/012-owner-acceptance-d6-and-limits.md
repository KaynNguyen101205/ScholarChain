# Record 012: owner decision — D6 + TD4r2 bounded local acceptance; decisions 1-6; finality limits from source

Author: orchestrator, 2026-11-18. No test rerun (documentation and acceptance only). No commit, merge, push, production
enablement, registry work, cloud execution or spending. No new implementation order. **Official B01/B2: NOT RUN.** P16 gold isolated.

## 1. Owner decision (verbatim)

-----BEGIN OWNER DECISION-----
OWNER DECISION — bounded D6 local acceptance

I accept D6 + TD4r2 as LOCAL PREPARATION ONLY against:

D6:
9ce86408b26b02180e890524eef40d1bce7449c142c4d1ba944a182bed59ff57

TD4r2:
1b6c695b77649516ee7a12eea350aacaf99f42fcecc0e0b1b4747f8ef0febc6a

Result record 011:
efb1cfc6b89846186c53380ab568b48e872b7fb7935e31fe06f3af6108c9b50f

Valid test log:
ee50318393bae50aa332242f93c02f0037f1d74e257823902a72ffc938a557c0

Acceptance covers the reviewed mappings, in-process finalization,
replay, race handling and outcome-record behaviour demonstrated by
the 309/309 services run. Run 011 remains invalid.

Decisions:
1. An invalid audit must not alter an otherwise valid mapped outcome:
   store the response final and omit the invalid record.
   RELEASED and runner exceptions returning 500 with key release remain
   explicit unresolved limitations, not accepted complete D13 semantics.
   Successful D13 release remains outside this authorization.
2. Approve no Retry-After on D13 503 responses.
3. Approve serving:null for a service-origin timeout without an observed
   P9 outcome.
4. Require an explicit origin in each outcome record.
5. Durable idempotency implementation remains a separate decision.
6. Acknowledge the existing TTL and single-process lifetime as current
   implementation limits. This does not weaken or amend r4.1 finality.

Record the exact TTL configuration, eviction behaviour and restart/
replica limitations from existing source. Do not invent a retention
guarantee.

Clarify whether failed record writes can still become visible later.
Preserve the earlier late-visibility limitation unless existing evidence
shows D6 removed it. Do not describe explain 404 as permanent otherwise.

Archive this decision and return its locator and full digest.
Include the full tested-composition manifest digest in the handoff.
No test rerun is needed solely for acceptance or documentation.

Notify P11 and P14 of this bounded acceptance and its limitations.
Their evidence remains producer-reported unless independently checked.
P11's authorized 24-path overlay is unchanged; this does not authorize
adding D4–D6 to its successor.

Keep the remaining fallback paths, durable-finality blocker and review
notes open. Do not start a new implementation order.

No commit, merge, push, production enablement, registry work, cloud
execution or spending. Official B01/B2 remains NOT RUN.
P16 gold stays isolated.
-----END OWNER DECISION-----

## 2. Accepted scope and pins

| Item | Pin |
|---|---|
| D6 | `logs/D6-changed.sha256` `9ce86408b26b02180e890524eef40d1bce7449c142c4d1ba944a182bed59ff57` (bytes `candidate-D6/`) |
| TD4r2 | `logs/TD4r2.sha256` `1b6c695b77649516ee7a12eea350aacaf99f42fcecc0e0b1b4747f8ef0febc6a` (bytes `candidate-D6/`) |
| Result record | `011-d6-mapping-finality-result-and-review.md` `efb1cfc6b89846186c53380ab568b48e872b7fb7935e31fe06f3af6108c9b50f` |
| Valid test log | `logs/013-R2-D6-TD4r2.log` `ee50318393bae50aa332242f93c02f0037f1d74e257823902a72ffc938a557c0` (exit 0, 36 suites, 309/309, `services` project only; not a repository gate) |
| **Tested-composition manifest** | `logs/R2-D6-TD4r2-state.sha256` **`e7cb8f1d597cf668d20f46df95bcc527be5fb2c436768ab10d473bcb750928bf`** (12364 files: pinned Snapshot E minus 35 constitution/settings files + P9 N2r1 + N3-final + TN2 + D2 + TD1 + D4 + D5b + TD3r1 + D6 + TD4r2; without F3) |
| Invalid | run 011 (`logs/011-R2-D6-TD4.INVALID`) |
| Status | **LOCAL PREPARATION ONLY.** Covers the reviewed mappings, in-process finalization, replay, race handling and outcome-record behaviour |

## 3. Decisions 1-6 as recorded

1. **Approved:** an invalid audit does not alter an otherwise valid mapped outcome — the response is stored final and the invalid
   record omitted. **Not accepted as complete D13 semantics:** RELEASED and runner exceptions returning 500 with key release remain
   explicit unresolved limitations. Successful D13 release remains outside authorization.
2. **Approved:** no `Retry-After` on D13 503 responses.
3. **Approved:** `serving: null` for a service-origin timeout without an observed P9 outcome.
4. **Approved:** an explicit `origin` is required in each outcome record.
5. Durable idempotency implementation remains a **separate decision** (blocker 1 open).
6. The existing TTL and single-process lifetime are **acknowledged as current implementation limits**; this does **not** weaken or
   amend r4.1 finality.

## 4. Idempotency retention, eviction, restart and replica limits (from source; no retention guarantee)

Source: D6 composition (`/home/namkhanh/ScholarChain-p10-n2r1/modules/services/src/main/scala/scholarchain/services/`).

- **Configuration** (`common/Config.scala:123-124`): `SCHOLARCHAIN_IDEMPOTENCY_TTL_SECONDS` default **86400**, allowed range
  **60-604800**; `SCHOLARCHAIN_IDEMPOTENCY_MAX_ENTRIES` default **10000**, range **1-100000**. `SCHOLARCHAIN_JOB_TTL_SECONDS` must be at
  least the idempotency TTL (`:127-129`). The store is built as `new IdempotencyStore(ttlSeconds * 1000, maxEntries, clock)`
  (`query/QueryApi.scala:40`).
- **Storage:** a process-local in-memory `mutable.HashMap` guarded by `synchronized` (`query/IdempotencyStore.scala:32-37`).
- **Expiry:** a stored entry expires `ttlMillis` after the moment the outcome was stored (`complete`, `:72-75`:
  `expiresAt = clock.millis() + ttlMillis`). In-flight (reserved, not yet stored) entries never expire (`expiresAt = Long.MaxValue`,
  `:35`).
- **Eviction:** lazy — expired stored entries are removed only when `reserve` runs (`evictExpired(now)`, `:42-49`); there is no
  background sweep. `release` removes a reservation (`:80-84`); `evictJob` removes entries referring to an evicted async job (`:87-90`).
- **Capacity:** when the map holds `maxEntries` entries, a new key is refused with `IdemDecision.Full` (HTTP 503
  `IDEMPOTENCY_STORE_FULL`) carrying a wait computed from the soonest stored expiry (minimum 1 s; 1 s if none is stored)
  (`:59-62`). Existing entries are **not** evicted to make room; a stored outcome is never displaced before its TTL.
- **Restart:** all entries, stored outcomes included, are lost when the query-api process stops. A same-key request after a restart
  is treated as new and re-runs P9; it can produce a different final outcome. The service declares this in its readiness
  limitations (`query/QueryApi.scala:24`: "idempotency records are process-local: a restart forgets them and replicas do not share
  them (replacement: D-P7)").
- **Replicas:** entries are not shared between processes; a same-key request reaching another replica re-runs P9.
- **Clock:** expiry uses the service clock's wall milliseconds (`clock.millis()`); a wall-clock change shifts expiry accordingly.
- **No retention guarantee** beyond the above is claimed. Finality under r4.1 is unaffected by this record; these are
  implementation limits (decision 6).

The outcome **record** store is different: write-once files under the record directory (`common/RecordStore.scala`), which persist
across a process restart. After a restart, explain can therefore still return a record while a same-key replay is no longer
available and re-executes under a new query ID.

## 5. Can a failed record write become visible later? (D6 source)

Yes, in some cases. **D6 did not remove the earlier late-visibility limitation**; explain 404 after a reported write failure is
**not** necessarily permanent.

| Reported failure (`outcome_record_write_failed`) | Can the record appear later? | Source |
|---|---|---|
| `Timeout` **before** the writer's commit point (`guard.tryTimeOut()` succeeds) | **No** — the writer's `tryCommit` fails and it aborts | `common/RecordStore.scala:166`, `:285-288` |
| `Timeout` **after** the commit point (second bounded wait also times out) | **Yes** — `Files.createLink` can still complete after the failure was reported | `:285-293` |
| `InterruptedException` on the request thread while waiting | **Yes** — the write continues on the store pool thread and may commit | `query/QueryService.scala:454-457`; `RecordStore.scala:282` |
| `Conflict` from an `IOException` when the target exists | The record **already exists** (it may be this write's own link): explain may return 200 at once | `RecordStore.scala:172-174` |
| `Failed` (I/O before the link), `Aborted`, `Unavailable` (store breaker open) | **No** | `:166`, `:175`, guarded store |

In every case a record that does appear matches the stored client outcome (it is built before the finalization CAS). No atomicity
between the record store and the idempotency store is claimed.

## 6. Open items (unchanged by this acceptance)

- Fallback paths that release the key on the seam: RELEASED, runner exception, mapped-response build failure (`fallback500`),
  `final_response_missing` (fatal error only).
- **Blocker 1 — durable finality**: open; separate decision.
- Untested: request-thread interrupt flag restore; `fallback500` after a mapped-response build failure; invalid audit at unit level
  only.
- Pre-existing: safety-net `InterruptedException` releases the key (shutdown only); non-seam safety net non-CAS 500.
- DEADLINE_EXHAUSTED throwing-clock residual.
- Review notes open: CR-D3b N1, CR-D3b N2, CR-D5b N3; CR-D6b Info (assert `deadline_after_completion`; assert `failure` per mode).
- Async D13 budget OPEN; production serving, successful D13 release and official B01/B2 open.

## 7. Handoffs

P11 and P14 notified (planning only; P10 evidence is producer-reported to them unless independently checked). P11's authorized
24-path overlay (`8dc74af3…7236`) is unchanged; this acceptance does **not** authorize adding D4, D5b or D6 to its successor.
