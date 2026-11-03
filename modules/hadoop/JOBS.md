# ScholarChain Hadoop jobs (Phase 4B2, local mode)

This file describes what exists in `modules/hadoop` today: J01 `DblpExtractJob`, J07 `PublicationTeamJob` and J08 `CoauthorPairExpansionJob`, the driver `DblpPipeline`, the publication gate and the local harness. Local mode only (`mapreduce.framework.name=local`). Nothing here has run on EMR. J02 to J06 and J09 do not exist.

All bounds below are unevaluated values for bounded local testing. G1 (raw DBLP shapes) and G2 (ORCID) stay open. The real sample is a re-serialized subset, so it is not evidence of raw DBLP shapes, and synthetic inputs are never evidence of any upstream shape.

## Common to every job

| Field | Value |
|---|---|
| Map output | `(Text, Text)`. Values are JSON lines from the core codecs or `reject-v1` |
| Combiner | None in any job. Repeats must reach a reducer to be counted |
| Partitioner | `StableKeyPartitioner`: the first 8 bytes of SHA-256 of the partition key, unsigned, modulo the reducer count. J08 uses `WorkIdPartitioner`, which hashes the `workId` prefix only |
| Reducer value order | Values are sorted by unsigned UTF-8 bytes before any decision or write. J08 holds only its first value and compares the rest to it |
| Output | `MultipleOutputs` with `LazyOutputFormat` over `TextOutputFormat[NullWritable, Text]`, so one JSON line per record and no empty part file. A named output `x` lies in `output/x/part-r-NNNNN` |
| Map output compression | On, with `org.apache.hadoop.io.compress.DefaultCodec` |
| Output compression | Off. Uncompressed JSONL |
| Reducers | 2 by default. A run parameter |
| Speculation | Off for maps and reduces |
| S3 input and output prefixes | Not set. Local paths only |
| Scratch | `hadoop.tmp.dir`, `mapreduce.cluster.local.dir`, `mapreduce.jobtracker.staging.root.dir` and `mapreduce.cluster.temp.dir` are all set under the run directory, in `hadoop-tmp/` |
| Paths handed to Hadoop | Every one is absolute and holds only ASCII letters, digits and `/ . _ - =`: the run directory, from which every scratch, staging, output and signals path is derived, plus the input and the declarations file. Anything else is refused before any write as `UNSAFE_RUN_PATH`, which names the character. Hadoop splits `mapreduce.cluster.local.dir` at a comma, so a comma sent scratch to a relative path outside the run directory (repair D2). With a space in that setting, the map-output lookup probed a `%20`-encoded copy of the path and the reduce failed (repair D3) |
| Run layout | `<runRoot>/snapshot=<label>/run=<runId>/<JobName>/output/...`, with `run-manifest.json`, `run-outcome.json` and, after a full success, `run-completion.json` beside them. A run refused at finalization keeps `_run-completion.json.tmp` instead, and a withdrawn commit leaves `_run-completion.json.revoked` |
| Idempotency | An occupied run directory is refused. A new attempt needs a new `RunId`. A partial run stays in place, and nothing deletes anything |
| `stats` | Lines that are each a pure function of one reducer group, so their multiset does not depend on the reducer count: J01 writes one per `W` and `V` group and none for `R`, and J07 one per team. J08 is the exception noted below |

Record outputs hold no path, clock or host value. Physical paths and times are in `run-manifest.json`, `run-outcome.json`, `job-completion.json` and `run-completion.json` only.

## J01 DblpExtractJob

