# Phase 3A: preflight and dataset feasibility report

**Status: Phase 3A assessment complete. Phase 3 is not complete.** Implementation, payload downloads, validation runs (`sbt`, tests, manifest checks) and file changes were all NOT PERFORMED.

**Recommendation:** use DBLP + OpenAlex + Crossref + ORCID, and hold the contract freeze until two pieces of evidence exist: a Spark encoder spike and a real DBLP sample.

Labels used below:
- **V\*** = I re-checked it myself.
- **V** = observed by the subagent only.
- **U** = unverified, with the next step named.

## 1. Git state

| Item | Observed |
|---|---|
| Repository root | `/home/namkhanh/ScholarChain` |
| Branch | `main` (matches expected) |
| HEAD | `c7270331d0036144fdc1c041a2ad003277799d5d` (matches expected) |
| `git status --porcelain=v1 --branch` | `## main...origin/main`, no changes |
| Local `refs/remotes/origin/main` | `c7270331d0036144fdc1c041a2ad003277799d5d` |
| Remote `refs/heads/main` (`ls-remote`, no fetch) | `c7270331d0036144fdc1c041a2ad003277799d5d` |
| Origin URL | `https://github.com/KaynNguyen101205/ScholarChain.git` (no embedded credentials) |

There are no discrepancies. I repeated the check after all delegated work and the result was identical. `.claude/.last-test-run` was not touched: it is still dated 2026-11-01 00:17:06.

## 2. Sources and revisions

| Source | Revision | Result |
|---|---|---|
| `course-project/README.md` | `a139f4a5bbd1a4b434bc017454526fd2482836a4` | Resolves at HEAD, clean. All requested sections read |
| `agent-tutorial/AgenticScalaAppTutorial.md` | `4372cf07b5deab9d3366e5a2ddfff05e3c9c1312` | Resolves at HEAD, clean. Phase 3 read as an example only |
| Project controls | c727033 | `CLAUDE.md`, `docs/agents.md`, four role files, Phase 2 closure and gate records, `build.sbt`, the ledger, compat fixtures, `WireContractSpec` |

## 3. Requirements by authority

| Topic | Instructor spec (binding) | Tutorial (example only) | Project control |
|---|---|---|---|
| Datasets | DBLP plus at least 3 linked in the real pipeline; 5+ is "strong" | None | `dataset-engineer` owns `datasets/**` |
| Records | 20 named records, 6 enums; fields may differ | One `Task` domain | Provenance and schema version on every record |
| Configuration | Env vars plus versioned HOCON or YAML | Env only, no library: **not applicable** | No hardcoded buckets, thresholds or model IDs |
| Source syntax | Not specified | `enum`, `derives`, `given`: **cannot be used in shared source** | Must compile in both `core` and `core212` |
| Contract tests | Domain work order says freeze examples | One suite | Two layers: `modules/core/src/test/**` (`domain-engineer`) and `tests/contracts/**` (`test-engineer`) |
| Evidence | `docs/agent-runs/phase-03/`: prompt, reports, human gate, commit | Commit per phase | No agent self-approves |

Three conflicts need resolving:
- The spec's manifest example hardcodes `s3://scholarchain-raw/...`, but Phase 3 forbids hardcoded buckets. Use `${RAW_BUCKET}`.
- The spec assigns MatchDecision, QueryPlan, EvidenceBundle and AnswerResponse to `domain-engineer`, while `docs/agents.md` gives related artifacts to other owners. See decision 3.
- Spec example configuration values are illustrations (spec:2682). None may become defaults.

## 4. Dataset feasibility matrix

All web reads were on 2026-11-01.

