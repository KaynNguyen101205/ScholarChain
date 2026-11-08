# 4K handoff: retention close and the offline J03/J04 ORCID integration (orchestrator; human order `20`)

**Status.**
- **Workstream 2 (J03/J04).** COMPLETE and reviewed. code-reviewer gave APPROVE (4K-FINAL-CR-1). Its condition was met by gate r11.
- **Workstream 1 (retention).** Everything is ready, and the deletion itself is PENDING. The reviewed deletion script is the human's to run: the project guard blocks recursive deletion by agents. Until that run, no deletion is claimed. The manifest's Step B is prepared but not applied.
- **No out-of-scope action was taken.** No network request was made. Nothing was acquired, retried or capped. No credentials, AWS or Terraform were used. Nothing was staged, committed or pushed. No cache traversal by agents.
- **Repository state.** HEAD is `27ec5676484d3271131636e5fd6297ff1f773872`, with 0 staged.
- **Record content.** This record holds no raw iD and no DOI string.

## 1. Preconditions and acceptance

- **Record 19 accepted.** The human accepted J02 ORCID and the D-1 comparison within record 19's scope. The process deviations recorded in records 18 and 19 are acknowledged.
- **Preconditions checked, all OK (`gates/retention-close/pre-deletion-verify.txt`):**
  - HEAD `27ec5676…` and an empty index;
  - the full record 19 handoff pin `gates/j02-d1-handoff.sha256` (10 entries, including the D-1 receipt `gates/d1-run/`), exit 0, 0 not OK;
  - the r9 tree pin, 0 mismatches.
- **The 644 prior exclusions** were not touched by this order. They stay excluded from any commit proposal.
- **Newly excluded copies, accounted for separately from the 644.** These hold the holder iD or an anchor DOI:
  - `gates/dse8/replay/`: 2 files, untracked;
  - `gates/j02-te1j/`: 5 files, `frozen.{bak,v1,v2,v3}.json` and one `print*.log`.

  The raw gate logs `gates/check-j34-r10/*.out.txt` and `gates/check-j34-r11/*.out.txt` are excluded as in earlier slices. They contain times of day and pre-existing test iD strings.

## 2. Workstream 1: closing private retention

### 2.1 Verified before deletion

- **The Git-safe D-1 receipt:** `gates/d1-run/` (pre-run, stdout `2202d0eb…`, exit 0, containment), under the record 19 pin, all OK. `RESULT D-1 MATCH` is present.
- **The registered projection and sidecar** match their pins, `5613beff…` and `eea61650…`.

### 2.2 The deletion procedure (prepared by the orchestrator; reviewed)

- **Script:** `gates/retention-close/delete-b1-private.sh`, sha256 `706a3d6eaf9042139427cd891a6ef920e9f3c378b23d389572c80a41b42a1d29`. code-reviewer (4K-RET-CR-1) gave REQUEST_CHANGES with findings 1–8. They were fixed, and the re-review gave **APPROVE**.
- **Scope:** it deletes only the two literal paths:
  - `datasets/cache/orcid/orcid-works-anchor-2026-11-06-b1/`
  - `datasets/cache/orcid/orcid-works-anchor-2026-11-06-b1-d1-review/`
- **Checks before deleting:**
  - HEAD, the record 19 pin, and the projection and sidecar pins;
  - `realpath` equality and no symlink on any path component;
  - git-ignored, with no tracked file inside;
  - ownership, the same file system, and no mount below either target;
  - removability, by counts only;
  - the batch record equals the manifest pin `54eca6fc…`.
- **Checks after deleting:** `test ! -e` on both targets, the parent is kept, and the parent has exactly 2 fewer entries.
- **Logs:** each run writes a new numbered log. The logs never show a name or content from inside the targets.
- **Accepted residuals from the re-review:**
  - R1: an unreadable subdirectory could make the deletion stop part-way. It fails safe, with exit 3 and never a false PASS.
  - R2: `/proc` availability.
  - R3: compare the log's last line with the terminal before recording.
