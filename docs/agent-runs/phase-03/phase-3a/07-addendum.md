# Phase 3A addendum: corrections and minimal 3B proposal

**Phase 3 remains incomplete.** The original Phase 3A report stands unchanged as historical output, and this addendum supersedes the items listed in section 1. Implementation, payload or API-data retrieval, `sbt`, commits and AWS or Terraform operations were all NOT PERFORMED. The repository is unchanged at `c7270331d0036144fdc1c041a2ad003277799d5d`, clean.

**Breach of this order:** "do not create files" was not fully met, though nothing in the repository changed.
- WebFetch automatically saved two official DBLP documentation PDFs under `~/.claude/projects/-home-namkhanh-ScholarChain/13136fe0-a9f5-4040-a2f7-24fa83b9e203/tool-results/`.
- I then created three files to read them:
  - `/tmp/claude-1000/-home-namkhanh-ScholarChain/13136fe0-a9f5-4040-a2f7-24fa83b9e203/scratchpad/pdfx.py`
  - `/tmp/claude-1000/-home-namkhanh-ScholarChain/13136fe0-a9f5-4040-a2f7-24fa83b9e203/scratchpad/pdfx-req.txt`
  - `/tmp/claude-1000/-home-namkhanh-ScholarChain/13136fe0-a9f5-4040-a2f7-24fa83b9e203/scratchpad/pdfx-xml.txt`
- They hold documentation only, and I left them in place rather than make another change.

Sections 2–7 are orchestrator proposals. The subagents did not review them, and no technical proposal here is accepted.

## 1. Corrections to the original report

| # | Original statement | Correction |
|---|---|---|
| C1 | DBLP: "no partial, standards-based subset" | **Wrong.** Official bounded XML routes exist, and a pinned gzip stream can be stopped early. What holds is that a hash or year subset of the dump needs a full read |
| C2 | "Pin" table gave OpenAlex, Crossref and ORCID versions beside REST routes | **Misleading.** API records don't belong to those releases. See section 2 |
| C3 | ORCID: "0 real, synthetic only" | **Insufficient.** It holds only for repository redistribution. Real ORCID records must still enter the pipeline, because the spec requires real linked datasets (spec:2846) |
| C4 | ORCID license presented as one position | **Conflated.** CC0 applies to the Public Data File. The API has separate terms. See section 4 |
| C5 | Count bound at 2^53 | **Withdrawn.** See section 5 |
| C6 | Run ID as content hash plus label | **Withdrawn.** It merged two concepts. See section 5 |
| C7 | Encoder spike in 3B | **Withdrawn for now.** The spec doesn't require typed encoders. See section 5 |
| C8 | "Safe to adopt" JSON rules | **Downgraded to proposals** until tested |
| C9 | Config files are an ownership gap | **Withdrawn.** `docs/agents.md:15` and `:41` already cover `modules/core/**` |
| C10 | Five ownership overlaps, restart in 3B | **Reduced to one wording question,** not needed for 3B. See section 6 |
| C11 | Decision 6 asked for formula acceptance | **Withdrawn.** Formulas stay open |
| C12 | `domain-engineer`: spec directory "is not a git repository" | **False.** It is clean at a139f4a. Appendix A keeps the original text |
| C13 | Keyless OpenAlex budget, T2 and T3 route via list calls | **Refined.** $0.10/day is inferred. Single GETs are listed as free, but the API excludes XPAC works by default and differs from the snapshot in some fields |

## 2. Snapshot and API provenance

| Source | Bulk extraction (identified snapshot) | Live API capture | Release metadata only |
|---|---|---|---|
| **DBLP** | Records from `dblp-2026-10-03.xml.gz` | Not planned | DOI, MD5, ETag, size |
| **OpenAlex** | Records read from the 2026-10-14 bucket contents, until replaced | REST responses. "The API updates continuously" and excludes XPAC by default | Manifest date, ETag, counts. **Works have no release field** |
| **Crossref** | Records from the 2026 annual file, covering part of March 2026 | REST responses. Items "can be reindexed" during a search | Torrent DOI, 208 GB, ~180M records |
| **ORCID** | Members of `ORCID_2026_10_*.tar.gz`, snapshot 2026-10-13 | API responses, governed by the service terms | Figshare DOI, per-file MD5 |

**Rule:** a record may carry a release identifier only if it was extracted from that release. An API record uses a capture identifier instead, and it must not sit under a `snapshot=<release>` partition.

**Minimum API capture fields (proposal):**

| Group | Fields |
|---|---|
| Mode | `acquisitionMode = LIVE_API`, `sourceType`, `captureBatchId` |
| Request | `endpointTemplate`, canonical sorted `requestParams`, `apiVersion`, with credentials and contact addresses redacted |
| Time | `retrievedAt` (UTC), excluded from all stable IDs |
| Response | `httpStatus`, `etag` and `lastModified` when present, `rawBodySha256`, `rawBodyByteLength`, `rawObjectUri` |
| Source version | `sourceUpdatedAt` (OpenAlex `updated_date`; Crossref and ORCID equivalents are UNVERIFIED until their schemas are read) |
| Code | `retrievalScriptCommit`, `normalizerVersion` |

Bulk records instead carry `acquisitionMode = BULK_EXTRACT`, `releaseId`, `fileUri`, `fileSha256`, and `recordLocator` (a DBLP key or tar member path).

A `captureBatchId` points to an immutable batch manifest listing every request. `Provenance.sources` in Appendix A therefore needs a mode-aware reference, not just `snapshot`.

## 3. DBLP acquisition

| Route | Source status | Record structure | Reproducibility | Bias | Good for dump-parser tests? |
|---|---|---|---|---|---|
| **Full pinned dump** | Observed | Full file, DTD, symbolic entities | Strong: DOI and checksum | None at source | **Yes** |
| **Pinned prefix** (stream, stop at a byte cap) | Proposal, untested | Same as the dump, last record discarded | Strong: same release and byte cap | File-order bias; order unverified | **Yes**, for syntax. Not for statistics |
| **Per-record XML** | Official 2009 manual | Same element shape, wrapped in `<dblp>`, but "does not refer to an DTD" and uses numeric entities only | Weak: live | Needs known keys | **No**: no DTD, symbolic entities or multi-record boundaries |
| **Search API XML** | Third-party descriptions only; official FAQ blocked | Search-hit structure, per those descriptions | Weak: live | Ranking bias, result caps | **No** |
| **Person or author lists** | Official 2009 manual | Answer format, with a 1,000-hit limit for author search | Weak: live | Snowball bias toward connected authors | **No** |

