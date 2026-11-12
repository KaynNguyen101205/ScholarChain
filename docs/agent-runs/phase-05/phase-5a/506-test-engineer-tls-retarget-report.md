# Record 506: test-engineer 5A-TE-24 — tests/datasets retargeted; independent TLS suite run against the actual b2 package: COMPLETE

Stored by the orchestrator. Order `504`. tests/** only; no network beyond 127.0.0.1; no OpenAlex request; no tool call denied.

**Orchestrator verification (observed):** new `tests/datasets/test_venue_year_b2_package_independent.py` 93202e39…, `test_venue_year_batches_independent.py` 824eef21… (was 25ed15cb…); unchanged loopback_tls.py 4235e521…, test_venue_year_transport_independent.py 54bc29d9…, test_network_inspection_probes.py daa9d34e…; `datasets/cache/openalex` holds only the b1 directory. Orchestrator replay (`python3 -B -m unittest discover -s tests/datasets`): `Ran 114 tests in 128.486s`, `FAILED (failures=34)` — all 34 FAIL lines are in `test_network_inspection_probes` (the expected record 330 static probes, D15 (b)); no ERROR.

**Note:** after b2 is issued, 6 of the 7 new package tests (which need the DRAFT) skip with a stated reason and will need retargeting against the issued package.

## Owner report (verbatim)

STATUS: COMPLETE

`tests/datasets` is retargeted and the independent TLS suite now runs against the actual b2 package. The only failures left are the 34 expected record 330 static probes. I found no production defect.

**Gate result** (`python3 -B -m unittest discover -s tests/datasets`, after the change): `Ran 114 tests in 135.494s`, `FAILED (failures=34)`, exit 1. All 34 failures are the expected record 330 probes. There are no errors and nothing was skipped.

**Before the change** (same command): `Ran 104 tests in 91.591s`, `FAILED (failures=42, errors=3)`. That is the 34 probes, plus 8 failures and 3 errors in `test_venue_year_batches_independent`.

| Module | Tests | Passed | Failed | Errors | Skipped |
|---|---|---|---|---|---|
| test_venue_year_transport_independent (TLS) | 41 | 41 | 0 | 0 | 0 |
| test_venue_year_batches_independent | 32 | 32 | 0 | 0 | 0 |
| test_venue_year_b2_package_independent (new) | 7 | 7 | 0 | 0 | 0 |
| test_network_inspection_probes | 34 | 23 | 11 (34 failing subtests) | 0 | 0 |

**The 34 expected failures (D15 (b), left in place, owner dataset-engineer).** These are the 11 methods below, with their failing forms:
- **BypassesAreReal:** a parent directory in a loaded path reaches the exempt module.
- **ExemptModuleBypasses, child processes and string code (4):** openssl s_client, curl, pickle GLOBAL, timeit.
- **ExemptModuleBypasses, address calls must name loopback (5):** ssl.get_server_certificate, sendmsg, gethostbyaddr, getfqdn, getnameinfo.
- **ExemptModuleBypasses, reflection (3):** getattr alias, type() of the seamed transport, inspect.signature default.
- **ExemptModuleBypasses, capture CLI (1):** `--execute` with the builder not patched.
- **ExemptModuleBypasses, setattr (2):** object.__setattr__ and super().__setattr__.
- **OutsideExemptionBypasses, string code and child processes (6):** timeit, InteractiveInterpreter.runsource, pickle, child Python, child curl, os.system.
- **OutsideExemptionBypasses, reflection (3):** getattr alias, builtins getattr, reduce.
- **OutsideExemptionBypasses, stdlib network modules (5):** SocketHandler, HTTPHandler, multiprocessing Client, xml.sax.parse, wsgiref.
- **OutsideExemptionBypasses, capture CLI (2):** `--execute` unpatched, and through the finalizer's module.
- **OutsideExemptionBypasses, transport class without its name (2):** type() and `__class__` of a seamed instance.

The probe file was not changed (daa9d34e…).

**Retarget of `test_venue_year_batches_independent`.** These were ordinary state regressions.
- **b1's entry boundary:** it now ends at b1's own note line. The real b2 section follows it with no blank line, so the synthetic b2 fixture had been copying the real b2 entry too, which caused the duplicate id and duplicate order errors.
- **Synthetic b2:** it is now built from b1's entry put back into its ISSUED form (no execution block, the ISSUED note). A new control test proves that form removes exactly what BD-4 added.
- **Pins:** the whole-manifest pin 2fe85759 is replaced by a pin on b1's section, c25fee5a…, so b2's issuance does not break it. b1's readiness is asserted as NOT_EXECUTABLE for both stages, with CONSUMED and PIN_NOT_CONFIRMED.
- **B1StaysConsumed:** checks two independent refusals. The tracked b1 is refused with "batch_state is EXECUTED". With the entry put back to ISSUED as a counterfactual, b1's own files still refuse it with "already ran".
- **Gate:** it reaches the private export for b2, and for b1 in its ISSUED form. It refuses the tracked b1 as EXECUTED.
- **BD-1:** reusing record 206 as b2's issuance record, ruling, or both is now asserted as refused with OPENALEX_VENUE_YEAR_AUTHORITY_REUSE, and the gate refuses both batches. I added mutant MV6 (BD-1 check disabled), and it is killed. All other mutants are still killed.
- **D13:** these ids are now asserted as refused: 2026-13-45, 2026-02-30, 2099-02-29, -b0, -b01, -b, -b-1, and a trailing space. A batch_identity test was added.
- **Cache check:** the real cache must contain b1, and every directory in it must belong to an ISSUED or EXECUTED venue-year entry. This replaces "only b1", so it still holds after b2's Stage R.

**New module, `test_venue_year_b2_package_independent`.** It tests the actual package and writes only into temporary roots.
- **Code pins:** capture 45574846…, transport 3bb69d0b… and builder 6d1e1f7c… match.
- **The tracked DRAFT:**
  - It matches its pins: order bbc5173d… and manifest 3f4836ab…, and the builder's own DRAFT check accepts it.
  - It is NOT_EXECUTABLE for both stages, with NOT_ISSUED, RETENTION_NOT_SET, OPEN_DOCUMENTATION_ITEMS and PIN_NOT_CONFIRMED. It has no cache directory.
  - Both stages of the DRAFT are refused with "batch_state is DRAFT" before any transport call.
- **Issued b2:** I built it with the reviewed builder (build, then fill) for 2026-11-10 and for 2026-11-11, using executor orchestrator, retention 2026-11-26 and a synthetic issuance record.
  - Only b2's section changes, and b1's section is byte-identical.
  - The validator reports no issues: b2 Stage R is NO_VALIDATOR_BLOCKER with only PIN_NOT_CONFIRMED.
  - The gate passes up to the private export. b1 is still refused as EXECUTED.
  - Using record 206 is refused by the builder, by path and by sha256, and by the validator.
- **Full Stage R over loopback TLS, through the capture's main() and the real transport, for both dates:**
  - 4 connections, each with its own 127.0.0.1 server. The request lines equal the policy URLs; host is api.openalex.org, port 443, hostname check on; every connection closed by the client.
  - Exit 0, 22 credits, the marker records the pinned script and transport hashes, and no response text reached the log or the report.
  - b1's files are unchanged. A second run is refused with "already ran" before any connection. The finalizer's record agrees: 4 attempted, 4 accepted, 22 credits.
- **b1's failure signature on b2:** a truncated body at R1 stops b2 with PROTOCOL_ERROR at seq 1, exit 1, after one connection. Accounted credits are 0 and header-stated credits are 10, kept separate. The batch is then consumed.

**OWNER:** test-engineer

**WORK ORDER:** 5A-TE-24, /home/namkhanh/ScholarChain/docs/agent-runs/phase-05/phase-5a/504-test-engineer-tls-retarget-order.txt

**FILES CREATED:**
- /home/namkhanh/ScholarChain/tests/datasets/test_venue_year_b2_package_independent.py, sha256 93202e39cf66ff8d044ca1e58ab58c45b74c2d47b7ac18a22883073b72ffdd98

**FILES MODIFIED:**
- /home/namkhanh/ScholarChain/tests/datasets/test_venue_year_batches_independent.py, sha256 824eef219adfa36acef2b375b34f551c4374270b5ccd692b26d78f1bfb9c6726 (was 25ed15cb…)

**Unchanged:**
- loopback_tls.py 4235e521…
- test_venue_year_transport_independent.py 54bc29d9…
- test_network_inspection_probes.py daa9d34e…

**COMMANDS RUN:**
- sha256sum on the package files: manifest 3f4836ab…, order bbc5173d…, capture 45574846…, transport 3bb69d0b…, validator 11d7a1a2…, finalizer 8041ff20…, guard 42b852ed…. All match the order.
- An in-memory probe of the batch-id rules and the validator's readiness.
- The baseline and final full tests/datasets runs.
- Runs of the batches module (32 OK) and the new module (7 OK) on their own.
- A test-count listing per module, and `git status`.

No sbt, as the order says. No network beyond 127.0.0.1, and no OpenAlex request. No Bash command named the four TestPki PEM files, and I did not read, copy or hash them. No tool call was denied. No background command is left running.

**TEST RESULTS:** as above. Final run: 114 tests, 34 failures, all of them the expected static probes.

**VALIDATION RESULTS:**
- After the runs, the manifest, the DRAFT order, the capture, the transport and the guard keep their pinned hashes.
- `datasets/cache/openalex` holds only the b1 directory.
- Nothing was written under datasets/** or docs/**.

**ASSUMPTIONS:**
- The "actual b2 package" is the tracked DRAFT plus the reviewed builder's ISSUED output, with a synthetic stand-in for the human's issuance record.
- I used 2026-11-10 and 2026-11-11 as issuance dates. The second is the date in the issue line.

**RISKS:**
- **DRAFT-only tests will skip after issuance.** After b2 is issued, the classes that need the DRAFT (6 of the 7 new tests) skip, and the skip names the reason. They will need retargeting against the issued package. The batches module and the code-pin test do not depend on b2's state.
- **Code-pin test can fail by design.** It will fail if the capture, the transport or the builder changes. That is intended, since the b2 execution pins would change too.
- **Observation, not a defect, nothing to fix.** check_batch_binding refuses an EXECUTED entry's own binding, because its order stays ISSUED. The gate refuses EXECUTED first, so this has no effect, and it is not asserted.
- **Observation, by design.** A b2 that reuses b1's retention date is still accepted (record 373 BC-R5-4).
- **Limits of what was shown.** These tests say nothing about OpenAlex itself or the cause of b1's PROTOCOL_ERROR. They run on this machine's CPython and OpenSSL only.

**MANUAL ACTION REQUIRED:**
- The Stop hook may report `.claude/.last-test-run` as stale, because tests/** changed and no sbt ran.
- tests/datasets is still untracked.

**BLOCKED-ON OWNER:** none

**BLOCKED-ON EVIDENCE:** none

**NEXT GATE:** the orchestrator replays tests/datasets and expects 114 tests with the 34 expected failures. Then code review of this test delta, alongside the pending guard-delta review (record 502 §1), and then the b2 issuance steps.