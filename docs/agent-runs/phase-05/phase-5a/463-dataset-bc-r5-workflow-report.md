# Record 463: dataset-engineer 5A-DSE-BC-R5 — BC-R5-1..8 within the exact b2 workflow (human order 453 §3): COMPLETE (documentation only)

Stored by the orchestrator. Order `457`. datasets/** only; no network, no OpenAlex request, no b2 issuance or execution.

**Orchestrator verification (observed):** api-capture.md d1c33101… (was 2aa4bb96… — on the b2 execution-pin list), README.md abd32fbe… (was 27671c43…); `git diff --stat -- datasets` 2 files, +68/−1 (diff stored as `463-dataset-bc-r5-docs.diff`); unchanged capture 45574846…, finalizer 8041ff20…, validator 11d7a1a2…, builder 6d1e1f7c…, transport 3bb69d0b…, manifest 3f4836ab…, LICENSES c42da205…, b2 DRAFT order bbc5173d…; only the b1 cache directory exists; no test or capture process left.

**Permission denial (recorded, not routed around):** one of the owner's Bash calls combined the validator, the dry runs and the capture's Stage R execute form with the b2 DRAFT id; the auto-mode classifier denied it as a real-world transaction. The owner did not retry the execute form. (The capture refuses a DRAFT batch before building any transport — pinned by TrackedB2Tests — but the attempt is disclosed here because human order 453 authorizes no OpenAlex request.)

**Result:** no BC-R5 item makes the issued workflow behave wrongly; no code changed. **BC-R5-3 affects the close of the workflow:** a Stage R that completes (or stops with 0 GETs) has no tracked EXECUTED form, so after a completed Stage R without Stage F the manifest cannot record b2 as consumed; the human must decide how that is recorded before any deletion (owner suggests b2's issuing record). Next: code-reviewer review of the two doc changes with the b2 proposal.

## Owner report (verbatim)

STATUS: COMPLETE
OWNER: dataset-engineer
WORK ORDER: 5A-DSE-BC-R5, /home/namkhanh/ScholarChain/docs/agent-runs/phase-05/phase-5a/457-dataset-bc-r5-workflow-order.txt (human order 453 §3). Background records 373, 416, 420 and 453 were read. Only datasets/** was written. I made no network or OpenAlex request, ran no sbt, did not issue or execute b2, did not touch b1's cache, order or record 206, did not touch `datasets/tests/_egress_guard`, used no scratchpad or redirected output, ran no search outside the repository, and read nothing under the gold directory.

SUMMARY
- None of BC-R5-1..8 makes the issued b2 workflow behave wrongly, so I changed no code.
- I documented how the reviewed code behaves in that exact workflow in `datasets/schemas/api-capture.md`, as a new subsection with workflow steps W1–W6 and one bullet per item. I added a one-line pointer in the README's builder row.
- One item, BC-R5-3, affects the workflow at its close. It needs a human decision (below). It is not a defect in W1–W5.

THE WORKFLOW (as documented)
- W1: builder `--fill`, with the actual UTC date, b2's own issuing record, executor orchestrator and retention until 2026-11-26.
- W2: validator.
- W3: the executor's checks before the run, including the same-day credit check.
- W4: capture `--stage-r --execute --batch-id <b2 id>`, run once.
- W5: finalizer `--finalize --batch-id <b2 id>`.
- W6: files kept until 2026-11-26. Deletion is a separate human step, and Stage F is not authorized.

PER ITEM
- BC-R5-1 (GIT_* subset rule): not reached. No script in datasets/scripts imports the guard (grep came back empty). It applies only to the test runs that gate the package.
- BC-R5-2 (BC-R4-2 options): not reached. It is the TLS helper plus the guard, which sit with factory-engineer and the human (order 456). I did not touch it.
- BC-R5-3 (EXECUTED form): reached after W4, by the reviewed manifest change that records the run. This is the workflow-affecting item.
  - If Stage R stops: b2 is recorded EXECUTED in b1's form, with stage_f NOT_RUN. Readiness then shows CONSUMED, with PIN_NOT_CONFIRMED still listed beside it.
  - If Stage R completes (`stopped_by` null, exit 0, the success path of a Stage-R-only order): no tracked form exists, because `run_state` must be STOPPED. A Stage R that stops with 0 GETs also falls outside the form, since get_attempts must be 1–6.
  - In the completed case b2 stays ISSUED. The capture refuses a second Stage R only because b2's directory holds files, while the validator keeps reporting Stage R NO_VALIDATOR_BLOCKER, because it never reads the cache.
  - So until the pin is CONFIRMED or a completed-Stage-R form is defined, the Stage R files are the only evidence that b2 is consumed.
  - Decision needed before any deletion at or after the retention date: how a completed Stage R that Stage F does not follow is recorded. Suggested place: b2's issuing record.
  - Failing input, for the close-out only: a completed Stage R report plus a manifest `execution.stage_r.run_state: COMPLETE`. The validator refuses it with OPENALEX_VENUE_YEAR_BAD_EXECUTION, as pinned by test_openalex_venue_year.py:2444 and :2493.
- BC-R5-4 (BD-1 scope): reached at W1 and W2.
  - Both refuse b2 citing record 206 (b1's issuance and resolution), by path or by sha256.
  - The builder writes the one record in 4 places, which is allowed.
  - Records 94, 90 and 80 are shared fixed references and are not compared; record 358 §B belongs in b2's record.
  - Retention dates are not compared. b1's `until` is also 2026-11-26 (observed), so the equal date is allowed.
  - The record's sha256 is fixed at W1 and the validator re-verifies it, so the record must be final before W1.
- BC-R5-5 (BD-2 same-day check): reached at W3 as a check the orchestrator makes; it is not in code.
  - Tracked records list only 10 credits on 2026-11-09. For the 2026-11-10 or a later run: 112 + 0 ≤ 1,000.
  - A run that starts near 00:00 UTC must be checked for both days (at most 6 GETs with 60 s deadlines).
  - Observed in memory: CREDIT_HEADROOM thresholds are 12, 2, 1 and 0 after R1–R4, and they do not reserve the 90-credit Stage F ceiling. CREDIT_CAP's projection is exactly 112 at each request. Both are correct for a Stage-R-only order.
- BC-R5-6 (D13 edges): only b2's canonical id is reached.
  - The capture dry-run edge was already fixed by work order R6 (record 385). Observed: the b2 id plan exits 0, and the `-b02` id exits 2 with a usage message.
  - The unbounded digit count of N and `finalize(batch_id=None)` are not reached. W5 always passes `--batch-id`, and `--batch-dir` is not used.
- BC-R5-7 (N from the caller): reached at W1 through the builder constant `BATCH_NUMBER = 2`. The human gives only the date. Observed: `batch_identity` returns the expected ids for 2026-11-10 and 2026-11-11.
- BC-R5-8 (generic refusal text): reached only by another W4.
  - After an EXECUTED record: "batch_state is EXECUTED: only an order the human ISSUED is executable", exit 4, before the order, policy or export is read and before any transport.
  - Before that record: "stage R already ran (…)", exit 4. The transport object is built first in this case, but it opens no connection.

FILES CREATED: none
FILES MODIFIED (sha256, previous value in parentheses):
- /home/namkhanh/ScholarChain/datasets/schemas/api-capture.md d1c33101febb448b7b6c53b220313a86e2f60e526bfb305a599f52138a41897a (2aa4bb96…). This file is on the b2 execution-pin list, so §4 must use the new hash.
- /home/namkhanh/ScholarChain/datasets/README.md abd32fbec9366aa40282860980b2f610b7d101275793061e9f33602dd82011cf (27671c43…)
- `git diff --stat -- datasets`: 2 files, 68 insertions, 1 deletion.
Unchanged (observed, first 16 hex): capture 4557484632036506, finalizer 8041ff2062e3de32, validator 11d7a1a205316311, builder 6d1e1f7c5cac732c, transport 3bb69d0bdf41012c, manifest 3f4836ab09b8910a, LICENSES c42da205130f8919, b2 DRAFT order bbc5173dffcece18, b1 order 3ab7b94943622ca4. The only directory in the cache is b1's.

COMMANDS RUN
- `python3 -I -B datasets/scripts/validate_manifest.py`: STRUCTURAL VALIDITY: PASS, EXIT CODE: 3.
  - b1: "NOT_EXECUTABLE (2 blockers; batch_state=EXECUTED; stage_r=NOT_EXECUTABLE; stage_f=NOT_EXECUTABLE)", with CONSUMED and PIN_NOT_CONFIRMED.
  - b2: "NOT_EXECUTABLE (4 blockers; batch_state=DRAFT; …)", with NOT_ISSUED, RETENTION_NOT_SET, OPEN_DOCUMENTATION_ITEMS (OA-D2, OA-D7) and PIN_NOT_CONFIRMED.
- Capture and finalizer plan-only dry runs with the b2 id: exit 0. Capture dry run with the `-b02` id: exit 2.
- In-memory `batch_identity` and credit-threshold checks.
- `ast.parse` of 82 files in datasets/scripts and datasets/tests: OK.
- Full suite `python3 -B -m unittest discover -s datasets/tests`, run in the background and waited on until it finished; nothing is left running.

TEST RESULTS: "Ran 1725 tests in 1013.293s", "OK", "inventory matches", exit 0.
VALIDATION RESULTS: manifest structural PASS (exit 3, as expected); all scripts parse; no checksum changes outside the two docs.
DATASET SNAPSHOTS / CHECKSUMS: no new data. b1's cache is untouched, and no b2 directory exists.
UNRESOLVED LICENSE QUESTIONS: OA-D7 (the privacy policy is still unread) and OA-D2 both need b2's own ruling. The CC0 abstract-reconstruction question and OA-API-KEY-DECISION are still open.

ASSUMPTIONS: "the exact b2 workflow" is W1–W6 as listed in the order. The post-run manifest record and deletion count as the workflow's close.
RISKS:
- The BC-R5-3 close-out gap above.
- The validator does not compare `retention.until` with the run date, so the executor must run Stage R on or before 2026-11-26. This is an observation only, not changed (optional hardening is out of scope).
- Record 420's L4 is still open: earlier doc text names the proposed b2 id, and it goes stale if b2 is issued later. My new text does not depend on the date.
MANUAL ACTION REQUIRED:
- Human: decide how a completed Stage R without Stage F is recorded before any deletion. This can go in b2's issuing record.
- Orchestrator: update the api-capture.md pin in the §4 package.
- Permission denial (recorded, not routed around): one Bash call that combined the validator, the dry runs and `capture … --stage-r --execute --batch-id <b2 DRAFT id>` was denied by the auto-mode classifier as a real-world transaction. I did not retry the execute form. The validator and dry runs were then run without it. The DRAFT refusal it would have shown is covered by test_openalex_venue_year_b2.py TrackedB2Tests (in the passing suite).
BLOCKED-ON OWNER: none
BLOCKED-ON EVIDENCE: none
NEXT GATE: code-reviewer review of the two doc changes, then manifest review; the human's BC-R5-3 close-out decision before b2 issuance (§4).