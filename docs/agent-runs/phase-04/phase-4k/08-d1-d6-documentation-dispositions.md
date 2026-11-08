# D1-D6: dispositions from official documentation and code consequences (orchestrator record of dataset-engineer work order 4K-DOC-DSE-4; human order `07` items 1-2)

## Scope and conduct

**What was fetched.** 45 sequential HTTPS GETs on 2026-11-07, between 06:21 and 06:28 UTC. Every request returned HTTP 200.
- Hosts: `github.com` (15) and `raw.githubusercontent.com` (30), both ORCID-maintained repositories.
- The fetch log, with URL, time, status, bytes and sha256 for each request, is copied to `gates/dse4/fetch-log.tsv`. The wrapper is `gates/dse4/docfetch.sh`.
- The raw pages (3.7 MB of third-party content) stay outside Git, in the ignored `datasets/target/4k-doc/dse4/raw/`. All 45 match their logged sha256.

**Conduct, as reported by the agent and checked by the orchestrator against the log:**
- No API host was contacted. The log has **0** URLs on `pub`, `api` or `sandbox.orcid.org` and **0** URLs with a `/v2.x/` or `/v3.0/` path. The orchestrator re-checked this.
- No ORCID profile was opened.
- No iD, cohort identifier or DOI was sent. The log has **0** URLs containing an iD-shaped string; the orchestrator re-checked this too.
- No support was contacted, nobody logged in, and no credentials were used.
- No `__pycache__` was written and `py_compile` was not used.

**Deviation for the human.** The agent ran **one `ls -d datasets/cache`** existence check. It tests only the directory entry and does not list or read its contents. It still touches the path that the order bars ("no dataset-cache access"). It is recorded here and, according to the agent, had no other effect.

**Pins.** `ORCID/orcid-model` master was at `53672c311fdb33e6c4199bbdd267fbb534a21e11`, and `ORCID/ORCID-Source` development at `e6f91072a66fa29aac3a5c37242c814142315e4b`. Eleven files fetched at these pins are byte-identical to the 4I reads, so the 4I citations now carry a commit pin.

**Classes of evidence used below:**

| Class | Meaning |
|---|---|
| DOCUMENTED GUARANTEE | normative documentation or XSD |
| OFFICIAL EXAMPLE | an official sample, illustrative only |
| SOURCE-CODE BEHAVIOUR | what ORCID's server code does; it is not a contract |
| DIAGNOSTIC OBSERVATION | the one non-cohort GET on 2026-11-05 (`phase-4i/11:14-19`) |
| SILENT or INACCESSIBLE | no source, or the source is off-limits under the order |

## Dispositions

| # | Classification | Finding (log item numbers are in brackets) | What remains unresolved |
|---|---|---|---|
| D1, the standalone `/works` JSON top level | XSD GUARANTEE that the standalone root has the same type as the embedded `works`; OFFICIAL EXAMPLE (embedded JSON); SOURCE | **XSD:** the root `works` is `<xs:extension base="activities:works"/>` [08], with `last-modified-date` 0..1, `group` 0..n and an optional `path` attribute. **Sample:** the embedded JSON has the keys `[last-modified-date, group, path]` [04]. **Source:** a single `Works.java` class serves both forms [11, 13], and JSON keys use the JAXB names [42]. `viewWorks` sets `path` to `/{orcid}/works` [21, 37, 19]. An empty list serializes as `"group": []` [45] | There is no official standalone JSON sample. The key spelling is inferred from source. It is not known whether `last-modified-date` is null or absent when the list is empty |
| D2, the JSON error envelope | XML: GUARANTEE and EXAMPLE. JSON: SOURCE only; the docs say nothing | **XSD:** `response-code` is "The HTTP response code that was also used in the response header" [07]. **Source:** v3 errors use the `OrcidError` keys `response-code`, `developer-message`, `user-message`, `error-code` and `more-info` [12, 24, 43], serialized through the JAXB JSON provider [42] | No official JSON error sample |
| D3, the `external-id-type` vocabulary | The authoritative list is **INACCESSIBLE UNDER THE ORDER**: the XSD points to `https://pub.orcid.org/v2.0/identifiers`, an API host [09]. GUARANTEE that the field is an open non-empty string. SOURCE for the seeded set | **Source:** 35 seeded DB names [33], later additions [34], and an extensible process [35]. The 52 API-form keys include `doi` [36], which agrees with OC-3. Relationship values: `part-of`, `self`, `version-of`, `funded-by` [29] | The live list. The vocabulary is open by design and cannot be frozen |
| D4, deactivated and nonexistent iDs | Docs SILENT; SOURCE | **Nonexistent:** 404, error-code 9016 [44, 23, 24]. **Deprecated:** 301, error-code 9007. **Unclaimed and too new:** 409, error-code 9036. `DeactivatedException` maps elsewhere to **409, error-code 9044** (`raw/24` OrcidCoreExceptionMapper :118), so a 409 is not limited to locked (9018) or unclaimed (9036). **Deactivated: 200, with `path` set and an empty works list.** Both public v3 delegators catch `DeactivatedException` ("we should be able to return the empty element") [21, 22] | Production behaviour was not observed. Probing the API is outside the order |
| D5, a locked record on the read side | DOCUMENTED (the wording is about writes) [25]; SOURCE | 409, error-code 9018, with a v3 error body [23, 24, 43]. **Source does not support** a "200 with a reduced body" case | Production behaviour not confirmed. The status 409 alone cannot separate locked (9018) from unclaimed (9036) |
| D6, the JSON media type | Accept side DOCUMENTED [26, 27]; SOURCE; DIAGNOSTIC | The public `/v3.0` `viewWorks` `@Produces` includes `application/vnd.orcid+json; qs=0.4` and `application/json` [17, 19]. The diagnostic received 200 with `application/vnd.orcid+json;charset=UTF-8` | No document states the Content-Type returned by the public API |

