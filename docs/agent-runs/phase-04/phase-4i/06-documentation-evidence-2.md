# 4I stage I0, resumed: Q5, Q7 and Q8 documentation evidence (appended; orchestrator record of the dataset-engineer read)

**Order:** `04-order-2.txt`. **Route status:** `05-route-status.md`: **UNRESOLVED** pending ORCID's clarification, which the human is pursuing personally. **The pilot is BLOCKED; G2-W and G2-R are OPEN.**

**`02-fetch-log.tsv` and the stop record `03` are preserved unchanged.** This record appends to them.

**Who read, and how:** the **dataset-engineer subagent (Claude)**, using `curl`, on **2026-11-05, 21:02:28Z to 21:05:30Z**.
- **23 GETs:**

  | Host | Fetches |
  |---|---|
  | raw.githubusercontent.com/ORCID | 9 |
  | github.com/ORCID | 1 |
  | www.crossref.org | 8 |
  | crossref.org (redirect to www) | 1 |
  | support.orcid.org | 1 |
  | dblp.org | 2 |
  | dblp.uni-trier.de | 1 |

- **User-Agent:** the same generic one, with no contact address.
- **What was not done:** no provider API host was contacted, no profile or person page was opened, there was no endpoint probe, no cohort iD, hash, DOI or name appeared in any URL, no credentials were used, no cache was read, and nobody was contacted.

**Fetches that were blocked and left blocked:**
- `support.orcid.org` returned 403 and was not retried.
- Both DBLP FAQ hosts returned **202** with a "Making sure you're not a bot!" page, which was not bypassed.

**Log:** `06-fetch-log-2.tsv`. **Orchestrator verification:**
- all 23 saved pages match their logged SHA-256 (18 × 200, 2 × 202, 1 × 301, 1 × 403, 1 × 404);
- the controlling quotes below were found in the saved files;
- the pages stay outside Git, in the scratchpad `4i-docs-2/`.

## Q5: ORCID v3.0 works-summary schema (**DOCUMENTED SCHEMA FIELDS only; NOTHING OBSERVED**; no real payload exists)

**Sources:** the official `ORCID/orcid-model` repository (`src/main/resources/record_3.0/`):
- `work-3.0.xsd` (log 1), `activities-3.0.xsd` (2), `common_3.0/common-3.0.xsd` (3), `error-3.0.xsd` (4);
- the read samples `works-3.0.xml` (5), `error-3.0.xml` (6) and `record-full-3.0.json` (10, the only official JSON read sample; works are embedded under `activities-summary`);
- the `orcid-conversion-lib` README (9).

| Element | Documented XML fields | JSON key (from the official sample) |
|---|---|---|
| `works` container | `common:last-modified-date` (0..1), `group` (0..n), `path` attribute (the iD echo for `/works`; `orcid-identifier` exists only at the `/record` top level) | `last-modified-date.value` (an integer, epoch ms in the sample), `group[]`, `path` |
| `work-group` | `last-modified-date` (0..1), `common:external-ids` (required, may be empty), `work:work-summary` (0..n) | `group[].external-ids.external-id[]`, `group[].work-summary[]` |
| `external-id` | `external-id-type` (1), `external-id-value` (1), `external-id-normalized` (0..1; "flagged as transient i.e. populated by ORCID, not the source"), `external-id-normalized-error` (0..1), `external-id-url` (0..1), `external-id-relationship` (0..1; an unrestricted string in the 3.0 XSD) | `{value, transient:true}` for the normalized value; `url.value` |
| `work-summary` | elements `created-date`, `last-modified-date`, `source`, `title` (1), `external-ids` (0..1), `url`, `type` (1), `publication-date`, `journal-title`; attributes `put-code` ("present only when reading elements"), `visibility` (private, limited, public, registered-only), `display-index`, `path` ("/{orcid}/{activity-name}/{put-code}") | `put-code`, `visibility`, `path`, `display-index`, `title.title.value`, `external-ids.external-id[]`, `type`, `publication-date.{year,month,day}.value`, … Contributors appear only in the full `work`, **not** in `work-summary` |
| `source` | a choice `source-orcid` / `source-client-id`, then `source-name`; a choice `assertion-origin-orcid` / `assertion-origin-client-id`, then `assertion-origin-name`. "If missing, source is the same as assertion origin." `source-name` "could change over time"; the ids are more appropriate for matching | the unused choice branches appear as `null` in the sample |
| `error` (XML only) | `response-code` (required; "The HTTP response code that was also used in the response header"), `developer-message` (required), `user-message`, `error-code`, `more-info` | **no official JSON error sample: OPEN** |

**JSON naming:** there is no JSON schema. JSON key names are documented only by official samples.

**OPEN:**
- the standalone `/works` JSON top level;
- the JSON error-envelope keys;
- the `external-id-type` vocabulary (referenced at an API host, so not fetched);
- which Accept type the route serves (depends on Q1).

