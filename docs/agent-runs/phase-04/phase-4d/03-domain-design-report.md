# domain-engineer design report, 4D-DESIGN-DOMAIN (stored verbatim by the orchestrator)

Extracted byte-exact from the agent's SubagentHandback report.

````text
STATUS: COMPLETE
OWNER: domain-engineer
WORK ORDER: 4D-DESIGN-DOMAIN, the read-only C5 design check (docs/agent-runs/phase-04/phase-4d/01-design-check-order-domain.txt)
FILES CREATED: none
FILES MODIFIED: none
COMMANDS RUN: none. I used Read only, with no shell. Grep and Glob are not in my tool set here, so I read files by known path.
TEST RESULTS: none. Nothing was compiled or run, because this is a design check.
VALIDATION RESULTS: not applicable. Read-only.
ASSUMPTIONS:
- A1. J03 reads DBLP data only from J01 `works` (work-v1, mentions embedded), through `PublicationGate.open`. It reads OpenAlex data only from J02 `assertions`, through `openSource`. It does not read OpenAlex work-v1 fields, so nothing is observed twice.
- A2. In J01 `dblp-slice-v1`, `AuthorMention.sourceAuthorIds` holds only the DBLP `orcid` attribute, copied exactly (4B2 `01-frozen-design.md` §5). Core cannot check this. Hadoop must bind it to (DBLP, `dblp-slice-v1`).
- A3. Each J03/J04 run reads one snapshot per source. Hadoop enforces this. The contract tolerates more, but extra snapshots would pad groups with a work agreeing with itself.
- A4. I did not read the Phase 4A plan text. It exists only in a session transcript outside the repository, and `01` cites it but does not quote the C5 names. The names `exact-identifier-observation-v1`, `exact-identifier-group-v1` and `exact-conflict-v1` come from this work order.
- A5. I did not read `ConfigComponents.scala`. For D4 I rely on `next-slice-4c/01`, which quotes it.
RISKS:
- R1. The binding between a MENTION subject and its record holds only at rest, as RR4 says. The validators cannot prove that `authors[i]`'s mention ID belongs to the record, or that an observation's `rawValue` equals the assertion's `rawValue`.
- R2. RR5 carries over: the new prefixes `eio1`, `eig1` and `exc1` are not reserved prefixes.
- R3. RR8 carries over: DOI keys depend on the JDK's Unicode tables. Mitigation: J03 recomputes every key from raw text within one run.
- R4. `openalex-author` groups can be very large (prolific authors), so the oversize path is the normal case for them at scale.
- R5. Real DBLP–OpenAlex DOI overlap is selection-biased. The OpenAlex allowlist was built from DBLP (`02`), so it supports no linkage-yield claim.
- R6. Group IDs are content-addressed. The same key with different members gets a new ID, by design.
MANUAL ACTION REQUIRED: none for this check. Human confirmation is needed only for the rename in DESIGN §9 (P3) and, if wanted, the proposed conflict kinds.
BLOCKED-ON OWNER: none
BLOCKED-ON EVIDENCE: none
NEXT GATE: code-reviewer design review of this DESIGN. After that come domain-engineer implementation and `sbt check` on both core and core212, then test-engineer's independent vectors.

DESIGN

0. Scope and invariants
- The change is additive. A new file, `ExactIdentifiers.scala`, holds three records plus a separate registry, `ExactIdentifierContracts`. `Ids.scala` and `StableIds.scala` get additive changes only.
- `DomainContracts` stays at 20 records. `SourceAssertionContracts`, `source-identifier-assertion-v1`, `source-association-v1`, every existing codec and golden file, `id-vectors.synthetic.json` and `PublicApiContractSpec` stay byte-identical. There is no contract break and no affected consumer.
- The existing `IdentifierNamespace`, `SourceSubjectKind` and `SourcePath` are reused unchanged, so their wire values are unchanged.
- Schema versions:
  - `exact-identifier-observation-v1`;
  - `exact-identifier-group-v1`;
  - `exact-identifier-conflict-v1`, renamed from the plan's `exact-conflict-v1` for consistency (see §9 P3).
