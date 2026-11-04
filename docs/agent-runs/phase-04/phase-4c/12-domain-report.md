# domain-engineer report, 4C-DOMAIN-1 (stored verbatim by the orchestrator)

Extracted byte-exact from the agent's SubagentHandback report.

````text
STATUS: COMPLETE
OWNER: domain-engineer
WORK ORDER: 4C-DOMAIN-1, plus ruling N1. The C2, C3 and C4 contracts are built in modules/core and pass in both core (Scala 3) and core212 (Scala 2.12). Gate c1-check: `exit=0`, and the hash bracket is identical.

FILES CREATED (all under /home/namkhanh/ScholarChain/):
- modules/core/src/main/scala/scholarchain/domain/SourceAssertions.scala: the two records, three enums, SourcePath, ScoreText, SourceIdentifierNormalization, SourceAssertionRules, and a separate registry SourceAssertionContracts.
- modules/core/src/main/scala/scholarchain/domain/OpenAlexEntityId.scala
- modules/core/src/test/scala/scholarchain/domain/SourceAssertionSpec.scala
- modules/core/src/test/scala/scholarchain/domain/SourceAssociationSpec.scala
- modules/core/src/test/scala/scholarchain/domain/OpenAlexEntityIdSpec.scala
- modules/core/src/test/resources/domain/source-identifier-assertion.synthetic.golden.json
- modules/core/src/test/resources/domain/source-identifier-assertion-unnormalized.synthetic.golden.json
- modules/core/src/test/resources/domain/source-association.synthetic.golden.json
- modules/core/src/test/resources/domain/source-association-mention-institution.synthetic.golden.json
- modules/core/src/test/resources/domain/source-assertion-id-vectors.synthetic.json
- modules/core/tools/gen_source_assertion_goldens.py: the retained expected-value script. It is an independent Python generator that wrote the five resources above.

FILES MODIFIED: additive only; `git diff` shows 0 removed lines.
- Ids.scala (+23)
- StableIds.scala (+86)
- Fixtures.scala (+57)
- StableIdsSpec.scala (+119)
- EnumSpec.scala (+49)
- WireStrictSpec.scala (+27)
- modules/core/src/test/resources/domain/README.md (+22)

Not modified, as N1 requires: RecordContractSpec.scala (hash OK against the base), RuntimeRecords.scala and DomainContracts (still 20 records; a test asserts this). WireJson.render is unchanged.

COMMANDS RUN: all sbt runs went through `docs/agent-runs/phase-04/phase-4b1/tools/offline-sbt.sh`, one at a time.
- Development logs in modules/hadoop/target/c1-logs/:
  - dev-01-compile.txt: `core/compile core212/compile`, exit 0.
  - dev-02-fmt-test.txt: exit 1. Two test bugs: a path literal of 513 characters, and a wrong assumption about RR5. Both were fixed in the tests; no contract defect.
  - dev-03-fmt-test.txt: `core/scalafmtAll core/test core212/test`, exit 0.
- `python3 -I modules/core/tools/gen_source_assertion_goldens.py modules/core/src/test/resources/domain`
- The gate, exactly as ordered: `gate-hash.sh … c1-check pre`, then `offline-sbt.sh check > modules/hadoop/target/c1-check.out.txt`, then the exit file, then `gate-hash.sh … c1-check post`.
- `sha256sum -c` of docs/agent-runs/phase-04/phase-4c/base.pre.sha256, plus `git diff --numstat` and `git status`.

TEST RESULTS: the `markTestRun` lines from modules/hadoop/target/c1-check.out.txt:

| Project | Tests | Result |
|---|---|---|
| core | 1157 | Passed |
| core212 | 1157 | Passed |
| contractTests | 541 | Passed |
| hadoop | 572 | Passed |
| sparkAnalytics | 5 | Passed |
| entityResolution, rag, services, storage | 0 each | Passed |

- `checkScalaBoundary: 9 projects, 27 classpaths, clean`
- Exit file modules/hadoop/target/c1-check.exit.txt contains `exit=0`. Its SHA-256 is 19eaf43821a7660ec323a87c8457bf74823beb296c39f5e01aa8a683aa50f061. The SHA-256 of c1-check.out.txt is a73ff11d58f868e14e40dd0b1fd2ab1809f7ffd2a89844174d4b0559d9a03683.

VALIDATION RESULTS:
- Hash bracket: `pre c1-check paths=209`, then `post c1-check paths=209 identical=yes sha256-of-snapshot=a90f2781fd507b47016577f1578a4f90c2f6a736c17badcd69035a650124d270`. c1-check.diff.txt is empty.
- 4b1 pin report: 3 differences.
  - HadoopTestWiringSpec.scala and SpikeScratchContainmentSpec.scala were already different at the base (phase-4c/base.pin-4b1.txt).
  - domain/README.md is my additive edit and is on the P1 list.
