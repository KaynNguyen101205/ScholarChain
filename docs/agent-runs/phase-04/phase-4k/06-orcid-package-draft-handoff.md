# 4K: the ORCID execution package, reviewed DRAFT handoff (orchestrator; human order `03`)

**Status:** code-reviewer **APPROVE**. This was the final re-review, with 0 findings open and no HUMAN-STOP.
- The batch order is in **DRAFT** and is not issued.
- No documentation fetch, API request, acquisition, deletion of ORCID data, cache access, AWS, staging, commit or push took place.
- HEAD is `27ec5676484d3271131636e5fd6297ff1f773872`, with 0 staged.
- The 644 excluded files are untouched.

**One human-approved removal.** The removed file was a stray build artifact, not data. dataset-engineer's syntax check created `datasets/scripts/__pycache__/project_orcid_anchor.cpython-312.pyc` (sha256 `52720b16…7e44`). The human approved its removal, which is recorded in `gates/dse2/stray-pyc-removal.txt`.

## 1. Preconditions (`03` item 1)

- HEAD `27ec567`, with an empty index.
- The accepted 4K-0 delta, `gates/delta-4k-0.sha256`, is 3/3 OK.
- The 4K-0 handoff package `e2a9ca97…69d9` is 7/7 OK.
- The 644 excluded files are intact.
- 4K-0 was accepted, and N-1 closed, in record `04`.

## 2. Changed paths: the 23-path package (`gates/delta-4k-package-r2.sha256`)

**`modules/core` (domain-engineer; shared source; `core` Scala 3 and `core212` Scala 2.12):**

| Path | sha256 |
|---|---|
| `src/main/scala/scholarchain/domain/OrcidWorkClaims.scala` (new) | `564d0f216eff919e61ba3eca10b614c88197f84dbcd2ea27cd2c99e79ceea54a` |
| `src/test/scala/scholarchain/domain/OrcidWorkClaimSpec.scala` (new) | `31ade3adb5f271a8e1253770a44b141a4e13f5e8ccd32176eebb0a8fc667674e` |
| `src/test/resources/domain/orcid-work-claim.synthetic.golden.json` (new, SYNTHETIC) | `654c0bdd57df7143f8870368cb676800821171a561626dc94aa2fd3a245a7ce5` |
| `src/test/resources/domain/orcid-work-claim-conflict.synthetic.golden.json` (new, SYNTHETIC) | `cfb363207adc0ed6aa6045ac2cc3df4caf3bd52e50e1f9ff2d50cad96cc19dcb` |
| `src/test/resources/domain/README.md` (append only) | `e97017e76e1bfbe93e39cd188bfae22db9dc9cdd72b4004dcfae2ae14e38f58a` |

**`datasets` (dataset-engineer):**

| Path | sha256 |
|---|---|
| `acquisition-orders/orcid-works-anchor-2026-11-06.yaml` (new, **DRAFT**) | `c716d92680214297a47ec7a2f4a9e8c5b08112a187b0221dd5f49c9666f9e779` |
| `dataset-manifest.yaml` | `616a9263eb802f860463e591e3668209721a431d1bdb18f24b9aaae77a3320bd` |
| `schemas/manifest-schema.md` | `363c8d914c001d54784dbf880b4f188f19198597e2ad33d0db91dc2dfd10033b` |
| `scripts/validate_manifest.py` | `90d05111577f225ee68d4f3e92ae48c5e7b251ba9eac46c0b03e6c1aa2f3cd2b` |
| `scripts/select_orcid_anchor_cohort.py` (new) | `963bede05da8b53a57cbede45d33ef41ad04655b12d160ad724a4cef4606feed` |
| `scripts/capture_orcid_anchor_batch.py` (new) | `812ff01ccd5a2f2fa8a89497e5005775f91a425e877baca5726f93f2803b51bc` |
| `scripts/project_orcid_anchor.py` (new) | `6d8d0e64fbdd14a7dc62ff8fa75bae70164964742cb2d2993cd5a03bb8d1e308` |
| `LICENSES.md` | `8672bcb8b3825245ae4f2266e0d3f5106e7abeda260d6a60042a2e98f3980a5d` |
| `tests/orcid_anchor_fixtures.py` (new, SYNTHETIC) | `c3a501d668527ae875a47c318d6dca5771ed3c277342e0e8df9fa08cd4e59828` |
| `tests/test_orcid_anchor_batch.py` (new) | `63d8848664d03d2cddd3c5da6df6dc713fc3b9fbdbf66a6afe79a43521136b0f` |
| 8 existing tests: `test_api_pilot`, `test_api_samples`, `test_cli_and_offline`, `test_crossref_cohort_validator`, `test_manifest_structure`, `test_orcid_csv`, `test_orcid_sample`, `test_orcid_works_pilot` | listed in the pin file |

