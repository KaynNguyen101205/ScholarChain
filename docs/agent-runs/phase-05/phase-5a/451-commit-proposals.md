# Record 451: commit proposals for human order 358 §D (proposals only — nothing staged, committed or pushed)

Prepared by the orchestrator, 2026-11-10. HEAD is C3 `96372a83d1b65543f0aa18bcaacf2d25947b051b` (main, 4 ahead of origin, not pushed). Human order 358: "Stop before new commits, push or external acquisition unless separately authorized." Each proposal below needs your separate authorization; they are independent and can be taken in any order, except that P3 records cite P1/P2 file hashes.

Exact path lists with sha256 (observed by the orchestrator at the time of writing) are in the sidecar files named below. Before any commit, the committer re-checks each hash against its list and runs `sbt check` (and, for P1, the datasets suite) on the staged tree.

**Excluded from every proposal:** the b2 issuance proof copies (`a2-issuance-b2/`), the b1 proof copies (`a2-issuance/`), `datasets/cache/**` (git-ignored; b1 cache), `pool/` and `05-pool-reconciliation-and-blind-packet-01.md` (pool membership), anything under the held-out gold directory or the human return file (never read in this lane), scratch gate output (`gates/`), all `target/` trees, and the earlier untracked Phase 4 gate-run directories.

## P1 — A2 dataset changes and the b2 DRAFT package (dataset-engineer; records 373, 385, 387, 416, 420)

61 paths under `datasets/**` — list `451-commit-p1-a2-datasets.paths.txt`. Content: D12 BD-1..BD-5 and D13 (capture, finalizer, validator, manifest with b1 EXECUTED/CONSUMED), D14a BC-R4-1 and D14b/c (the test-time egress guard `datasets/tests/_egress_guard/` and its tests; BC-R4-2 NOT included — blocked, see record 452), and the b2 DRAFT: order `datasets/acquisition-orders/openalex-venue-year-2026-11-10.yaml` (bbc5173d…), builder `datasets/scripts/build_openalex_venue_year_issuance.py` (6d1e1f7c…), manifest 3f4836ab…, LICENSES.md c42da205…, b2 tests. Gate observed: full datasets suite `Ran 1725 tests … OK`, `inventory matches` (record 416); validator STRUCTURAL PASS, b1 NOT_EXECUTABLE (CONSUMED), b2 NOT_EXECUTABLE (DRAFT). Reviews: 387 APPROVE, 420 APPROVE.
Note (record 420 L1): committing P1 before any b2 issuance on a date other than 2026-11-10 makes the DRAFT order recoverable from Git after the builder's `--fill` removes it.

Suggested message: `phase-05: A2 decisions D12-D14 (BD-1..BD-5, D13, guard BC-R4-1) and the b2 DRAFT issuance package (not issued)`

## P2 — Obligation 4 implementation under the DRAFT policy (domain, hadoop, spark, ER, test-engineer)

97 paths — list `451-commit-p2-obligation4.paths.txt`: modules/core (shared source for core and core212; tracked diff 5 files +11/−5 plus new resolution sources, tests, goldens, generator), modules/hadoop (I2b/I3 gates and J11 driver, D3/D9, JOBS.md a9e33dc1…), modules/spark (reader alignment and D3 pins), the DRAFT policy `modules/entity-resolution/policy/researcher-resolution-v1.md` (7c7b8abd…, status DRAFT — committing it does not accept it; ACC stays empty), and tests/contracts (independent reference 561fc812…, vectors 669fdfbc…, Scala 3 binding 2751ffa7…, ReferenceJson 6ff62ef9…). Gate observed: last `sbt check` exit 0 at marker 2026-11-10 12:34:00 (contractTests 2176, core 2511, core212 2511, hadoop 2201, sparkAnalytics 177; owner-reported counts, record 448) with orchestrator targeted reruns (records 436, 443, 448). Reviews: 391/403, 397/409/425, 388/446, 441/450 APPROVE; ER consults 380, 396, 402, 407, 415, 421, 428, 433, 438, 447.

Suggested message: `phase-05: obligation 4 — researcher-resolution-v1 implementation (core/core212, hadoop J10/J11 gates and driver, spark reader) and the independent Scala 3 reference binding, under the DRAFT policy`

## P3 — Evidence records 228 to 452 (orchestrator-assembled, human-owned evidence)

Numbered records, orders, reports and `.diff`/observation files in `docs/agent-runs/phase-05/phase-5a/` with numbers 228 to 452 (list `451-commit-p3-evidence.paths.txt`, written after record 452), excluding the directories listed above. A check observed no reference to a file under the held-out gold directory or to the human return file in records 228+.
**Scope question for you:** untracked records numbered below 228 (e.g. 100-107) and the evidence directories `155-jdk-probe/`, `205-jdk-probe-4/`, `233-evidence/` are also uncommitted; this proposal does not include them unless you extend it.

Suggested message: `phase-05: 5A evidence records 228-452 (order 358 execution)`

## P4 — tests/datasets independent tests (test-engineer) — HOLD

4 paths — list `451-commit-p4-tests-datasets.paths.txt`. Not proposed for commit now: the suite aborts at the TLS helper's certificate commands until BC-R4-2 is resolved, and 7 FAIL + 3 ERROR need the test-engineer retarget for BD-4/BD-1/D13 (record 373); it has not run against the real b2 entry (record 420 L5).
