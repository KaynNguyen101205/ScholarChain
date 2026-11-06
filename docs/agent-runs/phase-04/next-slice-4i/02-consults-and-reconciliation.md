# 4I planning: baseline, trace, consults and reconciliation (orchestrator)

Orders: `00`, `01`.
- **Both consults were read-only:** no repository write, network, cache read or sbt. Their helper scripts are outside the repository.
- **No raw ORCID iD appears here.** An iD is shown as the first 12 hex characters of the SHA-256 of its normalized form (uppercase X, hyphens kept), the same hashing as `phase-4h/12` §7 and the 4H report.

## 1. Checkpoint (orchestrator, observed)

| Check | Result |
|---|---|
| Branch, HEAD and local `origin/main` | `main`, `aa919582fe578de5e9b8da6813a72c62512b187c`, equal. The push is the human's report; no fetch was run |
| Index, tracked working tree | 0 staged, 0 modified |
| The 617 excluded local files (3 raw 4H logs and 614 4G files) | present, unchanged and untracked: equal to the recorded list |

## 2. Inputs

**The pinned assignment** (`~/cs441-reference/course-project/README.md`):
- :446 lists ORCID as "Researcher identifiers, works, and public affiliations".
- :451: "ORCID provides strong identity evidence where public identifiers are available".
- :516-530 give the linkage hierarchy, exact identifiers first.
- The directory is not a git checkout here, so the a139f4a pin was checked earlier by file SHA-256 (`next-slice-4h/01` §2), not by commit.

**The Course HQ clarification** (`phase-4h/01`, item 1) allows DOI-selected ORCID subsets. It asks for the selection method, integration, matching rules, real coverage, what each source adds, and the handling of missing or conflicting data.

**DEC-3** (`datasets/dataset-manifest.yaml:53-64`):
- **Status:** PENDING, with `access_state` BLOCKED.
- **The scoped choice** (:57-58): a small anonymous public-API pilot, "public works metadata only, for iDs actually present in the registered DBLP subset or in captured OpenAlex or Crossref metadata (at most two checksum-valid iDs)".
- **Excluded:** the annual file, contact details, biographies, accounts, credentials, tokens and emails.

**G2** (`phase-3-acceptance/supplement-1/01-sample-coverage-assessment.md:35`): "ORCID record payload shape … no real ORCID record or works payload is registered". It is not closed or waived (:37).

**H-OR-1 to H-OR-5** (`next-slice-4g/08` "ORCID (separate from 4G)") are **planning values only.** No tracked human ratification exists (C-DS). They are ratified here, or not, by the decisions in `03` §8.

**The Phase 3 ORCID evidence: one CSV lookup, consumed.**
- 1 GET to the `csv-search` endpoint for one iD (`ed7876dc58b9`), from the S2 sample. HTTP 200, 63 bytes.
- The fields are the iD, given names and family name.
- Tracked: `datasets/samples/orcid-csv/`; the raw body is in the ignored cache.
- Rules: `ORCID_LOOKUP_SECOND_REQUEST` (`validate_manifest.py:4311`, `:4458`, `:4497`) forbids a second lookup of that kind. `API_BATCH_ORCID_REQUESTED` (`:3501`, `:3649`, `:3719`) keeps ORCID out of the api-pilot batch kind.
- **Never requested:** the works route, any other iD, and rate-limit behaviour (`datasets/schemas/orcid.md:120`).

**Open manifest items:**
- OR-API-TERMS-READING and OR-API-RETENTION (`manifest:1674-1675`), owner human;
- the four license questions (`manifest:1524-1536`, `LICENSES.md:119-122`);
- the `required_acquisition_evidence` entries (`:1676-1680`), all UNVERIFIED.

**Stale citations,** corrected here for the record: `next-slice-4g/08:100-101` cites `manifest:1389-1401` and `validate_manifest.py:3482, 3564`. The current lines are those above.

## 3. The trace: DBLP work → DOI → provider-asserted ORCID iD (tracked files)

| Link | Record | Value and provenance |
|---|---|---|
| L0, DBLP work | S1 `dblp-raw-subset-v1.part-01.xml:392` (`5a13aa9d…`), REAL_RAW_EXTRACT | key `journals/sensors/AbotGAKMCRKBACC18`, J01 workId `dblp:journals/sensors/AbotGAKMCRKBACC18`, `article`, 22 authors |
| L1, DOI | the same record's doi.org `<ee>` | `10.3390/s18020464`. It is in the 4G cohort and 4H J1 (`phase-4h/12` §4) |
| L2a, DBLP assertion | `<author orcid=…>` at position 0 (S1 line 393); J01 `authors[0].sourceAuthorIds`, mention `mnt1:8966b536ce8d4f0bd518c8a3db09fea3` | iD `1e88424fac1c`. **Authentication: not provided** (DBLP carries no flag) |
| L2b, Crossref assertion | `crossref-doi-cohort-2026-11-04-b1.part-01.jsonl:27` (`0835aa50…`), `$.author[0].ORCID`, `https://orcid.org/` form, `sequence` first | the same iD `1e88424fac1c`. **`authenticated-orcid`: false.** The J02 pipeline never maps this flag (`phase-4g/16`), so it must be read from the tracked record, bound to its provenance line's `kept_line_sha256` |
| (cross-check) 4H | the 4H report `orcidGroups`: provider-asserted agreement; work `orcidSet` = {REPEATED, DBLP_ONLY} | used as a cross-check only, never as the selection input (S5) |
| L3, ORCID lookup (proposed) | a works-summary GET for the iD | **not executed.** The endpoint is OPEN (§5) |

**What the lookup can establish:** on the retrieval date, the registry returned a public works summary for that iD, and it does or does not list the DOI, with the work item asserted by source S.

