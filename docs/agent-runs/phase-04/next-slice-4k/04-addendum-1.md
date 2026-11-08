# 4K addendum 1: corrections for review 01 (orchestrator; supersedes the cited parts of `01` and `02`)

`01` and `02` are kept unchanged as reviewed. Where this addendum and those records differ, **this addendum governs.** The numbers below are the review findings in `03`.

## A-1 (finding 1, HIGH): the pilot iDs and D-8

**The consequence, stated plainly.**
- HEAD already names both 4I pilot iDs with their anchor works and DOIs: slot A in T1, and slot B in T3-B (`next-slice-4i/03:86-90`).
- If the new batch includes them, any tracked per-iD or per-tier result for them would show the same thing D-8 withheld for 4I: whether each anchor DOI is listed (C5) and the source classes (C6).
- A tier with one member reports that member's result by construction.

**K-3e is replaced by three options:**

| Option | N | What happens |
|---|---|---|
| **(i) Exclude the two pilot iDs. Recommended** | **12**: T1 1, T2 1, T3 10 (of which T3-B 5) | D-8 is untouched. Tracked results cover only iDs that were never in the 4I batch |
| (ii) Include them, with their rows private | 14 | Their projection rows, claims and tier contributions stay outside Git. Tracked tables are computed over the other 12 and disclose the exclusion |
| (iii) Include them in Git | 14 | Requires the human's **explicit ruling** that D-8 does not cover a new batch's results for the same iDs, knowing that this de facto discloses what D-8 withheld for 4I |

**Single-member tiers.** Under (i), T1 and T2 each have 1 member. Their tier rows are per-iD results for those two **new-batch** iDs, and K-3c (A-2) governs whether those enter Git. Neither iD was in the 4I batch.
- The T1 member is the second T1 iD.
- The T2 member is the iD already CSV-looked-up in Phase 3I. It is not a pilot iD, because slot B came from T3-B under D-3 (`phase-4i/01`).

## A-2 (finding 2): raw iDs in Git

The 4I rule tracked no raw iD and no per-iD result (`next-slice-4i/03:115`; D-5b, `phase-4i/11:29`). **Tracking a raw iD next to that person's ORCID-retrieved listing data would reverse that rule.** "Already in HEAD" does not cover the new pairing.

**K-3c is revised:**

| Option | What is tracked |
|---|---|
| **(a) Hashed. Recommended** | The tracked projection and the normalized claims carry a versioned iD token, `orcid-sha256:<full SHA-256 of the normalized iD>`, never the raw iD. The J03 and J04 replay tests join on the same token, computed from the DBLP, Crossref and OpenAlex assertions in the tracked samples. Any raw-iD echo test is test-local and computes the token at run time. Per-iD results then appear in Git only as token-keyed rows |
| (b) Raw | Raw iDs in the tracked projection and the claims. **An explicit reversal** of the 4I rule for the new batch |

Under either option, the private raw bodies follow the D-5c-style period and the notice trigger.

## A-3 (finding 3): what is already documented, and the narrowed reads

**Retained, Git-safe documentation evidence exists.** It was read from official sources in 4I and never observed:
- **`phase-4i/03` §Q1-Q6:**
  - base `https://pub.orcid.org/v3.0`, path `/v3.0/[ORCID]/works`;
  - the documented read uses a `/read-public` token;
  - Q2: 301 for a deprecated iD and 409 for a locked one;
  - Q3: anonymous 12 req/s, burst 40, 25,000 reads a day;
  - Q4: the terms;
  - Q6: privacy.
- **`phase-4i/06` §Q5,** from the official `orcid-model` repository:
  - the XSD element names for the `works` container, `work-group`, `external-id`, `work-summary` and `source`;
  - the JSON keys from the official `record-full-3.0.json` sample;
  - the source and assertion-origin choice: "If missing, source is the same as assertion origin";
  - the visibility values;
  - the interpretation that matching is at work-summary level.

**`01` §3.2's statement that "the exact field names are not in retained evidence" is withdrawn.** The **documented** names in `phase-4i/06` are the specification source. The JSON shape the 4I pilot **observed** was deleted in I6 and is not used.

**K-3f and 4K-A are narrowed to the residuals those records list as OPEN:**
- the standalone `/works` JSON top level;
- the JSON error-envelope keys;
- the `external-id-type` vocabulary;
- the status codes for deactivated and nonexistent iDs;
- the Accept type actually served for JSON;
- the Q4 reading of anonymous direct reads.