| Field | Value |
|---|---|
| Input format | `DblpRecordInputFormat` on one DBLP XML file, plain or `.gz` |
| Input key, value | `LongWritable` record offset on the plan's offset basis (`FILE_BYTE`, or `DECOMPRESSED_STREAM` for `.gz`); `FramedRecord`, which never leaves the task |
| Splits | `getSplits` runs `FramingPlanner` once and stores the plan in the job configuration (Base64). The driver makes this first call before submission, so a framing failure stops the run before a job exists. The submission's own call reads the stored plan and does not scan again. A split begins at a proven top-level element start. A `.gz` input is one split, whatever the split size |
| Mapper | `DblpExtractMapper`: one outcome per framed record. Accepted: `(W\|workId, WorkRecord line)` and, with a venue, `(V\|venueId, Venue line)`. Rejected: `(R\|offset\|reason, reject-v1 line)` |
| Reducer | `DblpExtractReducer`. `W`: one distinct value goes to `works` and its mentions to `mentions`, and byte-equal repeats count `DUPLICATE`. Differing values all go to `conflicts`, none to `works`, and the key counts `CONFLICT`. `V`: each distinct `(venueId, name)` goes to `venues`, and more than one name counts `VENUE_NAME_VARIANT`. `R`: every value goes to `rejects` |
| Outputs | `works` (work-v1), `mentions` (author-mention-v1), `venues` (venue-v1), `conflicts` (work-v1), `rejects` (reject-v1), `stats` (`{"kind":"work"\|"venue","key","values","distinct",...}`) |
| Group buffer | Distinct values only, each with a count, bounded by `maxGroupValues`. Repeats hold no memory. More distinct values fails the job as `BOUND_EXCEEDED` |
| Venue provenance | Empty `sources`, and `sourcesPointer = works-by-venueId:<venueId>`, which points at the join on `WorkRecord.venueId` in the same run's `works`. It holds no path and does not depend on which work came first |
| Invariants checked by the driver | `INPUT = ACCEPTED + REJECTED`. `ACCEPTED` = the sum of the five R3 outcomes |
| Test fixtures | `datasets/samples/dblp-real/dblp-real-sample.xml` (REAL_RESERIALIZED), `datasets/samples/fixtures/dblp-seed-works.synthetic.xml` (SYNTHETIC), and documents built in the specs |

### Record types (R1)

`inproceedings` is accepted. `article`, `proceedings`, `book`, `incollection`, `phdthesis`, `mastersthesis`, `www`, `person` and `data` are `UNSUPPORTED_RECORD_TYPE`, each counted as `RECORD_TYPE_<tag>`. Any other direct child of the root is `UNKNOWN_TOP_LEVEL_ELEMENT`, with its tag in the reject and no counter of its own, so input cannot create counter names without bound.

### Reject reasons, in check order

Each is a counted `reject-v1` line, and the run continues. Its fields are reason, job, source, snapshot, run ID, offset basis, offset, byte length, SHA-256 of the full record, an excerpt of at most `maxRejectExcerptBytes`, and the tag and key when known. It holds no file path.

| Order | Reason | Condition |
|---|---|---|
| 1 | `RECORD_TOO_LARGE` | Above `maxRecordBytes`, with its close tag proven |
| 2 | `FORBIDDEN_DOCTYPE` | A DOCTYPE inside a record |
| 3 | `MALFORMED_XML` | A frame mismatch found by the scanner |
| 4 | `UNKNOWN_TOP_LEVEL_ELEMENT` | Not a name R1 lists |
| 5 | `UNSUPPORTED_RECORD_TYPE` | A name R1 lists and does not accept |
| 6 | `UNRESOLVED_ENTITY` | `&name;` with a name outside the allowlist |
| 7 | `TOO_MANY_ENTITY_REFS` | More allowlisted references than `maxEntityRefsPerRecord` |
| 8 | `MALFORMED_XML` | Any parser failure, including bytes the declared encoding cannot decode |
| 9 | `MISSING_KEY` | No `key` attribute |
| 10 | `INVALID_KEY` | A `key` that is not a contract token |
| 11 | `MISSING_TITLE` | No title, or one blank after normalization |
| 12 | `MULTIPLE_TITLES` | Several different titles |
| 13 | `INVALID_YEAR` | Not four ASCII digits within contract bounds, or several different years |
| 14 | `SOURCE_URL_NOT_TOKEN` | An `ee` or `url` value that is not a token |
| 15 | `BLANK_AUTHOR` | A blank author name |
| 16 | `SOURCE_AUTHOR_ID_NOT_TOKEN` | An `orcid` attribute that is not a token |
| 17 | `MULTIPLE_VENUES` | Several different `booktitle` values |
| 18 | `SCHEMA_FAILURE` | A contract validation failure that no reason above names. It can fire at any field step |

R3: `doi` is populated only from exactly one distinct shaped normalized value that is a token. A `lexicalDoi` Left on a value that is still a token is counted in `LINK_VALUES_LEXICAL_LEFT`, the value stays in `sourceUrls`, the record is accepted, and that value gives no DOI. `DOI_CONTRACT_INVALID` is a defensive outcome that was not reached through `lexicalDoi` in any test, and it is not claimed as exercised end to end. Nothing here verifies a DOI or an identity.

## J07 PublicationTeamJob

