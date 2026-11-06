# ORCID schema notes

Source facts are inherited from Phase 3A, observed 2026-11-01, and were not re-checked in 3B. Evidence: `docs/agent-runs/phase-03/phase-3a/03-dataset-engineer-report.md`, corrected by `07-addendum.md` sections 1 and 4.

**ORCID acquisition is unresolved.** Decision 3 in addendum section 7 was not made. Neither route below is selected. Phase 3H records a SCOPED choice for DEC-3 (a small anonymous or public-API pilot for this non-commercial course project, not the annual public-file route, not blanket approval of every ORCID operation) and keeps ORCID **BLOCKED**: see "Phase 3H documentation findings" below. The Phase 3H capture script has no ORCID request path (still true). Phase 3I added a separate, order-gated script for ONE public CSV-search lookup of a single iD. That lookup has RUN and is CONSUMED: exactly one request, 2026-11-02, HTTP 200, `text/csv;charset=UTF-8`, 63 body bytes, a header row plus one data row (`orcid`, `given-names`, `family-name` for `0000-0002-3950-3209`), outcome `OK_RECORDED`. Evidence: `docs/agent-runs/phase-03/phase-3i-closure/09-batch-record.json` and `09-requests.jsonl`; registered sample `datasets/samples/orcid-csv/orcid-csv-lookup.csv`. It is one observed request and response, not general ORCID access, not an authenticated identity, not a DBLP-to-ORCID match verdict and not linkage yield. No further request is authorized, DEC-3 stays PENDING and the route readiness stays BLOCKED. Historical (Phase 3H/pre-lookup): the Phase 3H sections below were written before the lookup and are kept as written. See "Phase 3I: ONE public CSV-search lookup" below.

## Source facts

- The Public Data File is per-record XML in `tar.gz`, 12 files named `ORCID_2026_10_*.tar.gz`.
- It has one `summaries` file and eleven `activities` files, 0 through 9 and X.
- A tar.gz cannot be selectively read without decompressing it.
- iD format is `0000-0000-0000-001X`, with a possible `X` check character. That string shows the format and is not an identifier.
- Records are public only, self-asserted, and uneven.
- Links run through iDs in DBLP, OpenAlex, and Crossref, then through DOIs in activities data.

**Exact field names are UNVERIFIED.** This note names none, and the synthetic ORCID fixture uses a neutral shape. It must not be used to test an ORCID parser.

## Asserted iDs versus retrieved ORCID evidence

An iD in DBLP, OpenAlex, or Crossref is that source's claim. It says nothing about what ORCID holds. Evidence from ORCID needs a record obtained from ORCID itself.

Addendum correction C3 also applies. Keeping real ORCID records out of the repository concerns redistribution only. Real ORCID records must still enter the pipeline, because the spec requires real linked datasets.

### Proposed evidence levels

These are proposals, not accepted. They set no thresholds and no match policy, which belongs to `entity-resolution-engineer`.

| Level | Meaning | Counts as ORCID dataset linkage? |
|---|---|---|
| `ASSERTED_ID` | iD copied from DBLP, OpenAlex, or Crossref | No. It is that source's claim |
| `ORCID_RECORD_FOUND` | Record obtained from ORCID itself | Partly. The iD exists, nothing more |
| `ORCID_WORK_LISTED` | Provider-asserted listing: the ORCID public works list, obtained from ORCID itself, lists a DOI that matches the DBLP work as a work's own DOI (relationship `self`), per `orcid-works-listing-v1`. It is what that list said at retrieval, not a confirmation, verification or identity statement | Not decided here. Whether a listing counts as linkage is left to a Phase 5 entity-resolution policy. The Phase 4I pilot measures listings only, under `orcid-works-listing-v1` (measurement only, no linkage). Renamed from `ORCID_WORK_CONFIRMED` (Phase 4I, D-9 part 2) |
| `ORCID_CONFLICT` | The record contradicts the assertion | No. Route to CONFLICT |

Synthetic fixtures test parsers only, and they never count toward real linkage.

## Proposed routes and data minimization

| Item | API capture | File route |
|---|---|---|
| Status | Pending decision 3 | Pending decision 3 |
| Size | Unknown | 57.3 GB for the summaries file |
| Identity | `captureBatchId`, no release | Release DOI and tar member path |
| Terms | Service terms, see `datasets/LICENSES.md` | CC0, subject to individual rights |

Proposed for either route:

