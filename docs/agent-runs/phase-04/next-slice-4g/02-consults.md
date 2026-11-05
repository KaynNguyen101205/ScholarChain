# 4G planning: consult results (orchestrator summary; the full text is in each agent's hand-back)

All four consults were read-only. No write, no sbt, no network, no `datasets/cache/**` read. One deviation was disclosed: C-T's mistaken `grep -r` walked the ignored `modules/hadoop/target/`, reading no cache content and writing nothing. C-DS wrote two DOI lists to the session scratchpad, which is outside the repository.

## C-DS: dataset-engineer

**The Crossref evidence:**
- **1 real record:** DOI 10.1145/3489517.3530546, a `proceedings-article`, 15 select-limited keys, 7 authors with given, family, sequence, affiliation name and role (`schemas/crossref.md:46-48`).
- **Absent from it:** ORCID, ROR, ISSN and ISBN (requested but not returned). References, funders, licenses and the abstract were never requested and are refused.
- **The capture:** 1 of 5 DOIs answered. seq 7 got HTTP 429, and seqs 8-10 were skipped after the provider stopped. The observed rate limit was 1 request per 1 s. The batch is CONSUMED.
- **The synthetic fixture** is `NOT_UPSTREAM_SHAPE` and "must not be used to test a Crossref parser" (`fixtures.meta.yaml:57,60`).

**Manifest:** 27 readiness blockers (s6-2 validator output).

| Kind | Count |
|---|---|
| Shared | 4 |
| License question (contact address) | 1 |
| Source-level fields | 3 |
| bulk_extract | 8 |
| live_api | 11 |

- 14 are human decisions, 12 are dataset work, and 1 is infra plus human.
- Several statements are **stale**, for example the cohort text "dump has not been parsed" and the endpoint marked UNVERIFIED although it was observed returning 200.

**Routes:**
- REST by DOI, the pilot's template, which Crossref recommends for small needs;
- the 208 GB public data file, by torrent or Requester-Pays AWS. Not proposed.

**License:** the metadata is reusable except abstracts. The SPDX field is NOASSERTION.

**Polite pool:** it needs a contact address. **No address may be used or inferred without explicit human approval.**

**Proposed bounded acquisition:**
- **Cohort:** 33 DOIs, the distinct `<ee>` DOIs in the tracked `dblp-raw` subset (29) and `dblp-real` (5), minus the one already answered.
- **Caps:**
  - at most 33 GETs, 0 retries, concurrency 1, at least 5 s between request starts;
  - 256 KiB per body, 1 MiB if `reference` is selected; 4 MiB cumulative;
  - timeouts 15 s connect, 30 s read;
  - **stop the provider on the first 429, 403 or 5xx**, or on any forbidden key;
  - keep NO_MATCH and 404 outcomes as evidence.
- **Outputs:**
  - the raw bodies, batch record and requests in the ignored cache;
  - a tracked, minimized JSONL split into parts of at most 64 KiB, within the 512 KiB total sample limit;
  - a sidecar saying "not representative, not linkage".
- **Script:** a new Crossref-only capture script and policy are needed. The pilot script hardcodes its input and `MAX_DOIS=10`.

**Readiness:** keep the flags unchanged in the acquisition slice. A capture batch clears no readiness blocker. Stale-fact corrections need a separate human-ordered manifest change.

**ORCID:**
- **DEC-3 is PENDING.** The scoped option is a small anonymous public-API pilot of public works metadata for at most 2 checksum-valid iDs found in the DBLP, OpenAlex or Crossref data; the annual file is excluded. The blocker is that the anonymous endpoint and its terms are not confirmed from an official page.
- **G2** (the record and works shape) is OPEN and follows DEC-3.
- **Tracked artifacts:**
  - one 63-byte CSV lookup;
  - a synthetic fixture that is forbidden for parser tests;
  - `schemas/orcid.md`, with field names UNVERIFIED;
  - 19 unique OpenAlex-asserted iDs;
  - 39 DBLP `orcid` attribute strings.
- **Nothing that addresses G2** can be implemented without acquisition.

**Decisions:** H-CR-1 to H-CR-8 and H-OR-1 to H-OR-5, in `04` §5.

## C-D: domain-engineer (`core` Scala 3 and `core212` Scala 2.12, shared source)

**Already in core:**
- `SourceType.Crossref` (wire `CROSSREF`, namespace `crossref`) exists, and `StableIds.workId(Crossref, id)` works.
- source-identifier-assertion-v1 and source-association-v1 are source-neutral. Their namespaces `doi`, `orcid` and `ror` exist; there is no `issn` or `isbn`.
- J03/J04 contracts accept any dataset source. **The 4E candidate rule P1 allows only DBLP with OpenAlex**, so Crossref cannot enter J05/J06 without a new candidate schema version.

**Field preservation under current contracts:**

