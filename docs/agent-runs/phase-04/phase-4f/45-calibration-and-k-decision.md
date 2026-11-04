# 4F step 5: calibration runs and the k decision (orchestrator, observed)

## Runs

The tool was `tools/k-runs.sh` (new, step 5), on the working tree after step 3 R1.
- Each run was hash-bracketed: identical=yes, snapshot `790accb9…`, the same as s3-2.
- Evidence class REAL_RAW_EXTRACT (record `39`), R=1, run IDs `run-4f…0500 01` and `run-4f…1000 01`, with unchanged R4 bounds.
- The repo-root and `/tmp/hadoop` listings are in the gate copies (`gates/kcal-500/`, `gates/kcal-1000/`).

| k | Input (A-9 match) | Exit | Outcome | Run duration | Wall | peakWorkDirBytes |
|---|---|---|---|---|---|---|
| 500 | `253fa180…71bf` | 0 | SUCCEEDED | 5.45 s | 6.41 s | 18,064,382 (17.23 MiB) |
| 1000 | `4f550c0b…67f6eb` | 0 | SUCCEEDED | 9.73 s | 10.67 s | 36,947,893 (35.24 MiB) |

## Report (`tools/k-run-report.py`)

**"k-run report PASSED" for both k.** Every count check against `18` passed exactly:

| Check | Value |
|---|---|
| J01 INPUT = records | 3,027 / 6,027 |
| J01 REJECTED | absent (0) |
| MENTIONS | 4,899 / 10,612 |
| J08 EMITTED_PAIR = J08 stats sum = Σ n(n−1)/2 | 6,236 / 13,990 |
| Maximum team size | 18 / 29 |
| oversize-teams lines | 0 |
| EDITOR_ONLY_WORKS | 457 / 779 |
| Authored works (TEAMS − TEAMS_ZERO_AUTHOR) | 2,140 / 4,622 |
| RECORD_TYPE_* and works per `recordType` | k per type, and 27 for mastersthesis |

**Also reported:**
- Largest pair expansion: 153 / 406.
- Zero-author works: 887 / 1,405.
- Venue groups:
  - count 134 / 213;
  - maximum 505 / 1,002, equal to `18`'s "most records on one exact J01 venue value";
  - above 1,024: 0.
- Largest works line: 11,820 / 18,863 bytes.
- Reject reasons: none.

**Observation:** the venue group count, 134 and 213, is below `18`'s distinct raw source values (4 + 133 and 5 + 213). Venue IDs hash the folded name, so raw values that differ only after folding share one ID. This is not one of the `24` A-10 count checks.

## Fit and the frozen rule (`22` §6, applied exactly; human order: "Apply the frozen … calibration … and stopping rules exactly")

The fit, `gates/calibration-fit.txt`, is a + b·k:
- run duration 1.168 + 0.00856·k s;
- peak −0.78 + 0.0360·k MiB.

| Criterion | Value | Result |
|---|---|---|
| Predicted whole run at k=3000 ≤ 90 s | 26.9 s (wall fit 27.7 s) | pass |
| Predicted peak at k=3000 ≤ 192 MiB | 107.3 MiB | pass |
| Measured k=1000 peak within 25% of 56.8 MiB, that is [42.6, 71.0] MiB | **35.24 MiB, −38.0%** | **FAIL** |

**Decision: k = 2000, the fallback,** as the rule's "Otherwise use 2000" requires.
- The consult's conservative byte model overestimated the peak. The rule treats any calibration outside the band as invalid, in either direction.
- This is not an integrity failure or a refusal. Both calibration runs SUCCEEDED, so the order's "the fallback must not bypass an integrity failure or refusal" does not apply.
- No bound is raised, and k does not go below 2000.
- **The predicted k=2000 run:** about 18.3 s and about 71.3 MiB peak, against unchanged bounds of 180 s per job and 256 MiB. If k=2000 breaches any bound, or any run is REFUSED or BOUND_EXCEEDED, step 5 stops (`24` A-10).

**Next:** dataset-engineer re-cuts k=2000 (expected `2b96c739…3c634ece`, A-9). Then J01→J08 at k=2000 with R=1 and R=2.