- **Status: NOT RUN.** No `deletion-*.txt` log exists. The human runs `--check`, then `--apply`, in a separate terminal, before any commit, because the script requires HEAD `27ec5676`.

### 2.3 The manifest record (dataset-engineer, 4K-RET-DSE-11)

- **Step A, applied.**
  - The validator accepts an optional I6-form `deletion` block (date, approver, `batch_record_sha256` equal to `batch_record.sha256`) on an EXECUTED `orcid-works-anchor` entry only. With the block, a fixed post-deletion note `OA_DELETED_NOTE` is required.
  - Schema documentation, and 13 SYNTHETIC tests (`datasets/tests/test_orcid_anchor_deletion_record.py`).
  - The pinned capture script `7cab3fa3…` and the order `8bf5dcda…` are unchanged.
- **Step B, prepared and not applied.** These are exact patches to:
  - the manifest entry: comment, note, `deletion` block and ORCID `next_step`;
  - `LICENSES.md`, the samples README and the schema "Recorded state";
  - two tests. This includes review F-5: the test asserting "no deletion block yet" changes together with the block.

  The patches were validated in memory and with `git apply --check`. They are applied only after the human's `RESULT APPLY PASS`, with the UTC date of the confirmed absence, followed by a dataset-side re-gate.

### 2.4 The consumed batch still refuses (offline)

- **Real tree, read-only (gate r11):**
  - `capture_orcid_anchor_batch.py --plan` exits 0 and lists both refusals: EXECUTED-or-CONSUMED, and validator verdict NOT_EXECUTABLE (CONSUMED).
  - The validator gives STRUCTURAL PASS with exit 3.
- **SYNTHETIC harness:** `test_orcid_anchor_deletion_record.py` runs four post-deletion variants: the batch directory absent, with or without the block, and with or without the empty parent. In each:
  - `--plan` refuses;
  - `--execute --confirm-batch …` exits 4 before the cache gate, with 0 transport or socket calls, no directory created, no write-mode open, and a byte-identical workspace tree.

  The same holds through the CLI. A control proves that the write guard catches writes.

### 2.5 Other restricted or derived copies, by category (none is in Git)

| Category | Where | Holds | Later decision needed |
|---|---|---|---|
| Gate replay and frozen copies | `gates/dse8/replay/` (2), `gates/j02-te1j/` (5) | holder iD or anchor DOI | Yes: keep excluded, or delete under a separate order |
| Build output from J02/J03/J04 test runs | ignored `modules/hadoop/target/**` run trees | holder iD and anchor DOI, derived from the tracked K-3c(a) fixture | Optional `sbt clean`; no private data beyond the fixture |
| D-1 harness and synthetic rehearsal | ignored `modules/hadoop/target/4k-d1/` | harness source, classes and a SYNTHETIC rehearsal; no private data (record 19 §8 I2) | Yes: eligible for cleanup |
| Session scratchpad | `/tmp/claude-1000/<session>/scratchpad` (about 118 entries) | the test-engineer mutant and superseded-freeze copies; copies of three tracked dataset files; logs; dataset-engineer's suite baseline | Yes: clear at session end |
| Session transcripts and tool results | `~/.claude/projects/<project>/` | a public tracked Crossref work ID that embeds an anchor DOI (one test-engineer probe); a Phase 3I iD already in HEAD (one tool-result file). No content from the private batch body | Human's decision |
| Background task outputs | `/tmp/claude-1000/<session>/tasks/` | the gate and agent run logs | Clear at session end |
| 4I private review archive | `~/scholarchain-review-archives` | handled under 4I I6 | No |

## 3. Workstream 2: offline J03/J04 integration

### 3.1 Rules settled (record 21; policy)

- **Consults:**
  - hadoop-engineer (4K-J34-HE-C1);
  - entity-resolution-engineer (4K-J34-ER-C1);
  - test-engineer (4K-J34-TE-C1).