**What it cannot establish:**
- that the DBLP or Crossref author *is* the iD holder;
- authorship, authentication or identity.

**Why:**
- Finding a record under an iD that came from DBLP is circular.
- A listed DOI is still provider-asserted. If its source is the same deposit chain (for example an auto-update), it is not independent.
- A DOI that is not listed stays UNRESOLVED, never CONFLICT.

## 4. Consult findings

**The candidate inventory** (C-DS, reproduced independently by C-ER) comes from the tracked samples only. Documentation, synthetic and fixture values are excluded.

**57 distinct checksum-valid iDs:**

| Source | Distinct iDs |
|---|---|
| DBLP S1 (38 author or editor attributes on 10 records) | 38 |
| DBLP S2 | 1 |
| OpenAlex pilot | 19 |
| Crossref cohort (both with `authenticated-orcid` false) | 2 |

**Overlaps:** DBLP–Crossref 2 (the two above), DBLP–OpenAlex 1 (the CSV iD), OpenAlex–Crossref 0.

**The eligible iDs.** Both consults define the same set: author not editor, an accepted record type, exactly one DOI, and no conflicting candidate at the same position.

| Tier | Rule | Members |
|---|---|---|
| **T1 / pool A** | DBLP and Crossref agree on the same work and position | `1e88424fac1c`, `44848f31baa3` (sensors work) |
| **T2** | DBLP and OpenAlex agree, as the sole candidate. Already observed by the consumed CSV lookup. Its DOI is the pilot DOI, which is outside 4H J1 | `ed7876dc58b9` |
| **T3 / pools B and B2** | DBLP only, on a J1 work | 11. B (6): works whose Crossref record has no ORCID (sapere ×4, lnbip Weber09, valuetools Coppa14). B2 (5): other positions on the sensors work |

**Ineligible:** 7 editor iDs, 18 on `data` records (UNSUPPORTED_RECORD_TYPE), 18 OpenAlex-only. 10 of those 18 are multi-candidate authors (`datasets/schemas/orcid-sample-inventory.md:54-69`).

**What G2 needs** (C-ER). Split G2:
- **G2-W, the works-summary shape** (essential):
  - work groups and external identifiers, with type, value, relationship and DOI form;
  - put-code, as a pointer only;
  - work source and assertion-origin;
  - visibility and last-modified;
  - the record's own iD echo;
  - the responses for deprecated, locked or deactivated records.
- **G2-R, the person or record envelope:** names, biography, emails, keywords and URLs. Out of scope under DEC-3's "public works metadata only". It would need a separate decision.

**Agreed request discipline** (C-DS):
- 1 GET per iD, works summary only;
- no retries, redirects, credentials or cookies; concurrency 1; 5 s between starts;
- verified HTTPS to the ORCID public API host only;
- stop on the first non-200, timeout, cap breach, wrong content type, malformed JSON, iD mismatch, error envelope, or forbidden key;
- the remaining requests are SKIPPED;
- accounting identity: OK_RECORDED + TRACKED_CAP_EXCLUDED + STOPPED + SKIPPED = N.

**Retention** (C-DS):
- Raw bodies stay in the ignored cache only.
- **Nothing raw is tracked.** A tracked shape skeleton (key paths, JSON types, counts, schema vocabulary only) and a hash-only provenance file are possible **only after** OR-API-RETENTION and a human redistribution decision.
- Excluded outright: every name (including source names), titles, URLs, put-codes, contributors, affiliation contents, and any non-public item.

**Separation** (C-ER):
- P1-P3: no J02/J03/J04 run, no J05/J06 input, and no researcher iD minted.
- P4 (S5): the selection comes from the tracked samples, not from the 4H output.
- P5: Phase 5 use needs a new ER policy; n ≤ 2 never calibrates anything.
- The 4H measurement cannot change.

**A wording recommendation** (C-ER, a dataset-engineer artifact): `datasets/schemas/orcid.md:32`'s `ORCID_WORK_CONFIRMED` "counts as linkage: Yes" is too strong. It should become a provider-asserted listing, with whether it counts as linkage left to a Phase 5 ER policy.

## 5. Reconciliation

| Topic | C-DS | C-ER | Plan (`03`) |
|---|---|---|---|
| Slot A | lowest full SHA-256 in T1 = `1e88424fac1c` | the same | the same |
| Slot B | **B1** = the T2 iD `ed7876dc58b9` (no new data subject; record known public; outside J1) | **B2** = the lowest in pool B = `1e5b33fdd679` (`dblp:series/sapere/Sandberg13`, `10.1007/978-3-642-31674-6_19`). It tests what ORCID adds where Crossref has no ORCID, which is Course HQ item 1; it excludes the consumed iD | **a human decision (D-3).** Orchestrator recommendation: **B2**, because it is the one that addresses "what each source adds"; B1 is recorded as the lower-risk alternative |
| Smallest pilot | 1 iD × 1 GET answers G2's structure; 2 is the ceiling | 2 answers existence and shape for two records, not variation | **the smallest is N = 1 (slot A only).** N = 2 adds one comparison (D-2) |
| Endpoint | per-iD works summary on the public v3.0 API, **OPEN** | works only; endpoint **OPEN** | works summary only; **OPEN** until the official read (D-4) |
| Byte caps | 1,048,576 per body; 2,097,152 cumulative | — | as C-DS, a human decision (D-6) |
| Validator | a new batch kind; keep `ORCID_LOOKUP_SECOND_REQUEST` and `API_BATCH_ORCID_REQUESTED` unchanged, with preservation tests | — | as C-DS. The human confirms the reading of H-OR-4 (D-7) |
| DEC-3 scope for S1 and the 4G cohort | DEC-3's "registered DBLP subset" was written in Phase 3 | the same question (D1) | **a human decision (D-1)** |