- These versions are bound to `source-identifier-normalization-v1`. Changing the normalization needs new versions of the assertion record and of these records.

1. Observation record, `ExactIdentifierObservation` (J03 output)

Fields, in wire order after `schemaVersion`:
- `observationId: ExactObservationId`: `eio1:<32 hex>`.
- `namespace: IdentifierNamespace`: one of the indexable namespaces in §2.
- `normalizedValue: String`: required token. Must equal `SourceIdentifierNormalization.normalize(namespace, rawValue)`.
- `subjectKind: SourceSubjectKind`: must equal `IdentifierNamespace.primarySubject(namespace)`.
- `subjectId: String`: checked with `SourceAssertionRules.subjectProblem(kind, id, Some(source))`. A WORK subject must be the record's own authoritative work. A `scw1` fallback work therefore cannot be observed.
- `originKind: ExactObservationOrigin`. A closed enum with two values:
  - `SOURCE_ASSERTION`: the origin record is `source-identifier-assertion-v1`;
  - `WORK_FIELD`: the origin record is `work-v1`.
- `sourceAssertionId: Option[SourceAssertionId]`. Present exactly when `originKind` is SOURCE_ASSERTION, and it must equal `StableIds.sourceIdentifierAssertionId(source, sourcePath, namespace)`. This is checkable at rest, because every `sia1` input is in the observation.
- `sourcePath: String`, in the `SourcePath` grammar:
  - SOURCE_ASSERTION: the assertion's provider path.
  - WORK_FIELD: a path relative to the work-v1 record root, and only these shapes:
    - `sourceUrls[j]` with namespace `doi`;
    - `authors[i].sourceAuthorIds[k]` with namespace `orcid`.

  I chose work-v1 paths over author-mention-v1 paths on purpose. A mention's SourceRef is its work's DBLP key, so a mention-relative path such as `sourceAuthorIds[0]` would collide across mentions of the same work.