- **Orchestrator rulings R-1 to R-10, with §2a (record 21).** These are routine choices within existing contracts and ownership, and they need no human decision. Each lists its alternative.
  - **Records:** hadoop-local `orcid-doi-index-v1` and `orcid-doi-listing-v1`. **No `modules/core` change.**
  - **Upstream role:** a new `ORCID_CLAIMS` role, with R5 kept. The completion now allows up to 3 upstreams.
  - **Runs:** three real runs, with fixed counting runs `k(d)` and `c(d, s)`.
  - **The holder iD is provenance only.** It is never an `orcid` observation, and no researcher ID is minted.
  - **Changes to existing output:** only J03 `INPUT` and `ACCEPTED` change. Every other C5 byte and counter is unchanged.
  - **The 4H report** refuses ORCID-bearing runs.
- **Policy `modules/entity-resolution/policy/orcid-doi-listing-join-v1.md`, sha256 `f782546d…`.** code-reviewer approved it on the third pass, after review findings 1–7 and N1–N3 were fixed. Choices **OJ-1 to OJ-9** (its §14) are listed for the human's confirmation.

### 3.2 Implementation (hadoop-engineer, 4K-J34-HE-1 to HE-4; Scala 3 `hadoop` on `core`)

- **J03:**
  - It validates the bound ORCID J02 run through its gate: completion, run, snapshot, source, policy `orcid-works-slice-v1` and outcome.
  - It indexes only claims with status ONE and a joinable normalized DOI.
  - NONE (N-0 and N-R), MALFORMED, CONFLICT and redacted claims are counted separately and never indexed.
  - Integrity failures fail the run, for example `ORCID_CLAIM_KEY_COLLISION`, a decode failure, or an origin mismatch.
- **J04:**
  - One listing record per DOI key. It carries the C5 `eig1` group ID, or the single subject's least `observationId`, or nothing.
  - Per-source provenance is kept: SourceRef, origin run and policy for each observation; the ORCID snapshot, the J02 run and the policy for each claim.
  - Listings are never group members or conflict subjects.
- **Boundaries kept:**
  - the candidate run refuses `UPSTREAM_SET_INCONSISTENT` before any write;
  - J09 refuses;
  - the 4H report refuses (R-7);
  - C5 part files are byte-identical with and without ORCID.
- **Coverage producer:** `LocalOrcidCoverageReport`, on the test classpath, with the pure `OrcidCoverageClassifiers`. Every row cites exact evidence: a counter with its run-outcome hash, a part file with its sha256 and completion hash, a tracked file or tool with its sha256, or a manifest key with the manifest sha256.

### 3.3 Independent verification (test-engineer, 4K-J34-TE-1 to TE-4)

- **Layer A oracle.** `expected_orcid_identifier.py` is frozen from the policy, the contracts and the tracked inputs only. It is pinned in `gates/layer-a-freeze.sha256`.
  - **Independence:** it rests on test-engineer's repeated report that it read nothing under `modules/hadoop/src/main` before the freeze. hadoop-engineer had already begun editing when the pin was taken, so the pin time is not evidence of independence.
- **Real-run tracking (`OrcidIdentifierRealAdversarialSpec`).** The real entry points J02 → J03 → J04 run on the registered projection plus the tracked DBLP S1/S2, Crossref cohort and OpenAlex pilot inputs. The one normalized claim is tracked:
  - its J02 `claims` line;
  - the J03 `orcid-doi-index` line, whose `claimLineSha256` is that line's hash;
  - the J04 `orcid-doi-listings` record, whose `indexLineSha256` is the index line's hash.

  Every figure is compared with Layer A.
- **Other specs:** SYNTHETIC, gate, downstream-boundary and coverage specs.
- **Coverage checker.** `check_orcid_coverage.py` recomputes every row, key, J5 condition and category (C-J included). It verifies all 62 evidence hashes and has 26 SYNTHETIC self-test cases. Six mutants are rejected.
- **Findings and owner repairs:**
  - FIND-1 to FIND-4 were closed by hadoop-engineer;
  - review F-2 was closed by test-engineer.
