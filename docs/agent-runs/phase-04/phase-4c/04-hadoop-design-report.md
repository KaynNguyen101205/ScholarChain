# hadoop-engineer design report, 4C-DESIGN-HADOOP (stored verbatim by the orchestrator)

Extracted byte-exact from the agent's SubagentHandback report.

````text
STATUS: COMPLETE
OWNER: hadoop-engineer
WORK ORDER: 4C-DESIGN-HADOOP: design check for J02 SourceNormalizeJob (OpenAlex only), source completion and openSource. Read-only. Build variant: `modules/hadoop`, sbt project `hadoop`, Scala 3, against `core`.

FILES CREATED: none
FILES MODIFIED: none

COMMANDS RUN:
The order said to run nothing. I ran no sbt, no job, no test and no write. To find files I could not locate with the Read tool alone, I ran these read-only shell inspections:
- `ls -la` and `find` on the planning directories and on the `modules/hadoop` and `modules/core` source trees;
- `git grep` for uses of `RejectReason`, the driver and gate APIs, `fixture-openalex`, and fatal-warning flags;
- `wc -l`;
- `sed -n 1,60p` on `PostCommitWithdrawalSpec.scala`.
I did not read `datasets/cache/**`.

TEST RESULTS: none run (read-only order).

VALIDATION RESULTS: none run. The design is appended below.

ASSUMPTIONS:
- A1. The C2/C3 record shapes are as in next-slice-4c/03 §1. `domain-engineer` owns the final form. Every point marked [DEP-03§1] below depends on it.
- A2. The order's "Wire.parse" means `scholarchain.domain.WireJson.parse(text: String)`, which is the API that exists.
- A3. "No new configuration key" (B1/D4) is about application configuration (`ConfigComponents`). The Hadoop job-configuration keys that carry run parameters to tasks are internal transport, as in 4B2. They are not D4 keys.
- A4. One input file per run, as J01. The OpenAlex snapshot's many part files are out of scope.

RISKS:
- R1. In option D-A below, the source protocol is a parallel copy of the 4B2 finalize, settle and withdraw steps, about 350 lines. Two copies must be kept consistent. This is mitigated by re-proving F6 independently, as B2's decision order requires anyway.
- R2. Exact score text depends on ujson calling `visitFloat64StringParts` and not `visitFloat64`. Tests must pin this.
- R3. A reducer holds up to `maxGroupValues` distinct bundles. Without `maxGroupBytes` (proposed below), memory could reach 1024 × bundle size.
- R4. A carried limit, not fixed here: commit and revoke check whether the target exists and then rename. Hadoop's raw local rename replaces an existing file on POSIX, so a writer outside the run can win that race.

MANUAL ACTION REQUIRED:
The orchestrator must rule on D-R (reject format) and D-A (driver integration). Both have recommended defaults below, and neither needs the human.

BLOCKED-ON OWNER: none. Dependencies on `domain-engineer` are listed in §10.
BLOCKED-ON EVIDENCE: n/a

NEXT GATE: `code-reviewer` read-only design review. Then `domain-engineer` delivers the contracts, then implementation.

======================================================================
DESIGN: J02 SourceNormalizeJob (OpenAlex)
======================================================================

## 0. Findings against next-slice-4c/03 and B1–B3 (read this first)

None of these needs the human. Two are rulings for the orchestrator (marked RULING).

1. **Wrong: `StableIds.workId` does not validate the anchor.**
   - 03 §2 says `id` must be "accepted by `StableIds.workId(SourceType.OpenAlex, …)`". That function only builds `openalex:<token>`, and `WorkId.parse` accepts any token after the namespace.
   - So `openalex:fixture-openalex:W1` is a valid WorkId today.
   - The `W<digits>` / `https://openalex.org/W<digits>` grammar must be enforced explicitly.
   - Preferred: a core `OpenAlexWorkId.normalize`, parallel to `OpenAlexAuthorId` (`domain-engineer`). Fallback: a Hadoop-local rule documented in JOBS.md.
2. **Unclear: the assertion ID needs the source record (work) in its inputs.** [DEP-03§1]
   - An assertion whose subject is INSTITUTION (for example a ROR asserted at `authorships[0].institutions[0].ror`) has a subject ID that is not scoped to one work.
   - Two works then produce the same assertion ID with different provenance.
   - Required: `assertionId = H(source record workId, subjectKind, subjectId, namespace, sourcePath, rawValue)`, or an equivalent that includes the work.
3. **Unclear: rawValue limits and the namespace vocabulary.** [DEP-03§1]
   - `rawValue` must accept bounded, well-formed, non-blank text, not only tokens. Otherwise a provider value containing a space cannot be kept, and J02 would have to reject the work as SCHEMA_FAILURE.
   - The namespace set should be closed, and should include a bucket for unknown `ids.<key>` values (for example `openalex-ids-other`, with the key kept in `sourcePath`). Without it, those IDs are only counted, not kept.
4. **Wrong for 4B2 machinery: `PublicationGate.open` bypasses the run gate for J02.** Today it routes every job name except J08 to `openJob`, so J02 output would be readable from an uncommitted or revoked run. `open` must refuse `SourceNormalizeJob` (new refusal `SOURCE_GATE_REQUIRED`). For DBLP job names it is unchanged.
5. **03 omits several bounds:**
   - JSON nesting depth: `WireJson.parse` relies on catching `StackOverflowError`.
   - Bundle bytes and group bytes (R3).
   - Split count: the plan travels in the job configuration.
   Added in §2.
6. **Conflicted works and their entities.**
   - 03: "A conflicted work's assertions and associations are not published." Its institutions and topics travel under their own I/T keys and are still published, so their provenance pointer may only resolve into `conflicts`.
   - Therefore `conflicts` must hold whole bundles (a Hadoop-local `source-bundle-v1`), not `work-v1` lines as in J01.
