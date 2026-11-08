# 4K pre-issuance handoff: D1-D6 reads, the `orcid-works-anchor` validator rules and the DRAFT manifest entry (orchestrator; human order `07`)

**Status:** reviewed pre-issuance handoff. **The order and the manifest entry are both DRAFT.** Nothing was issued. There was no live capture, API request, cache read, credential, AWS use, cleanup, staging, commit or push.
- HEAD is `27ec5676484d3271131636e5fd6297ff1f773872`, with 0 staged.
- The 644 excluded files are untouched.

## 1. Preconditions (`07`)

- HEAD `27ec567`, with an empty index.
- The record-06 pins all match:
  - package: 23/23;
  - cumulative delta: 25/25;
  - handoff package `a4a5f0e07980f7785d98809b2c18c75c24fc461b5a915c4435b96ac21d199544`: 12/12.
- The 644 excluded files are present.

## 2. Workstream 1: the D1-D6 documentation reads

The work was 4K-DOC-DSE-4, and the full disposition is in record **`08`**.
- **Fetches:** 45 GETs on 2026-11-07, all from `github.com` and `raw.githubusercontent.com`, at these ORCID-maintained pins:
  - `orcid-model` `53672c311fdb33e6c4199bbdd267fbb534a21e11`;
  - `ORCID-Source` `e6f91072a66fa29aac3a5c37242c814142315e4b`.
- **Fetch log:** `gates/dse4/fetch-log.tsv`, sha256 `f9a41596f79d3fcb37b87e5c2423bec2de46a669aa1efc1e2aae91874e8144ae`. Raw pages are kept outside Git.
- **Checked, with zero exceptions:**
  - no API host was contacted;
  - no URL is iD-shaped;
  - no profile was opened;
  - no credentials were used.

| # | Disposition |
|---|---|
| D1 | XSD: the standalone root has the same type as the embedded `works`. Official example (embedded JSON). Source: `path` = `/{iD}/works`, and an empty list serializes as `"group": []`. **No standalone JSON sample exists.** |
| D2 | XML error envelope: documented and with an example. JSON: from source only, with the keys `response-code`, `developer-message`, `user-message`, `error-code` and `more-info`. **No JSON sample exists.** |
| D3 | **The authoritative list is inaccessible under the order** (it sits on an API host). The field is an open string. Source seeds the vocabulary and it grows over time. `doi` is confirmed. The vocabulary stays isolated as a bounded string. |
| D4 | Source only. Nonexistent: 404 (error 9016). Deprecated: 301. Unclaimed: 409 (9036). **Deactivated: 200 with an empty works list.** |
| D5 | 409 (error 9018), documented for writes and confirmed in source. A "200 with a reduced body" is **not** supported by source. A 409 does not separate locked, unclaimed (9036) and deactivated (9044). |
| D6 | Accept is documented. The public `/v3.0` endpoint produces `application/vnd.orcid+json; qs=0.4` and also `application/json`. The diagnostic observed `application/vnd.orcid+json;charset=UTF-8`. The returned Content-Type is not documented. |

**Consequences** (`08`). Every non-200 response is detected and stops the batch. More specific classification is limited to the HTTP status, because the capture never reads a non-200 body.
- D1 and D6 fail closed: at worst the batch is spent.
- D2, D3 and D5 affect only precision.
- **D4, deactivated, conflicts with two approved rules** (`08`, "A conflict with two approved rules"). The approved code treats a deactivated record as `EMPTY_WORKS_LIST` (UNRESOLVED) and does not stop. That contradicts `next-slice-4k/01` §3.5, "treated as a stop", and the order's D4 constraint, "must not treat it as no works listed". **A human ruling is needed before issuance (§6).**

**Deviation.** One `ls -d datasets/cache` existence check was run. It touched only the directory entry, but order `07` bars cache access. This is recorded for the human to acknowledge.

## 3. Workstream 2: validator rules and the DRAFT entry (4K-VAL-DSE-5)