| Field | Value |
|---|---|
| Input format | `PublishedLinesInputFormat` (`TextInputFormat`, but no input files gives no splits) over J01 `works`, read only through `PublicationGate` |
| Input key, value | `LongWritable` line offset; one `WorkRecord` line |
| Mapper | `PublicationTeamMapper`: `(workId, work line)` |
| Reducer | `PublicationTeamReducer`: exactly one work per key, or the job fails. It writes a `PublicationTeam` to `teams`, one `AuthorshipRecord` per mention in position order to `authorships`, with `researcherId`, `resolution` and `confidence` null, and `{"workId","teamSize"}` to `stats`. A team above `teamReportThreshold` is also written to `oversize-teams`. That is a report: no team is ever truncated |
| Outputs | `teams`, `authorships`, `oversize-teams`, `stats` |
| Invariants checked by the driver | `TEAMS` = `PUBLISHED_WORKS` of J01. The number of `stats` lines = `TEAMS` |
| Pair budget | The driver sums `n(n-1)/2` over every `stats` line, zero-author and solo teams included as 0, in `Long`, with `Math.multiplyExact` and `Math.addExact`. An overflow, or a total above `maxPairsTotal`, is `BOUND_EXCEEDED`, and J08 is not submitted |

## J08 CoauthorPairExpansionJob

| Field | Value |
|---|---|
| Input format | `PublishedLinesInputFormat` over J07 `teams`, read only through `PublicationGate` |
| Input key, value | `LongWritable` line offset; one `PublicationTeam` line |
| Mapper | `CoauthorPairMapper`: for every unordered pair, `(workId\|mentionIdA\|mentionIdB, CoauthorPairCandidate line)`, in `PairOrder.canonicalizeIds` order with positions following their mentions. It streams and holds no list. Teams of 0 and 1 give no pairs. Emitting past `maxPairsPerTask` fails the job as `BOUND_EXCEEDED`, and no pair is dropped to fit |
| Partitioner | `WorkIdPartitioner`: the `workId` alone, found from the end of the key, because a mention ID cannot hold `\|` |
| Reducer | `CoauthorPairReducer`: one line per key to `pairs`. Byte-equal repeats count `DUPLICATE`. A differing value fails the job |
| Outputs | `pairs`; `stats`, one `{"workId","pairs"}` line per run of consecutive keys of one work |
| `stats` caveat | Keys sort by bytes, so a work ID built to look like `<other work ID>\|mnt1:...` could interleave with another work's keys and split its stats line. Real work IDs do not do this |
| Invariant checked by the driver | `EMITTED_PAIR` = the pair budget |

## Counters

| Group | Counter | Unit | Job |
|---|---|---|---|
| `ScholarChainIngest` | `INPUT` | records (J01 framed records); input lines in J07 and J08 | all |
| | `ACCEPTED` | records (J01 accepted; J07 teams; J08 pairs) | all |
| | `REJECTED` | records | J01 |
| | `DUPLICATE` | records | J01 works, J08 pairs |
| | `CONFLICT` | groups | J01 |
| | `OVERSIZE_BLOCK` | blocks | always 0: no blocking exists here |
| | `OVERSIZE_AUTHOR_TEAM` | teams | J07 |
| | `EMITTED_PAIR` | pairs | J08 |
| | `MISSING_KEY` | records | J01 |
| | `SCHEMA_FAILURE` | records | J01 |
| `ScholarChainDblp` | `REJECT_<reason>` | records | J01 |
| | `RECORD_TYPE_<tag>` | records, R1-listed tags only | J01 |
| | `MENTIONS` | mentions of accepted records | J01 |
| | `PUBLISHED_WORKS` | works written to `works` | J01 |
| | `PUBLISHED_MENTIONS` | mentions written to `mentions` | J01 |
| | `TEAMS`, `TEAMS_ZERO_AUTHOR`, `TEAMS_SOLO` | teams | J07 |
| | `AUTHOR_ORCID_ASSERTIONS` | mentions | J01 |
| | `UNMAPPED_CHILD_ELEMENT` | elements | J01 |
| | `UNMAPPED_RECORD_TEXT` | text runs | J01 |
| | `UNMAPPED_ATTRIBUTE` | attributes, except `key` on the record and `orcid` on an `author` | J01 |
| | `SOURCE_URL_EXACT_DUPLICATE` | values | J01 |
| | `VENUE_NAME_VARIANT` | groups | J01 |
| | `DOI_POPULATED`, `MULTI_DOI_WORK`, `DOI_ABOVE_TOKEN_LIMIT`, `DOI_CONTRACT_INVALID`, `DOI_NOT_SHAPED` | works; together they partition accepted works | J01 |
| | `LINK_VALUES_INSPECTED`, `LINK_VALUES_DOI_SHAPED`, `LINK_VALUES_LEXICAL_LEFT` | values, on every parsed `inproceedings`, accepted or not | J01 |

