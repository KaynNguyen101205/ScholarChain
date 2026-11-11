# Record 545: code-reviewer 5A-CR-PKG — pre-run review of the blind-package builder: REQUEST_CHANGES, then revision

Stored by the orchestrator. Human orders 521 §4, 537, 543 ("Review the ZIP builder before running it"). Tool `pool/build_blind_package_b2.py` (pool/ is excluded from commits; the tool holds no record content).

## Review 1 (tool sha256 16d2c692d61c786359fb65b5f19339f083a9f2882964f81c107b633d79f86014): REQUEST_CHANGES

Blocking:
- **B1 (HIGH)** J01/J02 job completions feeding card content were not bound to the hashes recorded in the run completions (`verify_job(..., None)`); upstream run-outcome hashes not checked.
- **B2 (MEDIUM)** record 535 §6d cohort overlap with the 4E d01/d02 records not computed (would need reopening the private ZIP later).
- **B3 (MEDIUM)** output pre-check covered only the ZIP; an existing pool/ output would leave a ZIP without its summary.

Non-blocking: N1 coverageReport read from the completion (it lives in run-outcome) and not recorded; N2 exclusions not by kind, no published-by-kind, no row-accounting identity; N3 scan runs dropped unresolved rows silently, EXTRA mixed into exclusions, no anomaly / v2-only split; N4 base checks weaker than openCandidate (seven jobs, rejects, identifierRejectedRecords, outcome schema, expected completion hash); N5 nothing kept the ZIP outside the repo; N6 expect_upstreams partial keys; N7 held-out inputs not hash-bound; N8 manifests/sidecar unbound (known limit); N9 compresslevel ineffective, record python/zlib versions and the K-line format; N10 card cosmetics (null record type, OpenAlex venueId).
Found correct: key orientation, H assertions, exclusion precedence, rank/order formulas and salt, quota arithmetic, pass-1 caps and pass-2 fill, card numbering, CSV columns, ZIP entries/mtime/mode, exclusive create, no leakage route (cards show only §3 fields; sourceAuthorIds/sourceUrls never rendered; mc1 ordering makes side order uninformative).

## Revision (orchestrator), tool sha256 fb71280533cb44fcbe8074758de3968bef13f75c5f8f255e555752201ae62a6f

- B1: `verify_upstream_dir` binds each upstream's completion, run-outcome and job-completion hashes to the candidate run's recorded `runCompletionSha256`, `runOutcomeSha256` and `jobCompletionSha256s` (and to the J01 run-completion / J02 source-completion job hash), then verifies every listed file; the found directory must equal the recorded `runDir`; the identifier run's own upstream bindings must equal the candidate's (incl. job and outcome hashes). `verify_job` refuses to run without a recorded hash.
- B2: `cohort.newPairsSharing4eRecord` (DBLP side, OpenAlex side, either) over issued cards and over all eligible pairs.
- B3/N5: all three outputs pre-checked before any work; ZIP refused inside the repo; tracked_out must be phase-5a pool/; all writes after every check.
- N1–N4, N6, N7, N9, N10 applied (coverageReport and peak work-dir from run-outcome; exclusions by reason and kind with the closing identity; scan runs must be published successes, per-run unresolved/extra counts with ANOMALY_SAME_POLICY / V2_ONLY; seven jobs, schemas, rejects 0, identifierRejectedRecords 0, expected base completion sha; all five expect_upstreams keys; held-out membership sha, pool-summary base binding and 4E upstream hashes asserted; compresslevel dropped, python/zlib versions and K-line format recorded; absent fields stated; an OpenAlex venueId stops the run). N8 recorded as `knownLimits`.
- Smoke test (orchestrator-observed, scratch copy whose only change is the tracked_out path, outputs in the scratchpad): held-out base candidate-a as B, its R=1 replay `…d1a` as scan run → exit 0; 24 rows excluded HELD_OUT_DUPLICATE (WORK 5, MENTION 19), accounting closes, 0 issued, scan run 24 rows with base key, 0 extra; held-out K 24, work pairs 5, 4E records DBLP 10 / OpenAlex 5. Rerun → STOP "output already exists"; ZIP path inside the repo → STOP, nothing written. Card rendering still unexercised (0 cards).

Next: re-review of the revised tool before its single run.

## Review 2 (tool fb71280533cb…): APPROVE

B1–B3 closed; N-items applied (N8 as known limit); every STOP precedes the first write; the reviewer verified that the OpenAlex venueId stop, manifest runId check, runDir realpath equality, identifier upstream key set, seven-job list and published-scan-run requirement cannot stop a legitimate b2 run. Five LOW notes: summary serialized after the first writes; a misleading stop message; docstring overstated what is never read; card rendering unexercised; known limits disclosed.

## Round 3 (orchestrator): LOW notes 1–3 applied; review 3 APPROVE

Diff `545-builder-round3.diff` (sha256 00c07cc1cfbbac0048c5b0f00ecf88ea8bd31d1a7858db40b2c3c02dd2d16064): summary serialized before the first write; manifest runId check split out with its own message; docstring wording. Tool sha256 now **1a4780621621030a2636dcbb6fb3f07c1ce8af144466aebca49f197961332e8b** (orchestrator-observed). Smoke re-run on the scratch copy: exit 0, 0 issued, 24 excluded. Review 3: APPROVE, 0 findings. This is the tool that will run once.
