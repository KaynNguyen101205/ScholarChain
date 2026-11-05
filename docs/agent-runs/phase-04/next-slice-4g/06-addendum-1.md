# 4G planning: addendum 1 (orchestrator; answers code-reviewer review 01)

**Review 01** (order 4G-REVIEW-PLAN-1): **REQUEST_CHANGES**, 15 findings.
- The reviewer **confirmed every load-bearing claim** in `02` against the tracked files, and independently recounted the cohort: 29 + 5 − 1 = 33, with the two sets disjoint and 4 Zenodo DOIs.
- **Precedence: this addendum, then `05`, `04` and `03`.** Each item answers the finding with the same number.

## 1. The validator ceilings (HIGH) → new decision H-CR-9, and validator work in A1

**The finding:** `validate_manifest.py` hard-codes the Phase 3H API-pilot ceilings "so that editing the manifest cannot relax them" (validate_manifest.py:63-67, :351-388; manifest-schema.md:341). The proposed batch breaks all of them:

| Ceiling | Today | Needed |
|---|---|---|
| `max_dois` | 1 to 10 (:3470) | 33 |
| `max_get_attempts` | 22 (:355) | 33 |
| Batch ID | `^api-pilot-…` (:352) | a Crossref batch ID |
| Input | one registered sample (:3466) | two |
| API sample records per provider | 5 (:380) | up to 33 |
| API sample bytes | 128 KiB, sample plus sidecar (:381) | larger, with multi-part samples |

`api_capture_batches` also needs an EXECUTED entry.

**New decision H-CR-9.** Authorize a **new, Crossref-only batch kind**, `crossref-doi-cohort`, with its own coded ceilings:
- `max_dois` 33, `max_get_attempts` 33;
- batch ID `^crossref-doi-cohort-[0-9]{4}-[0-9]{2}-[0-9]{2}-b[0-9]+$`;
- input: exactly the two registered DBLP samples, `dblp-raw` and `dblp-real`, hash-bound;
- the per-body and cumulative caps of H-CR-4;
- a sample record cap of 33;
- a Crossref sample byte cap of **96 KiB per part file at most** (in practice 64 KiB, the unchanged `max_bytes_per_sample_file`), and **160 KiB total for sample plus sidecar**.

This is a **human-ordered change of a coded stage bound**, not a dataset detail. The api-pilot kind and every existing ceiling stay unchanged.

