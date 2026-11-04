# 4F step 2 consult C-DS: dataset-engineer re-cut statistics (summary, recorded by the orchestrator)

Read-only. The extract's SHA-256 `fd2db14c…4c58` was verified against the measurement. No file was written anywhere, and no dump or DTD was read. Each re-cut was simulated in memory through the repository's own `recut()`, with three cross-checks, all of which passed:
- an independent first-k-per-type selection;
- the prolog equals `extract[:2775]`;
- an ElementTree re-parse equals the scanner's counts.

**Process note from the agent:** the guard blocked a Write to the session scratchpad ("outside the project root") and one Bash command. The agent did not route around either. It ran its analysis from stdin and dropped record keys. The orchestrator records this; the consult orders' "scratchpad" instruction conflicts with the guard, which is a factory-engineer matter.

| k | Plain bytes (MiB) | Records | Authored | Mentions | Σ n(n−1)/2 | Max n | n>100 | Editor-only | Distinct journal (all / J01 article) | Distinct booktitle (all / J01 source) | Largest record |
|---|---|---|---|---|---|---|---|---|---|---|---|
| 500 | 1,472,164 (1.404) | 3,027 | 2,140 | 4,899 | 6,236 | 18 | 0 | 457 | 4/4 | 311/133 | 1,200 |
| 1000 | 3,010,178 (2.871) | 6,027 | 4,622 | 10,612 | 13,990 | 29 | 0 | 779 | 5/5 | 580/213 | 1,451 |
| 2000 | 5,938,931 (5.664) | 12,027 | 9,248 | 21,387 | 32,287 | 37 | 0 | 1,673 | 5/5 | 944/423 | 1,958 |
| 3000 | 8,910,933 (8.498) | 18,027 | 13,865 | 32,074 | 48,322 | 37 | 0 | 2,679 | 6/6 | 1,251/652 | 1,958 |
| 4000 | 11,882,974 (11.332) | 24,027 | 18,201 | 42,715 | 65,010 | 37 | 0 | 3,916 | 7/7 | 1,786/891 | 1,958 |
| 5000 | 14,692,186 (14.012) | 30,027 | 22,291 | 51,927 | 77,187 | 37 | 0 | 4,850 | 8/7 | 2,208/1,191 | 1,958 |
| 10000 | 28,579,719 (27.256) | 60,027 | 45,032 | 99,833 | 140,988 | 60 | 0 | 9,320 | 11/10 | 3,720/2,419 | 34,928 |

**Other figures:**
- Every type has exactly k records except `mastersthesis`, which is always 27.
- **Most records on one exact J01 venue value:** 505, 1,002, 2,001, 3,001, 4,000, 5,000 and 9,222 for the seven values of k.
- **Venue values with more than 1,024 records:** 0, 0, 2, 3, 4, 5 and 9.
- **Not exercised at any k:**
  - records with both `journal` and `booktitle`: 0;
  - `MULTIPLE_VENUES` cases: 0;
  - `publtype="version"`: 0.
- **Re-cut SHA-256 at k=10000:** `04a8cf09…b21e`. Every k's SHA-256 is given in the agent's report, as passed to the hadoop consult.
- **Label:** first-in-stream-order, NOT representative. Adversarial cases must come from synthetic fixtures.
