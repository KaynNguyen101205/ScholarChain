# Dataset license and reuse notes

These notes record what Phase 3A observed. They are not legal advice and make no legal conclusion. The quotes in the "Observed" lists and the ORCID sections below are inherited from Phase 3A, observed 2026-11-01, and were not re-checked in 3B. Evidence: `docs/agent-runs/phase-03/phase-3a/03-dataset-engineer-report.md` and `07-addendum.md` section 4. The Phase 3E, 3H and 3I paragraphs carry their own provenance in place (supplied external research, tool summaries, or ChatGPT external documentation reads), and the later sections "Current source evidence (Phase 3I)", "ORCID CSV lookup (Phase 3I)" and "ORCID works pilot (Phase 4I)" supersede the earlier uncertainty only where they say so. Earlier failed reads and earlier wording are kept as historical observations.

Unresolved questions stay unresolved here. Each question recorded in a source's `unresolved_questions` in the manifest blocks acquisition readiness until decided. The sections below say where a question is recorded somewhere else.

## DBLP

Observed:
- `dblp.org/xml/README.txt`: "is released under the CC0 1.0 Public Domain Dedication license."
- The README adds ODC-BY 1.0 as a secondary license for compatibility.
- DROPS lists "Creative Commons Zero v1.0 Universal".
- Attribution is not required: "we are always happy if you provide a link". The DROPS page gives a citation form for the release.

Phase 3A could not read `dblp.org/db/about/copyright.html` or the DBLP privacy page because Anubis blocked them, and that failure stands. Phase 3E records SUPPLIED EXTERNAL RESEARCH reported by ChatGPT (`docs/agent-runs/phase-03/phase-3e/01-supplied-external-research.md`): DBLP releases its bibliographic metadata, including XML exports, under CC0, and the privacy page describes public person-related metadata available through full downloads, in an abridged, legally non-binding English summary. Neither Claude nor the human read those pages, and no verbatim text was supplied. The human delegated the decision to proceed on that research through the Phase 3E work order. The Phase 3E supplement adds a source-linked licensing review (manifest item `dblp_licensing_review`, which replaced the earlier requirement for the page text itself), recorded as a SUPPLIED SUMMARY plus a reported short excerpt, not a full page capture. Page: `https://dblp.org/db/about/copyright.html`. Reported exact excerpt: "is released under the CC0 1.0 Public Domain Dedication license." Reported summary: the section covers DBLP metadata and its XML and other export formats; it names ODC-BY as a secondary license; its disclaimer notes possible errors and omissions; links to third-party resources grant no rights to their content. Reader: ChatGPT's web reader, supplied by the human (`docs/agent-runs/phase-03/phase-3e-supplement/01-supplied-external-research-addendum.md`). No local fetch, raw capture, human read of the page, or legal conclusion is recorded, and the excerpt and summary were not verified by Claude or the human. The privacy page is a separate statement, an abridged and legally non-binding English summary, and its handling is unchanged.

Derived real subset (Phase 3G attempt 2): `datasets/samples/dblp-real/dblp-real-sample.xml` redistributes 10 DBLP records under the CC0-1.0 grant above. The export sidecar emits the attribution: "Metadata from dblp computer science bibliography (https://dblp.org), release 2026-10-03, DOI 10.4230/dblp.xml.2026-10-03. Attribution is not required by the license; a link is requested." The unresolved DBLP copyright-page questions above still stand. This is a license record, not a legal conclusion.

Verbatim raw subset (Phase 4F step 1b): `datasets/samples/dblp-raw/dblp-raw-subset-v1.part-01.xml` redistributes 40 verbatim DBLP records, including author names and `orcid` attributes, under the same CC0-1.0 grant and with the same attribution, on the authority of the human order `docs/agent-runs/phase-04/phase-4f/00-order.txt` (H1 item 4). The same directory tracks `dblp-2023-06-28.char-entities.dtd`, a declarations file derived from the cached DBLP DTD `dblp-2023-06-28.dtd` (DOI 10.4230/dblp.xml.dtd.2023-06-28). It holds only entity names and their code points.

DTD license note (open, non-blocking): no license statement for the DTD file itself has been read. The CC0 grant above is recorded for DBLP metadata and its XML exports, and is not claimed to cover the DTD. The derived declarations file is tracked under H1 item 4. The question stays open, but it does not block anything. It is not a readiness blocker, and it is not one of the manifest's `unresolved_questions`. It is also recorded in the declarations file's header (line 4) and in the sample's `provenance.not_measured`.

## API terms observations (Phase 3H)

Provenance, stated exactly: the provider URLs below were supplied by ChatGPT in the Phase 3H work order (section 3). The orchestrator (Claude) fetched them with a WebFetch tool that returns a SUMMARY written by a small model, not a verbatim page, so any quote is as that tool returned it and may be paraphrased. The human is not recorded as having read these pages, no documentation page was saved locally (there are no local captures of any documentation page), and none of this is a legal conclusion. Record: `docs/agent-runs/phase-03/phase-3h-enrichment/02-documentation-research.md`. Separately, the orchestrator ran ONE API capture batch (`api-pilot-2026-11-02-b1`, 2026-11-02, OpenAlex and Crossref only) and recorded what the providers actually returned in `08-capture-observations.md`; those observations are labelled as such below and were not extracted from a documentation page.

