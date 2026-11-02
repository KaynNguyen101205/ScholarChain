# Phase 3F design decisions (orchestrator, under the human work order)

Authority: `00-work-order.txt` (sha256 da517c1a549e4273a5db4aa1ac1ec86fa4ea42569c5a0d4764ec64affa189a75).
The order says to "choose practical typed fields", to implement the assignment's stable-ID principles, and to reuse uPickle.
Where the order does not fix a detail, the orchestrator picked the option below, drawn from the Phase 3A inventory
(`../phase-3a/04-domain-engineer-report.md`, "PROPOSAL" labels). Each pick is a **decision delegated by the human work order**,
not a human-reviewed decision, and the final report lists the ones the human should confirm. Nothing here claims a human read
the assignment sections. The pinned assignment copy is `~/cs441-reference/course-project/README.md` (that directory is not a git
repository, so the pin `a139f4a` is **unverified**; the sections were read at the line ranges: entity linkage 516-560, core data
model 562-640, graph model 642-669, Phase 3 1051-1105, configuration 2629-2683).

## D0. Wire and validation conventions
- Every record has `schemaVersion: String`, value `<record-kebab>-v1` from a per-record exact allowlist. Required on all 20 records,
  including Provenance and embedded AuthorMention (repetition accepted).
- Every record except Provenance has a required `provenance: Provenance`. Provenance is a non-recursive leaf.
- No case-class default values. `Option` writes JSON `null` with the key present. Collections are always present (`[]` when empty).
- Missing keys rejected. Unknown keys rejected. Blank required strings rejected. `Some("")` rejected.
- Schema version is checked first, so a missing/blank/malformed/future/other-record version gives a precise failure.
- One validator per record, used by BOTH the decode path and the constructor/factory path. A decoded invalid value fails with
  the same errors as a constructed invalid value.
- Counts and years: `Long` counts must satisfy `0 <= n <= 2^53` (so the wire is always a bare JSON number). Years in a plausible
  integer range chosen by the engineer and documented; windows require `startYear <= endYear`.
- Doubles: confidence/score fields must be finite. Confidence in `[0.0, 1.0]`, NaN and infinities rejected. Do not rely on `-0.0` text.
- Maps are written with sorted keys. Enums are bare JSON strings with an explicit wire value, hand-written codecs, no `$type`, no
  `UNKNOWN` member; an unknown wire value is a decode failure.
- Shared source roots must compile on Scala 2.12.18 and 3.3.9: no `enum`, `given`, `derives`, braceless syntax, `extension`, opaque
  types, or Scala-3-only APIs; use `Vector`, `implicit val`, `macroRW` only where proven in both variants.

## D1. Enums (wire value = the listed upper-case string)
- SourceType: DBLP, OPENALEX, OPENCITATIONS, CROSSREF, ARXIV, ORCID, SEMANTIC_SCHOLAR, S2ORC, PAPERS_WITH_CODE (spec 441-449 dataset names;
  constant spelling is a proposal) plus SCHOLARCHAIN_DERIVED, USER_QUERY (invented, for generated and runtime records).
- MatchOutcome: ACCEPTED, REJECTED, UNRESOLVED, CONFLICT (spec 531-534, verbatim).
- EvidenceType: TEXT_CHUNK (spec 2503) plus METRIC, GRAPH_PATH, GRAPH_EDGE, WORK_RECORD, SEMANTIC_SUMMARY, IDENTITY_MATCH (invented).
- CollaborationMetric: DISTINCT_COAUTHOR_COUNT (spec 2407) plus PUBLICATION_COUNT, TOTAL_COAUTHOR_OCCURRENCES,
  AVERAGE_COAUTHORS_PER_PAPER, MAXIMUM_COAUTHORS_ON_ONE_PAPER, WEIGHTED_DEGREE, BRIDGE_SCORE, CORENESS (invented spellings from spec 71-76, 613-627).
- QueryOperation: RESEARCHER_RANKING, MAXIMUM_TEAM_SIZE, DIRECT_COAUTHORS, SHORTEST_PATH, COMPONENT_LOOKUP, COMMUNITY_COMPARISON,
  BRIDGE_RANKING, TEMPORAL_COMPARISON, TOPIC_FILTER, INSTITUTION_FILTER, VENUE_FILTER, SEMANTIC_EXPLANATION (spec 1503 meaning, spelling invented).
