# Record 563: screened commit proposal, dataset b2 evidence lane (human order 556 §1). FOR HUMAN REVIEW: nothing is staged or committed

**Baseline.** `main` at `4aec975631231849e7604aba8d8812aa385e9c1e` (the b2-lane commit, record 557), 7 ahead of origin, not pushed.

**Scope.**
- The dataset-engineer b2 lane: the BC-R4-2 guard change, the docs fix, the issuance fill, the pin confirmation, and the Stage R/F execution and output registration.
- Its independent `tests/datasets` suites.
- Records 502–531 and 534, and the `a2-issuance-b2/` proof copies.

It is separate from P3, P5, policy acceptance and the committed lane.

## 1. Allowlist: 66 paths

Full list: `commit-dataset-b2/allowlist.txt`. Blob sha256: `commit-dataset-b2/inventory.sha256`, which does not pin itself; the deleted path is listed as `DELETED`.

| Group | Paths |
|---|---|
| `datasets/**` | 12: 10 M (LICENSES, README, manifest 4d93daff…, api-capture, manifest-schema, `validate_manifest.py` 0cffcf79…, `_egress_guard/__init__.py`, `openalex_venue_year_states.py` 23ea132c…, `test_egress_guard.py`, `test_openalex_venue_year_b2.py`); 1 A: issued order `openalex-venue-year-2026-11-11.yaml` 89c29d24…; 1 D: the superseded DRAFT order `openalex-venue-year-2026-11-10.yaml` (removed by the reviewed issuance fill, record 516; it stays in commit `a57de70`) |
| `tests/datasets/**` (test-engineer) | 5 A: `loopback_tls.py`, `test_network_inspection_probes.py`, `test_venue_year_b2_package_independent.py`, `test_venue_year_batches_independent.py`, `test_venue_year_transport_independent.py` |
| Records | 36: 502–531 (incl. diffs 505, 510, 516, 524, 530; pin confirmation 522) and 534 |
| `a2-issuance-b2/` proof copies | 7 |
| Proposal | this record plus 4 sidecars |

## 2. Source and finalizer provenance (orchestrator-observed)

