# Record 555: screened commit proposal for the b2 lane (human order 551). FOR HUMAN REVIEW: nothing is staged, committed or pushed

**Baseline.** `main` at `f4771b29d61f7a14d4fd60b98971f00265a47e19`, 6 ahead of `origin/main`, not pushed. Index empty.

**Scope.** The reviewed b2-lane changes only:
- the two run-specific bound overrides (orders 538 and 544; reviews 540 and 547, APPROVE);
- the lane evidence, records 532, 533 and 535–555.

The commit is separate from, and independent of, the other pending proposals (P3 evidence, P5 A17 delta, policy acceptance, dataset b2 lane). It can be taken before or after any of them.

## 1. Allowlist: 44 paths (3 modified, 41 added, 0 deleted)

Full list: `commit-b2-lane/allowlist.txt`. Blob sha256 of every path as proposed for the index: `commit-b2-lane/inventory.sha256`.

| Group | Paths | Owner / review |
|---|---|---|
| `modules/hadoop` main | 2 A: `InputBoundOverride.scala` 6de77823…, `WorkDirBoundOverride.scala` fc8375d6… | hadoop-engineer; 540, 547 |
| `modules/hadoop` test | 2 M: `LocalIdentifierRunner.scala` 9b266e36…, `LocalCandidateRunner.scala` 7379f5e9…<br>3 A: `InputBoundOverrideSpec.scala` 7470ebd7…, `WorkDirBoundOverrideSpec.scala` 25a8104b…, `BoundOverrideEntryPointSpec.scala` f8e65a04… | hadoop-engineer; 540, 547 |
| `modules/hadoop/JOBS.md` | 1 M, **lane hunks only**: blob 0b05f876… (see §2) | hadoop-engineer; 540, 547 |
| Lane records | 26 A: 532, 533, 535–550 (incl. diffs 539, 545, 546), 551–555 | human-owned evidence |
| `551-tools/` | 5 A: two read-only check scripts and their three outputs | orchestrator |
| `commit-b2-lane/` | 5 A: `allowlist.txt`, `inventory.sha256`, `exclusions.txt`, `commit-message.txt`, `jobs-md-lane-only.patch` | orchestrator |

(The `inventory.sha256` pin of itself is omitted, as in record 89.)

## 2. JOBS.md is split, not taken whole

The working `JOBS.md` (1076f067…) is HEAD (a9e33dc1…), plus the uncommitted A17 delta (→ 69569a52…, the hash P5 pins in record 499), plus the lane delta (records 539 and 546).

The proposal stages HEAD plus the lane hunks only:
- Blob **0b05f8768f32696763adc6fca585fb191a4ba4fa96accb0b8e68eb3ceed98b13**, produced by a clean 3-way merge (`git merge-file`, exit 0).
- Its changed lines equal the lane diff's changed lines exactly: 48 on each side, identical content.
- `commit-b2-lane/jobs-md-lane-only.patch` reproduces it from HEAD (`git apply --check --cached`: applies; result sha256 0b05f876…).
- No test reads `JOBS.md` content.

After this commit, the working `JOBS.md` differs from the commit only by the A17 hunks. P5's `JOBS.md` pin (69569a52…) must therefore be refreshed when P5 is taken; the same holds if P5 goes first.

The other 7 code files are lane-only:
- `LocalIdentifierRunner` and `LocalCandidateRunner` were byte-equal to HEAD before order 538 (snapshot hashes f49dc25a…, 76107ea5…).
- The five new files exist only because of the lane.

## 3. Gate of record (orchestrator-observed, on the exact proposed tree)

The tree is `git archive HEAD` exported to the session scratchpad, overlaid with the 8 lane code files (with `JOBS.md` = 0b05f876…). That gives 9,531 files: 9,526 from HEAD plus 5 new.

Command: `offline-sbt.sh -batch check` (`docs/agent-runs/phase-04/phase-4b1/tools/offline-sbt.sh`: JDK 17, empty network namespace, coursier offline), SBT_TIMEOUT 3600.

**Exit 0**: `[success] Total time: 779 s`, 0 `[error]` lines, 0 `*** FAIL` lines. `checkScalaBoundary: 9 projects, 27 classpaths, clean` (twice).

markTestRun, all Passed:

| Project | Tests |
|---|---|
| contractTests | 2,176 |
| core | 2,511 |
| core212 | 2,511 |
| hadoop | 2,234 |
| sparkAnalytics | 177 |
| entityResolution, rag, services, storage | 0 each |

The export tree's marker reads 2026-11-11T16:00:40Z. The repository marker was not touched. Log sha256 efb64ed1edeed32a8ce7878500c0e69e72119bbd4690114b7db1a12fedfbf239 (scratchpad). No sbt or java process remained afterwards.

These counts are lower than record 546's, which ran on the full working tree with the uncommitted A17 and other work. Every project passes without that work.

This gate tests the lane **without** the uncommitted A17, P3 or dataset changes. The tree the lane was developed and run on (with A17 and the rest) passed `sbt check` in record 546 (hadoop 2245).

## 4. Content screens (orchestrator, over all 44 paths, with JOBS.md as proposed)

| Check | Result |
|---|---|
| Pool and package membership | 0 of the 200 membership IDs (`pool/*.membership.txt`: the 24 held-out, packet-01, the 176) occur in any path. The builder tool, which stays excluded, holds none either. |
| Labels / return file | No human return file is referenced or read. No label exists in the repository or the proposal. |
| Secrets | AWS key, private-key block, GitHub token, `sk-` key and key/secret/token/password assignment patterns: 0. Certificate/key file names: 0. |
| Emails | Only the required commit attribution address in `commit-message.txt` |
| ORCID-shaped values not already in HEAD | 0 |
| OpenAlex W/A/S IDs | 0 |
| DOI / DBLP-key-shaped strings | Only synthetic test fixtures (quoted again in this record) (`10.5555/ib1`, `10.5555/ep1`, `conf/ib/1`, `conf/ib/2`, `conf/wd/1`, `conf/ep/1`), plus `JOBS.md`'s existing redaction placeholder `10.0000/scholarchain-redacted-v1`, already in HEAD |
| Record content (titles, names, affiliations) | None. Records hold IDs, hashes, counts, rule text and family labels only |
| Gold-directory path | Named in 533, 535, 550 and `exclusions.txt` (path only, no content). HEAD already names it, in records 60 and 89 |
| CR bytes / empty / > 1 MiB | 0 / 0 / 0. Largest is `JOBS.md`, 443,004 B |
| Trailing whitespace | 40 lines, all in diffs/patches: 539 17, 546 13, 545 2, `jobs-md-lane-only.patch` 8. They are unified-diff context lines of blank source lines. 0 in code, tests, `JOBS.md` or records |

## 5. Decisions for the human

- **D1 (whitespace exception).** Commit the three evidence diffs and the lane patch byte-for-byte with their 40 trailing-whitespace lines. They are hash-pinned evidence; the same exception was granted in record 89 D3.
- **D2 (blind-package builder).** Default: `pool/build_blind_package_b2.py` (1a478062…) stays excluded with the rest of `pool/`. The records pin its hash and the round-3 diff, but the tool itself would not be in Git. Alternative: add a copy under `commit-b2-lane/tools/`, as record 89 did for replay tooling. It holds no membership IDs, labels or record content; it embeds the held-out membership digest and rule constants only. Choosing this adds 1 path and regenerates the inventory.
- **D3 (dangling citations).** Lane records cite 11 records that are neither in HEAD nor in this proposal (mechanical scan of "record/order/review N" citations):
  - P3 (pending): 256, 268, 435, 456, 499;
  - the dataset b2 lane (no proposal yet): 500, 521, 530, 534;
  - outside both: 169;
  - record 05: always excluded (pool).

  The dataset b2 lane's records 500–534 and its `datasets/**` changes need their own screened proposal. Default: commit this lane now; the citations resolve as P3 and the dataset b2 proposal land. Alternative: hold this commit until both are ready.
- **D4 (gold-directory path).** Default: include. It is a location, not content, and has precedent in HEAD. Alternative: exclude records 533, 535 and 550; the lane evidence would then lack the consult and the package record.

## 6. Procedure, once approved (not run)

1. `git apply --cached commit-b2-lane/jobs-md-lane-only.patch`.
2. `git add` the other 43 allowlisted paths.
3. Verify every staged blob against `inventory.sha256`, and that `git diff --cached --name-only` equals the allowlist.
4. Commit with `commit-message.txt`.
5. Re-check that the working tree still holds the A17 `JOBS.md` hunks (working file unchanged at 1076f067…).

No push.