- VerificationStatus: VERIFIED, PARTIALLY_SUPPORTED, UNSUPPORTED, CONFLICTING (spec 1546, verbatim).
- NodeClass: Researcher, AuthorMention, Work, Venue, Institution, Topic, TextChunk, DatasetSnapshot (spec 644-651).
  EdgeClass: AUTHORED, RESOLVES_TO, COAUTHORED_WITH, PUBLISHED_IN, AFFILIATED_WITH, HAS_TOPIC, DERIVED_FROM, SUPPORTED_BY (spec 655-662).
  EdgeClass carries `directed`; COAUTHORED_WITH is undirected (spec 664). Citation edges are not added (optional enrichment, spec 666).
- Invented members must be marked as proposals in the code docs and the report.

## D2. Hashing and framing
- Preimage framing: a domain tag, then each field as `<utf8ByteLength>:<utf8 bytes>,`, starting with `<tag>` and a scheme version. An absent
  optional field is the zero-length field `0:,`. Delimiter joining and canonical JSON are not used. Doubles, timestamps, wall clocks and
  JSON text never enter a preimage.
- Hash: SHA-256 via `java.security.MessageDigest` (no new dependency). ID output uses the first 128 bits as 32 lowercase hex characters.
  Text hashes stay full: `sha256:<64 lowercase hex>`.