**What was added:**
- `validate_manifest.py` gains `orcid-works-anchor` rules that code and verify:
  - order `orcid-works-anchor-2026-11-06` and batch `-b1`;
  - DRAFT, or ISSUED **only with** a hash-verified `issuance.human_order` and `items_state` DOCUMENTED or HUMAN_RULING with a resolution record; EXECUTED is not admissible;
  - the cohort `bc2156e5d3c3b32584ec5d9fd61a49bc9103411dd56668c18facddbca4840f35`, N = 12;
  - the excluded pilot pair `bf0020a7f9bb776156c81e81b94f19538f2ca465e036fb8afe10eb8f9410ddfe`, K-3e (i);
  - exact caps: 12 GETs, 1 MiB per body, 12 MiB cumulative, spacing 5 s, timeouts 15/30/60 s, no retries, redirects or pagination;
  - the projection: K-3c (a), `orcid-anchor-projection-v1`, the 29 anchor DOIs (list sha256 `4d1387f38e19dab6918a33bc739164cd27532969851533e988f857e85ab5c327`), the reserved prefix and the sentinel;
  - retention: cutoff 2026-11-30 23:59 America/Chicago, plus the notice trigger;
  - human-record pins `00`, `01`, `03`, `05` and `07`, plus a verified `{path, sha256}` pin on the order, **plus a field-by-field cross-check of the order's executable fields** against the coded constants;
  - DEC-3 agreement;
  - privacy checks: no iD, hash, outcome, time or name in the entry.
- **The DRAFT entry** in `dataset-manifest.yaml`.
  - The 4I entry is byte-unchanged (its 69 lines hash to `f4354478…`, the same at HEAD), and the 4I rules are untouched.
  - DEC-3 stays `DECIDED_BATCH_SCOPE_ONLY` and `access_state` stays BLOCKED.
- **A new readiness section** in the validator: `orcid-works-anchor-2026-11-06-b1: NOT_EXECUTABLE`, with blockers `NOT_ISSUED` and `OPEN_DOCUMENTATION_ITEMS`. It is never authorization.
- **Tests:** 30 new, in `test_orcid_anchor_validator.py`.
  - valid registration;
  - 16 refusal cases, each with its own problem code;
  - preservation of the 4I entry and rules, and byte-equality with the r2 baseline when the entry is removed;
  - **the real CLI `--execute` through `runpy` against the real tree:** exit 4, 0 transport-factory calls, 0 directory or file creations, both DRAFT reasons present;
  - a discriminating control showing the DRAFT entry alone refuses.

  The mutation checks turned the tests red. Two existing tests were rewritten for the new premise, and the 4G-baseline test was narrowed to the exact new section. The reviewer found both changes acceptable.

**Validator, final tree:**
- exit **3**, STRUCTURAL VALIDITY: **PASS**;
- source readiness unchanged: dblp 1, openalex 23, crossref 27, orcid 30 blockers, all BLOCKED;
- against the reviewed r2 baseline: **4 lines added, 0 removed**. They are exactly the new readiness section shown above.

**DRAFT refusal, `--plan` on the real tree:** names `order_status 'DRAFT', not ISSUED` and `the manifest batch is not ISSUED`.

## 4. Final pins

**Changed since r2:** 7 files modified plus 1 new.

| Path | sha256 |
|---|---|
| `datasets/scripts/validate_manifest.py` | `1498ee552e5cd344d794da36f913fc4bced3acd0546e4c4417d5221665938308` |
| `datasets/schemas/manifest-schema.md` | `1354e80b4da55b61163e137397cf23641770a3a7227cac0268f361433c2cb037` |
| `datasets/dataset-manifest.yaml` | `8eca162a931a3beb0d1ff27d9764e876156f23db5ab3f214197d4472cd3656b1` |
| `datasets/tests/test_orcid_anchor_validator.py` (new) | `251764d2f475609cdba605c4eea875c29a2c47775e1c75c06703dad389de2f52` |
| `datasets/tests/orcid_anchor_fixtures.py` | `5ab39ee56bddfff9e035b3feeabf76e08a23da162f1338a71909c8113bc59dfc` |
| `datasets/tests/test_orcid_anchor_batch.py` | `bbb12d2bc69eb07516bc155803d73a3285ad6830b2b45c5ddc7fa9e29da6d505` |
| `datasets/tests/test_orcid_works_pilot.py` | `d764ef919771cd2846111df4645d6ff3683c86f72190cfd90833ee72481dacb5` |
| `datasets/tests/test_crossref_cohort_validator.py` | `dc6cff8a32f821ba745ad47c34d600b88304c5f3b9c249df770f4a350e6cd09d` |
| `datasets/acquisition-orders/orcid-works-anchor-2026-11-06.yaml` (unchanged, DRAFT) | `c716d92680214297a47ec7a2f4a9e8c5b08112a187b0221dd5f49c9666f9e779` |