- **Reference.** The claim is referenced by `orcid-work-claims.expected.json` (sha `17b02253…`, claim index 0), the projection's `recordOrdinal` 1 and `putCodeOrdinal`, the J02 RunId, and the J04 `eig1` group ID. That is within K-3c(a), and no new raw copy entered Git.

### 3.4 Coverage table (REAL; from the actual run outputs, via the producer's `coverage.json`, recomputed by the checker)

- **Reading the figures.** Every figure is "k of n". It holds by construction, and it is not ORCID coverage of DBLP, a match rate or linkage yield.
- **Evidence column.** It names the counter or file. The full hashed citation is in `coverage.json`, written by `OrcidIdentifierTrackedSpec` and checked by `OrcidCoverageAdversarialSpec`.

| ID | Metric | Unit | Value | Evidence |
|---|---|---|---|---|
| F-1 | DOI-bearing DBLP anchor works | DBLP work | **29 of 42** accepted S1+S2 works | `select_orcid_anchor_cohort.py` (verified figures); sidecar `anchorDoiCount` |
| F-2 | Anchor DOIs | normalized DOI | **29** (1:1 with F-1) | sidecar `anchorDoiListSha256` |
| F-3 | Cohort iDs | iD | **12 of 14** eligible (K-3e(i) excludes 2) | manifest `execution.accounting.n`; selector |
| F-4 | Eligible (iD, anchor DOI) pairs | pair | **12**, over 7 of 29 anchor DOIs, 1 per iD | `count_orcid_anchor_pairs.py`, rule `orcid-anchor-pairs-v1` |
| F-5 | Attempted requests | request | **2 of 12** | manifest `execution.accounting.attempted` |
| F-6 | Recorded iDs | iD | **1 of 12** (1 of 2 attempted) | manifest `ok_recorded` |
| F-7 | Stopped iDs | iD | **1 of 12**, `BODY_OVER_CAP` | manifest `stopped` |
| F-8 | Skipped iDs | iD | **10 of 12**, `AFTER_STOP` | manifest `skipped` |
| F-9 | Cap-excluded iDs | iD | **0 of 12** | manifest `tracked_cap_excluded` |
| F-10 | Unresolved-acquisition pairs | pair | **11 of 12** (1 + 10) | manifest outcomes, mapped to pairs |
| F-11 | Projection records; J02 input | record | **1 of 1**; J02 `INPUT` 1 | sidecar; J02 counter |
| F-12 | J02 claims | claim | `CLAIMS` 1, `PUBLISHED_CLAIMS` 1 | J02 counters |
| F-13 | Claims by DOI status | claim | ONE 1; MALFORMED 0; CONFLICT 0; NONE 0 (N-0 0, N-R 0); redacted 0; of 1 | J03 `ORCID_CLAIMS_*` counters (J02 cross-check) |
| F-14 | Index-eligible claims | claim | **1 of 1** | J03 `ORCID_CLAIMS_INDEXED` |
| F-15 | ORCID listing keys | DOI key | **1** | J04 `orcid-doi-listings` parts in k(d) = IR-S1-CR-O |
| F-16 | Anchor DOIs with a listing | anchor DOI | **1 of 29** | same |
| F-17 | DBLP anchor works with a DOI-joined listing | DBLP work | **1 of 29** | J03 `observations` and J04 listings, IR-S1-CR-O |
| F-18 | Pair states | pair | LISTED_AS_OWN_DOI 1; NOT_RETRIEVED(BODY_OVER_CAP) 1; NOT_RETRIEVED(AFTER_STOP) 10; the other 4 states 0; of 12 | §9.1 over the manifest, sidecar and listings |
| F-19 | Listed among observed pairs | pair | **1 of 1** | §9.1 |
| F-20 | Listings outside the counted pairs (C-X) | (holder, anchor DOI) | **0** | J04 listings and pair set |
| F-21 | Multi-holder keys; repeat listings | key; claim | **0; 0** | J04 counters |
| F-22 | Year classes per source | (listing, source) | DBLP REPEATED 1; Crossref REPEATED 1; OpenAlex SOURCE_NOT_IN_RUN 1 | listings of k(d); `observations` and `works` parts of c(d, s) |
| F-23 | Newly supplied years | listing | **0 of 1** | same |
| F-24 | Provenance kinds | listing | stated HOLDER_OWN_ID × IMPLIED 1; effective HOLDER_OWN_ID 1 | J04 listing members |
| F-25 | Retained groups of recorded iDs | work group | **1 of 4** | sidecar |
| F-26 | Retained work summaries | work summary | **1 of 4**, as recorded in record 19 §4. PRIVATE-DERIVED; not replayable | record 19 (sha-pinned) |

