# 4F step 5: dataset-engineer re-cut report (summary, recorded by the orchestrator)

**Order:** `43`. **Status:** COMPLETE.
- Three invocations of `python3 -B datasets/scripts/recut_dblp_extract.py --execute-recut --k K`. Each exited 0.
- Each output's SHA-256 **matches `24` A-9**. There were no refusals and no retries, and k=2000 was not cut.

**Outputs:** untracked and ignored, create-exclusive, under `datasets/cache/derived/dblp/2026-10-03-raw-shape-pass-v1/recut/`.

| k | Output | Bytes | SHA-256 | Meta SHA-256 | Records |
|---|---|---|---|---|---|
| 500 | `dblp-raw-recut-v1.k500.h2-seven.xml` | 1,472,164 | `253fa18051df08c3164d2f06f0c9fd18e50492c0ff90733f67d20b704d5a71bf` | `d30b65ef…6e56` | 3,027 |
| 1000 | `dblp-raw-recut-v1.k1000.h2-seven.xml` | 3,010,178 | `4f550c0bc72fb3060b31952fcfcda572bb616e0e1a5637a837f3131ea667f6eb` | `263c2e53…6c7c` | 6,027 |
| 3000 | `dblp-raw-recut-v1.k3000.h2-seven.xml` | 8,910,933 | `7f1d3ae57465362adc128574e690e4bbbb97fddccc8b804b6b1bc811394cef8f` | `cf0a65df…7803` | 18,027 |

- **Records per type:** each type has k records, except mastersthesis, which has 27. `data` is excluded. Every record is labelled "first-in-stream-order, NOT representative".
- **Prolog:** identical bytes for all three k. It is an ISO-8859-1 XML declaration and `<!DOCTYPE dblp [` with the declarations as the internal subset; `]>` is on line 75 and `<dblp>` on line 76.
- **Paths:** they pass J01's path-safety rule.
- **Inputs:**
  - the extract, `fd2db14c…4c58` (34,751,165 bytes), which equals the measurement record;
  - the measurement record, `be5610a9…23ce`;
  - the policy, `aa93d968…e2e2`;
  - the script, `379dfe0b…efa3`.
- **Reads:** neither the dump nor the DTD was read.

**Attribution of the concurrent change the agent noticed:** `modules/hadoop/src/test/scala/scholarchain/hadoop/LocalPipelineRunner.scala` and `LocalRunSupervisorSpec.scala` were modified at 15:03:21 local time, during the re-cut window. These edits belong to hadoop-engineer's repair order `40`, which was running at the same time:
- R-3a: the `pair.budget` value;
- R-3c: the runner's `--evidence-class` values.

The orchestrator will check them in the step 3 repair report (`42`). **`LocalPipelineRunner.scala` is not named in `40`.** It is the runner whose accepted `--evidence-class` values R-3c requires to change, so it is in R-3c's scope. This is recorded here as a closed-list addition under R-3c.
