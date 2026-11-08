# 4K decisions and 4K-0 preconditions (orchestrator record of the human's order `00`)

## Decisions (human, `00`)

- **Route:** ORCID. The OpenCitations DEC-1 amendment is not taken.
- **K-N1, the measurement point:**
  - The bound is measured at the input stream returned by `FileSystem.open`.
  - The count is the actual bytes the reader obtains from that stream, across all reads.
  - For an oversized listed file, the reader may consume **at most the declared bytes + 1** before refusing with `FILE_DIGEST_MISMATCH`.
  - The arithmetic is overflow-safe.
  - A file that fails verification yields no rows.
  - This supersedes the "+ one read buffer" tolerance in `phase-4j/33` item 2.
- **DEC-3:** K-3a to K-3f as in `next-slice-4k/06`, with the K-3c line from `next-slice-4k/10`.
  - **K-3e (i):** the cohort is the 12 eligible iDs left after excluding both 4I pilot slots, by the rule in `next-slice-4k/05` B-3.
  - **K-3c (a):** for this new batch only, the reviewed minimized Git fixture `orcid-anchor-projection-v1` and the permitted claims may carry raw iDs, limited to the 29 DBLP cohort DOIs.
  - Provider-stated provenance is preserved.
  - A DOI listing stays distinct from any identity or authorship decision.
  - The 4I D-8 and I6 decisions continue to govern the old pilot.
- **Retention cutoff for the private raw responses: 2026-11-30 23:59 America/Chicago.**
  - The cutoff goes into the future batch order.
  - The scoped deletion step must be brought to the human for authorization by that cutoff.
- **Not authorized by `00`:**
  - documentation fetches;
  - live ORCID requests;
  - dataset-cache access;
  - AWS or Terraform use;
  - staging, commit or push.

  Each of these needs a separate order.

**The manifest.** `datasets/dataset-manifest.yaml` still shows DEC-3 as PENDING. dataset-engineer records the decision there when it prepares the execution package, under a separate order. This record does not change the manifest.

## 4K-0 preconditions (observed 2026-11-07, orchestrator)

| Check | Result |
|---|---|
| HEAD | `27ec5676484d3271131636e5fd6297ff1f773872`; 0 staged; 0 tracked changes |
| `next-slice-4k/planning-package.sha256` | `cb1035ce1bf83b4a22c080bf4c41b87ac986b0882503709d6646768a3128cfb1`; 12/12 OK |
| Excluded files | all 644 present and unchanged. The only other untracked paths are the planning and order records |
| Baseline `GraphExportReader.scala` | `a20ee09f0c868960617cadd90e3722b6fdc5f58aa9fb13e1f3a7225fdf47f81a` |
| Baseline `GraphExportReaderSpec.scala` | `5f7d1a58f4efa0091cc195556798e18348297ef551b351831acdb59ddfc4ac52` |