**The 8 existing tests:**
- Six of them change only the expected DEC-3 status, from PENDING to `DECIDED_BATCH_SCOPE_ONLY`. Their BLOCKED assertions are kept.
- One test, which compared the validator output byte for byte with the 4G baseline, was **narrowed**. Exactly one line may now differ: the DEC-3 line, with the same kind, identifier and position. The reviewer judged this proper.
- One test is renamed.

**Pins:**

| Pin | sha256 |
|---|---|
| `gates/delta-4k-package-r2.sha256` (23 paths) | `71fdcd756caae21430764001c218f736ead6b80c925c93c43b37b34297bca527` |
| `gates/delta-4k-cumulative-r2.sha256` (25 paths: the package plus the unchanged 4K-0 files) | `3f675a65fe7667429dcec2642929cf38d764cd820abf511837f53acd74ff625a` |
| `gates/tree.4k-package-r2.sha256` (8,092 files) | `8cceff402250b67822536dc0359e9b7ed3c461336d2df14411df2cbadffe5505` |

**Superseded pins** (kept as history): `delta-4k-package.sha256`, `-r1`, `tree.4k-package.sha256` and `-r1`.

## 3. The `orcid-work-claim-v1` contract (`03` item 2)

**What a claim is.** It is a provider-stated work listing, one per work summary. It is **not** an identity, authorship or match claim (D-9 rule 6).
- **Key:** (holder iD, `putCodeOrdinal`). The ordinal numbers summaries within the record that J02 reads; for tracked claims that record is the projection. The ordinal is not stable across the raw body and the projection.
- **DOI fields:**
  - the DOI comes only from `self` relationship entries;
  - the status precedence is CONFLICT (two or more distinct normalized DOIs), then MALFORMED, then ONE, then NONE;
  - the claim also counts malformed `self` entries and DOI entries whose relationship is not `self`.
- **Other fields:**
  - `externalIdTypes` holds types only;
  - the visibility must be `public`;
  - the year is optional;
  - the standard `Provenance` is bound to the holder.
- **Fields left out:** `lastModified`, titles, URLs, names, contributors and put-code values.
- **Provider-stated source:**
  - `sourceKind` is CLIENT, HOLDER_OWN_ID, OTHER_ORCID_ID or ABSENT.
  - `assertionOriginKind` takes the same values plus IMPLIED. IMPLIED applies when **both** identifier branches are absent or null. The name is ignored, as the ratified 4I OC-4 rule requires. ABSENT is a defensive wire value that the classifier never produces.
- **Reserved values for redaction:** the DOI prefix `10.0000/scholarchain-redacted-v1.` and the sentinel iD `0000-0000-0000-0001`.
- **Registry:** a separate registry, `OrcidWorkClaimContracts`. The existing registries, records, codecs and vectors are unchanged.
- **Isolated open point:** D3. The `doi` and `self` strings are exact, following OC-3. The other types use a bounded form. This is a project rule, not ORCID's vocabulary.

**Evidence:**
- domain-engineer logs: `gates/de1/` and `gates/de2/`.
- One red attempt was classified as a test-side null-clue defect.
- Results: core 1737/1737 and core212 1737/1737.

## 4. Manifest and cohort (`03` item 3)

**DEC-3** has the new status `DECIDED_BATCH_SCOPE_ONLY`:
- It is valid only for DEC-3, needs evidence (`phase-4k/00-order.txt`), and is in no cleared set. So `access_state` stays **BLOCKED**, the ORCID blockers are 30 before and after, and no route becomes READY.
- The 4I history is kept verbatim: the batch is EXECUTED and CONSUMED, plus the G2 status, D-8 and I6.
- The earlier `next_step` is kept verbatim.
- The validator still exits 3. Its only change from the 4G baseline is the DEC-3 line.

**Cohort recomputation** used the pinned tracked inputs, each re-hashed:

| sha256 | Input |
|---|---|
| `5a13aa9d…` | S1 |
| `93917f5d…` | S2 |
| `0835aa50…` | Crossref part file |
| `0d931f36…` | Crossref provenance |
| `e42f7077…` | OpenAlex |

