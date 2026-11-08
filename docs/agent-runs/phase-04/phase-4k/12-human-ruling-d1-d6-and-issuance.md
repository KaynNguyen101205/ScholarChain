# Human ruling: D1-D6, P-2 and 3(i), and the issuance authorization for `orcid-works-anchor-2026-11-06-b1` (orchestrator record of order `11`)

**Source:** the human order `11-order-rulings-and-issuance.txt`, received 2026-11-07, verbatim.

**Scope:** this 12-iD batch only, the order `orcid-works-anchor-2026-11-06` and the batch `orcid-works-anchor-2026-11-06-b1`. This record is the **HUMAN_RULING resolution record** for the order's `open_documentation_items` (D1, D2, D4, D5, D6, D3).

## Decision 1(a): D1-D6 accepted and two rules waived

- **D1-D6 accepted.** For this batch, D1-D6 are accepted as recorded in `08`. They rest on:
  - official examples and XSD text;
  - ORCID-maintained source code at ORCID-Source `e6f91072a66fa29aac3a5c37242c814142315e4b` and orcid-model `53672c311fdb33e6c4199bbdd267fbb534a21e11`;
  - the 2026-11-05 non-cohort diagnostic.

  None of them rests on a documented API guarantee. D3's authoritative list is inaccessible under order `07` and stays isolated as a bounded string.
- **Two rules waived.** The waiver covers only what is needed for **a valid HTTP 200 empty works list**:
  - `next-slice-4k/01` §3.5: "A deprecated, locked or deactivated iD … It is treated as a stop until documented";
  - the order's D4 constraint: "the projection must not treat it as no works listed without D4".
- **How such a record is handled.** Record it as **"empty works list, unresolved"** (`EMPTY_WORKS_LIST`, UNRESOLVED, never CONFLICT) and continue the batch.
  - It may be a genuinely empty list or a deactivated record.
  - It stays an **unresolved outcome** in coverage reporting.
- **Raw iD retention.** The approved K-3c(a) fixture may keep the raw holder iD of such a record.
- **Still in force:**
  - the retention cutoff, **2026-11-30 23:59 America/Chicago**;
  - the notice trigger;
  - the approved checks for **malformed bodies** and **iD mismatches**.
- **Where the behaviour comes from.** The behaviour "a deactivated record returns 200 with an empty list" is a **source-code read**: ORCID-Source `e6f91072…`, `PublicV3ApiServiceDelegatorImpl` and `PublicV3ApiServiceVersionedDelegatorImpl`, the comment "Ignore the DeactivatedException since we should be able to return the empty element". It is not a documented guarantee.

## Every non-200 response stops the batch (order `11` item 2)

- Every non-200 response still stops the batch.
- For **HTTP 409**, the status is recorded and the batch stops. The underlying account state stays **unresolved**: it may be locked, unclaimed or deactivated.
- **D7** stays attributed to the human's existing project decision: D-5a, as extended by K-3a.

## P-2: the reporting language, accepted

Reports for this batch state:
- an HTTP 200 empty works list is recorded as "empty works list, unresolved". It may be a genuinely empty list or a deactivated record, and ORCID's server source code shows deactivated records returning 200 with an empty list;
- an HTTP 409 is recorded with its status, and the batch stops with the underlying account state unresolved.

## Decision 3(i): the capture must check the validator's batch verdict

dataset-engineer is authorized to change the capture. Before any connection, batch-directory creation or attempt marker, the real capture entry point must require two things:
- a **structural PASS**;
- an **executable verdict with zero blockers** for this exact batch, reusing the validator's batch rules.

A missing, invalid or indeterminate verdict refuses. The existing order-pin and one-time-consumption checks are preserved.

## The acknowledged deviation

The `ls -d datasets/cache` check (`08`; `09` §2) is acknowledged by the human as a **directory-existence check**, recorded as reported. The remaining work uses explicit permitted paths only.

## Issuance: authorized after the 3(i) repair is approved (order `11` item 5)

**Issuing the batch** means a single change:
- the order, the manifest entry and DEC-3 are updated as `09` §7 prescribes;
- the issued order is re-pinned;
- the documentation status becomes `HUMAN_RULING`, with this record as the resolution;
- the issuance block names order `11` by sha256.

**Before the first cohort request, the following must happen, in order:**
1. the cohort digest and the package pins are verified;
2. code-reviewer reviews the issuance change;
3. **only** the offline pre-check is run;
4. the work stops before the first cohort request.
