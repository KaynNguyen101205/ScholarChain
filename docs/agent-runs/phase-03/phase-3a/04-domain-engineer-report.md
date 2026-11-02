# Phase 3A-DOMAIN: contract and configuration decision inventory

Status: COMPLETE as an inspection order. All 9 items are answered. Implementation, validation runs, and file changes: NOT PERFORMED.

## 0. Reading conventions and the findings that matter most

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

## 1. Coverage matrix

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

## 2. Enums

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

## 3. Stable IDs and pair ordering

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

## 4. Unresolved mentions versus canonical researchers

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

## 5. Configuration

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

## 6. JSON and Spark decisions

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

## 7. Validation rules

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

## 8. Tests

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

## 9. Dependency boundary implications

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

## Decisions for the human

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

## Safe to adopt without separate approval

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

## Report contract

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