- OpenAlex: basic queries need no key, and a free key raises the budget tenfold (the keyless limit is reported as 10 requests per second; the batch observed keyless access working for 5 of 5 requests, with `x-ratelimit-limit: 1000` and `x-ratelimit-remaining: 1000` plus USD-credit headers, whose meaning is not interpreted here and which do not match the documentation summary's per-second figure). The how-it's-built page is reported to say "everything is released under a CC0 public-domain license". No caching or reuse statement was reported on the authentication page, and the privacy policy PDF could not be read.
- Crossref: the public pool needs no authentication or identification, and the polite pool (a `mailto` parameter or agent header) is strongly recommended but not required. The pilot uses the public pool with no contact address, because the project has none and none is invented. Observed in the batch (not from a page): the one answered response carried `x-rate-limit-limit: 1` and `x-rate-limit-interval: 1s`, and the next request, about one second later, received HTTP 429. The documentation summary had shown a rate of "5" with no unit, so the public pool was stricter in practice than that summary suggested, and a 1.0 s spacing between request starts was not enough. The access page contained no specific license statement for the metadata. The deprecated `rest-api-doc` README is reported, as summarized by the tool, to say that Crossref asserts no claims of ownership to individual items of bibliographic metadata and that individual items may be cached and incorporated into user content and systems. That wording comes from a deprecated document through a summarizing tool and is not verified against the current page.
- ORCID: the public client terms are reported to grant credentials to individuals and not organizations, to limit use to non-commercial purposes, and to exclude linked materials such as full text articles and datasets from the license. **No caching or storage clause was found, and none is claimed.** No official page located confirms an anonymous, token-free read or the terms that would apply to it, so ORCID stays BLOCKED for the Phase 3H pilot (`api-pilot-2026-11-02-b1`). For the later Phase 4I works pilot, see "ORCID works pilot (Phase 4I)" below.

## Current source evidence (Phase 3I)

Provenance, stated exactly: the human work order `docs/agent-runs/phase-03/phase-3i-closure/00-work-order.txt`, section 3, lists four pages that ChatGPT read during an advisory session. They are ChatGPT EXTERNAL DOCUMENTATION READS as reported in that order. There is no local verbatim capture, no HTTP header record and no human page read, and none of this is a legal conclusion. The earlier failed reads (the OpenAlex privacy PDF could not be decoded in Phase 3H; `openalex.org/privacy` returned 403 in Phase 3A) remain historical observations and are not rewritten.

- Crossref retrieve-metadata page, section Licensing: bibliographic metadata is reusable, with abstracts excepted. This is the MAIN reuse reference for Crossref and replaces the deprecated-README wording above as the primary basis. The Crossref licence stays a descriptive reuse basis, `NOASSERTION`, and no SPDX identifier is forced.
- Crossref privacy page, section "Using our metadata services": covers the use of Crossref metadata services, including applicable third-party restrictions.
- OpenAlex how-its-built page, section Share: the data is CC0.
- OpenAlex privacy policy PDF, readable version "Last Revised: October 3, 2026", section "Personal Data in the OpenAlex Dataset".

Scoped redistribution decision: the same order, section 2, authorizes retaining the SIX retained sample records (5 OpenAlex, 1 Crossref) in this PRIVATE course-project repository: public bibliographic metadata, author names, published affiliations and provider-asserted ORCID strings, including candidate iDs the sidecars did not inventory. Full response bodies stay in the ignored cache and their Git redistribution is NOT authorized. No abstracts, full text, contact details or account data are authorized. The human is not recorded as having personally read the provider policies, and no universal legal determination or Phase 3 acceptance is claimed. Record: `01-scoped-data-decision.md` in the same directory.

Check of the retained records for identified third-party restriction fields (tracked files, searched on 2026-11-02 for keys named like license, link, funder, abstract, rights, terms, copyright, grant, award, restriction, url):
- Crossref sample (1 record): no license, link, funder or abstract key and no other rights or restriction key exists. The privacy-page clause on third-party restrictions therefore cannot be evaluated from the retained record, and no identified restriction is present in it.
- OpenAlex sample (5 records): no abstract, abstract_inverted_index, referenced_works, locations, link or funder key. The license-named fields `primary_location.license` and `primary_location.license_id` are null in all five records, `primary_location.is_oa` is false in all five, and `primary_location.landing_page_url` holds a doi.org link. No identified third-party restriction is present.

ORCID strings: `datasets/schemas/orcid-sample-inventory.md` lists every ORCID string in the retained records with its JSON path and author association. They are provider assertions, not ORCID evidence and not verified identities. The sidecar field `author_orcid_strings_asserted_by_source` under-reports (it lists the 13 `author.orcid` strings only), and the records also hold 6 further iD strings under `author.observed_orcids`. The sidecars are hash-pinned and were not regenerated; the sidecar wording stays as history.

## OpenAlex

Observed:
- `pricing.md`: "released under a CC0 public-domain license with no 'personal use only' carve-out and no permission to ask."
- `sync.md`: "All OpenAlex metadata is CC0 and free".
- `s3://openalex/LICENSE.txt` is the CC0 1.0 legal code.
- Citation is requested, not required.

Phase 3H (documentation read, summary only): the how-its-built page is reported to say "everything is released under a CC0 public-domain license".

Repository sample (Phase 3H stage B): `datasets/samples/api-pilot/openalex/` redistributes 5 OpenAlex work objects, minimized to the requested bibliographic, authorship, identifier, institution and topic fields, under the CC0 statements above. The sidecar and the manifest emit this attribution: "Metadata from OpenAlex (https://openalex.org), live API responses retrieved on 2026-11-02 UTC under capture batch api-pilot-2026-11-02-b1. OpenAlex data is CC0; citation is requested, not required." This is a license record, not a legal conclusion.

Unresolved (items marked SUPERSEDED are answered for the six retained sample records by the Phase 3I scoped decision above; the original wording is kept as history):
- Does OpenAlex's CC0 validly cover abstract reconstructions from third-party text? The proposal excludes `abstract_inverted_index` from every repository sample, and the Phase 3H samples never requested it.
- HISTORICAL, partly superseded: `https://openalex.org/privacy` returned 403 (Phase 3A), and the privacy policy PDF fetched in Phase 3H could not be decoded, so the privacy policy was unread by Claude. ChatGPT's external read of the readable PDF version ("Last Revised: October 3, 2026", section Personal Data in the OpenAlex Dataset) is now cited in the Phase 3I section above; it is not a local capture. Later observation: on 2026-11-09 UTC, under work order `docs/agent-runs/phase-05/phase-5a/172-dataset-a2-docs-and-stage-r-order.txt`, the one authorized GET to `https://openalex.org/privacy` returned HTTP 200 with a script-rendered page shell and no policy text (its description names a PDF as the canonical version; that PDF was not fetched). Row 16 of `datasets/schemas/openalex-venue-year-documentation-read.md` records it. The policy text is still unread by Claude.
- Author names and the ORCID strings OpenAlex asserts sit in the repository sample. They are treated as a source assertion inside CC0, factual bibliographic metadata, not as ORCID evidence. SUPERSEDED for the retained records: the Phase 3I work order, section 2, authorizes retaining them (including the candidate iDs under `author.observed_orcids`) in this private repository as source assertions. It is not a universal determination.

### OpenAlex venue-year batch (U4 option A2): scoped retention, ISSUED for Stage R only

Prepared under human order `docs/agent-runs/phase-05/phase-5a/90-human-order-commit-obligation4-u4.txt` (U4, preparation
phase); issued by the human for Stage R only, with retention.until 2026-11-26 (the order's issuance.human_order names the issuing record; Stage F is not authorized). Its text (record 80 section 3, A2 item 3)
extends SP-PERSONAL-DATA-POSITION, for this batch only, to private local retention of OpenAlex names, affiliations and
provider-asserted iDs in the git-ignored cache (`datasets/cache/openalex/openalex-venue-year-2026-11-08-b1/`) until the date
the human sets; the order carries `retention.until: NOT_SET_BY_HUMAN` until then. Deletion is a separate human-approved step.
Git holds only OpenAlex IDs, hashes, counts, stratum keys and membership digests; no raw body, minimized record, name,
affiliation, ORCID value or title is tracked, and no repository sample is proposed (a tracked sample would need a decided
redistribution review). The data are CC0 (above); the retention limit is a project privacy position, not a license term.
OpenAlex's formal privacy policy (`https://openalex.org/privacy`) is still unread by Claude: the help page
"Author profile privacy" (read 2026-11-08, `datasets/schemas/openalex-venue-year-documentation-read.md`, item OA-D7) says
profiles hold only public bibliographic facts and points to that policy's section "Personal Data in the OpenAlex Dataset".

### OpenAlex venue-year batch b2 (U4 option A2): scoped retention, ISSUED for Stage R only

Prepared under work order `docs/agent-runs/phase-05/phase-5a/411-dataset-b2-preparation-order.txt` (human order record 358
section B, preparation only), then issued by the human for Stage R only by b2's own issuing record (the order's
`issuance.human_order`; Stage F is not authorized). b1's retention extension and its rulings (record 206) cover b1 only and
are not reused for b2 (record 358 D12 BD-1). b2's issuing record extends SP-PERSONAL-DATA-POSITION, for b2 only, to the same
private local retention in b2's own git-ignored batch directory (the order's `destination`) until the order's
`retention.until`. Deletion is a separate human-approved step. The Git surface, the CC0 basis and the unread formal privacy policy
are as stated for b1 above.

