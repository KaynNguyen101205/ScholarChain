# Phase 4B2 human acceptance package

**No human acceptance exists for 4B2.** `code-reviewer` returned APPROVE (`18`), which is not human acceptance. Nothing was staged or committed. Phase 4 is not complete. G1 and G2 stay open. J02 to J06 and J09 were not started.

## 1. State

| Item | Value |
|---|---|
| Branch, HEAD | `main`, `fcdd3cfd5c7707cbef32b6f2dc4324430a4d194d` |
| Staged | 0 |
| Unstaged | 2, both accepted 4B1 changes: `build.sbt`, `modules/core/src/test/resources/domain/README.md` |
| 4B1 pin, inventory `08` | 17 of 19 unchanged. The 2 expected differences are `HadoopTestWiringSpec.scala` (its source list) and `SpikeScratchContainmentSpec.scala` (L1 fixed) |
| Final source snapshot | `gates/t2/t2-check.post.sha256`, 190 paths, its own SHA-256 `3162ccef223c04ee2ee67201a5276e8ab3df1c7adaa4cbf8ff53363cc8c50f80` |
| Live tree at packaging | Equal to that snapshot: `gates/t2/live-check-3.pre.sha256` |
| 4B2 delta | 54 paths, about 16,200 lines: `raw/final-4b2-delta-paths.txt`, with hashes in `raw/final-4b2-delta.sha256`. All in `modules/hadoop/` (JOBS.md and 37 source files) and `tests/adversarial/hadoop/` (16). No core, build, ledger, hook or marker change |
| Final integrated check | `raw/t2/t2-check.out.txt`, `exit=0`. contractTests 541, core 1052, core212 1052, hadoop 542, sparkAnalytics 5, all Passed. 0 warn, error or FAILED lines. Bracketed by identical pre and post snapshots |

**Source-to-gate association is direct for 4B2.** Every cited gate has a pre-gate and a post-gate snapshot, and the cited runs' snapshots carry the same SHA-256 as the final gate.

## 2. Cited local runs

Run by the orchestrator after the last source change, inside an empty network namespace (`unshare --map-current-user --net`), on Java 17, bracketed by `gates/final-runs-2/`. Evidence is in `raw/final-runs-2/`.

| Value | Real sample | Synthetic fixture |
|---|---|---|
| Input | `datasets/samples/dblp-real/dblp-real-sample.xml` | `datasets/samples/fixtures/dblp-seed-works.synthetic.xml` |
| Evidence class, snapshot | `REAL_RESERIALIZED`, `2026-10-03` | `SYNTHETIC`, `fixture-synthetic` |
| Run ID | `run-31cee2b93d0449d8242548bb6fddc015` | `run-5dc821426346ecd46b0f7a7bcb33c371` |
| Outcome, exit, supervisor | SUCCEEDED, 0, CLEAN_EXIT | SUCCEEDED, 0, CLEAN_EXIT |
| J01 INPUT, ACCEPTED, REJECTED | 10, 10, 0 | 6, 4, 2 |
| Rejects | none | 2 `UNSUPPORTED_RECORD_TYPE`, tag `article` |
| Conflicts, duplicates | 0, 0 | 0, 0 |
| Works, DOI populated, DOI not shaped | 10, 5, 5 | 4, 0, 4 |
| Mentions, ORCID assertions | 25, 1 | 8, 3 |
| Venues | 2 | 1 |
| Teams, solo, maximum size | 10, 5, 7 | 4, 1, 3 |
| Largest pair expansion | 21 | 3 |
| Pair budget = EMITTED_PAIR = pair lines | 38 | 5 |
| Map output bytes, materialized (J01) | 28329, 3636 | 11849, 2161 |

Expected values from design section 13, computed before implementation from a separate Python read, match exactly. `/tmp/hadoop` and the repository root were unchanged across the runs.

## 3. Counter definitions

Units and meanings: `01-frozen-design.md` section 10, with the additions in `04` (`UNMAPPED_RECORD_TEXT`, `UNMAPPED_ATTRIBUTE`) and `06` (`PUBLISHED_WORKS`, `PUBLISHED_MENTIONS`). `modules/hadoop/JOBS.md` holds the full table.