**Project interpretation, for a later design. Not decided here:**
- **(a) Match at work-summary level.** The anchor-DOI check must read **work-summary-level** `external-ids`, not only group-level ones. The official sample has a group with empty `external-ids` whose work carries a `part-of` DOI.
- **(b) Matching basis.** Raw value or the transient `external-id-normalized` is a D-9 policy choice.
- **(c) The interim `ERROR_ENVELOPE` rule needs revision.** The `ERROR_ENVELOPE` interim rule in `08` F-1 ("lacks the documented works-summary top-level keys") **may misclassify an empty works list**, because every top-level works key is optional in the XSD. A positive test on the documented `error` root (`response-code`, `developer-message`) is preferable. The JSON form is OPEN. **Flagged for the H-OR-5 package; no rule is changed here.**
- **(d) `FORBIDDEN_KEY` vocabulary.** Visibility values other than public are documented (private, limited, registered-only). The `/record`-only top-level keys (`orcid-identifier`, `preferences`, `history`, `person`, `activities-summary`) are documented in the JSON sample.
- **(e) Never tracked.** `source-name`, `assertion-origin-name` and `title` carry names or titles. This is consistent with the "never tracked" rule.

## Q7: Crossref `authenticated-orcid` and ORCID auto-update

**Sources:**
- "ORCID auto-update - Crossref", `https://www.crossref.org/community/orcid/` (log 11; "Last updated: 2017-January-13");
- "Contributors - Crossref", `…/documentation/schema-library/markup-guide-metadata-segments/contributors/` (log 14; "Last updated: 2026-July-01");
- "REST API - Crossref", `…/documentation/retrieve-metadata/rest-api/` (log 13);
- `https://www.crossref.org/schemas/crossref5.5.0.xsd` (log 19).

**Documented:**
- **The flag.** The deposit schema defines `<ORCID>` ("The ORCID iD for an author.") with the attribute `authenticated` (xsd:boolean, default "false"). **No definition of what "authenticated" certifies.**
- **Auto-update:** Crossref "can automatically update the associated ORCID record(s) upon publication (**with permission from the record holder(s)**)". The holder receives an ORCID notification asking to grant Crossref permission. Once it is granted, "Crossref will automatically update your record with any future publications that contain your ORCID ID".
- **Crossref adds iDs:** "In some cases we add these identifiers where they are missing in the original deposit."

**Project interpretation:**
- `authenticated` is a depositor-supplied flag.
- Auto-update is documented as depending on the iD being in the metadata and on the holder's permission, **not** on `authenticated="true"`.
- An ORCID work added by Crossref auto-update derives from the Crossref deposit. **For C6, a Crossref-sourced listing is provider-derived and not independent.**
- Crossref may add iDs absent from the member's deposit. This is informational for T1's independence.

**OPEN:**
- what "authenticated" certifies, and who verifies it;
- whether auto-update writes only authenticated iDs;
- that ORCID records Crossref as the work's `source-client-id` (implied, not stated);
- the REST JSON `authenticated-orcid` definition (on an API host, not fetched);
- the ORCID-side help article (403).

## Q8: how DBLP assigns the `orcid` attribute

**Documented:** nothing current.
- `dblp.org/faq/` and `dblp.uni-trier.de/faq/` returned a bot-check page (202) and were **not bypassed**.
- The reachable official XML documentation (`https://dblp.org/xml/docu/dblpxml.pdf`, log 23; "Version: June 18, 2009") predates DBLP's ORCID support and does not mention ORCID.

**OPEN:** the source of DBLP's ORCIDs, any verification, and author against editor use.

**Next step options (the human's):**
- a human browser read of the DBLP FAQ;
- or a later order authorizing DBLP's format definition file (`dblp.dtd`).

## Decisions that still depend on ORCID's answer

| Decision | Dependency |
|---|---|
| **D-6** | The host, path and media type stay OPEN until ORCID answers. The caps and limits can be approved independently |
| **D-7** | The `WRONG_MEDIA_TYPE`, `ERROR_ENVELOPE` and `ID_MISMATCH` checks depend on the Accept type (XML or JSON names). The JSON error envelope is undocumented, and the interim `ERROR_ENVELOPE` rule needs revision (Q5 (c)) |
| **D-5a** | ORCID's answer may settle whether the ToS §2 grant covers anonymous direct reads. Course use as non-commercial stays with the human or instructor |
| **D-5c, D-8** | Matter only if an execution happens. None can happen without a route |
| **D-9** | The wording is ready (`03`) but is applied only once a route exists. The DOI-matching basis (raw or normalized; work-summary level, per Q5 (a)) is an open policy choice |
| **D-10 and H-OR-5** | `next-slice-4i/09` item 1 refuses the execution package while Q1, Q2 or Q5 is OPEN. **Q1** is open pending ORCID. **Q2's** anonymous read-side codes for locked, deactivated and nonexistent iDs are open. **Q5's** XML names are documented, but the JSON error envelope and standalone `/works` JSON are open |
| **D-G2** | No closure is possible. **G2-W and G2-R stay OPEN** |

**Not dependent on ORCID:**
- D-1 to D-3 (decided);
- D-4, done except Q8 and the open Q7 points;
- **D-5b**, the human's or instructor's;
- **Q8**, which needs a human browser read or a later order.

**State:** no pilot, implementation, staging, commit, push or cleanup. HEAD is `aa91958`, 0 staged, and the 617 excluded files are untouched.