The assembly counters (`MENTIONS` to `SOURCE_URL_EXACT_DUPLICATE`) count accepted records only. `UNMAPPED_ATTRIBUTE` and `UNMAPPED_CHILD_ELEMENT` record a contract gap: `work-v1` has no slot for those values. The real sample carries no such attribute because its sampler dropped them, which is a G1 limit. Maxima come from `stats` lines, merged by the driver, because counters only add.

## Run refusals and their fail-closed mappings

A refusal ends the run before any job, as `REFUSED` (exit 2).

| Code | Reason | When |
|---|---|---|
| `FRAMING_FAILED` | `DOCUMENT_TRUNCATED` | EOF inside a record, comment, CDATA, PI, tag or an open prolog construct, or with the root open. Also any read failure, including a corrupt or truncated gzip stream |
| | `TOP_LEVEL_TEXT` | Non-whitespace text directly in the root. Also, fail-closed: CDATA, a DOCTYPE, junk markup, or an end tag that does not close the root, directly in the root. A nested child with the record's own name ends that record early, and its stray close tag lands here |
| | `CONTENT_AFTER_ROOT` | An element, text or other markup after the root closes |
| | `NO_ROOT` | No root element. Also, fail-closed: text or other markup before the root |
| | `RESYNC_LIMIT_EXCEEDED` | No close tag within `maxRecordBytes + maxResyncBytes` |
| | `DEPTH_LIMIT_EXCEEDED` | More than `maxXmlDepth` open elements in a record, the record element included |
| | `PROLOG_LIMIT_EXCEEDED` | More than `maxPrologBytes` before the end of the root start tag |
| | `DECOMPRESSED_LIMIT_EXCEEDED` | A `.gz` stream above `maxDecompressedBytes` |
| `UNSUPPORTED_ENCODING` | | A declared encoding other than UTF-8, ISO-8859-1 or US-ASCII, no alias accepted. Also, fail-closed: UTF-16 or UTF-32 input, a declaration that is late or unreadable, and a UTF-8 byte order mark on another encoding |
| `UNSUPPORTED_COMPRESSION` | | Any compression suffix other than `.gz`, and a `.gz` name on bytes that are not gzip, or whose first header has reserved flag bits, another method or a wrong header CRC |
| `TRAILING_COMPRESSED_BYTES` | | After the last complete gzip member, bytes that do not begin another complete, valid member. The offset is the compressed offset of the first such byte. Concatenated valid members, empty and whitespace members included, are one stream. The planning scan and the map-side reader use the same member reader, so they refuse alike |
| `UNSAFE_RUN_PATH` | | A run directory, input or declarations path that is not absolute, or holds a character outside ASCII letters, digits and `/ . _ - =`. The detail names the character as `U+XXXX`, and the offset is its index in the path. The driver writes nothing for it: the check runs before the run directory is looked at |
| `ENTITY_TABLE_REFUSED` | `EXTERNAL_ENTITY`, `PARAMETER_ENTITY`, `NESTED_REFERENCE`, `MARKUP_IN_VALUE`, `REDEFINITION`, `TOO_MANY_ENTITIES`, `VALUE_TOO_LONG`, `TABLE_TOO_LARGE`, `MALFORMED_DECLARATION` | The table rules. Also, fail-closed: a second DOCTYPE, an unreadable DOCTYPE, any declaration of a predefined entity, and a character reference that resolves to `<` or `&` |

The driver refuses these too, as `REFUSED`, before planning: an unsafe path, an input above `maxInputBytes`, an occupied run directory, a missing input, and an invalid parameter. The path check runs first, before the run directory is even looked at.

`.gz` input is decompressed by `GzipMemberStream`, not `GZIPInputStream`, which was measured to accept trailing bytes without notice. It parses every header and trailer itself (RFC 1952), inflates with a raw `Inflater`, checks each member's CRC and size, and counts compressed bytes exactly.

A reader that sees the input differ from the plan writes a `READER_REFUSAL` signal and fails the task. The run is then `FAILED` (exit 3), with the refusal code in its detail.