- **Scripts that executed b2 are already in HEAD, byte-identical:**
  - capture `capture_openalex_venue_year.py` 45574846… (= `stage-f/attempt-started.json` `script_sha256`, = every sidecar line's `scriptSha256`);
  - transport `openalex_venue_year_transport.py` 3bb69d0b…;
  - finalizer `finalize_openalex_venue_year.py` 8041ff20… (= record 528).
- **Changed after execution:** only `validate_manifest.py` (11d7a1a2… → 0cffcf79…, for the completed EXECUTED form, record 530). It never reads the cache.
- **Published outputs:** registered in the manifest by hash, bytes and lines (minimized e510bfc4…, provenance cfa0cdb7…, batch record 5ed07eef…, membership 414fcef6…). All 52 provenance checks pass (record 554). The private files stay in the git-ignored cache.
- **Issuance and execution records are preserved byte-for-byte:** 513 (issuing human order), 516 (fill), 520 (Stage R), 522 (pin confirmation), 524, 528 (Stage F and finalizer).
- **Original issued order bytes:** O = 0036c648… was legitimately changed to O' = 89c29d24… at pin confirmation (record 524, reviewed in 526). Reverse-applying the pinned `524-b2-pin-confirm.diff` order section to the proposed O' reproduces 0036c648… exactly (orchestrator-observed), so the original issuance bytes stay recoverable from tracked evidence.

## 3. Gate (orchestrator-observed, working tree = proposed content for every `datasets/**` and `tests/datasets/**` path)

- **`python3 -B datasets/scripts/validate_manifest.py`:** STRUCTURAL VALIDITY PASS, EXIT CODE 3 (readiness BLOCKED, the recorded expected result: records 516, 530). b2 shows NOT_EXECUTABLE / CONSUMED.
- **`python3 -B -m unittest discover -s datasets/tests`:** Ran 1,735 tests, **OK**, "inventory matches", exit 0. No `__pycache__` in `datasets/scripts`.
- **`python3 -B -m unittest discover -s tests/datasets`:** Ran 114, FAILED (failures=34, skipped=6), 0 errors.
  - The 34 failures are the documented record 330 static probes (record 506), left in place as D15 (b), owner dataset-engineer.
  - **The 6 skips are new since record 506** (which had 0). They are `test_venue_year_b2_package_independent` tests that skip themselves with "the tracked b2 is no longer the reviewed DRAFT of record 416 (issued or changed): retarget these tests against the issued package".
  - **Gap:** the issued and executed b2 has no independent `tests/datasets` coverage until test-engineer retargets those tests. Proposed as a separate follow-up order; it does not change this evidence.

## 4. Content screens (over all 66 paths)

| Check | Result |
|---|---|
| Pool and package membership IDs (200) | 0 |
| Secrets: AWS key, private-key block, token or assignment patterns | 0 |
| Certificate/key file names | Present only where human order 502 §1 (BC-R4-2) authorized them: the guard module, its test, `loopback_tls.py` and the 505 diff. No key material. |
| Emails | Only the `user@api.openalex.org` userinfo fixture in two `tests/datasets` probes (a credential-in-URL negative test); no real address |
| ORCID-shaped values / OpenAlex W or A IDs | 0 / 0 |
| OpenAlex source (venue) IDs | 3 distinct. S4210231368 is already in HEAD; S4306418357 and S4363608971 are new, from Stage R evidence. They are public venue identifiers, which the manifest rules allow in Git (`api-capture.md`: Git may hold OpenAlex IDs, hashes, counts, stratum keys and membership digests). |
| DOIs | 0 not already in HEAD |
| Record content (titles, names, affiliations) | None found |
| CR / empty / > 1 MiB | 0 / 0 / 0 |
| Trailing whitespace | 66 lines, only in the five pinned evidence diffs (505: 12, 510: 7, 516: 5, 524: 21, 530: 21), every one a blank unified-diff context line (" "). Corrected from a mis-added "87" (record 611). |

## 5. Decisions for the human

- **E1:** accept the 66 blank unified-diff context lines (corrected from 87, record 611) in the pinned diffs (same exception as record 555 D1).
- **E2:** commit the deletion of the superseded, never-issued 2026-11-10 DRAFT order (default, as the reviewed fill did), or keep it in the tree.
- **E3:** route the `tests/datasets` b2 retarget (6 skips) as a separate test-engineer order. The default is to proceed with this commit and retarget afterwards.

## 6. Procedure, once approved (not run)

1. `git add` the 65 present paths, and `git rm --cached` the deleted DRAFT order.
2. Verify the staged names equal the allowlist and the staged blobs equal `inventory.sha256`.
3. Commit with `commit-message.txt`; verify the parent, blobs, message and an empty index. No push.

## 7. Update (orchestrator, after order 587, record 593)

test-engineer retargeted the 6 self-skipping b2-package tests (gap E3). `tests/datasets/test_venue_year_b2_package_independent.py` changed 93202e39… → 44b07cef… → b62fcd6b… (record 596) → 18b847bd… (record 599), and `commit-dataset-b2/inventory.sha256` is updated for it.

Orchestrator re-run of `python3 -B -m unittest discover -s tests/datasets`: Ran 134, FAILED (failures=34), 0 skipped, 0 errors. The sorted FAIL-line list hash 9d7ebe47… is identical to the earlier run, so these are the same 34 documented record 330 probes. Gap E3 is closed. The retarget was reviewed 595 → 598 → 604 APPROVE.

## 8. Allowlist extension (orchestrator)

The retarget's review evidence joins this commit, because the retargeted test file is in it: records 587, 593–600 and 604 (10 files). The allowlist is now 76 paths. The inventory is updated, and the paths are screened like the rest. They contain no membership ID and no record content; certificate/key names appear only as already authorized.
