# Record 190: code-reviewer 5A-CR-25 — review of the two independent reference files: APPROVE

Stored by the orchestrator. Order `179`. Read-only (Read, Grep); vectors file read by offsets and Grep; selftest/--check results are the orchestrator's observations (record 189), not the reviewer's. No gold, packet, label or return file read. Files: tool `8cd1b3bc…1be3`, vectors `affb9970…9a35`, pinning policy `bc2e9504…26ee`. **No blocking finding.**

## Verified

1. **Independence:** the tool reads only the pinned policy, record 96, the frozen id-vectors file and its own vectors file (tool :86-91, :4956-4985, :5380, :5426); no implementation source; expected values come from `derive()`; STATED quotes are checked literally against the pinned bytes (:4998-5001) and compared with computed values (:5010-5020). T-11 (`t11_recompute`, :1769-1843) has its own BFS, D-3/D-4, C-1..C-6, C-8, C-7 over M0 and rung 2 from DR, ML, OBS only, never `compute_core` or written values; T-12 recomputes from WL by run of origin and workId and fails a mentionId outside B-3 (:2037-2049).
2. **Fidelity (~50 vectors re-derived, all agree):** §11 (h), (h′); X-14 edge cases ([X-14] WORK–WORK; [X-3, X-5, X-14]; [X-11, X-13, X-14]; [X-12, X-14]; missing matchPath [X-4, X-7]; not evaluated in S1/S2); (i) all tokens [X-9] plus S1/S2 variants; (j)-(m) (13 hash-form vectors [X-2] S2, two-entry [X-1] S1; non-strict Dc contributes nothing to X-1; secure control [] S4); 22 RC-53 states match policy :90-103 row for row (4 absent → [X-1] S1, 18 not strict → [X-2] S2); RC-56 counters ([X-10] via T-3/T-4; `rejectedRecords` forms [X-2] S2); every refusal ID X-1..X-14 covered; §10 X8 contrast, X10 and the combined table (ALL 6/11, DBLP 3/5, OPENALEX 3/6); `adv-orcid-split-items`; 13 output-failure inputs each fail exactly their invariant; record 189 counts confirmed (302 SYNTHETIC, 70 producing, S1 22, 7 X-10, 13 output failures, 60 new).
3. **Gate:** each record-189 negative control changes the committed file (so `--check` differs) and breaks a STATED or ADVERSARIAL check (tool :859-864, :4722-4757, :5221-5260); SHA-256 pin checked first (:4958).
4. **Safety:** imports copy, hashlib, json, os, sys only (:80-84); no network or subprocess; the only write is the vectors file (:5421); safe under `python3 -I -B`; no gold, packet or label path; "REAL_*" strings are evidence-class labels in synthetic X-8 inputs; matchPath values only the four enum values.
5. **Record 189 assumptions and findings accurate:** A-1..A-24 and pinned former assumptions match the code (:3381-3501); F-1 (policy :76, :72, :375), F-2 (:375, :203), F-3 (:203), F-4 (:474), F-5 (T-10 :420, T-12 :422 vs §6.3 :339-345; tool :2016-2019, :2039-2049) all accurate.

## Findings (none blocking; owner test-engineer)

1. NIT: about 600 of the 2,192 selftest checks are self-consistency checks (e.g. "vector X refuses" on a known-refused vector; T-1 comparing `compute_core` with itself; `--check` compares with its own regeneration by design). The oracle is carried by STATED, ADVERSARIAL and the mutation checks, so the gate is not vacuous, but 2,192 should not be cited as 2,192 independent verifications.
2. NIT: pinned former assumption A-9 (:3464-3465) still omits X-14 from the per-record list (STATED transcription updated; no check affected).
3. NIT: the `copy_counter` comment (:204-206) overclaims for header-only counters (the F-2 case); no vector exercises it.
4. Observation: synthetic ORCID iDs (`0000-0002-NNNN-NNNC`, valid checksum, :213-222) lie in ORCID's real allocation range and could coincide with a real person's iD; never paired with a name and all SYNTHETIC; an unallocatable range would remove the possibility.

NEXT: human acceptance of the policy, with F-1..F-5 (record 189) and O1-O5 (record 182) for the human's disposition.