Q7 (Crossref `authenticated-orcid`) and Q8 (DBLP `orcid`) stay OPEN. They are not needed for the shortest path.

## A-4 (finding 4): the replayable projection rule, `orcid-anchor-projection-v1`

These rules replace `01` §3.7 item 2:
1. **What is kept.**
   - Keep every work group, and every work summary within it, in which **any** external ID, at group or summary level and **whatever its relationship**, has a normalized DOI equal to one of the anchor DOIs.
   - Keep the full key structure the official schema requires for those elements, so that the projection stays schema-shaped.
2. **Redaction.**
   - Every value that may not be tracked is replaced by a **versioned redaction token**:
     - non-anchor DOIs;
     - titles;
     - `source-name` and `assertion-origin-name`;
     - URLs;
     - put-codes;
     - the iD under A-2 (a);
     - another person's `source-orcid` or `assertion-origin-orcid`.
   - Each token is `REDACTED-v1:<kind>:<first 16 hex of SHA-256 of the value>`. That **keeps distinct values distinct**, so CONFLICT (two distinct `self` DOIs) and de-duplication replay exactly.
   - A required element is never dropped.
3. **Relationships.** The relationship strings are kept verbatim: `self`, `part-of` and the rest. A replay test can then show that only `self` counts (D-9 rule 2), and a normalizer that counted `part-of` would fail.
4. **Timestamps.** `last-modified-date` and `created-date` are truncated to the UTC date. `lastModified` is dropped from `orcid-work-claim-v1` because the replay does not need it.
5. **Non-anchor groups** are represented only by a per-record count, as before.
6. **The sidecar** records:
   - the rule version;
   - the private body SHA-256;
   - the order;
   - the UTC retrieval date;
   - the token salt policy. The tokens are unsalted, so that the replay is deterministic. Short-hash collision risk is accepted at this size and checked at generation.

## A-5 (finding 5): the source vocabulary

`sourceClass` is replaced by two fields that reuse the 4I vocabulary (`phase-4i/11`, OC-4 and the OC-5 replacement):
- **`sourceKind`:** `CLIENT`, `HOLDER_OWN_ID`, `OTHER_ORCID_ID` or `ABSENT`;
- **`assertionOriginKind`:** the same four, with `IMPLIED` for a missing assertion origin, taken from the source by the XSD rule.

**No values are tracked.** No client ID, no name, and **never another person's iD.**

## A-6 (finding 6): N-1 precision

These supersede the cited lines of `02` §2:
- **(a) The 64 MiB claim, corrected.** The Spark reader does **not** enforce the 64 MiB rule; `MaxListedExportBytes` is Hadoop-only. After 4K-0, memory per file is bounded by that file's **manifest-listed** `bytes` + 1. The manifest is unsigned (H-C (7)), so a forged manifest can list large sizes. F-6 stays OPEN for that reason.
- **(b) Overflow.** The allowance is computed with saturation: `if (bytes == Long.MaxValue) Long.MaxValue else bytes + 1`. A test covers a manifest that lists `Long.MaxValue`: the bound must not wrap, and the result must follow the existing stage order.
- **(c) A path with no expected entry** (`expected.get(rel)` is `None`, through the `relativePath` fallback at :495). Its allowance is **0**: nothing is read, and the emitted `FileDigest` cannot match, so the existing refusal follows in stage order. A test covers it. Stage 2 already refuses an unlisted file, so the code of any refusal must stay the same.
- **(d) Added acceptance checks** for `02` §2.3:
  - **Same-size tamper:** a file of the listed size with different bytes. Today it emits rows; after 4K-0 it emits **no row** and gives `FILE_DIGEST_MISMATCH`.
  - **The wrapper** bounds `read()`, `read(byte[])` and `read(byte[], off, len)`. It refuses `skip`, `mark` and `reset`, as `DigestingStream` does (:521-522).
  - **"Decoded"** means codec decoding into a row. `framedLines` may still frame and UTF-8-decode at most `bytes` + 1 bytes before the digest is compared.

## A-7 (finding 7): a fuller replacement comparison

**Semantic Scholar** (`phase-3a/03:221-233`, :358):
- Unauthenticated API access exists, with a shared limit.
- Keyless sample files exist.
- It would also serve N3 (abstracts, venues) and N4 (arXiv IDs).
- **Its blockers:**
  - the key needed for bulk dataset files (a human account step, with the key held only as a secret);
  - the **unreviewed "CC BY-NC" reference** in the API license.

