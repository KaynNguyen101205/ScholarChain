# Remaining Phase 4 jobs and their dependencies

**Sources.**
- Job names and purposes are quoted from the assignment's recommended chain (`README.md:2215-2240`) and its Phase 4 required steps (`README.md:1124-1158`).
- Contract gaps C1 to C7 and the stage labels come from the Phase 4A plan (`01`).
- Contract existence was rechecked in `modules/core` at `71ed4a3`. None of C1 to C5 or C7 exists.
- Done already: J01, J07 and J08 (4B2).

| Job | Assignment purpose | Required step | Inputs → outputs | Depends on | Owner | Tracked fixtures | Acceptance (assignment gate plus plan) |
|---|---|---|---|---|---|---|---|
| J02 `SourceNormalizeJob` | "OpenAlex/Crossref/OpenCitations/arXiv/S2/PWC -> normalized source records". The manifest's candidate scope is `[dblp, openalex, crossref, orcid]`, so only OpenAlex and Crossref apply; ORCID is excluded by G2 | 2: "one normalizer per selected dataset ... without losing source-specific IDs"; versioned rejects | Provider JSONL → `work-v1`, `author-mention-v1`, `institution-v1`, `topic-v1`, plus **missing** identifier-assertion (C2, C4) and association (C3) records | C2, C3, C4 (core). Not D1. D4 only through the plan's stage ordering | `domain-engineer` (contracts), `hadoop-engineer` (job) | OpenAlex: 5 real API works, select-limited. Crossref: 1 real work. Synthetic OpenAlex has field names only; synthetic Crossref is `NOT_UPSTREAM_SHAPE`, forbidden as a parser specification | Counted rejects; no silent loss of IDs; repeatability; provenance on samples; APPROVE |
| J03 `ExactIdentifierIndexJob` | "normalized records -> DOI, arXiv, ORCID, OpenAlex, and S2 keyed indexes" | 3 | J01 and J02 records and assertions → observation index (C5) | J02, C2, C4, C5 | `domain-engineer`, `hadoop-engineer` | Only what J01 and J02 emit from the fixtures above | Duplicate and conflict counters; ORCID stays provider-asserted |
| J04 `ExactIdentifierJoinJob` | "keyed indexes -> exact matches and exact conflicts" | 3 | J03 index → exact groups and conflicts (C5) | J03, C5 | The same | The same; the 5 DBLP and OpenAlex DOI overlaps exist only because the allowlist was built from DBLP | Conflicts never resolved by choosing a winner |
| J05 `BlockingKeyJob` | "unmatched records -> bounded title, author, year, venue, and coauthor blocks" | 4 | Unmatched records → blocks and oversize blocks | **D1**, **C7 via D4**, J04 | Per D1 | None real enough for common-name blocks; synthetic only | Maximum block size, fallback keys, counters, an oversize policy (`README.md:2245`); common-name adversarial tests |
| J06 `CandidateJoinJob` | "blocks -> MatchCandidate feature records" | 5 | Blocks → `MatchCandidate` (C1) | **D1**, C1, J05 | Per D1 | Synthetic | Deterministic features; no hidden decisions |
| J09 `GraphCandidateExportJob` | "normalized records, match decisions, authorship, and pair candidates -> Spark-ready collaboration inputs" | 7 | All prepared outputs → partitioned Spark inputs, readable by `core212` | J02 (topics, institutions, C3); match decisions are Phase 5 | `hadoop-engineer`; `spark-engineer` as consumer | The 4B2 outputs plus J02 | No researcher edges without Phase 5; read by Scala 2.12 |

## What can run offline, and what is real evidence

| Claim | Offline with tracked files | Needs |
|---|---|---|
| J02 OpenAlex logic on synthetic cases | Yes; synthetic inputs owned by the tests, labelled synthetic | — |
| J02 OpenAlex on real provider data | Only the 5 select-limited API records. Evidence class: a real API sample, not a snapshot | OpenAlex **snapshot** shape (`openalex.md:69`: "Field differences between API and snapshot"), which needs a new acquisition order |
| J02 Crossref | 1 real record, which is too thin for a parser specification | More Crossref captures, which needs a new acquisition order |
| ORCID record or works parsing | No | **G2** |
| DBLP record types other than `inproceedings`, raw entities, title markup | No | **G1**; see `05` |
| J03 and J04 exact joins | Logic only, on the fixture overlap | No linkage-yield claim without new data |
| J05 and J06 | Logic only, synthetic | D1, C7, and realistic common-name data |

Synthetic results are reported apart from real-sample results in every gate, as in 4B2, with an evidence-class label on each run.