- P1 check: all 190 base.pre.sha256 entries outside the 08 P1 list match.
  - Of the 8 P1 entries, RecordContractSpec matches; the other 7 are my additive edits.
  - Every existing golden file and id-vectors.synthetic.json is byte-identical.
- Variant compatibility: no version-specific source root was used.
  - Two Scala 2.12 hazards were avoided. In 2.12, a name from another file of the same package outranks a wildcard enum import, so the tests qualify `Orcid`, `Institution` and `Topic` instead of using `import IdentifierNamespace._` or `import SourceSubjectKind._` for them.
  - Enum tables are methods with a pattern match, not constructor arguments, so object initialization order cannot matter.

How C2, C3 and C4 map to the delivered API:
- C2 (a work's several IDs): `SourceIdentifierAssertion` with `SourceSubjectKind.Work`. Namespaces: `doi`, `openalex-work`, `mag`, `pmid`, `pmcid`, and `openalex-ids-other` (WORK only, normalizedValue always null). Paths: `id`, `ids.<key>`, `doi`.
- C3 (associations): `SourceAssociation`, kinds `MENTION_INSTITUTION` (MentionId → InstitutionId, score must be null), `WORK_TOPIC` and `WORK_PRIMARY_TOPIC` (WorkId → TopicId, optional score).
  - `score` is the exact JSON-number text (`ScoreText`), written as a JSON string.
  - `sourceIndex` is the array index that ends `sourcePath`, or null; the validator enforces this.
  - Entity IDs come from `StableIds.openAlexInstitutionId` and `openAlexTopicId` (and `openAlexWorkId`) through `OpenAlexEntityId`. These are not hashes and are never derived from names.
  - ROR and raw entity-ID text go into assertions on INSTITUTION or TOPIC. The fallback subject is MENTION or WORK, allowed only when the entity ID does not normalize; the validator enforces this.
- C4 (which field asserted each author ID): `SourceIdentifierAssertion` with `SourceSubjectKind.Mention`, namespaces `openalex-author` and `orcid`, and `sourcePath` such as `authorships[1].author.observed_orcids[2]`.

Factories:
- `create(...)` validates everything and is used by the decoder.
- `derive(...)` is the producer helper: it computes the ID, normalizedValue and sourceIndex, then calls `create`.

Stable ID formulas (IdHash framing, scheme v1, first 128 bits of SHA-256):

```
assertionId   = sia1:H("scholarchain.source-identifier-assertion", sourceType, snapshot, recordId, sourcePath, namespace)
associationId = sas1:H("scholarchain.source-association", sourceType, snapshot, recordId, sourcePath, kind)
```

- These are location identity: the run, policy, raw value, subject and score are not inputs.
- Worked preimage: `40:scholarchain.source-identifier-assertion,2:v1,8:OPENALEX,20:synthetic-snapshot-1,11:W9000000001,7:ids.mag,3:mag,`

Schema versions: `source-identifier-assertion-v1` and `source-association-v1`. Normalization label: `source-identifier-normalization-v1`, bound to the assertion schema version and not written on the wire.

Contract break: none. Existing consumers are unaffected.

ASSUMPTIONS:
- The golden values use invented OpenAlex-shaped tokens (`W9000000001`, `I9000000001`, `T9000000001`) and ORCID's published example iD. All are labelled synthetic.
- I placed the retained generator at `modules/core/tools/` (my owned tree, not on the test classpath). The guard blocked writing it to the session scratchpad.

RISKS:
- RR5 is now pinned by a test: `sia1:` and `sas1:` strings still parse as VenueId, InstitutionId and TopicId, because the prefixes are not reserved. The new records use typed fields, so the two never meet.
- RR8: DOI recomputation depends on the JDK's Unicode tables.
- Adding an IdentifierNamespace member later needs `-v2` of the assertion record.

MANUAL ACTION REQUIRED:
- During a development check I wrote a stray file outside the project, `/tmp/x` (26,601 bytes). It holds a subset of the base.pre.sha256 hash lines and no secrets. I left it in place because the order says to delete nothing; a human may remove it.

BLOCKED-ON OWNER: none
BLOCKED-ON EVIDENCE: none
NEXT GATE:
- test-engineer: independent vectors and a retained generator under tests/contracts/**.
- hadoop-engineer: J02 must use `derive` and the `openAlex*Id` constructors.
- code-reviewer: final review.
````
