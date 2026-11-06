# 4I stage I0: official-documentation evidence and the stop (orchestrator record of the dataset-engineer read)

**Order:** `00` (D-4), recorded in `01`.

**Who read, and how:** the **dataset-engineer subagent (Claude)**, using `curl`, on **2026-11-05, 19:24:37Z to 19:27:01Z**. There were 22 GETs to official documentation hosts only:
- info.orcid.org: 15;
- raw.githubusercontent.com/ORCID: 6;
- github.com/ORCID: 1.

**What was not done:**
- no provider API host was contacted (pub.orcid.org, api.orcid.org, sandbox, api.crossref.org, DBLP search or person pages);
- no profile was opened;
- no cohort iD, hash, target DOI or name appeared in any URL;
- no credentials were used;
- no dataset-cache read.

**User-Agent:** `Mozilla/5.0 (compatible; doc-reader/1.0)`, with no contact address.

**The fetch log** (URL, final URL, status, time, bytes, SHA-256) is `02-fetch-log.tsv`.
- The saved pages stay **outside Git**, in the session scratchpad `4i-docs/`, because they are third-party documentation copies.
- **Orchestrator verification:** all 22 saved pages match their logged SHA-256 (21 × 200, plus 1 × 301 within info.orcid.org, followed manually). The controlling quotes below were found in the saved pages.

## STOP: the route conflicts with the plan (the D-4 stop rule triggered)

**The plan** (`next-slice-4i/03` §5, kept by `08` F-1) requires anonymous, **token-free** reads: "no … credentials or tokens".

**Current official documentation says the per-iD read needs a token:**
- "You need an access token to make an API requests to the Public or Member API." Source: *API Tutorial: Read Data on a Record*, `https://info.orcid.org/documentation/api-tutorials/api-tutorial-read-data-on-a-record/` (log 1). The same sentence is in the *Integration and API FAQ* (log 19).
- The *ORCID API v3.0 Guide* (`raw.githubusercontent.com/ORCID/orcid-model/master/src/main/resources/record_3.0/README.md`, log 14) Calls table:
  - "Read an activities section | GET | /read-limited or /read-public | https://[HOST]/v3.0/[ORCID]/[SECTION]s";
  - HOST "pub.orcid.org for the Public API on the production ORCID Registry (/read-public scope only)";
  - every example sends `Authorization: Bearer …`.

**Pointing the other way:** ORCID documents an **"Anonymous API"** tier ("Anonymous API | 12 req/sec 40 burst/sec | 25k reads/day (Per IP address)", log 6). The *Public APIs Terms of Service* cover "our Anonymous API and Public API (together the 'Public APIs')" (log 2).

**No official page read documents how to make an anonymous request:** no host, path, headers or example.

**Result:**
- a token-free per-iD works-summary GET is **not documented**;
- the documented route needs a `/read-public` token;
- per the order, the reader **stopped**, **did not switch routes**, **did not obtain credentials**, and **did not read Q5's XSDs, Q7 (Crossref) or Q8 (DBLP)**.

## Q1-Q8 evidence (access date 2026-11-05 UTC; log numbers refer to `02-fetch-log.tsv`)

| Q | Source (log) | Documented | Project interpretation | Unresolved (OPEN) |
|---|---|---|---|---|
| Q1 route, version, path, Accept | read tutorial (1); v3.0 Guide (14); orcid-api-web README (18); limits FAQ (6); Public APIs ToS (2) | The Public API base is `https://pub.orcid.org/v3.0`; the works path is `/v3.0/[ORCID]/works`; the v3.0 examples use `Accept: application/vnd.orcid+xml`; **the documented read needs a /read-public bearer token**; an Anonymous API tier exists and is in the ToS scope | The plan's token-free method is not supported by documentation. **Conflict; stop** | whether an anonymous GET `/v3.0/{iD}/works` is supported; the anonymous host; the JSON Accept type for the API (api_errors.md 406: "It should be either 'Accept: application/xml' or 'Accept: application/json'"); the exact minor version (v3.0 current per the API Version Policy, log 9) |
| Q2 exceptional responses | api_errors.md (13); read tutorial (1); Privacy Policy (3); v3.0 Guide (14) | **301:** "This ORCID iD has been deprecated into another", with a `developer-message`. **409:** a locked record, "hidden from public view". 406: Accept. 401: invalid token. Deactivation keeps the iD "marked as deactivated and with no personal data attached" (Privacy §9). Trusted-party and private items are not returned to public read clients | the no-redirect rule makes a deprecated iD an `HTTP_STATUS_STOP`; a 409 also stops; a non-public visibility value in a public read is anomalous, so `FORBIDDEN_KEY` stays right | the read-side status for a locked record; the API response for deactivated and nonexistent iDs (the documented "200 even if the user does not exist" concerns the orcid.org web URI, not the API); the JSON error-envelope shape (error-3.0.xsd not fetched); 404 or 410 |
| Q3 limits | limits FAQ (6, dated 14 Nov 2022); FAQ (19); registering page (11); ToS §3 (2) | Anonymous: 12 req/s, burst 40, 25,000 reads/day per IP. "If you exceed the burst, you will get a 503 response." Quota excess: "blocked". ToS: "You may not exceed our posted rate limits" and no continuous polling | N ≤ 2 with 5 s spacing is far below the limits; the plan's 429/5xx stops cover both | the quota-excess status code; whether 429 is used; the stale README figure "24" per second (v2.0) |
| Q4 terms | Public APIs ToS (2, "Last updated 23 October 2024"); Terms of Use (8, "Last updated 14 October 2026") | Anonymous use is within ToS scope. ToS §2 defines "non-commercial": "you may not charge any re-use fees … and you may not make use of the public APIs in connection with any revenue-generating product or service". **Terms of Use §3** grants use of Record Data marked "Public", where use means "sublicense, reproduce, store, transmit, distribute, publicly perform and publicly display … for non-commercial and commercial uses". No caching or retention clause; **no attribution duty**. Limits: no "false or misleading" use; no implied ORCID endorsement | a non-revenue course project appears to fall within "non-commercial"; storing raw public bodies and reporting a minimized result is within "store … distribute" | ToS §2's grant lists permission-based token retrieval and search, not direct per-iD reads, while Terms of Use §3 covers "access". Whether together they cover **anonymous direct reads** is a human reading. Course use as non-commercial: human or instructor confirmation |
| Q5 field names | v3.0 Guide (14) only | XML names: `common:assertion-origin-client-id`, `common:assertion-origin-name`, `common:assertion-origin-orcid`; `common:external-id-normalized` ("transient, system generated", for grouping); relationships self, part-of, version-of, funded-by; the attributes `put-code`, `path`, `visibility`, `display-index` | none; no key name may be guessed (`next-slice-4i/09` item 1) | **OPEN:** the JSON names for the works group, external-ids, last-modified, source and the record-path echo. The XSDs and the `works-3.0.xml` sample were not fetched (stop) |
| Q6 privacy | Privacy Policy (3, "last updated October 2026"); Terms of Use §4 (8) | ORCID shares "Everyone Data" through the APIs under the Terms of Use; "does not undertake the responsibility to police third party uses of data"; deactivation deletes all Record Data except the iD; Terms §4: public data once published "there is no way to stop the public from continuing to use" | ORCID imposes no third-party retention or refresh duty, so the **human sets D-5c** | the project's own legal or privacy obligations (D-5b); the Public Data File use policy (not fetched) |
| Q7 Crossref `authenticated-orcid`, auto-update | — | not read (stop) | — | **OPEN** |
| Q8 DBLP `orcid` attribute | — | not read (stop) | — | **OPEN** |

