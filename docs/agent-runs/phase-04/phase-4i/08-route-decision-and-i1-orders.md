# 4I: route decision (human, order 3) and the I1 work orders (orchestrator)

**Authority:** `07-order-3.txt`.

**Build variant:** no Scala change is planned. `modules/core` (`core`, Scala 3; `core212`, Scala 2.12) stays byte-unchanged, and `sbt check` exercises both.

## Route decision (human)

**Option (c) is revised.** Nobody waits for, or contacts, ORCID Support. **Official support for anonymous reads may remain unconfirmed.**

**The selected route** is the **anonymous production ORCID v3.0 public `/works` route**:
- `GET https://pub.orcid.org/v3.0/{iD}/works`;
- `Accept: application/vnd.orcid+json`;
- no credentials.

**Basis:** the one successful **non-cohort** diagnostic on 2026-11-05 (HTTP 200, `application/vnd.orcid+json`, a works-summary list present). **That diagnostic is kept separate from all cohort results.** It is not a pilot observation, not a G2-W finding, and not repeated.

**If live execution meets an authentication refusal** (401, 403, or any other stop): the stop rule applies; the evidence is reported to the human, who decides on the registered Public API route. **No account or credentials are created or obtained** by any agent.

**Unchanged from the planning package** (`next-slice-4i/00`-`09`, `phase-4i/01`):
- the cohort `bf0020a7f9bb776156c81e81b94f19538f2ca465e036fb8afe10eb8f9410ddfe`, N = 2, slot A then the DBLP-only slot B;
- the caps (`03` §5 lines 119-132);
- the outcome model and stop precedence (`07` §E-C C.1-C.3, `08` F-1);
- the Git and retention restrictions (`07` §E-C C.4, `08` F-2 and F-3);
- **live execution by the human only.**

## I1-ER: the D-9 listing policy (entity-resolution-engineer)

**Write** `modules/entity-resolution/policy/orcid-works-listing-v1.md`, measurement-only, label `orcid-works-listing-v1`, **as a proposal for the human's D-9 approval**.

**What it must define:**
- **The work's own DOI:**
  - an `external-id` of type `doi` with relationship `self`, read at **work-summary level** (record `06` Q5 (a));
  - relationship `part-of`, `version-of` or `funded-by` is **never** the work's own DOI;
  - an absent relationship is UNSPECIFIED and not own;
  - group-level `external-ids` are informational only.
- **DOI comparison:** the project's DOI normalization (`phase-4d/08` and `16`), applied to `external-id-value`. `external-id-normalized` is transient and server-generated: record its presence, never use it for equality.
- **Per-slot listing classes:**
  - `LISTED_AS_OWN_DOI`;
  - `LISTED_ONLY_AS_RELATED_DOI`;
  - `RETRIEVED_DOI_NOT_LISTED` (UNRESOLVED, never CONFLICT);
  - `NOT_RETRIEVED(<outcome>)`.
- **Source classes** for a listing item, **without names:**
  - from `source-client-id` / `source-orcid` and the `assertion-origin-*` fields;
  - for example `CLIENT_SOURCED`, `RECORD_HOLDER_SOURCED`, `OTHER_ORCID_SOURCED`, `UNKNOWN`;
  - plus, where the client cannot be identified as Crossref from documentation, `UNKNOWN_CLIENT`. Any "Crossref-derived" reading is a later interpretation only.
- **The report wording** of `03` (proposed D-9 text), and the "never claim" list (`next-slice-4i/03` §7).
- **Separation:** no identity claim, no J05/J06, no Phase 5 use.
- **Where outputs go:** outside Git per `07` §E-C C.4, unless D-8 names an item.

**Constraint:** no observed counts, and no raw iD or iD hash beyond the cohort digest.

**Gate:** code-reviewer review at I2 (with the package).

## I1-DS: the execution package (dataset-engineer; `datasets/**` only)

**Write offline:**
1. **`datasets/sampling-policy/orcid-works-pilot-v1.json`:**
   - the cohort rules (`next-slice-4i/03` §3, as amended by `04` A-10 and `05` B-3) and the ratified cohort SHA-256;
   - the request template (host, path, Accept as above);
   - bounds: N = 2; at most 2 GETs, 1 per slot; at least 5 s between starts; connect 15 s, read 30 s, overall 60 s; 1,048,576 B per body; 2,097,152 B cumulative, with the pre-check;
   - the §E-C outcome model and stop precedence, with `08` F-1 definitions as corrected below;
   - the storage rules and the C.4 Git rule;
   - a **retention block left `null`** until D-5c.
2. **`datasets/acquisition-orders/orcid-works-pilot-2026-11-05.yaml`:**
   - status `PREPARED`, not executable;
   - **the capture refuses unless the human has set the D-5c retention fields and the status to `ISSUED`.**
3. **`datasets/scripts/select_orcid_works_cohort.py`** (offline):
   - recomputes the cohort from the five pinned samples, re-hashing each against its pin;
   - **independently recomputes the digest and refuses on any mismatch**;
   - prints hashes only, never a raw iD.