**Per-run counts, real data:**

| Run | Sources on the claim's key | Attachment | J03 `INPUT`/`ACCEPTED` | Role |
|---|---|---|---|---|
| IR-S1-CR-O | DBLP, Crossref | existing C5 group, `eig1` unchanged, 2 members | +1/+1 (63/63) | counting run k(d) |
| IR-S2-CR-O | Crossref | single subject | +1/+1 (41/41) | reported per run only |
| IR-S2-OA-O | none | none (J-4; not a refusal) | +1/+1 (143/143) | reported per run only |

In every run, every other C5 counter, and every C5 part, equals the base.

**Categories.** Each is reported separately:

| Category | Count |
|---|---|
| Malformed DOI (C-M) | 0 |
| Conflicting DOI (C-C) | 0 |
| Missing DOI (C-N: N-0 0, N-R 0) | 0 |
| Redacted / non-anchor (C-R) | 0 |
| Observed, not published (C-J) | 0 |
| Retrieved, not tracked (C-T) | 0 |
| **Unresolved acquisition (C-U)** | **11 iDs and 11 pairs** (1 stopped, 10 skipped). Never "not listed" |
| Listing undetermined (C-D) | 0 |
| Not listed as own (C-O) | 0 |
| Outside the counted pairs (C-X) | 0 |

**J5 conditions on the key (4H, (a) to (e), over both Crossref runs).** Evaluated, all 0.

**J04 conflicts on the key.** 0.

**What the joined ORCID claim adds:**
- **Additional source evidence:**
  - a provider-stated listing of the anchor DOI as the holder's own DOI;
  - its year, REPEATED with both DBLP and Crossref;
  - the provider-stated provenance kinds (HOLDER_OWN_ID, assertion origin IMPLIED).

  This is not independent corroboration of any DBLP or Crossref ORCID assertion, because the cohort was selected from those assertions.
- **Newly supplied bibliographic value: none (0 of 1).** Title and type are not carried by the claim contract, and the year repeats.
- **Repeats:** the DOI, by construction (the join key), and the year.
- **Conflicts:** none.
- **Unresolved:** 11 of 12 pairs, 11 of 12 iDs (acquisition), and 28 of 29 anchor DOIs with no observation.

**SYNTHETIC cases.** These are labelled, never summed with real figures, and kept in separate specs:
- every category, every pair state 1–6, and every year class;
- `NEWLY_SUPPLIED`, `ORCID_INTERNAL_DIFFERS`;
- J-2, J-3 and J-4;
- J5 (a)–(e), and NOT_EVALUATED.

They live in `LocalOrcidCoverageClassifiersSpec`, `OrcidIdentifierSyntheticAdversarialSpec` and the checker's self-test.

## 4. Gates and pins

**Gate of record r11 (`gates/check-j34-r11/`, summary sha256 `5a160478…`):**
- **`sbt check`:** exit 0, 0 `*** FAILED`:

  | Project | Tests |
  |---|---|
  | contractTests | 912 |
  | core | 1737 |
  | core212 | 1737 |
  | hadoop | 1900 |
  | sparkAnalytics | 97 |

  `markTestRun` refreshed. **1 canceled:** the known permission test, "an unreadable directory is rethrown, even under the vanishable root".
