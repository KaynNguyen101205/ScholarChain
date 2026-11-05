# 4G planning: review record and the consolidated final decision values (orchestrator)

## Review chain (code-reviewer, read-only)

| Order | Verdict | Findings | Answered in |
|---|---|---|---|
| 4G-REVIEW-PLAN-1 | REQUEST_CHANGES | 1 HIGH, 3 MEDIUM, 10 LOW, 1 INFO | `06` |
| 4G-REVIEW-PLAN-2 | REQUEST_CHANGES | 1 HIGH, 2 MEDIUM, 4 LOW | `07` |
| 4G-REVIEW-PLAN-3 | **APPROVE** | 2 LOW, 1 INFO | Closed below |
| 4G-REVIEW-PLAN-4 (check of this record) | REQUEST_CHANGES | 2 MEDIUM, 1 LOW | Corrected in place below (accounting identity, sidecar budget, review-01 count) |
| 4G-REVIEW-PLAN-5 (re-check) | **APPROVE** | 1 INFO (null body fields) | Applied below |

**The APPROVE states** that the recommendation is supported by the evidence and makes no coverage claim from synthetic data or the single record. The decisions are explicit, every stage has an owner and a measurable gate, and the only network or cache step is the authorized A3/A4 capture.

**Review 01 confirmed against the tracked files:**
- the 1 real Crossref record and its fields;
- the 27 blockers;
- `SourceType.Crossref`;
- the D×O rule P1;
- the evidence-class hazard (IdentifierPublication.scala:95);
- the CROSSREF-as-unsupported specs;
- the 33-DOI cohort, recounted independently.

**This record is the single source of the final values** (review 03, INFO 3). A1's policy and the 4G-A order record cite this record, not `04`-`07`. Superseded figures that must not be coded: 96 KiB per part, the 1 MiB per-body branch, `subject` in the select list, and "D-C1..5".

## Final Crossref acquisition values (H-CR-1 to H-CR-9)

| ID | Final value |
|---|---|
| H-CR-1 | One Crossref REST-by-DOI batch, `crossref-doi-cohort-YYYY-MM-DD-b1`, with a new ISSUED order record, consumed on run. A single execution: no retry, no second batch |
| H-CR-2 | The public pool. No contact address is sent, stored or inferred |
| H-CR-3 | `GET https://api.crossref.org/works?filter=doi:{doi}&rows=1&select=` with exactly the 17 pilot names: DOI, title, container-title, author, issued, type, published-print, published-online, created, deposited, indexed, member, prefix, publisher, ISSN, ISBN, is-referenced-by-count. Not requested, and reported as "not requested": subject, reference, funder, license, abstract, link |
| H-CR-4 | **Cohort:** the 33 DOIs of `06` §3, SHA-256 `98fda0e0f12e77678493131d1eb8e46d794d8a93684f643da7af26308270e673`, in that order.<br>**Requests:** at most 33 GETs, 0 retries, concurrency 1, no redirects followed, at least 5 s between request starts, timeouts 15 s connect and 30 s read.<br>**Byte caps:** per-body cap 262,144 B; cumulative cap 4,194,304 B.<br>**Continue only on:** 200 with 1 item whose DOI matches case-insensitively (a record); 200 with 0 items (NO_MATCH); 404 (NOT_FOUND).<br>**Stop the provider, skipping the rest, on the first:** other status (1xx, 3xx, other 4xx, 5xx); timeout; body over the per-body cap; forbidden key; 200 with 2 or more items; **200 with 1 item whose DOI differs case-insensitively (DOI_MISMATCH, recorded, not kept)**; or when **the cumulative bytes received plus 262,144 would exceed 4,194,304**. That last check runs before every request, so the cumulative cap can never be exceeded |
| H-CR-5 | Retention and redistribution of the minimized records that are kept, with the attribution text. Raw bodies stay in the ignored cache only |
| H-CR-6 | Readiness flags unchanged in 4G-A. The validator gives exit 3 with structural PASS and the readiness section byte-equal to the pre-slice baseline. Stale-text corrections need a separate human-ordered dataset change |
| H-CR-7 | code-reviewer APPROVE of the A1 policy, script, validator change and tests before the single execution (gate A2). Then APPROVE of the A3/A4 results (gate A5) |
| H-CR-8 | No read of the public-data-file sample |
| H-CR-9 | A new Crossref-only batch kind, `crossref-doi-cohort`, with its own coded ceilings:<br>• `max_dois` 33 and `max_get_attempts` 33;<br>• batch ID `^crossref-doi-cohort-[0-9]{4}-[0-9]{2}-[0-9]{2}-b[0-9]+$`;<br>• inputs bound to `dblp-raw-verbatim-subset-v1` and `dblp-real-prefix-subset-v2`;<br>• the caps of H-CR-4;<br>• `doi_equals_request_ci`;<br>• tracked-output caps of 65,536 B per file (sidecars included) and **114,688 B for record parts plus 49,152 B for sidecar files, 163,840 B in total**.<br>The api-pilot kind and every existing ceiling stay unchanged, with preservation tests |