- Cohort: at most 1,000 iDs from DBLP `orcid` attributes in the private tier, chosen by hash rank.
- Denominator: also report DBLP authors with no iD, so the selection effect is visible.
- Fields kept: iD, public name, work external IDs, public employment organization and its identifier, visibility, and source update time.
- Fields excluded: email, address, biography, keywords, researcher URLs.
- Location: private only, never the repository, until redistribution is decided.
- Provenance: `api-capture.md` fields, plus a stored reference back to the DBLP record.

## Phase 3H documentation findings (ORCID stays BLOCKED)

Provenance, stated exactly: the URL list came from ChatGPT (Phase 3H work order, section 3). The orchestrator (Claude) fetched those pages, plus a few ORCID documentation pages beyond the supplied list, with a WebFetch tool that returns a SUMMARY produced by a small model, not a verbatim page. The human is not recorded as having read them, and no documentation page was saved locally (there are no local captures of any documentation page). No ORCID request was made in the executed batch `api-pilot-2026-11-02-b1` or anywhere else: ORCID attempted 0 requests and stayed BLOCKED. Record: `docs/agent-runs/phase-03/phase-3h-enrichment/02-documentation-research.md`, section ORCID. Reported content:

- API limits FAQ: the Public API anonymous tier is listed at 12 requests per second, 40 burst per second, and 25,000 reads per day per IP address. Exceeding the burst gives 503, and exceeding the quota blocks further requests. The page gives no base URL and does not say whether a client ID or token is needed to read public data.
- Public client terms of service: credentials are granted to individuals and need an ORCID iD. Use is non-commercial. The license does not extend to materials linked to ORCID iD records such as full text articles or datasets. **No caching or storage clause was found, and none is claimed.** The page does not say whether public data may be read without authentication.
- API tutorials: a `/read-public` access token is described for the member API, and the only anonymous call shown is a browser CSV search at `pub.orcid.org/v3.0/csv-search/`. No official page located states an anonymous, token-free record or works read, its exact endpoint, or its `Accept` header. Third-party sources found by web search say token-free public reads work in practice. They are not authoritative and are not used as the basis for any request.

Historical (Phase 3H/pre-lookup): status after the executed batch: unchanged. The exact anonymous endpoint and the applicable anonymous-access terms remain **unconfirmed**, and **no caching or storage clause was found**. Access is not confirmed. The DEC-3 scoped choice (a small anonymous or public-API pilot for this non-commercial course project, not the annual public-file route) stays recorded, DEC-3 stays PENDING, and the scoped choice's access state stays BLOCKED. The batch did observe that OpenAlex asserts author iD strings (19 authorships; 13 of them carry an `author.orcid` string, which is the historical sidecar list `author_orcid_strings_asserted_by_source`: it lists only `author.orcid` strings, under-reports, is hash-pinned and stays as history; the 13 is NOT the complete count. The authoritative, generated, drift-tested record is `datasets/schemas/orcid-sample-inventory.md`: 32 occurrences, 19 unique normalized iDs) and that DBLP and OpenAlex both assert `0000-0002-3950-3209` for `conf/dac/DuanWLL0ZM22`; those are provider assertions, not ORCID evidence and not verified identities, and in the Phase 3H batch no iD was checked against ORCID (Historical (Phase 3H/pre-lookup): the later single CSV lookup below checked one iD only). Crossref's one captured record carried none.

Why BLOCKED: the exact anonymous endpoint and the applicable anonymous-access terms were not confirmed from an official ORCID page, and obtaining a token needs credentials, which the work order forbids. No account was registered, no credential requested, no email sent, and no contact address invented.

One checksum-valid iD is present in the registered DBLP subset (`conf/dac/DuanWLL0ZM22`). It is recorded in the pilot policy as a blocked candidate, not as a request. An iD from DBLP, OpenAlex or Crossref remains that source's claim, not ORCID evidence.

## Phase 3I: ONE public CSV-search lookup (EXECUTED and CONSUMED)

The lookup below has run once (see "Observed result" at the end of this section). The text up to that heading is the pre-execution record and is kept as written.

The human work order `docs/agent-runs/phase-03/phase-3i-closure/00-work-order.txt`, section 5, authorizes ONE GET for EXACTLY the iD `0000-0002-3950-3209`, only after an official code-reviewer APPROVE. The orchestrator runs it, not this agent. Machinery: `datasets/scripts/capture_orcid_csv.py` and its own transport `datasets/scripts/orcid_csv_transport.py`; policy `datasets/sampling-policy/orcid-csv-2026-11-02.json`; order `datasets/acquisition-orders/orcid-csv-2026-11-02.yaml` (it states it cannot verify the APPROVE); manifest record `orcid_csv_lookups`. No Crossref or OpenAlex request path exists in it, and it is separate from the consumed Phase 3H batch (unused requests there are not reusable permission).