- **Dataset suite:** 1502 OK. The baseline was 1489; 13 new tests.
- **Validator:** STRUCTURAL PASS, exit 3, with the batch NOT_EXECUTABLE (CONSUMED).
- **Other dataset checks:** cohort MATCH; `--plan` refuses; pairs exit 0.
- **Oracle `--check`, 4 of 4:**
  - `expected_orcid_identifier.py`, 14 identities;
  - `expected_identifier_demo.py`;
  - `expected_crossref_enrichment.py`;
  - `expected_orcid_claims.py`.
- **Pins:** Layer A freeze, the J02 expectation, fixtures 98/98, the registered fixture and sidecar, the record 19 pin, and the r11 tree before and after, all OK. 0 `__pycache__`.

**How failures and repeats were disposed of:**
- **Gate r10 (`gates/check-j34-r10/`).** `sbt check` exited 1 in `scalafmtCheck` on 8 unformatted files (4 hadoop-engineer, 4 test-engineer), before any test ran. Every other check passed. This was classified under G-2 and kept as evidence. Each owner formatted only its own files.
- **Intermediate failures,** each fixed by its owner and rerun:
  - hadoop-engineer's first coverage run mis-keyed J02 `stats`;
  - test-engineer had 2 spec compile errors, a 4H-refusal test that was not exercising R-7, and a wiring-registry miss;
  - one expected failure followed the FIND-2 format change.

**Pins:**
- `gates/tree.4k-package-r11.sha256`, built the same way as r9;
- `gates/delta-4k-cumulative-r11.sha256`;
- `gates/delta-order20-r11.sha256`: 37 files, 22 new and 15 changed against r9;
- `gates/layer-a-freeze.sha256`;
- `gates/retention-close/delete-b1-private.sh` (`706a3d6e…`).

## 5. Reviews

| Review | Verdict |
|---|---|
| Deletion script (4K-RET-CR-1) | APPROVE after 1 round |
| Policy (4K-J34-CR-1) | APPROVE on the 3rd pass |
| Final delta (4K-FINAL-CR-1) | APPROVE |

The final delta review raised F-1 to F-6. All are closed except F-5, which is carried into Step B. The confirmation pass found no new defect, and its condition was met by r11. Non-blocking Info items carried:
- N-1 and N-2: JOBS.md wording at :1048 and :1099. N-1 should name the two oracle-reading specs; N-2 is the stale evidence list.
- N-3: J5 is NOT_EVALUATED when any oversize group exists. This fails closed.

## 6. Deviations (this order)

- **Orchestrator.**
  - I first issued the policy-writing order to a fresh agent without the consult draft. I stopped it before it wrote anything, and reissued the order to the consult agent.
  - My note to test-engineer that "only `INPUT` changes" was imprecise. R-5a corrected it.
- **test-engineer:**
  - one probe printed a public Crossref work ID (it embeds a tracked anchor DOI) into its transcript;
  - a `--help` call rewrote `identifier-demo.expected.json` with identical bytes and a new mtime;
  - a superseded freeze was copied to the scratchpad and then removed;
  - scratch files were written;
  - `find` was used over completed run roots under `modules/hadoop/target` while G-1 was FREE.
- **entity-resolution-engineer:** one manifest grep showed a Phase 3I iD already in HEAD.
- **dataset-engineer:**
  - a suite-baseline file was written to the scratchpad;
  - a diff preview was persisted by the harness under `~/.claude` (it holds a pre-existing tracked iD).
- **hadoop-engineer:**
  - one guard-blocked heredoc was redone with Edit;
  - a `find` over `modules/hadoop/target` timed out;
  - the producer runs the tracked dataset tools in a `python3` child inside the sbt test process tree. That is not the dataset suite, and G-1 does not address it.
- **Nothing under `datasets/cache/`** was listed, traversed or read by any agent. The human's script, when run, reads only the two targets and the one pinned batch record.

## 7. Phase 4 reconciliation

