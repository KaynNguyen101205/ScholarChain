# 4G-A5: code-reviewer review 01 (REQUEST_CHANGES), dispositions, and repair order (orchestrator)

**Order:** `10`. **Verdict: REQUEST_CHANGES** (1 MEDIUM, 1 LOW, 5 INFO). Documentation only. No hash-bound file is involved.

## Confirmed (all six checks passed)

1. **A3 followed `08`:**
   - one execution, 33 start and 33 outcome events, 0 retries;
   - all HTTP 200: 28 OK_RECORDED and 5 NO_MATCH, with every returned DOI equal to the request;
   - logged gaps of 5-8 s;
   - largest body 7,412 B, total 35,567 B, 0 excess bytes;
   - no contact address;
   - the approved hashes, and the marker present.
2. **The tracked output matches the `08` rule:**
   - records minimized to the select keys in source order;
   - every kept line traceable to its body;
   - 33 provenance lines with null rules correct;
   - budgets met, and the identity is 33;
   - every field-presence count **recounted by hand, and correct**.
3. **The registration is consistent,** and readiness is unchanged.
4. **No A4 test assertion was weakened.**
5. **The `--plan` ruling in `09` is sound.**
6. **No coverage, representativeness or linkage claim** is made.

## Findings and dispositions

| # | Sev | Finding | Disposition |
|---|---|---|---|
| F1 | MED | "authors with ORCID / with authenticated-orcid: 2 / 2" counts **key presence**. In both records the value is **false**. As written, it reads as two authenticated iDs | **Repair** `crossref.md` (dataset-engineer). The meta.json key `author_authenticated_orcid` is a key-presence count, as hash-bound output, and stays as it is. **Correction to `09`** (orchestrator; `09` is not rewritten): the `09` row "authors with ORCID … / with authenticated-orcid: 2 / 2" means **ORCID present 2 (https form); `authenticated-orcid` key present 2, value true 0** |
| F2 | LOW | `manifest-schema.md:438` and `README.md:33` still say ISSUED / "not yet run". `README.md:11,:22-23` do not list `samples/crossref-doi-cohort/` | **Repair** (dataset-engineer) |
| F3 | INFO | The `crossref.md` open-questions table describes only the 3H single record | **Repair:** a pointer to the 4G section, with no match-rate figure |
| F4 | INFO | `startedAt` has 1-second resolution. The at-least-5.0 s guarantee rests on the approved monotonic spacing, not on the log. `retrieved_at` is the request-start time | **Repair:** state both in `crossref.md`'s 4G section. Also reported to the human |
| F5 | INFO | After consumption, `--plan` still says "Offline gates are clear …" | Carried to a future order. No change in 4G-A, because the approval is hash-bound |
| F6 | INFO | `09` is a summary without full hashes | **Orchestrator:** the full SHA-256 values are in `gates/a4/hashes/a4.post.sha256` and, after the repair, in `gates/a4-2/`. The human report gives the key hashes in full |
| F7 | INFO | Three 4B1 pin differences | Known since 4D (`base.pin-4b1.txt`), unchanged since `g0-start`, outside 4G. Tracked as before |

## Repair order 4G-A4-R1 (dataset-engineer; offline; no network; no cache access)

**Edits:**
- **`datasets/schemas/crossref.md`:**
  - state "ORCID present 2 (https form); `authenticated-orcid` key present 2, value true 0";
  - state that the meta.json `author_authenticated_orcid` counter is a key-presence count;
  - add the F4 notes on timestamp resolution and `retrieved_at`;
  - point the open-questions table to the 4G section.
- **`datasets/schemas/manifest-schema.md:438` and `datasets/README.md`:** reflect EXECUTED, CONSUMED and the registered sample `samples/crossref-doi-cohort/`.

**Do not touch:**
- the approved script or transport;
- the tracked samples, sidecars and provenance;
- the policy and the order.

**Gates** (`D=modules/hadoop/target/4g/a4-2`): the hash bracket, the dataset suite, and the validator.

**Pass:** suite exit 0; validator exit 3 with output byte-identical to `gates/g0-start`; bracket identical.

**Report:** the report contract, the files changed with full SHA-256, and the gate results.