**Headroom.** Today the tracked files under `datasets/samples/` total **155,198 B** (orchestrator's count). Against the unchanged repository-wide 524,288 B cap (`MAX_TOTAL_SAMPLE_BYTES`, validate_manifest.py:67), that leaves about **369,090 B**. dataset-engineer confirms the validator's exact counted set in A1.

**`05` A1 gains** (owner: dataset-engineer):
- the new batch-kind rules in `validate_manifest.py`;
- `datasets/schemas/manifest-schema.md`;
- dataset tests;
- **preservation tests** showing that the existing `api-pilot-2026-11-02-b1`, `orcid-csv` and `dblp-raw` entries validate exactly as before, with the readiness section byte-equal.

**`05` A4 gains** the `api_capture_batches` EXECUTED entry for the new batch.

## 2. Counted-only fields against the tracked sample → H-CR-3 revised

**Revised H-CR-3:**
- **Request:** the **17 pilot select names**, plus `subject`.
- **Not requested:** `reference`, `funder`, `license`, `abstract` and `link`. They stay forbidden, so H-CR-9 needs no change to the forbidden-field rules.

**Consequences:**
- D-C5's counted-only behaviour for references, funders, licenses and abstracts is tested **only on spec-built SYNTHETIC lines**. These fields are reported as **unobserved on real data**.
- The tracked sample stores none of them.
- The expected real-sample counter for each is 0, and is stated as "not requested", not as "absent in Crossref".

**Option B (not recommended):** request them, strip them from the tracked sample, and record per-record presence counts in the sidecar. It needs H-CR-9 to cover the forbidden-field rule and a larger body budget, and the human chooses it explicitly.

## 3. A durable, independent cohort expected value

**Extraction rule:**
1. Take every `<ee>` element whose text starts with `https://doi.org/`, typed (`type="oa"`) or untyped. The raw subset is decoded as ISO-8859-1 and the real sample as UTF-8.
2. The DOI is the text after the prefix, **lowercased**.
3. Deduplicate.
4. Remove `10.1145/3489517.3530546`, the record already answered.
5. Sort by code point.
6. Join with LF, with a final LF.

**Sources and counts:**
- `datasets/samples/dblp-raw/dblp-raw-subset-v1.part-01.xml`: 29;
- `datasets/samples/dblp-real/dblp-real-sample.xml`: 5;
- overlap 0.

**The cohort: 33 DOIs, 4 with prefix 10.5281.** SHA-256 of the joined list: `98fda0e0f12e77678493131d1eb8e46d794d8a93684f643da7af26308270e673` (orchestrator's computation from tracked files, matching the reviewer's independent count).

```text
10.1007/0-387-23483-7
10.1007/978-0-387-31439-6
10.1007/978-0-387-31439-6_100117
10.1007/978-0-387-31439-6_100189
10.1007/978-0-387-31439-6_100229
10.1007/978-0-387-31439-6_559
10.1007/978-1-4419-5906-5
10.1007/978-1-4419-5906-5_423
10.1007/978-1-4419-5906-5_48
10.1007/978-1-4614-7320-6
10.1007/978-1-4614-8495-0
10.1007/978-1-4899-7687-1_100239
10.1007/978-3-319-20883-1
10.1007/978-3-319-24499-0
10.1007/978-3-642-05085-5
10.1007/978-3-642-31674-6_1
10.1007/978-3-642-31674-6_12
10.1007/978-3-642-31674-6_19
10.1007/978-3-642-31674-6_20
10.1007/978-981-19-9601-6
10.1109/igarss.2002.1026518
10.1109/igarss.2007.4422913
10.1109/igarss.2017.8127922
10.1145/1065579.1065685
10.1145/154630.154641
10.3217/4pk9w-pc814
10.3233/ssw200006-mono
10.3390/s18020464
10.4108/icst.valuetools.2014.258172
10.5281/zenodo.17393835
10.5281/zenodo.17893153
10.5281/zenodo.18005929
10.5281/zenodo.18610844
```

The A1 test asserts that the script derives exactly this list and this SHA-256.

**A note on the cohort's makeup:**
- 20 are 10.1007 DOIs, many of them whole books or reference works (no chapter suffix).
- 3 are the IGARSS DOIs from the pilot that were never answered.

So expect few author-level fields such as ORCID. Acceptance stays counts-based.

## 4. Missing rows in `03`

These rows are added:

| # | Requirement | Implemented behavior | Real evidence | Missing work | Gap | Dependency | Owner | Acceptance criterion |
|---|---|---|---|---|---|---|---|---|
| R16 | Crossref (and ORCID) integration into J03-J06 | J03 has one SOURCE_NORMALIZE role, which is OpenAlex. J05/J06 are D×O only (P1) | — | A new source role, `identifier-run-completion` with up to 3 upstreams, N-sided candidates | **I**, **G** | ER policy and a candidate schema version; Phase 5 match semantics for use | hadoop, domain, entity-resolution | An ER-approved design, then runs with 0 differences against independent values |
| R17 | Determinism evidence beyond multisets (E4) | C1 byte identity on synthetic data; C3 and the k-runs as multisets (`phase-4f/56` §2.1) | Synthetic; the k=2000 prefix | A per-file determinism statement, or an accepted limit | **V** | none | hadoop, test | An accepted statement of what is proved |
| R18 | Job 1, the selected record types (N1) | Delivered in the accepted 4F scope (H2) | 40 raw records; the k=2000 prefix | Stays open until the Phase 4 gate (`phase-4f/56` §4.1) | **V**, **S** | R8, R15 | hadoop | Closed only at the Phase 4 gate |
| R19 | Process: the scratchpad instruction conflicts with the guard | Carried | — | A factory-engineer decision on where subagents keep temporary files | **G** | none | factory-engineer | A ratified rule. In 4G, C-DS wrote to the session scratchpad, outside the repository, so the conflict is live |

`03`'s closing sentence is corrected: "Nothing above is dropped", now with R16-R19 included.

## 5. R9 and R15 depend on later phases

- **R9's** script belongs to Phases 12-13, and its execution to Phases 14-15.
- **R15**, the final Phase 4 review, therefore depends on those phases, **unless the human accepts the EMR smoke run as a residual** at the Phase 4 gate.
- `03`'s "Every other row is Phase 4 work" now reads: "Every other row is Phase 4 work, except R9, whose script and execution belong to Phases 12-15, so R15 is gated on them unless the human accepts a residual."

## 6. R4 arXiv reclassified

- **arXiv:** **V/A, then I.**
  - DBLP `ee` links, CoRR keys, and OpenAlex or Crossref relations may carry arXiv IDs.
  - The tracked samples contain none (the reviewer checked), and the dump was not inspected.
  - The first step is a bounded, H1-like DBLP read to measure arXiv evidence, which is a human decision.
- **Semantic Scholar** stays a portfolio question (**G**).

## 7. Wording and pin test

- `05` "J03-J06 code is unchanged" now reads **"J03-J06 behavior unchanged"**. The closed list edits IdentifierPublication, for the pin, and the pin also governs the candidate reader through CandidatePublication.scala:189.
- **C3 adds a test** proving that the pinned SOURCE_NORMALIZE set equals the pre-4G effective value {REAL_API_SAMPLE, SYNTHETIC} for **both** the identifier reader and the candidate reader.

## 8. A fourth re-target

`tests/adversarial/hadoop/src/test/scala/scholarchain/adversarial/hadoop/SourcePublicationAdversarialSpec.scala:294` is added to C4 (owner: test-engineer). It uses CROSSREF as the wrong source "with no read". Under C3, WRONG_SOURCE for CROSSREF would come only after the completion is read (PublicationGate.scala:684), so the test is re-targeted to a still-unsupported source to keep its intent.

## 9. The select list

`04` "the 15 pilot keys" should read **"the 17 pilot select names"** (meta.json:214-232). ISSN and ISBN were selected but absent.

## 10. Consistency

Every "D-C1..5" in `03` and `04` should read **"D-C1..D-C9"**, which includes D-C6 and the three below.

## 11. Missing design decisions

| ID | Decision | Default proposal |
|---|---|---|
| D-C7 | The `sourceUpdatedAt` equivalent: `indexed`, `deposited` or `created` (crossref.md:60; manifest:1312) | Frozen on acquired evidence; recorded in provenance |
| D-C8 | The selection rule for the `container-title` array | The first non-blank member; any others counted |
| D-C9 | The SourceRef snapshot label for a REST capture | The capture batch ID, as the OpenAlex pilot uses `api-pilot-2026-11-02` |

## 12. The ORCID bound and validator note

- **H-OR-1** sets **N = 2** checksum-valid iDs, the value C-DS proposed (manifest:58).
- An ORCID record or works pilot also needs **validator changes**: ORCID_LOOKUP_SECOND_REQUEST and API_BATCH_ORCID_REQUESTED (validate_manifest.py:3482, :3564). These are part of the H-OR-1..5 order.

## 13. The synthetic fixture

`05` §5's use of `crossref-works.synthetic.jsonl` as a must-reject input is **dropped**. fixtures.meta.yaml:60 forbids using it to test a Crossref parser. Must-reject cases are spec-built only.

## 14. A1 fake-transport tests

The A1 acceptance gains a **fake-transport test** (no socket) for each of these:
- the 33-GET ceiling;
- 0 retries;
- at least 5 s between request starts, using an injected clock;
- a stop on the first 429, a stop on 403, a stop on 5xx;
- the per-body and cumulative byte caps;
- refusal of a forbidden key;
- create-exclusive outputs;
- the single-execution attempt marker;
- `--plan` opening no socket.

## 15. core212 coverage

- The A1/A2 helpers in C1 are checked under `core212` by **domain-owned module tests in shared `src/test/scala`** that assert the same vector values as the independent contract vectors.
- Those tests run in both `core/test` and `core212/test`.
- The C1 gate requires both to pass, with equal test counts.