| Status | Fields |
|---|---|
| Preserved | DOI (work `doi` plus an SIA), ORCID (raw SIA; normalized only for `https://orcid.org/` or a bare iD), affiliation names (`affiliationsRaw`, `institution-v1`), ROR (raw), container-title (venue by name), `type` (`recordType`), year |
| Partly | `title` (an array: a selection rule is needed), ISSN (`Venue.externalIds` only) |
| Not preserved | given, family and `sequence` (`author-mention-v1` has one `rawName`), the full dates, references, funders, licenses |
| Pointer only | abstract (`abstractTextRef`; no storage contract) |
| Mapping decision | subject, as a topic |

**Minimal additive proposals:**
- A1: `StableIds.crossrefWorkId`, using the normalized DOI.
- A2: a frozen `crossref-author-name-v1` rule for `rawName`, which fixes every mention ID.
- A3: no new namespace in 4G.
- A4: the ORCID form is decided on acquired evidence; widening it means a new schema version.
- A5: no core config change.

Contract break: none. **A1 and A2 must not be frozen from the one record.**

**Decisions:** D-C1 to D-C5, in `04` §5.

## C-H: hadoop-engineer (Scala 3 against core)

**J02 is OpenAlex-only in three places:**
- the driver refuses with `UNSUPPORTED_SOURCE` (SourcePipeline.scala:208-219);
- `openSource` refuses with `WRONG_SOURCE`;
- `openSourceEvidence` hardcodes OpenAlex.

The mapper, the policy label, the limits and the counter group are OpenAlex-specific.
- **Reusable:** framing, gzip, the bundle, the reducer rules, `source-reject-v1`, the publication protocol, G1-G10 and C1-C5.
- **New:**
  - a `CrossrefWorkAssembler` with its own rules and `crossref-slice-v1`;
  - source dispatch;
  - a `ScholarChainCrossref` counter group, within 64, and a tally catalog, within 128;
  - `openSource` accepting {OPENALEX, CROSSREF}.

**Downstream:**
- A second source in J03/J04 needs a new role, and `identifier-run-completion-v1` allows "one or two" upstreams.
- J05/J06 have a two-sided D×O model, so adding a source needs ER and domain redesign.
- **Minimal 4G:** a standalone Crossref J02 run, with J03-J06 unchanged, and tests proving that an identifier or candidate run bound to it is REFUSED `UPSTREAM_REFUSED` (the R-3c pattern).

**Evidence class:**
- `REAL_API_SAMPLE` fits.
- **Hazard:** the SOURCE_NORMALIZE downstream set is `SourceEvidenceClass.values` (IdentifierPublication.scala:95). Pin it to the explicit existing set before adding any class.

**Validation on tracked inputs:**
- protocol, rejects, bounds and C1-C5 on spec-built SYNTHETIC lines;
- one REAL_API_SAMPLE smoke run on the single record, which shows the run executes and nothing about field coverage.

**Preservation:**
- every OpenAlex, DBLP, identifier and candidate run is **byte-identical, or multiset-equal as in `phase-4f/56` §2**, against the 4F baselines;
- no label difference is expected.

**Tests to re-target:**
- SourceFinalizationSpec:123-128 and SourceGateSpec:87-92 use CROSSREF as the "unsupported" example. Re-target them to, for example, OPENCITATIONS.
- test-engineer's SourceLineAdversarialSpec:223-233 likewise.

**REAL_RAW_EXTRACT widening** is planning only, and a separate decision:
- it needs a reversal of `56` §3, one set change, an evidence-class mapping decision and inverted refusal tests;
- **it is probably on the critical path of the 100,000-work run.** It is not part of a Crossref slice.

## C-T: test-engineer

**Expected values:**
- A new stand-alone `expected_crossref_demo.py`. The 4C tool hardcodes OPENALEX and must not be reused.
- What the one record can give: INPUT 1, 1 work, 7 mentions, 1 DOI assertion, 0 ORCID, ROR and ISSN.
- **Values the record cannot settle:**
  - the form of `sourceRecordId`, because the DOI has no letters;
  - the title rule;
  - the year source, because all three dates give 2022;
  - `rawName`;
  - position versus `sequence`;
  - the venue.

**Adversarial matrix** of spec-built synthetic lines:
- DOI forms and case collisions;
- title arrays;
- author shapes, including organization `name`, missing `sequence` and two `first`s;
- ORCID http, https and bare forms, and `authenticated-orcid`;
- affiliation and ROR;
- dates;
- ISSN and ISBN;
- forbidden keys with a sentinel that must appear in no output;
- Unicode (NFC and NFD, astral, a lone surrogate, duplicate keys);
- the inherited framing suite under CROSSREF;
- mislabelled lines;
- the source gate;
- catalog budgets;
- provenance.

**Contract vectors:** a new `crossref-source-vectors.independent.json`, covering work and mention IDs, SIA and SAS preimages with CROSSREF, the WORK-subject check, and any new namespace. **contractTests covers `core` only.**

**Must not claim:**
- field coverage beyond 15 keys on one record;
- ORCID, ROR, ISSN or abstract handling on real data;
- Unicode, year or case correctness;
- representativeness or yield;
- identity from the three-way DOI agreement;
- anything from the synthetic fixture;
- closing N2 from a one-record demo.

**Acceptance after acquisition** should be stated as **observed field-presence counts**.
