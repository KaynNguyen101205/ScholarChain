# Record 275: return to the human — human order 223 (§1–§4)

Prepared by the orchestrator, 2026-11-09. HEAD `4255f3b2b1d05eb6d2823fd5bb9f0089e48197f3` (C2, not pushed). **Nothing staged, committed or pushed.** No OpenAlex request since b1; no AWS. Gold stays at 24 reviewed (shortfall 176); no gold, packet, label or return file read in the engineering lane.

## §1 Obligation 3 — closed for its local scope (record 224)

## §2 A2 transport/capture — diagnosis, verified changes, b2 proposal (records 233, 241, 242)

- **Diagnosis (strong hypothesis, not proven):** b1 stopped PROTOCOL_ERROR because the transport closed the socket under a `Connection: close` answer whose body arrived after the headers (OSError errno 9 after 0 body bytes, header-stated credits 10). b1 preserved as consumed (cache hashes unchanged).
- **Verified changes (uncommitted):** transport `c2fbdcb3…`, capture `8ed8647e…`, `datasets/tests/test_openalex_venue_year.py` `66c3fc33…`, new `datasets/tests/test_openalex_venue_year_tls.py` `ea90448c…`, `datasets/schemas/api-capture.md` `30c7d920…`. Repair A (socket lifetime) and Repair B (early-ended Content-Length → IncompleteBody); diagnostics fields only. Datasets suite 1622 OK. Code-reviewer APPROVE (record 241); independent loopback TLS tests by test-engineer 37/37 (record 242, untracked `tests/datasets/`).
- **Recommended before b2 (one bundled reviewed change, needs your order):** record 241 findings 1–6 (narrow NetworkInspection exemption + `127.0.0.1` literal assertion; platform-tied classes; document Repair B outcome/credit changes; `fullmatch`; doc precision; full batch-ID prerequisite list), record 242's raw `credits_used_header`/`remaining_header` copy, and the batch-ID generalization (capture `BATCH_ID`/`CACHE_DIR`/`ORDER_PATH`; validator `OVY_BATCH_ID`/`OVY_ORDER_PATH`).
- **b2 proposal (separately issuable; grants nothing):** record 233 "HUMAN ORDER U4-A2-B2 (draft)" — new batch ID, order file, manifest entry and cache directory; Stage R ≤ 6 GETs, 8 MiB, 22 credits; Stage F only by separate order; ≤ 112 credits; run on a later UTC day or count b1's 10 credits; no API key, contact address, b1 retry or cap increase.

## §3 Obligation 4 — reconciled contract, final DRAFT policy, observed tests

- **Final policy (DRAFT, not effective):** `modules/entity-resolution/policy/researcher-resolution-v1.md` sha256 **`aaf3c621a68e7154af72764f4642442cf18c192b6d7442344f6278c6c8e5265e`**, 934 lines (untracked). Contract matrix: **Appendix A** (A.1–A.11). Chain since your order: 6c2b4d99 → A15 draft 6ddbf32d (228) → A15b 2372c6cf (243) → A15c 0525ade1 (249) → A15d 6b798b6c (259) → A15e aaf3c621 (269). Diffs stored for each step.
- **Items 1–9:** implemented as directed (code-reviewer records 246, 256, 265, 273; consults spark 236/254, hadoop 237/255/264, domain 239/257/266, test-engineer 238).
- **Reviews:** combined A15 REQUEST_CHANGES (246, 3 blocking: freeze rule, A14 annotations, staged copy) → repaired (A15c) → APPROVE (256) → consult findings incl. one domain contradiction (two outcomes for one input) → A15d → APPROVE (265) → A15e wording → APPROVE incl. the reference (273).
- **Observed tests (orchestrator reruns):** independent reference tool `6e4c72af…60b9`, vectors `c20e1784…32c6` (untracked): `selftest` **3490/3490**, `--check` matches (record 271); 526 SYNTHETIC vectors (99 complete, 390 refused, 37 operational stops); all **14 negative controls fail the gate** on the current bytes (record 274). No sbt-level implementation of obligation 4 exists yet.
- **DRAFT refusal holds:** no decision-run/resolution-run job, gate, runner, accepted-policy set (ACC) or `match-decision-v2` codec exists; ACC is designed empty while DRAFT, so X-9 refuses before any run directory (record 264).
- **Remaining limitations:** reader rules (strict UTF-8, byte bound, pre-commit reads) have no executable coverage until hadoop/spark reader specs exist; no vector combines X-15 with a failing invariant; outcome member names, `jobs` shapes and stop tokens are stand-ins until hadoop fixes JOBS.md (J10/J11, `resolution-run-outcome-v1`); domain must build `md2`, `match-decision-v2`, `resolution-run-completion-v1`, `resolution-run-outcome-v1` codecs and frozen wire vectors in both variants before acceptance; `CandidateFeature.value` is a 0..2^53 count (a scoring label needing other values must change it first).

## Decisions for you

1. **Accept researcher-resolution-v1?** Acceptance changes the bytes (Status row), so your acceptance must cite the exact final bytes; ACC, the Spark accepted set and the reference are then re-pinned (§12 :733). Record 265 finding 11: also cite the `modules/core` commit, or require domain's frozen wire vectors to cover every cited grammar.
2. **F-17 (record 237):** may synthetic tests run the commit step under a test-only accepted-policy set? The real-run path refuses either way.
3. **Sequencing after acceptance (orders not issued):** hadoop JOBS.md contracts (J10/J11 outcome, `jobs` shape, copy-pass stop reasons, `COMPLETION_ENCODE_REFUSED`, reader byte bounds) → domain codecs in `core` and `core212` → hadoop gates/jobs → spark reader. Bounded local synthetic implementation may proceed under DRAFT per §3.
4. **C3 (record 227):** 36-path allowlist (three issuance files, immutable record 206, replay and Stage R outcome evidence, process records). All 35 listed hashes re-verified unchanged today; obligation 4 and the A2 diagnostics are excluded. The secrets screen was blocked by the guard and needs your check. Approve staging and commit?
5. **A2:** order the bundled pre-b2 change? Then issue b2 separately?
6. **Proof copies** (~830 MB under `datasets/target/5a-dse8|5a-dse9`): keep or authorize cleanup.
7. **Records 228–274** (this order's evidence, untracked) and the A2 diagnostics/tests need their own commit packages when you want them.

## Process deviations this segment (recorded)

ER scratch edit scripts (243); test-engineer redirected selftest file deleted and heredoc edits (248); domain's stray background `grep -r` stopped by the orchestrator via TaskStop after the agent reported (266, 268). None bypassed a denied operation.
