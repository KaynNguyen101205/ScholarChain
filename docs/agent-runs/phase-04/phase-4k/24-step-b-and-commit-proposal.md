# 4K: Step B applied, verification, and the 4K commit proposal (orchestrator; human order `23`)

**Status.**
- Step B is applied and reviewed: code-reviewer gave APPROVE (4K-STEPB-CR-1), and its condition was met by gate r12.
- The commit proposal is prepared below. **Nothing is staged, committed or pushed.**
- HEAD is `27ec5676484d3271131636e5fd6297ff1f773872`, and the index is empty.
- Staging, commit, push and any further deletion are separate human decisions.
- This record holds no raw iD and no DOI string.

## 1. Checkpoint and deletion receipt

- **Checkpoint:** HEAD `27ec5676…`, 0 staged. The record 22 handoff pin `gates/retention-j34-handoff.sha256` (`fd2fdc58…`) has 11 of 11 entries OK.
- **Receipt: the human's terminal run of the reviewed script** `gates/retention-close/delete-b1-private.sh` (`706a3d6e…`). Pinned in `gates/retention-close/deletion-receipt.sha256`:
  - `deletion-check-1.txt` (`ccf53cbf…`): every check PASS, ending `RESULT CHECK PASS, nothing deleted`.
  - `deletion-apply-1.txt` (`c0ee2a77…`): run on 2026-11-08 (UTC). It shows:
    - rm exit codes 0 and 0;
    - `test ! -e` absent for `datasets/cache/orcid/orcid-works-anchor-2026-11-06-b1` and `…-b1-d1-review`;
    - the parent kept, with direct entries 2 before and 0 after;
    - `RESULT APPLY PASS`.
- **No cache read in this step.** Neither the orchestrator nor any agent traversed the cache. The receipt was used as recorded.
- **Scope.** The receipt covers only the two directories. Other restricted copies still need their own disposition (§5).

## 2. Step B (dataset-engineer, 4K-RET-DSE-12)

**Applied:**
- The real entry now carries `deletion: {date: "2026-11-08", approver: "human project owner", batch_record_sha256: 54eca6fc…}` and the post-deletion note `OA_DELETED_NOTE`.
- Past-tense prose in the manifest comment, the ORCID `next_step`, `LICENSES.md`, `samples/README.md` and the schema "Recorded state". It attributes the deletion to the human's terminal run, cites the receipt and the UTC date, and records no other deletion.
- **F-5** (final-review item) is closed. The "no deletion block yet" test was replaced by an assertion of the exact block, and no other test asserts its absence.
- **Two test-helper fixes, beyond the prepared patch:** `Workspace.strip_post_run` and `_pre_run` now also drop `deletion`. The validator refuses the block on a non-EXECUTED entry, so these fixes are required, not relaxations. The review confirmed no assertion was weakened.

**Preserved:**
- `batch_state` EXECUTED and `execution` CONSUMED;
- every pin, including the projection `5613beff…`, the sidecar `eea61650…`, the order `8bf5dcda…` and the capture script `7cab3fa3…`.

**Dataset verification:**
- Affected anchor modules: 189 OK.
- Full offline suite: 1502 OK.
- The reviewed synthetic post-deletion harness: 4 variants plus the CLI case, all pass.

**Validator results, reported separately:**
- **Structural verdict:** STRUCTURAL VALIDITY: PASS.
- **Global exit code:** 3. It counts structural validity plus source readiness. All four sources are BLOCKED, with blocker counts dblp 1, openalex 23, crossref 27 and orcid 30. This is not a capture gate.
- **Batch verdict:** `orcid-works-anchor-2026-11-06-b1` is NOT_EXECUTABLE with exactly 1 blocker, CONSUMED.
- **`--plan`:** exit 0. It refuses with the EXECUTED-or-CONSUMED reason and the validator-verdict reason.

**Step B delta:** 7 files, pinned in `gates/delta-step-b-r12.sha256`.

**Scala gate.** r11 could not be reused. `LocalOrcidCoverageReport` reads the manifest and cites its sha256 as evidence, so Step B changed a covered input. A fresh gate r12 was run.

**Gate r12 (`gates/check-j34-r12/`, summary `190e6847…`):**

| Check | Result |
|---|---|
| `sbt check` | exit 0, 0 FAILED: contractTests 912, core 1737, core212 1737, hadoop 1900, sparkAnalytics 97; 1 canceled (the known permission test) |
| Dataset suite | 1502 OK |
| Validator | STRUCTURAL PASS |
| Cohort | MATCH |
| `--plan` | refuses |
| Oracles | 4 of 4 |
| Pins | Layer A, J02 expectation, fixtures 98/98, registered fixture, record 19, tree r12 before and after: all OK |

