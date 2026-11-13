# Record 013: work order R1 to code-reviewer (read-only)

Issued by the orchestrator under record 004 Step 5, launched concurrently with T1 (record 012).
Deviation from record 004: R1 starts before T1 finishes, so the first read is not anchored on the
independent test results; T1's report is sent to the same reviewer afterwards for the final verdict.

Scope: `build.sbt` (B1 diff, `gates/B1/build.sbt.diff`) and the 96 files under `modules/storage/`
listed in `gates/S2/r1-file-list.txt`, at baseline `234cc8cc`, uncommitted. Context: records 001-004,
009, 011; gate output under `gates/{B1,S1,S2}/`; `replay/four-store-replay.{json,md}`; core contracts.

Review dimensions: schema and key design per store; upstream compatibility with core (StableIds
reuse, no competing identity, canonical endpoint order, window/policy scope); provenance; failure
handling (retry classification and bounds, injectable clock, lost acknowledgement, batch
UnprocessedItems, no per-item batch conditions); replay and recovery (state-based idempotency, no
duplicate relationships or accumulated weights, completion pointer last, cross-store rule,
independence of the replay suite's expected values); fake faithfulness to record 003 and overclaiming
in STORAGE.md / HANDOFFS.md; cloud-disabled default; ownership and package scope; weak tests; TTL;
HANDOFFS row completeness. Verdict APPROVE or REQUEST_CHANGES with verified, file:line findings,
owner, and whether each blocks local Phase 7A acceptance.