**Required group `ScholarChainIngest`:**

| Counter | Unit |
|---|---|
| `INPUT`, `ACCEPTED`, `REJECTED`, `DUPLICATE`, `MISSING_KEY`, `SCHEMA_FAILURE` | records |
| `CONFLICT` | groups |
| `OVERSIZE_BLOCK` | blocks, always 0: no blocking exists here |
| `OVERSIZE_AUTHOR_TEAM` | teams |
| `EMITTED_PAIR` | pairs |

**Group `ScholarChainDblp`:**

| Counter | Unit |
|---|---|
| `REJECT_<reason>`, `RECORD_TYPE_<tag>` | records |
| `MENTIONS`, `PUBLISHED_MENTIONS`, `AUTHOR_ORCID_ASSERTIONS` | mentions |
| `TEAMS`, `TEAMS_ZERO_AUTHOR`, `TEAMS_SOLO` | teams |
| `UNMAPPED_CHILD_ELEMENT` | elements |
| `UNMAPPED_ATTRIBUTE` | attributes |
| `UNMAPPED_RECORD_TEXT` | text runs |
| `SOURCE_URL_EXACT_DUPLICATE`, `LINK_VALUES_*` | values |
| `VENUE_NAME_VARIANT` | groups |
| The five R3 outcomes, `PUBLISHED_WORKS` | works |

Hadoop creates a counter only when it is incremented, so an absent counter is 0.

## 4. Rejects, refusals and outcomes

**Record rejects, 17 reasons:** in `03`, plus `TOO_MANY_ENTITY_REFS` and `MULTIPLE_TITLES` from addendum `04`.

**Run refusals:**
- `FRAMING_FAILED`, with 8 reasons.
- `UNSUPPORTED_ENCODING`.
- `UNSUPPORTED_COMPRESSION`.
- `ENTITY_TABLE_REFUSED`, with 9 reasons.
- `TRAILING_COMPRESSED_BYTES`, from D1.
- `UNSAFE_RUN_PATH`, from D2 and D3.

**Run failures:**
- `PLAN_RECORD_MISMATCH` and `INPUT_CHANGED`, from F2.
- Gate refusals including `MISSING_RUN_COMPLETION`, `COMPLETION_MISMATCH` and `NOT_IN_RUN_LAYOUT`, from F1.

**Outcomes and exit codes:** SUCCEEDED 0, REFUSED 2, FAILED 3, BOUND_EXCEEDED 4, TIMED_OUT 5, TIMED_OUT_KILL_UNCONFIRMED 6. The harness adds 7 for the process limit and 8 for unconfirmed termination.

## 5. Bound enforcement evidence

Each of these comes from a test that passed in t2, or from measurements in `raw/t1/logs/adversarial-all-01.txt`.

| Bound or mechanism | Evidence |
|---|---|
| `maxInputBytes`, planning bounds, `maxDecompressedBytes` | REFUSED exit 2, no job. Decompressed bound exact at 20,368 refused, 20,369 accepted |
| gzip trailing bytes | 5 trailers, each REFUSED `TRAILING_COMPRESSED_BYTES` at compressed offset 208, with no job |
| `maxGroupValues`, `maxPairsTotal`, `maxPairsPerTask` | BOUND_EXCEEDED. For `maxPairsTotal`, J08 is not submitted |
| Watchdog | Polled. Limit 8,388,608, peak 18,876,030, overshoot 10,487,422, kill requested then acknowledged. **It is not a disk quota** |
| Deadline | Covers planning and submission. The kill came 5,052 ms after start. A blocked submission was bounded at 2,014 ms and reported `KILL_UNCONFIRMED` |
| Kill states | No driver path produces `KILL_CONFIRMED`. A stubborn mapper kept running after the driver returned (heartbeat 191 to 206). Only the parent's observed exit added `KILL_CONFIRMED` |
| Process termination | `TERMINATED_AFTER_TERM` (exit 143); `TERMINATED_AFTER_KILL` for a child that ignores SIGTERM (exit 137) |
| Publication | Every partial or failed state is refused, including physical pair files after a failed run and "J08 published, run not finalized". **It is never claimed that no physical file exists** |
| External entities | Never resolved. Atime canary unchanged; the `&canary;` record became `UNRESOLVED_ENTITY` |
| Repeatability | Same RunId gives byte-identical part files; split sizes and reducer counts give equal multisets; a new RunId gives equality after masking. Exactly-once holds across a split-size matrix |