A change that does not break framing is caught after J01 by two checks, both before J01 is published, so a mismatch publishes nothing and no later job runs:

- J01's `INPUT` must equal the planning scan's record count, or the run is `FAILED` with `PLAN_RECORD_MISMATCH`.
- The input is hashed again, and its size and SHA-256 must equal what the manifest names, or the run is `FAILED` with `INPUT_CHANGED`.

The hash is of the bytes before and after J01, not of the bytes J01's tasks read. A file changed and then restored while J01 ran would pass both checks.

What is written before a refusal:

- The driver writes nothing for a refusal of its parameters, an unsafe path or an occupied run directory, because those checks run before the run directory is created.
- For any later refusal (`maxInputBytes`, a planning refusal), the driver has created the run directory, and it writes `run-outcome.json` there and nothing else.
- The harness (`LocalPipelineRunner`) validates `--snapshot` with the driver's label rule, and checks `--run-root` and `--log-dir` against `modules/hadoop/target`, while parsing, before any write. Before starting the child, `LocalRunSupervisor` checks the normalized `jvm-tmp` and log paths, and the real path of their nearest existing ancestor, against `modules/hadoop/target`. Only then does it create those two directories, which the child's refusal leaves in place.

## Bounds

| Bound | Value | Kind | Enforced at |
|---|---|---|---|
| `maxInputBytes` | 32 MiB | Run, `REFUSED` | Driver, before planning |
| `maxDecompressedBytes` | 64 MiB | Run, `REFUSED` | Planning scan, `.gz` only |
| `maxRecordBytes` | 1 MiB | Record reject | Reader buffer |
| `maxResyncBytes` | 4 MiB | Run, `REFUSED` | Planning scan |
| `maxPrologBytes` | 1 MiB | Run, `REFUSED` | Planning scan |
| `maxXmlDepth` | 32 | Run, `REFUSED` | Planning scan |
| `maxEntityCount` | 4096 | Run, `REFUSED` | Table load |
| `maxEntityValueCodePoints` | 16 | Run, `REFUSED` | Table load |
| `maxEntityTableBytes` | 1 MiB | Run, `REFUSED` | Table load, and the declarations file |
| `maxEntityRefsPerRecord` | 10000 | Record reject | Rewrite pass |
| `maxRejectExcerptBytes` | 256 | Format | Reject writer |
| `maxGroupValues` | 1024 distinct values | Run, `BOUND_EXCEEDED` | J01 reducer |
| `teamReportThreshold` | 100 | Report only | J07 |
| `maxPairsTotal` | 1,000,000 | Run, `BOUND_EXCEEDED`; J08 not submitted | Driver, after J07 is published |
| `maxPairsPerTask` | 1,000,000 | Run, `BOUND_EXCEEDED` | J08 mapper |
| `maxWorkDirBytes` | 256 MiB | Run, `BOUND_EXCEEDED` | Polled watchdog, and once after each job |
| `deadline` | 180 s per job | Run, `TIMED_OUT` or `TIMED_OUT_KILL_UNCONFIRMED` | The clock starts before planning and submission |
| `killGrace` | 10 s | After a kill request | Driver, and the supervisor between its signals |
| Harness process limit | 600 s | Process | `LocalRunSupervisor`, the parent of the child JVM |

A task cannot reliably hand its message or counters to the client when it fails in local mode. So a task that hits a bound first writes a small file to `<JobName>/signals/`, outside the output, and the driver reads it to type the outcome.

The watchdog walks the run directory every 250 ms on its own thread and records the peak. It is polled, so it is not a disk quota: overshoot can reach the write rate times the interval, plus one walk. `run-outcome.json` records the peak and the overshoot.

### Planning scan cost

Every input byte is read four times, sequentially:

| Read | When | Deadline | Other bounds |
|---|---|---|---|
| 1. Hash for the manifest | Before planning | None | The watchdog and the harness process limit |
| 2. Planning scan | Before submission, inside J01's clock | J01's deadline | The watchdog, the process limit, and every planning bound |
| 3. J01's map tasks | During J01 | J01's deadline | The watchdog, the process limit, and the record bounds |
| 4. Re-hash (F2) | After J01 succeeds, before J01 is published | None: J01's deadline no longer applies | The watchdog and the process limit |

A `.gz` input is decompressed twice, in reads 2 and 3. Reads 1 and 4 hash the compressed file. This is acceptable under `maxInputBytes`. It must be revisited for corpus scale, which is not decided here.