| Pin | sha256 |
|---|---|
| `gates/delta-4k-package-r3.sha256` (24 paths) | `38a7723aa4c3bca75579647531ed5c1de07475a648b5953ae9dbe7778012055a` |
| `gates/delta-4k-cumulative-r3.sha256` (26 paths, including the unchanged 4K-0 files) | `62f14779af8a5864e697011d989f040efbe7d7cfb9b7422f1fe178c6092be2f3` |
| `gates/tree.4k-package-r3.sha256` (8,093 files) | `26d3076ad06e8cda8879b572d3c77ee64e7e9c2a7af8903689bf45acf801c8f4` |
| `gates/check-package-r3/check.summary.txt` | `ec2b1289e1c7ba3c91a05727b5eea2c4249484930411f85b6895c3c7cfbe659c` |

The r2 and earlier pins are kept as history.

## 5. Test results

| Gate | Run by | Result |
|---|---|---|
| Targeted tests (`dse5`) | dataset-engineer | 88 OK. One harness error, from the `-I` import path, was classified and kept |
| Full dataset suite (`dse5`) | dataset-engineer | 1401 OK |
| **r3 gate** (`gates/check-package-r3/`) | orchestrator | dataset suite **1401 OK**; validator exit 3, PASS, +4/−0 against r2; cohort **MATCH** (29 → 57 → 43 → 14 → 2 → 12); `--plan` refuses DRAFT; tree OK before and after; delta 26/26; fixtures 98/98; no `__pycache__` |
| Scala | reused from **r1** (`gates/check-package-r1/`) | `sbt check` exit 0, 0 FAILED. core and core212 1737 each, hadoop 1746, sparkAnalytics 97. **1 CANCELED, the known permission test.** The reuse is valid: no path outside `datasets/` changed between r1 and r3, and no sbt source or build file reads the changed files |
| code-reviewer | read-only | Part A (validator) is sound and approvable as it stands. Part B: REQUEST_CHANGES for record 08, findings 1, 2 and 4, now fixed in `08` and this record. The re-review is in `§8` |

## 6. Decisions still needed from the human, in exact wording

**Decision 1, the D1-D6 issuance ruling (P-1).** The order's `issuance_rule` requires it, together with the deactivated-record choice. Choose (a) or (b).

> **(a)** "I rule that `orcid-works-anchor-2026-11-06` may be issued with D1-D6 dispositioned as recorded in `phase-4k/08`. D3's authoritative list is inaccessible under order 07 and stays isolated as a bounded string. D1, D2, D4, D5 and D6 rest on official examples, XSD text, ORCID-maintained source at ORCID-Source `e6f91072a66fa29aac3a5c37242c814142315e4b` and orcid-model `53672c311fdb33e6c4199bbdd267fbb534a21e11`, and the 2026-11-05 non-cohort diagnostic, not on documented API guarantees. For this batch I waive the `next-slice-4k/01` §3.5 rule that a deactivated iD is 'treated as a stop until documented' and the order's D4 constraint that 'the projection must not treat it as no works listed without D4'. A 200 response with an empty works list is recorded as `EMPTY_WORKS_LIST` (UNRESOLVED, never CONFLICT), and the report states that it may be a deactivated record. Every non-200 status still stops the batch. The capture, projection, retention and stop rules otherwise stay unchanged. Under K-3c (a), the raw holder iD of an `EMPTY_WORKS_LIST` record may enter the tracked fixture, claims, accounting and coverage tables like any other record."