**Focused review (4K-STEPB-CR-1): APPROVE.** Two Info notes are carried for dataset-engineer's next manifest touch:
- `dataset-manifest.yaml:102` still names J03/J04 as "next";
- `manifest-schema.md:492` opens with the older ISSUED state.

## 3. The 4K commit proposal (`gates/4k-commit/`)

**Files:**

| File | Contents |
|---|---|
| `allowlist.txt` | the literal path list |
| `inventory.sha256` | sha256 of every allowlisted path, except `inventory.sha256` and `proposal-package.sha256` themselves |
| `commit-message.txt` | the exact commit message |
| `new-exclusions.txt` | path and reason |
| `excluded-log-retention.txt` | sha256 and size of every new exclusion |
| `whitespace-findings.txt` | Git's whitespace findings |
| `proposal-check.txt` | the checks |
| `make-proposal.py` | the generator; read-only on the repository, stages nothing |

**Reconciliation with `git status --porcelain --untracked-files=all`** (`proposal-check.txt`, final run):

| Group | Count | Disposition |
|---|---|---|
| Prior exclusions: `phase-4j/gates/pre/excluded-626.txt` (626) plus `phase-4j/gates/4j-accept/new-exclusions.txt` (18) | 644 | All 644 present and untouched. **Excluded** |
| New 4K exclusions (§3.1) | 17 | **Excluded**; kept in place with sha256 and size |
| Modified tracked files: `datasets/**`, `modules/hadoop/**`, `modules/spark/GraphExportReader.scala`, `modules/core/src/test/resources/domain/README.md`, `tests/adversarial/hadoop/**` | 36 | **Proposed** |
| New technical files under `modules/`, `tests/`, `datasets/` | 52 | **Proposed** |
| Planning records `docs/agent-runs/phase-04/next-slice-4k/**` | 13 | **Proposed** |
| Phase 4K records, evidence and gates `docs/agent-runs/phase-04/phase-4k/**`, including records 23 and 24 | 957 | **Proposed** |
| Proposal outputs `gates/4k-commit/`: `make-proposal.py`, `new-exclusions.txt`, `excluded-log-retention.txt`, `allowlist.txt`, `inventory.sha256`, `proposal-check.txt`, `whitespace-findings.txt`, `commit-message.txt`, `proposal-package.sha256` | 9 | **Proposed** |

**Totals.**
- At the final check, `git status` showed 1,726 entries: 36 ` M` and 1,690 `??`. They reconcile exactly as 644 + 17 + 1,058 + 7 existing proposal outputs = 1,726.
- `inventory.sha256` and `proposal-package.sha256` were written after that check, which makes 1,728 entries.
- **Proposed: 1,067 paths, of which 36 are modified, 1,031 added and 0 deleted.**
- Every proposed path is under `datasets/`, `modules/`, `tests/` or `docs/agent-runs/phase-04/`.

**How the package was built.**
- **Generated by `make-proposal.py`:** `allowlist.txt` (without the package pin), `new-exclusions.txt`, `excluded-log-retention.txt`, `whitespace-findings.txt` and `proposal-check.txt`. Its "proposal outputs: 8" count leaves out `proposal-package.sha256`.
- **Written by the orchestrator after the final generator run (review F-2):**
  1. append `proposal-package.sha256` to the allowlist and sort it;
  2. write `inventory.sha256` as `sha256sum` over every allowlisted path except `inventory.sha256` and `proposal-package.sha256`;
  3. write `proposal-package.sha256`.
- **Scope of the whitespace scan.** The generator's scan covers the 1,058 proposed paths. The proposal outputs and records 23 and 24 were checked separately with `git diff --no-index --check`, with 0 findings (review F-3).

**Replay note (review F-5).** The committed tree pins r1–r12 and some earlier pins list paths that are excluded from Git, such as the raw logs and the replay copies. They can be fully re-verified only in the original working copy, not from a fresh clone. This is the 4J pattern.

### 3.1 New exclusions (17)