## Consequences for the approved code (offline checks on SYNTHETIC bodies; no code changed)

**Two kinds of handling:**
- **Detect and stop:** any non-200 response stops the batch, the body is not read, and the status is recorded (`capture_orcid_works_pilot.exchange` :765-769, `capture_orcid_anchor_batch.py:525`).
- **Classify:** giving the stop a more specific cause. The capture can do this only from the HTTP status, because it never reads a non-200 body.

| # | Code path | Current behaviour | Detect and stop | Classify | Does safety depend on it? |
|---|---|---|---|---|---|
| D1 | `orcid_works_body.classify_body` :165-172; `project_orcid_anchor.project_record` :432-437 | A `path` other than `/{iD}/works`, or a `group` that is not a list, gives `ERROR_ENVELOPE` (fail-closed) | If record 01 has a different shape, the batch stops and records 02-12 are SKIPPED. The one-time batch is spent with no data | n/a | **No.** The only cost is a wasted batch, which the XSD and source evidence make unlikely |
| D2 | `classify_body` :161-164 | Error fields inside a 200 give `ERROR_ENVELOPE`. A non-200 body is never read | Yes, by status | Only precision: the error-code is not recorded | **No** |
| D3 | `_external_id` :245; `_identifier_value` :232 | Types are kept verbatim when bounded (all 52 source types fit), otherwise tokenized. Anchors are matched by value | n/a | J02 selection on `doi` is supported | **No.** Only precision for non-`doi` types |
| D4, nonexistent or deprecated | `exchange` :765-769 | 404 or 301 gives `HTTP_STATUS_STOP`. Redirects are not followed | Yes | Reported only as "HTTP 404" or "HTTP 301" | **No** |
| **D4, deactivated** | `classify_body` :179; projection :432-482; ER policy §6 class 4 | **Not detected.** The record is `OK_RECORDED` with `emptyWorksList`, is projected as `group: []`, and is classed `RETRIEVED_DOI_NOT_LISTED` / `EMPTY_WORKS_LIST` (UNRESOLVED, never CONFLICT). The batch continues | **Not stopped** | It cannot be told apart from a genuinely empty public list | **Identity safety holds,** through the UNRESOLVED rule. Three effects: (1) reporting precision; (2) the D-5c-style deactivation notice trigger cannot fire from the capture, because K-3d excludes `/record`; (3) under K-3c(a) the raw holder iD would enter the tracked fixture |
| D5 | `exchange` :765-769 | 409 gives `HTTP_STATUS_STOP` | Yes | "HTTP 409" only | **No** |
| D6 | transport `REQUIRED_ACCEPT` :62/:164; `orcid_works_body.media_type_ok` :68-84 | Accept is fixed. The diagnostic Content-Type passes the check. `application/json` gives `WRONG_MEDIA_TYPE` | A different type fails record 01 and spends the batch | n/a | **No** (fail-closed) |

