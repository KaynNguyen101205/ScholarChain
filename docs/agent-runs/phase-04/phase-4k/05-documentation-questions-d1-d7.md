# D1-D7: reconciling the remaining ORCID documentation questions (orchestrator; read-only; `03` item 5)

**Evidence used:** only Git-safe records already in HEAD:
- `phase-4i/03` (the Q1-Q6 documentation reads, accessed 2026-11-05 UTC);
- `phase-4i/06` (the Q5 schema from the official `orcid-model` repository, plus the Q7 and Q8 reads);
- `datasets/dataset-manifest.yaml` (`works_pilot.route_selection`);
- the 4K plan records.

**Evidence not used:**
- The 4I documentation pages themselves. They were kept in a scratchpad outside Git (`phase-4i/06` intro) and are not part of the repository. No such copy was opened.
- **Anything observed in the 4I pilot run.** That material was private, withheld by D-8 and deleted in I6. It was not used, reconstructed or inferred from.
- No fetch was made.

**Classes of evidence:**
- **Documented:** read from an official source and recorded verbatim or summarized in a 4I record.
- **Observed:** none usable. Pilot observations were deleted.

| # | Question | Source already held | Documented | Unresolved | Steps that depend on it |
|---|---|---|---|---|---|
| D1 | Top-level shape of the standalone `/works` JSON | `phase-4i/06` §Q5: the `works` XSD container; the only official JSON read sample, `record-full-3.0.json`, with works under `activities-summary` | XML: the `works` container holds `last-modified-date` (0..1), `group` (0..n) and a `path` attribute (the iD echo). JSON keys come from the `/record` sample only: `last-modified-date.value` (an integer, epoch ms), `group[]` and `path` | Whether the standalone `/works` JSON top level uses the same keys as the embedded `activities-summary.works` object. ORCID has no JSON schema; JSON names are documented only by samples | **The capture's body and shape checks** (the `ID_MISMATCH` echo check reads `path`) and the **projection tool's input parser**. The J02 field *semantics* do not depend on it. The contract (4K-B) does not; only the parser does. Tests use SYNTHETIC bodies built on the `/record` sample's keys, labelled as such |
| D2 | JSON error-envelope keys | `phase-4i/06` §Q5: `error-3.0.xsd` and the `error-3.0.xml` sample | XML `error`: `response-code` (required), `developer-message` (required), `user-message`, `error-code` and `more-info` | **No official JSON error sample.** Q5 (c) also notes that the interim `ERROR_ENVELOPE` rule ("lacks the documented works top-level keys") may misclassify an empty works list, because every top-level works key is optional | **The capture's `ERROR_ENVELOPE` stop classification.** Not the contract or the projection, because error bodies are not projected |
| D3 | The `external-id-type` vocabulary | `phase-4i/06` §Q5: `external-id-type` (1) is required; the vocabulary is "referenced at an API host, so not fetched" | The element exists and is required. The relationship values `self`, `part-of`, `version-of` and `funded-by` are documented (`phase-4i/03` Q5). The relationship is an unrestricted string in the 3.0 XSD | **The value list,** and the full vocabulary. The DOI spelling `doi` is supported by the tracked ER policy OC-3 (`modules/entity-resolution/policy/orcid-works-listing-v1.md:324`: "The official sample uses lower case"; exact code-point comparison, human-decided under D-9), so only the rest of the vocabulary is OPEN | **The contract's `externalIdTypes` field** is isolated as a bounded string, not a closed vocabulary (4K-B, under the domain-engineer order). **J02's DOI selection** needs the exact DOI type string. That is a J02 dependency, isolated until read |
| D4 | Status for **deactivated** and **nonexistent** iDs | `phase-4i/03` Q2 (api_errors.md; Privacy §9; v3.0 Guide) | Deactivation keeps the iD "marked as deactivated and with no personal data attached" (Privacy §9). 301 means deprecated. 406 means a wrong Accept type; 401 an invalid token | The API's response for deactivated and nonexistent iDs. The documented "200 even if the user does not exist" concerns the orcid.org web URI, not the API. Also whether 404 or 410 is used | **The capture's stop rules.** All non-200 statuses already stop the batch, so the safety outcome does not depend on D4. **Outcome classification and reporting** (`NOT_RETRIEVED(reason)`) does. A 200 with an empty or deactivated record would be a **silent** case, and the projection must not treat it as "no works listed" without D4 |
| D5 | Read-side status and envelope for a **locked** record | `phase-4i/03` Q2 | 409 means a locked record, "hidden from public view" (api_errors.md) | **The read-side status for a locked record** is listed as unresolved in `phase-4i/03` Q2: whether a public read returns 409, a 200 with a reduced body, or something else | The same as D4: stop or classification. A 200-with-reduced-body case would reach the projection, so the backstops are the capture's forbidden-key and visibility stops (`orcid_works_body`, a capture-side check) and the projection's refusal of non-public visibility. The projection does not refuse undocumented keys; it drops and counts them |
| D6 | The Accept type actually served for JSON | `phase-4i/03` Q1; the manifest `works_pilot.route_selection` | The v3.0 examples use `Accept: application/vnd.orcid+xml`. api_errors.md 406 says "It should be either 'Accept: application/xml' or 'Accept: application/json'". The human's 4I route selection specified `Accept: application/vnd.orcid+json` (manifest) | Which JSON media type the anonymous route serves, and what `Content-Type` it returns. What the 4I pilot saw is private and deleted, and is **not** evidence here | **The capture's request header and its `WRONG_MEDIA_TYPE` stop.** The 4K DRAFT order must name the header as an OPEN item, or carry the 4I human selection explicitly as a human choice, not as documented fact |
| D7 | Whether anonymous direct reads are within the documented terms (the Q4 reading) | `phase-4i/03` Q4 (Public APIs ToS of 23 Oct 2024; Terms of Use of 14 Oct 2026), and D-5a | Anonymous use is within the ToS scope (§1 names the Anonymous API). ToS §2's grant lists token-based retrieval and search. Terms of Use §3 covers access and storage of Public data. The documented read uses a `/read-public` token | Whether those terms together cover **anonymous direct per-iD reads.** That is a human reading. D-5a accepted the scoped anonymous route "for this non-revenue course pilot", with official support unconfirmed. **K-3a extends D-5a to the 4K batch** (`phase-4k/01`) | **Issuing the batch.** The human's K-3a decision already takes the D-5a basis for 4K. No new documentation is strictly required for D7 unless the human wants confirmation before issuing |