**Documentation basis**, from `docs/agent-runs/phase-03/phase-3i-closure/03-orcid-csv-documentation.md` (a summarizing-tool read by the orchestrator of URLs ChatGPT supplied; not a verbatim capture, no HTTP headers, not a human read): the registry tutorial replaces `search` with `csv-search` and uses `fl` for output fields, and says the public search needs no API credentials; its verbatim example is `https://pub.orcid.org/v3.0/csv-search/?q=affiliation-org-name:ORCID&fl=orcid,given-names,family-name,current-institution-affiliation-name,past-institution-affiliation-name`. The ORCID-Source `search.md` documents `Accept: text/csv` and lists `orcid`, `given-names` and `family-name` among the `fl` fields and `orcid` among the indexed fields.

**Three documentation gaps the single request tests** (stated plainly, not hidden):
1. `rows=1` is ordered by the human but `rows` is NOT documented for csv-search (the tutorial's CSV section mentions neither `rows` nor `start`; the general search section's default of 1000 is not stated for CSV).
2. `q=orcid:<iD>` is INFERRED from the list of indexed fields; no csv-search example uses an `orcid` query.
3. Whether the CSV answer carries a header row is UNDOCUMENTED (the sample output shows data rows without one). The parser accepts the header `orcid,given-names,family-name` if present and rejects any other header.
A fourth, smaller point: `Accept: text/csv` is documented, while the browser example sends no explicit Accept. An unexpected result is recorded and the script stops, with no endpoint switching.

**The exact request**

```text
GET https://pub.orcid.org/v3.0/csv-search/?q=orcid:0000-0002-3950-3209&rows=1&fl=orcid,given-names,family-name
```

Encoded bytes on the wire (HTTP/1.1, over TLS to pub.orcid.org port 443):

```text
GET /v3.0/csv-search/?q=orcid:0000-0002-3950-3209&rows=1&fl=orcid,given-names,family-name HTTP/1.1
Accept: text/csv
Accept-Encoding: identity
User-Agent: ScholarChain-course-project-metadata-pilot/1 (non-commercial university course project)
Host: pub.orcid.org
Connection: close
```

Encoding choice: the literal `:` and `,` are kept, as in the official example (`fl=orcid,given-names,family-name`). Both are legal in a query component (RFC 3986), and every other byte is a digit, a letter or a hyphen (unreserved), so percent-encoding would change no byte: the encoded form equals the literal form. No reason to encode `:` or `,` was found. The User-Agent is the generic one of the Phase 3H pilot, with no contact address. No Authorization header, no cookie, no token. The transport adds only `Host` and `Connection: close`.

**Input.** At run time the iD is re-derived from the registered subset `datasets/samples/dblp-real/dblp-real-sample.xml`: its sha256 is checked against the manifest entry `dblp-real-prefix-subset-v2`, every author `orcid` attribute is extracted and checked with the mod 11-2 checksum, and execution is REFUSED unless the result is exactly `0000-0002-3950-3209`. No iD from OpenAlex or Crossref and no name or affiliation search is used.

**Limits**, enforced in code: exactly ONE GET attempt; at most 262,144 body bytes with the remaining allowance computed BEFORE each read (read(n) cap); verified HTTPS to pub.orcid.org only on port 443; connect timeout 15 s and read timeout 30 s; no redirects, retries, credentials, cookies or account registration; application-level body-byte accounting, not TCP or TLS accounting.

**Outcomes** (record and stop): HTTP 200 with a `text/csv` body of exactly one data row whose `orcid` equals the requested iD is `OK_RECORDED`; zero data rows is `NO_MATCH`; more than one row or a different `orcid` is `AMBIGUOUS_OR_UNEXPECTED_ID`; a non-CSV content type, a column count other than three or an unknown header is `UNSUPPORTED_FORMAT`; 400, 401, 403, 429, 5xx, 3xx, a timeout, a network error or `BODY_LIMIT` are recorded and stop. Error-status bodies are not read. A complete 200 body within the bound is stored in the ignored cache for every 200 outcome; nothing is stored for a non-200 status.