| Count | Unit | Value |
|---|---|---|
| Anchor works | DOI-bearing accepted DBLP works, S1 ∪ S2 (`phase-4g/38` D10) | **29** of 42 accepted (DOI list sha256 `4d1387f3…`) |
| Distinct iDs | normalized ORCID iDs across the inputs | **57** |
| Exclusions | distinct iDs, one reason each | **43**: EDITOR_ONLY 7, NON_ACCEPTED_RECORD_TYPE 18, MULTI_CANDIDATE_AUTHOR 10, NO_DBLP_ASSERTION 8 |
| Eligible | distinct iDs | **14**: T1 2, T2 1, T3 11 (T3-B 6, T3-B2 5) |
| Excluded 4I slots | distinct iDs | **2** |
| **Final cohort** | distinct iDs, ordered by full SHA-256 | **12**: T1 1, T2 1, T3 10 (T3-B 5, T3-B2 5) |

- **Pilot-pair check:** slot A (lowest SHA-256 in T1) and slot B (lowest in T3-B) are serialized with the original 4I `cohort_text` (each iD followed by LF). They hash to `bf0020a7f9bb776156c81e81b94f19538f2ca465e036fb8afe10eb8f9410ddfe`, which **MATCH**es the ratified D-10 digest. The script also cross-checks against the pinned 4I selector, and refuses on any mismatch before using the selection.
- **Frozen cohort SHA-256:** `bc2156e5d3c3b32584ec5d9fd61a49bc9103411dd56668c18facddbca4840f35`.
- **The cohort list itself is not tracked.** Tool output and test failures print counts and digests only.

## 5. DRAFT order, capture and projection (`03` item 4)

**The order** is `orcid-works-anchor-2026-11-06`, batch `-b1`, kind `orcid-works-anchor`, with **`order_status: DRAFT`**.

| Field | Value |
|---|---|
| Route | anonymous `GET https://pub.orcid.org/v3.0/{iD}/works`, works summary only |
| Accept header | `application/vnd.orcid+json`, labelled **the human's 4I route selection, not documented fact** |
| N | 12 |
| Request limits | 1 GET per iD, concurrency 1, at least 5 s between starts, no retries, redirects, cookies, pagination, credentials or tokens |
| Timeouts | connect 15 s, read 30 s, deadline 60 s |
| Size caps | 1 MiB per body, 12 MiB cumulative with a pre-check |
| Stop rules | the eight 4I stop conditions |
| Accounting identity | OK + capped + stopped + skipped = 12 |

**Retention under K-3c(a):**
- Raw bodies, `requests.jsonl` and the batch record stay **private** in the ignored cache until **2026-11-30 23:59 America/Chicago**, or slice acceptance if that is earlier.
- On notice of a change or deactivation, use stops and deletion is triggered.
- A scoped deletion step goes to the human by the cutoff.
- The order lists what may be tracked and what is never tracked.

**`open_documentation_items`** lists D1, D2, D4, D5 and D6, plus D3 as a J02 dependency. Its `issuance_rule` requires these to be documented, or an explicit human ruling to proceed without them, as with 4I D-10.

**The capture** (`--execute`) **refuses before any socket while the order is DRAFT**:
- It makes 0 transport calls and creates no cache directory.
- It also refuses for a wrong cohort digest, a recomputed mismatch, N ≠ 12, a wrong member count or order, a missing manifest entry, or a changed cutoff.
- A mutation that removes the DRAFT gate turns both DRAFT tests red.
- A positive control in a temporary copy reaches the stub transport only.

**The projection** follows `orcid-anchor-projection-v1` (`next-slice-4k/06` C-1, `07` D-3, `05` B-5):
- It keeps only work groups that touch an anchor DOI, at any relationship.
- DOI tokens are syntactically valid and scoped per record.
- Malformed values become class-only tokens.
- Put-codes become ordinals, and paths are rewritten as `/{holder}/work/{n}`.
- Another person's iD becomes the sentinel in `uri`, `path` and `host`.
- Timestamps are truncated to UTC midnight and stay integers.
- A null year stays null. The vocabulary regex matches the contract.
- It refuses a real DOI that uses the reserved prefix, and a sentinel collision.
- It drops and counts undocumented keys.

All of this is demonstrated on **SYNTHETIC** bodies only. Nothing from the deleted I6 material was used. Failing assertions never echo cohort iDs.

