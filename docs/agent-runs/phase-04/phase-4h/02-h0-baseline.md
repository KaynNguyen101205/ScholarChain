# 4H H0: checkpoint and preservation baseline (orchestrator, observed; before any implementation)

**Order:** `00` (H-8). **Planning package:** `next-slice-4h/00`-`07`, pinned in `planning-package.sha256` (8 files, unchanged since the review).

## Checkpoint (`gates/h0/preconditions.txt`)

| Check | Result |
|---|---|
| HEAD | `cd53f45c99024c4db6856ee8023feebe90e55713` |
| Staged paths | 0 |
| Known 4G untracked files | 614, equal to the recorded 4G excluded list |
| Changes under `modules`, `tests`, `build.sbt` and `project` | 0 |

## Tools (`phase-4h/tools/`; hashes in `gates/h0/tools.sha256`)

**Unchanged 4G and 4F tools:** `phase-4g/tools/compare-strict.py`, `phase-4g/tools/selftest-strict.py` and `phase-4f/tools/gate-hash.sh` are used as they are. The 4G files stay byte-unchanged (`06` A-7).

**4H copies** (BASE `cd53f45`, `target/4h` paths, RunIds `run-4a…`):
- `regression-runs.sh`, `candidate-demo.sh`, `crossref-runs.sh`;
- `raw-s1-runs.sh` (new): S1 J01→J07→J08 with the tracked declarations DTD, REAL_RAW_EXTRACT, snapshot `2026-10-03-raw-s1`;
- `baseline-refusals.sh` (new): before-change refusal evidence;
- `selftest-strict-4h.py`: the 4G cases plus n7;
- `h0-driver.sh`.

## Results (every run hash-bracketed, `identical=yes`)

| Gate | Result |
|---|---|
| `regression-runs.sh h0-regression` | real-r1/r2, fixture-r1/r2, openalex-r1/r2 and identifier-r1/r2 all exit 0 |
| `candidate-demo.sh h0-demo` | dblp, source, identifier, candidate-a, candidate-a-r1 and candidate-b all exit 0 |
| `crossref-runs.sh h0-crossref` | crossref-r1, -r2 and -r1-again all exit 0 |
| `raw-s1-runs.sh h0-raw` | raw-r1 and raw-r2 exit 0. Outcome SUCCEEDED, `pairs.published=true`, teams 32 |
| **Before-change refusals** (`baseline-refusals.sh h0-refusals`) | **(a)** the S2 J01 run with the Crossref J02 run: exit 2, REFUSED UPSTREAM_REFUSED, "SOURCE_NORMALIZE: … WRONG_SOURCE CROSSREF". **(b)** the S1 raw J01 run with the OpenAlex J02 run: exit 2, REFUSED UPSTREAM_REFUSED, "DBLP_EXTRACT: … OUTCOME_NOT_SUCCEEDED … evidence class REAL_RAW_EXTRACT is not accepted as a downstream input". These confirm R1 and the A-1 site |
| **Strict self-test** `selftest-strict-4h.py` | **PASSED**. n1 to n6 and n7 each give strict exit 1 with 0 rule-A problems and a problem at the label site. The positive case gives exit 0. The 4F control gives exit 0 and 0 problems on n1 and n6 |

**Retention (H-7, `06` A-6):** `gates/h0/` holds logs, exit files, hash brackets, classpath and listing files, and self-test outputs only. The run trees stay in the ignored `modules/hadoop/target/4h/`.