## Outcomes and kill states

| Outcome | Exit | Meaning |
|---|---|---|
| `SUCCEEDED` | 0 | Every job verified and published, and `run-completion.json` finalized and read back through the gate |
| `REFUSED` | 2 | Before any job |
| `FAILED` | 3 | A job failed, an invariant did not hold, or publication did not verify |
| `BOUND_EXCEEDED` | 4 | A run bound was hit |
| `TIMED_OUT` | 5 | Deadline passed, and the job reported complete after the kill |
| `TIMED_OUT_KILL_UNCONFIRMED` | 6 | Deadline passed with no acknowledgement within `killGrace`, or planning or submission passed the deadline |

Planning and `job.submit()` each run on their own thread, bounded by the remaining deadline. When submission meets the deadline, a guard gives the kill to exactly one side:

- If the driver gives up while `submit` is still running, the run is `TIMED_OUT_KILL_UNCONFIRMED` with `KILL_UNCONFIRMED`, and the submitting thread kills the job when, and if, its `submit` returns. The driver does not observe that late kill.
- If `submit` returned just before the driver gave up, the driver sees the job and requests the kill itself, recording `KILL_REQUESTED` and then `KILL_ACKNOWLEDGED` (`TIMED_OUT`) or `KILL_UNCONFIRMED` (`TIMED_OUT_KILL_UNCONFIRMED`).

`TIMED_OUT_KILL_UNCONFIRMED` from a deadline that passed during planning or submission means that no confirmation was possible: there was no job to kill, or none the driver could reach. It does not mean that a job was killed. The run then records `KILL_UNCONFIRMED` alone, with no `KILL_REQUESTED`.

Kill states are always reported separately.

- `KILL_REQUESTED`: `killJob` was called.
- `KILL_ACKNOWLEDGED`: the job reports complete. Task threads may still run. A test shows a mapper that ignores interrupts still running after this state.
- `KILL_CONFIRMED`: the parent observed the child JVM's exit. Only `LocalRunSupervisor` can give it, and the driver never does.
- `KILL_UNCONFIRMED`: none of that could be shown.

`LocalRunSupervisor` is on the Test classpath. It starts the child JVM with `ProcessBuilder`, using the parent's own class path: `java.class.path` under plain `java`, or sbt's class loader layers under sbt, so no build change is needed. Past the process limit it records the child's descendants, sends SIGTERM, waits `killGrace`, sends SIGKILL to whatever recorded is still alive, waits `killGrace` again, and confirms with `isAlive`. Its result is `CLEAN_EXIT`, `TERMINATED_AFTER_TERM`, `TERMINATED_AFTER_KILL` or `TERMINATION_UNCONFIRMED`. The child runs with `-XX:-UsePerfData` and `java.io.tmpdir` set to the run directory's `jvm-tmp/`. `LocalPipelineRunner` exits with the child's code, 7 when the process limit ended the child, and 8 when termination is unconfirmed. 7 and 8 are harness codes, not pipeline outcomes.

## Publication rule

A job's output is published only when all of these hold:

1. `_SUCCESS` exists.
2. `job-completion.json` exists, written after the job, holding the job name, run ID, snapshot, input digests, and each output file's path, size and SHA-256.
3. Every listed file matches, and no unlisted file exists. Only checksum sidecars (`.*.crc`) are ignored.
4. For pair output, `run-completion.json` is also finalized, by an atomic rename from a temporary name after J08 is verified, and it names the SHA-256 of all three job completions.

### The commit point and the size policy

The publication commit point is the atomic rename of `_run-completion.json.tmp` to `run-completion.json` (`PublicationWriter.commitRunCompletion`). Before it, no public entry point accepts the run's pairs. After it, they may be accepted. Finalization runs in this order, after J08 is verified and its `job-completion.json` written:

1. Stage the run completion under `_run-completion.json.tmp`.
2. Stop the watchdog's polling and wait for its thread, then take one final sample. The run directory then holds every byte the run has written: every job's output and completion, `run-manifest.json`, J08's completion and the staged run completion.
3. If any sample, this one or an earlier poll, saw more than `maxWorkDirBytes`, the run is `BOUND_EXCEEDED` and nothing is committed.
4. Render the success `run-outcome.json` now. Its `peakWorkDirBytes` includes its own byte length, so it is rendered until that length is stable. If the final sample plus those exact bytes would pass `maxWorkDirBytes`, the run is `BOUND_EXCEEDED` and nothing is committed.
5. Otherwise commit, and read the run back through `openPairs`. A refusal there is a failed run, settled as below.
6. After the driver stops, one more sample is taken. If it sees a breach, the run is `BOUND_EXCEEDED`, never `SUCCEEDED`. Nothing of the run writes between the commit and this sample, so only a writer outside the run could cause it.
7. Write the rendered outcome text unchanged. Its bytes were counted in step 4. If the write fails, the run is not a success: it is `FAILED` and settled as below.

