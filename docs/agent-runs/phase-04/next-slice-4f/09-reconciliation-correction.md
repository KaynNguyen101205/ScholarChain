# 4F planning: correction of the dataset-count reconciliation (orchestrator, per the human's 4F order condition 5)

The human's order (`phase-4f/00-order.txt`, condition 5) corrects the planning records. Records `01`, `04`, `06` and `08` are kept unchanged. This record governs where they differ.

**Correction.** OpenAlex, Crossref and ORCID already make **three additional candidate datasets** (manifest DEC-1). Together with DBLP, they meet README:153, 437 and 2823 once all three are normalized in the implemented workflow.
- A replacement source is needed **only if** one of the three stays unavailable.
- A fourth additional dataset is **not** automatically required.

**What this corrects:**
- `01` §2.1 N2: the sentence "A third additional dataset is not even in the candidate portfolio" is wrong. The candidate portfolio holds three.
- `01` §6 item 3: "add one more source, to reach 'at least three additional datasets'" applies only if Crossref or ORCID cannot be realized.
- `04` B-12 and `06` C-5, the "third additional dataset" row: OpenCitations, or Semantic Scholar, is a **contingent replacement** for an unavailable source, not an addition. Its DEC-1 amendment is needed only in that case.

What remains for N2 is unchanged:
- realize the Crossref normalizer (an acquisition order);
- resolve ORCID's route (DEC-3) and G2.