| Files | Count | Why |
|---|---|---|
| `gates/dse8/replay/projection.sidecar.json`, `gates/dse8/replay/record-01.projection.json` | 2 | They hold the holder iD outside the K-3c(a) fixture set |
| `gates/j02-te1j/frozen.bak`, `frozen.v1.json`, `frozen.v2.json`, `frozen.v3.json`, `print.log`, `print2.log` | 6 | They hold the holder iD |
| Raw sbt logs over 1 MiB (4J precedent): `gates/check/check.out.txt`, `check-package/`, `check-package-r1/`, `check-j02-r8/`, `check-j02-r9/`, `check-j34-r11/`, `check-j34-r12/` `check.out.txt`, `gates/se1/a03-focused.out.txt`, `gates/se1/a04-full-test.out.txt` | 9 | Size. Each summary is committed, and each log stays verifiable by sha256 and size |

**How the holder iD was screened.** The holder was read in memory from the sidecar, and every candidate was scanned for it. The only allowed holders are the K-3c(a) set: the registered projection, the sidecar and `orcid-work-claims.expected.json`. After the 17 exclusions, **0** proposed files hold the holder iD outside that set.

**Outside the proposal in any case:**
- `datasets/cache/**`;
- the ignored `modules/hadoop/target/**` run trees and `target/4k-d1/` (the D-1 harness);
- `.claude/.last-test-run`;
- the session scratchpad, task outputs and transcripts.

### 3.2 Content checks on the proposed set

| Check | Result |
|---|---|
| Disallowed paths: under `datasets/cache`, `target/` or `/runs/`; symlinks; ignored files; `.pyc` or `__pycache__` | 0 |
| Secret-shaped values | 0 |
| CR characters | 0 |
| ORCID-shaped values | 17 distinct values, **all already in tracked HEAD content**; 0 new |
| Empty files | 22. All are empty `*.err.txt`, scalafmt or preflight outputs, kept as evidence |
| Largest files | the three tree pins r10–r12, 1,359,346 bytes each |

### 3.3 Whitespace (every finding `git diff --check` reports; nothing staged)

**Method:**
- modified tracked files: `git diff --check`;
- new files: `git diff --no-index --check /dev/null <file>`.

**Findings:**
- **Technical delta, records and planning records: 0 findings.**
- **Exception requested: 38 evidence files, all under `docs/agent-runs/phase-04/phase-4k/gates/`, with 950 findings:**
  - **949 "trailing whitespace"**, in raw test logs and console captures and in the gate `check.summary.txt` files. The summaries' "dataset suite" line ends with a space produced by `tr`.
  - **1 "new blank line at EOF"**, in `gates/dse5/4i-entry.pre.txt:70`.
- The exact paths, line numbers and types are in `gates/4k-commit/whitespace-findings.txt`.
- **Files with the most findings:**

  | File | Findings |
  |---|---|
  | `se1/a01-red-focused.out.txt` | 512 |
  | `j02-te2/a09-hadoop-test-jdk17.log` | 94 |
  | `j02-he2/b6-fulltest.out.txt` | 94 |
  | `j02-he1/a8-fulltest.out.txt` | 94 |
  | `j02-he1/a5-fulltest.out.txt` | 94 |
  | `j02-te2/a07-hadoop-test.log` | 6 |

  The remaining 32 files have 1 to 4 findings each.
- **Proposal:** commit these byte-for-byte to preserve pinned evidence. Several of them are hash-bound by record pins. This follows the 4J precedent, where the human approved 27 such files.

### 3.4 Commit message (`gates/4k-commit/commit-message.txt`)

The exact text is in that file. It ends with the attribution line.

## 4. Decisions for ratification

### 4.1 Orchestrator rulings (record 21)

