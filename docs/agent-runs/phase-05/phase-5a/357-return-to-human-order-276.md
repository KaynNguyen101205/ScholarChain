# Record 357: return to the human — human order 276

Prepared by the orchestrator, 2026-11-09. HEAD `96372a83d1b65543f0aa18bcaacf2d25947b051b` (C3), not pushed (`main` ahead of `origin/main` by 4). No OpenAlex request, no b2 issuance, no AWS. Gold stays 24 reviewed, shortfall 176. b1 cache unchanged (62f96710 / bff0f5c5 / 8007143d), only b1 cached. Policy still DRAFT `aaf3c621…265e`.

## §3 C3 — DONE (record 277)

Secret screen passed (0 keys/tokens/assignments; 2 address hits = the public commit-attribution address; 0 held-out IDs; 0 gold/return refs; 11 private-field-name hits are field names only, the same in HEAD). C3 = `96372a83…` on parent `4255f3b2…`, exactly the 36 approved paths and record 227's message; blobs and index verified; not pushed.

## §2 A2 — b2 readiness: production repair ready; test-guard decisions open

- **Production code (reviewed APPROVE, records 300, 327):** transport `3bb69d0b…`, capture `be60dd29…` (comment-only after review), finalizer `83d1f836…`, validator `7e8d7583…`. Record 241 findings 1-6, record 242's credit-header check, per-batch generalization, URL `fullmatch`, finalizer `--batch-id` check all done; production endpoints/limits unchanged; b1 and b2 state proven independent and b1 still consumed (records 293, 312).
- **Test-only network guard (records 346, 351, 356):** a runtime egress guard now refuses every in-process non-127.0.0.1 socket operation in the datasets tests (full suite 1688 OK, owner and orchestrator rerun, record 356). Code review's last round (351) found 5 bypasses needing deliberate test edits; all fixed in record 356, which needs your choices BC-R4-1/2 before tests/datasets can run again, then a re-review.
- **Order 347 (test-engineer)** was stopped by a safety classifier (record 350); not re-issued or reworded.
- **Draft b2 issuance proposal (grants nothing):** batch `openalex-venue-year-<D>-b2`, D a UTC date you choose, not 2026-11-08 (one batch per order); order `datasets/acquisition-orders/openalex-venue-year-<D>.yaml`; own manifest entry DRAFT → ISSUED with its own issuance record; cache `datasets/cache/openalex/openalex-venue-year-<D>-b2/`; same policy `1c010d5c…`, strata `d777ed72…`; code pins as above (after the guard re-review); Stage R ≤ 6 GETs (4 planned), 4 MiB/body, 8 MiB cumulative, 22 planned credits; Stage F only by a separate order (≤ 90 list + 10 single GETs, 9,000 records, 56 MiB); 1.0 s spacing; 15/30/60 s timeouts; no retry/resume; ≤ 112 credits per batch. **Execution day:** a UTC day after b1's Stage R day; **b1's 10 billed credits:** counted against the 1,000 keyless daily budget (10 + 112 ≤ 1,000), never against b2's 112 cap (inside the cap Stage R would stop before R1). Not authorized: AWS, API key, contact address, cap increase, b1 retry.

## §1 Obligation 4 — executable contract results (all DRAFT-bound, synthetic only)

