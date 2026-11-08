# 4K planning: code-reviewer APPROVE and the final package (orchestrator)

**Review 08 verdict: APPROVE, with 0 findings and no HUMAN-STOP.** G-1 closes the round-7 finding, and the package (`01`, `02`, `04`-`10`) is consistent.

**Review history:** eight rounds.
- Round 1 is recorded in `03`.
- Rounds 2-7 are recorded with their addenda in `05`-`10`.
- Each round's findings were fixed in the next addendum.

## Governing texts

**Track A, work order 4K-0 (N-1).**
- The work order is `02` §5, as amended by `04` A-6 and `05` B-4.
- Owner: spark-engineer. Target: Scala 2.12 `sparkAnalytics`, using `core212` only.
- The acceptance checks are `02` §2.3, plus `04` A-6 (d) and `05` B-4.
- The "+ 1" bound is measured at the `FileSystem.open` stream API, pending K-N1.

**Track B, DEC-3.**
- The decision text is the consolidated DEC-3 text in `06`, with the K-3c line in `10`.
- Recommended: K-3a to K-3f with **K-3c (a)** and **K-3e (i), N = 12** (T1 1, T2 1, T3 10, T3-B 5).
- The alternative is the OpenCitations DEC-1 amendment (`01` §6, `04` A-7).
- The Track B stages are outlined in `02` §4, with the variants in `04` A-11.

**The 100k prerequisites stay open,** as listed in `02` §2.4 and corrected by `04` A-6 (a):
- R-4J-A-1, driver side;
- R-4J-A-1, gate side;
- F-6;
- the scalability decision;
- cache access;
- the H-C trigger.

## Decisions for the human

1. Authorize work order 4K-0.
2. K-N1: confirm where the bound is measured.
3. Choose one dataset route:
   - DEC-3 as K-3a to K-3f, including the retention date in K-3c; or
   - the OpenCitations DEC-1 amendment.

The package pin is `planning-package.sha256`. Nothing is implemented, staged or committed.