What the size policy covers:

- Checked: every byte under the run directory at the final sample, which follows every write of a successful run except `run-outcome.json`, plus the exact bytes of that `run-outcome.json`. A successful run's reported peak is its run directory's real final total.
- Not checked against the limit: the `run-outcome.json` of a run that did not succeed. It is written after the failure is decided, and no commit depends on it. Also not checked: anything written by another process after the last sample.
- During jobs the watchdog is polled, so overshoot between polls is still possible and is recorded, not prevented.

On a refusal at step 3 or 4, the staged `_run-completion.json.tmp` stays in place. `run-outcome.json` names it in `stagedRunCompletion`, and its `runCompletion` field is `STAGED_NOT_COMMITTED`. Nothing is deleted.

### Settling a failure after the commit

Every unsuccessful path ends in one step, `settle`, before `DblpPipeline.run` returns. It covers a gate refusal at step 5, a breach at step 6, a failed outcome write at step 7, and any non-fatal exception. The driver catches every non-fatal exception (`scala.util.control.NonFatal`), so none escapes `DblpPipeline.run`, and the run returns a result with a nonzero exit code. A fatal throwable is not caught: see Crashes below.

If the run completion was committed, `settle` withdraws it first: `run-completion.json` is renamed to `_run-completion.json.revoked`, keeping its bytes. An existing file at the revoked name is never replaced, and nothing is deleted or overwritten. The withdrawal is then checked: the run is reported as revoked only if `run-completion.json` is gone from its name and a fresh `openPairs` refuses. Otherwise the revocation failed, and that is reported, not hidden.

The `runCompletion` state, in the result and in `run-outcome.json`:

| State | Meaning |
|---|---|
| `NOT_STAGED` | No run completion was written |
| `STAGED_NOT_COMMITTED` | Staged but refused before the commit. `_run-completion.json.tmp` stays |
| `COMMITTED` | Committed, and the run succeeded |
| `REVOKED` | Committed, then withdrawn after a failure, and a check shows the gate refusing |
| `REVOCATION_FAILED` | Committed, a withdrawal was needed, and it was not shown to happen. `run-completion.json` may still be in place, and the gate may accept the pairs of this failed run. The detail says "revocation failed" |

`pairsPublished` is true while the commit is in place and was not shown to be withdrawn. It is true for `SUCCEEDED`, and also for `REVOCATION_FAILED`. It is false only when no commit happened or a check showed the withdrawal.

`run-outcome.json` is written after the settlement whenever it can be. If it cannot, for example because something occupies its name, the run still returns its result, and the detail adds "run-outcome.json could not be written". `writeAtomically` checks its target before writing its temporary file, so a write refused by that pre-check leaves no stray outcome text. A write that fails after the temporary file was created, for example because the rename fails, the target appears in the meantime, or the write itself fails, leaves `_run-outcome.json.tmp` in place, holding the text it was writing or part of it. If that was the success text, the failure outcome that follows cannot be created under the same temporary name, and the run reports it as not written. Nothing removes the temporary file.

### Final-state guarantee

When `DblpPipeline.run` returns:

- `SUCCEEDED`, exit 0: `run-completion.json` is committed, the run passed `openPairs` after the commit, and `run-outcome.json` holds the counted success text.
- `REFUSED`, exit 2: no job ran, and no run completion exists.
- `FAILED`, `BOUND_EXCEEDED`, `TIMED_OUT`, `TIMED_OUT_KILL_UNCONFIRMED` (exit 3 to 6): if a commit happened, the state is `REVOKED` and the gate refuses the pairs, or it is `REVOCATION_FAILED` and the result says the pairs may still be accepted. If no commit happened, the gate refuses the pairs.

These hold only for a driver that returns. They are not isolation.