## Crossref

Observed:
- `crossref.org/documentation/retrieve-metadata/`: "Almost all of the metadata we hold is reusable without restriction, with the exception of abstracts which are subject to publisher or author copyright."
- Its summary table calls bibliographic metadata including references "Facts, not subject to copyright", and lists Crossref-generated data, Open Funder Registry, and Retraction Watch as CC0.
- No attribution duty was found on the pages 3A read.

Phase 3H (documentation read, summaries only): the access page contained no specific license statement for the metadata. The deprecated `rest-api-doc` README is reported, as summarized by the tool, to say that Crossref asserts no claims of ownership to individual items of bibliographic metadata and that individual items may be cached and incorporated into user content and systems. That wording is not verified against a current page.

Repository sample (Phase 3H stage B): `datasets/samples/api-pilot/crossref/` redistributes 1 Crossref work item, minimized to the requested bibliographic fields and WITHOUT abstracts, on the strength of the observed statements above (metadata "reusable without restriction" except abstracts, bibliographic metadata "Facts, not subject to copyright", and the tool-summarized no-ownership statement). No SPDX license is asserted (`NOASSERTION`), because Crossref states reuse terms rather than an SPDX license. Emitted attribution: "Bibliographic metadata from Crossref (https://www.crossref.org) via its public REST API, retrieved on 2026-11-02 UTC under capture batch api-pilot-2026-11-02-b1. Abstracts are not included. No attribution duty was found on the pages read." This is a license record, not a legal conclusion. Crossref covers only 1 of 5 allowlisted DOIs because of the HTTP 429 described above.