## Which steps are blocked

**Not blocked by any of D1-D7** (offline, authorized now in `03`):
- the 4K-B contract, with D3 isolated;
- the cohort recomputation;
- the DRAFT order, with D1, D2 and D4-D6 listed as OPEN items;
- the capture refusal logic;
- the projection rule;
- tests on SYNTHETIC bodies.

**Blocked until D1-D6 are documented, or until the human rules to proceed without them, as 4I's D-10 ratification did:**
- issuing the batch;
- freezing the capture's media-type, envelope and stop classification;
- the J02 parser's DOI-type string (D3);
- the projection parser's top-level keys (D1).

**The 4I precedent.** `next-slice-4i/09` item 1 refused an execution package while Q1, Q2 or Q5 was OPEN. The human then ratified the pilot (D-10) under D-5a with those items still unconfirmed. **For 4K, the next order must state whether the same applies.**

**Q7** (Crossref `authenticated-orcid`) and **Q8** (DBLP's `orcid` attribute) stay OPEN. They are not needed for the 4K batch.

## The narrowed reads for K-3f, when authorized

1. The ORCID API: the standalone `/v3.0/{iD}/works` JSON sample, or the API reference for it (D1).
2. The JSON error response format (D2).
3. The `external-id-type` vocabulary page (D3).
4. The API responses for deactivated, nonexistent and locked iDs (D4, D5).
5. The JSON media type served by the public API (D6).
6. Optionally, a human or ORCID confirmation of anonymous direct reads (D7).

Each read should be recorded verbatim, with the URL, the access date and the reader.

## Correction after the 4K package review (finding 6)

The D3 row now cites the tracked OC-3 evidence for the `doi` spelling. The D5 row now names the capture-side forbidden-key stop as the backstop: the projection drops undocumented keys and does not refuse them. No dependency assignment changes.