- **Concurrent readers.** Between the commit, step 5, and a later withdrawal, `run-completion.json` is in place, and a concurrent `openPairs` may accept the pairs. Revoking afterwards cannot take back what was read. On a successful run the window never closes, by design. On a failed run it lasts from the commit to `settle`: the post-commit gate check, the final sample, and at most one outcome write. That is a bounded number of local file operations, not a time bound. No lock or reader notification exists.
- **Crashes.** A JVM crash, `SIGKILL` or power loss after the commit and before `settle` leaves the run committed, whatever the run would have reported. So does a fatal throwable that `NonFatal` does not catch, such as an `OutOfMemoryError` or another `VirtualMachineError`, a `LinkageError` or an `InterruptedException`: it propagates out of `DblpPipeline.run` to an in-process caller, and nothing withdraws the commit. The harness may then report the process as killed while `run-completion.json` stands. A reader that needs more than the gate's checks must also read `run-outcome.json` and the harness result.
- **Revocation failure.** If the rename cannot happen, for example because the revoked name is occupied, the run reports `REVOCATION_FAILED`, `pairsPublished` true, and a nonzero exit. The commit then stays acceptable to the gate until a human acts.

So the remaining exposure after a failure that the driver survives is bounded to the operations named above. After a crash, or a revocation that fails, it is not bounded: the run stays published until a human acts.

### Completion schemas

The gate reads both manifests strictly. One invalid member refuses the whole manifest: nothing is filtered, skipped or defaulted. A refused job completion is `MALFORMED_MANIFEST`, and a refused run completion is `MALFORMED_RUN_COMPLETION`.

- `job-completion-v1`:
  - An object with exactly `schemaVersion`, `job`, `runId`, `snapshot`, `inputs`, `files`.
  - `job`, `runId` and `snapshot` are non-empty strings.
  - `inputs` and `files` are arrays, and either may be empty. A job with no input files, such as J07 after a J01 that published no works, lists `inputs: []`. Output with no part file lists `files: []`.
  - Each member of either array is an object with exactly `path` (a non-empty string), `bytes` (a non-negative integer, digits only) and `sha256` (`sha256:` and 64 lowercase hex).
  - A `files` path is relative to the output directory, with no empty, `.` or `..` segment, and is listed once. An `inputs` path may be absolute.
- `run-completion-v1`:
  - An object with exactly `schemaVersion`, `runId`, `snapshot`, `jobs`, `pairBudget`, `emittedPairs`.
  - `runId` and `snapshot` are non-empty strings, and `pairBudget` and `emittedPairs` are non-negative integers.
  - Each `jobs` member is an object with exactly `job` (a non-empty string) and `completionSha256` (`sha256:` and 64 lowercase hex), and no job is named twice.
  - An empty `jobs` array is structurally valid, and the gate then refuses it as `COMPLETION_MISMATCH`, because it names none of the three completions.

Neither manifest is signed or authenticated. These rules are structure, not trust.

`PublicationGate.open` is the only way to read a predecessor: J07 reads J01, and J08 reads J07, only through it. No public entry point accepts pairs unless the run completion is finalized and matches. `PublicationGate.openPairs` checks rule 4. `PublicationGate.open` applies exactly those checks to J08 output, on the run directory that holds it, and refuses J08 output outside a run directory's layout as `NOT_IN_RUN_LAYOUT`. The job-only check, `openJob`, is package-private: the driver uses it to verify a job it just ran.

A failed run may hold temporary or partial physical files, including complete pair part files with `_SUCCESS`. Nothing deletes them, and nothing claims they are absent. When a task fails, Hadoop's own job abort removed the `_temporary` tree in the tests, and this module deleted nothing.

Spark cannot use this Hadoop-local gate. That is a gap for Phase 6, and no core contract was added for it.

## Running locally

From the repository root, on Java 17, through the offline wrapper:

```text
./docs/agent-runs/phase-04/phase-4b1/tools/offline-sbt.sh "export hadoop/Test/fullClasspath"
java -cp <that class path> scholarchain.hadoop.LocalPipelineRunner \
  --input <file> --evidence-class REAL_RESERIALIZED|SYNTHETIC --snapshot <label> \
  --base-commit <sha> --tree-statement <text> \
  --run-root <dir under modules/hadoop/target> --log-dir <dir under modules/hadoop/target>
```

`--evidence-class`, `--snapshot`, `--base-commit` and `--tree-statement` have no default. `--run-id`, `--split-bytes`, `--reducers`, `--declarations`, `--process-limit-seconds` and `--kill-grace-seconds` are optional.