**Basis:**
- the pinned assignment `a139f4a`, Phase 4 (README 1107–1199) and the Hadoop requirements (2192–2246);
- the Course HQ clarifications (`phase-4h/01`);
- the residual ledger R1–R15 (`next-slice-4g/03`), updated with 4G–4K.

**Done, within each slice's accepted scope:**
- DBLP extraction (J01);
- Crossref J02 (R1);
- ORCID J02 (R2), with J03/J04 now integrated offline by this order, pending acceptance;
- exact identifiers and joins (J03/J04) for DOI, ORCID and OpenAlex;
- candidate blocks and MatchCandidate (J05/J06);
- teams and pairs (J07/J08);
- the mention-level graph export (J09, R6 mention level);
- counters, partitioning, idempotent paths, compression and determinism;
- local integration tests, the adversarial suite, and per-slice code-reviewer approvals.

**(A) Needed to close Phase 4 locally (offline, no new data):**
1. Commit the accepted 4G–4K work. Everything since `27ec567` is uncommitted: records 03–22, J02 ORCID, J03/J04 ORCID and the policies. This also needs the deletion run and Step B.
2. R14 carried defects. Each owner closes its own repairs.
3. A Phase 4 integrated report:
   - a combined job graph and a partition-count table (assignment report items);
   - an explicit no-shared-mutable-state statement and test;
   - the Course HQ item 1 per-source description: selection, integration, match rules, actual coverage (as §3.4 here and 4G/4H), what each source adds, and missing or conflicting handling.
4. Human scope decisions, to be recorded as accepted residuals:
   - R3, OpenAlex abstracts and venue: store, or accept counting;
   - R4, arXiv and Semantic Scholar identifiers: out of scope, or a source;
   - R7, REAL_RAW_EXTRACT use beyond J03.
5. R15, the final integrated Phase 4 code-reviewer review, after the items above or the human's acceptance of residuals.

**(B) Depends on Phase 5 identity decisions:**
- R5: venue and affiliation blocking, which needs `blocking-key-v2` and match semantics.
- R6 at the researcher level: a J09 export of match decisions.
- Any use of the J04 ORCID listings or holder iDs for identity: ESC-3, record 21 R-10.
- Counts of distinct researchers (Course HQ item 2: "authors" are mentions today).

**(C) Needs an authorized scale run or a cloud experiment:**
- R8: an integrated run of at least 100,000 DBLP works. Prerequisites (record 04):
  - the R-4J-A-1 sort fix, whose gate side needs design;
  - F-6;
  - the human's scale decision;
  - cache access.
- R10: representative maximum team size, largest pair expansion and largest blocking group (from R8).
- R11: the G1 residue, which needs a bounded dump read.
- R13: a larger OpenAlex real sample, which needs an acquisition order. More ORCID evidence would need a cap decision and a new batch.
- R9: the EMR smoke script and run. Infrastructure authorship (Phases 12–13) and a human-approved plan come first.
- Course HQ item 2: distributed performance at several data sizes, within the under-$25 cost guidance.
- R12: acquisition readiness, which is all governance.

## 8. One prioritized next action

**The human runs the reviewed deletion script now (`--check`, then `--apply`). Then, in one order:**
- authorize dataset-engineer's Step B and its dataset re-gate;
- authorize a commit proposal for the reviewed 4K package (records 03–22 with their Git-safe gates, the J02 and J03/J04 ORCID code, the policies and the tests), excluding the 644 prior exclusions and the newly excluded copies in §1.

**Why this first:**
- The retention cutoff is 2026-11-30 23:59 America/Chicago, and the script requires HEAD `27ec5676`, so it must run before any commit.
- Every later Phase 4 step in (A) builds on this uncommitted work.

## 9. For the human's confirmation

- Rulings R-1 to R-10 and §2a (record 21).
- Policy choices OJ-1 to OJ-9 (`orcid-doi-listing-join-v1` §14).
- Step B patches: applied only after `RESULT APPLY PASS`.