**Tracked-output rule** (closes review 03, LOW 2). There are fixed budgets, so the decision is not circular:

| Budget | Limit |
|---|---|
| Records | at most 114,688 B over all `part-NN.jsonl` |
| Sidecar | at most 49,152 B over the compact `meta.json` and one `provenance.jsonl` |
| Each file | at most 65,536 B |

**The provenance line has a minimal, fixed field set**, one compact line per cohort DOI that was attempted:
- `doi`, `outcome`, `http_status`, `retrieved_at`;
- `raw_body_sha256` and `raw_body_byte_length`, or null for stops that store no body: a timeout, a body over the cap, or a forbidden key (review 05, INFO);
- `kept_line_sha256` (or null).

The request URL is not stored. It is derived from the H-CR-3 template and the DOI. The full request log stays in the ignored cache (`requests.jsonl`), and its SHA-256 is recorded in `meta.json`.

**A1 test:** 33 worst-case provenance lines plus a worst-case `meta.json` (every presence counter at its maximum width, 33 not-covered entries) fit in 49,152 B.

**Steps:**
1. Records are placed in cohort order.
2. A minimized record over 65,536 B by itself is **excluded** with reason `RECORD_OVER_PART_CAP`. Later records are still considered.
3. A record that would push the record budget past 114,688 B is excluded with reason `TRACKED_CAP_EXCLUDED`, and so is every later record.
4. If the sidecar would still exceed 49,152 B, A4 **fails**. No record or field is silently dropped. The A1 worst-case test makes this unreachable by construction.

**Accounting identity:** records kept + RECORD_OVER_PART_CAP + TRACKED_CAP_EXCLUDED + NO_MATCH + NOT_FOUND + **STOPPED** + skipped = **33**.
- **STOPPED** is 0 or 1: the attempted request whose outcome stopped the provider, with its reason (other status, timeout, body over the cap, forbidden key, 200 with 2 or more items, or DOI_MISMATCH). It is not kept.
- When the cumulative-cap pre-check stops the run, no request is sent. That DOI and every later one count as **skipped**, and STOPPED is 0, with stop reason `CUMULATIVE_CAP_PRECHECK` recorded in `meta.json`.

**Field-presence counts** are reported twice:
- over every 200 response with 1 matching item, computed from the raw bodies in the cache;
- over the kept tracked records.

C2 expected values cover the **kept tracked records only**.

**The fake-transport tests in A1** cover every continue and stop case above, plus:
- DOI_MISMATCH;
- the cumulative-cap pre-check;
- RECORD_OVER_PART_CAP;
- TRACKED_CAP_EXCLUDED;
- the accounting identity.

## Final design decisions (frozen in 4G-B on acquired evidence)

| ID | Decision |
|---|---|
| D-C1 | The work anchor, `crossref:<lexical DOI>` (`StableIds.crossrefWorkId`) |
| D-C2 | `crossref-author-name-v1`, the `rawName` rule; the loss of given, family and `sequence` is counted |
| D-C3 | The venue by container-title; ISSN as an externalId only if observed |
| D-C4 | ORCID forms; v1 kept, and a non-`https` form stays raw and counted |
| D-C5 | reference, funder, license, abstract and subject are counted only, tested on synthetic lines; on real data they are "not requested" |
| D-C6 | The title, year and position rules |
| D-C7 | The `sourceUpdatedAt` equivalent |
| D-C8 | The `container-title` selection: the first non-blank member, any others counted |
| D-C9 | Snapshot label `crossref-doi-cohort-YYYY-MM-DD`, distinct from the batch ID |

## ORCID (separate from 4G)

| ID | Decision |
|---|---|
| H-OR-1 | DEC-3 route: an anonymous public-API pilot of public works metadata, for **at most 2** checksum-valid iDs from the tracked DBLP, OpenAlex and Crossref evidence. The annual file is excluded |
| H-OR-2 | An official documentation read, to confirm the token-free endpoint and its terms |
| H-OR-3 | Resolve OR-API-TERMS-READING, OR-API-RETENTION and the four license questions (manifest:1389-1401) |
| H-OR-4 | Cohort, caps, private-only storage, no credentials. This includes validator changes for ORCID_LOOKUP_SECOND_REQUEST and API_BATCH_ORCID_REQUESTED (validate_manifest.py:3482, :3564) |
| H-OR-5 | code-reviewer APPROVE before execution. G2 then becomes a design step on the acquired shape |

## Authorizations needed, in order

1. **4G-A:** H-CR-1 to H-CR-9 as above. This authorizes A1-A5, including the one network execution at A3.
2. **After the 4G-A gate:** a human decision that the field-presence evidence suffices, then authorization of 4G-B.
3. **After the 4G-B APPROVE:** authorization of 4G-C.
4. **Separately, at any time:** H-OR-1 to H-OR-5 for ORCID. **Fallback if H-CR-1 is refused:** the decisions for slice 4G' in `05` §8.
