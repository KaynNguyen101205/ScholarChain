# Recommended next slice: 4C, OpenAlex source normalization (J02) and its prerequisite contracts

## Why this slice

The order of the authoritative plan is: contracts (4C), then J02 to J04 (4D), then J05 and J06 (4E, which need D1), then J09 (4F).
- J02 is the first job that is not blocked by D1.
- It cannot meet "without losing source-specific IDs" (`README.md:1132-1133`) with today's `work-v1` and `author-mention-v1`, which have no slot for several work IDs or for the source path of an ID, and no association between mentions and institutions, or between works and topics. C2, C3 and C4 must therefore come first.
- Smallest useful slice: **only those three contract gaps, and J02 for one source, OpenAlex.**
  - Crossref waits for more than one real record.
  - ORCID waits for G2.
  - C1 (`MatchCandidate`), C5 (exact evidence) and C7 (configuration) belong to later slices.

## 1. Core additions (`domain-engineer`, `core` and `core212`)

Proposed shape; `domain-engineer` owns the final form. Additive records only. `work-v1`, `author-mention-v1`, `institution-v1` and `topic-v1` stay byte-compatible, so J01, J07 and J08 are untouched.

| Record | Fields (proposal) | Closes |
|---|---|---|
| `source-identifier-assertion-v1` | A stable `assertionId`; the subject (kind `WORK`, `MENTION` or `INSTITUTION`, plus its ID); `namespace` (for example `doi`, `openalex-work`, `openalex-author`, `orcid`, `ror`, `mag`, `pmid`, `pmcid`, `openalex-source`); `rawValue`, the exact source text; `normalizedValue` (an Option, filled only by an existing core normalizer such as `LexicalDoi`); `sourcePath` (for example `authorships[1].author.observed_orcids[2]`); `provenance` | C2, C4 |
| `source-association-v1` | A stable `associationId`; `kind` (`MENTION_INSTITUTION`, `WORK_TOPIC`, `WORK_PRIMARY_TOPIC`); `fromId`; `toId`; `score` (an Option holding the exact decimal text from the source, never re-rendered from a float); `rank`; `sourcePath`; `provenance` | C3 |

**Rules.**
- An assertion is always provider-asserted. Nothing in it means verified, and an ORCID never becomes an identity.
- The IDs are derived through `StableIds`, from fields that hold no secrets.
- Golden examples, plus independent vectors from `test-engineer` under `tests/contracts/**`.
- Pass in both variants.

## 2. J02 `SourceNormalizeJob`, OpenAlex mapper only (`hadoop-engineer`)

**Input.** OpenAlex works JSONL, one work object per line. The format is new and line-aligned (`JsonLinesInputFormat`).

**Splits and reading.**
- A planning scan, as J01's, counts records, enforces `maxRecordBytes` and the record bound, hashes the input, and plans splits only at line boundaries.
- A record belongs to the split that holds its first byte.
- Hadoop's `LineRecordReader` must **not** be used with `maxLineLength`, because it drops long lines silently. An over-length line is a counted `RECORD_TOO_LARGE` reject.
- `.gz` input reuses `GzipMemberStream` with one split. Its strict trailer rules are unchanged.
- The F2 re-hash and the `PLAN_RECORD_MISMATCH` check apply as in J01.

**Line rules.**
- The bytes are decoded as strict UTF-8, which reports errors and replaces nothing. A failure is `INVALID_ENCODING`; a leading BOM is `INVALID_ENCODING`.
- An empty or whitespace-only line is `BLANK_LINE`.
- A final line without a newline is a record and is counted with `NO_FINAL_NEWLINE`.
- A single CR before the LF is JSON whitespace.