Current URL forms for these routes are UNVERIFIED. The manual dates from 2009, and Anubis blocks the current FAQ. A [search snippet of the DBLP FAQ](https://dblp1.uni-trier.de/faq/1474706.html) reports HTTP 429 with Retry-After and one to two seconds between requests, and it recommends the dump for heavy use. I couldn't open that page, so this also stays UNVERIFIED.

**Recommendation: keep the full pinned dump as the primary route.** It is the only route that exercises the real parser and gives whole-population statistics. The spec also needs at least 100,000 works and record-boundary handling. The manual says keys "are not changed if we correct misspelled author names or year information", which supports DBLP keys as work IDs, but that is a 2009 statement.

**Separate resource limits (proposal for a later work order, not authorized):**

| Quantity | Limit |
|---|---|
| Network bytes | Exactly 1,107,081,001 (dump), plus the MD5 sidecar and 13,134 (DTD). Three GETs, one resume at most |
| Abort conditions | Content-Length or ETag mismatch, MD5 mismatch, any redirect to an unlisted host |
| Retained compressed cache | One copy, outside version control |
| Decompressed disk | **0 by default**, stream only. If materialized, abort above 10 GiB. True size is UNVERIFIED. The 2009 ratio (532 MB to 93 MB) would suggest about 6.3 GB, but that is illustrative only |
| Sample output | Repository ≤2.5 MiB; private ≤50 MiB |
| Memory | Streaming parser, 1 GiB cap. No DOM |
| Requests | No API calls and no mirror fallback |
| Parser safety | Local DTD only, no external entity fetching. The entity expansion limit must be raised for Java (manual); the exact JDK 17 property is UNVERIFIED |

The subagent's guard blocks writes outside the project, so a cache needs either a `.gitignore` entry from `build-engineer` or a human-run script.

## 4. ORCID plan

**Terms, kept separate:**

| Item | Public Data File | Public or Anonymous API |
|---|---|---|
| Governing text | [Use policy](https://info.orcid.org/public-data-file-use-policy/) | [Terms of service](https://info.orcid.org/public-client-terms-of-service/) |
| Grant | CC0, with no conditions on access or use | "limited license to use any Registry data marked 'public' subject to these Terms" |
| Observed limits | Individuals' privacy and publicity rights survive; attribution and link-back requested; marks excluded | Non-commercial; no continuous polling; posted rate limits; linked materials excluded |
| Caching, storing, redistribution | Permitted by CC0, subject to those individual rights | **No clause found.** UNRESOLVED |

Two further conflicts are unresolved. The limits page lists an Anonymous tier, but the read tutorial says an access token is needed. And "non-commercial" is defined as not charging re-use fees, so whether the course project fits still needs a human reading.

**Linkage evidence levels (proposal):**

| Level | Meaning | Counts as ORCID dataset linkage? |
|---|---|---|
| `ASSERTED_ID` | iD copied from DBLP, OpenAlex or Crossref | **No.** It's that source's claim |
| `ORCID_RECORD_FOUND` | Record obtained from ORCID itself | Partly: the iD exists, nothing more |
| `ORCID_WORK_CONFIRMED` | The ORCID record lists a DOI that matches the DBLP work | **Yes** |
| `ORCID_CONFLICT` | The record contradicts the assertion | No. Route to CONFLICT |

Synthetic fixtures test parsers only, and they never count toward real linkage.

**Proposed real sample:**
- **Cohort:** ≤1,000 iDs from DBLP `orcid` attributes in the private tier, chosen by hash rank.
- **Denominator:** also report DBLP authors with no iD, so the sample's selection effect is visible.
- **Fields kept:** iD, public name, work external IDs, public employment organization and its identifier, visibility, and source update time.
- **Fields excluded:** email, address, biography, keywords, researcher URLs.
- **Location:** private only, never the repository, until redistribution is decided.
- **Provenance:** section 2 fields, plus a stored reference back to the DBLP record.

The narrowest name endpoint and the exact field names are UNVERIFIED. Keeping raw bodies conflicts with minimization, so a retention period is still needed.

**Unresolved:** token requirement; API-data redistribution; the non-commercial reading; anonymous figshare download; retention.

## 5. Technical decisions, reopened

Compatibility requirement for all of these: application modules use Scala 3, Spark uses Scala 2.12, shared core source and tests must support both `core` and `core212`, and Phase 2 boundaries stay intact.

**Long representation.** The default renderer switches type above 2^53 (V\*, same threshold constant in the 2.12 and 3 jars). Counts should not be limited because of that.

| Option | Behaviour | Trade-off |
|---|---|---|
| L1, always a JSON integer | Custom writer using `visitFloat64StringParts`, which exists in both variants (V\*); behaviour UNVERIFIED | Matches the spec's REST examples. JavaScript clients lose precision above 2^53 |
| L2, always a decimal string | Simple `readwriter[String].bimap` | Safe for every client, but differs from REST examples and needs service mapping |
| L3, default upickle | No code | **Not a contract**, because one field changes JSON type |

Leading proposal: L1, if tests pass. Validate non-negative counts for domain reasons only. Test 0, 2^53−1, 2^53, 2^53+1 and `Long.MaxValue` for exact text and round trip in both variants, and check rejection of the quoted form. `weightedDegree` as Long stays open, because the spec sample uses Double.

**Run identity.**

| Concept | Definition |
|---|---|
| `jobFingerprint` | Deterministic hash of job, commit, config digest, input IDs and versions. Same value means the same logical job |
| `runId` | Unique per independent execution: `H(jobFingerprint, executionNonce)`. The nonce is random, created once before start and stored in the immutable manifest. This keeps the ID timestamp-independent, unique and recomputable from its manifest |
| `attempt` | Counter inside a run, in the ledger |

| Event | `runId` | Behaviour |
|---|---|---|
| Task or step retry, resume | **Same** | Read the nonce from the manifest. Commit partitions idempotently; discard or overwrite uncommitted output |
| Independent re-execution, reproducibility test | **New** | Same fingerprint, so outputs can be compared logically (spec:1195) |
| Code, config or input change | **New** | New fingerprint |

The manifest stores timestamps, excluded from the hash. Downstream runs reference upstream `runId` values. `RunLedger` uses conditional writes (spec:1381, 1388). This also supersedes `executionLabel`.

**Researcher identity conflicts.** External-ID precedence selects a **label** for a cluster that is already validated. It's never a merge rule.
- **Conflict triggers:** two distinct ORCIDs in a cluster; one ORCID asserted on incompatible clusters; an OpenAlex author with conflicting `observed_orcids`; a `ORCID_CONFLICT` result.
- **Outcome:** CONFLICT, with both identities kept separate and no ID change (spec:1221, gate "Exact ID conflicts do not silently merge").
- **Also needed:** a split path. Appendix A's `supersededIds` handles merges, but one old ID may map to several new IDs, so the alias must be one-to-many.
- **Asserted identifiers** remain evidence inputs, not identity, until a MatchDecision accepts them. Thresholds stay with `entity-resolution-engineer`.

**Spark encoders are not required by the proposed design.** The spec has no mention of typed encoders. It requires Parquet tables (spec:1325) and prefers "Java or DataFrame APIs" where they avoid binary assumptions (spec:1012). Reading JSON Lines, decoding with the core codec, then mapping to explicit `Row`s and `StructType`s avoids `Encoders.product` entirely. Phase 2 tests cover closures, Java and Kryo shuffles and decode in tasks, not encoders (V\*).

So there is no spike in 3B. **Trigger:** run one only if a work order chooses `Dataset[T]` for a core record. The real remaining risk is schema drift between core records and Spark's explicit Parquet schemas. Address that in Phase 6 with one Parquet round-trip test per table, in `modules/spark/src/test/**`, targeting `sparkAnalytics` and `core212`.

**Proposals still unproven:**

| Topic | Current proposal | Alternative | Deciding evidence |
|---|---|---|---|
| Unknown fields | Reject | Accept and count them | Both variants; plus whether schema versions make tolerance unnecessary |
| Option | Key present with null | Allow missing key | upickle behaviour in both variants |
| Enums | Bare string, hand-written codec | `macroRW` | Round trip plus rename test |
| Defaults | No case-class defaults | Force `serializeDefaults` | Output of a defaulted `schemaVersion` |
| Map order | Sorted output | Vector of pairs | Five or more keys in both variants |
| HOCON | `com.typesafe:config` in core | YAML, or env vars plus JSON | EMR jar inventory, current version, precedence tests |
| Hash length | 128-bit truncation | Full 256-bit | Stored ID size versus collision margin; golden vectors independent of Scala |

## 6. Ownership

Clause references are to `docs/agents.md`. The spec's matrix has matching rows.

| Alleged conflict | Clauses | Finding |
|---|---|---|
| Config files | `:15` "`modules/core/**` ... configuration contracts"; `:41` | **None.** Withdrawn. Environment values arrive by variables, so 3B needs no other path |
| Rejected-record formats | `:17` "rejected-record formats" | **None.** They stay in `modules/hadoop` unless another module consumes them |
| REST models | `:22` "REST models" vs spec:1075 AnswerResponse | **None.** Core holds the shared answer record; services holds request, response and transport shapes |
| Test ownership | `:37`, `:41` | **None** |
| Query plans, evidence bundles | `:21` "query plans ... evidence bundles" vs `:15` and spec:1075 | **Wording overlap.** Shared definitions must be in core for EvidenceBundle, since `storage` can't depend on `rag`. Plan logic and bundle assembly stay in `rag` |
| Match decision schemas | `:18` "match decision schemas" vs `:15` and spec:1075 | **Genuine wording ambiguity.** The same split applies |

**Smallest clarification, for human review only, not applied:**

> Shared record definitions named in the Phase 3 list live in `modules/core/**`. Module owners keep their policy content, assembly logic and adapters, including match features, rules and thresholds (`entity-resolution-engineer`) and query planning and evidence assembly (`rag-engineer`).

It's needed before the record implementation stage, not before 3B. If a human adopts it into `docs/agents.md`, it's a constitutional change, and `:111` requires a restart after ratification. Ordinary application work doesn't.

## 7. Next stage

The record matrix is in Appendix A section 1, and the enums, IDs and config decisions are in sections 2–6. Current status of each decision:

| Decision | Status |
|---|---|
| Portfolio | Proposal, decision 1 below |
| DBLP route | Proposal, decision 2 below |
| ORCID sample route | Proposal, decision 3 below |
| Stable ID formulas | Open, not for approval now |
| Pair ordering | Open. Comparator evidence exists, not implemented |
| Run identity | Revised proposal, section 5 |
| Long, JSON rules, HOCON, hashing | Open, tests named in section 5 |
| Unresolved-mention coverage | Open, needs gold-set evidence |
| Encoders | No spike unless triggered |
| Ownership wording | Before record implementation |

### Minimal 3B: dataset manifest and acquisition contract

**Owner:** `dataset-engineer`, in `datasets/**` only. **Review:** `code-reviewer`, then human manifest review. No domain, build, Spark, factory, hook or marker changes.

**Scala boundary:** not touched, because 3B changes no `modules/core`, `modules/spark` or build definition. `sbt check` isn't part of this role's gate, and it must not be run merely to silence the known Stop-hook issue.

**Acceptance criteria:**
1. `datasets/dataset-manifest.yaml` has all 17 spec fields for DBLP, OpenAlex, Crossref and ORCID.
2. Each source declares bulk and API modes separately. Validation fails if an API mode carries a release ID, or a bulk mode lacks one.
3. Unknown values read `UNVERIFIED` with a next step. Observed values carry an `observed_at` date of 2026-11-01. Empty fields fail.
4. Prefixes use `${RAW_BUCKET}`, with no real bucket names.
5. `datasets/schemas/api-capture.md` defines the section 2 fields, and `datasets/schemas/` documents the ORCID evidence levels.
6. Fixtures are synthetic, use fictional people, and are marked `counts_as_real_linkage: false`. Validation rejects any other value.
7. Scripts default to dry-run and refuse network use without `--allow-download`, an expected size and a cap. Tests use local stubs only.
8. License notes keep ORCID file and API terms separate.

**Proposed commands, not executed:**

```bash
PYTHONDONTWRITEBYTECODE=1 python3 datasets/scripts/validate_manifest.py datasets/dataset-manifest.yaml
PYTHONDONTWRITEBYTECODE=1 python3 -m unittest discover -s datasets/tests -v
bash -n datasets/scripts/*.sh   # only if shell scripts exist
du -sb datasets/samples
git status --porcelain=v1
```

**3B limits:** zero network and zero payload bytes. No installs: PyYAML 6.0.1 is already present, `xmllint` is absent and not needed in 3B. No new dependencies.

**Later stages, each needing its own order:** bounded retrieval, then contracts (stating `core` and `core212`), then independent contract tests, phase review and evidence archive. The 3A reports must be archived in `docs/agent-runs/phase-03/` under a future order.

### Immediate human decisions

| # | Decision | Recommendation | Trade-off |
|---|---|---|---|
| 1 | Authorize 3B with DBLP, OpenAlex, Crossref and ORCID as the manifest scope? | **Yes.** Dataset-only, no network | Crossref and OpenAlex small samples will be live captures, not snapshot records. Strong for linkage, weaker for exact replay |
| 2 | Plan DBLP around the full pinned dump, under section 3 limits, in a later order? | **Yes.** Don't download yet | 1.03 GiB transfer and a retained cache, in exchange for the only route with real parser coverage and full statistics |
| 3 | Which route for the real ORCID sample? | **API capture of ≤1,000 records, private, once the token and terms questions are read.** | Quick and targeted, but live, with redistribution unresolved. The file route is CC0 and pinned, but transfers 57.3 GB for a small sample |

**Manual action, not a decision:** read the Anubis- and 403-gated DBLP and OpenAlex pages in a browser, and record the current DBLP XML route URLs.

```text
STATUS: COMPLETE (Phase 3A addendum only; Phase 3 incomplete)
OWNER: orchestrator
WORK ORDER: Phase 3A addendum, targeted corrections and minimal next-stage proposal
FILES CREATED: None in the repository. Outside it: two auto-saved documentation PDFs and three scratchpad files, listed at the top
FILES MODIFIED: None
COMMANDS RUN: git read-only; grep and sed over the spec and repository; javap on cached jars; python3 PDF text extraction; WebFetch and WebSearch on documentation pages. No data API calls, payload downloads, sbt, installs, AWS, Terraform, or MCP
TEST RESULTS: NOT PERFORMED
VALIDATION RESULTS: NOT PERFORMED. Repository clean at c7270331d0036144fdc1c041a2ad003277799d5d
ASSUMPTIONS: The 2009 DBLP manuals are official but dated. Section 5 proposals were not compiled or reviewed by domain-engineer
RISKS: Current DBLP route URLs unverified; ORCID API redistribution unresolved; OpenAlex release replaced 2027-01-13; live API records are not exactly replayable; identity and work-version semantics remain open
MANUAL ACTION REQUIRED: Decisions 1 to 3; read gated pages
BLOCKED-ON OWNER: Human, for the three decisions
BLOCKED-ON EVIDENCE: Sections 3, 4, and 7
NEXT GATE: Human decision, then a separate 3B work order. All accepted Phase 2 limitations stay in force: EMR compatibility unproven, runtime jar inventory required before EMR execution, dependency advisories unresolved, Stop-hook behaviour unchanged
```

Sources for the DBLP and related reads: [DBLP README](https://dblp.org/xml/README.txt), [DROPS release](https://drops.dagstuhl.de/entities/artifact/10.4230/dblp.xml.2026-10-03), [DBLP manuals directory](https://dblp.org/xml/docu/), [DBLP FAQ, snippet only](https://dblp1.uni-trier.de/faq/1474706.html), [OpenAlex snapshot](https://help.openalex.org/access/snapshot/), [Crossref REST tips](https://www.crossref.org/documentation/retrieve-metadata/rest-api/tips-for-using-the-crossref-rest-api/), [ORCID bulk data](https://info.orcid.org/documentation/integration-guide/working-with-bulk-data/), [ORCID read tutorial](https://info.orcid.org/documentation/api-tutorials/api-tutorial-read-data-on-a-record/).

---

## Appendix A: complete `domain-engineer` report, unchanged

This is the original report as returned, without the orchestrator's corrections. Its proposals are superseded where section 1 says so, including its git statement (C12), 2^53 bound (C5), run ID (C6), encoder spike (C7), "safe to adopt" list (C8) and config gap (C9).

### Phase 3A-DOMAIN: contract and configuration decision inventory

Status: COMPLETE as an inspection order. All 9 items are answered. Implementation, validation runs, and file changes: NOT PERFORMED.

#### 0. Reading conventions and the findings that matter most

**Labels**
- `[V file:line]` means verified from that file.
- `[V bytecode]` means verified with `javap` or a jar listing from the local coursier cache.
- `[U: next step]` means unverified, with the exact next step.
- Text marked PROPOSAL is a design recommendation, not a fact.
- `spec` means `/home/namkhanh/cs441-reference/course-project/README.md`.

**Limits on this evidence**
- That directory is not a git repository, so commit a139f4a is `[U: human confirms the copy]`. The sections did appear at the line ranges in the work order.
- `[V bytecode]` means the renderer code path was read. It was not executed. Compiled round trips stay UNVERIFIED until they run in both variants.

**New findings that change the plan**

1. **The Long wire type depends on magnitude.** For |v| <= 2^53, ujson writes a bare number. Above that, or for Long.MinValue, it writes a quoted string. `[V bytecode: ujson.BaseCharRenderer.visitInt64, same logic in _2.12 and _3]`. Both fixture Longs are above 2^53 `[V CompatFixture.scala:50]`, so no test has observed the small case. Spark JSON schema reads and any typed loader would see one field change type.
2. **Default upickle settings carry traps.** `[V bytecode: upickle.core.Config, _2.12]`
   - `allowUnknownKeys = true`, so unknown fields are silently accepted.
   - `serializeDefaults = false`. A field equal to its case-class default is presumably dropped. That would include a defaulted `schemaVersion`. `[U: compile one test in both variants]`
   - `optionsAsNulls = true`.
3. **Map iteration order is stable across Scala versions only at small size.** `[V CompatFixture.scala:50-51]`. Maps must not be written in iteration order.
4. **`CompatFixture` has never passed through a Spark SQL encoder.** The tests prove closures, Java shuffle, and Kryo shuffle only `[V SparkCompatibilitySpec.scala:51-95, 201-230]`. Its sealed `CompatKind` field gives no encoder evidence. core has no Spark on its classpath, so core tests cannot supply that proof.
5. **String ordering differs between Scala and Spark SQL.**
   - Scala `String.compareTo` is UTF-16 code-unit order. `[U: JDK javadoc, known from memory]`
   - Spark 3.5.8 compares UTF-8 bytes unsigned. `[V bytecode: UTF8String.compareTo calls ByteArray.compareBinary, which uses Long.compareUnsigned and masks with 255]`
   - Counterexample computed locally: U+FF5E versus U+1F600 sort oppositely in UTF-16 and in UTF-8.
6. **Ownership overlaps need a human ruling.** `docs/agents.md` gives "match decision schemas" to `entity-resolution-engineer`, "query plans" and "evidence bundles" to `rag-engineer`, "REST models" to `service-engineer`, and "rejected-record formats" to `hadoop-engineer` `[V docs/agents.md, artifact table]`. Spec:1075 assigns MatchDecision, QueryPlan, EvidenceBundle, and AnswerResponse to domain-engineer.
7. **Versioned config files have no owner.** No path for them appears in `docs/agents.md`, and an unowned path must be escalated `[V docs/agents.md, "ownership gap" line]`.
8. **Phases 4 and 5 need records outside the 20.** MatchCandidate (spec:1147, 1213, 2231) and an immutable run manifest (spec:1095, 1333) are not in the list. Also missing are ResearcherAnswer, reject-envelope wrappers, and ID rules for Venue, Institution, Topic, mention, and bundle.

#### 1. Coverage matrix

**Count confirmed: 20 record types** `[V spec:1075]`.
- Spec gives a field sample for 7: WorkRecord, MatchDecision, GraphEdge, EvidenceItem, CoauthorEdge, ResearcherMetrics, AnswerClaim `[V spec:556-636]`.
- Name only for 13. Of these, Provenance, AnswerResponse, QueryPlan, EvidenceBundle, CoauthorPairCandidate, and PublicationTeam have partial prose or REST hints.

"The exact fields may differ" but identifiers, versioning, provenance, uncertainty, time windows, and serialization tests are mandatory `[V spec:638]`.

**PROPOSAL conventions for all records**
- Every record has a required `schemaVersion: String`.
- Every record except Provenance has a required `provenance: Provenance`.
- There are no case-class defaults.
- `Option` means null on the wire, with the key present. Collections are always present, possibly `[]`.
- `Some("")` and blank required strings are invalid.
- Identity is never uncertain silently: confidence is in [0,1] and unresolved states are explicit.

| # | Record | Spec | Producer, then consumers | Partition semantics (PROPOSAL) |
|---|---|---|---|---|
| 1 | WorkRecord | Sample | hadoop; entityResolution, spark, storage, rag | `snapshot`, `run_id` (spec:2270); shuffle by workId |
| 2 | AuthorMention | Name | hadoop; entityResolution, spark | `snapshot`, `run_id` (spec:2271); key workId |
| 3 | CanonicalResearcher | Name | spark (spec:1266); storage, rag, services | `snapshot`, `run_id` (spec:2272) |
| 4 | AuthorshipRecord | Name | hadoop, enriched by spark (spec:1151, 1268); spark, storage | `snapshot`, `run_id` (spec:2273); key mentionId and workId |
| 5 | PublicationTeam | Name | hadoop (spec:1150); spark | `snapshot`, `run_id`; key workId |
| 6 | CoauthorPairCandidate | Name, hint | hadoop (spec:1152-1154); spark | `snapshot`, `run_id` (spec:2274) |
| 7 | CoauthorEdge | Sample | spark; storage, rag | window, `run_id` |
| 8 | ResearcherMetrics | Sample | spark; storage, rag, services | window, `run_id` (spec:2284) |
| 9 | Venue | Name | hadoop, spark; storage, rag | Same as nodes |
| 10 | Institution | Name | hadoop, spark; storage, rag | Same as nodes |
| 11 | Topic | Name | hadoop, spark; storage, rag | `nodes/type=topic` (spec:2280) |
| 12 | Provenance | Partial | Every producer | Embedded |
| 13 | MatchDecision | Sample | entityResolution; spark, storage | `policy`, `run_id` (spec:2275) |
| 14 | GraphNode | Name | spark; storage, services | `type`, `run_id` (spec:2278) |
| 15 | GraphEdge | Sample | spark; storage, services | `type`, `run_id` (spec:2281) |
| 16 | EvidenceItem | Sample | rag; services, storage | DynamoDB key is storage's decision |
| 17 | EvidenceBundle | Name, hint | rag; storage, services | Table key is storage's decision (spec:1384) |
| 18 | QueryPlan | Name, hint | rag; services | Query scoped |
| 19 | AnswerClaim | Sample | rag; services | Query scoped |
| 20 | AnswerResponse | Partial | rag; services | Query scoped |

**Per-record field responsibilities, shortfalls, and open questions**

**1 WorkRecord**
- Keep the sample. Add `schemaVersion`, plus `recordType: Option` and `sourceUrls` from spec:1127.
- Nullable: `year`, `venueId`, `doi`, `arxivId`, `abstractTextRef`.
- Uncertainty: none, these are source facts. Time: `year`, no window. A None year stays legal, and such a work is excluded from windowed metrics and counted.
- Shortfall: the sample has no schema version, and `source: String` should be SourceType.
- Open: work ID choice; normalization version for `normalizedTitle`.

**2 AuthorMention**
- `mentionId`, `workId`, `position` (0-based), `rawName` (exact source text), `normalizedName`, `homonymSuffix: Option`, `sourceAuthorIds: Vector` (asserted by the source, not validated), `affiliationsRaw: Vector`.
- It holds no researcher ID. Uncertainty is expressed by that absence.
- Open: embedded in WorkRecord and also emitted standalone (spec:1128, 1158), so provenance repeats per author.

**3 CanonicalResearcher**
- `researcherId`, `displayName`, `nameVariants`, `externalIds: Vector[ExternalId]`, `identityBasis`, `identityConfidence: Option[Double]`, `supersededIds: Vector`.
- Provenance points to the MatchDecision run and policy. No window.
- Open: identity scheme (decision H1).

**4 AuthorshipRecord**
- `workId`, `mentionId`, `position`, `year: Option`, `researcherId: Option`, `resolution: Option[MatchOutcome]`, `confidence: Option`.
- At the Hadoop stage both are None, meaning not evaluated.
- Rule: `researcherId` is Some only with ACCEPTED. UNRESOLVED and CONFLICT keep it None, which preserves unresolved mentions as spec:1269 requires.

**5 PublicationTeam**
- `workId`, `year: Option`, `mentionIds: Vector` in author order, `teamSize: Int`.
- Rule: `teamSize` equals the vector length. Emitted for every retained work, including solo works (spec:1150).
- Open: how oversize teams are treated. The limit is config, never core.

**6 CoauthorPairCandidate**
- `mentionIdA`, `mentionIdB`, `workId`, `year: Option`, `positionA`, `positionB`, `teamSize`. Provenance is required by spec:1154.
- It holds mention IDs only. Canonical mention order applies.

**7 CoauthorEdge**
- Add `edgeId`, `windowStartYear`, `windowEndYear`, `schemaVersion`, `supportingWorksPointer: Option[String]`, and an identity-confidence summary.
- Shortfall: the sample lacks the window and edge ID that spec:1092 and 1375 require.
- First and last year are computed inside the window.
- `representativeWorkIds` is bounded with a deterministic order. Its bound comes from configuration.

**8 ResearcherMetrics**
- Sample shortfalls:
  - no provenance, schema version, or metric version (spec:1516);
  - no `maximumTeamWorkIds` (spec:1288, 2443);
  - no `componentSize` (spec:1293);
  - no bridge measure name, although REST has `bridgeMetric {name, value}` (spec:2446).
- `weightedDegree` is Double in the sample, but W_r is a sum of integer counts (spec:76, 2440). PROPOSAL: Long.
- Add unresolved coverage counts, so an undercount is visible.
- Open: spec stores metrics, components, communities, bridges, and kcore as separate tables (spec:2284-2288), so ResearcherMetrics is a joined view.
- Semantics needing H9: A_r counts coauthors and "average team size" (spec:33, 1515) differs by one. Solo works count in P_r and in A_r's denominator (spec:71-75, by definition).

**9 to 11 Venue, Institution, Topic**
- ID, `name`, `normalizedName`, `externalIds`, plus a type field where relevant.
- Spec examples: `ror:example`, `openalex:T123` (spec:2317-2318).
- Open: no ID formula in spec:1089-1096. PROPOSAL: namespaced source ID, otherwise a hash namespace.

**12 Provenance** (REST shows `runId`, `textHash`, `schemaVersion`, spec:2511-2515; DBLP-level needs are in spec:668)
- PROPOSAL: `schemaVersion`, `sources: Vector[SourceRef(sourceType, snapshot, recordId)]`, `sourcesPointer: Option`, `runId`, `policyVersion: Option`, `modelVersion: Option`, `promptVersion: Option`, `textHash: Option`.
- Rule: `sources` non-empty, or a pointer for aggregates. A single source field cannot describe an edge aggregated from many records. CLAUDE.md requires source record, run ID, and policy or model version, so at least one of those versions must be present.

**13 MatchDecision**
- Required by spec:537-550 but absent from the sample (spec:572-581): source record ID, rules fired, model or prompt version, timestamp.
- Also absent: provenance, schema version, entity kind, and LLM cited input fields (spec:526).
- Uncertainty: `decision` and `confidence`.
- Timestamp PROPOSAL: ISO-8601 UTC String, as in spec:2489, taken from the run manifest rather than the wall clock so that repeated runs stay equivalent (spec:1195).

**14 GraphNode**
- `nodeId`, `nodeClass`, `displayName: Option`, `properties`, provenance. Enough to locate source and run (spec:668).

**15 GraphEdge**
- Shortfalls: `edgeType: String` should be EdgeClass; policy version and schema version are absent; no window, though COAUTHORED_WITH properties must carry it (spec:1375).
- `properties: Map[String,String]` needs sorted output.
- `fromId < toId` for undirected classes.

**16 EvidenceItem**
- Shortfalls:
  - no `evidenceType`, though REST shows one (spec:2503);
  - `workId` is required but metric evidence has no work, so make it Option;
  - `sourceDataset`, `sourceRecordId`, `snapshot`, `textS3Uri`, and `textHash` from REST should map to `sourceUri` and Provenance.
- `score` depends on the query. See H6.
- `text` is untrusted data (CLAUDE.md).

**17 EvidenceBundle**
- `bundleId`, `queryId`, `researcherIds`, separated `deterministicItems` and `semanticItems` (spec:1534), identity confidence (spec:1533), windows, provenance.

**18 QueryPlan**
- `queryId`, `operations: Vector[QueryOperation]`, `researcherNames`, optional year bounds, `topics`, `venues`, `institutions`, `rankingMetric: Option`, allowlisted template IDs (spec:1503-1506, 2538).
- Never a free query string.

**19 AnswerClaim**
- Sample shortfalls: no provenance, no schema version, and String `verificationStatus` though an enum is required (spec:1077, 1546).
- Uncertainty stays `Option[String]`.
- Time window should be structured when a claim is about a metric (spec:58).

**20 AnswerResponse**
- `queryId`, `summary`, `researchers: Vector[ResearcherAnswer]`, `claims`, `abstained: Boolean`, `answerHash`, provenance (spec:2428-2464, 1549, 1557).
- Transport fields `mode`, `links`, and the asynchronous form belong to services.

#### 2. Enums

**Encoding PROPOSAL for all**
- One explicit `wire: String` per member, independent of the Scala name, encoded as a bare JSON string.
- Hand-written `readwriter[String].bimap`, not `macroRW`, so a Scala rename cannot change the wire.
- An unknown value is a decode failure, routed to the reject output. There is no `UNKNOWN` member.
- Adding a member bumps the version of each record carrying it.

| Enum | Members | Source |
|---|---|---|
| SourceType | DBLP, OPENALEX, OPENCITATIONS, CROSSREF, ARXIV, ORCID, SEMANTIC_SCHOLAR, S2ORC, PAPERS_WITH_CODE | Dataset names `[V spec:441-449]`; constant spelling is PROPOSAL |
| SourceType additions | SCHOLARCHAIN_DERIVED, USER_QUERY | Invented, PROPOSAL, for generated summaries and runtime records |
| MatchOutcome | ACCEPTED, REJECTED, UNRESOLVED, CONFLICT | Verbatim `[V spec:531-534]` |
| EvidenceType | TEXT_CHUNK | Verbatim `[V spec:2503]` |
| EvidenceType additions | METRIC, GRAPH_PATH, GRAPH_EDGE, WORK_RECORD, SEMANTIC_SUMMARY, IDENTITY_MATCH | Invented, PROPOSAL, from spec:1533-1534 |
| CollaborationMetric | DISTINCT_COAUTHOR_COUNT | Verbatim `[V spec:2407]` |
| CollaborationMetric additions | PUBLICATION_COUNT, TOTAL_COAUTHOR_OCCURRENCES, AVERAGE_COAUTHORS_PER_PAPER, MAXIMUM_COAUTHORS_ON_ONE_PAPER, WEIGHTED_DEGREE, BRIDGE_SCORE, CORENESS | Spelling invented from spec:71-76, 613-627, PROPOSAL |
| QueryOperation | RESEARCHER_RANKING, MAXIMUM_TEAM_SIZE, DIRECT_COAUTHORS, SHORTEST_PATH, COMPONENT_LOOKUP, COMMUNITY_COMPARISON, BRIDGE_RANKING, TEMPORAL_COMPARISON, TOPIC_FILTER, INSTITUTION_FILTER, SEMANTIC_EXPLANATION | Meaning `[V spec:1503]`, spelling PROPOSAL. The list says "such as" |
| QueryOperation addition | VENUE_FILTER | Invented, PROPOSAL, from spec:1504 |
| VerificationStatus | VERIFIED, PARTIALLY_SUPPORTED, UNSUPPORTED, CONFLICTING | Verbatim `[V spec:1546]` |

**Other enum notes**
- LLM abstain (spec:1223) maps to UNRESOLVED. PROPOSAL.
- Pre-verification drafts stay a rag-internal type, so core's AnswerClaim always has a final status. PROPOSAL.

**Graph classes: yes, make them enums.** The sets are named, and Neptune labels and validation depend on them.
- NodeClass: Researcher, AuthorMention, Work, Venue, Institution, Topic, TextChunk, DatasetSnapshot `[V spec:644-651]`.
- EdgeClass: AUTHORED, RESOLVES_TO, COAUTHORED_WITH, PUBLISHED_IN, AFFILIATED_WITH, HAS_TOPIC, DERIVED_FROM, SUPPORTED_BY `[V spec:655-662]`.
- Spec says "include", and citations are optional (spec:666). So any citation member waits for a decision and is not added now.
- Each EdgeClass carries a `directed` property. COAUTHORED_WITH is undirected (spec:664).

#### 3. Stable IDs and pair ordering

**Shared construction PROPOSAL**
- Preimage: length-prefixed UTF-8 fields, each `<byteLength>:<bytes>,`, starting with a domain tag and scheme version.
- Hash: SHA-256 through `java.security.MessageDigest`, so no new dependency and one JDK implementation for both variants.
- Output: first 128 bits as 32 lowercase hex characters.
- Doubles, timestamps, wall clocks, and JSON text never enter a preimage.
- An absent field is the zero-length field. Ordinal 0 is the field `0`, so they differ.
- Delimiter joining is rejected because a field can contain the delimiter. Canonical JSON is rejected because it adds number and key-order problems.
- 128-bit birthday estimate at 10^10 IDs is about 1.5e-19 (computed). Full 64-character hashes are the alternative if the human prefers no truncation.
- Text hashes stay full `sha256:<64 hex>` as in spec:2320.

Worked preimage, computed locally. It uses illustrative IDs and an example policy label, not a default:
`26:scholarchain.coauthor-edge,2:v1,25:orcid:0000-0002-1825-0097,37:scr1:00000000000000000000000000000000,4:2015,4:2026,8:graph-v1,`
gives `c639d1cae8903a69943f338b77f9dd55`.

Namespace format: `<namespace>:<value>`, as in spec's `openalex:A123` and `doi:10.1234/example`. Run, query, and job prefixes in spec examples use hyphens (`run-...`, `qry-...`).

**Formula options and recommendations** (all need human approval)

| ID | Options | Recommendation |
|---|---|---|
| Work | W1: record's own source namespace, `dblp:<key>`, `openalex:W...`. W2: precedence, DOI then arXiv then source. W3: hash when no source ID | W1, with W3 fallback `scw1:<hash(source, normalizedTitle, year, authorSequence)>` |
| Researcher | R1: spec literal only. R2: always internal opaque. R3: spec literal plus alias records | R3 |
| Coauthor edge | Policy input: ER only, graph only, or both | `ce1:<hash(tag, researcherA, researcherB, windowStart, windowEnd, identityPolicyVersion, graphPolicyVersion)>` |
| Chunk or profile | Spec formula is fixed | `chk1:<hash(tag, entityId, sourceVersion, documentType, ordinalOrEmpty, textHash)>` |
| Graph edge | Source evidence: list digest or pointer | `ge1:<hash(tag, edgeClass, endpoints, policyVersion, sourceEvidence)>` |
| Evidence | E1: sequence, as spec examples suggest. E2: content hash | E2: `ev1:<hash(tag, evidenceType, subjectId, payloadRef, dataRunIdOrEmpty, textHashOrEmpty)>` |
| Run | ULID, UUIDv4, content hash, content hash plus label | Content hash plus label |

**Reasoning**

- **Work.** W1 is assignable from one record before entity resolution, which Hadoop needs (spec:1213 places ER after Phase 4). It never churns. W2 merges at parse time on a possibly wrong DOI and changes ID when enrichment arrives. Trade-off: cross-source equivalence and duplicate versions rely on MatchDecision, so a conference and a preprint record can double-count in P_r until work resolution defines one. This is a real semantic cost. DBLP key stability is `[U: dataset-engineer checks DBLP documentation]`.
- **Researcher, spec:1091.**
  - Validated: an external identifier in a defined precedence.
  - Otherwise: `scr1:<hash(tag, anchorKey)>`, where `anchorKey` is the byte-lowest stable source author key in the accepted cluster.
  - Do not hash the full member set, because every added member would change the ID.
  - "Versioned" means scheme version (`scr1`), not ER policy version. Otherwise each policy change would rename everybody. The policy is in provenance.
- **Identity churn.** When an external identifier is validated later, the new run assigns `orcid:...`, and `supersededIds` records the old ID with run and policy. Old outputs stay immutable. Edge and evidence IDs change in the new run because their input changed. Old citations resolve through the alias. If two different authoritative IDs land in one cluster, the outcome is CONFLICT with no merge (spec:1221, 1242). External precedence needs a human decision. Spec's first-listed ORCID suggests ORCID first but does not state it.
- **Graph edge.** The spec formula has no window, so two windows with identical evidence would collide for COAUTHORED_WITH. PROPOSAL: for COAUTHORED_WITH, `sourceEvidence` is the coauthor edge ID, which embeds the window. For other classes it is a digest of sorted source record IDs. Directed classes keep (from, to). Undirected classes use canonical order.
- **Evidence.**
  - Spec gives no formula, only `ev-metric-17` and `ev-work-33`.
  - `payloadRef` is a chunk ID, a canonical path, or a metric key.
  - Query ID and score are excluded.
  - Score depends on the query, but `GET /v1/evidence/{id}` returns one score (spec:2510). PROPOSAL: score belongs to the bundle's membership row.
- **Run ID, resolved.**
  - `run-<hash(tag, stage or job name, git commit, dirty flag, config digest, sorted input snapshot IDs with checksums or upstream run IDs, sorted policy and schema versions, executionLabel)>`.
  - The manifest stores timestamps, but they are excluded from the hash.
  - `executionLabel` is an explicit input, such as `attempt-1`. A deliberate re-execution changes it. A retry with the same label reuses the ID, which gives idempotent paths (spec:1163).
  - Uniqueness is enforced by a RunLedger conditional write (spec:1381, 1388).
  - ULID is rejected because it embeds time. UUIDv4 is rejected because it is not deterministic (role law, `domain-engineer.md:14`).
  - Spec's `qry-01J...` IDs are runtime query IDs, and need not follow this rule.

**Additional IDs needing rules beyond the spec list** (PROPOSAL)
- Mention: `mnt1:<hash(tag, workId, position, rawName)>`.
- Venue, Institution, Topic: source namespace, or `scv1`, `sci1`, `sct1`.
- MatchDecision: `md1:<hash(tag, sourceId, targetId, policyVersion, runId)>`.
- Bundle ID: `evb1:<hash(tag, queryId, sorted evidenceIds)>`.

**Pair ordering PROPOSAL**
- The comparator is unsigned lexicographic comparison of UTF-8 bytes, which equals code point order. It is one hand-written core function and needs no Java 9 API.
- Why not `String.compareTo`: it gives UTF-16 order, which disagrees on supplementary characters with Spark SQL, as finding 5 shows.
- Scala 2.12 and Scala 3 would both agree with each other on either order, since both call the JDK. The risk is Scala against Spark SQL expressions like `least(a, b)`, and non-JVM loaders.
- Researcher ID grammar is ASCII only, so all three orders coincide there. The comparator still defines the rule for anything else.
- Rule: strict `researcherA < researcherB`. Equality is invalid.
- Self-pairs: forbidden in CoauthorEdge. Spark drops them when mapping candidates and counts them (spec:1274).
- Unresolved mentions: never in CoauthorEdge, so the rule never compares them. CoauthorPairCandidate applies the same comparator to mention IDs, because spec:1152 needs one identity per unordered pair.

#### 4. Unresolved mentions versus canonical researchers

**Schema shape (PROPOSAL, no matching policy)**
- CoauthorPairCandidate contains mention IDs only, and is produced for every author pair before resolution.
- CoauthorEdge contains CanonicalResearcher IDs only. Validation rejects a mention namespace in `researcherA` or `researcherB`.
- AuthorshipRecord is the single bridge. Unresolved mentions stay there with `researcherId = None`, satisfying spec:1269.
- PublicationTeam counts all mentions, so team sizes do not shrink when identity is unresolved.
- ResearcherMetrics exposes unresolved coverage (spec:61).

**DBLP suffix and name-only evidence**
- `rawName` stays byte-exact. Any suffix is parsed into `homonymSuffix`.
- `normalizedName` may be a blocking input, but no contract field lets a name become an identity.
- A candidate with only name evidence has no route to `researcherId`, except through an explicit MatchDecision with ACCEPTED, its rules fired, and policy version. That audit trail is the anti-over-merge mechanism.
- The DBLP suffix format itself is `[U: dataset-engineer confirms from a real sample]`. Spec does not describe it.

**Policy-level coverage choice, H9, which the schema supports without change**

| Option | Effect |
|---|---|
| U1: only ACCEPTED external links form researchers | Safest, large undercount of the graph |
| U2: each distinct DBLP author string mints a provisional ScholarChain identity | Usable graph; an unsuffixed name may hide several people |
| U3: each unresolved mention is its own identity | No over-merge; inflates C_r through splitting |

U2 with `identityBasis` exposed looks most workable, but it belongs to entity-resolution-engineer and the human after gold-set evidence, so core should allow all three.

#### 5. Configuration

**Library comparison** (all facts from the local cache; no network used)

| Option | Scala publication | Local evidence | Classpath risk |
|---|---|---|---|
| HOCON, `com.typesafe:config` | Pure Java, no suffix, one artifact for both variants | 1.4.2, 1.4.5, 1.4.9 cached; class major 52; no `reference.conf` in 1.4.9; `ConfigException$UnresolvedSubstitution` exists `[V bytecode]` | Low locally. No cached Spark or Hadoop POM declares group `com.typesafe`; `hadoop-client-runtime` 3.4.2 has 0 entries `[V cache grep and jar listing]`. EMR jars `[U: list /usr/lib/spark/jars on the chosen EMR release]` |
| YAML, `org.yaml:snakeyaml` | Pure Java | 2.5 cached, multi-release `[V bytecode]`. No env interpolation, so ScholarChain must write it. Interpolation behaviour is `[U: from memory]` | Higher. Hadoop 3.4.2 pins 2.0 `[V hadoop-project-3.4.2.pom:222]`. Spark distribution contents `[U: same listing]` |
| Scala-suffixed loaders (PureConfig, scala-yaml) | `[U: not cached; check Maven Central]` | Derivation differs by Scala version, a shared-source risk | Rejected for core |
| JSON-only config with existing ujson | No new dependency | JSON is a syntactic subset of HOCON and YAML (from memory) | None, but no comments and a stretch of spec:1078. Fallback only |

Versions: whether 1.4.9 is current is `[U: check Maven Central]`. No version is proposed as settled.

**Recommendation: HOCON through `com.typesafe:config`, loaded in core.**
- Spec samples use YAML, but only as a recommended shape, and spec:1078 allows either.
- The loader belongs in core because core is the only module shared by hadoop, spark, and services, and core212 serves Spark `[V CLAUDE.md, module table]`.
- Keep config case classes pure and small so they can be serialized to tasks.

**Rules PROPOSAL**
- Precedence, highest first: environment variable, `<environment>.conf`, versioned base file. No code defaults. No system properties.
- Use explicit file parsing, not `ConfigFactory.load()`, which merges classpath `reference.conf` and `application.conf` files.
- Core ships no `reference.conf`. Assemblies concatenate them `[V build.sbt:98]`, so one would silently supply values.
- Required variables use `${VAR}`, never `${?VAR}`.
- Missing or blank required values stop startup, listing every missing name and never a value.
- Thresholds, model IDs, windows, and bridge parameters are required config with no shipped values. Spec's example values stay examples (spec:2682). Tests use obvious placeholders.
- Secrets: config holds Secrets Manager names only, never values, and a test rejects secret-looking keys. Fetching a secret belongs outside core.
- Load on the driver or job client, then pass typed values. Do not read environment on executors.
- Add `configVersion`, and validate it as with schema versions.

**Stays out of the core graph:** AWS SDKs, Hadoop, Spark, HTTP, model clients, Jackson, snakeyaml, Scala-suffixed config libraries.

**Ledger:** one new key, for example `typesafeConfig`, created by build-engineer with its first value, plus one `coreDependencies` line `[V build.sbt:54-56, docs/agents.md ledger rule]`.

#### 6. JSON and Spark decisions

| Topic | Evidence | Decision PROPOSAL |
|---|---|---|
| None | Writes null `[V golden; Config.optionsAsNulls=true]` | Always write key with null |
| Missing key | Non-Option rejected `[V WireContractSpec.scala:104-123]`. Option `[U: test in both variants]`. Spec left it open at line 106 | Reject missing keys. If upickle accepts a missing Option, add a key check |
| Defaults | `serializeDefaults=false` `[V bytecode]` | No case-class defaults |
| Unknown fields | Accepted by default `[V bytecode]` | Reject. `allowUnknownKeys` annotation class exists in both variants `[V jar listing]`, behaviour `[U: test]`. An API-object override is the alternative |
| Enums | Fixture `$type` is a macro observation only | Bare strings via hand-written codecs; no `$type` anywhere in the domain |
| Large integers | Finding 1 | Keep `Long` in Scala, require `0 <= x <= 2^53`, so the wire is always a bare number |
| Neptune, DynamoDB | `[U: storage-engineer checks AWS documentation]` | Numbers within the bound; string ID columns |
| Double text | Int form when whole, Long form when whole, else `DoubleToDecimalChar`, in both variants `[V bytecode]`. So JDK `Double.toString` is not the writer | Allowed on the wire. Reject NaN and infinities by validation: ujson writes them as strings `[V bytecode]`. -0.0 likely renders `0` `[U: test]` |
| Map order | Finding 3 | Sorted output. `write` has a sort flag `[V bytecode: Api.maybeSortKeysTransform]`; its exact parameter semantics and key order `[U: test]`. Otherwise custom writer or sorted `Vector` |
| Canonical JSON | N/A | Do not use for IDs. For `answerHash` and similar, use sorted-key `write` of a frozen record, and do not hash Spark-rendered JSON |
| Unicode | Literal except control escapes `[V WireContractSpec.scala:87-88]` | Pin as observed. Name normalization, if NFC, is versioned because it depends on the JDK's Unicode tables |

**Schema version.** Top-level string field `<record>-v<N>`, following spec's `evidence-v1` (spec:2514).
- Unsupported means anything outside the exact per-record allowlist: missing, blank, malformed, future, or belonging to another record.
- No minor versions. Any shape change gives a new version, with both accepted during migration.

**Validation layers PROPOSAL**
1. Parse the JSON and check `schemaVersion` first, so an old or future record gets a precise failure.
2. Decode with upickle for shape.
3. Run a `Validator[T]` returning `Either[Vector[ValidationError], T]`.
4. Cross-record invariants belong to consumers, such as Spark's dangling edge check (spec:1270).

Use plain public case classes with a validate step, not smart constructors or `require`:
- `copy` bypasses constructors.
- Decoders and Spark need public construction. `[U: Spark private-constructor behaviour]`
- A throw would abort a job rather than route a record to rejects.

This works in 2.12 with `implicit val` and `macroRW`.

**Staying encoder-compatible in 2.12** (all `[U]` until the spike)
- `Option`, nested case classes, and `Seq` appear in ScalaReflection `[V bytecode constant pool]`.
- `Vector` as a Seq subtype needs proof.
- `Map` becomes a map column, which cannot normally be used with distinct or grouping `[U]`.
- Sealed traits have no encoder `[U: expected failure, prove it]`.
- Scala `Enumeration` has a real path: `AgnosticEncoders$ScalaEnumEncoder` exists and ScalaReflection references it `[V bytecode]`.

| Option for enum fields in Dataset records | Result |
|---|---|
| S3: `scala.Enumeration` with explicit names | Typed, native; loses exhaustivity; `Option[Value]` and alias behaviour unknown |
| S1: batch fields stored as wire strings, typed accessors, validator enforces | Certain to encode; invalid states representable |
| S2: Spark row mirrors | Duplicates schemas in another module |
| Kryo, or a Spark UDT | Rejected: opaque column, or Spark in core |

Recommendation: spark-engineer runs a small spike with test-only records before freeze. Use S3 if Option, Vector, nested struct, and Parquet round trip all pass. Fall back to S1. Runtime-only records may use whichever single idiom is chosen. Java serialization needs `Serializable` as in the fixture, and closures must avoid capturing specs `[V SparkCompatibilitySpec.scala:15-17]`.

**macroRW differences known from code**
- 2.12 can miss sealed subclasses declared after the macro call, so the companion goes below them `[V CompatFixture.scala:20]`.
- A case object codec must live in the parent companion, because a codec inside the object runs during its own init `[V CompatFixture.scala:21-24]`.
- No `derives`, Scala 3 `enum`, or `given` in shared source. The formatter uses the scala212 dialect there `[V .scalafmt.conf]`.
- Scala 2.12 `Seq` is not the same type as Scala 2.13's, so use `Vector` explicitly.
- Java-serialized bytes never cross variants. Only JSON does.

All macro, annotation, and encoder behaviour beyond the fixture is `[U: compile and test in core and core212]`.

**Hadoop to Spark interchange.** Spec does not fix the format (spec:1158). PROPOSAL: JSON Lines, and Spark reads text, then decodes with the core codec. That path is already exercised for the fixture `[V SparkCompatibilitySpec.scala:201-208]`, and it avoids a second schema interpretation.

#### 7. Validation rules

| Rule | Enforcement | Tests in both variants |
|---|---|---|
| Missing provenance | Non-Option field, decode rejects; validator requires a source or pointer, run ID, and a required version for the record class | Key removed, empty sources, blank run ID |
| Confidence range | `c >= 0.0 && c <= 1.0`, which also rejects NaN | 0, 1, -0.1, 1.1, NaN, infinities, including `Option` confidence |
| Unsupported schema version | Exact allowlist, checked before decode | Missing, blank, `-v0`, future, other record's version |
| Malformed stable IDs | Per-namespace grammar | Wrong namespace, uppercase hex, wrong length, whitespace, mention ID as researcher ID; ORCID checksum `[U: confirm algorithm with dataset-engineer]`, S2 grammar is unknown (`s2:abc` in spec:2506) |
| Pair ordering | Shared comparator, strict less-than on CoauthorEdge, candidate, undirected GraphEdge | Swapped, equal, ASCII, multibyte, and the U+FF5E versus U+1F600 case |
| Start after end | Window check; `start <= first <= last <= end` on edges | Equal years valid; inverted rejected; first and last outside window rejected |

Also validate team size equality, non-negative counts, the 2^53 count bound, and that representative IDs do not exceed the joint count.

The gate also requires "Pair ordering and time-window tests pass" `[V spec:1104]`.

#### 8. Tests

**domain-engineer, `modules/core/src/test/**`, running in `core` and `core212`**
- Golden fixture per record, with wire write, read, and exact-text comparison.
- Schema-version, unknown-field, missing-field, null, and enum tests.
- Long fixtures below, at, and above the bound.
- Double fixtures: whole, small, and -0.0.
- Map fixtures above four keys, in a sorted, deterministic form.
- Stable ID golden vectors: hash bytes plus preimage.
- Config tests: precedence, missing variables, blank values, no secret leakage.

**2.12 parity must come from here.** `contractTests` depends only on Scala 3 `core` `[V build.sbt:218-220]`. Both variants read one shared golden resource root `[V build.sbt:67-70]`, so a shared test compared against a golden file proves byte equality across variants. Cross-variant ID and hash equality uses the same golden vectors.

**test-engineer, `tests/contracts/**`**
- Independent copied wire fixtures and fragment pins for each record, in the style of `WireContractSpec`, Scala 3 only.
- Independently recorded stable ID vectors. Hand-computing with a non-Scala tool would make them independent of the implementation.

**spark-engineer, `modules/spark/src/test/**`**
- Encoder spike, then `Encoders.product` plus Parquet round trip for batch records.
- It can reuse core212 fixtures through the existing test edge `[V build.sbt:170]`.

**Build changes**
- Config dependency: build-engineer (key and `coreDependencies`).
- Possible shading of config: build-engineer, only if EMR evidence shows a conflict.
- `requiredTestProjects` already covers core, core212, contractTests `[V build.sbt:232]`.
- `contractTests` needs no project change for new fixtures.
- Fatal non-exhaustive match warnings are optional, for build-engineer to decide.

#### 9. Dependency boundary implications

- `coreDependencies` flows to both core variants and through `dependsOn` to hadoop, entityResolution, sparkAnalytics, storage, rag, services, and contractTests `[V build.sbt:140-220]`.
- It enters job jars for hadoop and sparkAnalytics only, the two projects with `jobArtifact` `[V build.sbt:155, 174]`.
- Assembly rules `[V build.sbt:96-99]`: differing bytes stop the assembly, and `reference.conf` files concatenate.
- A pure Java artifact with one version raises no merge conflict inside the jar. The 1.4.9 jar has no `reference.conf`.
- Snakeyaml's multi-release content is kept under META-INF deduplication, and the assembled manifest declares Multi-Release `[V build.sbt:100-101, 119]`.
- `checkScalaBoundary` passes an unsuffixed Java artifact. No `ScalaBoundary.scala` change is needed `[V ScalaBoundary.scala:189-203]`.
- Spark and Hadoop remain Provided `[V build.sbt:158-159, 177]`, and config is not Provided. Runtime risk is an EMR-supplied older copy loading first `[U: list EMR jars at the deploy gate]`.
- Existing upickle in jars: `upickle_2.12` POM requires scala-library 2.12.18, which equals ledger and `spark-parent` (line 3685) `[V poms, versions.properties:14]`. The sparkAnalytics jar excludes Scala `[V build.sbt:176]`, so EMR's Scala 2.12 version matters `[U: same EMR listing]`.
- SHA-256, UTF-8, and `Normalizer` come from the JDK. Stable IDs add no dependency.
- core212 has no `-release`, so it can compile against JDK 17 APIs while emitting Java 8 class files `[V build.sbt:34-35]`. EMR must run Java 17 `[U: release check]`.

#### Decisions for the human

| ID | Decision | Recommendation |
|---|---|---|
| H1 | Researcher ID scheme, external precedence, meaning of "versioned" | R3; scheme version only; precedence needs your choice |
| H2 | Work ID | W1 with hash fallback; accept duplicate-version risk until work resolution |
| H3 | Hash, truncation, preimage | SHA-256, 128 bits, length-prefixed |
| H4 | Coauthor edge policy inputs | Both identity and graph policy versions |
| H5 | Graph edge source evidence and window | Coauthor edge ID for COAUTHORED_WITH |
| H6 | Evidence ID inputs; where score lives | E2; score on bundle membership |
| H7 | Run ID inputs and `executionLabel` | Content hash plus label |
| H8 | Pair order | Unsigned UTF-8 bytes, ASCII researcher IDs |
| H9 | Unresolved coverage (U1, U2, U3); what T_r, A_r, M_r count | Schema supports all; decide with ER evidence |
| H10 | HOCON in core; owner and path for config files | HOCON; assign an owner, as the path is an ownership gap |
| H11 | Count bound at 2^53 and `weightedDegree` as Long | Yes to both |
| H12 | Enum fields in Datasets | Spike, then S3, fallback S1 |
| H13 | Ownership overlaps in finding 6 | Shapes in core, logic in the named module, recorded by factory-engineer |
| H14 | Strict unknown-field rejection | Yes |
| H15 | Schema version on all 20, including Provenance and embedded AuthorMention | Yes, accept repetition |
| H16 | Add MatchCandidate, RunManifest, ResearcherAnswer, and other supporting types beyond the 20 | Yes |
| H17 | Hadoop to Spark format | JSON Lines, decoded by the core codec |

#### Safe to adopt without separate approval

- No case-class defaults.
- Explicit null for None.
- Always-present collections.
- Explicit wire names for enums, with no `UNKNOWN` member.
- No doubles or timestamps in ID preimages.
- Reject NaN and infinities.
- Sorted Map output.
- Validate step rather than constructor checks.
- Schema version check before decode.
- `Vector` over `Seq`.
- No `reference.conf` in core.
- Fail fast on missing config.
- Fixture-based parity through shared goldens.

#### Report contract

```text
STATUS: COMPLETE
OWNER: domain-engineer
WORK ORDER: Phase 3A-DOMAIN, read-only contract and configuration decision inventory, at c7270331d0036144fdc1c041a2ad003277799d5d
FILES CREATED: None
FILES MODIFIED: None
COMMANDS RUN: git rev-parse, git status, git ls-files, git log; ls, find, grep, cmp, cat; javap on cached jars; inline python3 for zip listing, POM reading, and arithmetic. No sbt, compile, fetch, network, AWS, Terraform, model, or MCP use. Repository status was still clean on the last check.
TEST RESULTS: NOT PERFORMED
VALIDATION RESULTS: NOT PERFORMED. Implementation NOT PERFORMED. File changes NOT PERFORMED.
ASSUMPTIONS: The local spec copy matches a139f4a. Bytecode reading reflects runtime behaviour. Local cache contents reflect the resolved classpath.
RISKS: Finding 1 (Long type flip). Unknown-field acceptance. Map order. Unproven Spark encoders. EMR classpath unknown. W1 can double-count versions until work resolution. Researcher ID churn across runs. Python heredocs and the JVM may have used brief system temporary storage outside the repository, which I could not exclude; I created no file deliberately.
MANUAL ACTION REQUIRED: Decide H1 to H17. Confirm the spec copy at a139f4a.
BLOCKED-ON OWNER: None for this inventory. Before implementation: human (H-list), factory-engineer (H10 path and H13 recording), build-engineer (config key and dependency), spark-engineer (encoder spike), dataset-engineer (DBLP suffix form, key stability, ID grammars).
BLOCKED-ON EVIDENCE: docs/agents.md artifact table and "ownership gap" rule; spec:1075, 1078; findings 4, 6, and 7.
NEXT GATE: Human decisions, then an implementation work order, sbt check, and code-reviewer.
```

**Proposed stable ID formulas** (all pending approval; `H` = first 128 bits of SHA-256 over the length-prefixed tagged fields, as 32 lowercase hex characters)

| ID | Formula |
|---|---|
| Work | `<sourceNamespace>:<sourceId>`, else `scw1:H(source, normalizedTitle, year, authorSequence)` |
| Researcher | `<externalNamespace>:<id>` when validated, else `scr1:H(anchorKey)` |
| Coauthor edge | `ce1:H(a, b, windowStart, windowEnd, identityPolicyVersion, graphPolicyVersion)` with `a < b` by unsigned UTF-8 bytes |
| Chunk or profile | `chk1:H(entityId, sourceVersion, documentType, ordinalOrEmpty, textHash)` |
| Graph edge | `ge1:H(edgeClass, endpoints, policyVersion, sourceEvidence)` |
| Evidence | `ev1:H(evidenceType, subjectId, payloadRef, dataRunIdOrEmpty, textHashOrEmpty)` |
| Run | `run-H(job, commit, dirtyFlag, configDigest, inputs, versions, executionLabel)`, timestamps excluded |
| Mention | `mnt1:H(workId, position, rawName)` |

**Schema version plan (all v1, PROPOSAL; only `evidence-v1` is from spec:2514)**
`work-v1`, `author-mention-v1`, `researcher-v1`, `authorship-v1`, `publication-team-v1`, `coauthor-pair-candidate-v1`, `coauthor-edge-v1`, `researcher-metrics-v1`, `venue-v1`, `institution-v1`, `topic-v1`, `provenance-v1`, `match-decision-v1`, `graph-node-v1`, `graph-edge-v1`, `evidence-v1`, `evidence-bundle-v1`, `query-plan-v1`, `answer-claim-v1`, `answer-response-v1`.

**Contract breaks:** none, as no domain contract or consumer exists yet. `CompatFixture` remains test-only and is unaffected.

**Files read that matter most**
- `/home/namkhanh/ScholarChain/build.sbt`
- `/home/namkhanh/ScholarChain/project/ScalaBoundary.scala`
- `/home/namkhanh/ScholarChain/project/versions.properties`
- `/home/namkhanh/ScholarChain/modules/core/src/test/scala/scholarchain/compat/CompatFixture.scala`
- `/home/namkhanh/ScholarChain/modules/spark/src/test/scala/scholarchain/compat/SparkCompatibilitySpec.scala`
- `/home/namkhanh/ScholarChain/tests/contracts/src/test/scala/scholarchain/contracts/WireContractSpec.scala`
- `/home/namkhanh/ScholarChain/docs/agents.md`
- `/home/namkhanh/cs441-reference/course-project/README.md`

---

## Appendix B: `dataset-engineer` evidence, sorted by evidence type

This is an excerpt from its existing report, sorted into the three classes you asked for. All web observations are dated 2026-11-01. V\* means I re-checked the item.

### Official source observations

| Source | Terms | Version evidence | Acquisition facts |
|---|---|---|---|
| **DBLP** | "CC0 1.0 Public Domain Dedication license"; ODC-BY 1.0 secondary; a link is welcomed, not required V\* | Release 2026-10-03, DOI `10.4230/dblp.xml.2026-10-03`; MD5 `cbd329100ea1bbb2873fa2f6d414ea00` V\*; ETag `"41fcb729-65d1396c59225"` V\*; DTD 2023-06-28 | 1,107,081,001 bytes V\*. Live `dblp.xml.gz` is 1,116,087,071 bytes and mutable. The DTD has no `doi` element, and `<author>` has an optional `orcid` attribute |
| **OpenAlex** | "released under a CC0 public-domain license" V\*; citation requested | Manifest date 2026-10-14; combined ETag `"4ecfe2f04ba8ca8b9026f1b86b54fbcc"`; "Each release replaces the bucket contents in place" V\* | 755,513,952,946 bytes JSONL; works 464,765,485 records in 675,298,563,638 bytes; authors 101,066,311 records. "no AWS account needed" V\*. Keyless 10 req/s, free key 30 req/s V\*. List calls $0.10 per 1,000, single entity free V\* |
| **Crossref** | "reusable without restriction, with the exception of abstracts" V\* | 2026 file, 2026-03-17 V\*; torrent DOI `10.13003/nggf-vt1j` V\*; covers "part of March 2026" V\* | 208 GB V\*; Requester Pays bucket `api-snapshots-reqpays-crossref`, ~$18 for 2025 file V\*; "you should use the REST API" for small uses V\*; REST tiers 5, 10, 150 req/s |
| **ORCID** | "available under a Creative Commons CC0 1.0 Universal public domain dedication"; individuals' rights remain V\*; API terms separate, section 4 | Figshare DOI `10.23640/07243.34697766.v1`; published 2026-10-22, modified 2026-10-27 V\*; snapshot 2026-10-13 | 290,958,772,512 bytes in 12 files V\*; summaries 57,290,954,546 bytes, MD5 `a55a16fe0b292bda03cc6016546c8984`; anonymous tier 12 req/s, 25k reads/day per IP V\* |
| **Semantic Scholar** (deferred) | ODC-BY in dataset READMEs; API license mentions CC BY-NC or ODC-BY | Release 2026-10-27 | `/dataset/papers` returns 401 V\*; "requires an API key" |
| **OpenCitations** (optional) | CC0 | Meta June 2026, Index July 2026 | CSV 8.4 GB and 36 GB zipped |

ORCID activities MD5 values, from the figshare record (the first two re-checked):

| File | MD5 |
|---|---|
| `activities_0` | `b4408eaed823afbd42d6a800b01c821c` |
| `activities_1` | `17fd95ff1cd557902e219e6e5e1c3f9c` |
| `activities_2` | `21c7be85e944d8a0a9580e29c617cdaa` |
| `activities_3` | `c350088e3653d51ff7f39467bf338bb1` |
| `activities_4` | `483d5a5c63bc5ec8f8bf88d0d92e41bd` |
| `activities_5` | `99ebd6b33c5d6ed39cbd62fae7550c89` |
| `activities_6` | `87a4b05d567436110b01b916a8c119fa` |
| `activities_7` | `378338721f5d913cb231a0fee0bb114e` |
| `activities_8` | `3d14bdda9e5ebb8c94b0701c99c9bb7f` |
| `activities_9` | `54f6739ed5de832fc32b79df6a39daf6` |
| `activities_X` | `ba665d7d3471ac873d1d7b4ed93d3a1f` |

**Sample redistribution, as observed:** DBLP and OpenAlex are CC0. Crossref is unrestricted except abstracts. ORCID's file is CC0, subject to surviving individual rights. No source publishes SHA-256 values that the agent saw.

### Proposals

These are the subagent's proposals, not facts, and section 1 corrects some of them:
- Pin each release as a source version (C2).
- Sample tiers T0–T4, the byte caps, and the hash-ranked and whole-year selection rules.
- Excluding `abstract_inverted_index` from samples.
- Real T1 repository samples for DBLP, OpenAlex and Crossref, and zero ORCID records (C3).
- The future `datasets/**` artifacts and validation commands.
- OpenCitations as a keyless fifth source.

### Untested assumptions and unverified items

- Anonymous EMR access to the OpenAlex bucket.
- Reader access to old OpenAlex object versions.
- Exact Crossref field names and batch DOI filter limits.
- Crossref polite-pool mechanics and the 2026 Requester Pays key.
- Anonymous figshare file download.
- DBLP download rate limits, homonym suffix format, total record count and DOI coverage.
- All overlap with DBLP.
- Whether 1,000,000 edges is reachable.
- Split behaviour of the gzip input.
- That manifest date and ETag alone identify an OpenAlex release after replacement.