Phase 3I: the current Crossref retrieve-metadata page (Licensing section, as read by ChatGPT) is the main reuse reference, and the deprecated-README wording above is no longer the primary basis; it is kept as history.

Unresolved: which contact address, if any, may be used for the polite pool. None is stored here, and the Phase 3H pilot did not use the polite pool. The deprecated-README reuse statement for the REST API came from a deprecated document through a summarizing tool (historical; see the Phase 3I section for the current main reference). Author ORCID strings that Crossref might assert were absent from the one record captured.

Repository sample (Phase 4G A4, H-CR-5): `datasets/samples/crossref-doi-cohort/` redistributes 28 Crossref work items from the ONE executed batch `crossref-doi-cohort-2026-11-04-b1`, minimized to the 17 requested select names and WITHOUT abstracts. subject, reference, funder, license, abstract and link were not requested, so none is present. Basis: the human order `docs/agent-runs/phase-04/phase-4g/00-order.txt` approves H-CR-5 as given in `docs/agent-runs/phase-04/next-slice-4g/08-review-and-final-decisions.md`: retention and redistribution of the minimized kept records, with the attribution text, while raw bodies stay in the ignored cache only. The reuse basis is the descriptive Crossref statement above (`NOASSERTION`; no SPDX identifier is forced). Emitted attribution (H-CR-5): "Bibliographic metadata from Crossref (https://www.crossref.org) via its public REST API, captured under batch crossref-doi-cohort-2026-11-04-b1 (order crossref-doi-cohort-2026-11-04). Abstracts are not included. No attribution duty was found on the pages read." The records include author names, published affiliation names and 2 author ORCID strings (deposit assertions, not ORCID evidence). Those ORCID strings are not in `schemas/orcid-sample-inventory.md`, which covers `samples/api-pilot/` only. The privacy-page clause on third-party restrictions cannot be evaluated from the kept records: they hold no license, link, funder or other rights field, because none was requested. This is a license record, not a legal conclusion.

## ORCID

The Public Data File and the API have separate terms. Neither set extends to the other. A record obtained through the API does not inherit the file's CC0 grant.

### Public Data File terms

Governing text: https://info.orcid.org/public-data-file-use-policy/

Observed:
- "The Public Data File is available under a Creative Commons CC0 1.0 Universal public domain dedication."
- "the underlying data elements remain subject to any rights of the individuals featured, including rights of privacy and publicity."
- Community norms request attribution and a link back to the policy page, and ask users to "Respect the rights of privacy and publicity".
- ORCID marks are excluded from the waiver.
- ORCID's privacy policy says data published in the file "is retained permanently and cannot be deleted".

Caching, storing, and redistributing: permitted by CC0 as observed, subject to the individual rights above.

### Public and Anonymous API service terms

Governing text: https://info.orcid.org/public-client-terms-of-service/

Observed:
- "limited license to use any Registry data marked 'public' subject to these Terms"
- The Public API is free for "non-commercial use".
- "You may not use the Public APIs to continuously poll the ORCID Registry."
- Posted rate limits apply, and linked materials are excluded.

Caching, storing, and redistributing: **no clause was found. UNRESOLVED.**

Phase 3H: the caching clause is still not found, and ORCID stayed BLOCKED. (Phase 3I changes this narrowly: see "ORCID CSV lookup (Phase 3I)" below.) The DEC-3 scoped choice (a small anonymous or public-API pilot, not the annual file) is recorded in the manifest, but it authorized no request: the exact anonymous endpoint and the anonymous-access terms were not confirmed from an official ORCID page, and no ORCID request was made in the executed batch. Access is not confirmed.

### ORCID CSV lookup (Phase 3I)