**Mapper.**
- Parse with core `Wire.parse`; there is no new dependency.
- Validate the anchor: `id` must be an OpenAlex work URL or bare `W<digits>`, accepted by `StableIds.workId(SourceType.OpenAlex, …)`. Otherwise the record is rejected with `MISSING_ID` or `INVALID_ANCHOR`.
- Build the `WorkRecord`:
  - `title` comes from the `title` field. A null or blank title is rejected with `BLANK_TITLE`; there is no silent fallback to `display_name`, and a difference between the two is counted.
  - `normalizedTitle` uses `text-normalization-v1`.
  - `year` comes from `publication_year`. A non-integer value is rejected with `INVALID_YEAR`.
  - `doi` follows the 4B rule: it is filled only when exactly one distinct normalized DOI appears across `doi` and `ids.doi`. Otherwise it stays empty and `MULTI_DOI_WORK` is counted. Every DOI is kept as an assertion.
  - `recordType` comes from `type`.
- Authors are `authorships` in array order, and `position` is the array index.
  - `rawName` is `raw_author_name`. If it is blank, `author.display_name` is used and `RAW_NAME_FALLBACK` is counted. If both are blank, the work is rejected with `BLANK_AUTHOR`.
  - `affiliationsRaw` is `raw_affiliation_strings`.
  - A null `author.id` is not an error: it is counted with `AUTHOR_ID_NULL`, and no author assertion is made.
  - Each of `author.orcid`, every `observed_orcids[k]` and `raw_orcid` becomes its own assertion. None is chosen; several candidates are counted with `MULTI_ORCID_CANDIDATE`.
- Institutions become `institution-v1` records with ROR in `externalIds`, linked by `MENTION_INSTITUTION`. Topics become `topic-v1` records, linked by `WORK_TOPIC` or `WORK_PRIMARY_TOPIC` with the exact score text.
- Not processed in this slice, but counted and never dropped silently:
  - `abstract_inverted_index` (`ABSTRACT_NOT_PROCESSED`);
  - `is_xpac` (`XPAC_WORK`; the work is kept);
  - unmapped top-level keys (`UNMAPPED_TOP_LEVEL_FIELD`).

**Keys and groups.** Like J01's `W` and `V` groups:
- `W|workId` carries one bundle: the work, its mentions, assertions and associations, as one canonical value.
- `I|institutionId` carries institutions, and `T|topicId` carries topics.
- `StableKeyPartitioner`; R = 2 by default; no combiner; values sorted by unsigned UTF-8 bytes.

**Reducer.**
- Byte-identical bundles keep one and count `DUPLICATE`.
- Differing bundles go only to `conflicts`, with no winner, and count `CONFLICT`. A conflicted work's assertions and associations are not published.
- Institution and topic name variants follow J01's venue rule (`VENUE_NAME_VARIANT`), as `INSTITUTION_NAME_VARIANT` and `TOPIC_NAME_VARIANT`.
- `maxGroupValues` is enforced.

**Outputs.** `MultipleOutputs`, JSONL, `NullWritable` keys:
- `works`, `mentions`, `assertions`, `associations`, `institutions`, `topics`;
- `conflicts`;
- `rejects` (`reject-v1`; the field set is unchanged, and new reason values are documented);
- `stats`.

**Counters.**
- `ScholarChainIngest`: `INPUT`, `ACCEPTED`, `REJECTED`, `DUPLICATE`, `CONFLICT`, `MISSING_KEY`, `SCHEMA_FAILURE`.
- A source group `ScholarChainOpenAlex` for the counters named above, plus `REJECT_<reason>`, `PUBLISHED_*`, and assertion and association counts by bounded kind.
- The invariant `INPUT = ACCEPTED + REJECTED` is checked by the driver.

**Bounds.** These are explicit run parameters, as in 4B2, with no new configuration key, so D4 is not needed:
- `maxRecordBytes` (1 MiB), `maxRecords`, `maxAuthorsPerWork`, `maxGroupValues`;
- the work-directory watchdog, the per-job deadline, and the process limit.

**Determinism.** The same four repeatability classes as 4B: same input, split size, reducer count 1, 2 and 4, and run ID with masking.

## 3. Publication and the driver

**Run directory.** A J02 run is its own run: `<root>/snapshot=<label>/run=<runId>/SourceNormalizeJob/output/`.