| ID | Meaning | Practical effect | Source |
|---|---|---|---|
| R-1 | ORCID listings use the hadoop-local records `orcid-doi-index-v1` (J03) and `orcid-doi-listing-v1` (J04) | No `modules/core` change. `exact-identifier-*-v1` and every C5 output stay byte-identical | 21 §2; `OrcidListingRecords.scala` |
| R-1a | `identifier-run-completion-v1` allows up to 3 upstreams | One run can bind DBLP, one source and ORCID | 21 §2a |
| R-2 | New upstream role `ORCID_CLAIMS`. R5 is kept: one run per role. There are three real runs | ORCID never replaces Crossref or OpenAlex. Coverage is combined across runs at report level | 21 §2 |
| R-2a | Fixed counting runs: S1 anchors count in IR-S1-CR-O; S2 anchors count in IR-S2-CR-O (DBLP and Crossref) or IR-S2-OA-O (OpenAlex) | Each key and source is counted once. An unbound source is "not consulted" | 21 §2a; policy §2.1 |
| R-2b | The class for an unbound source is named `SOURCE_NOT_IN_RUN` | It is a fixed name in the year classes | 21 §2a; policy §8.3 |
| R-3 | Listings are attachments, never C5 group members or conflict subjects | Two holders on one DOI never cause a conflict, and group IDs never change | 21 §2; policy J-1 |
| R-4 | The holder iD is provenance only. It is never an `orcid` observation | No DBLP-person-to-iD attachment, and no researcher ID | 21 §2; policy §6 |
| R-5 | hadoop-engineer's counter names. `INPUT` includes `INPUT_ORCID_CLAIMS` | Driver invariants are defined | 21 §2 |
| R-5a | `INPUT = ACCEPTED + REJECTED` is kept. Only J03 `INPUT` and `ACCEPTED` rise, by 1 per claim | Every other C5 counter, J04 `INPUT` included, is unchanged | 21 §2a |
| R-6 | The policy (§7–§9) governs reporting | The categories stay separate. A disagreement is "DIFFERS", never a correction | 21 §2 |
| R-7 | `LocalEnrichmentReport` refuses ORCID-bearing runs | The accepted 4H measurement cannot change silently | 21 §2 |
| R-8 | New tracked files carry no raw iD and no DOI string. Claims are referenced by path, hash, ordinal and RunId | No new retention permission was needed | 21 §2 |
| R-8a | Never in tracked output: J04 key values, Crossref work and subject IDs, Crossref and ORCID `recordId` | `coverage.json` and records stay free of DOIs | 21 §2a; policy §11 |
| R-9 | The tracked manifest is the only acquisition source of truth. F-26 is cited as recorded | Nothing reads the deleted batch record | 21 §2 |
| R-10 | Not proposed: ORCID year writes, and identity, candidate or blocking use of ORCID listings | These stay out of scope and need the human or Phase 5 | 21 §2 |

### 4.2 Policy choices (`orcid-doi-listing-join-v1` §14)

| ID | Meaning | Practical effect |
|---|---|---|
| OJ-1 | The holder is not indexed in the `orcid` namespace. This is record 21 R-4 | It supersedes "by DOI and iD" in record 19 §5 |
| OJ-2 | A year disagreement is `DIFFERS`, not `CONFLICTING` | It cannot merge with DOI CONFLICT or J04 conflicts |
| OJ-3 | A MALFORMED or CONFLICT claim makes its holder's pair `PAIR_LISTING_UNDETERMINED` | Stricter than listing-v1: such a pair is never "not listed" |
| OJ-4 | Listings are attachments, not group members. This is R-3 | Group IDs that `blocking-key-v1` cites are unchanged |
| OJ-5 | `AMBIGUOUS_KEY` abstains | No subject is chosen when a key has two or more |
| OJ-6 | `NEWLY_SUPPLIED` is defined over every subject in the counting run, for the bound sources | "New" is relative to the consulted sources only |
| OJ-7 | R-5 and R-6 refuse, in REAL runs only | No silent exclusion. SYNTHETIC cases still run |
| OJ-8 | F-26 is cited only as recorded | It is PRIVATE-DERIVED and not replayable after the deletion |
| OJ-9 | Title and type are not available. No claim v2 is proposed | `year` is the only comparable bibliographic field |

## 5. Restricted copies still needing a disposition (none in the proposal)

| Copy | Location | Decision needed |
|---|---|---|
| Replay and frozen copies holding the holder iD | the 8 files in §3.1 | Keep excluded, or delete under a separate order |
| Raw logs over 1 MiB | the 9 files in §3.1. No holder iD; times of day and pre-existing test iDs | Keep excluded, or delete |
| Build output | `modules/hadoop/target/**` run trees, derived from the K-3c(a) fixture; `target/4k-d1/` harness | Optional `sbt clean` |
| Session scratchpad, task outputs and transcripts | outside the repository | Clear at session end; the human's decision |

## 6. Phase 4 reconciliation (correction to record 22 §7–§8)

**Correction.** 4G, 4H, 4I/I6 and 4J were already committed and pushed:

| Slice | Commit |
|---|---|
| 4G | `cd53f45` |
| 4H | `aa91958` |
| 4I | `cf8bc89`, `c356db2` (I6) |
| 4J | `27ec567` |

**4K is the only pending commit,** and it is proposed above. Record 22 §7 (A) item 1, "Commit the accepted 4G–4K work", and §8 now read: commit the 4K package. The other (A), (B) and (C) items in record 22 §7 stand.

## 7. Package hashes

The pins are in `gates/4k-commit/proposal-package.sha256`. They cover this record, the allowlist, the inventory, the commit message, the exclusion and retention lists, the whitespace findings and the proposal check.
