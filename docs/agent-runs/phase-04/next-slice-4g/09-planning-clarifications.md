# 4G planning: two clarifications from the human (`phase-4g/00`). They take precedence over `03`-`08` where they differ; no earlier record is rewritten

1. **Phase 5 dependency.** Blocking, identifier grouping and candidate generation need **the relevant design or policy decisions**, not the blanket completion of Phase 5. Where `03` (R5, R6, R16, and the "Phase 5 dependencies" note) or `06` §4 says such work depends on Phase 5, read it as: it depends on the specific entity-resolution or design decision named there (for example blocking-key-v2 for venue and affiliation, a candidate schema version for N-sided sources, or match semantics for researcher-level J09). It does not depend on Phase 5 being finished.

2. **Preservation rejects label changes in 4G.**
   - **The risk:** the 4F comparator (`phase-4f/tools/compare-regression-runs-v2.py`) normalizes `dblp-slice-v1` to `dblp-slice-v2` at the enumerated fields. Used as it is, it would silently accept a label change in a 4G run.
   - **The 4G-C rule:** before the comparator is used, preservation must **reject any label difference**, using a mode or tool variant in which no label normalization applies.
   - **A negative test is required first:** a baseline and after pair that differ only by the DBLP label at an enumerated field must give a problem (exit 1).
   - This supersedes `05` §4 item 5 and §7, which assumed the 4F comparator as it is. It applies to 4G-C. 4G-A runs no comparator.