**Completions.**
- `job-completion-v1` is reused unchanged.
- `run-completion-v1` is shaped for pairs (`pairBudget` and `emittedPairs`), so a source run needs a Hadoop-local `source-run-completion-v1`. It has exact fields and strict decoding, as in EXT-2.

**Commit protocol.** The accepted protocol is reused: stage, final sample, outcome bytes counted, atomic commit, post-commit gate, `settle` and withdrawal. The resulting behavior:
- reports of REVOKED and REVOCATION_FAILED;
- the documented window for concurrent readers.

**Gate.** A new gate entry point, `PublicationGate.openSource(fs, runDir, runId, snapshot, source)`, reads only the final committed name. J03 will read J02 only through it.

**Constraints.**
- Shared finalization may be extracted from `PipelineDriver`, but **the DBLP pipeline's behavior and bytes must not change**: every existing module and adversarial suite passes unmodified.
- Typed outcomes and exit codes 0 to 8 are unchanged.
- `LocalPipelineRunner` gains a source-run mode. It is used only by tests and the demonstration.

## 4. Tests and the demonstration

**Module tests (`hadoop-engineer`).**
- The line reader: splits at many byte sizes, exactly once; an over-length line; the encoding rules.
- Every reject reason and counter.
- The DOI rule.
- Multiple ORCID candidates.
- A null author ID.
- Duplicate and conflict bundles.
- Institution and topic variants.
- The four repeatability classes.
- The source run's commit, withdrawal and refusal behavior, reusing the F6 fault seams.

**Independent tests (`test-engineer`, `tests/adversarial/hadoop/**` and `tests/contracts/**`).**
- Malformed JSON, duplicate JSON keys, deep nesting, huge strings and numbers, confusables, a BOM, CRLF, NUL bytes.
- Fixture-namespace IDs: the tracked `openalex-works.synthetic.jsonl` uses `fixture-openalex:*`, which must be rejected and never accepted as a provider anchor.
- A giant author list; an over-length line.
- Contract vectors for the two new records.
- Expected values computed by a retained script, which closes the 4B2 gap of an unretained expected-value script.

Synthetic inputs live only under `tests/**` or in test code, and are labelled synthetic.

**Demonstration (orchestrator, hash-bracketed as in 4B2).** One bounded local run on `datasets/samples/api-pilot/openalex/openalex-works.minimized.jsonl`:
- 5 works, evidence class real API sample, snapshot label `api-pilot-2026-11-02`;
- expected values committed before the run;
- reported apart from every synthetic result.

**Claim boundary.** Five select-limited API records. Nothing about snapshot shape, abstracts, XPAC, coverage, linkage yield or identity.

## 5. Expected changed paths

| Owner | Paths |
|---|---|
| `domain-engineer` | `modules/core/src/main/scala/scholarchain/domain/` (one new file such as `SourceAssertions.scala`, plus `StableIds.scala` if ID helpers are needed); `modules/core/src/test/scala/scholarchain/domain/`; `modules/core/src/test/resources/domain/` (golden) |
| `hadoop-engineer` | `modules/hadoop/src/main/scala/scholarchain/hadoop/` (new: the JSONL input format, the OpenAlex mapper and J02 job, the source-run completion; changed: `PublicationGate.scala`, `PipelineDriver.scala`, `RejectRecord.scala`, `JobSupport.scala`); `modules/hadoop/src/test/scala/scholarchain/hadoop/` (new specs, `LocalPipelineRunner.scala`); `modules/hadoop/JOBS.md` (a J02 section) |
| `test-engineer` | `tests/contracts/src/test/**` (new vectors and spec); `tests/adversarial/hadoop/src/test/**` (new specs, `HadoopTestWiringSpec.scala`) |
| `build-engineer` | **None expected.** Core already has `Wire.parse`, `hadoop` depends on `core`, and no dependency is added. If one proves necessary, the work stops with `BLOCKED-ON build-engineer` |
| Orchestrator | `docs/agent-runs/phase-04/phase-4c/**` |
