# 4H planning: baseline, inputs, one-work trace and the downstream refusal (orchestrator, observed, read-only)

## 1. Checkpoint

| Check | Result |
|---|---|
| Branch, HEAD | `main`, `cd53f45c99024c4db6856ee8023feebe90e55713` |
| Local `origin/main` ref | the same commit. The push was reported by the human; no fetch was run |
| Index, working tree | 0 staged and 0 modified |
| The 614 excluded local run-tree files | present and untouched: `git status --porcelain=v1 --untracked-files=all` equals the 4G excluded list exactly |

## 2. Inputs

**The pinned assignment** is `~/cs441-reference/course-project/README.md` at commit `a139f4a`, SHA-256 `6a0eddad…2695`. The relevant parts:
- **Crossref's role (:444, :451):** "DOI-centered metadata … ORCID and ROR fields when supplied". Its linkage keys are DOI, title, author, year and venue. Crossref "can strengthen work matching and supply additional author … context".
- **The linkage hierarchy (:516-530):** exact identifiers come first (DOI, ORCID), then exact normalized bibliographic fields (normalized title, year, compatible author sequence), then blocked probabilistic matching.
- **J03 and J04 (:2216-2228):** normalized records go into DOI- and ORCID-keyed indexes, which produce exact matches and exact conflicts.
- **The grading rule (:3054):** "Fewer than three actual enrichment datasets".

**Record `phase-4g/38`** (SHA-256 `5296d6f1…a534`) gives the coverage table, the join key (normalized DOI), and the open counts J1-J5.

**The Course HQ clarification:**
- **No text** of a "Course HQ clarification" exists in the repository, in the pinned assignment, or in project memory. A search found only `phase-4g/37` and `38`.
- This plan treats the human's coverage order (`37`, items 1-4) and record `38` §3.3 as its embodiment.
- **Decision for the human:** supply the clarification text if it says more (`04` §7).

## 3. One accepted DBLP work, traced

**The work:** `dblp:conf/igarss/ChenHW17`.
- **Sample:** S2 `datasets/samples/dblp-real/dblp-real-sample.xml`. Evidence class REAL_RESERIALIZED, so it is already accepted by `openDblpExtract`.
- **Observed outputs:** the 4G C5-3 runs `real-r1` (`run-49…0a01`) and `crossref-r1` (`run-49…0f01`). These trees are under `modules/hadoop/target/4g/` and are excluded from Git.

| Step | Record | Value |
|---|---|---|
| 1. DBLP `<ee>` | S2 XML | `https://doi.org/10.1109/IGARSS.2017.8127922` |
| 2. J01 work | `DblpExtractJob/output/works`, line 8 | `workId` `dblp:conf/igarss/ChenHW17`, `doi` `10.1109/igarss.2017.8127922` (lowercased), `sourceUrls` [the `<ee>` URL], `year` 2017, `recordType` `inproceedings`, `venueId` `scv1:163fbb45…`, 3 authors with no ORCID |
| 3. J03 DOI observation (today, DBLP side only) | `IdentifierObservations.dblpWork` | `sourceUrls[0]` as namespace `doi`, normalized `10.1109/igarss.2017.8127922`, subject the work |
| 4. Crossref kept record | `crossref-doi-cohort-2026-11-04-b1.part-01.jsonl`, line 23 | `DOI` `10.1109/igarss.2017.8127922`, already lowercase. Corrected after C-ER R-ER-5: the uppercase form appears only in the DBLP `<ee>` |
| 5. J02 Crossref work | `SourceNormalizeJob/output/works`, line 23 | `workId` `crossref:10.1109/igarss.2017.8127922`, `doi` the same string, `year` 2017, `recordType` `proceedings-article`, `venueId` `scv1:17731e59…`, 3 authors with no ORCID |
| 6. J02 Crossref DOI assertion | `SourceNormalizeJob/output/assertions`, line 23 | subject WORK `crossref:10.1109/igarss.2017.8127922`, namespace `doi`, `sourcePath` `DOI`, `normalizedValue` `10.1109/igarss.2017.8127922` |
| 7. J03 and J04 over both | **refused today** | see §4 |

**What the trace shows about comparison**, before any rule is chosen:
- **Year:** 2017 and 2017.
- **Normalized title:** the two differ **only by a trailing period**. DBLP titles end in "." by convention.
- **`venueId`:** the IDs differ, because each hashes a different source string: DBLP booktitle `IGARSS` against Crossref `container-title`.
- **`recordType`:** the vocabularies differ: `inproceedings` against `proceedings-article`.
- **Author mentions:** 3 and 3, but DBLP has the homonym suffix (`yong chen 0011` against `yong chen`).

**So naive equality would report three false conflicts on this one work.** The comparison rules must be frozen before any count (`04` §3).

## 4. The current downstream refusal (J03 bound to a Crossref J02 run)

Refusal sites, in the order a J03 run reaches them:

| # | Site | Behaviour today |
|---|---|---|
| R1 | `PublicationGate.openSourceEvidence`, `PublicationGate.scala:829` | calls `openSource(…, SourceType.OpenAlex)`; a CROSSREF run fails with **WRONG_SOURCE** (asserted by T-R1, `CrossrefDownstreamRefusalSpec.scala:64`) |
| R2 | `RunOutcomeReader.source`, `IdentifierPublication.scala:474-476` | outcome rule "its source is not OPENALEX" |
| R3 | `IdentifierObservations.acceptedPolicies` and `expectedSource`, `IdentifierObservations.scala:69-79` | SOURCE_NORMALIZE policy {`openalex-slice-v1`}, source OPENALEX |
| R4 | `UpstreamRoles.evidenceClasses(DblpExtract)`, `IdentifierPublication.scala:89-97` | DBLP upstream classes {REAL_RESERIALIZED, SYNTHETIC}. **REAL_RAW_EXTRACT is refused** (4F `39` R-3c, human decision) |
| R5 | `IdentifierPipeline.scala:501` | "an identifier run reads at most one upstream run per role" |
| — | Candidate run: `CandidatePublication.scala:182`, `CandidatePipeline.scala:646` | Crossref refused (T-R2, T-R3). **Out of scope:** candidate matching stays separate |

**Consequence for the cohort:**
- 24 of the 28 kept Crossref records belong to works in S1, the raw subset. J01 reads S1 only as **REAL_RAW_EXTRACT**, which R4 refuses.
- So a J03 change alone joins only the 4 S2 works.
- R5 means S1 and S2 cannot share one identifier run.
