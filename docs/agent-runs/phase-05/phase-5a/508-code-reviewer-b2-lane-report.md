# Record 508: code-reviewer 5A-CR-67 — b2 lane deltas before issuance: REQUEST_CHANGES (one documentation finding)

Stored by the orchestrator. Order `507`. Read-only; TestPki PEM files not opened; no gold read.

**Verdict: REQUEST_CHANGES.** Guard delta (item 1) and tests/datasets retarget (item 3) acceptable; record 490 pins correct. **M1 (MEDIUM, blocking):** the execution-pinned api-capture.md lists the finalizer (W5) as a step of b2's issued workflow, contradicting record 490 item (7) and human order 502 §3 — the orchestrator's own order 457 introduced that step (the orchestrator's error, acknowledged). L1 (test for the normpath check does not bite), L2 (README guard description stale), L3 (full-suite gate open on the stray bytecode cache), L4 (api-capture.md names the DRAFT id/path; stale after issuance), L5 (record 490 item (7) must return the planned Stage F strata), L6 (package tests skip after issuance). INFO: test_openalex_venue_year_b2.py:140 fails by design after Stage R; resolved-record substitutions listed.

**Routing:** M1 + L4 (+ L1, L2) → dataset-engineer order 509; then a narrow re-review; L5 and the substitutions into the resolved issuance record (orchestrator); L3 waits on the human's removal of the bytecode cache; L6 and the post-run test retarget in the later close-out.

## Reviewer report (verbatim)

STATUS: COMPLETE
OWNER: code-reviewer
WORK ORDER: 5A-CR-67, /home/namkhanh/ScholarChain/docs/agent-runs/phase-05/phase-5a/507-code-reviewer-b2-lane-order.txt (review of the b2 lane deltas before issuance; human order 502 §1 and §3)
FILES CREATED: none
FILES MODIFIED: none
COMMANDS RUN: none. I used only Read, Grep and Glob, inside datasets/, tests/datasets/ and the phase-5a record directory. I did not open the four TestPki PEM files. I read nothing under the held-out gold directory and did not list datasets/cache: a Glob there timed out with no result, and I did not retry it.
TEST RESULTS: I ran no tests. I checked results only against the stored outputs: 505-orchestrator-full-suite.txt ("Ran 1728 tests", "FAILED (failures=1)", "inventory matches") and the record 506 replay (114 tests, 34 failures).
VALIDATION RESULTS: I could not compute any sha256. Hash equality comes from records 463, 505 and 506, and from 451-commit-p1-a2-datasets.paths.txt.

VERDICT: REQUEST_CHANGES

There is one blocking finding, M1. It is a narrow documentation fix to api-capture.md, which is an execution pin. The guard delta (item 1) and the tests/datasets retarget (item 3) are acceptable. Their findings are low severity and do not block.

WHAT I CHECKED (against the files)

1. Guard delta (/home/namkhanh/ScholarChain/datasets/tests/_egress_guard/__init__.py:195-208 and :270-305)
   - The three `testpki_shapes` match /home/namkhanh/ScholarChain/tests/datasets/loopback_tls.py:85-91 exactly, token by token.
   - `testpki_problem` enforces every part of the record 373 design:
     - exact argv shape;
     - every file operand is exactly `<dir>/<fixed basename>`, absolute, normalized and not a symlink, with one directory taken from the first operand;
     - that directory sits directly in `tempfile.gettempdir()`, captured once at installation, and fullmatches `te14-pki-[a-z0-9_]{8}`;
     - the directory is not a symlink and is a real directory;
     - the caller sets no cwd (`popen_problem` passes `cwd is not None`).
   - The OPENSSL_* refusal still applies afterwards, to both forms.
   - The existing certificate-request shape and its check are unchanged. TestPki matching is reached only when that shape does not match. The two shapes have 18 and 19 arguments, so they cannot be confused.
   - Nothing else is widened:
     - spawn and exec default to `cwd_given=False`, which is consistent with "no cwd argument", and the operands are absolute anyway;
     - fork_exec still compares the exact approved plan, including cwd;
     - the new public names are immutable (tuples and a str), so patching them changes nothing.
   - No speculative hardening was added.
   - I checked each refused form one at a time. These forms each catch their own check: another directory name, nine characters, nested, missing, symlinked directory, symlinked operand, two directories, another basename, swapped basenames, extra argument, another subject, cwd, OPENSSL_CONF and OPENSSL_MODULES. For the gap, see L1.

2. Documentation delta (records 463, 463-dataset-bc-r5-docs.diff)
   - I verified these claims in the code:
     - headroom thresholds 12/2/1/0, and the CREDIT_CAP projection with the 90-credit ceiling (capture :556, :656-668);
     - the EXECUTED refusal text, exit 4, and where it falls in the order of checks (capture :957-979, :1085-1087);
     - the "already ran" refusal comes after `build_real_transport()` (:534, :1091);
     - the builder refuses dates before 2026-11-10 (builder :175), and BATCH_NUMBER is 2;
     - API_BATCH_DUPLICATE_ID and OPENALEX_VENUE_YEAR_DUPLICATE_ORDER exist (validator :4181, :4777);
     - the EXECUTED form requires run_state STOPPED (validator :4914);
     - no script imports the guard.
   - Except for M1 and L2, the text is accurate.

3. tests/datasets retarget (record 506)
   - The batches-module changes are ordinary state regressions:
     - b1 is pinned by its section;
     - `issued_form` has a control test;
     - B1StaysConsumed checks two independent refusals;
     - the cache check accepts ISSUED or EXECUTED, so it still holds after b2's Stage R.
   - The new module tests the real package: the real DRAFT, the reviewed builder's `build` and `fill`, and the capture's main() over the real HttpsTransport against loopback TLS, with only the export and connection seams replaced.
   - test_venue_year_transport_independent.py and the probe file are unchanged (orchestrator hashes 54bc29d9 and daa9d34e). The 34 probe failures are untouched.

4. Record 490
   - Every pin matches the reviewed state or the P1 path list: DRAFT order, manifest, LICENSES, builder, capture, transport, policy, finalizer, validator, the three datasets test pins, and the documentation-read record.
   - The LICENSES template a70c82f9 is independent of the date, because LICENSES_PAIRS are not re-derived.
   - The 2026-11-11 template identity strings are correct.
   - Item (1)(b) describes the `--fill` behavior correctly, including removing the DRAFT at the 2026-11-10 path; that DRAFT is committed in a57de70e.
   - Items (4) to (6) match the order file's bounds and stops.
   - The re-derivation path for another UTC date is sound:
     - the builder accepts any real date on or after 2026-11-10 and re-derives the order id, batch id, order path and cache directory;
     - only the order and manifest template pins change;
     - P must be final before W1, because H is fixed there.

FINDINGS

M1. MEDIUM, blocking. The execution-pinned documentation lists the finalizer as a step of b2's issued workflow.
- Owner: dataset-engineer. The step came from orchestrator order 457:13; the orchestrator re-pins.
- File: /home/namkhanh/ScholarChain/datasets/schemas/api-capture.md:172 ("W5: `finalize_openalex_venue_year.py --finalize --batch-id <b2 id>`"). The text at :219 relies on W5, and README.md:40 points to this section as "b2's exact issued workflow".
- Conflict: record 490 item (7) says "The finalizer does not run under this order", and human order 502 §3 says "Stage F, the finalizer, AWS and downstream Hadoop execution require separate orders."
- Failure input: an executor follows the pinned workflow after W4 and runs W5.
- Impact: the finalizer writes `batch-record.json` into b2's cache directory, which the human did not authorize. The pinned document contradicts the issuance record it is pinned beside.
- Remedy:
  - reword W5, and the BC-R5-6 bullet at :219, to say the finalizer is not run under the Stage-R-only issuance and needs a separate order;
  - then update the api-capture.md pin in the resolved record's item (1)(c), which is currently d1c33101;
  - the same edit can make the L4 text below date-independent, so only one re-pin is needed.

L1. LOW. One refusal test does not catch the check it is named for.
- Owner: dataset-engineer. Optional, and within the 502 §1 scope only as a test.
- File: /home/namkhanh/ScholarChain/datasets/tests/test_egress_guard.py:241. The form "an unnormalized file operand" (`{directory}/./{first}`) is refused by the directory branch, because dirname is `<dir>/.`, not by `os.path.normpath(given) != given` (_egress_guard/__init__.py:281).
- Surviving mutant: delete the normpath clause and this test still passes, while all-operand input such as `/tmp//te14-pki-abcdefgh/<basename>` would then be allowed. dirname strips the doubled slash, so the directory checks pass.
- Impact: harmless (the same files), but the normpath check is untested.
- Fix: replace the operands with a doubled-slash form, `TEMP_ROOT + "//" + name` for every operand.
- The `isabs` clause is fully implied by the directory check (no finding).

L2. LOW. The README's guard description is now stale.
- Owner: dataset-engineer.
- File: /home/namkhanh/ScholarChain/datasets/README.md:59 says the guard "refuses every process except four", and among them names only "the TLS test's `openssl req` certificate request". It now also allows TestPki's three commands, including `openssl x509 -req`.
- Fix: paraphrase the new rule without the PEM file names. README is not an execution pin.

L3. LOW. The open full-suite gate is still open.
- Owner: orchestrator, then the human.
- Since the guard change, the full datasets suite has been observed only as "FAILED (failures=1)". The cause is `test_the_scripts_directory_holds_only_python`, from the git-ignored /home/namkhanh/ScholarChain/datasets/scripts/__pycache__/, which still holds capture_openalex_venue_year.cpython-312.pyc (I observed this with Glob).
- Record 490 item (1)(b) expects "the datasets tests pass". An OK run with "inventory matches" must be observed after the removal and before issuance.

L4. LOW. Documentation goes stale after issuance (record 420 L4, still undisclosed in record 490).
- Owner: dataset-engineer for the text; orchestrator for the disclosure.
- File: api-capture.md:109-115, which says b2 is "registered DRAFT and not issued" and names the 2026-11-10 order path and id.
- Impact: after `--fill` for 2026-11-11, this pinned document names a removed file and the wrong id. Combine the fix with M1.

L5. LOW. Item (7) does not include everything 502 §3 asks to be returned.
- Owner: orchestrator (record text).
- 502 §3 asks for the "planned Stage F strata" to be returned. Record 490 item (7) does not list them, although the Stage R report holds `plan_for_all_candidates` (capture :803).
- Fix: add the planned strata (stratum keys and page counts only) to item (7).

L6. LOW. After issuance the independent package tests no longer exercise the tracked issued package.
- Owner: test-engineer.
- File: /home/namkhanh/ScholarChain/tests/datasets/test_venue_year_b2_package_independent.py:74-75, :200, :219, :250, :328.
- After `--fill`, TRACKED_IS_DRAFT is False, so 6 of 7 tests skip and the tracked issued package is not exercised. This is disclosed in record 506.
- The pre-issuance run already covered the builder output for 2026-11-11. The post-issuance check therefore relies on the owner's datasets tests and the validator. A retarget after issuance is needed.

INFO (no change required for this gate)
- /home/namkhanh/ScholarChain/datasets/tests/test_openalex_venue_year_b2.py:140 asserts that b2's cache directory does not exist, in the ISSUED state too.
  - After Stage R this pinned test fails by design, so the datasets suite run after Stage R will show it.
  - A retarget belongs in the later close-out (dataset-engineer). It does not block the pre-run gate.
- Record 490 needs these substitutions when it is stored as the resolved record:
  - "[ISSUING ORDER RECORD]" becomes record 502;
  - item (11) is replaced by the 502 §2 ruling (completed: b2 stays ISSUED, the stage directory and the item (7) report are kept, a second Stage R is refused, no started-stage file is deleted, and a later close-out must tell completed from failed);
  - cite record 490 as the draft source;
  - for any date other than 2026-11-11, update line 19, items (1), (1)(a), (1)(b), (4) and (5) together, from the builder's `--templates` output.
- The 502 §2 "failed-stage close-out" (b1's form) cannot record a stop with 0 GETs, because the validator requires `get_attempts` 1 to 6. In the current code that stop is practically unreachable (PLAN_REFUSED or INTERNAL_ERROR before R1). Record 463 discloses it.
- Human order 502 §1 says it "covers that one file". Order 503 added test_egress_guard.py "only if the guard's own tests must pin the new allowance". That edit is needed: the import pin and the feature test. It names no PEM file literally.

ASSUMPTIONS:
- The hashes, suite counts and validator outputs are as recorded in records 463, 505 and 506.
- The "b2 workflow" is the one defined by record 490 and human order 502, not order 457's list.
- tests/datasets is untracked, so I reviewed its current files directly; there is no diff.

RISKS:
- Fixing M1 changes the api-capture.md pin. Record 490 (1)(c), and any test-engineer pin that cites d1c33101, must follow.
- Same-day credit usage outside the tracked records is still unknown (documented limit).

MANUAL ACTION REQUIRED:
- Human: remove /home/namkhanh/ScholarChain/datasets/scripts/__pycache__/ (the guard blocked the orchestrator's delete).
- Orchestrator: route M1 (with L4, and optionally L1 and L2) to dataset-engineer; re-pin api-capture.md in the resolved record; add L5 to item (7).

BLOCKED-ON OWNER: none (findings routed above)
BLOCKED-ON EVIDENCE: none
NEXT GATE: dataset-engineer fixes M1 (and L4); a re-review of that doc delta; an orchestrator full datasets suite run with OK and "inventory matches"; then the standalone resolved issuance record, the issuance delta and its review, as 502 §3 requires.

Relevant paths:
/home/namkhanh/ScholarChain/datasets/schemas/api-capture.md
/home/namkhanh/ScholarChain/datasets/README.md
/home/namkhanh/ScholarChain/datasets/tests/_egress_guard/__init__.py
/home/namkhanh/ScholarChain/datasets/tests/test_egress_guard.py
/home/namkhanh/ScholarChain/datasets/tests/test_openalex_venue_year_b2.py
/home/namkhanh/ScholarChain/datasets/scripts/capture_openalex_venue_year.py
/home/namkhanh/ScholarChain/datasets/scripts/build_openalex_venue_year_issuance.py
/home/namkhanh/ScholarChain/tests/datasets/test_venue_year_b2_package_independent.py
/home/namkhanh/ScholarChain/tests/datasets/test_venue_year_batches_independent.py
/home/namkhanh/ScholarChain/tests/datasets/loopback_tls.py
/home/namkhanh/ScholarChain/docs/agent-runs/phase-05/phase-5a/490-b2-issuance-order-draft.md
/home/namkhanh/ScholarChain/docs/agent-runs/phase-05/phase-5a/502-human-order-bc-r4-2-and-b2-stage-r.md