| | DBLP | OpenAlex | Crossref | ORCID | Semantic Scholar |
|---|---|---|---|---|---|
| **Role** | Seed works, bylines, venues | Author candidates, institutions, topics | Independent DOI and byline check | Strongest person-level identifier | Deferred |
| **Sources** | [xml](https://dblp.org/xml/), [DROPS](https://drops.dagstuhl.de/entities/collection/10.4230/dblp.xml) | [snapshot](https://help.openalex.org/access/snapshot/), [sync](https://help.openalex.org/access/sync.md) | [data file](https://www.crossref.org/services/metadata-retrieval/public-data-file/), [bulk](https://www.crossref.org/documentation/retrieve-metadata/bulk-downloads/) | [policy](https://info.orcid.org/public-data-file-use-policy/), [2026 file](https://doi.org/10.23640/07243.34697766.v1) | [datasets API](https://api.semanticscholar.org/api-docs/datasets) |
| **License** | CC0, with ODC-BY 1.0 secondary ([README](https://dblp.org/xml/README.txt)) V\* | CC0 ([pricing](https://help.openalex.org/access/pricing.md)) V\* | Bibliographic metadata is "Facts"; abstracts remain copyrighted ([terms](https://www.crossref.org/documentation/retrieve-metadata/)) V\* | CC0, but individuals' privacy and publicity rights survive V\* | ODC-BY in dataset READMEs V; API license also mentions CC BY-NC, needs review |
| **Sample redistribution** | Supported; link appreciated, not required V\* | Supported; exclude abstracts as a precaution V | Supported **without abstracts** V\* | License permits it; **recommend synthetic only**, attribution and link-back requested V\* | Not selected |
| **Version pin** | Monthly release 2026-10-03, DOI `10.4230/dblp.xml.2026-10-03` V; `dblp.xml.gz` is mutable, do not pin V | Manifest date 2026-10-14 V; next release 2027-01-13 V | 2026 annual file, covering "part of March 2026" V\* | Snapshot 2026-10-13, published 2026-10-22 V\* | Release 2026-10-27 V |
| **Size** | 1,107,081,001 bytes V\*; DTD 13,134 bytes V | 755,513,952,946 bytes JSONL, 586,176,148 records V; differs from help page's ~745 GB, ~626M (unexplained) | 208 GB, ~180M records V\* | 290,958,772,512 bytes in 12 files V\*; summaries 57.3 GB V | Key required for file lists |
| **Bounded route** | One pinned file; **no partial subset possible**, so read all 1.03 GiB, dry-run by default | REST by DOI (batch or single); in-place Parquet for scale | REST by DOI (Crossref's own advice for small uses) V\* | API by known iD | Key needed |
| **Access** | No auth seen for files; HTML pages behind Anubis | No account for the bucket V\*; quarterly V\*; list calls $0.10 per 1,000 V\* | Torrent or Requester Pays (~$18 for 2025 file) V\*; REST 5 or 10 req/s V | Anonymous 12 req/s, 25k reads/day per IP V\* | `/dataset/papers` returns 401 V\* |
| **Integrity** | MD5 and ETag published V; SHA-256 after download | Manifest ETag V; SHA-256 after | SHA-256 after | Per-file MD5 V\* (first two re-checked) | None |
| **Linkage fields** | Key, `ee`-derived DOI, title, author order, optional `orcid` attribute V | `doi`, `ids`, `authorships[].author.id`, `.orcid`, `raw_author_name`, `institutions[].ror` V | DOI; ORCID and ROR when deposited. Exact field names U (read the REST schema) | iD `0000-0000-0000-001X`, DOIs in activities V | DOI, arXiv ID, S2 ID (spec) |
| **Privacy and omissions** | Real names; self-declared errors; `rel` links versions V | 5,000-author cap; list results show only the first 100 authorships; author IDs are algorithmic and merge over time V | Uneven deposits; 7.5 months stale V | Self-asserted; published data "cannot be deleted" V | N/A |

**Overlap with DBLP is UNVERIFIED for every source, and no percentage is stated.** The official figures that exist are source-wide, not DBLP overlap. Measure it with a 1,000-DOI pilot:
- `|D ∩ O| / |D|` by year and record type for OpenAlex and Crossref.
- Found and 404 rates, plus byline-length agreement.
- Distinct iDs found in each source.

**Corrections to the course spec's assumptions:**
- **DBLP has no `doi` element.** The DOI must be derived from possibly multiple `<ee>` values V.
- **OpenAlex is now quarterly and replaces its bucket in place.** "The public bucket holds only the current release" V\*. A pin therefore lasts only until 2027-01-13 unless the manifest and matched subset are retained.
- **OpenAlex's AWS registry page still says "approximately monthly"** V, which conflicts with its own documentation.
- **ORCID's integration guide still lists 2025 as newest** V. The 2026 file is on figshare V\*.

**Remaining UNVERIFIED items and next steps:**

| Item | Next step |
|---|---|
| DBLP copyright, FAQ, statistics and privacy pages, including total record count | Human reads them in a browser (Anubis blocks tools) |
| OpenAlex privacy policy | Human reads it in a browser (returned 403) |
| DBLP homonym suffix format and key stability | Read `dblpxml.pdf` and a real sample |
| Anonymous figshare file download | One HEAD request on a file URL |
| Crossref 2026 object key | Requester Pays listing, only if that route is approved |
| Keyless OpenAlex budget of $0.10/day | Inferred from "10×" a $1 key, not stated. Test before relying on it |

## 5. Recommended portfolio

| Slot | Choice | Why |
|---|---|---|
| Mandatory seed | **DBLP** 2026-10-03 | Durable, DOI-versioned release |
| Enrichment | **OpenAlex** 2026-10-14 | Authors, institutions and topics under CC0 with no account |
| Enrichment | **Crossref** 2026 + REST | Independent DOI evidence, keyless |
| Enrichment | **ORCID** 2026 | Identity evidence, with data minimization |

Semantic Scholar is deferred because its files need an API key, which is a human account step, and Crossref fills that slot without one. OpenCitations is the best keyless fifth source: CC0 V, citation context but no identity data. The fifth is optional and adds no core value for coauthorship.

**One improvement over the subagent's plan:** single-entity OpenAlex GETs by DOI are listed as free V\*, and they should return full authorship lists V. At 10 req/s, 100,000 lookups take about 2.8 hours. That avoids both the list-call budget and the 100-authorship truncation. Any separate limit on single GETs is U, so a small pilot should come first.

### Sample bounds, proposed before any download

| Tier | Location | DBLP | OpenAlex | Crossref | ORCID | Output cap | Kind |
|---|---|---|---|---|---|---|---|
| T0 | Repository | ≤20 | ≤20 | ≤20 | ≤20 | 64 KiB per file | **Synthetic**, fictional people |
| T1 | Repository, if approved | ≤200 | ≤200 | ≤200, no abstracts | **0** | 2.5 MiB total | **Real** sample |
| T2 | S3 or ignored local path | 5,000 | ≤5,000 records | ≤5,000 requests | ≤1,000 iDs | 50 MiB | Real |
| T3 | S3 | ≥100,000 | Matching DOIs | ≤100,000 requests | ≤25,000 reads/day | 5 GiB | Real |
| T4 | S3 | Full release | In-place Parquet | Only if needed | Only if approved | Human bound | Real |

- **Selection:** T1 and T2 rank by `sha256("scholarchain-sample-v1|2026-10-03|" + dblpKey)` within year strata and keep whole bylines. T3 takes whole years backward from the latest complete year, because thinning would break collaboration history.
- **Script limits:** every script needs a call cap and must abort on a size or ETag mismatch.
- **Scale risk:** whether DBLP yields 1,000,000 edges is unverified. Measure distinct pairs after download; a shortfall requires instructor approval.

## 6. Contract and configuration inventory

**Record coverage: 20 of 20 confirmed.** The spec gives field samples for 7. The other 13 are name-only, some with partial hints. All 6 required enums are inventoried, with graph node and edge classes proposed as two more.

Full field responsibilities for all 20 records are in the `domain-engineer` report. Its coverage matrix and per-record detail aren't reproduced here, but the conclusions that matter are below. The most important shortfalls in the spec's samples:

| Record | Shortfall |
|---|---|
| MatchDecision | Missing source record ID, rules fired, model or prompt version, timestamp, provenance |
| ResearcherMetrics | No provenance or metric version |
| AnswerClaim | No provenance, and `verificationStatus` is a String |
| CoauthorEdge | No edge ID or time window |
| EvidenceItem | No evidence type, and `workId` is mandatory although metric evidence has no work |

**Findings that change the plan:**

| Finding | Check | Consequence |
|---|---|---|
| A `Long` serializes as a JSON number at or below 2^53 and as a **string** above it | V\* (2.12 bytecode: threshold constant 9007199254740992) | One field can change type. Bound counts to 2^53 |
| upickle accepts unknown keys and omits defaults | V (partly observed; behaviour U until compiled) | Require strict rejection; no case-class defaults |
| Scala `String.compareTo` and Spark's UTF-8 ordering disagree | V\* for U+FF5E vs U+1F600 encoding order; Spark bytecode V | Use one unsigned UTF-8 comparator |
| No record has ever passed through a Spark SQL encoder | V\* (no `Encoders`, `toDS` or `.as[` in the Spark compat spec) | Spike before the freeze |
| Phases 4 and 5 need types beyond the 20 | V\* (MatchCandidate at spec:1147, 1213) | MatchCandidate, RunManifest and others must be added |
| `ce1` worked hash example `c639d1ca...` | V\* (reproduced) | The construction is implementable; it isn't a default |

**Proposed stable IDs, all pending approval.** `H` is the first 128 bits of SHA-256 over length-prefixed UTF-8 fields, as lowercase hex.

| ID | Formula |
|---|---|
| Work | `<source>:<sourceId>`, else `scw1:H(source, normalizedTitle, year, authorSequence)` |
| Researcher | `<externalNamespace>:<id>` when validated, else `scr1:H(anchorKey)`, with `supersededIds` aliases |
| Coauthor edge | `ce1:H(a, b, windowStart, windowEnd, identityPolicyVersion, graphPolicyVersion)` |
| Chunk or profile | `chk1:H(entityId, sourceVersion, documentType, ordinalOrEmpty, textHash)` |
| Graph edge | `ge1:H(edgeClass, endpoints, policyVersion, sourceEvidence)` |
| Evidence | `ev1:H(evidenceType, subjectId, payloadRef, dataRunIdOrEmpty, textHashOrEmpty)` |
| Run | `run-H(job, commit, dirtyFlag, configDigest, inputs, versions, executionLabel)`, timestamps excluded |

**Pair ordering:** strict `a < b` by unsigned UTF-8 bytes. Self-pairs are forbidden in CoauthorEdge.

**Unresolved mentions:**
- CoauthorPairCandidate holds mention IDs only.
- CoauthorEdge holds canonical researcher IDs only.
- AuthorshipRecord is the single bridge between them, with `researcherId = None` unless a MatchDecision is ACCEPTED.
- PublicationTeam counts all mentions, so team sizes don't shrink.

**Configuration:**
- **Format and library:** HOCON through `com.typesafe:config`. It is pure Java, so one artifact serves both variants, and version 1.4.9 is already cached. Whether that version is current is U.
- **Why not SnakeYAML:** it has no env interpolation, and it carries higher classpath risk because Hadoop pins its own version.
- **Loading:** explicit file parsing, not `ConfigFactory.load()`, and no `reference.conf` in core.
- **Precedence, highest first:** environment variable, then `<environment>.conf`, then the versioned base file.
- **No defaults:** there are no code defaults. A missing required value stops startup, naming the variable and never its value.
- **Dependency risk:** a new core dependency flows into both job jars. EMR classpath conflict is U until the jar inventory that Phase 2 already requires.

**JSON decisions, safe to adopt:**
- `Option` writes an explicit null with the key present.
- Enums use bare strings with hand-written codecs, no `$type`, and an unknown value is a decode failure.
- Maps are written sorted.
- NaN and infinities are rejected.
- `schemaVersion` is checked before decode against an exact allowlist.
- Validation is a separate step returning errors, not constructor exceptions, so bad records reach reject output instead of aborting jobs.
- Canonical JSON is never an ID input.

**Tests needed:**

| Layer | Owner | Coverage |
|---|---|---|
| `modules/core/src/test/**`, both variants | `domain-engineer` | Golden per record, ID vectors, all six validation rules, Long and Double boundaries, config precedence. **This is the only proof of 2.12 parity**, because `contractTests` uses Scala 3 only |
| `tests/contracts/**` | `test-engineer` | Independent wire copies and ID vectors computed outside Scala |
| `modules/spark/src/test/**` | `spark-engineer` | Encoder and Parquet round trip |

Remaining UNVERIFIED until compiled in both variants: `Option` with a missing key, the `allowUnknownKeys` annotation, the sort flag, `-0.0`, and all encoder behaviour.

## 7. Proposed stages

| Stage | Work | Owner | Validation | Gate |
|---|---|---|---|---|
| **3B** | Record ownership rulings; add config key and dependency; ignore raw-data cache path; run the encoder spike | `factory-engineer`, `build-engineer`, `spark-engineer` | `validate-agent-files.sh`, `sbt check` | Human ratification and restart, `code-reviewer` |
| **3C** | Manifest, license notes, schema notes, dry-run scripts, T0 synthetic fixtures | `dataset-engineer` | `validate_manifest.py`, `bash -n`, `py_compile`, size-cap check | Manifest review; no invented source facts |
| **3D** | Approved bounded retrieval (T1, T2, pilots); fill observed sizes and SHA-256; measure overlap; confirm DBLP suffix and key rules | `dataset-engineer` | `gzip -t`, `sha256sum -c`, `md5sum -c` | Human approval before, evidence review after |
| **3E** | Records, enums, IDs, validators, config loader, goldens in both variants | `domain-engineer` | `sbt check` | `code-reviewer` |
| **3F** | Independent contract tests; full phase review; evidence archive | `test-engineer`, `code-reviewer`, orchestrator | `sbt check` with exact counts | Human gate, commit recorded |

3D precedes 3E because the ID grammars depend on real DBLP evidence. Work orders for 3B and 3E must state the build variant and compatibility requirement. `xmllint` and `pdftotext` are absent locally, while PyYAML 6.0.1 is present. So DTD validation in 3C or 3D needs either an approved install or a Python alternative.

This Phase 3A order and report were terminal-only, so they aren't yet archived under `docs/agent-runs/phase-03/`. The spec requires that, and 3F should capture them.

## 8. Network, download, installation and cost

| Item | Performed in 3A | Future implication |
|---|---|---|
| Payload downloads | None | DBLP 1.03 GiB, free |
| Installations and project MCP | None | `xmllint` optional; a new sbt dependency may need Maven access |
| Network | Documentation, listing pages, HEAD requests | T3 Crossref about 2.8–5.6 hours; ORCID capped at 25k reads/day |
| Spend | $0 | OpenAlex list calls $0.10 per 1,000, single GETs free; **T4 scans 700+ GiB on EMR, cost not estimated and needs a human bound** |
| AWS and Terraform | None | S3 storage needed from T2 unless a local ignored path is used |

## 9. Deviations from the work order

- **`dataset-engineer` strayed from its order in four small ways:**
  - One POST to the figshare search API, returning unrelated items.
  - A `Mozilla/5.0` user agent on four ORCID requests, all of which returned 403.
  - `curl -o /dev/null` for status checks, which wrote no file.
  - A guessed figshare query that returned unrelated articles.
  No payload was fetched and no credentials were sent.
- **Blocked or embedded content:** OpenAlex documentation contains instructions addressed to AI agents about requesting a key using the user's email. They were ignored, and no email was sent. DBLP's Anubis pages were not bypassed.
- **`domain-engineer` made one false statement:** it said the spec directory isn't a git repository. It is, clean at a139f4a, so disregard its caveat. It also disclosed that Python or the JVM may have used brief system temp storage.
- **Orchestrator:** I ran `javap` on cached jars, and made one GET and one HEAD to re-check facts. I also used `-o /dev/null` for one status check.

## 10. Human decisions needed before implementation

| # | Decision | Recommendation |
|---|---|---|
| 1 | Approve the four-dataset portfolio and pins? A fifth source? | Approve; no fifth now |
| 2 | Allow real T1 samples with real names in the repository? | Yes for DBLP, OpenAlex and Crossref metadata; synthetic only for ORCID |
| 3 | Rule on overlaps: match decision schemas, query plans, evidence bundles, REST models, rejected-record formats | Shared shapes in core; logic in the named module; recorded by `factory-engineer` |
| 4 | Owner and path for versioned config files (current ownership gap) | Base files under `modules/core/src/main/resources`; decide the owner for environment files |
| 5 | Personal-data position: retention, and the ORCID "non-commercial" terms for a course project | Keep iD, needed names and work IDs only; confirm with the instructor |
| 6 | Accept stable ID formulas: researcher scheme and external-ID precedence, work ID, hash, edge policy inputs, graph edge evidence, evidence ID, run ID, pair order | Accept as proposed. **ORCID-first precedence is your choice.** The work-ID choice can double-count conference and preprint versions until work resolution |
| 7 | HOCON in core with `com.typesafe:config`? | Yes |
| 8 | Approve the wire rules: 2^53 bound, `weightedDegree` as Long, strict unknown-field rejection, schema version on all 20 records | Yes |
| 9 | Allow supporting types beyond the 20, and JSON Lines between Hadoop and Spark? | Yes |
| 10 | Run the encoder spike before the freeze, and accept its fallback? | Yes: `Enumeration` if it passes, wire strings if not |
| 11 | Authorize 3D: DBLP download, tier caps, optional API keys or a Crossref contact address | Approve T1 and T2 first. Keyless where possible |
| 12 | Read the gated DBLP and OpenAlex pages in a browser | Do this before the manifest is reviewed |

Coverage policy for unresolved identities (provisional identities, and what the metrics count) can wait for gold-set evidence, because the schema supports all three options.

```text
STATUS: COMPLETE (Phase 3A assessment only; Phase 3 not complete)
OWNER: orchestrator, with dataset-engineer and domain-engineer assessments
WORK ORDER: Phase 3A read-only preflight and dataset feasibility assessment
FILES CREATED: NOT PERFORMED, none
FILES MODIFIED: NOT PERFORMED, none
COMMANDS RUN: git read-only commands and ls-remote; curl documentation GET and HEAD requests; WebFetch; javap on cached jars; inline Python arithmetic and tool checks. Full URL list is in the dataset-engineer report. No sbt.
TEST RESULTS: NOT PERFORMED
VALIDATION RESULTS: NOT PERFORMED. Git state re-verified clean and unchanged after delegated work.
ASSUMPTIONS: Subagent-only observations are labelled V rather than V*.
RISKS: OpenAlex pin expires 2027-01-13 unless a subset is retained; DBLP edge yield unknown; identity churn; work-version double counting; Spark encoders unproven; EMR classpath unknown; personal data handling undecided.
MANUAL ACTION REQUIRED: Decisions 1 to 12 in section 10.
BLOCKED-ON OWNER: Human, for section 10 decisions
BLOCKED-ON EVIDENCE: Unresolved ownership overlaps, config path gap, and retrieval authorization. 3B and later cannot start until these are decided.
NEXT GATE: Human review of this report, then a separate 3B work order.
```