The human work order `docs/agent-runs/phase-03/phase-3i-closure/00-work-order.txt`, section 5, authorizes ONE public CSV-search GET for EXACTLY the iD `0000-0002-3950-3209` (an `orcid` attribute in the registered DBLP subset), after an official code-reviewer APPROVE. Documentation record (a summarizing-tool read by the orchestrator of URLs ChatGPT supplied, not a verbatim capture): `docs/agent-runs/phase-03/phase-3i-closure/03-orcid-csv-documentation.md`. The public client terms cover the Anonymous API and Public API and grant a limited royalty-free licence for non-commercial use of the Public APIs; the terms say ORCID may rate-limit, and prohibit continuously polling the Registry. **NO caching or storage clause was found, and none is claimed.** The lookup is a public-registry CSV search returning only `orcid,given-names,family-name`. It is not an authenticated identity and not a researcher-match verdict. Three documentation gaps are carried (rows is undocumented for csv-search, the `q=orcid:<iD>` form is inferred, a header row is undocumented); see `datasets/schemas/orcid.md`. **Result (2026-11-02):** the lookup ran once (HTTP 200, 63 body bytes, `OK_RECORDED`) and is consumed. Its 63 response bytes are retained as the repository sample `datasets/samples/orcid-csv/orcid-csv-lookup.csv`, limited to the three selected public fields, in this PRIVATE course-project repository, on the authority of the same human work order, section 5 ("Any repository sample must be limited to the selected public fields and registered honestly"). Reuse basis is descriptive only (ORCID public client terms, Anonymous and Public APIs, a limited non-commercial licence to use public Registry data; `license_spdx` `NOASSERTION`). **No caching or storage clause was found, and none is claimed**: the sample rests on the human order, not on a provider grant to store. Attribution: credit ORCID (https://pub.orcid.org) as the source of the registry fields, retrieved on 2026-11-02 UTC; no further attribution duty was found. Not claimed: a universal legal determination, that the human read ORCID's terms, an authenticated identity, a researcher-match verdict, or any access beyond this one iD. Terms questions for any other ORCID request stay unresolved.

### ORCID works pilot (Phase 4I)

Scope: this section covers only the Phase 4I ORCID works pilot, the `api_capture_batches` entry `orcid-works-pilot-2026-11-05-b1` (batch kind `orcid-works-pilot`). It changes nothing above for any other ORCID request. It is a license record, not a legal conclusion.

**Decision D-5a (terms) is the human project owner's.** The human gave it in human order 4 (`docs/agent-runs/phase-04/phase-4i/10-order-4.txt`), and the orchestrator recorded it in `docs/agent-runs/phase-04/phase-4i/11-human-decision-record.md`. No decision is attributed to the instructor, and no statutory legal basis is asserted. The human accepts the scoped anonymous production ORCID v3.0 public `/works` route (`GET https://pub.orcid.org/v3.0/{iD}/works`, with no credential, token or cookie) for this non-revenue course pilot. The basis is the retained terms documentation (`docs/agent-runs/phase-04/phase-4i/03-documentation-evidence.md` and `docs/agent-runs/phase-04/phase-4i/06-documentation-evidence-2.md`) and the successful non-cohort diagnostic recorded in record 11, which is not a pilot observation. **Qualification, kept as decided: official endpoint support for anonymous reads remains UNCONFIRMED. The documented read route uses a `/read-public` token, and that conflict is recorded, not resolved.**

Retained documentation, as recorded in `03` (a `curl` read of official ORCID documentation hosts by the dataset-engineer subagent; the saved pages stay outside Git):
- The read tutorial says: "You need an access token to make an API requests to the Public or Member API."
- The ORCID API v3.0 Guide gives the host as "pub.orcid.org for the Public API on the production ORCID Registry (/read-public scope only)", and every example sends a bearer token.
- ORCID documents an "Anonymous API" tier, and the Public APIs Terms of Service cover "our Anonymous API and Public API (together the 'Public APIs')". No official page read documents how to make an anonymous request: no host, path, headers or example.
- Public APIs Terms of Service §2 defines non-commercial use: "you may not charge any re-use fees … and you may not make use of the public APIs in connection with any revenue-generating product or service".
- `03` leaves to a human reading whether the Terms of Service §2 grant and Terms of Use §3 together cover anonymous direct reads. D-5a is the human's acceptance of the route for this pilot only. It does not state that ORCID supports or documents anonymous reads.
- `06` records the documented v3.0 works-summary schema fields (Q5). It adds no terms text, and it notes that an answer from ORCID might settle the Terms of Service §2 grant-scope question. No such answer is recorded here.

**D-5b (data processing), the human's scoped decision (record 11):** the selected public works lists of the ratified cohort may be processed solely for the course project's shape assessment and DOI-listing evaluation, under the approved minimization and access restrictions: storage outside Git; no names, titles, raw iDs or per-slot results in Git except as D-8 allows; and no identity claim.

**D-5c (retention), the human's decision (record 11):** the raw batch and the per-iD results were retained privately in the git-ignored cache, outside Git, until the earlier of the human's acceptance of Phase 4I or 2026-11-30 23:59 America/Chicago. On notice of a visibility change or deactivation of a selected iD's record, use of the affected data was to stop and deletion was to be triggered. Deletion is stage I6, a destructive action that needed the human's approval at that time; this record authorizes nothing.

**I6 (human order 9, `docs/agent-runs/phase-04/phase-4i/19-order-9.txt`):** the human accepted Phase 4I within its recorded scope, which triggered D-5c, and approved the I6 deletions. The raw batch directory and its private review directory were deleted from the git-ignored cache on 2026-11-06 (UTC). This records only those two deletions. The manifest entry records them in its `deletion` block and stays EXECUTED and CONSUMED, which still prevents any second run.

**No caching or retention clause was found (`03`).** Terms of Use §3, as quoted in `03`, lists "store" among the uses of Record Data marked "Public". `03` reads that as allowing the storage of raw public bodies, and `docs/agent-runs/phase-04/phase-4i/09-i2-approve-and-decisions.md` (D-5a) says Terms of Use §3 "allows storing and distributing public Record Data". This record does not rely on that reading: the private retention rested on the human's D-5c decision.

**Redistribution: nothing from the batch is redistributed in Git.** Under D-8 only the G2 closure status may enter Git, as the manifest entry's fixed-vocabulary field `g2_status`. Raw payloads and per-slot and per-iD results never entered Git, and the raw batch and its private review directory were deleted at I6 on 2026-11-06 (UTC). **No repository sample is registered** for this pilot, and `datasets/samples/` holds no ORCID works data, so no attribution text is emitted. `03` found no attribution duty in the Terms of Use.

Not claimed: official endpoint support for anonymous reads; reliance on any provider grant to cache or store; an instructor approval; a statutory legal basis; an identity, authorship or independent-corroboration claim from any listing; or any ORCID access beyond this one batch, which is EXECUTED and CONSUMED. At 4I time, `DEC-3-ORCID-SAMPLE-ROUTE` stayed `PENDING`, with `access_state` `BLOCKED` for every other ORCID request. Since Phase 4K, DEC-3 is `DECIDED_BATCH_SCOPE_ONLY` for the one anchor batch below; that status clears no readiness blocker, and `access_state` stays `BLOCKED`.

### ORCID works anchor batch (Phase 4K), EXECUTED and CONSUMED

Scope: the batch `orcid-works-anchor-2026-11-06-b1` (batch kind `orcid-works-anchor`), order `datasets/acquisition-orders/orcid-works-anchor-2026-11-06.yaml`. It changes nothing above for the 4I pilot, which D-8 and I6 continue to govern. History: the order was DRAFT when this section was first written; the human issued it (human order `phase-4k/11`, ruling record `phase-4k/12`) and ran its single execution (human order `docs/agent-runs/phase-04/phase-4k/15-order-post-run.txt`). The batch is EXECUTED and CONSUMED: it stopped on the per-body cap at record 02 after record 01 was recorded, and records 03 to 12 were skipped. No retry, continuation, cap increase or new batch is authorized.

**DEC-3, the human's decision** (human order `docs/agent-runs/phase-04/phase-4k/00-order.txt`, 2026-11-06; recorded in `phase-4k/01-decisions-and-preconditions.md`): K-3a to K-3f as in `next-slice-4k/06`, with the K-3c line of `next-slice-4k/10`. K-3a extends the D-5a route acceptance to this batch of N = 12 iDs. K-3b extends D-5b to J02 normalization into `orcid-work-claim-v1` and exact-DOI integration, with no identity claim. K-3d: works summary only. K-3e (i): both 4I pilot slots are excluded. The manifest records it as `DECIDED_BATCH_SCOPE_ONLY`, which clears no readiness blocker.

**Retention (K-3c (a)):** the raw bodies, `requests.jsonl` and the batch record were kept private in the git-ignored cache, for no longer than the earlier of the human's acceptance of the ORCID slice or **2026-11-30 23:59 America/Chicago**. On notice of a visibility change or deactivation of a cohort iD's record, use of the affected data was to stop and deletion was to be triggered. The scoped deletion step went to the human for authorization before that cutoff. This rested on the human's decision, not on a provider clause.

**Retention closed (work orders 4K-RET-DSE-11 and 4K-RET-DSE-12, human orders `docs/agent-runs/phase-04/phase-4k/20-order-retention-close-and-j03-j04.txt` item 1 and `docs/agent-runs/phase-04/phase-4k/23-order-step-b-and-commit-proposal.txt`):** the human deleted exactly two directories from the git-ignored cache, the batch directory `datasets/cache/orcid/orcid-works-anchor-2026-11-06-b1/` and the listed private D-1 review copy `datasets/cache/orcid/orcid-works-anchor-2026-11-06-b1-d1-review/`, in the human's own terminal run of the reviewed script `docs/agent-runs/phase-04/phase-4k/gates/retention-close/delete-b1-private.sh` on 2026-11-08 (UTC). Its receipt `docs/agent-runs/phase-04/phase-4k/gates/retention-close/deletion-apply-1.txt` records both removals and both directories absent by exact path (RESULT APPLY PASS). This records only those two deletions; any other copy is outside this record and needs its own decision. The manifest entry records them in its `deletion` block and stays EXECUTED and CONSUMED, which still prevents any second run.

**Redistribution (K-3c (a)):** an explicit reversal of the 4I no-raw-iD rule for this batch only. After an executed batch, Git may hold the `orcid-anchor-projection-v1` fixture, the normalized anchor claims, the full batch accounting, the per-tier and per-work coverage tables and the private equivalence check's result and digest, with raw holder iDs, limited to the 29 DBLP cohort DOIs. Titles, names, URLs, client IDs, put-code values, non-anchor DOIs and other people's iDs never enter Git. Redistributed now (work order 4K-POST-DSE-8, human order `docs/agent-runs/phase-04/phase-4k/15-order-post-run.txt`): `datasets/samples/orcid-anchor/` holds the `orcid-anchor-projection-v1` fixture of record 01, the one recorded record, and the projection tool's sidecar, registered as the real sample `orcid-anchor-projection-2026-11-06-b1-record-01` with a `DECIDED` `redistribution_review` citing K-3c (a) and that order. It holds the one anchor-DOI group of that record, redaction tokens and the raw holder iD; the record's three non-anchor groups appear only as a count. It was verified against the retention rules above and `orcid-work-claim-v1` before placement. The attribution text, emitted in the sample's provenance, is the human's wording (human order `docs/agent-runs/phase-04/phase-4k/17-order-j02-and-d1.txt`): "Source: ORCID public works summary. The project retained this minimized projection under the owner’s recorded DEC-3 and K-3c(a) decisions. See the project’s scoped terms assessment." It replaces the 4I policy wording first carried forward for this registration; the scoped terms assessment is this section and "Unresolved ORCID questions" below. The normalized anchor claims are not tracked yet: they are J02's output on this projection, and J02 now exists (work order 4K-J02-HE-1). The raw body, `requests.jsonl`, the marker and the batch record never entered Git; they were held privately in the batch directory in the ignored cache, which the human deleted under the scoped deletion order ("Retention closed" above).

Not claimed: official endpoint support for anonymous reads; a provider grant to cache, store or redistribute; an instructor approval; a statutory legal basis; an identity, authorship or independent-corroboration claim from any listing.

### Unresolved ORCID questions

1. May API data be cached, stored, or redistributed? No clause was found. (Phase 4I: `03` and `09` read Terms of Use §3, which lists "store" among the uses of public Record Data, as allowing storage; the section "ORCID works pilot (Phase 4I)" records that reading and does not rely on it. The Phase 3I CSV lookup stores one bounded body in the ignored cache only. The Phase 4I works pilot batch was retained privately in the ignored cache under the human's D-5c decision, not under a provider clause, and was deleted at I6 on 2026-11-06 (UTC); see "ORCID works pilot (Phase 4I)". Phase 4K: the anchor batch's private retention rested, and its K-3c (a) Git fixture rests, on the human's DEC-3 decision, not on a provider clause; the batch directory and its listed private review copy were deleted on 2026-11-08 (UTC); see "Retention closed" in "ORCID works anchor batch (Phase 4K)". This question stays open.)
2. "Non-commercial" is defined as not charging re-use fees. Does the course project fit, including for anonymous use? (Phase 4I: for the works pilot only, the human accepted the scoped anonymous route for this non-revenue course pilot under D-5a. That is not a general determination.)
3. Is a token required? The limits page lists an Anonymous tier, but the read tutorial says an access token is needed. (Still unresolved: Phase 4I D-5a records this conflict and does not resolve it.)
4. Does the human accept the position on surviving privacy and publicity rights?
5. Phase 4K, K-3f: the residual official reads of `next-slice-4k/04` A-3 plus `05` B-4 (the standalone `/works` JSON top level, the JSON error-envelope keys, the `external-id-type` vocabulary, the status codes and envelope for deactivated, nonexistent and locked iDs, the Accept type served, and the Q4 reading of anonymous direct reads) are not authorized by the 4K orders so far. The projection and capture are specified from the documented schema (`phase-4i/06` Q5) only.

## All sources

- What legal basis and retention period cover personal data in S3 and the graph? This is a human or instructor decision. It is recorded as shared prerequisite `SP-PERSONAL-DATA-POSITION`, which blocks readiness.
- May real samples with real names live in the repository? The human work orders authorized two bounded cases: the 10-record DBLP subset (Phase 3G) and, in Phase 3H section 7, minimized API samples of at most five records and 128 KiB per provider "only where the recorded reuse terms support them". Both are registered with a `DECIDED` `redistribution_review`. For the API samples the Phase 3I work order, section 2, is now the cited authorization for the six retained records in this PRIVATE repository (the earlier dataset-engineer reading is kept as history in the review's `earlier_basis`). It concerns repository redistribution rather than acquisition, so it is not a readiness blocker. `SP-PERSONAL-DATA-POSITION` covers the DBLP local cache only. Any further real sample needs its own `DECIDED` `redistribution_review`.
- Redistribution of the stored API response bodies beyond the minimized samples is undecided. The bodies stay in the git-ignored cache.
- Whether ORCID iD strings that a provider asserts may be tracked in the repository is treated as a source assertion inside CC0 or factual bibliographic metadata. For the six retained sample records this is covered by the Phase 3I scoped decision (private repository only). It says nothing about ORCID's own records or terms.

## Repository samples

`datasets/samples/` holds seven kinds of file, and only one is synthetic:

- `fixtures/` is synthetic and copies no source record, so these source terms do not license it. The fixtures make no claim about any real person or record.
- `dblp-real/` redistributes 10 real DBLP records under the CC0-1.0 grant described in the DBLP section.
- `api-pilot/` redistributes 5 OpenAlex works and 1 Crossref work, minimized, under the OpenAlex and Crossref sections above. These are live API captures, not a bulk release, with no release or snapshot attribution, and they are not DBLP-derived.
- `orcid-csv/` holds the 63 response bytes of the one public ORCID CSV-search lookup (three public fields for one iD), under the ORCID CSV lookup section above (`NOASSERTION`). It is not an authenticated identity and not a researcher-match verdict.
- `dblp-raw/` redistributes 40 verbatim DBLP records under the CC0-1.0 grant described in the DBLP section. It also holds the declarations file derived from the DBLP DTD, which has an open, non-blocking license note there, and the export sidecar.
- `crossref-doi-cohort/` redistributes 28 minimized Crossref work items, with a compact `meta.json` and a `provenance.jsonl`, under the Crossref section above (`NOASSERTION`, H-CR-5). These are live API captures, not a bulk release, not DBLP-derived and not representative.
- `orcid-anchor/` holds the `orcid-anchor-projection-v1` fixture of one record of the executed ORCID works anchor batch and its sidecar, under the section "ORCID works anchor batch (Phase 4K)" above (K-3c (a), `NOASSERTION`). It keeps the raw holder iD and anchor DOIs only. A provider-stated listing, not an identity, authorship or match decision.

## Dataset use, size and checksum summary (2026-11-24)

Facts below were computed on 2026-11-24 with `sha256sum`, `stat` and `wc -l` over the committed files. No bulk corpus of OpenAlex, Crossref or ORCID was acquired. Only DBLP has a bulk acquisition (the gzip held in the git-ignored cache). The machine-readable record is `datasets/dataset-manifest.yaml` (`datasets.<source>.observed_downloaded_size`, `integrity.local_sha256`, `schema_version`, and `real_samples`).

| Source | License (official page) | Committed sample | Bytes | Records | SHA-256 | Retrieval script | Consumed by |
|---|---|---|---|---|---|---|---|
| DBLP | CC0-1.0 (`https://dblp.org/xml/README.txt`) | `datasets/samples/dblp-real/dblp-real-sample.xml` | 3513 | 10 | `93917f5d48e8355e7e6448ccaf649a227d14e0a7630dffb0053d4466094bc2a4` | `datasets/scripts/acquire_dblp.py`, `sample_dblp_v2.py` | Hadoop J01 DblpExtractJob (`DblpJobs.scala`) |
| DBLP | CC0-1.0 | `datasets/samples/dblp-raw/dblp-raw-subset-v1.part-01.xml` | 18792 | 40 | `5a13aa9d6f497bae89e678d176ca6e90cec5072a7c149c6b3701de76731ef34d` | `datasets/scripts/export_dblp_raw_subset.py` | same |
| OpenAlex | CC0-1.0 (`https://help.openalex.org/`, sync and pricing pages) | `datasets/samples/api-pilot/openalex/openalex-works.minimized.jsonl` | 31741 | 5 | `e42f707710333f3a2ebdeca930b29b93f89952ac59dc153c4d7a21dec3b2df1f` | `datasets/scripts/capture_api_pilot.py`, `export_api_pilot_samples.py` | Hadoop J02 SourceNormalizeJob via `OpenAlexWorkAssembly.scala` |
| Crossref | No single SPDX license (NOASSERTION); metadata reusable without restriction except abstracts (`https://www.crossref.org/documentation/retrieve-metadata/`) | `datasets/samples/crossref-doi-cohort/crossref-doi-cohort-2026-11-04-b1.part-01.jsonl` | 29311 | 28 | `0835aa5058077e2ebfcfbf87b3a10bb7f21973e2f5c84935a4f98d8cfd4b28ea` | `datasets/scripts/capture_crossref_cohort.py` | Hadoop J02 via `CrossrefWorkAssembly.scala` |
| Crossref | as above | `datasets/samples/api-pilot/crossref/crossref-works.minimized.jsonl` | 2059 | 1 | `af7386386ede90b8dc4d1e552dde87197ce1b7d2b0e943a7468554b2d819ae1c` | `datasets/scripts/capture_api_pilot.py` | same |
| ORCID | CC0-1.0 applies to the Public Data File only (`https://info.orcid.org/public-data-file-use-policy/`); the samples came from the Public API under `https://info.orcid.org/public-client-terms-of-service/` | `datasets/samples/orcid-anchor/orcid-works-anchor-2026-11-06-b1.record-01.projection.json` | 3211 | 1 record, 1 work summary | `5613beff2dc6c2b265f86b87ac9cf1795f73f7bdfd20e084de674ce77074219a` | `datasets/scripts/capture_orcid_anchor_batch.py`, `project_orcid_anchor.py` | Hadoop J02 via `OrcidWorksAssembly.scala` |
| ORCID | as above | `datasets/samples/orcid-csv/orcid-csv-lookup.csv` | 63 | 1 data row | `f760836f14346761e661b8549313be6567c955724a5eb08c84dd4574967034cc` | `datasets/scripts/capture_orcid_csv.py` | identifier evidence only; not a Hadoop job input |

Not acquired: the OpenAlex snapshot (release 2026-10-14), the Crossref 2026 Public Data File and the ORCID 2026 Public Data File. None was downloaded, so none has a local checksum, and the manifest says so instead of carrying a value. Open ORCID API caching and non-commercial-use questions stay unresolved in the manifest `unresolved_questions`. The ORCID CC0 grant does not cover the API-derived samples, and the committed ORCID samples rest on a human scoped decision, not on a license finding.