**Terms.** The public client terms cover the Anonymous API and Public API (a limited royalty-free licence for non-commercial use; ORCID may rate-limit; continuous polling is prohibited). **NO caching or storage clause was found, and none is claimed.**

**What the result is.** Public-registry fields (`orcid`, `given-names`, `family-name`) from a CSV search. It is NOT an authenticated identity and NOT a researcher-match verdict, it is not DBLP-derived and not a bulk release, and no release or snapshot is attributed. The post-execution sample, export and registration were done by a later order (3I-DATASET-2); the repository sample is limited to those three selected public fields.

**Observed result** (orchestrator-observed, 2026-11-02T16:42:39Z to 16:42:40Z, exit 0; evidence `docs/agent-runs/phase-03/phase-3i-closure/09-batch-record.json`, `09-requests.jsonl`, `09-batch-hashes.sha256`). 1 GET attempt, HTTP 200, `text/csv;charset=UTF-8`, 63 application-level body bytes, outcome `OK_RECORDED`. The body has a header row `orcid,given-names,family-name` and one data row: `0000-0002-3950-3209,Zhuohui,Duan` (LF line endings, trailing LF). `rawBodySha256` is `f760836f14346761e661b8549313be6567c955724a5eb08c84dd4574967034cc`. The exact bytes are `datasets/samples/orcid-csv/orcid-csv-lookup.csv`.

What the observation answers, **for this single request only and not as a general guarantee**:
1. `rows=1` was accepted and exactly one data row came back. This does not document `rows` for csv-search.
2. `q=orcid:0000-0002-3950-3209` returned the record for that iD. Other iDs were not tried.
3. The CSV answer carried a header row. The sample output in the tutorial shows none, so the header is now observed once, not documented.
4. `Accept: text/csv` was accepted (HTTP 200 and `text/csv;charset=UTF-8`).

What stays unconfirmed: the works-by-DOI route (never requested), any other iD, rate-limit behaviour (no rate-limit header was seen in the whitelisted response headers, and one request cannot show a limit), and ORCID access in general. DEC-3 stays PENDING, the scoped choice's `access_state` stays BLOCKED for every other request, and no readiness blocker is cleared.

**Terms and attribution.** The public client terms cover the Anonymous API and Public API (a limited, royalty-free, non-commercial licence to use public Registry data; rate limiting is allowed; continuous polling is prohibited). **No caching or storage clause was found, and none is claimed.** Retention of the three public fields rests on the human work order, section 5, and the sample sidecar says so. `license_spdx` is `NOASSERTION`. Credit ORCID as the source.

**What the record is.** A public-registry observation: the registry held that iD and returned those public name fields on that date. It is NOT an authenticated identity (nobody proved control of the iD), NOT a researcher-match verdict between the DBLP author and the ORCID record (a name equality or difference would not be one either), and NOT linkage yield. Names in the sample are provider-returned public fields.

**`retainedHeaders` is not null; the field does not exist.** The orchestrator's note says `retainedHeaders` is null for the 200 response. `09-requests.jsonl` has no key by that name, and neither `capture_orcid_csv.py` nor `orcid_csv_transport.py` contains it. The response headers are recorded under `responseHeaders` by `retained_headers()` (called in `_exchange` right after the status is read) and are present: `content-length: 63`, `content-type: text/csv;charset=UTF-8`, `date: Mon, 02 Nov 2026 16:42:39 GMT`. The function keeps only `content-type`, `content-length`, `etag`, `last-modified`, `date`, `retry-after` and `x-rate-limit*`, so no other header was kept and no rate-limit header was recorded. This is the designed behaviour, not a script defect, and no carried finding follows from it. If a null was seen, it was a different field or a non-200 path (`requestHeadersSent` and `responseHeaders` are separate keys; a non-200 status also records `responseHeaders`, and only an attempt that fails before any response, such as a timeout, would have none).

## Open schema questions

| Question | Next step |
|---|---|
| Exact anonymous endpoint and `Accept` header | Confirm from an official ORCID page without credentials. This is the blocker |
| Applicable anonymous-access and caching terms | Same. A human reads the terms |
| Exact field names | Read ORCID's schema documentation |
| XSD version | Confirm from the documentation |
| Narrowest name endpoint | Read ORCID's API documentation |
| `sourceUpdatedAt` equivalent | Read the schema |
| Check-character algorithm | Confirm from ORCID's documentation. The validator does not implement it |
| Overlap with DBLP | Count distinct iDs under an approved order. No percentage is stated |