**OpenCitations:** Phase 3A noted that it "adds no core value for coauthorship" (`phase-3a/05:99`). It adds citation-neighbourhood evidence only.

**The pick of OpenCitations as the feasible replacement stands,** because its CC0 dedication is VERIFIED and it needs no key. Its analytical value for the collaboration questions is the lower of the two.

## A-8 (finding 8): what N supersedes, and the reuse wording

K-3a, if chosen, **supersedes** for the new batch:
- the DEC-3 scoped choice of "at most two checksum-valid iDs" (`datasets/dataset-manifest.yaml:58`);
- the H-OR-1 ceiling of N ≤ 2;
- the D-6 cumulative cap of 2 MiB (`next-slice-4i/03:131`), which becomes N × 1 MiB;
- the `orcid-works-pilot` batch kind, which becomes a new batch kind for the normalizer batch.

**The I3-pinned scripts are starting points, not reused as-is.** They need dataset-engineer changes (N, the batch kind, the projection tool) and a new code-reviewer review. This replaces `01` §4's "reuses" wording.

## A-9 (finding 9): precision corrections to `01` §3.1 and §3.6

- **D10** is "S1 ∪ S2 accepted works with **at least one** valid DOI: 29". The 4I eligibility rule then excludes works with zero DOIs or with two or more (`next-slice-4i/02:85`).
- **The pinned inputs are four samples plus one provenance file:**
  - S1;
  - S2;
  - the 4G Crossref cohort and its provenance file;
  - the OpenAlex pilot sample.

  These are the five pinned files of `next-slice-4i/03` §3 rule 1.
- **T3** is "DBLP-only **on a J1 work**" (`next-slice-4i/02:91`).
- **The coverage units** are (token, anchor DOI) pairs. "DBLP works with at least one eligible iD" is reported alongside "k of 29".

## A-10 (finding 10): the recommendation wording

`01` §5's phrase "supplies the strongest identity evidence the portfolio lacks" is replaced by: "keeps the course's recommended portfolio, whose rationale is that ORCID 'provides strong identity evidence where public identifiers are available' (README :451). **This route itself yields only work-level listing claims, with no identity claim** (D-9 rule 6)."

## A-11 (finding 11): Scala variants for Track B

| Stage | Scala variant |
|---|---|
| 4K-B (`orcid-work-claim-v1`) | shared `modules/core`, compiled for both `core` (Scala 3) and `core212` (Scala 2.12) |
| 4K-E (J02 `orcid` normalizer, J03 and J04 integration) | **Scala 3 `hadoop`**, consuming `core`, never `core212` |
| Spark | no Track B Spark work |

## The decision text, revised (replaces `01` §6, DEC-3 block)

> **DEC-3 (K-3).** I decide DEC-3 for a bounded ORCID works batch:
> - **K-3a (route and size):** the anonymous ORCID v3.0 public works-summary route, under an extension of D-5a, for the cohort chosen in K-3e. It supersedes, for this batch, the DEC-3 "at most two iDs" scoped choice, the H-OR-1 ceiling, the D-6 2 MiB cap (it becomes N × 1 MiB) and the pilot batch kind. A 401 or 403 stops the batch. The registered `/read-public` route then needs my separate decision.
> - **K-3b (processing purpose):** D-5b is extended to J02 normalization into `orcid-work-claim-v1` and exact-DOI integration through J03 and J04. No identity claim.
> - **K-3c (retention and Git):**
>   - The raw bodies stay private until [date] or slice acceptance, whichever is earlier, with the notice trigger.
>   - Tracked: the `orcid-anchor-projection-v1` replay fixture, the normalized anchor claims and the coverage tables, keyed by **(a) hashed iD tokens** [or (b) raw iDs, as an explicit reversal of the 4I no-raw-iD rule].
>   - D-8 continues to govern the 4I batch.
> - **K-3d (endpoints):** works summary only. G2-R stays OPEN, and affiliations are out of scope.
> - **K-3e (pilot iDs):** **(i) exclude them, N = 12** [or (ii) include them with their rows private, N = 14; or (iii) include them in Git, which needs my explicit ruling that D-8 does not cover the new batch's results for those iDs].
> - **K-3f (official reads):** read only the residuals in `04` A-3, verbatim with URL, date and reader. Agent network access needs my explicit authorization.

The OpenCitations alternative text in `01` §6 is unchanged.
