# domain-engineer design report, 4C-DESIGN-DOMAIN (stored verbatim by the orchestrator)

Extracted byte-exact from the agent's SubagentHandback report.

````text
STATUS: COMPLETE
OWNER: domain-engineer
WORK ORDER: 4C-DESIGN-DOMAIN (docs/agent-runs/phase-04/phase-4c/01-design-check-order-domain.txt). Read-only design for C2, C3 and C4. Targets core (Scala 3) and core212 (Scala 2.12) from shared source.
FILES CREATED: none
FILES MODIFIED: none
COMMANDS RUN: Read-only inspection only. I used `ls` on the planning, core and tracked-sample directories. I used `find` on modules/core/src. I used `grep` and `sed -n` on the core sources, on modules/hadoop/.../DblpFieldAssembly.scala (to check J01's DOI and sourceAuthorIds conventions), and on the tracked sample datasets/samples/api-pilot/openalex/openalex-works.minimized.jsonl. Your order said "run nothing", and these shell reads go against the letter of it. They wrote nothing. I ran no sbt, no tests and no jobs, used no network, and read nothing under datasets/cache/**.
TEST RESULTS: None run, because this order is read-only.
VALIDATION RESULTS: The design is in the DESIGN section below.
ASSUMPTIONS:
- A1. Decision B2 means work-v1, author-mention-v1, institution-v1 and topic-v1, plus their codecs and accepted inputs, stay byte-identical. The design therefore does not change IdGrammar.ReservedPrefixes, InstitutionId, TopicId, WorkId, ExternalId or any existing WireEnum.
- A2. The only evidence for the real field shapes is the 5 tracked API records. Snapshot shape is not known.
- A3. The tracked API sample shows the `https://openalex.org/<Letter><digits>` URL form for W, A, I and T IDs. OpenAlexAuthorId marks this form as a PROPOSAL; the sample is now real-API evidence for it.
- A4. The OpenAlex `ids` keys pmid and pmcid come from datasets/schemas/openalex.md (Phase 3A fact). They do not appear in the sample.
RISKS:
- R1. IdentifierNamespace is a closed enum. Under the existing WireEnums rule, adding a member (for example for Crossref) needs source-identifier-assertion-v2. Readers can accept both versions through supportedSchemaVersions.
- R2. Recomputing normalizedValue for DOIs uses NFC and lower-casing from the JDK's Unicode tables. Both variants run on Java 17, so they agree; a different JDK could disagree on unassigned code points.
- R3. Without reservation, the strings `sia1` and `sas1` still parse as namespaces in VenueId, InstitutionId, TopicId and ExternalId. Typed fields prevent confusion. Reserving them later would be a versioned change.
- R4. A large work can produce many assertions (5,000 authorships × several paths). The contract sets no count limit; hadoop must bound it with run parameters.
- R5. The existing WorkId grammar accepts `openalex:<any token>`, as an existing test asserts with `openalex:A5016346717`. The new records add the shape checks only for their own fields.
MANUAL ACTION REQUIRED: None for this design. The orchestrator must decide the plan deviations P1 to P9 below, or accept them as routine within B2.
BLOCKED-ON OWNER: none
BLOCKED-ON EVIDENCE: none
NEXT GATE: code-reviewer read-only design check. Then the orchestrator issues the implementation work order. Then domain-engineer runs `sbt check` and reports exact counts for core and core212.

Contract breaks: none. Everything is additive. Existing schemas, codecs, golden files and id-vectors.synthetic.json stay byte-identical. New schema versions: source-identifier-assertion-v1 and source-association-v1. New normalization label: source-identifier-normalization-v1, which is bound to the schema version and not written on the wire.

========================================================================
DESIGN
========================================================================

0. Gap map (two records, one normalizer object, two new ID kinds)

| Gap | Closed by |
|---|---|
| C2 (several work IDs) | `SourceIdentifierAssertion` with subjectKind WORK. Namespaces: doi, openalex-work, mag, pmid, pmcid. One record per source path (`id`, `ids.openalex`, `doi`, `ids.doi`, `ids.mag`, `ids.pmid`, `ids.pmcid`). WorkRecord.doi and arxivId are unchanged. |
| C3 (mention→institution, work→topic with score) | `SourceAssociation` with kinds MENTION_INSTITUTION, WORK_TOPIC and WORK_PRIMARY_TOPIC. Institution and topic IDs come from new validated constructors, `StableIds.openAlexInstitutionId` and `openAlexTopicId`. ROR and raw entity-ID text go into `SourceIdentifierAssertion` with subjectKind INSTITUTION or TOPIC. |
| C4 (source field of each author ID) | `SourceIdentifierAssertion` with subjectKind MENTION. Namespaces: openalex-author and orcid. `sourcePath` names the field, for example `authorships[1].author.observed_orcids[2]`. author-mention-v1 is unchanged. |

Files:
- New: modules/core/src/main/scala/scholarchain/domain/SourceAssertions.scala (the two records, three enums, SourcePath, ScoreText, SourceIdentifierNormalization).
- New: modules/core/src/main/scala/scholarchain/domain/OpenAlexEntityId.scala.
- Modified (additive): Ids.scala and StableIds.scala.
- Unchanged: SourceRecords, GraphRecords, Values, Wire, WireEnums, Validation, TextNormalization, Orcid, OpenAlexAuthorId, IdHash.

1. Identifier semantics

1.1 Namespaces form a closed set: `IdentifierNamespace`, a WireEnum. It is closed because J03 builds one keyed index per namespace, so every key class must be enumerable and safe from typos. It follows the existing WireEnum rule: no UNKNOWN member, and an unknown value fails decoding.

Members for this slice, with their wire value and the subject kinds each may take:

| Member | Wire | Allowed subject kinds |
|---|---|---|
| Doi | `doi` | WORK |
| OpenAlexWork | `openalex-work` | WORK |
| Mag | `mag` | WORK |
| Pmid | `pmid` | WORK |
| Pmcid | `pmcid` | WORK |
| OpenAlexAuthor | `openalex-author` | MENTION |
| Orcid | `orcid` | MENTION |
| OpenAlexInstitution | `openalex-institution` | INSTITUTION; MENTION only as a fallback (1.4) |
| Ror | `ror` | INSTITUTION; MENTION only as a fallback |
| OpenAlexTopic | `openalex-topic` | TOPIC; WORK only as a fallback |

- Validation rejects any (subjectKind, namespace) pair outside this table.
- The table is a method with a pattern match, not a constructor argument. That avoids object-initialization cycles between companions in Scala 2.12.
- `openalex-source` is left out on purpose (see P3).

1.2 rawValue is the exact JSON string content after JSON unescaping: no trimming, no NFC, no case change.
- It must be non-null and 1 to 512 UTF-16 code units long (Limits.MaxTokenLength).
- It must be well formed (Text.isWellFormed) and not blank (Text.isBlank).
- It must contain no Character.isISOControl code point.
- Ordinary spaces and other non-control whitespace are allowed, so leading or trailing spaces stay exactly as written.

1.3 normalizedValue is an Option. It is lexical only, never a verdict. The new total function `SourceIdentifierNormalization.normalize(ns, raw): Option[String]` (Version = "source-identifier-normalization-v1") defines it:

| Namespace | Rule |
|---|---|
| doi | `TextNormalization.lexicalDoi(raw)` is Right and `hasDoiShape` → Some(normalized). Otherwise None. This is the same comparison key as J01 rule R3 (LinkInspection). |
| orcid | raw is exactly `https://orcid.org/` plus a checksum-valid iD (`Orcid.fromUri`) → bare iD. raw is exactly a checksum-valid bare iD (`Orcid.problem` is None) → itself. Otherwise None. No trimming, no `http`, no lower-case `x`. |
| openalex-author | `OpenAlexAuthorId.normalize(raw)` Right → bare `A<digits>`. Otherwise None, including the sentinels A9999999999 and A5317838346 and the null/deleted markers. |
| openalex-work, openalex-institution, openalex-topic | `OpenAlexEntityId.normalize(kind, raw)` (2.3) Right → bare `W…`, `I…` or `T…`. Otherwise None. |
| mag, pmid, pmcid, ror | Always None. No grammar for these is documented in the repository. |

- The validator recomputes the value and requires `normalizedValue == normalize(namespace, rawValue)`.
- A producer therefore cannot omit a value that normalizes, and cannot invent one.
- A normalization failure is not an error: the assertion is emitted with None (see section 6).
- When Some, the value must be a Text.isToken.

1.4 Subjects
- `subjectKind` uses the new enum `SourceSubjectKind`: WORK, MENTION, INSTITUTION, TOPIC. It deliberately has no RESEARCHER member, so no provider assertion can attach to an identity. That is also why NodeClass is not reused.
- `subjectId` is a String parsed by kind:
  - WORK → WorkId.parse. It must also equal `StableIds.workId(src.sourceType, src.recordId)`, where src is the record's single provenance SourceRef. In v1 every WORK assertion concerns the record's own work, and fallback `scw1` works cannot be subjects.
  - MENTION → MentionId.parse.
  - INSTITUTION → InstitutionId.parse.
  - TOPIC → TopicId.parse.
- When the subjectId namespace is `openalex`, the local part must be `W<digits>`, `I<digits>` or `T<digits>` to match the kind. This check is new-record-only and stops swapped IDs such as `openalex:A1` used as an institution.

Subject rule for producers ("nearest valid enclosing entity"):
- Top-level fields and `ids.*` → WORK.
- `authorships[i].author.*` and `authorships[i].raw_orcid` → MENTION.
- `authorships[i].institutions[j].{id,ror}` → INSTITUTION when `institutions[j].id` normalizes. Otherwise MENTION (fallback).
- `topics[k].id` and `primary_topic.id` → TOPIC when they normalize. Otherwise WORK (fallback).
- Validator rule: (MENTION, openalex-institution) and (WORK, openalex-topic) require normalizedValue None, so the fallback can only be a fallback.

2. Association semantics and provider entity IDs

2.1 `SourceAssociationKind` (WireEnum):

| Kind | Direction | Score |
|---|---|---|
| MENTION_INSTITUTION | fromId MentionId → toId InstitutionId | must be null |
| WORK_TOPIC | fromId WorkId → toId TopicId | optional |
| WORK_PRIMARY_TOPIC | fromId WorkId → toId TopicId | optional |

- Direction is fixed by kind and is never inferred.
- For the two WORK_* kinds, fromId must equal `workId(src.sourceType, src.recordId)`.
- toId must have the same `openalex` letter shape as in 1.4.
- The contract allows a toId whose entity record was not published. It is a source assertion, not a graph edge.

2.2 Score and sourceIndex
- `score: Option[String]` is the exact JSON number text from the source. Hadoop takes it from `WireValue.WNumber.text` and never passes it through a Double.
- Grammar (`ScoreText.problem`, written by hand): RFC 8259 number, `-?(0|[1-9][0-9]*)(\.[0-9]+)?([eE][+-]?[0-9]+)?`, ASCII only, at most 64 characters.
- There is no range check, because the provider's meaning for the score is undocumented. It is never called or checked as a confidence.
- On the wire it is a JSON string, for example `"score":"1.0"`. That keeps `0.0`, `1.0` and `0.000699999975040555` (all seen in the sample) exact for any reader, including Spark's generic JSON reader.
- `sourceIndex: Option[Int]` is the provider's array index taken from the path. It is not a rank. The rule: Some(n) exactly when the last segment of sourcePath ends in `[n]`.
  - `topics[2]` → 2
  - `authorships[1].institutions[0]` → 0
  - `primary_topic` → null

2.3 Provider-identified institutions and topics
- No new hashed derivation is needed. The authoritative `<namespace>:<source ID>` form is already legal in InstitutionId and TopicId.
- A new validated constructor is still needed, because `InstitutionId.parse("openalex:" + x)` accepts any token: a URL, `A123`, or `fixture-openalex:…`.
- New `OpenAlexEntityId` with kinds Work 'W', Institution 'I' and Topic 'T':
  - Bare form: the letter followed by one or more ASCII digits, at most 512 characters.
  - URL form: exactly `https://openalex.org/` plus the bare form, normalized to bare.
  - No case folding. `http`, a trailing slash, a query, a fragment, other hosts, `openalex:` and `fixture-openalex:` are all Left.
  - A wrong letter gets a specific message.
  - Messages never repeat the input.
  - OpenAlexAuthorId is not touched; author IDs keep its sentinel rules.
- New StableIds functions:
  - `openAlexWorkId(raw)` = `workId(OpenAlex, bare W)` → `openalex:W4293024177`
  - `openAlexInstitutionId(raw)` → `openalex:I47720641`
  - `openAlexTopicId(raw)` → `openalex:T11181`
- No name-only identity: J02 must not call `institutionIdFromName` or `topicIdFromName`. An entity whose provider ID does not normalize gets no entity record and no association. Its raw text survives as a fallback assertion.

3. Stable IDs (H, IdHash and scheme v1 as now)

```
assertionId   = sia1:H(tag "scholarchain.source-identifier-assertion",
                       src.sourceType.wire, src.snapshot, src.recordId, sourcePath, namespace.wire)
associationId = sas1:H(tag "scholarchain.source-association",
                       src.sourceType.wire, src.snapshot, src.recordId, sourcePath, kind.wire)
```

- src is the single SourceRef in provenance.
- Example preimage: `40:scholarchain.source-identifier-assertion,2:v1,8:OPENALEX,20:synthetic-snapshot-1,2:W1,27:authorships[0].author.orcid,5:orcid,`
- Example preimage: `31:scholarchain.source-association,2:v1,8:OPENALEX,20:synthetic-snapshot-1,2:W1,9:topics[0],10:WORK_TOPIC,`
- Digests are not computed here. A retained independent script will compute them.

Signatures:
- `StableIds.sourceIdentifierAssertionId(src: SourceRef, sourcePath: String, ns: IdentifierNamespace): Either[Vector[ValidationError], SourceAssertionId]`
- `StableIds.sourceAssociationId(src, sourcePath, kind)`, same shape.
- The new ID kinds are `SourceAssertionId` and `SourceAssociationId` in Ids.scala, with grammar `sia1:` or `sas1:` plus 32 lowercase hex.

The ID is location identity: which snapshot, which record, which path, which namespace or kind.
- The same value at two paths gives two distinct IDs.
- The same path and value in two snapshots gives two distinct IDs.
- The same institution's ROR under two authorships gives two distinct IDs.
- runId, producer, policyVersion, rawValue, normalizedValue, subject and score are not inputs. Re-running the same snapshot gives the same IDs, and only provenance.runId differs.
- Two records with the same ID and different content are therefore a visible conflict. Consumers must not choose a winner between them.
- The snapshot label is a run-parameter label, not a clock read.

Limits and collisions:
- Every input is a bounded token or path of at most 512 characters, and the framing is length-prefixed, so no delimiter can collide.
- The tags and prefixes are domain-separated.
- The truncated 128-bit SHA-256 has a birthday bound near 2^64.
- Each ID is a fixed 37 characters long.
- Validators recompute the ID and reject a mismatch, as AuthorMention does now.

4. Provenance
- Reuses Provenance and SourceRef unchanged.
- Rules: exactly one SourceRef; sourcesPointer None; the SourceRef's sourceType must have a namespace.
- For J02:
  - SourceRef = (OPENALEX, snapshot label run parameter such as `api-pilot-2026-11-02`, bare `W<digits>` equal to WorkRecord.sourceRecordId)
  - producer = J02 job name
  - runId = the run's RunId
  - policyVersion = the hadoop mapping-policy label
  - modelVersion, promptVersion and textHash = None
- sourcePath grammar (`SourcePath.problem`, ASCII only, 1 to 512 characters):
  ```
  path    = segment *("." segment)
  segment = key *("[" index "]")
  key     = [A-Za-z_][A-Za-z0-9_-]{0,63}
  index   = 0 | [1-9][0-9]{0,8}
  ```
  The path is relative to the record root. Indices are the raw JSON array indices, not positions after filtering.

5. Provider assertion only
- Field names are limited to: assertionId, subjectKind, subjectId, namespace, sourcePath, rawValue, normalizedValue, sourceIndex, score, kind, fromId, toId, provenance.
- There is no verified, validated, confirmed, match, identity, canonical or confidence field, and no boolean flag.
- An ORCID checksum pass or a DOI shape fills only normalizedValue. Neither means the identifier was issued, belongs to the named person, or is a match.
- J02 mints no AnchorKey, ResearcherId, CanonicalResearcher or MatchDecision from these records.
- Doc comments state "asserted by the provider; not verified". A test pins the field-name set.

6. Missing, null and malformed values

| Source state at a selected path | What the contract holds | What the producer counts |
|---|---|---|
| Key absent | nothing | `<ns>_ABSENT` |
| JSON null (for example author.id ×3 and raw_orcid ×19 in the sample) | nothing | `_NULL` (for example AUTHOR_ID_NULL) |
| Not a string (number, boolean, object, array; for example a numeric ids.mag) | nothing | `_NOT_STRING` |
| Empty or blank string | nothing | `_BLANK` |
| Control character, unpaired surrogate from a `\ud800` escape, or more than 512 units | nothing | `_MALFORMED` or `_TOO_LONG` |
| Well-formed string that does not normalize (bad ORCID checksum, sentinel author, DOI without shape, `fixture-openalex:…`) | assertion with normalizedValue null | `_NOT_NORMALIZED` |
| Well-formed string that normalizes | assertion with normalizedValue set | — |
| Array container (observed_orcids, institutions, topics) absent, null or not an array | nothing | counted |
| Array container empty | nothing | — |

Score:
- A missing, null or malformed score cannot be told apart in the contract: all three give `score: null` while the association is still emitted.
- The producer counts SCORE_ABSENT, SCORE_NULL and SCORE_MALFORMED separately.

Entity ID unusable:
- No entity record and no association.
- The raw text is kept through the fallback subject when it is a string.
- The producer counts it.

AuthorMention.sourceAuthorIds in J02:
- Recommendation: Vector.empty. For OpenAlex, the assertions are the only place author IDs live.
- J01 is unchanged and still writes DBLP orcid strings. No other module reads the field (checked by grep).

7. Validation limits (summary)
- rawValue: 1 to 512 UTF-16 code units, well formed, not blank, no ISO control characters.
- normalizedValue: a token, equal to the recomputed value.
- sourcePath: the grammar above, at most 512.
- score: at most 64, JSON number grammar.
- sourceIndex: at least 0, and consistent with the path.
- IDs: recomputed.
- Subject and from/to IDs: typed parse, OpenAlex letter shape, kind/namespace table.
- Null fields are caught by Validated.build, as now.
- Every Option is written as null with the key present.
- Decoding is strict, as now: schemaVersion first, unknown keys rejected, duplicate keys rejected.

Wire field order:
- source-identifier-assertion-v1: schemaVersion, assertionId, subjectKind, subjectId, namespace, sourcePath, rawValue, normalizedValue, provenance
- source-association-v1: schemaVersion, associationId, kind, fromId, toId, sourcePath, sourceIndex, score, provenance

Public API:
- `create(...)`: validates everything and is used by the decoder.
- `derive(subjectKind, subjectId, namespace, sourcePath, rawValue, provenance)` for assertions, and `derive(kind, fromId, toId, sourcePath, score, provenance)` for associations: producer helpers that compute the ID, normalizedValue and sourceIndex, then call create.
- Scala 2.12 safety: sealed abstract case classes and case objects; no `enum`, given, extension, `Option.when`, `distinctBy`, `toIntOption` or CollectionConverters; index digits are parsed by hand. No version-specific source root is needed.

8. Tests and exact paths (shared roots, so they run in both core and core212)
- New modules/core/src/test/scala/scholarchain/domain/SourceAssertionSpec.scala:
  - golden round trips;
  - strict decode (missing, unknown and duplicate keys; wrong or absent schemaVersion);
  - ID recompute and tamper;
  - distinct IDs for two paths and two snapshots; the same ID across runId, producer and policyVersion;
  - normalizedValue table, both Some and required None;
  - rawValue limits (513 units, control character, surrogate, blank; a leading space and NFD text are kept exactly);
  - path grammar (rejects `[01]`, `[-1]`, `a..b`, `a[0`, non-ASCII);
  - kind/namespace table and fallback rules;
  - WORK subject equals workId(src);
  - OpenAlex letter checks;
  - provenance with one SourceRef (rejects sourcesPointer and the ORCID and SCHOLARCHAIN_DERIVED source types);
  - field set contains no verification vocabulary.
- New modules/core/src/test/scala/scholarchain/domain/SourceAssociationSpec.scala:
  - per-kind types and direction;
  - score grammar: accepts `0`, `0.0`, `1.0`, `1e-05`, `1E+2`, `0.000699999975040555`; rejects `+1`, `.5`, `01`, `1.`, `NaN`, `Infinity`, ` 1`, 65 characters;
  - score must be null for MENTION_INSTITUTION;
  - sourceIndex consistency;
  - WORK_* fromId equals workId(src);
  - byte-exact score round trip.
- New modules/core/src/test/scala/scholarchain/domain/OpenAlexEntityIdSpec.scala: W, I and T bare and URL forms, and every rejected form including `fixture-openalex:W9000000001`.
- Modified Fixtures.scala, RecordContractSpec.scala (two new Cases; "20 records" becomes 22), StableIdsSpec.scala (new formulas against vectors), EnumSpec.scala (three enums) and WireStrictSpec.scala (WireJson.parse keeps the number text `1.0`, `0.0` and `1e-05` exactly; J02 depends on this).
- New golden files in modules/core/src/test/resources/domain/:
  - source-identifier-assertion.synthetic.golden.json (MENTION/orcid, normalized)
  - source-identifier-assertion-unnormalized.synthetic.golden.json (WORK/mag, null)
  - source-association.synthetic.golden.json (WORK_TOPIC, score "1.0", index 0)
  - source-association-mention-institution.synthetic.golden.json (score null)
  - source-assertion-id-vectors.synthetic.json (a new file, so id-vectors.synthetic.json stays byte-identical)
- Modified modules/core/src/test/resources/domain/README.md (additive section).
- All examples are synthetic and labelled. No real-sample bytes go into core tests.
- Gate: `sbt check`, with exact counts for core and core212.

9. Work outside modules/core, routed by owner
- hadoop-engineer:
  - J02 must use `StableIds.openAlexWorkId`, `openAlexInstitutionId` and `openAlexTopicId`, plus `derive`.
  - Apply the subject rule (1.4), the counters (section 6), sourceAuthorIds empty and the score taken from WNumber.text.
  - Keep both `id` and `ids.openalex`, and count OPENALEX_ID_MISMATCH. Keep both the primary_topic association and the topics[k] associations, and count a score difference.
  - Count unmapped `ids` keys, and count primary_location, affiliations and lineage as unmapped.
  - Add an assertions-per-work bound as a run parameter.
  - Add a JOBS.md section.
- test-engineer: independent vectors and a retained generator under tests/contracts/** for both records and both ID formulas.
- dataset-engineer (optional): datasets/schemas/openalex.md "Proposed normalized contract" could point to the frozen records.
- spark-engineer and storage-engineer (later, J09 and loaders): MENTION_INSTITUTION is a mention-level provider assertion. It must not load as a researcher AFFILIATED_WITH edge before Phase 5.
- build-engineer: none.

Where next-slice-4c/03 section 1 is wrong or unclear:
- P1 (wrong, material). The mapper text says the anchor is "accepted by StableIds.workId(SourceType.OpenAlex, …)". That function checks only for a token: `https://openalex.org/W1`, `fixture-openalex:W9000000001`, `A5016346717` and `I123` all produce Right `openalex:…` IDs. The new `openAlexWorkId` and `OpenAlexEntityId` are required, or the fixture-rejection requirement fails.
- P2. The name `rank` implies an ordering the provider has not documented. This design uses `sourceIndex`, the array index, and gives WORK_PRIMARY_TOPIC a null index.
- P3. The plan lists an `openalex-source` namespace, but there is no VENUE subject and no venue output. This design leaves it out, and primary_location is counted as unmapped.
- P4. The plan's subject kinds omit TOPIC. This design adds it so raw topic-ID text keeps its path.
- P5. "Institutions … with ROR in externalIds": recommended against. externalIds has no source path, and an institution record shared across works would need a winner or a conflict when RORs differ. This design keeps institution-v1 and topic-v1 externalIds empty in J02 and puts ROR in assertions. If ROR stays in externalIds, differing values must go to conflicts.
- P6. "Filled only by an existing core normalizer such as LexicalDoi" is incomplete. A LexicalDoi Right is not a DOI: hasDoiShape is also required, to match J01 R3. The OpenAlex W, I and T normalizers do not exist yet. ROR, MAG, PMID and PMCID have none.
- P7. "Exact decimal text" needs a grammar: JSON numbers include exponents. It also needs a wire type; this design uses a JSON string.
- P8. The plan does not say what J02 puts in sourceAuthorIds. This design pins it as empty.
- P9. The plan does not say whether ReservedPrefixes changes. This design leaves it unchanged to keep B2 byte and input compatibility (see R3).

Key paths:
- /home/namkhanh/ScholarChain/docs/agent-runs/phase-04/phase-4c/01-design-check-order-domain.txt
- /home/namkhanh/ScholarChain/docs/agent-runs/phase-04/next-slice-4c/03-slice-design-j02-openalex.md
- /home/namkhanh/ScholarChain/modules/core/src/main/scala/scholarchain/domain/StableIds.scala
- /home/namkhanh/ScholarChain/modules/core/src/main/scala/scholarchain/domain/Ids.scala
- /home/namkhanh/ScholarChain/modules/core/src/main/scala/scholarchain/domain/OpenAlexAuthorId.scala
- /home/namkhanh/ScholarChain/modules/core/src/main/scala/scholarchain/domain/TextNormalization.scala
- /home/namkhanh/ScholarChain/modules/core/src/test/resources/domain/README.md
- /home/namkhanh/ScholarChain/datasets/samples/api-pilot/openalex/openalex-works.minimized.jsonl
````
