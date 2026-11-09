# Record 207: obligation 3 — post-commit replay at 4255f3b2b1d05eb6d2823fd5bb9f0089e48197f3 (human order 198 §5)

Orchestrator record. Replay run by the orchestrator, exactly the record 89 §7 commands, on the committed tree before any issuance change. Log stored as `207-replay-evidence/replay-4255f3b2b1d0.log` (sha256 `2d4ea625ffb627b1dd1e46a181fa36ea16605ec4c2eacc3f0babb00e58d8eb10`); classpath file `/tmp/claude-1000/cp-post.txt` (4,318 bytes, sha256 `2dae3c625e1782914a87e13a5c01cc4695c7345e6b70b42f5b872809305e9cfd`). Run outputs under the git-ignored `modules/hadoop/target/5a/post-4255f3b2b1d0/`.

## Preconditions (observed)

HEAD `4255f3b2b1d05eb6d2823fd5bb9f0089e48197f3` (C2 ← C1 ← 62fb992); tracked tree clean (before and after); `git diff --name-only 62fb992 HEAD -- modules build.sbt project` empty, so C1/C2 changed no module, build or project code and the passing gate `gates/check-197` (exit 0; contractTests 932, core/core212 1783, hadoop 2030, sparkAnalytics 97) applies to the replayed code unchanged — no gate rerun was required. Validators after restart: 18 agents, 0 findings; 653 rows, 2406 pass, 0 fail. JDK 17 (`/usr/lib/jvm/java-17-openjdk-amd64`); `h5-post-commit.sh` runs each job in an empty network namespace (`unshare --net`).

## Commands and exits (observed)

`sbt -batch -java-home … "export hadoop/Test/fullClasspath"` exit 0 → `h5-post-commit.sh 4255f3b2… post-4255f3b2b1d0 /tmp/claude-1000/cp-post.txt` (runs candidate-a-v1, candidate-a-v1-replay, source-v2, identifier-v2, candidate-v2: each exit 0) exit 0 → `compare-v1.py` exit 0 → `analyze.py` exit 0. Started 06:12:22 UTC, ended 06:13:46 UTC, 2026-11-09.

## H5(a) v1 byte comparison

- **Replay `run-4e…d0a` against committed candidate-a:** `files compared 38: SAME 35, DIFFER 3`; `published parts 6 all byte-identical: True`; `job-completion.json 7 all byte-identical: True`. The 3 differing run-level files differ only in (orchestrator key-level diff): `candidate-run-completion.json` — `recorded.baseCommit`; `run-manifest.json` — `baseCommit`, `recorded.baseCommit`, `startedAt`, `treeStatement`; `run-outcome.json` — `startedAt`, `endedAt`, `recorded.baseCommit`, `stagedCandidateRunCompletion` (the staged completion's hash, which covers `recorded.baseCommit`), `peakWorkDirBytes`, and per job `jobId` and the Hadoop framework counters `FILE_BYTES_READ`, `FILE_BYTES_WRITTEN`, `COMMITTED_HEAP_BYTES`, `GC_TIME_MILLIS`, `SPLIT_RAW_BYTES`. No published output or job completion differs.
- **Fresh rerun `run-5a…a0a`:** every consumer part raw-different only by RunId; `runId-masked-equal: True` for all 6.

## H5(b) v2 labels and outputs

source-v2 (`openalex-slice-v2`, `run-5a…b02`), identifier-v2 (`run-5a…b03`), candidate-v2 (`run-5a…b0a`): all `outcome=SUCCEEDED`, `REAL_SAMPLE_DERIVED`; candidate-v2 `candidate.published=true`, completion COMMITTED, `coverage.kept.candidates=24`. Completion labels: candidate-v2 (`blocking-key-v2`, `candidate-features-v2`), upstreams `dblp-slice-v1` / `exact-identifier-v1` / `openalex-slice-v2`; blocks 155, coverage 278, candidates 24, links 0, overflow 0, rejects 0 (v1 rerun: 120 / 217 / 24). Completion sha256: source-v2 `bcc9b353…0921`, identifier-v2 `54fdb412…7e73`, candidate-v2 `34c0fb48…d1d7`, candidate-a-v1 `cc957b1e…1625`, replay `2d8a9b9d…d8d7`, committed candidate-a `ba8f3767…5fd4`.

## H6 real-data coverage (inside the blocking-key-v2 run)

- Blocks by family: R1 25 (19 expanded cross-source), RA 20 (all SINGLETON; 0 cross-source), RW 38 (19), RX 19 (1), W1/W2/W3 11 each (4), **WV 15 (all SINGLETON; 0 cross-source)**, WX 5 (5).
- WV keys: 15 single-source keys (10 DBLP, 5 OPENALEX; venue texts `dac`/`igarss` on DBLP vs `acm ieee design`/`ieee geoscience remote` on OpenAlex never coincide). RA coverage: `mnt1` NO_KEY 26, SINGLETON 20.
- Published candidates 24 (5 WORK, 19 MENTION), pointer-form 0; **added WORK pairs (every citing block WV): 0; added MENTION pairs (every citing block RA): 0**; candidates citing a WV block 0, an RA block 0.
- Feature statuses: MENTION `affiliation.institutionInter` MISSING_BOTH 1, MISSING_LEFT 12, MISSING_RIGHT 6; WORK `venue.equal` NOT_APPLICABLE 5, `venue.nameEqual`/`nameTokenInter`/`nameTokenUnion` PRESENT 5.
- J02 rejects, same input: `openalex-slice-v1` and `openalex-slice-v2` both INPUT 5, ACCEPTED 5, REJECTED 0; v2 policy-scoped counters PUBLISHED_VENUES 2, VENUE_POPULATED 5; 0 lines changed between labels.

## Verdict

Matches the expected exit evidence of record 89 §7 exactly: H5(a) 6/6 published parts and 7/7 job completions byte-identical (35/38 files; run-level differences limited to baseCommit, timestamps, tree statement and framework counters); H5(b) all SUCCEEDED with v2 labels and 24 candidates; H6 0 cross-source WV, 0 cross-source RA, 0 added pairs — now as evidence from the committed tree `4255f3b2…`. **Obligation 3's committed-tree replay evidence is recorded; closing obligation 3 is the human's decision.**