7. **The venue rule fits only partly.** J01's venue ID is a hash of the folded name, so variants are only spelling variants. J02's I/T keys are provider IDs, so a variant can be a different name or a different ROR. The counters are renamed `INSTITUTION_VARIANT` and `TOPIC_VARIANT`, not `*_NAME_VARIANT`.
8. **Changing `LocalPipelineRunner` would break unmodified suites.** Existing suites construct `PipelineParams(...)` (4 sites) and call `LocalPipelineRunner.supervise` (4 sites). So this design adds a new `LocalSourceRunner` on the test classpath, reusing `LocalRunSupervisor`, and leaves `LocalPipelineRunner` unchanged.
9. **`EvidenceClass` has no `REAL_API_SAMPLE`.** It lives in `PipelineDriver.scala`, and widening it would change what the DBLP harness accepts. A separate `SourceEvidenceClass {REAL_API_SAMPLE, SYNTHETIC}` is used instead.
10. **D-R (RULING): reject-v1 versus B2.**
    - B2 says "preserve existing accepted schemas and codecs". `RejectReason` is a closed enum with no UNKNOWN member, and core's `WireEnums` rule says adding a member is a contract change that needs a new version.
    - Appending reasons keeps every existing line decoding identically and leaves DBLP bytes unchanged. But a pinned decoder fails on the new values, so reject-v1 cannot gain reasons without breaking pinned decoders.
    - **Recommended:** a Hadoop-local `source-reject-v1`, with the same fields in the same order except that `tag` is replaced by `fieldPath`, its own closed reason enum, and `RejectRecord.scala` untouched.
    - **Alternative (03's wording):** append to reject-v1, with values added at the end, the field set unchanged, and per-job vocabularies documented in JOBS.md.
11. **Observation on accepted DBLP F6, Low, not fixed here.**
    - Suppose a `run-completion.json` that the run did not write appears before the commit.
    - Then `commitRunCompletion` throws, the run ends FAILED with `pairsPublished=false` and state `STAGED_NOT_COMMITTED`, and `openPairs` may still accept that foreign file.
    - JOBS.md "Final-state guarantee" ("If no commit happened, the gate refuses the pairs") does not hold against such a writer.
    - The source protocol below checks for this case.
12. **No material conflict with B1–B3 or with the accepted 4B2 protocol.**
    - B3: the source pipeline refuses any source other than OPENALEX before any write.
    - B1: see A3.
    - B2: D-R is the only point.

## 1. Input framing (new `JsonLinesInputFormat.scala`)

**Record and terminator.**
- A record is the bytes from a line start up to, but not including, the next LF (0x0A).
- LF is the only terminator. CR, U+2028 and the like are ordinary bytes.
- A CR before the LF stays in the record and in its SHA-256 and byte length. To JSON it is whitespace, and to the blank test it is blank.

**Planning.**
- `JsonLinesPlanner.plan` is one sequential, constant-memory pass that holds no record bytes. It records:
  - total bytes and record count;
  - oversize count (records longer than `maxRecordBytes`);
  - `noFinalNewline`;
  - ranges, each with its own record count.
- Split targets work as in `FramingPlanner.planRecord`. The first line start at or after each multiple of `splitBytes` opens a new range, the first range starts at 0, and ranges are contiguous up to the total.
- `getSplits` runs the planner once and stores the plan (Base64 JSON) in the job configuration. The driver makes the first call itself, inside the job's deadline, so a refusal happens before any job exists. Submission's own call reads the stored plan.
- `.gz` input always gets one range, in decompressed offsets.

**Exactly-once ownership.**
- A line belongs to the range that holds its first byte. The reader for range [s, e) yields every line whose start lies in [s, e), and finishes the last one past e up to its LF or EOF.
- Before its first line (when s > 0), a plain-input reader reads byte s−1 and requires it to be LF. Otherwise it raises `READER_REFUSAL`, and the run is FAILED (exit 3).
- Each range's yielded count must equal the plan's count for that range, or `READER_REFUSAL`.
- These task-level checks run in addition to the global `PLAN_RECORD_MISMATCH` check (below).

**Over-length lines.**
- Hadoop's `LineRecordReader` is never used. The format extends `InputFormat` directly.
- The reader keeps at most `maxRecordBytes` in one buffer allocated once. The rest is hashed and counted, not kept.
- The line becomes a `RECORD_TOO_LARGE` reject with its full length and full SHA-256. Since a line always ends at the next LF or EOF, no resync bound is needed.

**Byte-level cases.**

| Case | Outcome |
|---|---|
| Empty or whitespace-only line, of bytes {SP, HT, CR}, including length 0 | Reject `BLANK_LINE` (counted in INPUT) |
| Line starting EF BB BF (BOM), on any line | Reject `INVALID_ENCODING` |
| Invalid UTF-8: overlong, surrogate code points, above U+10FFFF, truncated sequence | Reject `INVALID_ENCODING`. Strict `CharsetDecoder`, REPORT for malformed and unmappable, nothing replaced |
| Raw NUL or other C0 control | Reject `MALFORMED_JSON`. The parser rejects control characters in strings, and a test pins this for 0x00, 0x01, 0x1F, and a raw tab inside a string |
| Final line without LF | A record. Counts `NO_FINAL_NEWLINE` and is otherwise processed normally |
| A trailing LF at EOF | Gives no extra record |
| Empty input: 0 bytes, or a `.gz` with 0 decompressed bytes | Run REFUSED, code `EMPTY_INPUT`, before any job |
| No input: missing or not a regular file | REFUSED by the driver before planning, as in DBLP |
| `.gz` | `DblpInput.open` and `GzipMemberStream`, unchanged: strict headers and trailers, concatenated members as one stream |
| Bytes after the last gzip member | REFUSED `TRAILING_COMPRESSED_BYTES` |
| Corrupt or truncated gzip | `FRAMING_FAILED`/`DOCUMENT_TRUNCATED` |
| Other compression suffixes, or a `.gz` name on non-gzip bytes | `UNSUPPORTED_COMPRESSION` |

**F2 and the plan-count check (as in J01).** After J02 succeeds and before it is published:
- `INPUT` must equal `plan.recordCount`, or FAILED `PLAN_RECORD_MISMATCH`;
- a re-hash of the input must match the manifest's size and SHA-256, or FAILED `INPUT_CHANGED`.
A mismatch publishes nothing. The same carried limit applies: a change made and restored while the job ran passes both checks.

**Refusal typing.** The source driver carries its own `SourceRefusal(code, offset, detail)`, built either from a reused `RunRefusal` or from its own codes (`EMPTY_INPUT`, `RECORD_LIMIT_EXCEEDED`, `SPLIT_LIMIT_EXCEEDED`). `RunRefusal.scala` stays unchanged.

## 2. Bounds (`SourceBounds`, explicit run parameters recorded in the manifest)

| Bound | Default (local, unevaluated) | Enforced at | Outcome |
|---|---|---|---|
| `maxInputBytes` | 32 MiB | Driver, before planning | REFUSED |
| `maxDecompressedBytes` | 64 MiB | Planning scan (`.gz`); also counted by the reader | REFUSED `FRAMING_FAILED`/`DECOMPRESSED_LIMIT_EXCEEDED`; in a task, `READER_REFUSAL` and then FAILED |
| `maxRecordBytes` | 1 MiB | Reader buffer; the planner counts oversize lines | Record reject `RECORD_TOO_LARGE` |
| `maxRecords` | 1,000,000 | Planning scan, which stops at the first record past the bound | REFUSED `RECORD_LIMIT_EXCEEDED` |
| `maxSplits` (new) | 4096 | Planning | REFUSED `SPLIT_LIMIT_EXCEEDED`. The plan rides in the job configuration |
| `maxAuthorsPerWork` | 5000 | Mapper, on the array length before any member is read | Record reject `TOO_MANY_AUTHORS` |
| `maxJsonDepth` (new) | 64 | Mapper pre-scan, string-aware, before parsing | Record reject `JSON_TOO_DEEP` |
| `maxBundleBytes` (new) | 4 MiB | Mapper, after the bundle is rendered | Record reject `BUNDLE_TOO_LARGE` |
| `maxGroupValues` | 1024 distinct | Reducer, every group | BOUND_EXCEEDED, signal `MAX_GROUP_VALUES` |
| `maxGroupBytes` (new) | 64 MiB of distinct-value bytes | Reducer, every group | BOUND_EXCEEDED, signal `MAX_GROUP_BYTES` |
| `maxRejectExcerptBytes` | 256 | Reject writer | Format only |
| `maxWorkDirBytes` | 256 MiB | Watchdog poll (250 ms); a sample after the job; the final sample plus the exact outcome bytes | BOUND_EXCEEDED. Before the commit: `STAGED_NOT_COMMITTED`. After it: REVOKED or REVOCATION_FAILED |
| `deadline` | 180 s, covering planning, submission and the job | Driver | TIMED_OUT (5) or TIMED_OUT_KILL_UNCONFIRMED (6), with kill states as in 4B2 |
| `killGrace` | 10 s | Driver and supervisor | — |
| Process limit | 600 s | `LocalRunSupervisor` (new `LocalSourceRunner`) | Harness exit 7 or 8 |

- The work directory is the run directory. Every scratch path is set under it by `LocalJobConfig.forRun`, which is reused.
- The input hash before planning and the F2 re-hash are not under the deadline. They are bounded by `maxInputBytes`, the watchdog and the process limit, the same carried limit as J01.
- The reducer uses a new J02-local group buffer that bounds both distinct count and bytes. `SortedGroupValues` is not changed.

## 3. Selected fields: missing (M), JSON null (N), malformed (X)

**Uniform rule.**
- M and N are never rejects unless the field is required. They are counted as `FIELD_MISSING_<F>` or `FIELD_NULL_<F>` in `ScholarChainOpenAlex`, where F comes from a fixed vocabulary.
- X splits in two:
  - A wrong JSON type, or a non-object or non-array where one is required, rejects the work as `MALFORMED_FIELD`, with `fieldPath` built only from fixed names and indexes.
  - A right type with a bad form rejects under the field's own reason, or is kept as an assertion with no normalized value where noted.
- A blank string ID is counted as `FIELD_BLANK_<F>` and gets no assertion.
- A selected text value with an unpaired surrogate (possible through `\uD800` escapes) or U+0000 is `INVALID_TEXT`.

**Fixture namespaces.** Every OpenAlex anchor field applies the provider grammar: `https://openalex.org/` plus a letter and digits, or the bare form. So `fixture-openalex:*` can never become an anchor. The anchor fields are `id`, `ids.openalex`, `author.id`, institution `id` and topic `id`.

| Field | M | N | X | Valid |
|---|---|---|---|---|
| `id` | Reject `MISSING_ID` (ingest `MISSING_KEY` +1) | Reject `MISSING_ID` | Wrong type: `MALFORMED_FIELD`. Bad grammar, including `fixture-openalex:`, `http:`, a trailing slash or lower-case `w`: `INVALID_ANCHOR` | workId `openalex:W…`. Assertion (openalex-work, `id`, raw text, normalized bare W) |
| `ids` | Counted | Counted | Not an object: `MALFORMED_FIELD` | — |
| `ids.openalex` | Counted | Counted | Wrong type: `MALFORMED_FIELD`. Bad grammar: `INVALID_ANCHOR` | Assertion. If it differs from `id`: `IDS_OPENALEX_DIFFERS`, both kept, no winner |
| `ids.doi`, `ids.mag`, `ids.pmid`, `ids.pmcid` | Nothing | Counted | Non-string: `MALFORMED_FIELD` | Assertion. DOI normalized by `lexicalDoi` when DOI-shaped. Others not normalized |
| Unknown `ids.<key>` | — | Counted | Non-string: `MALFORMED_FIELD` | Assertion `openalex-ids-other` [DEP-03§1], otherwise counted only |
| `doi` | Counted | Counted | Non-string: `MALFORMED_FIELD` | Assertion (doi). Enters the R3 DOI rule with `ids.doi` |
| `title` | Reject `MISSING_TITLE` | Reject `MISSING_TITLE` | Non-string: `MALFORMED_FIELD`. Blank, or `folded` Left: `MISSING_TITLE`. Surrogate: `INVALID_TEXT` | `title` = raw text, `normalizedTitle` = folded (text-normalization-v1). No fallback to `display_name` |
| `display_name` | Counted | Counted | Non-string: `MALFORMED_FIELD` | Not stored. If it differs from title: `TITLE_DISPLAY_NAME_DIFFERS` |
| `type` | recordType None, counted | Same | Non-string: `MALFORMED_FIELD`. Blank: None, counted | `recordType` = raw text |
| `publication_year` | year None, counted | Same | Non-number: `MALFORMED_FIELD`. A number whose text is not exactly 4 ASCII digits within `Limits` (for example `2005.0`, `2.005e3`, `-2005`, a 20-digit value): `INVALID_YEAR` | `year` |
| `authorships` | [] counted; zero authors also counts `ZERO_AUTHOR_WORK` | Same | Not an array, or a member not an object: `MALFORMED_FIELD`. Length above the bound: `TOO_MANY_AUTHORS` | `position` = array index |
| `[i].author` | Counted. No ID, ORCID or display name | Same | Not an object: `MALFORMED_FIELD` | — |
| `author.id` | Counted. No assertion; `sourceAuthorIds` [] | Same | Wrong type: `MALFORMED_FIELD`. Bad grammar, including fixture IDs and W-shaped values: `INVALID_AUTHOR_ID`. The textual markers `null` and `deleted` and the two documented sentinel IDs are accepted and counted `AUTHOR_ID_UNRESOLVED`, the raw value is kept as an assertion with no normalized value, and `sourceAuthorIds` is [] | Assertion (openalex-author, normalized bare A by `OpenAlexAuthorId.normalize`). `sourceAuthorIds` = [bare A]. Never an identity |
| `author.orcid`, `raw_orcid` | Counted | Counted | Non-string: `MALFORMED_FIELD`. Blank: counted | Assertion (orcid). Normalized bare iD only when core `Orcid` accepts it, otherwise none (counted) |
| `author.observed_orcids[k]` | Array counted | Array counted. A null member is counted and skipped | Array or member wrong type: `MALFORMED_FIELD` | One assertion per member, with its path. More than one distinct normalized iD across the three fields counts `MULTI_ORCID_CANDIDATE`, and none is chosen |
| `raw_author_name` | Fall back to `author.display_name` (`RAW_NAME_FALLBACK`) | Same | Non-string: `MALFORMED_FIELD`. Blank or `folded` Left: fall back. Neither usable: `BLANK_AUTHOR` | `rawName` (exact), `normalizedName` = folded, `homonymSuffix` None (R2) |
| `raw_affiliation_strings` | [] counted | Same | Array or member wrong type: `MALFORMED_FIELD`. A blank or null member is counted and omitted | `affiliationsRaw` |
| `institutions[j]` | [] counted | Same | Wrong type: `MALFORMED_FIELD` | — |
| `…id` | Counted `INSTITUTION_WITHOUT_ID`: no institution record and no association. A ROR is still asserted, with subject MENTION | Same | Wrong type: `MALFORMED_FIELD`. Bad grammar (I + digits): `INVALID_INSTITUTION_ID` | Association MENTION_INSTITUTION, rank j |
| `…ror` | Counted | Counted | Wrong type: `MALFORMED_FIELD` | Assertion (ror, subject INSTITUTION, no normalized value). Also `externalIds` of the institution record when it is a token |
| `…display_name` | No institution record (association kept), counted | Same | Wrong type: `MALFORMED_FIELD` | `institution-v1` name and folded name |
| `primary_topic`, `topics[k]` | Counted | Counted | Wrong type: `MALFORMED_FIELD` | — |
| `…id` | No topic record and no association, counted | Same | Wrong type: `MALFORMED_FIELD`. Bad grammar (T + digits): `INVALID_TOPIC_ID` | WORK_TOPIC (rank k) or WORK_PRIMARY_TOPIC [DEP-03§1: rank None or 0] |
| `…display_name` | No topic record (association kept), counted | Same | Wrong type: `MALFORMED_FIELD` | `topic-v1` |
| `…score` | score None, counted | Same | Non-number: `MALFORMED_FIELD` | Exact `WNumber` text, never re-rendered |

**Fields counted but not processed.** These are counted and the work is kept:
- `abstract_inverted_index` present: `ABSTRACT_NOT_PROCESSED`.
- `is_xpac` true: `XPAC_WORK`. Not a boolean: `XPAC_FLAG_UNREADABLE`.
- Other top-level keys, per occurrence: `UNMAPPED_TOP_LEVEL_FIELD`. This includes `primary_location`, `biblio`, `publication_date`, `created_date` and `updated_date`.
- Unselected keys inside an authorship, author, institution or topic: `UNMAPPED_NESTED_FIELD`.

Counter names never come from input.

**Values fixed in this slice.**
- `venueId` None: `primary_location` is not processed, and that gap is documented.
- `arxivId`, `abstractTextRef`: None.
- `sourceUrls`: [], since every DOI is kept as an assertion.

**DOI rule.** J01's `DoiOutcome.decide` is reused (read only) over the distinct shaped normalized values of `doi` and `ids.doi`. The outcomes map to OpenAlex counters, and `ACCEPTED` must equal the sum of the five outcome counters.

**Duplicate JSON keys anywhere** reject the line as `MALFORMED_JSON`, because the parser refuses them.

**Provenance for every record.** It is a pure function of the selected fields:
- producer `SourceNormalizeJob`;
- sources [`SourceRef(OPENALEX, snapshot, bare W)`];
- runId;
- policyVersion `openalex-slice-v1`;
- textHash None.

## 4. Keys, grouping and reducers

**Map outputs.** Every input line gives exactly one outcome.
- Accepted:
  - `W|workId` → a `source-bundle-v1` value: `{"schemaVersion","work"(work-v1, mentions inside),"assertions"[...],"associations"[...]}`, in fixed field order, with arrays in traversal order;
  - `I|institutionId` → an `institution-v1` line, once per distinct value in the record;
  - `T|topicId` → a `topic-v1` line, likewise.
- Rejected: `R|offset|reason` → a reject line.

**Shuffle and sort.**
- `StableKeyPartitioner` on the whole key, R = 2 by default, no combiner, map-output compression as in 4B2.
- Values are sorted by unsigned UTF-8 bytes before any decision.
- Outputs use `MultipleOutputs` and `LazyOutputFormat` with `NullWritable` keys.

| Output | Schema | Key / group | Duplicate | Conflict |
|---|---|---|---|---|
| works | work-v1 | W | Byte-equal bundles: one is published, and `DUPLICATE` += total − distinct | Distinct bundles > 1: none published, each distinct bundle written to `conflicts`, `CONFLICT` +1 group, `CONFLICT_BUNDLES` += distinct |
| mentions | author-mention-v1 | Inside W | Inherits from W. A mention ID embeds the workId, so there is no cross-work collision | Not published when W conflicts |
| assertions | source-identifier-assertion-v1 [DEP] | Inside W | Unique by path within a record. A repeated ID inside one bundle is a code defect, and the job fails | Not published (kept inside `conflicts`) |
| associations | source-association-v1 [DEP] | Inside W | The same target at two paths gives two associations, counted `REPEATED_ASSOCIATION_TARGET` | Not published (kept inside `conflicts`) |
| institutions | institution-v1 | I | Byte-equal values collapse | Each distinct value is published. More than one counts `INSTITUTION_VARIANT`, no winner |
| topics | topic-v1 | T | As institutions | `TOPIC_VARIANT` |
| conflicts | source-bundle-v1 (Hadoop-local, strict codec) | From W | — | All distinct bundles |
| rejects | source-reject-v1 (D-R) | R | Every value is written | — |
| stats | Hadoop-local lines | One per W, I and T group, none for R | — | — |

The stats line: `{"kind":"work|institution|topic","key","values","distinct","conflict","authors","assertions","associations"}`. Each line is a pure function of its group.

**Where J01's rules fit, and why.**

| J01 rule | J02 use | Why |
|---|---|---|
| W duplicate/conflict, no winner | Reused | The same provider ID means the same provider entity. A difference means repeated or changed provider records, and the recency field (`updated_date`) is unselected, so picking one would be curation |
| R3 single-DOI rule | Reused | One work, several DOI strings, no winner |
| R-group rejects | Reused | — |
| Stats per group, as a pure function | Reused | — |
| `MISSING_TITLE`, `INVALID_YEAR` (4 digits within bounds) | Reused, applied to JSON number text | — |
| `BLANK_AUTHOR`, R2 (no suffix logic) | Reused | — |
| Venue variant rule | Reused for I/T, with the semantic difference of finding 7 | — |
| Venue `sourcesPointer` pattern | Reused as `associations-by-toId:<id>`, which may resolve only in `conflicts` (finding 6) | — |

**Differences from J01.**
- The W unit is the whole bundle, so that a work's assertions and associations are never published without the work.
- `conflicts` holds bundles, not `work-v1`.
- `MULTIPLE_TITLES` and `MULTIPLE_VENUES` cannot arise, because JSON keys are unique.
- The raw-name fallback is new.
- J08's "a differing value fails the job" is not used.

**Driver invariants.** Each failure is FAILED, before publication:
- `INPUT = ACCEPTED + REJECTED`;
- `INPUT = plan.recordCount`;
- `ACCEPTED = Σ DOI outcomes`;
- `ACCEPTED = PUBLISHED_WORKS + CONFLICT_BUNDLES + DUPLICATE`;
- `REJECTED = Σ REJECT_*`.

**Known limit.** Two lines that have the same work ID and equal selected fields but differ in unselected fields count as `DUPLICATE`, and that difference is not reported.

## 5. Completion and publication

**Reuse.**
- `run-completion-v1` cannot be reused. Its exact field set requires `pairBudget` and `emittedPairs`, which would be false zeros here, and it has no source. `openPairs` also requires J01, J07 and J08.
- The finalize, settle and withdraw code is private to `DblpPipeline.PipelineRun`, wired to `RunCompletion`, `openPairs`, "pair" wording and `pairsPublished`.
- The protocol is reused step for step, and these primitives are reused unchanged: `WorkDirWatchdog`, `SubmissionGuard`, `JobControl`/`HadoopJobControl`/`JobReport`, `TaskSignal`, `LocalJobConfig`, `PublicationIo.writeAtomically`/`sha256`, `HadoopPathSafety`, `RunOutcome`, `KillState`, and the `DblpPipeline` constants and `isSafeLabel`.

**New `source-run-completion-v1`.**
- File `<runDir>/source-run-completion.json`. Staged name `_source-run-completion.json.tmp`, revoked name `_source-run-completion.json.revoked`. Separate names prevent confusion with DBLP in either direction.
- Exactly these fields: `schemaVersion`, `runId`, `snapshot`, `source`, `job`, `completionSha256`, `inputRecords`, `acceptedRecords`, `rejectedRecords`.
- Strict decoding, as EXT-2:
  - an object with exactly those fields; duplicate keys are refused by the parser;
  - `schemaVersion` equals the constant;
  - `runId`, `snapshot` and `job` are non-empty strings;
  - `source` is a known `SourceType` wire value;
  - `completionSha256` matches `sha256:` plus 64 lowercase hex;
  - the three counts are digit-only non-negative Longs, and input = accepted + rejected with exact arithmetic.
- Anything else is `MALFORMED_RUN_COMPLETION`. Nothing is filtered or defaulted.

**Finalization order.**
1. J02 verified: the job's invariants hold, the F2 re-hash and plan count pass, `job-completion.json` is written, and `openJob` passes.
2. Stage the completion.
3. Stop the watchdog and take a final sample. A breach is BOUND_EXCEEDED, state `STAGED_NOT_COMMITTED`.
4. Render the success outcome until its length is stable. If the total plus that length exceeds the limit, BOUND_EXCEEDED.
5. **COMMIT POINT:** atomic rename of the staged name to the final name. State `COMMITTED`.
6. `SourceSeams.afterCommit` (production no-op; a test seam inside the guarded region).
7. Post-commit check: `openSource`. A refusal is FAILED, then settle.
8. The driver's last sample. A breach is BOUND_EXCEEDED, then settle.
9. Write the counted outcome text. A failure is FAILED, then settle.

**Settle and withdraw.**
- If committed: rename the final name to the revoked name. The bytes are kept, nothing is deleted, and an existing revoked name is never replaced.
- REVOKED only if the final name is gone and a fresh `openSource` refuses. Otherwise REVOCATION_FAILED, with `sourcePublished=true`, a nonzero exit, and detail "revocation failed".
- **New check (finding 11):** on any unsuccessful end without this run's commit, if the final name exists, the result runs `openSource`. `sourcePublished` is set to the gate's answer, and the detail says that a completion this run did not commit is present.
- States: `NOT_STAGED`, `STAGED_NOT_COMMITTED`, `COMMITTED`, `REVOKED`, `REVOCATION_FAILED`.
- The outcome is written as a separate `source-run-outcome-v1` schema to `run-outcome.json`, and the manifest as `source-run-manifest-v1` to `run-manifest.json`. They use `sourcePublished`, not `pairsPublished`.

**`PublicationGate.openSource(fs, runDir, runId, snapshot, source: SourceType)`.** It reads only:
- the final `source-run-completion.json` (never the `.tmp` or `.revoked` names);
- `SourceNormalizeJob/output/_SUCCESS`;
- that output's `job-completion.json`;
- every listed file, and a listing of the output directory.

Refusals, in order:
1. Source not supported in this slice (not OPENALEX): `WRONG_SOURCE` (new), with no read.
2. `MISSING_RUN_COMPLETION`.
3. `MALFORMED_RUN_COMPLETION`.
4. `WRONG_RUN_ID`, `WRONG_SNAPSHOT`, `WRONG_SOURCE`, `WRONG_JOB`.
5. Every `openJob` rule: `_SUCCESS`, strict `job-completion-v1`, job/run/snapshot, size and hash of every listed file, no unlisted file.
6. `completionSha256` ≠ the hash of the same manifest text that `openJob` read: `COMPLETION_MISMATCH`.
7. Not exactly one input in the job completion: `COMPLETION_MISMATCH`.
8. Line count of `rejects` ≠ `rejectedRecords`: `COMPLETION_MISMATCH`.
9. Any IOException: `READ_FAILED`.

`open(…, "SourceNormalizeJob", …)` refuses with `SOURCE_GATE_REQUIRED` (new). J03 must read J02 only through `openSource`. As with DBLP, package-private `openJob` stays a review rule.

**F6 guarantees re-proved for the source run, not assumed.** Each is a module test, independent of the DBLP specs. The rules are no sleep and no race.

| Guarantee | Proof |
|---|---|
| G1 SUCCEEDED ⇒ committed, `openSource` passed after the commit, counted outcome text; reported peak = real final total | Control run plus byte accounting |
| G2 REFUSED ⇒ no job ran, and no staged or final completion exists | Each refusal path |
| G3 Gate refusal after the commit ⇒ REVOKED | `afterCommit` tampers a part file |
| G3 Outcome write failure ⇒ REVOKED | A directory is placed at `run-outcome.json` from J02's `succeeded` |
| G3 Exception after the commit ⇒ REVOKED | `afterCommit` throws a RuntimeException |
| G3 Breach after the commit ⇒ BOUND_EXCEEDED + REVOKED | `afterCommit` writes bytes |
| G4 Revocation impossible ⇒ REVOCATION_FAILED, `sourcePublished=true`, exit 3, and the gate truthfully still accepts | The revoked name is pre-occupied |
| G5 No commit ⇒ the gate refuses; a staged file is kept | Breach by the completions themselves; breach only by the outcome bytes |
| G6 A foreign final name present ⇒ reported truthfully | Pre-created from `succeeded`; the commit refuses to replace |
| G7 Nothing deleted or overwritten | Byte checks of revoked and staged files |
| G8 No non-fatal exception escapes `run` | Throwing `JobControl` methods |
| G9 Cross-protocol | `openPairs` on a source run and `openSource` on a DBLP run both refuse `MISSING_RUN_COMPLETION` |
| G10 Partial physical files of a failed run are refused | A J02 task failure |
| G11 Documented only, not prevented | The window for concurrent readers, a crash or fatal error after the commit, and the existence check before rename (R4) |

`test-engineer` should add independent adversarial versions under `tests/adversarial/hadoop/**`.

## 6. Driver integration (D-A, RULING; recommended default)

**Recommended D-A.**
- `PipelineDriver.scala` stays byte-identical in this slice.
- A new `SourcePipeline.scala` holds `SourceRunParams`, `SourceBounds`, `SourceSeams(control, customize, afterCommit)`, `SourceRunResult` and `SourceEvidenceClass`. It implements the same protocol on the reused primitives of §5.
- No shared extraction is done now. If one is wanted later, it gets its own byte gate.
- The only existing main file edited is `PublicationGate.scala`. The edit is additive: `openSource`, two `PublicationRefusal` values, and the `open` guard for `SourceNormalizeJob`.
- New things go in new files: writer methods for the source completion, J02 job keys (`SourceJobKeys`, except that `JobKeys.SignalsDir`, `RunIdKey` and `Snapshot` are reused because `TaskSignal.raise` and `JobKeys.runId` read them), and bound kinds (`MAX_GROUP_BYTES`; `MAX_GROUP_VALUES` reuses the existing wire value).
- Exit codes 0 to 8 and `RunOutcome` are unchanged.

**Alternative.** Extract a shared `RunProtocol` from `PipelineRun`. This needs proof that DBLP detail strings, the order of file operations, and every field of `run-outcome-v1` are unchanged. It costs more to review in this slice.

**Proof that DBLP is unchanged.**
1. SHA-256 of every pre-existing `modules/hadoop` file other than `PublicationGate.scala` and `JOBS.md` equals `docs/agent-runs/phase-04/phase-4c/base.pre.sha256`. This includes all existing tests, `LocalPipelineRunner.scala`, `LocalRunSupervisor.scala` and `tests/adversarial/hadoop/**`.
2. Every existing module suite and every `tests/adversarial/hadoop` suite passes unmodified: `PublicationGateSpec`, `CompletionSchemaSpec`, `FinalizationProtocolSpec`, `PostCommitWithdrawalSpec`, `PipelineJobsSpec`, `PipelineBoundsSpec`, `RejectRecordSpec`, `DblpSampleInputsSpec`, and the Dblp*AdversarialSpec files including the Repeatability, Publication and PostCommitFailure specs.
3. Byte comparison:
   - Before any `modules/hadoop` edit, capture DBLP runs at base `71ed4a3` on `datasets/samples/dblp-real/dblp-real-sample.xml` and `datasets/samples/fixtures/dblp-seed-works.synthetic.xml`. Use a fixed RunId, snapshot, splitBytes and R ∈ {1, 2}, and the same absolute input paths.
   - After the change, require byte equality of every file under each job's `output/` (part files and `job-completion.json`) and of `run-completion.json`.
   - Require equality of `run-manifest.json` and `run-outcome.json` after masking `startedAt`, `endedAt`, the peak and overshoot bytes, and job IDs.
   - Raw logs and exit files are retained.

## 7. Counters and reject reasons

**`ScholarChainIngest` (J02 job report).** INPUT, ACCEPTED, REJECTED, DUPLICATE (records), CONFLICT (groups), MISSING_KEY (records rejected as MISSING_ID), SCHEMA_FAILURE.

**`ScholarChainOpenAlex`.** All names come from fixed vocabularies, never from input.
- `REJECT_<reason>`, `NO_FINAL_NEWLINE`, `MENTIONS`.
- `ASSERTIONS_<NS>` with NS ∈ {OPENALEX_WORK, DOI, MAG, PMID, PMCID, IDS_OTHER, OPENALEX_AUTHOR, ORCID, ROR} [DEP]; `ASSERTIONS_NORMALIZED`, `ASSERTIONS_NOT_NORMALIZED`.
- `ASSOCIATIONS_MENTION_INSTITUTION`, `ASSOCIATIONS_WORK_TOPIC`, `ASSOCIATIONS_WORK_PRIMARY_TOPIC`.
- The five DOI outcomes.
- `FIELD_MISSING_<F>`, `FIELD_NULL_<F>`, `FIELD_BLANK_<F>`.
- `TITLE_DISPLAY_NAME_DIFFERS`, `IDS_OPENALEX_DIFFERS`, `RAW_NAME_FALLBACK`, `AUTHOR_ID_UNRESOLVED`, `MULTI_ORCID_CANDIDATE`, `ZERO_AUTHOR_WORK`, `REPEATED_ASSOCIATION_TARGET`, `INSTITUTION_WITHOUT_ID`, `INSTITUTION_RECORD_SKIPPED`, `TOPIC_RECORD_SKIPPED`.
- `ABSTRACT_NOT_PROCESSED`, `XPAC_WORK`, `XPAC_FLAG_UNREADABLE`, `UNMAPPED_TOP_LEVEL_FIELD`, `UNMAPPED_NESTED_FIELD`.
- Reducer counters: `PUBLISHED_WORKS`, `PUBLISHED_MENTIONS`, `PUBLISHED_ASSERTIONS`, `PUBLISHED_ASSOCIATIONS`, `PUBLISHED_INSTITUTIONS`, `PUBLISHED_TOPICS`, `CONFLICT_BUNDLES`, `INSTITUTION_VARIANT`, `TOPIC_VARIANT`.

**Reject reasons, in check order (first failure wins).** `MALFORMED_FIELD` and `INVALID_TEXT` can fire at any field step. Fields are visited in a fixed order: id, ids.openalex, title, display_name, type, year, doi, other ids, authorships by index, primary_topic, topics.
1. `RECORD_TOO_LARGE`*
2. `BLANK_LINE`
3. `INVALID_ENCODING`
4. `JSON_TOO_DEEP`
5. `MALFORMED_JSON`
6. `NOT_A_JSON_OBJECT`
7. `MISSING_ID`
8. `MALFORMED_FIELD`
9. `INVALID_ANCHOR`
10. `INVALID_TEXT`
11. `MISSING_TITLE`*
12. `INVALID_YEAR`*
13. `TOO_MANY_AUTHORS`
14. `INVALID_AUTHOR_ID`
15. `BLANK_AUTHOR`*
16. `INVALID_INSTITUTION_ID`
17. `INVALID_TOPIC_ID`
18. `SCHEMA_FAILURE`*
19. `BUNDLE_TOO_LARGE`

(* = existing reject-v1 names with fitting semantics. 03's `BLANK_TITLE` becomes `MISSING_TITLE`.)

**Reject fields.** As reject-v1, with `tag` replaced by `fieldPath`:
- job `SourceNormalizeJob`, source OPENALEX, snapshot, runId;
- offsetBasis `FILE_BYTE` or `DECOMPRESSED_STREAM`;
- offset of the line start;
- byteLength and sha256 of the line bytes without the LF;
- excerpt: UTF-8 decoded with replacement, bounded;
- `key`: the raw `id` when it was parsed, is a string, is well formed and is at most 512 characters.
No path, clock or host value.

**Adding reasons without breaking decoders.**
- Under D-R recommended, `reject-v1` is untouched. A reject-v1 decoder refuses source rejects by `schemaVersion`, which is a clean failure.
- Under the alternative, values are appended. Existing lines decode identically, and DBLP never emits the new values. A pinned decoder fails closed on the new values, as designed. `RejectRecordSpec`'s value-iteration test still passes.

## 8. Determinism (4B classes, plus one)

- C1. Same input, parameters and RunId, run twice: byte-identical files under `output/`, `job-completion.json` and `source-run-completion.json`.
- C2. Split size from 1 byte to the whole file, R fixed: byte-identical part files. Offsets do not depend on the split, and values are sorted.
- C3. R ∈ {1, 2, 4}: per named output, equal sorted concatenation of lines, and an equal stats multiset.
- C4. A different RunId: identical after masking the RunId text.
- C5 (new). Plain and `.gz` of the same bytes: identical except `offsetBasis` in rejects and the input digests.

No output holds a clock, path or host value. Physical facts appear only in the manifest, the outcome and the completions.

## 9. Module tests and exact changed paths

**New main files** (`/home/namkhanh/ScholarChain/modules/hadoop/src/main/scala/scholarchain/hadoop/`):

| File | Holds |
|---|---|
| `JsonLinesInputFormat.scala` | Plan, planner, plan codec, `FramedLine`, reader, format |
| `OpenAlexWorkAssembly.scala` | Line checks and field rules, as pure functions |
| `SourceBundle.scala` | `source-bundle-v1` |
| `SourceRejectRecord.scala` | Under D-R recommended |
| `SourceCounters.scala` | The counter catalog |
| `SourceNormalizeJob.scala` | Names, keys, outputs, mapper, reducer, the bounded group buffer, `SourceBoundKind` |
| `SourcePublication.scala` | `SourceRunCompletion`, its codec, and stage/commit/revoke |
| `SourcePipeline.scala` | The source driver |

**Modified:**
- `/home/namkhanh/ScholarChain/modules/hadoop/src/main/scala/scholarchain/hadoop/PublicationGate.scala` (additive, plus the `open` guard);
- `/home/namkhanh/ScholarChain/modules/hadoop/JOBS.md` (J02 section with every "Detailed Hadoop requirements" field).
- Under the D-R alternative only: `RejectRecord.scala`.

**New tests** (`/home/namkhanh/ScholarChain/modules/hadoop/src/test/scala/scholarchain/hadoop/`):

| File | Covers |
|---|---|
| `LocalSourceRunner.scala` | Arguments, child and runner, reusing `LocalRunSupervisor` |
| `SourceTestSupport.scala` | Shared test support |
| `JsonLinesFramingSpec.scala` | Every split size, exactly once, without Hadoop; each byte-level case of §1; gz members and trailing bytes; reader refusals |
| `OpenAlexFieldRulesSpec.scala` | Every M/N/X cell of §3; fixture namespaces at every anchor; DOI rule; ORCID candidates; null and sentinel author IDs; fallback; unmapped, abstract and XPAC counters; score text |
| `SourceRejectRecordSpec.scala` | The reject codec |
| `SourceBundleSpec.scala` | The bundle codec |
| `SourceNormalizeJobSpec.scala` | Local Hadoop; duplicate and conflict bundles; I/T variants; every reject reason and counter; invariants |
| `SourceBoundsSpec.scala` | Each bound and its outcome |
| `SourceDeterminismSpec.scala` | C1 to C5 |
| `SourceCompletionSchemaSpec.scala` | Strict decoding |
| `SourceGateSpec.scala` | Every refusal, cross-protocol cases, the `open` guard |
| `SourceFinalizationSpec.scala` | G1, G5, G7 |
| `SourcePostCommitWithdrawalSpec.scala` | G3, G4, G6, G8, G10 |
| `OpenAlexTrackedInputsSpec.scala` | Structural only. Real sample: 5 accepted, 0 rejected. Synthetic fixture: every line `INVALID_ANCHOR`. Exact values are left to the retained expected-value script and the demonstration |

**Not changed, verified by hash.** Every other existing file in `modules/hadoop`, all of `modules/core` (owned by `domain-engineer`), and `tests/**` (owned by `test-engineer`).

## 10. Dependencies on other owners

**`domain-engineer`** [DEP-03§1]:
- the records and codecs for C2/C3;
- `StableIds` helpers for assertion and association IDs that include the work (finding 2);
- rawValue as bounded text;
- a closed namespace set, including an "ids-other" bucket;
- score text validation;
- the rank type for the primary topic;
- the derivation of Institution and Topic IDs for provider-identified entities. This design assumes `openalex:I<digits>` and `openalex:T<digits>`, which `InstitutionId`/`TopicId` accept today;
- preferably `OpenAlexWorkId` (finding 1).

If these are not supplied, J02 falls back to Hadoop-local rules for the work anchor only. Everything else waits on the core delivery.

**`build-engineer`:** none expected. No dependency or build change is needed.

**`test-engineer`:** adversarial and contract vectors as in 03 §4, plus G1 to G10 independently.
````
