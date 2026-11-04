# 4E step 7: orchestrator preservation runs and demonstrations (all comparisons: zero differences)

Every result below was observed by the orchestrator. Commands and exit codes are retained in the files named.

## Tree

- All step 7 runs used the tree of the last source-changing gate, h2 (snapshot `9dcbf8daebf93dac5e4e641a2a879f1714c48270b8a0f1a333b1ea9b2403c6bd`, 381 paths). The hash brackets of `after` and `demo` both report `identical=yes` with that same snapshot hash, so no source changed during the runs.
- `repo-root-{before,after}.txt` and `tmp-hadoop-{before,after}.txt` are identical for `baseline`, `after` and `demo`. `/tmp/hadoop` was not created.

## P3 preservation (DBLP, J02, J03/J04)

- **Baseline**: `tools/regression-runs.sh baseline`, run at session start, BEFORE any implementation edit (base snapshot `base.pre.sha256`, 297 paths). All 8 runs exited 0 (`raw/baseline/exits.txt`).
- **After**: `tools/regression-runs.sh after` on the h2 tree. All 8 runs exited 0 (`raw/after/exits.txt`).
- **Runs**: DBLP real-r1/r2 and fixture-r1/r2; J02 openalex-r1/r2; identifier-r1 over (real-r1, openalex-r1) at R=1; identifier-r2 over (real-r2, openalex-r2) at R=2. The RunIds are fixed and identical in both trees.
- **Comparison**: `tools/compare-regression-runs.py`, the 4D masked pattern extended to identifier runs. The upstream `runOutcomeSha256` is masked for equality and verified separately against the actual upstream `run-outcome.json` in each tree.
  - target trees: exit 0, **compared files=262, verified upstream outcome bindings=16, problems=0** (`raw/after/p3-compare.txt`). The `--key-diff` lines show only startedAt/endedAt, peak bytes, job IDs, FileSystemCounter and TaskCounter environment values, upstream runDir paths that contain the label, and upstream runOutcomeSha256 values, which are verified.
  - replay on the retained copies, without .crc: exit 0, compared files=152, bindings=16, problems=0.
- **J08 coauthor pairs**: J08 output is byte-identical in all four DBLP runs; it is part of the compared `output/` files. P2 did not alter J08.

## Demonstrations (tracked real samples; REAL-SAMPLE evidence, logic only)

- **Script**: `tools/candidate-demo.sh demo` (`raw/demo/exits.txt`): fresh DBLP, J02 and identifier runs, then candidate runs **(a)** with `tools/demo-a.conf` (1000/1000/100, R=2), **(a-r1)** with the same config at R=1, and **(b)** with `tools/demo-b.conf` (2/1/100, R=2). All exited 0. Each candidate run: SUCCEEDED, COMMITTED, evidence class REAL_SAMPLE_DERIVED.
- **Expectations**:
  - test-engineer's independent script (`tests/contracts/tools/candidate_expected.py run`) was rerun by the orchestrator against the fresh demo upstreams (`raw/demo/expected-recomputed-{a,b}.json`). It is structurally equal to the committed `tests/adversarial/hadoop/expected/candidate-demo-{a,b}.expected.json` except for 3 computation-metadata fields (`command`, `upstream/computedFrom`, the upstream identifier runId).
  - **compare (a) and (b), each against the recomputed and against the committed expectation: exit 0, "0 difference(s)"** (`raw/demo/compare-*.txt`, `compare-exits.txt`). The replay on the retained copies is also 0 differences (`raw/replay/`).
  - One INTERPRETED counter reading is reported and not counted as a difference: J06b `ScholarChainIngest/ACCEPTED`, expected 24 under test-engineer's reading, actual 0. After the h2 repair (`27`), JOBS.md states that 0 is intended ("Do not read it as KEPT"), so the expectation's reading is stale. This is carried as a LOW, owned by test-engineer. It was not fixed, to avoid churning the tests after the demonstrations.
- **Determinism C3 on real input**: (a) at R=2 against (a-r1) at R=1. The line multisets of all 10 output directories are equal, with the run ID masked: 766 lines, 0 differing outputs (`raw/demo/c3-compare.txt`, exit 0).
- **Recorded configuration**: in both `run-manifest.json` and `candidate-run-completion.json` of (a) and (b), all eight values are present:
  - the three blocking values, maxKeysPerSubject 64 and maxKeyBytes 4096;
  - configVersion `scholarchain-config-v1`;
  - the config SHA-256, which equals `sha256sum` of `tools/demo-a.conf` (`53135da6…`) and `demo-b.conf` (`fedee463…`);
  - base commit `b3af390…`.
  The JVM specification 17 and Unicode 13.0 are also recorded.
- **Results, (a) = (b)**:
  - 120 blocks, all at L0: 56 EXPANDED and 64 SINGLETON, 0 oversize. The largest block per level is 2/0/0.
  - 217 coverage lines.
  - 24 candidates (19 MENTION, 5 WORK), all inline and all published; 0 links and 0 overflow.
  - 59 subjects, 48 with a candidate; NO_CROSS_SOURCE_PARTNER: 6 mentions and 5 works.
- **Limitation, stated plainly**: run (b) does NOT exercise the oversize ladder or P2 on these samples. No key holds more than 2 subjects, and every mention has at most 1 cross-source partner. So (a) and (b) differ only in the recorded configuration, and the 12 §9 expectation that (b) "exercises the oversize ladder and P2" does not hold here. The ladder, oversize and P2 withholding are demonstrated only on SYNTHETIC fixtures (hadoop's CandidateBoundsSpec and CandidateCapSpec; test-engineer's ladder and p2-cap expectation runs in `25`).
- **What this does not show**: scale, skew, blocking recall, reduction ratio or linkage quality. There is no gold set, and the OpenAlex works were chosen by DOI from these same DBLP records, so cross-source agreement exists by construction. The candidates are not match decisions.

## Retained copies

- `gates/{c1,t1,t1-2,h1,h2,a1}/`: exit files, outputs, hash brackets and dev logs. `t1` is the exposing gate with the invalid bracket (`17`).
- `raw/{baseline,after,demo}/`: every run file except Hadoop `.crc` sidecars, plus the comparison outputs. `raw/replay/commands.txt` holds the replay commands.
- `raw-4e-delta-paths.txt` and `raw-4e-delta.sha256`: the 110 changed or new paths outside `docs/agent-runs/phase-04/`, excluding `__pycache__`. This includes the ratified `docs/agents.md` paragraph, which predates implementation.
- `git diff --check` on the tracked changes: exit 0, no output. The 84 new untracked files: no trailing whitespace, no CR, and every one ends with LF.