## 6. Review history

| Round | Verdict | Findings |
|---|---|---|
| Review 1 (`12`) | REQUEST_CHANGES | F1 Medium (gate accepted unfinalized pairs), F2, F3, F4 Low |
| Repairs | `14`, `16` | All four fixed; one stale test expectation corrected as amendment 4 requires |
| Review 2 (`18`) | **APPROVE** | F1 to F4 closed. F5 Low, non-blocking |

Defects found and fixed earlier by independent tests (`08`, `10`):
- D1: gzip trailing bytes.
- D2: a comma in a path split a Hadoop list.
- D3: a space was re-encoded as `%20`. Root cause established with Flight Recorder evidence.
- D4: a load-dependent test.

## 7. Incidents and residues for the human

Nothing was deleted by any agent.

1. **`/tmp/hadoop`**, 139 empty directories from the 4B1 mutation runs. It is unchanged throughout 4B2. The cleanup proposal is in `../phase-4b1/handoff/03a-proposed-human-cleanup.sh`. Before using it, run a fresh inventory and an ancestor-symlink check.
2. **Six directory trees in the repository root**, 109 directories and 0 files, created by defect D2 during test-engineer development runs: `root`, `design bounds-0d5e0b09-...`, `design stream bound-3bac38b2-...`, two `stream bound equal-...`, and `stream bound plus one-...`. Git does not list them, because they hold no file. Listing: `raw/t1/stray-repo-root-trees-listing.txt`. No cleanup proposal is written for them. They need a human inventory first.
3. **The stray `.pyc`** from 4B1.
4. **`~/.java/.userPrefs`** from 4B1.
5. **Large retained test run directories** under `modules/hadoop/target/`. That location is ignored by Git.

## 8. Remaining limitations

**Evidence scope:**
- G1 and G2 open. Real evidence is the 10 re-serialized `inproceedings` records only. Article and every other type are rejected by ruling R1. Synthetic tests are no evidence of any upstream shape.
- Local mode only. No EMR run, no job-jar main class, no corpus scale. All bounds are unevaluated.
- No linkage yield, identity quality, DBLP raw-shape support or Phase 4 completion is established. The runs supply evidence only for the "at least two real MapReduce jobs" item, in local mode.

**Known design limits:**
- Planning reads the input on the driver, and the input is read three times in total. This must be revisited for corpus scale.
- The F2 input re-hash cannot see a change that is restored before the re-check.
- The path rule refuses spaces, commas and non-ASCII characters in paths.
- `DOI_CONTRACT_INVALID` is not reachable through `lexicalDoi`.

**Contract and integration gaps:**
- `work-v1` has no slot for unmapped children or attributes, and `sourceAuthorIds` cannot name its source field. These are counted, not preserved.
- Spark cannot use the Hadoop-local publication gate. That is a Phase 6 gap.

**Test sensitivity:**
- F5, and other short-deadline tests in the same timing class. They passed in every recorded gate.

**Carried from 4B1, unchanged:** the 4B1 limitations in `../phase-4b1/24-human-gate.md`, including Scala 2.12 independent coverage and the `lexicalDoi` length limitation.

## 9. Decisions for the human

| ID | Decision |
|---|---|
| A1 | Accept or reject 4B2 as the local DBLP vertical slice J01, J07 and J08 |
| A2 | Commit scope for 4B1 and 4B2 together. The implementation delta has 0 trailing-whitespace lines. The 4B2 evidence has 231 such lines in 20 files, mostly raw logs kept byte-exact. That needs a preservation decision, as in 4B1 and Phase 3 |
| A3 | Cleanup of the residues in section 7 |
| A4 | Whether F5 and the other short-deadline tests are hardened before the next phase |
| A5 | Order for a raw DBLP sample to begin G1 work (D5, D6), and the next slice: J02 to J06 depend on D1 and D4 from Phase 4A |