- All formulas live in one object with golden vectors (preimage bytes + hash) shared by both variants' tests and independently
  recomputed by the contract tests (ideally with a non-Scala tool such as Python's hashlib).

## D3. ID formulas (versioned prefix = scheme version)
- Work: `<namespace>:<sourceId>` when the source record has an authoritative ID (e.g. `dblp:<key>`; namespace is the lowercase source wire name);
  otherwise fallback `scw1:H(source, normalizedTitle, year, authorSequence)`.
- Mention: `mnt1:H(workId, position, rawName)`.
- Researcher: a validated canonical external identifier, else `scr1:H(anchorKey)`. Supported external namespaces at this stage:
  `orcid` (format plus checksum validation, ISO 7064 mod 11-2 as published by ORCID, not re-verified online this stage) and `openalex`
  (author id grammar only if `datasets/schemas/openalex.md` documents it; otherwise the namespace is rejected, not guessed). Semantic Scholar and
  other grammars are not accepted as canonical until documented. Precedence when several validated IDs exist: ORCID, then OpenAlex (human to confirm).
  `scr1` means scheme version, not the entity-resolution policy version. A displayed or normalized name is never an identity input by itself:
  `anchorKey` is a stable source author key supplied by the caller and the formula rejects a bare normalized display name where a key is required
  (the engineer documents how the API prevents name-only identity).
- Coauthor edge: `ce1:H(researcherA, researcherB, windowStartYear, windowEndYear, policyVersion)` with `researcherA < researcherB`.
- Graph edge: `ge1:H(edgeClass, from, to, policyVersion, sourceEvidence)`; undirected classes use canonical endpoint order; for COAUTHORED_WITH
  `sourceEvidence` is the coauthor edge ID (it embeds the window); for other classes it is a digest of the sorted source record IDs.
- Chunk or profile: `chk1:H(entityId, sourceVersion, documentType, ordinalOrEmpty, textHash)`.
- Evidence: `ev1:H(evidenceType, subjectId, payloadRef, runIdOrEmpty, textHashOrEmpty)`; the query ID and the score are not inputs.
- Evidence bundle: `evb1:H(queryId, sorted evidenceIds)`. MatchDecision: `md1:H(sourceId, targetId, policyVersion, runId)`.
- Venue / Institution / Topic: the source namespace and ID when available, else `scv1:` / `sci1:` / `sct1:` + hash of the documented inputs.
- Run: `run-<32 lowercase hex>` from 16 bytes of fresh entropy. Formatting (bytes to string, and the grammar check) is a pure deterministic
  function. Allocation is a separate component with an injectable entropy source (default `java.security.SecureRandom`). A RunId is allocated once
  and held as a value; codecs only read and write it and never allocate. No timestamp is an input. The downloader's local `dblp-run-...` scheme
  is not touched. (This deliberately differs from the Phase 3A "content hash plus label" proposal because the order requires fresh entropy.)
  An immutable run manifest is a later stage and is not one of the 20 records.

## D4. Pair ordering
- One comparator in core: unsigned lexicographic comparison of UTF-8 bytes (equals code point order), not `String.compareTo`
  (UTF-16 code units), because Spark SQL compares UTF-8 bytes. Strict `a < b` for CoauthorEdge, CoauthorPairCandidate (mention IDs) and
  undirected GraphEdge. Equality (self-pair) is invalid; reversed input is invalid where canonical input is required. Provide a
  canonicalize function that sorts a pair and rejects equal endpoints. Test endpoint swap, multibyte IDs and the U+FF5E vs U+1F600 case.
- CoauthorEdge holds canonical researcher IDs only (a mention ID in `researcherA`/`researcherB` is rejected); CoauthorPairCandidate holds
  mention IDs only. AuthorshipRecord is the bridge: `researcherId` is Some only with an ACCEPTED resolution; UNRESOLVED and CONFLICT keep it None.

## D5. Record shapes (practical fields; the engineer finalizes names but keeps these responsibilities)
See Phase 3A section 1 for the field responsibilities. Key choices: WorkRecord keeps the spec sample plus `schemaVersion` and a typed
`source: SourceType`; AuthorMention has no researcher ID; CanonicalResearcher has `externalIds`, `identityBasis`, `identityConfidence`,
`supersededIds`; PublicationTeam `teamSize` equals the mention count; CoauthorEdge adds `edgeId`, `windowStartYear`, `windowEndYear`
with `start <= first <= last <= end` and bounded deterministic `representativeWorkIds` (the bound is configuration, not core);
ResearcherMetrics adds provenance, window, `componentSize`, bridge measure name, unresolved-coverage counts and `weightedDegree: Long`
(sum of integer counts; human to confirm); MatchDecision adds every field the entity-linkage policy requires (source record ID, target ID,
features, rules fired, model or prompt version when applicable, confidence, decision, reason codes, ISO-8601 UTC timestamp, run ID, policy
version, provenance); EvidenceItem adds `evidenceType` and makes `workId` optional; AnswerClaim has an enum `verificationStatus`, optional
uncertainty and provenance; AnswerResponse carries a bounded `ResearcherAnswer` (a minimal nested value type, validated, not a Map wrapper).
Provenance (leaf): schemaVersion, non-empty `sources: Vector[SourceRef(sourceType, snapshot, recordId)]` or a pointer for aggregates,
`runId`, optional `policyVersion`, `modelVersion`, `promptVersion`, `textHash`; at least one of policy/model/prompt version is required when the
producer is a policy or model (the validator rule is documented). Runtime retrieved text is data, never instructions.

## D6. Configuration
- Library: `com.typesafe:config` (pure Java, one artifact for both variants), added only through build-engineer with an exact pinned version and a
  cited primary source. No custom HOCON parser. Config loading lives in `modules/core` (core is the only module shared by hadoop, spark and
  services) as typed case classes plus a loader; no AWS, Hadoop, Spark, HTTP or model clients.
- Precedence, highest first: environment overrides, then the selected versioned file, then documented safe defaults. The environment is an
  injected `Map[String, String]`; the loader never reads `System.getenv`, system properties, `reference.conf` or `application.conf`
  (core ships no `reference.conf`, because assemblies concatenate them). Typesafe `ConfigFactory.load()` is not used. The map from environment
  variable names to config paths is an explicit, documented, tested table (spec-example names such as `RAW_BUCKET` where the spec gives them).
- Required values with NO default (missing or blank stops startup, listing every missing name, never a value): bucket names, Neptune endpoint,
  vector bucket, model IDs, matching-policy version and thresholds, graph window, bridge parameters, AWS Region/account-specific values.
  The assignment's example numbers (0.93, 0.35, 0.65, 12000, ...) are examples, not defaults, and must not appear as shipped defaults; tests use
  obviously labelled placeholders. "Documented safe defaults" are limited to non-environment, non-evaluated values the engineer lists and justifies.
- `configVersion` is validated against an allowlist like record schema versions. Config holds secret names only, never values; a test rejects
  secret-looking keys. No real AWS credentials, buckets, endpoints or model accounts are needed to run tests.
- Where environment-specific `.conf` files would live is an OWNERSHIP GAP (docs/agents.md assigns no path): this stage ships only loader code,
  safe-default resource(s) under `modules/core/src/main/resources/` that are not named `reference.conf`/`application.conf`, and test fixtures under
  `modules/core/src/test/resources/`. The report must flag the gap for a human/factory-engineer decision.

## D7. Open decisions the human should confirm (carried to the final report)
External-ID precedence (ORCID > OpenAlex); work-ID namespace spelling; `weightedDegree` as `Long`; single `policyVersion` in the coauthor edge
ID; invented enum members; run ID by entropy (not content hash); 2^53 count bound; strict unknown-key rejection; where versioned config files live;
whether unresolved-mention coverage (U1/U2/U3) policy stays out of core (it does here); the pin `a139f4a` of the assignment copy.