4. **The capture script and its own transport** (`capture_orcid_works_pilot.py`, `orcid_works_transport.py`), **human-run only:**
   - **Pre-flight:**
     - re-run the cohort recomputation;
     - verify the order and policy hashes;
     - verify order status `ISSUED` and the retention fields set;
     - create the attempt marker with O_EXCL; it is consumed once and never re-run.
   - **Cache:** `datasets/cache/orcid/orcid-works-pilot-2026-11-05-b1/`, with **slot-based filenames** and no raw iD in any path.
   - **Batch record:** a 128-bit nonce and exact timestamps.
   - **Requests:** at most one GET per slot, slot A then slot B, at least 5 s apart; no redirects, cookies, credentials or retries; a generic User-Agent; no route switch.
   - **Outcomes:** the §E-C C.2 stop precedence; only OK_RECORDED bodies are stored.
   - **Console output:** **no raw iD, body or name** ever printed; only outcome classes and accounting totals, which go to the human's terminal, not Git.
   - **Stop and exit codes:** distinct exit codes, and **a 401 or 403 is an `HTTP_STATUS_STOP` reported as an authentication refusal.**
5. **`datasets/scripts/finalize_orcid_works_pilot.py`** (offline, after execution): evaluates the cached bodies into the **outside-Git** result record (C1-C7, the per-slot listing class under `orcid-works-listing-v1`). It applies the record `06` parser corrections:
   - **(i) Valid works against an error response.** A **valid works response** is a JSON object whose `path` equals `/{iD}/works` (the iD echo), and whose `group` is absent or a list. **An empty or absent `group` is a valid empty works list.** An **error response** is positively identified by the documented error fields (`response-code` and/or `developer-message`). Any other shape is `ERROR_ENVELOPE` (fail-closed), **labelled DEFENSIVE**, because the JSON error envelope is undocumented. This **replaces** the `08` F-1 interim "lacks the top-level keys" rule.
   - **(ii) Own DOIs.** Inspect **work-summary-level** `external-ids` with their relationship. A `part-of` or other non-`self` DOI is never reported as the work's own DOI.
   - **(iii) Forbidden keys.** `FORBIDDEN_KEY` covers visibility values other than `public` (private, limited, registered-only) and the `/record`-only top-level keys (record `06` Q5 (d)).
6. **Manifest and validator:**
   - a **DEC-3 update** recording D-1, the human's route selection, "official support unconfirmed", and that the route is not authenticated;
   - a **new `orcid_works_pilot` batch-kind entry**, PREPARED, holding only C.4 items;
   - **readiness stays BLOCKED**;
   - a **new checker** for that kind, rejecting per-request outcomes, raw iDs, names and forbidden keys in tracked records;
   - **existing `ORCID_LOOKUP_SECOND_REQUEST` and `API_BATCH_ORCID_REQUESTED` unchanged**, with preservation tests (D-7 as recommended).
7. **`datasets/schemas/orcid.md:32`:** rename the `ORCID_WORK_CONFIRMED` wording to a provider-asserted listing, leaving linkage status to a Phase 5 ER policy (D-9, part 2).
8. **Tests** (`datasets/tests/`):
   - **Network:** **no socket; fake transport only.**
   - **Outcomes:**
     - every outcome and the stop precedence;
     - pre-connect SKIPPED reasons and `AFTER_STOP`;
     - the accounting identity;
     - the no-store rules;
     - retention unset or order not ISSUED, giving refusal;
     - a second execution, giving refusal.
   - **Cohort and parser:**
     - cohort recompute and refusal on mismatch;
     - the parser cases of item 5: valid non-empty, valid empty, absent `group`, error envelope, unknown shape, self against part-of DOI, absent relationship, group-level-only DOI;
     - `ID_MISMATCH`, `FORBIDDEN_KEY`, and the over-cap body.
   - **Output and labels:**
     - a stdout and stored-file check that no raw iD appears;
     - **every case not observed in a real payload is labelled DEFENSIVE**;
     - shapes taken from official documentation samples are labelled **DOCUMENTED-SHAPE**.
   - **Fixtures:** **no ORCID-shaped literal in any new tracked file.** Synthetic iDs are built at runtime from the `0000-0000-0000-00xx` block with a computed checksum. The human's fixture permission (`phase-4h/12` §7) is limited to the listed artifacts.
9. **Gates:**
   - `python3 -B -m unittest discover -s datasets/tests` exits 0;
   - `python3 -B datasets/scripts/validate_manifest.py` shows structural PASS, readiness BLOCKED (exit 3);
   - the selection script reproduces the ratified digest;
   - `offline-sbt.sh check` exits 0.
   - **No network and no cache access** in any gate.

**I2:** code-reviewer reviews I1-ER and I1-DS together, with an explicit check of `06` C-4 and §E-C C.4 on every tracked surface (H-OR-5).

**I3:** live execution by the human only, after I2 APPROVE and the required human decisions (D-5a, D-5b, D-5c, D-8, D-9, D-G2, D-10).