- `rawValue: String`: the exact text that was normalized, checked by `SourceAssertionRules.rawValueProblem`.
- `originRunId: RunId`: the J01 or J02 run that published the origin record.
- `provenance: Provenance`:
  - `SourceAssertionRules.singleSource`: exactly one SourceRef (the origin record's), no `sourcesPointer`, and a dataset source;
  - `policyVersion` required; `modelVersion` and `promptVersion` must be None;
  - `producer` and `policyVersion` are set by Hadoop, not by core.

Origin rules for J03 (Hadoop):
- OpenAlex: one observation per J02 assertion whose namespace is indexable and whose `normalize` result is Some.
- DBLP DOI: one observation per `work.sourceUrls[j]` whose `normalize(Doi, value)` is Some. The `rawValue` is the exact `ee`/`url` text.
  - Cross-check: if `work.doi == Some(d)`, the set of DOI keys from that work must be exactly `{d}`, or the run is FAILED. This ties J03 to R3 without a second DOI policy.
  - A MULTI_DOI_WORK then surfaces as a visible `MULTIPLE_VALUES_ON_SUBJECT` conflict instead of disappearing.
- DBLP ORCID: one observation per `authors[i].sourceAuthorIds[k]` whose `normalize(Orcid, value)` is Some. This applies only under (DBLP, `dblp-slice-v1`). Any other policy is counted and not interpreted.

Eligibility:
- Only values whose `normalizedValue` exists can be observed. `create` makes an unnormalized observation impossible.
- Unnormalized values are excluded and counted, not represented. Examples: a bad ORCID checksum, OpenAlex sentinels and the `null`/`deleted` markers, `fixture-openalex:*`, a non-DOI link, and a DOI over 512 characters. Hadoop counts them as `NOT_NORMALIZED_<NS>`, plus `DBLP_LINK_NOT_DOI`. The evidence stays in J02 `assertions` and J01 `sourceUrls`/`sourceAuthorIds`.
- There is no fixture namespace. Fixture-prefixed IDs never normalize. Synthetic records that use real-shaped values, such as the documented example ORCID iD, are marked by the run's evidence class, never by the contract.
- If J03's recomputed `normalize` differs from J02's stored `normalizedValue`, that is `NORMALIZATION_DRIFT`, and the run is FAILED.

Stable ID:
```
eio1:H(sourceType, snapshot, recordId, originKind, sourcePath, namespace)
tag "scholarchain.exact-identifier-observation", scheme v1, IdHash framing
```
- This is location identity, as for `sia1`. The order's tuple (record, subject, namespace, value, path) is unique because subject and value are functions of the location.
- A repeat with the same ID and the same bytes is DUPLICATE. The same ID with different bytes fails the job (`OBSERVATION_ID_COLLISION`), as J02 treats a repeated assertion ID.
- The ID has no run, time or value input.

2. Namespace separation
- Indexable in this slice: `doi` (WORK), `openalex-work` (WORK), `orcid` (MENTION) and `openalex-author` (MENTION).
- Not indexable:
  - `mag`, `pmid`, `pmcid`, `ror` and `openalex-ids-other` never normalize.
  - `openalex-institution` and `openalex-topic`: the subject ID is built from the value (`openalex:I<v>`), so two distinct subjects can never agree on a key. They are association targets (C3), not join keys. This exclusion is a PROPOSAL. Hadoop counts these as `NOT_INDEXED_<NS>`.
  - arXiv and S2: no accepted output carries them. `arxivId` is None in both producers, and `IdentifierNamespace` has no member for either. Adding one needs a new assertion schema version, or a separate enum.
- Which subjects share a key: `subjectKind == primarySubject(namespace)` is enforced at `create`. So a DOI or OpenAlex work key joins only WORK subjects, and an ORCID or OpenAlex author key joins only MENTION subjects. The fallback subjects belong to non-indexable namespaces only.
- Why no cross-namespace collision is possible:
  - The key is the pair (namespace wire, normalizedValue).
  - Every ID hash frames the namespace as its own length-prefixed field.
  - The text form for Hadoop map keys is `<namespace wire>|<normalizedValue>`. It is unambiguous because the namespace comes from a closed set with no `|`, so the first `|` always splits correctly even when a DOI contains `|`.
  - The value grammars also happen to be disjoint, but the design does not rely on that.

3. Group record, `ExactIdentifierGroup` (J04 output)

One record per key that is agreed on by at least 2 distinct subjects, or that is oversize. A key with a single subject is not a group. It is counted (`SINGLE_SUBJECT_KEYS`) and stays in the observation output.

Fields:
- `groupId: ExactGroupId` (`eig1`)
- `namespace`
- `normalizedValue`
- `subjectKind`
- `memberCount: Long`, checked with `Errors.count` and at least 2
- `memberDigest`: `sha256:<64 hex>`
- `memberLimit: Int`: the run parameter in force, recorded in the record. Core requires only `>= 2`, which is structural, not a threshold.
- `oversize: Boolean`
- `members: Vector[ExactGroupMember(observationId, source: SourceRef, subjectId)]`
- `provenance`

Rules:
- `oversize == (memberCount > memberLimit)`.
- When not oversize:
  - `members.size == memberCount`;
  - members are strictly ascending by observationId under `UnsignedUtf8`, which also makes them distinct;
  - members cover at least 2 distinct subjectIds;
  - the digest is recomputed and checked;
  - `provenance.sources` equals the distinct member SourceRefs, sorted by (sourceType, snapshot, recordId) in unsigned UTF-8.
- When oversize:
  - `members == []`. The record means "members not listed; key-scoped conflicts may not have been evaluated". It is never a truncated list, and always comes with a counter;
  - `provenance.sources == []` and `sourcesPointer = observations-by-group:<groupId>`.
- `memberDigest = "sha256:" + hex(SHA-256(IdHash.preimage("scholarchain.exact-identifier-group-members", "v1", sorted distinct observationIds)))`.
  - Core provides the Vector function and an incremental builder (`ExactMemberDigest.Builder`) that refuses out-of-order input. Hadoop can then stream an oversize group in bounded memory.
  - Hadoop needs a secondary sort on observationId for this. A buffered reducer bounded by `maxGroupValues` would fail instead of reporting oversize.
- Stable ID: `eig1:H(namespace, normalizedValue, memberCount, memberDigest)`, tag `scholarchain.exact-identifier-group`.
  - It is content-addressed and has no run input.
  - `memberLimit` is not an input, so the same members give the same ID whether or not they are listed.

4. Conflict record, `ExactIdentifierConflict` (J04 output)

Fields:
- `conflictId: ExactConflictId` (`exc1`)
- `kind: ExactConflictKind`
- `namespace`
- `subjectKind`
- `sourceType`
- `snapshot`
- `recordId: Option[String]`
- `subjectIds: Vector[String]`
- `normalizedValues: Vector[String]`
- `observationCount: Long`, at least 2
- `memberDigest` (tag `...-conflict-members`)
- `memberLimit`
- `oversize`
- `observationIds`: strictly ascending; `[]` when oversize
- `provenance`: the involved SourceRefs, or the pointer `observations-by-conflict:<conflictId>` when oversize

Every conflict lies within one source snapshot. A cross-source disagreement cannot be seen without deciding that two records are the same work or person, and that would be a match.

The kinds form a closed set. Applicability is a core method, `applies(kind, namespace)`.

| Kind | Exact definition | Shape | Namespaces | Basis |
|---|---|---|---|---|
| `MULTIPLE_VALUES_ON_SUBJECT` | One (subjectKind, subjectId) has observations with at least 2 distinct normalizedValues in one namespace | `recordId` Some; `subjectIds` = [s]; `normalizedValues` at least 2, sorted and distinct, `[]` if oversize | all 4 indexable | PROPOSAL, grounded in accepted rulings: R3 `MULTI_DOI_WORK`, 4C `MULTI_ORCID_CANDIDATE`, `IDS_OPENALEX_DIFFERS` |
| `KEY_ON_MULTIPLE_RECORDS_OF_ONE_SNAPSHOT` | A key is observed on at least 2 distinct records of one (sourceType, snapshot) | `recordId` None; `normalizedValues` = [v]; `subjectIds` at least 2 | `doi`, `openalex-work` | PROPOSAL: a work identifier is expected once per record within a snapshot |
| `KEY_ON_MULTIPLE_SUBJECTS_OF_ONE_RECORD` | One record has a key on at least 2 distinct subjects | `recordId` Some; `normalizedValues` = [v]; `subjectIds` at least 2 | `orcid`, `openalex-author` | PROPOSAL: two byline positions carrying one person identifier |

- Not adopted: "the same key on different subject kinds". The §2 rule makes it impossible, so such data is a create or decode rejection, not a conflict.
- A key-scoped conflict does not remove the key's group. Both are published, and no winner is chosen.
- Stable ID: `exc1:H(kind, namespace, sourceType, snapshot, recordId|"", subjectId|"", normalizedValue|"", observationCount, memberDigest)`, tag `scholarchain.exact-identifier-conflict`. Present values are non-empty tokens, so the empty field `0:,` is unambiguous.
- "Duplicate" means the same key on the same subject more than once, such as `doi` plus `ids.doi`, or two `ee` links. Hadoop counts this. It is neither a conflict nor a group by itself.
- The assignment requires only "exact matches and exact conflicts" plus "duplicate or conflict counters" (`README.md:1138`, `:2225`). It defines no conflict kinds, so all three kinds are proposals.

5. Semantics and vocabulary
- An observation or a group means identifier agreement only. Neither is an identity, a match, a MatchCandidate or a MatchDecision, and neither creates or names a researcher.
- The records have no field or wire key containing verified, validated, confirmed, confidence, score, identity, canonical, resolved, match, decision, winner, sameAs or researcher. `SourceSubjectKind` has no RESEARCHER.
- No core API takes these records and returns a `ResearcherId`, `ExternalId` or `MatchDecision`.
- ORCID and OpenAlex-author groups stay provider-asserted: the members come from OpenAlex assertions or a DBLP attribute, and a checksum is only lexical.
- A DOI group of a DBLP work and an OpenAlex work does not say they are the same work.
- Tests enforce these rules (§7).

6. Validation, Unicode, strict decoding, both variants
- Limits: tokens are at most 512 UTF-16 units; `SourcePath` is at most 512 characters with a closed index grammar; counts are Longs from 0 to 2^53; version labels go through `Errors.versionLabel`; no Double appears anywhere.
- Path-shape checks are written by hand, with no regex. Messages never repeat the input.
- Unicode:
  - every ID is ASCII;
  - DOI values are NFC, lower case and well formed;
  - unpaired surrogates and ISO control characters are rejected;
  - all sorting uses `UnsignedUtf8`, never UTF-16 `compareTo`;
  - hashes are over UTF-8 in `IdHash` framing.
- Strict decoding comes from the existing `WireCodec`:
  - the schema version is checked first, against an exact allowlist;
  - unknown keys, duplicate keys and missing keys are rejected, and a null must still have its key;
  - integers are read by value;
  - the decoder goes through `create`.
- Both variants:
  - sealed abstract classes, case objects and `sealed abstract case class` with `create`;
  - tables written as pattern-match methods;
  - no Scala 3 `enum`, `given`, `Option.when`, `distinctBy`, `toIntOption`, `scala.util.Using` or CollectionConverters;
  - Java `MessageDigest` only;
  - shared roots only, with no `scala-3` or `scala-2.12` root.

7. Tests and exact paths

domain-engineer, all under `/home/namkhanh/ScholarChain/modules/core`.

New files:
- `src/main/scala/scholarchain/domain/ExactIdentifiers.scala`: the 3 records, `ExactGroupMember`, the 2 enums, the rules, `ExactMemberDigest` and `ExactIdentifierContracts`.
- `src/test/scala/scholarchain/domain/ExactIdentifierObservationSpec.scala`
- `src/test/scala/scholarchain/domain/ExactIdentifierGroupSpec.scala`
- `src/test/scala/scholarchain/domain/ExactIdentifierConflictSpec.scala`
- Goldens and vectors in `src/test/resources/domain/`:
  - `exact-identifier-observation-assertion.synthetic.golden.json`
  - `exact-identifier-observation-work-field.synthetic.golden.json`
  - `exact-identifier-group.synthetic.golden.json`
  - `exact-identifier-group-oversize.synthetic.golden.json`
  - `exact-identifier-conflict-multiple-values.synthetic.golden.json`
  - `exact-identifier-conflict-records.synthetic.golden.json`
  - `exact-identifier-conflict-subjects.synthetic.golden.json`
  - `exact-identifier-id-vectors.synthetic.json`
- `tools/gen_exact_identifier_goldens.py`

Additive edits only:
- `Ids.scala`: `ExactObservationId`, `ExactGroupId`, `ExactConflictId`. Not reserved prefixes.
- `StableIds.scala`: `exactIdentifierObservationId`, `exactIdentifierGroupId`, `exactIdentifierConflictId`, `exactMemberDigest`.
- `Fixtures.scala`, `StableIdsSpec.scala`, `EnumSpec.scala`, `WireStrictSpec.scala`, and `src/test/resources/domain/README.md`.

Test cases:
- Happy paths for both origins.
- Each rejection:
  - missing or extra source, a pointer, model or prompt versions present, no policy version;
  - a non-indexable namespace: `mag`, `ror`, institution, topic or `ids-other`;
  - a wrong subject kind, a WORK that is not the record's work, a bad mention grammar;
  - a `normalizedValue` mismatch, or a value that does not normalize (a bad ORCID checksum, a sentinel, a `fixture-openalex:` ID, an over-long DOI);
  - a WORK_FIELD path shape (`doi`, a leading zero, a wrong namespace for the path);
  - `sourceAssertionId` present when it must be absent, absent when required, or mismatched;
  - an `observationId` mismatch.
- Group and conflict rules: member order and duplicates, the 2-distinct-subject rule, the count, oversize lists, the digest recomputed, provenance equality, the builder against the Vector function, out-of-order input refused, the per-kind shape and the `applies` table.
- Unicode: an NFC non-ASCII DOI, the 512 and 513 limits, surrogates, controls.
- Strict decode: unknown, missing and duplicate keys, a bad version, wrong types.
- Golden byte round trips.
- Vocabulary scans: wire keys checked against the forbidden list above, and reflection that no method returns `ResearcherId` or `MatchDecision`.
- Regression: `DomainContracts.records.size == 20` and `SourceAssertionContracts` unchanged.
- Gate: `sbt check` on core and core212.

Outside `modules/core`, with owners:
- test-engineer:
  - `tests/contracts/src/test/scala/scholarchain/contracts/ExactIdentifierContractSpec.scala`
  - `tests/contracts/src/test/resources/contracts/exact-identifier-vectors.independent.json`
  - `tests/contracts/tools/gen_exact_identifier_vectors.py`
  - adversarial J03/J04 tests under `tests/adversarial/hadoop/**`
  - `PublicApiContractSpec` stays unchanged.
- hadoop-engineer:
  - the J03 and J04 jobs, reading inputs through the gate;
  - the DBLP interpretation table bound to (DBLP, `dblp-slice-v1`);
  - the one-snapshot-per-source rule;
  - the R3 cross-check and the drift check;
  - a secondary sort for the streaming digest;
  - `memberLimit` and other bounds as run parameters recorded in the manifest;
  - counters (DUPLICATE, CONFLICT, NOT_NORMALIZED_*, NOT_INDEXED_*, SINGLE_SUBJECT_KEYS, OVERSIZE_EXACT_GROUP, collision);
  - completion and gate for J03/J04 runs;
  - the `JOBS.md` sections.
- build-engineer: none expected. No dependency or source root changes.

Evidence (from the accepted 4B2 and 4C records; I read no cache):
- Real data can show only logic. The 10-record DBLP sample has 5 populated DOIs and 1 ORCID. The 5 OpenAlex API records have 132 assertions, and their DOI overlap with DBLP is selection-biased.
- All three conflict kinds, oversize, duplicates, fixture and unnormalized values, and drift need synthetic fixtures, labelled as synthetic.

8. D1 and D4

Neither blocks C5.
- D1 (blocking and feature ownership) gates J05 and J06 (`next-slice-4c/01`). C5 defines no blocking key, match feature, match threshold, MatchCandidate or pair expansion. Exact-identifier extraction is assignment step 3, and blocking is step 4. `memberLimit` is an operational bound, not a match threshold.
  - The only way to hit D1 would be pairwise "candidate expansion" inside groups, which would be MatchCandidate/C1 work.
  - Recommendation: J04 emits groups and conflicts only, with no pairwise candidates, and `JOBS.md` states this. Any pairwise expansion stays in J06 under D1.
- D4 (Hadoop configuration sections, C7): J03/J04 bounds stay explicit run parameters recorded in the manifest, as in 4B2 and 4C (RR9: transport keys are not D4 keys).
  - Recommendation: no `ConfigComponents` or C7 change in 4D.

9. Where the prior plan is wrong or unclear
- P1. `02-remaining-jobs.md` lists J03's dependencies as "J02, C2, C4, C5". It omits J01, although its own input column names J01.
- P2. J01 emits no assertions. DBLP ORCIDs are unlabeled `sourceAuthorIds`, and DOIs are in `doi`/`sourceUrls`. C5 therefore needs the WORK_FIELD origin. The plan's "author-mention-v1 field path" would collide across the mentions of one work, so work-v1 paths are used.
- P3. `exact-conflict-v1` does not match the naming of the other two records. I recommend `exact-identifier-conflict-v1`, which needs confirmation.
- P4. The assignment's "DOI, arXiv, ORCID, OpenAlex, and S2" indexes cannot all be built. No arXiv or S2 data or namespace exists in the accepted outputs, and the plan does not say so.
- P5. The assignment's "exact matches" must be read as identifier-agreement groups, never as match decisions.
- P6. The order's example conflict "the same key on different subject kinds" is impossible by construction. It is treated as a validation failure.
- P7. `01` says D4 gated "all of stage 4C" in the plan's stage ordering. 4C shipped without D4, and 4D does not need it either.
- P8. The order's uniqueness tuple includes subject and value. The ID leaves them out, because they are functions of the location, and enforces that dependency instead (§1).
````