## 6. D1-D7 (`03` item 5; record `05`, corrected after review finding 6)

| # | Status | Depends on it |
|---|---|---|
| D1 | `/works` JSON top-level shape: **OPEN** | capture shape check; projection parser |
| D2 | JSON error envelope: **OPEN** (only the XML form is documented) | capture `ERROR_ENVELOPE` stop |
| D3 | `external-id-type` vocabulary: **OPEN**, except `doi` (OC-3) | J02 DOI selection; isolated in the contract |
| D4 | deactivated and nonexistent statuses: **OPEN** | outcome classification. Every non-200 already stops |
| D5 | read-side status for a locked record: **OPEN** (409 is documented for the API) | classification. Backstops: the capture's forbidden-key and visibility stops, and the projection's visibility refusal |
| D6 | JSON Accept type actually served: **OPEN** | capture header and `WRONG_MEDIA_TYPE` stop |
| D7 | anonymous direct reads under the terms: a human reading; K-3a extends D-5a | issuance only |

## 7. Gate outcomes

| Gate | Run by | Result |
|---|---|---|
| `core` and `core212` tests | domain-engineer (de1, de2) | 1737/1737 each |
| Dataset suite (dse1, dse2, dse3) | dataset-engineer | final 1371 OK. One red attempt, caused by the stray `.pyc`, was classified and removed with human approval |
| Package gate, pre-repair (`gates/check-package/`) | orchestrator | green: `sbt check` 0 FAILED, core and core212 1734, dataset suite 1368 OK |
| **r1** (`gates/check-package-r1/`) | orchestrator | **`sbt check` exit 0, 0 FAILED**: contractTests 912, core 1737, core212 1737, hadoop 1746, sparkAnalytics 97. **1 CANCELED** (the known permission test, reported separately). Dataset suite 1371 OK. Validator exit 3. Cohort MATCH. Capture `--plan` gives the DRAFT refusal. All pins OK |
| **r2** (`gates/check-package-r2/`) | orchestrator | only the order's text changed between r1 and r2 (tree diff: one path), so the r1 `sbt check` is reused. Dataset suite 1371 OK. Validator exit 3, byte-identical to r1. Cohort MATCH. DRAFT refusal. Tree pre and post OK, delta 25/25, fixtures 98/98. No `__pycache__` |
| code-reviewer | read-only | round 1: REQUEST_CHANGES (2 MEDIUM, 5 LOW, 2 INFO). r1: one LOW left. **r2: APPROVE** |

The 4K-0 Spark files are unchanged throughout (`delta-4k-0.sha256`).

## 8. Carried forward

- **The 100k prerequisites** (`04`):
  - R-4J-A-1 on both the driver side and the gate side;
  - F-6;
  - the scalability decision;
  - cache access;
  - the H-C trigger.
- **Review finding 8 (INFO).** MALFORMED is stricter than the 4I listing policy, so J03, J04 and the coverage tables must report MALFORMED separately from "not listed". Owners: hadoop-engineer and entity-resolution-engineer, at J02-J04 time.
- **The `orcid-works-anchor` batch kind** has no validator rules and no manifest `api_capture_batches` entry yet. Until it has both, the capture refuses.

## 9. The next order needed

Before the batch can be issued, the human needs to decide:
1. **K-3f reads,** that is, the documentation for D1-D6: who reads, and whether an agent may fetch; this needs network authorization. **Or** an explicit ruling to proceed without them, as 4I D-10 did.
2. **A dataset-engineer order** for the `orcid-works-anchor` validator rules and the manifest batch entry. This is offline and can run in parallel with item 1.
3. **Issuance:** the human sets the order to ISSUED and pins it, then runs the single batch personally, as in 4I.
4. **Then:** the private equivalence check (D-1), the tracked projection, the J02-J04 work (hadoop-engineer, Scala 3, consuming `core`), and the scoped deletion step by the 2026-11-30 cutoff.

Commit authorization for the 4K-0 and package deltas is a separate decision.

## 10. Logs

| Owner | Location |
|---|---|
| domain-engineer | `modules/core/target/4k-b/de1/` and `de2/`, copied to `gates/de1/` and `de2/` |
| dataset-engineer | `datasets/target/4k-c/dse1/` to `dse3/`, copied to `gates/dse1/` to `dse3/` |
| orchestrator | `gates/` |
| code-reviewer | wrote nothing |