## Corrections to earlier records

**Record `05` and the DRAFT order's D4 and D5 items assumed things the source evidence contradicts:**
- **D4, deactivated.** Record `05` treated a deactivated record as a non-200 or a "silent" case for later handling. The source shows **200 with an empty list**, which the approved code records and projects as `EMPTY_WORKS_LIST`. This changes reporting and retention (P-2). It does not change identity safety.
- **D5.** The "200 with a reduced body" case that `05` and the order considered is **not supported by source**. A locked record gives 409 and stops. The backstops stay in place.

`05` and the DRAFT order are kept as reviewed. This record supersedes their D4 and D5 statements.

## A conflict with two approved rules (review finding 1, HUMAN-STOP at issuance)

The deactivated-record finding means **the approved code cannot meet two approved rules**:
1. **`next-slice-4k/01` §3.5** (`:157`): "A deprecated, locked or deactivated iD … It is treated as a stop until documented."
2. **The DRAFT order's D4 `dependent_step`** (`datasets/acquisition-orders/orcid-works-anchor-2026-11-06.yaml:151`), part of the record-06 checkpoint the human accepted: "the projection must not treat it as no works listed without D4".

**What the approved code actually does.** A deactivated record returns 200 with an empty list:
- `orcid_works_body.py:176-182` returns `OK_RECORDED` with `emptyWorksList`;
- the projection writes `group: []`;
- the ER policy classes the record `RETRIEVED_DOI_NOT_LISTED` / `EMPTY_WORKS_LIST`, that is "not listed" (UNRESOLVED, never CONFLICT).

The code does not stop, and **it cannot**: through the works route, a deactivated record is indistinguishable from a genuinely empty public list.

Order `07` item 2 sends any change or waiver of an approved stop or projection rule back to the human. The choice is set out in `09` §6:
- **(a)** accept `EMPTY_WORKS_LIST` as UNRESOLVED for this batch, waiving §3.5's "treated as a stop" and the order's D4 constraint; the record is tracked like any other record under K-3c (a);
- **(b)** change the approved stop rules so that an empty works list stops the batch. This would also stop on a genuinely empty list, and would spend the one batch.

## Proposals for the human (no rule has changed)

- **P-1: an issuance ruling, required by the order's `issuance_rule`.** None of D1-D6 has a documented API guarantee for the JSON behaviour, and D3's list is inaccessible under the order. The exact proposed wording, including the deactivated-record choice below, is in record `09` §6.
- **P-2: a limitation statement, for reporting only.** An empty public works list is also what ORCID's server code returns for a deactivated record, so this batch cannot tell the two apart. A 409 does not separate a locked record from a newly created, unclaimed one. If this wording enters the ER policy's §8 templates, that needs a new label and an entity-resolution-engineer consult.
- **P-3: raw iDs for empty records. Withdrawn after review R2-1.**
  - Removing the raw holder iD of an `EMPTY_WORKS_LIST` record from the fixture and claims would not make the record unlinkable:
    - the record ordinal follows the public SHA-256 cohort order, which anyone can recompute from HEAD;
    - under K-3c (a), the accounting and the coverage tables also carry the raw iD.
  - The only protective alternative is pooled reporting under the minimum-cell rule (the K-3c (c) style, `next-slice-4k/09` F-1 and `10` G-1). That would change the human's K-3c (a) decision for the whole batch, and it is not proposed.
  - Under the current decision, an `EMPTY_WORKS_LIST` record is tracked like any other record.

**The status text for the order's `open_documentation_items`** goes into the order only under a separate order, because the order's text is pinned.

## Corrections after the pre-issuance review

This section records the changes made after the pre-issuance review, which found:
- **finding 1:** the conflict with two approved rules, now stated in its own section above;
- **finding 2:** the P-1 pointer now names record `09` §6, which exists;
- **finding 4:** `media_type_ok` is attributed to `orcid_works_body`, and the D4 row now notes 409 with error code 9044 for `DeactivatedException`.

No disposition changed.

**Correction after review R2-1.** P-3 was withdrawn because it promised a protection that K-3c (a) cannot give.
