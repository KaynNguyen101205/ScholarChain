# Record 816: entity-resolution-engineer 5A-ER-RB1RB3 (order 809): COMPLETE. Two DRAFT successor specifications

Stored by the orchestrator. The report is condensed here. No code, sbt or commit, and no frozen or accepted policy byte changed (all eight hashes were rechecked).

## A. `modules/entity-resolution/policy/exact-identifier-v2.md`: DRAFT

SHA-256 `f3a5ab4940ce8059ae2fc999ae6b52d7dc222b12458168f8264e4f0cfe72ddc8`, 421 lines.

- **New WORK namespaces:** `arxiv`, `semantic-scholar-paper` (40-hex), `semantic-scholar-corpus` and `repository-url`.
- **arXiv grammar:** the new styles (YYMM.NNNN for 0704–1412, YYMM.NNNNN from 1501) and the old style (`archive[.XX]/YYMMNNN`, from a closed archive list); the version is dropped; the prefix and host match case-insensitively.
- **Repository URL:** canonical forms for github.com, gitlab.com, bitbucket.org and Zenodo records. Deep links are refused.
- **DOI router:** `10.48550/arxiv.*` becomes `arxiv`; `10.5281/zenodo.N` becomes `repository-url`.
- **Sources:** DBLP `ee`/`url` through `sourceUrls` (no J01 change); the OpenAlex `doi` through the router; OpenAlex `locations[].landing_page_url`/`pdf_url`, which need `openalex-slice-v3`.
- **Tiers:**
  - arXiv is an exact WORK key with DOI-like corroboration, and CONFLICT when DOI and arXiv disagree.
  - `X-W-ARXIV-SHARED-VERSION-AMBIGUOUS` stays UNRESOLVED pending OQ-EI-1.
  - Semantic Scholar and repository URL are supporting evidence only.
- **OpenAlex author ID as a MENTION feature: no.** It is MISSING on every DBLP pair, and using it would import OpenAlex's algorithmic merges. It already works toward abstention through RR C-5, C-7 and S-4.
- **Adoption requirements (§8)** are listed. About 75 synthetic vectors (§11).

## B. `modules/entity-resolution/policy/candidate-features-v3.md`: DRAFT

SHA-256 `8a8785d35e2ee5f0bc919a023bf56c0fd1d578cfa02d51346796ab8509e84d62`, 441 lines.

- **Additions:** 11 WORK and 7 MENTION entries, and a new CODE kind.
- **Citation entries:**
  - `citation.refInter`, `refUnion` and `refCountLeft/Right`;
  - `coCitedByInter/Union` and `directCite`;
  - `work.citationRef*` on MENTION pairs.
- **Reliability entries:** `source.classLeft/Right` (nominal codes, not a prior) and `record.completenessLeft/Right` (a 0–6 checklist).
- **Status rules:** citation entries are NOT_APPLICABLE for cross-source pairs, which covers every real pair, and MISSING when a slice does not read the field.
- **Use rules (§8):**
  - citation absence is never negative evidence;
  - `directCite` may only block ACCEPT;
  - source class never decides;
  - low completeness may only route toward UNRESOLVED.
- **Absent fields listed (§9.4).** Synthetic vectors: T1–T11, Q1–Q5, C1–C5 and M1–M5.
- Pairs with a proposed `blocking-key-v3`.

## Open human questions, listed by the owner

| ID | Question | Owner's recommendation |
|---|---|---|
| OQ-EI-1 | Is a preprint and its published version one WORK? | distinct, abstain |
| OQ-EI-2 | Route Zenodo DOIs to `repository-url`? | yes |
| OQ-EI-3 | Verify the arXiv archive lists | — |
| OQ-EI-5 | Merge the EI feature annex into CF3? | — |

PC-11 stays open from v1.