> **(b)** "I rule that `orcid-works-anchor-2026-11-06` may be issued with D1-D6 dispositioned as recorded in `phase-4k/08`, and I change the approved stop rules so that a 200 response with an empty works list stops the batch as `EMPTY_WORKS_LIST_STOP`, with every later record SKIPPED. I accept that this also stops on a genuinely empty public list and spends the one batch. This needs a dataset-engineer work order for the capture and its tests, and a re-review."

Choosing (b) changes approved code and the pinned order's `stop_conditions`. It needs a dataset-engineer order, a re-pin of the order and the entry, and a re-review before issuance. Option (a) needs no code change.

**No partial protection is offered for a possibly deactivated holder (review R2-1).** An earlier option, (a2), would have dropped the raw iD of an `EMPTY_WORKS_LIST` record from the fixture and claims. It is **withdrawn**. The record ordinal follows the public SHA-256 cohort order, which anyone can recompute from HEAD (`next-slice-4k/08` E-1, `10` G-1). Under K-3c (a) the full accounting and the per-tier and per-work coverage tables also carry the raw holder iD. So removing the iD from the fixture would not make the record unlinkable. The only way to hide an individual record is pooled reporting under the minimum-cell rule, which is the K-3c (c) style (`next-slice-4k/09` F-1, `10` G-1). That would be a change to the human's K-3c (a) decision for the whole batch, and it is not proposed here.

**Decision 2, the limitation statement (P-2), for reporting only.**

> "Reports for this batch state: an empty public works list is also what ORCID's server code returns for a deactivated record (ORCID-Source `e6f91072…`, `PublicV3ApiServiceDelegatorImpl`), so this batch cannot tell the two apart; and an HTTP 409 does not distinguish a locked record (9018) from an unclaimed (9036) or deactivated (9044) one."

If this wording goes into the ER policy's §8 templates, that needs a new label and an entity-resolution-engineer consult.

**Decision 3, the capture-readiness precondition (review finding 3).** The capture checks only the entry state and the order pin, not the validator's readiness. Choose one:

> "(i) Before issuance, a dataset-engineer order changes the capture to refuse unless `validate_manifest.py` reports STRUCTURAL PASS and `NO_VALIDATOR_BLOCKER` for this batch, with tests and a re-review." **Recommended.**

> or "(ii) The issuance order's `issue_checklist` adds: '`validate_manifest.py` reports STRUCTURAL PASS and NO_VALIDATOR_BLOCKER for this batch', checked by the orchestrator before the human run."

**Acknowledgement.** The `ls -d datasets/cache` check (§2) breached the order's cache restriction on the path name only.

## 7. The next issuance step

After decisions 1-3:
1. **If any code change is required** (decision 1 (b), or decision 3 (i)): a dataset-engineer work order, tests, the dataset suite, the validator, and a code-reviewer re-review.
2. **The issuance order**, a human order. In **one reviewed delta** it does all of the following:
   - sets the order to ISSUED, with the issuance block and the documentation status `HUMAN_RULING`, pointing to the ruling record;
   - sets the manifest entry to ISSUED, with the issuance block, `items_state` and the resolution, and re-pins the order sha256;
   - sets DEC-3 `new_batch.order_status` to ISSUED.

   The validator must then report STRUCTURAL PASS and NO_VALIDATOR_BLOCKER.
3. **The human runs the single batch personally,** as in 4I.
4. **Then:** the D-1 private equivalence check, the tracked projection, J02-J04 (hadoop-engineer, Scala 3 on `core`), and the scoped deletion step **by 2026-11-30 23:59 America/Chicago**.

Committing the 4K deltas is a separate decision.

**Carried forward:**
- the 100k prerequisites (`04`): R-4J-A-1 on the driver and gate sides, F-6, the scalability decision, cache access, and the H-C trigger;
- review INFO 6: the batch readiness section looks only at issues local to the entry. This is an optional dataset-engineer item.

## 8. Re-review

After the findings were fixed, code-reviewer re-reviewed `08` and this record. The verdict is recorded in record `10`.