## Decision sheet (for the human; information only, nothing decided here)

**D-5a: terms and license questions 1-3.**
- **Anonymous reads permitted by the terms:** allow. ToS §1 names the Anonymous API. **But the route is undocumented, which is the stop.**
- **Storing raw public bodies and per-iD results:** allow (Terms of Use §3, "store … distribute"), subject to the misleading-use and endorsement limits.
- **Course use and a minimized result in Git:** allow on the reader's reading of "non-commercial". **OPEN for human confirmation**, together with the ToS §2 grant-scope question.
- **Stop-if-forbidden:** no clause read forbids anonymous reads, storage or course use. **The stop comes from the route documentation (Q1), not from the terms.**

**D-5b: license question 4.** A human or instructor determination. Relevant documentation:
- Terms of Use §6 prohibits use that would "violate the legal rights (including without limitation, the rights of privacy and publicity) of any third party";
- ORCID is controller only for its own processing; contributors named in records are within its privacy scope;
- ORCID "does not undertake the responsibility to police third party uses";
- **no passage supplies a legal basis for the project's own processing.**

**D-5c: retention and deletion.**
- **No ORCID-imposed third-party period or trigger exists.**
- Relevant facts:
  - holders can change visibility or deactivate, after which ORCID deletes all data except the iD;
  - public data once published can continue to be used;
  - continuous polling is prohibited, so refresh is discouraged.
- **The human sets a concrete short period and a trigger** covering the cache **and** any human-held per-iD record (`08` F-2). For example: "delete at I6, or on any notice of a visibility change or deactivation".

## Proposed D-9 wording (for entity-resolution-engineer to own; measurement only; applies only if the Q1 conflict is resolved)

> ORCID public works listing (measurement-only, label `orcid-works-listing-v1`): For the selected ORCID iD, the ORCID Registry public works summary retrieved on <date> [did | did not] contain a work whose DOI external identifier equals the selected DOI under the policy's exact DOI normalization. Where listed, the listing item's source is reported only as the provider-stated source class (from ORCID's source and assertion-origin fields), without names. This describes the content of that iD's public works list at retrieval time only; it does not state that the iD holder authored the work, that any DBLP or Crossref author is the iD holder, or that the link was verified or authenticated. Absence from the list does not indicate non-authorship (RETRIEVED_DOI_NOT_LISTED is UNRESOLVED, never CONFLICT). Data source: ORCID Registry public data, used under the ORCID Terms of Use; ORCID does not endorse and is not affiliated with this project.

**Notes on the wording:**
- Under `07` §E-C C.4, any per-iD outcome in Git also needs D-8 naming.
- **No G2-W finding is made:** no observation exists. **G2-R stays open.**

## Decision needed now (the human's; the reader made no recommendation)

The Q1 conflict blocks the planned route. **Options recorded by the reader:**
- **(a)** close the ORCID pilot as blocked, and carry G2 as an open limitation;
- **(b)** authorize a **separate** decision on credentials. A Public API client is personal to an individual with an ORCID iD (ToS §1), and ToS §5 imposes duties to protect the client secret. Credentials are secrets, so CLAUDE.md applies: AWS Secrets Manager or an approved placeholder, never in source, logs, prompts or reports;
- **(c)** authorize a **human-written enquiry to ORCID support**, asking whether anonymous reads of `/v3.0/{iD}/works` are supported and documented.

**Also still unread:** Q5 (the XSDs and works sample), Q7 (Crossref) and Q8 (DBLP). They need a new order to resume I0, whichever option is chosen.

**State:** no pilot, implementation, staging, commit, push or cleanup. HEAD is `aa91958`, 0 staged, and the 617 excluded files are untouched.