- **Shared model (core and core212, records 291, 315, 332, 353; reviews 301/302, 319/320, 335/336, 355):** md2/`match-decision-v2`, derived decisions, membership, `rqi1` review items, count table, Dc, run config, resolution-run completion, `resolution-run-outcome-v1`, the one shared `ResolutionOutcomeRule`, strict-UTF-8 entry points, deep-nesting fix, Java-serialization fix. 27 frozen vector files (generator `--check` 0 differ). Orchestrator reruns: Resolution* + JavaSerializationSpec 617/617 in each variant. `sbt check` (owner, latest): core 2400, core212 2400, contractTests 932, hadoop 2088, sparkAnalytics 160, all passed.
- **Hadoop gate (records 321, 337; reviews 328, 341; JOBS.md `46775a8d…`):** decision-run gate (java.nio, no-follow, bounds, run-directory pre-read), production accepted set empty, test-only set (F-17) on the Test classpath, buildable F-17 regressions passing (DRAFT refused [X-9]; no real path reaches the test set). Orchestrator rerun 58/58. Pending: `openResolution` (I2b) and the J11 driver (I3, needs domain's pure X-rule/T-14 functions and your W-3 decision); 4 F-17 regressions wait for I3, 1 for I2b.
- **Spark reader (record 343; review 349):** Scala 2.12 on core212 only; readers (a)-(g); shared outcome rule; production accepted set empty; frozen graph-export parser untouched. Orchestrator rerun 63/63.
- **Not done:** test-engineer binding of the reference to the implementation; a core212 binding needs a constitutional decision (CLAUDE.md: only `sparkAnalytics` may depend on `core212`). No acceptance status-line change is presented yet: the decisions below change the policy text, and I2b/I3 are unbuilt. No real researcher count exists or is claimed.

## Decisions for you

**Policy (one ER DRAFT wording revision follows; it changes the hash and needs your re-approval):**
1. **W-3 relative slot runDir** (record 288): R-W3 absolute-only, operational stop (ER recommends) or R-W3d resolve against cwd (wording only).
2. **B-1 run-config "unreadable"** (records 301, 336): Option A (ER recommends) or B; **BH-1** pin the 64-level nesting limit (ER recommends).
3. **Run-directory pre-read** (record 342): H2 required for every reader (ER: yes); **BD-RDL** follow links (ER: adopt); H4 fix the false "no open blocks" text and add residual (6) (ER: approve).
4. **BD-1** reader binds the outcome's completion SHA-256; **BD-2** J10 outcome bound to Dc's hash (both not adopted by hadoop; ER does not require BD-1).
5. **BD-3** public readers also enforce `_SUCCESS`/no-unlisted-files (record 298, 306).
6. **BD-F7** F7 in-run check without the staged-SHA requirement (record 321).
7. **BD-W9 / BD-W11** outcome-codec rules (record 337; ER neutral, mild adopt for W11).
8. **BH-S1** Spark reader lacks hadoop's upstream/Jobs steps; **BH-S2** local POSIX only (how Phase 6 reads published runs on EMR); **BH-S3** sidecar type check (record 343).

**Code fixes outside the additive scope:**
9. **ID-1** existing hadoop gates decode non-strict UTF-8 (record 281) — authorize a hadoop fix of J01-J09 gate reading?
10. **D-2** frozen `authorship-v1` validator accepts Scala nulls and can write a fabricated `confidence: 0` (records 315, 319, 320) — may domain tighten it without a version bump (no wire change)?
11. **core212 test binding:** constitutional change to let a test project depend on `core212`, or another route?

**A2:**
12. **BD-1..BD-5** (record 293): b2 cites its own authority records; b1 credits/day (proposal above); b2 date; record b1 as EXECUTED via a reviewed b1-entry change; one structural issue blocks all venue-year entries. Plus: nothing stops a b2 entry citing b1's record 206 (record 312) — require per-batch authority records?
13. **`--batch-id`** accepts impossible dates, `-b0`, `-b01` — tighten?
14. **Guard choices:** BC-1..6 (record 322), BC-R3-1..9 (record 346), **BC-R4-1/2** (record 356, needed to run tests/datasets: recommend (c) GIT_* equal to the install snapshot, and allow loopback_tls's three exact openssl shapes), BC-R4-3..14, and accept the residual N5-N12 (or order further hardening from BC-R4-14).
15. **Order 347:** (a) narrow it to turning the 34 existing probes into regression tests of the guard (recommended), (b) rely on code review only, or (c) other.

## Commit packages (not staged; proposals when ready)

- **A2 repair:** datasets scripts/tests/schemas/README and tests/datasets (hashes in records 322, 346, 356, 312) — ready after BC-R4-1/2 and the guard re-review.
- **Obligation-4 implementation and evidence:** modules/core (13 + part-2 + serialization files; tracked diff record 353), modules/hadoop (record 321/337 files, JOBS.md), modules/spark (record 343 files), the policy (DRAFT), the reference tool and vectors, records 228-357 — ready after the policy wording revision and your decisions; held while DRAFT.
- Proof copies stay excluded and in place.

## Process deviations this segment (recorded)

Stray background searches by hadoop (record 321) and entity-resolution-engineer (record 342), and domain's redundant waiter loops (record 291) — the orchestrator stopped the lingering ones; test-engineer's run stopped by a safety classifier (record 350); none bypassed a denied operation.
