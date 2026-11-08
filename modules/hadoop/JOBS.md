# ScholarChain Hadoop jobs (Phase 4B2, local mode)

This file describes what exists in `modules/hadoop` today: J01 `DblpExtractJob`, J07 `PublicationTeamJob` and J08 `CoauthorPairExpansionJob`, the driver `DblpPipeline`, the publication gate and the local harness. Local mode only (`mapreduce.framework.name=local`). Nothing here has run on EMR. The sections below add J02 (Phase 4C, 4G), J03 and J04 (Phase 4D, 4H), J05 and J06 (Phase 4E) and J09 `GraphCandidateExportJob` (Phase 4J), each with its own driver, completion and gate.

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
| Test fixtures | `datasets/samples/dblp-real/dblp-real-sample.xml` (REAL_RESERIALIZED), `datasets/samples/fixtures/dblp-seed-works.synthetic.xml` (SYNTHETIC), `datasets/samples/dblp-raw/dblp-raw-subset-v1.part-01.xml` with `--declarations datasets/samples/dblp-raw/dblp-2023-06-28.char-entities.dtd` (REAL_RAW_EXTRACT), and documents built in the specs. Evidence classes: `REAL_RESERIALIZED` (real records a sampler re-serialized), `SYNTHETIC` (built fixtures), and `REAL_RAW_EXTRACT` (4F: verbatim records from the held DBLP dump, the tracked raw subset or an authorized derived re-cut; not representative). REAL_RAW_EXTRACT runs are not validated as downstream identifier or candidate inputs in 4F: those gates accept only `REAL_RESERIALIZED` and `SYNTHETIC` J01 runs |

### Record types (R1)

`dblp-slice-v2` (4F) accepts seven types: `article`, `inproceedings`, `proceedings`, `book`, `incollection`, `phdthesis` and `mastersthesis`, each with `recordType` set to its tag. `www`, `person` and `data` are `UNSUPPORTED_RECORD_TYPE`. Each of the ten counts as `RECORD_TYPE_<tag>`, accepted or not. Any other direct child of the root is `UNKNOWN_TOP_LEVEL_ELEMENT`, with its tag in the reject and no counter of its own, so input cannot create counter names without bound. `dblp-slice-v1` (4B2) accepted `inproceedings` only. Its records stay readable downstream, and every other J01 rule is the same under both labels.

### Venue source, editors and counted elements (`dblp-slice-v2`)

| Type | Venue source | Venue ID | `venueType` |
|---|---|---|---|
| `article` | `journal` | `StableIds.venueIdFromJournalName(DBLP, folded name)` | `journal` |
| `inproceedings`, `incollection`, `proceedings` | `booktitle` | `StableIds.venueIdFromName(DBLP, folded name)`, as in `dblp-slice-v1` | none |
| `book`, `phdthesis`, `mastersthesis` | none | none | none |

- `MULTIPLE_VENUES` compares the raw text of the type's source element only. A `journal` or `booktitle` that is not the type's source is counted as `UNMAPPED_CHILD_ELEMENT` and `VENUE_ELEMENT_NOT_SOURCE`, and never rejects. The journal and booktitle ID namespaces never merge, so `VENUE_NAME_VARIANT` is per venue ID.
- Only a direct `author` child becomes a mention. An `editor` is never an author, mention, team member or pair member: it counts `EDITOR_NAMES` and `UNMAPPED_CHILD_ELEMENT`, its `orcid` counts `UNMAPPED_ATTRIBUTE`, and it is never validated and never rejects. `EDITOR_ONLY_WORKS` counts accepted works with no author and at least one editor.
- `school`, `publisher`, `series`, `crossref` and `rel` count their own `*_ELEMENTS` counter and `UNMAPPED_CHILD_ELEMENT`. Their attributes count `UNMAPPED_ATTRIBUTE`.
- Direct children only (depth 2) become an author, title or venue. Markup nested inside one is part of its text, concatenated with no separator. An element nested inside an unmapped child is not counted itself, and its text is not `UNMAPPED_RECORD_TEXT`.
- Zero-author works, editor-only or neither, are accepted. Per-type accepted counts come from `works.recordType`, not from counters.
- J01 has a closed catalog of 59 user counters (`DblpCounters.ExtractCatalog`), within 64 per job (`DblpCounterBudgetSpec`). There is no new reject reason.

### Reject reasons, in check order

Each is a counted `reject-v1` line, and the run continues. Its fields are reason, job, source, snapshot, run ID, offset basis, offset, byte length, SHA-256 of the full record, an excerpt of at most `maxRejectExcerptBytes`, and the tag and key when known. It holds no file path.

| Order | Reason | Condition |
|---|---|---|
| 1 | `RECORD_TOO_LARGE` | Above `maxRecordBytes`, with its close tag proven |
| 2 | `FORBIDDEN_DOCTYPE` | A DOCTYPE inside a record |
| 3 | `MALFORMED_XML` | A frame mismatch found by the scanner |
| 4 | `UNKNOWN_TOP_LEVEL_ELEMENT` | Not a name R1 lists |
| 5 | `UNSUPPORTED_RECORD_TYPE` | `www`, `person` or `data`: a name R1 lists and does not accept |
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
| 17 | `MULTIPLE_VENUES` | Several different raw values of the type's venue source element: `journal` for `article`, `booktitle` for `inproceedings`, `incollection` and `proceedings` |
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
| | `LINK_VALUES_INSPECTED`, `LINK_VALUES_DOI_SHAPED`, `LINK_VALUES_LEXICAL_LEFT` | values, on every parsed record of an accepted type, accepted or not | J01 |
| | `EDITOR_NAMES` | elements: direct `editor` elements, of which `UNMAPPED_CHILD_ELEMENT` | J01 |
| | `EDITOR_ONLY_WORKS` | works: accepted, no author, at least one editor | J01 |
| | `SCHOOL_ELEMENTS`, `PUBLISHER_ELEMENTS`, `SERIES_ELEMENTS`, `CROSSREF_ELEMENTS`, `REL_ELEMENTS` | elements, of which `UNMAPPED_CHILD_ELEMENT` | J01 |
| | `VENUE_ELEMENT_NOT_SOURCE` | elements: a `journal` or `booktitle` that is not the type's venue source, of which `UNMAPPED_CHILD_ELEMENT` | J01 |

The assembly counters (`MENTIONS` to `SOURCE_URL_EXACT_DUPLICATE`, and the eight `dblp-slice-v2` counters from `EDITOR_NAMES` to `VENUE_ELEMENT_NOT_SOURCE`) count accepted records only. `UNMAPPED_ATTRIBUTE` and `UNMAPPED_CHILD_ELEMENT` record a contract gap: `work-v1` has no slot for those values. The real sample carries no such attribute because its sampler dropped them, which is a G1 limit. Maxima come from `stats` lines, merged by the driver, because counters only add.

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
5. Otherwise commit, and read the run back through `openPairs`. A refusal there is a failed run, settled as below. If the existence check before the commit fails, the run refuses to commit and stays `STAGED_NOT_COMMITTED` (fail closed, 4C-HE-2 F5). If the commit itself throws (4B2 R1, closed in 4C-HE-1), the state is decided by whether `run-completion.json` exists: absent before the commit and present after the throw means this run's commit, so the state is `COMMITTED` and `settle` withdraws it; a file present before the commit is foreign (F7) and the state stays `STAGED_NOT_COMMITTED`. `PipelineSeams.targetExists`, `PipelineSeams.commit` and `PipelineSeams.afterCommit` are test seams at this step (`DblpPostCommitWithdrawalSpec`).
6. After the driver stops, one more sample is taken. If it sees a breach, the run is `BOUND_EXCEEDED`, never `SUCCEEDED`. Nothing of the run writes between the commit and this sample, so only a writer outside the run could cause it.
7. Write the rendered outcome text unchanged. Its bytes were counted in step 4. If the write fails, the run is not a success: it is `FAILED` and settled as below.

What the size policy covers:

- Checked: every byte under the run directory at the final sample, which follows every write of a successful run except `run-outcome.json`, plus the exact bytes of that `run-outcome.json`. The reported peak, `peakWorkDirBytes`, is the largest total that any sample saw during the run: the watchdog's polls, the sample after each job, and the final sample. If the final sample plus the exact bytes of the outcome file is larger, the peak is raised to that sum. So the peak is at least the run directory's final total, and transient Hadoop job files can make it much larger. The bound on the committed run is the check before the commit: the final sample plus the counted outcome bytes must not pass `maxWorkDirBytes`.
- Not checked against the limit: the `run-outcome.json` of a run that did not succeed. It is written after the failure is decided, and no commit depends on it. Also not checked: anything written by another process after the last sample.
- During jobs the watchdog is polled, so overshoot between polls is still possible and is recorded, not prevented.

On a refusal at step 3 or 4, the staged `_run-completion.json.tmp` stays in place. `run-outcome.json` names it in `stagedRunCompletion`, and its `runCompletion` field is `STAGED_NOT_COMMITTED`. Nothing is deleted.

### Settling a failure after the commit

Every unsuccessful path ends in one step, `settle`, before `DblpPipeline.run` returns. It covers a gate refusal at step 5, a breach at step 6, a failed outcome write at step 7, and any non-fatal exception. A breach at step 6 is exercised end to end through the driver by `DblpPostCommitWithdrawalSpec` (4B2 R3, closed in 4C-HE-1). The driver catches every non-fatal exception (`scala.util.control.NonFatal`), so none escapes `DblpPipeline.run`, and the run returns a result with a nonzero exit code. A fatal throwable is not caught: see Crashes below.

If the run completion was committed, `settle` withdraws it first: `run-completion.json` is renamed to `_run-completion.json.revoked`, keeping its bytes. An existing file at the revoked name is never replaced, and nothing is deleted or overwritten. The withdrawal is then checked: the run is reported as revoked only if `run-completion.json` is gone from its name and a fresh `openPairs` refuses. Otherwise the revocation failed, and that is reported, not hidden.

The `runCompletion` state, in the result and in `run-outcome.json`:

| State | Meaning |
|---|---|
| `NOT_STAGED` | No run completion was written |
| `STAGED_NOT_COMMITTED` | Staged but refused before the commit. `_run-completion.json.tmp` stays |
| `COMMITTED` | Committed, and the run succeeded |
| `REVOKED` | Committed, then withdrawn after a failure, and a check shows the gate refusing |
| `REVOCATION_FAILED` | Committed, a withdrawal was needed, and it was not shown to happen. `run-completion.json` may still be in place, and the gate may accept the pairs of this failed run. The detail says "revocation failed" |

`pairsPublished` is true while the commit is in place and was not shown to be withdrawn. It is true for `SUCCEEDED`, and also for `REVOCATION_FAILED`. With no commit of this run, it is the pair gate's answer for a `run-completion.json` that something else placed at the final name (F7), and false when there is none. It is also false when a check showed the withdrawal.

`run-outcome.json` is written after the settlement whenever it can be. If it cannot, for example because something occupies its name, the run still returns its result, and the detail adds "run-outcome.json could not be written". `writeAtomically` checks its target before writing its temporary file, so a write refused by that pre-check leaves no stray outcome text. A write that fails after the temporary file was created, for example because the rename fails, the target appears in the meantime, or the write itself fails, leaves `_run-outcome.json.tmp` in place, holding the text it was writing or part of it. If that was the success text, the failure outcome that follows cannot be created under the same temporary name, and the run reports it as not written. Nothing removes the temporary file.

### Final-state guarantee

When `DblpPipeline.run` returns:

- `SUCCEEDED`, exit 0: `run-completion.json` is committed, the run passed `openPairs` after the commit, and `run-outcome.json` holds the counted success text.
- `REFUSED`, exit 2: no job ran, and no run completion exists.
- `FAILED`, `BOUND_EXCEEDED`, `TIMED_OUT`, `TIMED_OUT_KILL_UNCONFIRMED` (exit 3 to 6): if a commit happened, the state is `REVOKED` and the gate refuses the pairs, or it is `REVOCATION_FAILED` and the result says the pairs may still be accepted. If no commit happened, the gate refuses the pairs, unless a `run-completion.json` that this run did not write is at the final name (F7, the source protocol's G6): the commit refuses to replace it, the state stays `STAGED_NOT_COMMITTED`, nothing is withdrawn, the detail says whether the pair gate accepts or refuses that file, and `pairsPublished` is the gate's answer.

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

Spark cannot use this Hadoop-local gate. For the J09 graph export (Phase 4J) the gap is narrowed by the core contract `graph-export-manifest-v1` (`modules/core`, compiled in `core` and `core212`): a Spark reader checks the manifest, the per-file SHA-256 values, the rows and the counts, without this gate (see the J09 section). For J01, J07 and J08 output no core contract exists, and the gap stays for Phase 6.

## Running locally

From the repository root, on Java 17, through the offline wrapper:

```text
./docs/agent-runs/phase-04/phase-4b1/tools/offline-sbt.sh "export hadoop/Test/fullClasspath"
java -cp <that class path> scholarchain.hadoop.LocalPipelineRunner \
  --input <file> --evidence-class REAL_RESERIALIZED|SYNTHETIC|REAL_RAW_EXTRACT --snapshot <label> \
  --base-commit <sha> --tree-statement <text> \
  --run-root <dir under modules/hadoop/target> --log-dir <dir under modules/hadoop/target>
```

`--evidence-class`, `--snapshot`, `--base-commit` and `--tree-statement` have no default. `--run-id`, `--split-bytes`, `--reducers`, `--declarations`, `--process-limit-seconds` and `--kill-grace-seconds` are optional.

## J02 SourceNormalizeJob (Phase 4C, OpenAlex; Phase 4G, Crossref; Phase 4K, ORCID)

This section was added in Phase 4C. The sections above describe the DBLP chain and are unchanged apart from the 4F changes they record (the J01 types and counters, the evidence classes, F7 and F8). J02 is a separate run with its own driver, `SourcePipeline`. It normalizes provider JSONL to the core records, and it adds the two additive 4C contracts, `source-identifier-assertion-v1` and `source-association-v1`. It reads OpenAlex (ruling B3) and, from Phase 4G, Crossref, under its own rules described in [CROSSREF (Phase 4G, `crossref-slice-v1`)](#crossref-phase-4g-crossref-slice-v1); from Phase 4K it also reads ORCID works records, under the rules of [ORCID (Phase 4K, `orcid-works-slice-v1`)](#orcid-phase-4k-orcid-works-slice-v1). The rest of this section describes OpenAlex unless it says otherwise. Other sources are refused before any write as `UNSUPPORTED_SOURCE`.

The design is frozen in `docs/agent-runs/phase-04/phase-4c/04-hadoop-design-report.md`, then `05`, then `08-frozen-design.md`, then `11-frozen-design-addendum-1.md`, and the later record wins. Local mode only. Nothing here has run on EMR.

Real evidence is five select-limited API records, `datasets/samples/api-pilot/openalex/`. It is not a snapshot. Nothing is established about snapshot shape, abstracts, XPAC, coverage, linkage yield or identity. Every bound is an unevaluated value for bounded local testing.

**Two OpenAlex labels (Phase 4 closure, work order 4C-HE-1).** `openalex-slice-v2` is the default: the `openalex-slice-v1` rules below plus the venue from `primary_location.source` (rows marked v2). `openalex-slice-v1` is still produced on request through the run parameter `SourceRunParams.openAlexPolicy` (`LocalSourceRunner --openalex-policy`), byte-identical to the 4C rules, because the candidate run accepts only v1. A run carries exactly one label, in its `run-manifest.json` `policyVersion` and in every record's provenance; one label never gives two outputs for one input. Any other value is REFUSED before any write, as is any explicitly set OpenAlex label, `openalex-slice-v2` included, on a run of another source (4C-HE-2, F6: the parameter is unset by default; `""`, `SourceRunParams.UnsetOpenAlexPolicy`, is the programmatic unset marker, and `LocalSourceRunner` refuses an empty or blank `--openalex-policy` value as a usage error, 4C-HE-3 C1). The tracked v1 runs stay readable by J03/J04.

### Job contract

| Field | Value |
|---|---|
| Input format | `JsonLinesInputFormat` on one OpenAlex works JSONL file, plain or `.gz`. Hadoop's `LineRecordReader` is never used, because its `maxLineLength` drops a long line silently |
| Input key, value | `LongWritable` line offset on the plan's offset basis (`FILE_BYTE`, or `DECOMPRESSED_STREAM` for `.gz`); `FramedLine`, which never leaves the task |
| Splits | `getSplits` runs `JsonLinesPlanner` once and stores the plan, Base64 JSON, in the job configuration. The driver makes this first call before submission, inside J02's deadline. A range starts at a line start. A `.gz` input is one range |
| Mapper | `SourceNormalizeMapper`: one outcome per line, through `OpenAlexWorkAssembler`. An accepted line emits `(W\|workId, source-bundle-v1)`, plus each distinct `(I\|institutionId, institution-v1)` and `(T\|topicId, topic-v1)`, and under `openalex-slice-v2` its `(V\|venueId, venue-v1)` when it has a venue. A rejected line emits only `(R\|offset\|reason, source-reject-v1)`. In cleanup, each task emits `(F\|name, partial count)` for each nonzero field tally |
| Combiner | None. Repeats must reach a reducer to be counted |
| Partitioner | `StableKeyPartitioner` on the whole key |
| Reducer input | `(key, values)` grouped by `Text` bytes. Values are sorted by unsigned UTF-8 bytes before any decision or write |
| Reducer | `SourceNormalizeReducer`, rules below |
| Outputs | `works` (work-v1), `mentions` (author-mention-v1), `assertions` (source-identifier-assertion-v1), `associations` (source-association-v1), `institutions` (institution-v1), `topics` (topic-v1), `conflicts` (source-bundle-v1), `rejects` (source-reject-v1), `stats`, and `field-tallies`; under `openalex-slice-v2` also `venues` (venue-v1) |
| Output format | `MultipleOutputs` with `LazyOutputFormat` over `TextOutputFormat[NullWritable, Text]`. A named output `x` lies in `output/x/part-r-NNNNN` |
| Expected reducers | 2 by default. A run parameter. Output lines do not depend on it (C3) |
| S3 input and output prefixes | Not yet set. Local paths only |
| Compression | Map output `org.apache.hadoop.io.compress.DefaultCodec`. Final output uncompressed JSONL. Input plain or `.gz` (`GzipMemberStream`) |
| Speculation | Off, as for every job |
| Run layout | `<runRoot>/snapshot=<label>/run=<runId>/SourceNormalizeJob/output/...`, with `run-manifest.json` (`source-run-manifest-v1`) and `run-outcome.json` (`source-run-outcome-v1`) beside it. After a full success, `source-run-completion.json` is there too |
| Idempotency | An occupied run directory is refused. A new attempt needs a new RunId. A partial run stays in place, and nothing deletes anything |
| Gate | `PublicationGate.openSource` is the only way to read a source run. `PublicationGate.open` refuses `SourceNormalizeJob` as `SOURCE_GATE_REQUIRED` |
| Test fixtures | `datasets/samples/api-pilot/openalex/openalex-works.minimized.jsonl` (real API sample, 5 works), `datasets/samples/fixtures/openalex-works.synthetic.jsonl` (synthetic; every line `INVALID_ANCHOR`), and lines built in the specs, all labelled synthetic |

### Framing

- **Lines.** A line is the bytes from a line start up to, not including, the next LF. A CR before the LF is part of the line: it is JSON whitespace, and it is in the line's byte length and SHA-256. A lone CR and U+2028 are ordinary bytes.
- **Edge cases.**
  - An empty line is a record.
  - A trailing LF at EOF adds no record.
  - A final line without an LF is a record, counted `NO_FINAL_NEWLINE`.
  - A 0-byte input, or a `.gz` input that yields 0 bytes, is REFUSED as `EMPTY_INPUT`.
  - A missing input is REFUSED before planning.
- **Exactly once.** A line belongs to the range that holds its first byte. A plain-input reader starts at the byte before its range and requires it to be an LF. It yields every line that starts in its range. It refuses, as `READER_REFUSAL` with `INPUT_CHANGED` and then FAILED, if the input ends inside the range or if its line count differs from the plan's count for that range.
- **Over-length lines.** A line above `maxRecordBytes` is framed in full: its length and SHA-256 cover every byte, and only `maxRecordBytes` are kept. It is the reject `RECORD_TOO_LARGE`, never a skip. Because an LF always ends a line, no resync bound is needed.
- **Checks before publication.** These run before J02 is published, so a mismatch publishes nothing:
  - J02's `INPUT` must equal the plan's line count, or the run is FAILED with `PLAN_RECORD_MISMATCH`;
  - the input is re-hashed (F2), and a difference is FAILED with `INPUT_CHANGED`.
  The re-hash is of the bytes before and after the job, so a file changed and restored during the job passes.

### Bounds

| Bound | Default | Checked | Outcome |
|---|---|---|---|
| `maxInputBytes` | 32 MiB | Driver, before planning | REFUSED |
| `maxDecompressedBytes` | 64 MiB | Planning scan and reader, `.gz` only | REFUSED `FRAMING_FAILED` (`DECOMPRESSED_LIMIT_EXCEEDED`); in a task, FAILED |
| `maxRecordBytes` | 1 MiB | Reader buffer | Reject `RECORD_TOO_LARGE` |
| `maxRecords` | 1,000,000 | Planning scan | REFUSED `RECORD_LIMIT_EXCEEDED` |
| `maxSplits` | 4096 | Planning scan | REFUSED `SPLIT_LIMIT_EXCEEDED` |
| `maxJsonDepth` | 64 | String-aware byte pre-scan, before parsing | Reject `JSON_TOO_DEEP` |
| `maxAuthorsPerWork` | 5000 | Pre-count on the parsed tree | Reject `TOO_MANY_AUTHORS` |
| `maxArrayMembers` | 1024 | Pre-count: each `observed_orcids`, `raw_affiliation_strings`, `institutions` and `topics` array, and the members of `ids` | Reject `TOO_MANY_ARRAY_MEMBERS` |
| `maxAssertionsPerWork` | 25000 | Pre-count of string values at ID paths, before any `derive` | Reject `TOO_MANY_ASSERTIONS` |
| `maxAssociationsPerWork` | 25000 | Pre-count of institution members, topic members and `primary_topic` | Reject `TOO_MANY_ASSOCIATIONS` |
| `maxBundleBytes` | 4 MiB | Bounded render: each record is rendered by its codec, and the UTF-8 length is tracked while appending | Reject `BUNDLE_TOO_LARGE` |
| `maxRejectExcerptBytes` | 256 | Reject writer | Format |
| `maxGroupValues` | 1024 distinct values | Reducer, W, I, T, R and (v2) V groups. F groups are exempt and summed while streaming | BOUND_EXCEEDED, signal `MAX_GROUP_VALUES` |
| `maxGroupBytes` | 64 MiB of distinct-value bytes | Reducer, W, I, T, R and (v2) V groups | BOUND_EXCEEDED, signal `MAX_GROUP_BYTES` |
| `maxWorkDirBytes` | 256 MiB | Polled watchdog, a sample after the job, the final sample plus the exact outcome bytes, and the driver's last sample | BOUND_EXCEEDED |
| `deadline` | 180 s, covering planning, submission and the job | Driver | TIMED_OUT or TIMED_OUT_KILL_UNCONFIRMED |
| `killGrace` | 10 s | Driver and supervisor | — |
| Harness process limit | 600 s | `LocalRunSupervisor`, through `LocalSourceRunner` | Harness exit 7 or 8 |

A pre-count treats a container of the wrong type as zero members, and the field visit then rejects it as `MALFORMED_FIELD`.

The declared peak mapper memory for one line is the sum of:
- the parse tree, bounded by `maxRecordBytes` and `maxJsonDepth`;
- one `work-v1` record and up to `maxAuthorsPerWork` mentions;
- at most `maxAssertionsPerWork + maxAssociationsPerWork` derived records;
- one render buffer of at most `maxBundleBytes` bytes.

A module test runs one line at every bound together, under the test JVM heap, and shows a typed result. That is evidence for the declared bound, not a proof.

### Field rules

**Field classes.**
- **ID fields** produce assertion `rawValue`s. Within a field the checks run in this order:
  1. wrong JSON type, which is `MALFORMED_FIELD`;
  2. blank (`Text.isBlank`), which is a tally with no assertion;
  3. the contract's raw-value rules, `SourceAssertionRules.rawValueProblem`: a control character, an unpaired surrogate, or more than 512 UTF-16 units is `INVALID_TEXT`.
  So `"\t"` is blank, and `"0000-0002-1825-0097\n"` is rejected.
- **Text fields** are `title`, `type`, `raw_author_name`, `author.display_name`, `raw_affiliation_strings[*]`, and the `display_name` of institutions and topics. Only U+0000 or an unpaired surrogate is `INVALID_TEXT`.
- **Normalization.** An assertion's `normalizedValue` comes only from core `SourceIdentifierNormalization`. Entity IDs come only from `StableIds.openAlexWorkId`, `openAlexInstitutionId` and `openAlexTopicId`.

| Field | Missing or JSON null | Blank (ID class) | Valid, but fails the provider grammar | Valid |
|---|---|---|---|---|
| `id` | Reject `MISSING_ID` | Reject `MISSING_ID` | Reject `INVALID_ANCHOR`, including `fixture-openalex:*`, `http:`, a trailing slash and a lower-case `w` | `openalex:W…` work ID; assertion `openalex-work` |
| `ids` | Tally | — | Not an object, or a key outside the `SourcePath` key grammar: `MALFORMED_FIELD` | Members visited in document order |
| `ids.openalex` | Tally | Tally | Assertion with no normalized value; tally | Assertion. Tally `IDS_OPENALEX_DIFFERS` when its normalized value is not the `id`'s, or is absent |
| `doi`, `ids.doi` | Tally | Tally | Assertion with no normalized value | Assertion `doi`, normalized by `lexicalDoi` plus `hasDoiShape`. The J01 R3 rule then fills `WorkRecord.doi` |
| `ids.mag`, `ids.pmid`, `ids.pmcid` | Tally | Tally | — | Assertion with no normalized value |
| other `ids.<key>` | Tally | Tally | — | Assertion `openalex-ids-other` with no normalized value |
| `title` | Reject `MISSING_TITLE` | Reject `MISSING_TITLE`, also when `folded` is a Left | — | `title` raw, `normalizedTitle` folded. No fallback to `display_name` |
| `display_name` | Tally | Tally | — | Not stored. Tally `TITLE_DISPLAY_NAME_DIFFERS` |
| `type` | `recordType` None; tally | None; tally | — | `recordType` |
| `publication_year` | None; tally | — | A number that is not exactly 4 ASCII digits inside `Limits`: `INVALID_YEAR` | `year` |
| `authorships` | `[]`; tally `ZERO_AUTHOR_WORK`, also for `[]` | — | A null member: `MALFORMED_FIELD`, because `position` must equal the index | `position` = index |
| `authorships[i].author` | Tally; no IDs and no display name | — | — | — |
| `author.id` | Tally; no assertion | Tally | Assertion `openalex-author` with no normalized value, covering sentinels, `null` and `deleted` markers, W-shaped and fixture IDs; tally | Assertion normalized to the bare `A…` |
| `author.orcid`, `raw_orcid` | Tally | Tally | Assertion with no normalized value; tally | Assertion normalized to the bare iD |
| `author.observed_orcids` | Tally | Blank member: tally | — | One assertion per member. A null member: tally, skipped. Several distinct normalized iDs across the three paths: tally `MULTI_ORCID_CANDIDATE`, none chosen |
| `raw_author_name` | Falls back to `author.display_name`, tally `RAW_NAME_FALLBACK` | Falls back the same way | — | `rawName` exact, `normalizedName` folded, `homonymSuffix` None. Neither name usable: reject `BLANK_AUTHOR` |
| `raw_affiliation_strings` | `[]`; tally | A blank member: tally, omitted | — | `affiliationsRaw`. A null member: tally, omitted |
| `institutions` | `[]`; tally | — | — | A null member: tally, skipped; raw indexes are kept |
| `institutions[j].id` | No entity and no association; tally | Tally | Assertion on the MENTION, no normalized value, no entity, no association; tally `INSTITUTION_ID_NOT_NORMALIZED` | Assertion on the INSTITUTION; association `MENTION_INSTITUTION` at `authorships[i].institutions[j]`, `sourceIndex` j, no score |
| `institutions[j].ror` | Tally | Tally | — | Assertion `ror` on the INSTITUTION when the `id` normalized, otherwise on the MENTION. Never in `externalIds` |
| `institutions[j].display_name` | No institution record; association kept; tally | Same | — | `institution-v1` record |
| `topics`, `primary_topic` | Tally | — | — | A null `topics` member: tally, skipped |
| `topics[k].id`, `primary_topic.id` | No record and no association; tally, and `TOPIC_SCORE_DROPPED` when a score is present | Tally, and `TOPIC_SCORE_DROPPED` when a score is present | Assertion on the WORK, no normalized value, no record, no association; tally `TOPIC_ID_NOT_NORMALIZED`, and `TOPIC_SCORE_DROPPED` when a score is present | Assertion on the TOPIC; association `WORK_TOPIC` at `topics[k]` (`sourceIndex` k), or `WORK_PRIMARY_TOPIC` at `primary_topic` (`sourceIndex` None) |
| topic `display_name` | No topic record; association kept; tally | Same | — | `topic-v1` record |
| topic `score` | `score` null; tally | — | A number longer than 64 characters or outside `ScoreText`: `MALFORMED_FIELD` | The exact `WNumber` text, as a JSON string |
| `abstract_inverted_index` | — | — | — | Tally `ABSTRACT_NOT_PROCESSED`; not stored |
| `primary_location` (v2) | No venue; tally `FIELD_MISSING_PRIMARY_LOCATION` or `FIELD_NULL_PRIMARY_LOCATION` | — | Not an object: `MALFORMED_FIELD` | Only `source` is read; every other key is `UNMAPPED_NESTED_FIELD`. Under v1 the whole key is `UNMAPPED_TOP_LEVEL_FIELD`, as in 4C |
| `primary_location.source` (v2) | No venue; tally `FIELD_MISSING_PRIMARY_LOCATION_SOURCE` or `FIELD_NULL_PRIMARY_LOCATION_SOURCE` | — | Not an object: `MALFORMED_FIELD` | Only `id` and `display_name` are read; every other key, `type` included, is `UNMAPPED_NESTED_FIELD`. `venueType` is None |
| `primary_location.source.id` (v2, ID class) | Tally; the venue, if any, has `externalIds` `[]` and tally `SOURCE_ID_MISSING_OR_MALFORMED` | Same | Not `S<digits>` after removing exactly `https://openalex.org/` (or bare): `externalIds` `[]`, tally `SOURCE_ID_MISSING_OR_MALFORMED`. Never a reject and never an assertion | `externalIds = [ExternalId("openalex", "S<digits>")]` on the venue |
| `primary_location.source.display_name` (v2, text class) | No venue; tally | No venue; tally | — | The venue: `name` raw, `normalizedName` folded, `venueId = StableIds.venueIdFromName(OPENALEX, folded)` (the J01 and Crossref pattern), `venueType` None. `WorkRecord.venueId` is that ID |
| `is_xpac` | Missing: nothing. JSON null: tally `XPAC_FLAG_UNREADABLE` | — | Not a boolean: tally `XPAC_FLAG_UNREADABLE` | `true`: tally `XPAC_WORK`; `false`: nothing; the work is kept either way |
| Any other key | — | — | — | Tally `UNMAPPED_TOP_LEVEL_FIELD` or `UNMAPPED_NESTED_FIELD` |
| Wrong JSON type anywhere above | — | — | — | Reject `MALFORMED_FIELD`, with `fieldPath` built only from fixed names and indexes |

**Fixed values.**
- `arxivId` and `abstractTextRef` are None. `venueId` is None under `openalex-slice-v1`; under `openalex-slice-v2` it is the venue's ID when `primary_location.source.display_name` is usable, otherwise None.
- `sourceUrls` is `[]`.
- `AuthorMention.sourceAuthorIds` is `[]`: the assertions are the single place author IDs live (R2). J01 is unchanged.
- `institution-v1` and `topic-v1` records carry `externalIds` `[]`.

**Provenance.**
- Works, mentions, assertions and associations: `sources = [SourceRef(OPENALEX, snapshot, bare W)]`, producer `SourceNormalizeJob`, policyVersion the run's label (`openalex-slice-v1` or `openalex-slice-v2`), no `textHash`. CROSSREF records use `SourceRef(CROSSREF, snapshot, recordId)` and `crossref-slice-v1` (Crossref subsection).
- Institution and topic records: `sources = []` and `sourcesPointer = associations-by-toId:<id>`, as for J01 venues. So one entity seen under many works gives byte-identical values, and they collapse.
- Venue records (v2): `sources = []` and `sourcesPointer = works-by-venueId:<venueId>`, as for J01 and Crossref venues. The venue of a conflicted work is still published (V groups are separate from W groups), and its pointer then resolves only to that work's `conflicts` lines.

Nothing here decides an identity. An ORCID, a DOI or an OpenAlex author ID is a provider assertion, and no winner is chosen among candidates.

### Reject reasons (`source-reject-v1`), in precedence order

Exactly one rule decides: the first failure in this order wins.

1. Line level: `RECORD_TOO_LARGE`, `BLANK_LINE`, `INVALID_ENCODING` (a leading BOM, or strict UTF-8 that fails), `JSON_TOO_DEEP`, `MALFORMED_JSON` (including a duplicate key, trailing content and a raw control character in a string), `NOT_A_JSON_OBJECT`.
2. Pre-count bounds: `TOO_MANY_AUTHORS`, `TOO_MANY_ARRAY_MEMBERS`, `TOO_MANY_ASSERTIONS`, `TOO_MANY_ASSOCIATIONS`.
3. Field visit. Within a field the checks run wrong type (`MALFORMED_FIELD`), then ID-class blank, then text (`INVALID_TEXT`), then the field's own reason. The fields are visited in this order:
   - top level: `id` (`MISSING_ID`, `INVALID_ANCHOR`), `ids` and its members, `title` (`MISSING_TITLE`), `display_name`, `type`, `publication_year` (`INVALID_YEAR`), `doi`;
   - `authorships` by index: `author`, `author.id`, `author.orcid`, `author.observed_orcids`, `raw_orcid`, `raw_author_name` and its fallback (`BLANK_AUTHOR`), `raw_affiliation_strings`, then `institutions` by index (`id`, `ror`, `display_name`);
   - `primary_topic`, then `topics` by index (`id`, `display_name`, `score`);
   - v2 only: `primary_location`, then `primary_location.source`, then its `id` and `display_name`. It is visited after `topics`, so every v1 precedence is unchanged;
   - `abstract_inverted_index`, `is_xpac`.
4. `SCHEMA_FAILURE`, from a contract `create`, then `BUNDLE_TOO_LARGE`. `SCHEMA_FAILURE` is defensive: every value is checked before its `create`, and no test reaches it.

**`source-reject-v1` fields.** The fields are those of reject-v1, in the same order, except that `fieldPath` replaces `tag`:
- `reason`, `job`, `source`, `snapshot`, `runId`, `offsetBasis`;
- `offset`: of the line's first byte;
- `byteLength` and `sha256`: of the line without its LF;
- `excerpt`: UTF-8 with replacement, at most `maxRejectExcerptBytes`;
- `fieldPath`;
- `key`: the raw top-level `id`, when the line parsed and it is well formed and at most 512 units.

It holds no path, clock or host value. `reject-v1` and `RejectRecord.scala` are untouched (ruling D-R). A reject-v1 decoder refuses a source reject by its version.

A line emits `W|`, `I|`, `T|` and (v2) `V|` values only after the whole bundle passes every check. A rejected line emits only `R|`.

### Reducer rules, duplicates and conflicts

| Key | Rule |
|---|---|
| `W\|workId` | One distinct bundle: its work goes to `works`, its mentions to `mentions`, its assertions to `assertions` and its associations to `associations`. Byte-equal repeats count `DUPLICATE`. Differing bundles all go to `conflicts`, nothing of them is published, the group counts `CONFLICT`, and `CONFLICT_BUNDLES` counts the distinct bundles. No winner is chosen. An assertion ID repeated inside one bundle is a code defect and fails the job |
| `I\|id`, `T\|id` | Each distinct record is published. More than one counts `INSTITUTION_VARIANT` or `TOPIC_VARIANT`. No record is chosen. The ID is the provider's, so a variant can be a different name, not only a spelling |
| `V\|venueId` (v2) | Each distinct venue record is published to `venues`, counting `PUBLISHED_VENUES`. More than one counts `VENUE_VARIANT`, for example two raw spellings with one folded name, or one name seen with and without its source ID. No record is chosen and no `DUPLICATE` is counted |
| `R\|offset\|reason` | Every value goes to `rejects` |
| `F\|name` | Summed while streaming, in constant memory, and exempt from the distinct-value buffer. One line `{"tally":"<name>","count":<n>}` goes to `field-tallies` when the total is above 0. No `stats` line |

`stats` holds one line per W, I, T and (v2) V group, each a pure function of the group:
- a work: `{"kind":"work","key","values","distinct","conflict","authors","assertions","associations"}`;
- an entity: `{"kind":"institution"|"topic"|"venue","key","values","distinct"}`.

The driver merges the largest `distinct` into `maxGroupDistinctValues`.

**Driver invariants.** Each is checked before publication, and a failure is FAILED:
- `INPUT = ACCEPTED + REJECTED = plan.recordCount`;
- `ACCEPTED = Σ DOI outcomes = PUBLISHED_WORKS + CONFLICT_BUNDLES + DUPLICATE`;
- `REJECTED = Σ REJECT_*`;
- under `openalex-slice-v2` only: `ACCEPTED = VENUE_POPULATED + VENUE_ABSENT`.

### Counters and field tallies

Counters are a closed catalog of 60 names (56 in 4C, plus the four v2 venue counters), every one from a code constant and at most 64 characters. A test asserts at most 64 user counters per job report. On the broad synthetic run it measured, under `openalex-slice-v1` (4C), 48 user counters and 78 counters in all, framework counters included; under `openalex-slice-v2` (4C-HE-1, which adds `VENUE_ABSENT` on that run) the c1 gate recorded 49 and 79 (`SourceNormalizeJobSpec`).

| Group | Counters |
|---|---|
| `ScholarChainIngest` | `INPUT`, `ACCEPTED`, `REJECTED`, `DUPLICATE`, `CONFLICT`, `MISSING_KEY` (lines rejected `MISSING_ID`), `SCHEMA_FAILURE` |
| `ScholarChainOpenAlex` | `REJECT_<reason>` for the 19 reasons |
| | `NO_FINAL_NEWLINE`, `MENTIONS` |
| | `ASSERTIONS_<namespace>` for the 11 namespaces: `DOI`, `OPENALEX_WORK`, `MAG`, `PMID`, `PMCID`, `OPENALEX_IDS_OTHER`, `OPENALEX_AUTHOR`, `ORCID`, `OPENALEX_INSTITUTION`, `ROR`, `OPENALEX_TOPIC` |
| | `ASSOCIATIONS_MENTION_INSTITUTION`, `ASSOCIATIONS_WORK_TOPIC`, `ASSOCIATIONS_WORK_PRIMARY_TOPIC` |
| | `DOI_POPULATED`, `MULTI_DOI_WORK`, `DOI_ABOVE_TOKEN_LIMIT`, `DOI_CONTRACT_INVALID`, `DOI_NOT_SHAPED` |
| | `PUBLISHED_WORKS`, `PUBLISHED_MENTIONS`, `PUBLISHED_ASSERTIONS`, `PUBLISHED_ASSOCIATIONS`, `PUBLISHED_INSTITUTIONS`, `PUBLISHED_TOPICS` |
| | `CONFLICT_BUNDLES`, `INSTITUTION_VARIANT`, `TOPIC_VARIANT` |
| | v2 only: `VENUE_POPULATED`, `VENUE_ABSENT` (works), `PUBLISHED_VENUES` (venues), `VENUE_VARIANT` (groups) |

The mapper counts `MENTIONS`, `ASSERTIONS_*`, `ASSOCIATIONS_*`, the DOI outcomes and (v2) `VENUE_POPULATED` or `VENUE_ABSENT` on accepted lines. The reducer counts `PUBLISHED_*`, `DUPLICATE`, `CONFLICT`, `CONFLICT_BUNDLES` and the variants. A v1 run increments no venue counter.

**What a field tally means.** It counts how often a field state was seen on visited fields. Lines that were later rejected are included, up to the field where they were rejected, so a tally is not a count of accepted works. The vocabulary is a fixed catalog of at most 128 names, each at most 64 characters (`FieldTally.Catalog`):
- `FIELD_MISSING_<F>`, `FIELD_NULL_<F>` and `FIELD_BLANK_<F>`;
- `IDS_OPENALEX_DIFFERS` and `TITLE_DISPLAY_NAME_DIFFERS`;
- the `*_NOT_NORMALIZED` tallies, the `NULL_MEMBER_*` and `BLANK_MEMBER_*` tallies;
- `MULTI_ORCID_CANDIDATE`, `RAW_NAME_FALLBACK`, `ZERO_AUTHOR_WORK`, `TOPIC_SCORE_DROPPED`, `REPEATED_ASSOCIATION_TARGET`;
- `ABSTRACT_NOT_PROCESSED`, `XPAC_WORK`, `XPAC_FLAG_UNREADABLE`, `UNMAPPED_TOP_LEVEL_FIELD` and `UNMAPPED_NESTED_FIELD`;
- v2 only: `FIELD_MISSING|NULL_PRIMARY_LOCATION`, `FIELD_MISSING|NULL_PRIMARY_LOCATION_SOURCE`, `FIELD_MISSING|NULL|BLANK_SOURCE_ID`, `FIELD_MISSING|NULL|BLANK_SOURCE_DISPLAY_NAME` and `SOURCE_ID_MISSING_OR_MALFORMED` (a venue emitted with `externalIds` `[]`). The catalog holds 111 names.

`REPEATED_ASSOCIATION_TARGET` counts one for each association target that repeats inside one array of one work, and only targets whose ID normalizes are counted:
- a normalized institution ID seen again in the same `authorships[i].institutions` array;
- a normalized topic ID seen again in the `topics` array.

A target seen n times counts n − 1. This equals a repeat of (kind, fromId, toId) within one work:
- a `MENTION_INSTITUTION` `fromId` is the mention of one authorship;
- `WORK_PRIMARY_TOPIC` occurs at most once, and it is never compared with `topics`. So the primary topic repeating `topics[0]` is not counted.

Every repeat is still emitted as its own association, at its own path.

Totals do not depend on the split size or the reducer count.

### Source completion and the gate

**Completion record.** `source-run-completion-v1` is written to `<runDir>/source-run-completion.json`. It is staged as `_source-run-completion.json.tmp` and withdrawn to `_source-run-completion.json.revoked`. These names differ from the DBLP run completion's, so neither gate takes the other's run.

**Strict reading.** One invalid member refuses the record, and nothing is filtered, skipped or defaulted. The record must be:
- an object with exactly `schemaVersion`, `runId`, `snapshot`, `source`, `job`, `completionSha256`, `inputRecords`, `acceptedRecords` and `rejectedRecords`;
- `runId`, `snapshot` and `job`: non-empty strings;
- `source`: a known SourceType wire value;
- `completionSha256`: `sha256:` and 64 lowercase hex;
- the three counts: digit-only non-negative Longs, with `inputRecords = acceptedRecords + rejectedRecords` in exact arithmetic.

**Finalization order.** It is the 4B2 protocol:
1. J02 is verified: its invariants, the plan count, the re-hash, `job-completion.json`, and `openJob`.
2. The completion is staged.
3. Watchdog polling stops, and one final sample is taken. A breach is BOUND_EXCEEDED, state `STAGED_NOT_COMMITTED`.
4. The success outcome is rendered until its length is stable. If the final sample plus that length passes the limit, the run is BOUND_EXCEEDED with no commit.
5. **Commit point:** the rename of the staged name to the final name.
6. A post-commit `openSource`. A refusal is FAILED.
7. The driver's last sample. A breach is BOUND_EXCEEDED.
8. The counted outcome text is written. A failure is FAILED.

Every unsuccessful path ends in `settle`:
- If this run committed, `settle` renames the final name aside, keeping its bytes and never replacing an existing revoked name. It reports `REVOKED` only when the final name is gone and a fresh `openSource` refuses. Otherwise it reports `REVOCATION_FAILED`, with `sourcePublished=true`.
- If this run did not commit and a final-name completion is present anyway (G6), `settle` reports that completion and sets `sourcePublished` to the gate's answer.

**`openSource(fs, runDir, runId, snapshot, source)`.** It reads only the final completion name, J02's `_SUCCESS`, `job-completion.json`, every listed file, and the output's listing. It refuses unless all of these hold:
1. the source is OPENALEX, CROSSREF or (from Phase 4K) ORCID; otherwise `WRONG_SOURCE`, with no read. A run opened as another of these three sources is `WRONG_SOURCE` by rule 3, after the read;
2. the completion exists at its final name (`MISSING_RUN_COMPLETION`) and reads strictly (`MALFORMED_RUN_COMPLETION`);
3. it names this run, snapshot, source and job (`WRONG_RUN_ID`, `WRONG_SNAPSHOT`, `WRONG_SOURCE`, `WRONG_JOB`);
4. every `openJob` rule holds;
5. `completionSha256` is the hash of the same job-completion text (`COMPLETION_MISMATCH`);
6. the job completion names exactly one input (`COMPLETION_MISMATCH`);
7. the LF count, summed over every listed `rejects/part-*` file from bytes whose hash equals the listed hash, equals `rejectedRecords` (`COMPLETION_MISMATCH`).

An IOException is `READ_FAILED`. J03 reads J02 only through `openSource`.

### Final-state guarantee (re-proved, not inherited)

The module specs `SourceFinalizationSpec`, `SourcePostCommitWithdrawalSpec` and `SourceGateSpec` re-prove G1 to G10 for the source run, with seams and no sleep. When `SourcePipeline.run` returns:

- `SUCCEEDED`, exit 0: the completion is committed, `openSource` passed after the commit, and `run-outcome.json` holds the counted success text. The reported peak, `peakWorkDirBytes`, is the largest total that any sample saw during the run: the watchdog's polls, the sample after the job, and the final sample. If the final sample plus the exact bytes of the outcome file is larger, the peak is raised to that sum. So the peak is at least the run directory's final total. Transient Hadoop job files can make it much larger: an independent test measured 710,340 bytes against a final total of 12,831. The bound on the committed run is the check before the commit: the final sample plus the counted outcome bytes must not pass `maxWorkDirBytes`.
- `REFUSED`, exit 2: no job ran, and no staged or final completion exists.
- `FAILED`, `BOUND_EXCEEDED`, `TIMED_OUT` or `TIMED_OUT_KILL_UNCONFIRMED`, exit 3 to 6:
  - if this run committed, the state is `REVOKED` and the gate refuses, or `REVOCATION_FAILED` and the result says the run may still be accepted;
  - if it did not commit, the gate refuses, unless a completion this run did not write sits at the final name, which the result reports with the gate's answer.

These hold only for a driver that returns. They are not isolation.

- **Concurrent readers.** Between the commit and a later withdrawal, a concurrent `openSource` may accept the run, and revoking cannot take back what was read. On a success the window never closes. On a failure it lasts from the commit to `settle`. No lock or reader notification exists.
- **Crashes and fatal errors.** A JVM crash, `SIGKILL` or power loss after the commit leaves the run committed. So does a fatal throwable that `NonFatal` does not catch, such as an `OutOfMemoryError`. Nothing withdraws it until a human acts (G11, documented only).
- **Revocation failure.** If the rename cannot happen, the run reports `REVOCATION_FAILED` and a nonzero exit, and the commit stays acceptable.

### Determinism

The repeatability classes are shown by `SourceDeterminismSpec`:
- **C1.** The same input and RunId give byte-identical part files, `job-completion.json` and `source-run-completion.json`.
- **C2.** Any split size gives byte-identical part files.
- **C3.** Reducer counts 1, 2 and 4 give the same multiset of lines in every output.
- **C4.** Another RunId gives the same output once the RunId is masked.
- **C5.** Plain and `.gz` input give the same lines, except the rejects' `offsetBasis`.

No record output holds a path, clock or host value.

### Running locally

```text
./docs/agent-runs/phase-04/phase-4b1/tools/offline-sbt.sh "export hadoop/Test/fullClasspath"
java -cp <that class path> scholarchain.hadoop.LocalSourceRunner \
  --input <file> --source OPENALEX --evidence-class REAL_API_SAMPLE|SYNTHETIC --snapshot <label> \
  --base-commit <sha> --tree-statement <text> \
  --run-root <dir under modules/hadoop/target> --log-dir <dir under modules/hadoop/target> [--openalex-policy openalex-slice-v1|openalex-slice-v2]
```

`LocalSourceRunner` is on the Test classpath and reuses `LocalRunSupervisor` unchanged. Since 4C-HE-1 it takes the optional `--openalex-policy` (default `openalex-slice-v2`; `openalex-slice-v1` gives the 4C rules); an OpenAlex label given for another source is REFUSED. `LocalPipelineRunner` changed only in its usage text in 4F. Exit codes 0 to 6 are pipeline outcomes, and 7 and 8 are the harness's.

### Residual risks

- **RR1.** A work is rejected for any non-string ID. Only 5 real API records are evidence, and none carries a non-string ID.
- **RR2.** A final name placed by any local writer cannot be told from this run's commit. G6 reports it truthfully but cannot prevent it. The exists-then-rename race of commit and revoke is carried, because Hadoop's raw local rename replaces an existing file on POSIX. `openJob` stays package-private, which is a review rule only.
- **RR3.** In the source completion, only `rejectedRecords` is cross-checked against output. A consistent tamper of `inputRecords` and `acceptedRecords` passes, while output bytes stay bound through `completionSha256` and the file hashes.
- **RR4.** The validators cannot bind a MENTION `subjectId`, or a `MENTION_INSTITUTION` `fromId`, to the record's own work. That binding is integrity at rest only, through the file hashes.
- **RR5.** `sia1:` and `sas1:` are not reserved prefixes, so `IdGrammar.anyNodeIdProblem` accepts them as Venue, Institution or Topic node IDs. Typed fields keep them apart.
- **RR6.** Institution and topic records seen only in conflicted works are published, and their pointer resolves only into `conflicts`.
- **RR7.** Lines that differ only in unselected fields count as `DUPLICATE`. The same work ID spelled as a URL in one line and bare in another is a `CONFLICT`, because the `id` assertion's `rawValue` differs.
- **RR8.** DOI folding depends on the JDK's Unicode tables.
- **RR9.** The `scholarchain.source.*` job-configuration keys, and the reused `scholarchain.dblp.snapshot`, `run.id` and `signals.dir` keys, carry run parameters to tasks. They are not D4 configuration keys.
- **F7.** Low, DBLP, closed in 4F. If a `run-completion.json` that the run did not write appears before the DBLP commit, the commit refuses to replace it and the DBLP run ends FAILED, `STAGED_NOT_COMMITTED`. `settle` now applies the source protocol's G6 rule (`foreign`): the detail says whether `openPairs` accepts or refuses the foreign file, and `pairsPublished` is that answer (`PostCommitWithdrawalSpec`).
- **Carried from earlier records.** G1 and G2. F5, R1 and R3 from 4B2 were closed in 4C-HE-1 (see [Phase 4 closure repairs](#phase-4-closure-repairs-4c-he-1)).

### CROSSREF (Phase 4G, `crossref-slice-v1`)

This subsection was added in Phase 4G. Everything above holds for CROSSREF runs except what is stated here. The design is frozen in `docs/agent-runs/phase-04/phase-4g/16-design-freeze.md`, amended by `17-design-addendum-1.md` and then `18-design-addendum-2.md` (the later record wins), with the human decisions of `20-order-4g-c.txt` and the rulings of `23-c1t-c2-records-and-rulings.md`. Local mode only.

**Evidence.** The only real input is the 28 kept records of `datasets/samples/crossref-doi-cohort/crossref-doi-cohort-2026-11-04-b1.part-01.jsonl`, a small, non-representative DOI cohort, evidence class `REAL_API_SAMPLE`. Rules marked DEFENSIVE below were never observed in it and are tested on synthetic lines only. Nothing here establishes coverage, linkage yield or identity.

**Dispatch.**
- `checkParameters` accepts OPENALEX and CROSSREF (and, from Phase 4K, ORCID); any other source is REFUSED before any write as `UNSUPPORTED_SOURCE`.
- For CROSSREF, the snapshot must be `crossref-doi-cohort-YYYY-MM-DD` (`CrossrefSnapshot.problem`, shape only). A batch ID such as `crossref-doi-cohort-2026-11-04-b1`, or any other label, is REFUSED before any write, with no run directory. The batch ID appears in no J02 record.
- The job key `scholarchain.source.type` carries the source to every task. The mapper picks `OpenAlexWorkAssembler` or `CrossrefWorkAssembler`; the reducer and the driver pick the matching catalogs. A missing or unknown value fails the task, so the run is FAILED and nothing is published.
- The run manifest's `policyVersion` is `crossref-slice-v1`.

**Job contract (differences).**

| Field | CROSSREF value |
|---|---|
| Input | One Crossref works JSONL file, one `message` object per line |
| Mapper | `SourceNormalizeMapper` through `CrossrefWorkAssembler`. An accepted line emits `(W\|crossref:<recordId>, source-bundle-v1)` and, when it has a venue, `(V\|venueId, venue-v1)`. A rejected line emits only `(R\|offset\|reason, source-reject-v1)`. Cleanup emits `(F\|name, partial count)` for each nonzero Crossref tally |
| Outputs | The OPENALEX set plus `venues` (venue-v1, F-4, H-G4). `associations`, `institutions` and `topics` stay empty |
| Provenance | Works, mentions and assertions: `sources = [SourceRef(CROSSREF, snapshot, recordId)]`, producer `SourceNormalizeJob`, policyVersion `crossref-slice-v1`. Venues: `sources = []`, `sourcesPointer = works-by-venueId:<venueId>`, as for J01 venues |

**Field rules.** A stored field of the wrong JSON type is `MALFORMED_FIELD`; a read-only field of the wrong type is the tally `NOT_STORED_FIELD_UNREADABLE`, never a reject. On any string value the visit reads, read-only fields included (for example `member`, `prefix`, `publisher`, `type`, `sequence`, the `role` entry strings, `ISSN` and `ISBN` members, an affiliation `id-type`, and the `date-time` of `created`, `deposited`, `indexed` and `published-*`), U+0000 or an unpaired surrogate is `INVALID_TEXT` at that value's path (ruling R-C4-2). `authenticated-orcid` is the one exception: it never rejects (R-C6-1). Keys that are never decoded (the not-requested and unmapped keys) are never checked. Within a field: wrong type, then invalid text, then the field's own reason.

| Key | Rule |
|---|---|
| `DOI` | `recordId = CrossrefDoi.recordId(raw)`; `workId = StableIds.crossrefWorkId(raw)` = `crossref:<recordId>`; `WorkRecord.doi = Some(recordId)`; one DOI assertion on the WORK at `DOI`, raw value as returned. Absent: `MISSING_ID`. Null or not a string: `MALFORMED_FIELD`. A control character or an unpaired surrogate: `INVALID_TEXT`. Any other helper Left (wrapper, whitespace, shape, length): `INVALID_ANCHOR`. Raw differing from `recordId`: tally `DOI_RAW_DIFFERS_FROM_NORMALIZED` |
| `title` | The first non-blank member, raw, with no entity or markup decoding; `normalizedTitle` folded. Absent or no non-blank member: `MISSING_TITLE`, no fallback. Null, not an array, or a member neither string nor null: `MALFORMED_FIELD` |
| `container-title` | The first non-blank member is the venue name (F-3, H-G3): `venueId = venueIdFromName(CROSSREF, folded)`, `venueType` None, `externalIds` `[]`. Further non-blank members: `CONTAINER_TITLE_EXTRA_MEMBER`, not stored. Absent, null or all blank: no venue, with a tally |
| `type` | `recordType`, raw; an unknown value is kept |
| `issued` | The year rule below |
| `published-print`, `published-online`, `created`, `deposited`, `indexed`, `member`, `prefix`, `publisher`, `is-referenced-by-count` | Not stored. `NOT_STORED_FIELD` +1 per present key per line. `deposited.date-time` (the `sourceUpdatedAt` equivalent) is read and shape-checked only (H-G2) |
| `ISSN`, `ISBN` | Counted loss (H-G1): `ISSN_NOT_STORED` / `ISBN_NOT_STORED` +1 per non-blank value. A member that is neither string nor null: `MALFORMED_FIELD` |
| `author` | Mentions in array order; `position` = array index. Absent, null or `[]`: no mention, `ZERO_AUTHOR_WORK`. Not an array, or a member that is not an object: `MALFORMED_FIELD` |
| `author[i].given`, `family`, `name` | `CrossrefAuthorName.derive` (`crossref-author-name-v1`): given + U+0020 + family, family only, given only, or name only; parts exactly as returned. No present part: `BLANK_AUTHOR`; the author is never skipped |
| `author[i].sequence` | Never an input; tallied only |
| `author[i].ORCID` | An assertion on the MENTION at `author[i].ORCID`, normalized to the bare iD when it can be. A control character or an unpaired surrogate: `INVALID_TEXT`. Any other value source-identifier-assertion-v1 cannot hold, such as more than 512 units, is `SCHEMA_FAILURE` at the contract step (ruling R-C4-1) |
| `author[i].authenticated-orcid` | Tallies only; never mapped, never a reject. Any non-boolean value, a string holding U+0000 or an unpaired surrogate included, counts `AUTHENTICATED_ORCID_UNREADABLE` (R-C6-1) |
| `author[i].affiliation` | `affiliationsRaw` = the usable names in order (F-6). DEFENSIVE: an `id` entry with `id-type` exactly `ROR` and a string `id` gives a `ror` assertion on the MENTION at `author[i].affiliation[k].id[m].id`, with no normalized value (F-7). U+0000 or an unpaired surrogate in that `id`: `INVALID_TEXT`; any other value the assertion contract refuses: `SCHEMA_FAILURE` (R-C4-1) |
| `author[i].role` | Tallied only |
| `subject`, `reference`, `funder`, `license`, `abstract`, `link` | Not requested: `<KEY>_NOT_PROCESSED` when present. Never decoded or stored |
| Any other key | `UNMAPPED_TOP_LEVEL_FIELD` or `UNMAPPED_NESTED_FIELD` |

`arxivId`, `abstractTextRef` and `homonymSuffix` are None; `sourceUrls` and `sourceAuthorIds` are `[]`.

**The year rule, with no fallback.** `year` comes only from `issued.date-parts[0][0]`: an integer of exactly 4 ASCII digits within 1000-9999. `[[null]]`: no year, `ISSUED_YEAR_NULL`. Absent or null `issued`: no year, with a tally. A month or day present: `ISSUED_DATE_PRECISION_DROPPED`. More than one inner array: `ISSUED_EXTRA_DATE_PARTS`, the year is still `[0][0]`. Any other integer: `INVALID_YEAR`. A string, a float, a missing `date-parts`, `[]` or `[[]]`: `MALFORMED_FIELD`. A `published-*` year is compared, never used: `YEAR_CONFLICT_PUBLISHED_PRINT`, `YEAR_CONFLICT_PUBLISHED_ONLINE`, and `YEAR_ONLY_IN_PUBLISHED_DATES` when the line has no year but a `published-*` year exists. An unreadable `published-*` shape is `NOT_STORED_FIELD_UNREADABLE`.

**Rejects.** `source-reject-v1` is unchanged, with its 19 reasons and the precedence above. For CROSSREF: `source = CROSSREF`; `key` is the raw `DOI` when the line parsed and it is well formed and at most 512 units; **`excerpt` is always `""`**, whatever the line holds, and each reject counts the tally `REJECT_EXCERPT_SUPPRESSED`. `byteLength`, `sha256`, `offset`, `reason`, `fieldPath` and `key` still identify the line. Pre-count bounds: `TOO_MANY_AUTHORS` (`author`), `TOO_MANY_ARRAY_MEMBERS` (`title`, `container-title`, `ISSN`, `ISBN`, `issued.date-parts`, each author's `affiliation`, `role` and `affiliation[k].id`), `TOO_MANY_ASSERTIONS` (the DOI, ORCIDs and ROR ids). `TOO_MANY_ASSOCIATIONS` cannot occur. `SourceBounds.design` is reused unchanged.

**Reducer rules.** `W|` groups as above: byte-equal bundles count `DUPLICATE`; differing bundles, for example two raw-case spellings of one DOI, all go to `conflicts`, count `CONFLICT` and `CONFLICT_BUNDLES`, and nothing of that work is published. A bundle that holds an association, or an assertion outside {doi, orcid, ror}, fails the job. The venue of a conflicted work is still published, because V groups are separate from W groups (the RR6 analogue): no work line of that work is published, and the venue's `works-by-venueId:<venueId>` pointer then resolves only to that work's `conflicts` lines (ruling R-C4-3). `V|venueId`: each distinct venue record is published to `venues`; more than one counts `VENUE_VARIANT`; no `DUPLICATE` is counted and no record is chosen. `stats` gains one `{"kind":"venue","key","values","distinct"}` line per V group. A counter is incremented only by a non-zero amount, so a counter whose total is 0 is absent from the job report.

**Counters (42, at most 64).** `ScholarChainIngest`: `INPUT`, `ACCEPTED`, `REJECTED`, `DUPLICATE`, `CONFLICT`, `MISSING_KEY`, `SCHEMA_FAILURE`. `ScholarChainCrossref`: `REJECT_<reason>` for the 19 reasons, `NO_FINAL_NEWLINE`, `MENTIONS`, `ASSERTIONS_DOI`, `ASSERTIONS_ORCID`, `ASSERTIONS_ROR`, `YEAR_POPULATED`, `YEAR_ABSENT`, `VENUE_POPULATED`, `VENUE_ABSENT`, `AUTHORLESS_WORKS`, `PUBLISHED_WORKS`, `PUBLISHED_MENTIONS`, `PUBLISHED_ASSERTIONS`, `PUBLISHED_VENUES`, `CONFLICT_BUNDLES`, `VENUE_VARIANT`. The OpenAlex catalog is unchanged.

**Driver invariants.** `INPUT = ACCEPTED + REJECTED = plan.recordCount`; `REJECTED = Σ REJECT_*`; `ACCEPTED = ASSERTIONS_DOI = PUBLISHED_WORKS + CONFLICT_BUNDLES + DUPLICATE = YEAR_POPULATED + YEAR_ABSENT = VENUE_POPULATED + VENUE_ABSENT`. A failure is FAILED before publication.

**Field tallies (106, at most 128, `CrossrefFieldTally`).** `FIELD_MISSING_<F>` and `FIELD_NULL_<F>` for `CONTAINER_TITLE`, `AUTHOR`, `ISSUED`, `TYPE`, `PUBLISHED_PRINT`, `PUBLISHED_ONLINE`, `CREATED`, `DEPOSITED`, `INDEXED`, `MEMBER`, `PREFIX`, `PUBLISHER`, `ISSN`, `ISBN`, `IS_REFERENCED_BY_COUNT`, `GIVEN`, `FAMILY`, `SEQUENCE`, `AFFILIATION`, `ROLE`, `ORCID`, `AUTHENTICATED_ORCID`, `AFFILIATION_NAME`; `FIELD_NULL_NAME`; `FIELD_BLANK_<F>` for `CONTAINER_TITLE`, `TYPE`, `GIVEN`, `FAMILY`, `NAME`, `SEQUENCE`, `ORCID`, `AFFILIATION_NAME`, `AFFILIATION_ID`; the nine `NULL_MEMBER_*` and `BLANK_MEMBER_*` tallies of `TITLE`, `CONTAINER_TITLE`, `ISSN`, `ISBN` and `NULL_MEMBER_AFFILIATION`; and the 41 named tallies of 16 §5. Units (17 §8): `NOT_STORED_FIELD` +1 per present read-only key per line; `ISSN_NOT_STORED` and `ISBN_NOT_STORED` per value; `ROLE_NOT_STORED` and `SEQUENCE_NOT_STORED` per author whose key is present; `NAME_PARTS_NOT_STORED` per GIVEN_FAMILY author; `FIELD_MISSING_<KEY>` per line, or per author for author sub-keys (ORCID and AUTHENTICATED_ORCID included); `ZERO_AUTHOR_WORK` in addition to `FIELD_MISSING_AUTHOR`. Tallies count every visited line, rejected lines included up to the rejecting field. Zero tallies are absent.

**Gates and the downstream barrier.** `openSource` accepts CROSSREF. In 4G, `openSourceEvidence`, the only way J03 and the candidate run read J02, stays OPENALEX-only, so a CROSSREF run bound as `SOURCE_NORMALIZE` is REFUSED `UPSTREAM_REFUSED` with `WRONG_SOURCE`, whatever its evidence class. **For J03 and J04 this is superseded by the Phase 4H subsection of the J03/J04 section:** an identifier run with the CROSSREF source type reads a Crossref run through `openIdentifierUpstream`. The candidate run (J05/J06) still refuses Crossref: it keeps calling the unchanged `openUpstream` and `openSourceEvidence`. A forged OPENALEX completion and outcome over Crossref records is FAILED INTEGRITY `UPSTREAM_SOURCE_MISMATCH` by J03's record check. The SOURCE_NORMALIZE accepted evidence classes are pinned to the explicit set {`REAL_API_SAMPLE`, `SYNTHETIC`}; the candidate reader inherits it. Crossref J05 and J06 integration is out of scope.

**Determinism.** The classes C1 to C4 above hold for CROSSREF runs (`CrossrefDeterminismSpec`, on the tracked part-01 file). A run-ID mask replaces the run's own RunId with `<RUN_ID>`.

**Limitations.**
- The venue is the first `container-title` member. On all 5 observed multi-member records that member is the series, so the venue is the series, not the book (H-G3).
- ISSN and ISBN are counted losses (H-G1): the data never says which `container-title` member an ISSN belongs to, and a chapter's ISBN is its book's.
- `deposited.date-time` is not persisted (H-G2); persisting it needs a later contract.
- Family-only names keep the provider's order, which differs between records; the ER name-key concern is carried to entity resolution.
- An `affiliation[k].id` that is null, and an `issued` key other than `date-parts`, are not tallied.

**Running locally.** As above, with `--source CROSSREF --snapshot crossref-doi-cohort-YYYY-MM-DD`.

### ORCID (Phase 4K, `orcid-works-slice-v1`)

This subsection was added in Phase 4K, work order 4K-J02-HE-1, under the human order `docs/agent-runs/phase-04/phase-4k/17-order-j02-and-d1.txt`, Order A. Everything above holds for ORCID runs except what is stated here. The output record is the shared contract `orcid-work-claim-v1` (`modules/core/src/main/scala/scholarchain/domain/OrcidWorkClaims.scala`, owned by domain-engineer); J02 passes what it reads to the contract's classifiers and `OrcidWorkClaim.derive`, and restates none of its rules. The design is `next-slice-4k/01` §3.3-§3.5 as amended by `04` A-5, `06` C-1 and `07` D-1, D-3 and D-4, with the listing policy D-9 (`phase-4i/11`), the documented schema `phase-4i/06` Q5, and the dispositions `phase-4k/08` with the ruling `phase-4k/12`. Local mode only.

**Evidence.** The only real input is the registered projection `datasets/samples/orcid-anchor/orcid-works-anchor-2026-11-06-b1.record-01.projection.json` (`orcid-anchor-projection-v1`: one record, one kept work summary), evidence class `REAL_API_SAMPLE`. Every other rule is tested on SYNTHETIC records only. Nothing here establishes coverage, linkage yield, authorship or identity.

**What a claim is.** One claim says that one work summary appears in the holder's public ORCID works list, with what that summary states about itself. It is a provider-stated listing only (D-9 rule 6), never an identity, authorship, match or corroboration claim.

**Dispatch.**
- `checkParameters` accepts ORCID. Its snapshot is any safe label; no ORCID label shape is enforced. The specs use `orcid-works-anchor-2026-11-07`, the retrieval date, not the batch ID.
- The mapper picks `OrcidWorksAssembler`; the reducer and the driver pick the ORCID catalog and invariants. The run manifest's `policyVersion` is `orcid-works-slice-v1`.
- `openSource` accepts ORCID. An ORCID run bound as `SOURCE_NORMALIZE` is still refused `WRONG_SOURCE`, and the candidate run does not read ORCID runs (`openSourceEvidence` is unchanged). Since work order 4K-J34-HE-1, J03 and J04 read an ORCID run in its own role, `ORCID_CLAIMS`: see "Phase 4K: ORCID claims" in the J03/J04 section.

**Input form, `orcid-works-input-v1`: how a record enters J02.** J02 reads JSON lines through the normal `JsonLinesInputFormat`, so one ORCID works record is one line:

```text
{"schemaVersion":"orcid-works-input-v1","orcid":"<holder iD>","works":<works body>}
```

- `orcid` is the holder: the iD the works list was requested for. It comes from the request (for the registered projection, the sidecar's `holder`), never from the body, because the body's iD echo is checked against it.
- `works` is the `/works` body as a JSON value: the raw ORCID v3.0 works summary or its `orcid-anchor-projection-v1` form, which has the same shape. The same code reads both.
- `OrcidWorksInput.line(holder, bodyBytes)` builds a line from a body file. It parses the body strictly (UTF-8 with no BOM, JSON with no duplicate key) and renders it compactly: member order, number text and string values are kept, and only insignificant whitespace goes. A body that does not parse cannot be embedded and is a Left, and so is a body or holder holding text that is not well formed (an unpaired surrogate, a JSON escape included), because rendering would replace it. The tracked projection and its sidecar are never modified: the specs build the line in memory and write it under `modules/hadoop/target`.

**Job contract (differences).**

| Field | ORCID value |
|---|---|
| Input | One JSONL file of `orcid-works-input-v1` lines, one ORCID works record per line |
| Mapper | `SourceNormalizeMapper` through `OrcidWorksAssembler`. An accepted line emits `(O\|holder iD, orcid-claim-bundle-v1)`: every claim of the record, in ordinal order, as one value. An empty works list emits a bundle with no claim. A refused line emits only `(R\|offset\|reason, source-reject-v1)`. There are no field tallies, so no `F\|` key |
| Reducer | `O\|`: one distinct bundle publishes its claims to `claims`; byte-equal repeats count `DUPLICATE`; differing bundles under one holder all go to `conflicts`, count `CONFLICT` and `CONFLICT_BUNDLES`, and nothing of that record is published. `R\|`: to `rejects`. Any other key fails the job. Failure messages never name a record key, because it holds an iD |
| Outputs | `claims` (orcid-work-claim-v1), `conflicts` (orcid-claim-bundle-v1), `rejects` (source-reject-v1) and `stats` (one `{"kind":"record","key","values","distinct","conflict","claims"}` line per record). No `works`, `mentions`, `assertions`, `associations`, `institutions`, `topics`, `venues` or `field-tallies` |
| Provenance | Every claim: `sources = [SourceRef(ORCID, snapshot, holder iD)]`, no `sourcesPointer`, producer `SourceNormalizeJob`, the run ID, and `policyVersion` `orcid-works-slice-v1` (the normalizer version) |

**The record-to-claim rule.** A line gives either one claim per work summary or a counted reject; a record is accepted whole or refused whole. The checks run in this order, and the first failure wins:

1. **Line level**, as for every source: `RECORD_TOO_LARGE`, `BLANK_LINE`, `INVALID_ENCODING`, `JSON_TOO_DEEP`, `MALFORMED_JSON` (a duplicate key included) and `NOT_A_JSON_OBJECT`. Then any key or string that is not well formed (an unpaired surrogate) is `INVALID_TEXT`.
2. **Pre-count bounds**: `works.group`, each group's `work-summary` and each summary's `external-ids.external-id` above `maxArrayMembers` is `TOO_MANY_ARRAY_MEMBERS`.
3. **The envelope**: `schemaVersion` other than `orcid-works-input-v1` is `MALFORMED_FIELD`. `orcid` absent is `MISSING_ID`; not a string, `MALFORMED_FIELD`; not a bare checksum-valid iD, or the sentinel `0000-0000-0000-0001`, `INVALID_ANCHOR`. `works` absent or not an object is `MALFORMED_FIELD`. Any other envelope member is `MALFORMED_FIELD` with no field path.
4. **The works body**, in the order of `datasets/scripts/orcid_works_body.classify_body`:
   - `response-code` or `developer-message` at its top is an error envelope: `MALFORMED_FIELD` at `works`, counted `REFUSED_ERROR_ENVELOPE`;
   - `path` absent or not a string: `MALFORMED_FIELD` at `works.path`;
   - `group` present and not an array, null included: `MALFORMED_FIELD` at `works.group`. An absent `group` is an empty list;
   - **the iD echo**: `path` must equal `/{holder}/works` exactly, or the record is `INVALID_ANCHOR` at `works.path`, counted `REFUSED_ID_MISMATCH`;
   - **forbidden keys**, the 4I rule of `orcid_works_body.forbidden_keys`: a `/record`-only key at the top (`orcid-identifier`, `preferences`, `history`, `person`, `activities-summary`), a person-section key anywhere, or a credential key anywhere (compared in lower case) is `SCHEMA_FAILURE` at `works`, counted `REFUSED_FORBIDDEN_KEY`. Otherwise a `visibility` anywhere whose value is not exactly the string `public` is `SCHEMA_FAILURE` at `works`, counted `REFUSED_NON_PUBLIC_VISIBILITY`.
5. **Each work summary**, groups then summaries in document order, at `works.group[g].work-summary[s]`. A group or summary that is not an object, or a `work-summary` that is not an array, is `MALFORMED_FIELD`. Group-level external IDs are never read (D-9 rule 2).

   | Key | Rule |
   |---|---|
   | `put-code` | Required (`MISSING_ID`), an integer of ASCII digits (`MALFORMED_FIELD`), and unique in the record (`INVALID_ANCHOR`, DEFENSIVE). Its value is never stored. `putCodeOrdinal` is its 1-based ordinal of first appearance in the line J02 reads, in document order |
   | `path` | Optional. When present it must be a string (`MALFORMED_FIELD`) equal exactly to `/{holder}/work/{put-code}`, with the put-code text as read. This holds for the raw body and for the projection, which rewrites `put-code` and `path` consistently (`07` D-3). Another iD part is `INVALID_ANCHOR`, counted `REFUSED_ID_MISMATCH`; the holder's prefix with any other put-code part, an empty one included, is `INVALID_ANCHOR` with no `REFUSED_*` cause |
   | `visibility` | Required and a string (`MALFORMED_FIELD`), passed to `OrcidVisibility.fromProvider`. Only `public` is admitted, and anything else was already refused in step 4 |
   | `source` | Absent or null: neither party states anything. Otherwise an object (`MALFORMED_FIELD`). `source-client-id` and `assertion-origin-client-id` are stated when present and not null; their values are never read. `source-orcid` and `assertion-origin-orcid` give their `path` when present and not null (`MALFORMED_FIELD` when the branch is not an object or its `path` is not a string). A branch whose `path` is the holder is an iD echo: its `uri` must be exactly `https://orcid.org/{holder}` and its `host` exactly `orcid.org` (`01` §3.5, `07` D-3), or the record is `INVALID_ANCHOR` at that branch, counted `REFUSED_ID_MISMATCH`. Any other `path`, the sentinel included, is not an echo of the holder, and its `uri` and `host` are not read. `OrcidSourceKind.classify` gives `sourceKind`, and `OrcidAssertionOriginKind.classify` gives `assertionOriginKind`, which is IMPLIED when both assertion-origin identifier branches are absent or null (OC-4). A Left (both branches stated, or a path that is not a bare valid iD) is `SCHEMA_FAILURE` at `.source`. Names are never read |
   | `external-ids.external-id` | Work-summary level only, in document order. Absent or null is no ID. Each entry is an object with a string `external-id-type` (`MALFORMED_FIELD`); `external-id-value` and `external-id-relationship` are strings, or None when absent or null (`MALFORMED_FIELD` otherwise). The entries go to `OrcidWorkClaim.derive` unchanged, so the contract decides the DOI status (only the exact type `doi` with the exact relationship `self` counts, giving NONE, ONE, CONFLICT or MALFORMED), the counts and `externalIdTypes` |
   | `publication-date.year.value` | Absent or null at any level is no year. A `publication-date` or `year` that is not an object, or a `value` that is not a string, is `MALFORMED_FIELD`. The text goes to `OrcidPublicationYear.fromProvider`, and a Left is `INVALID_YEAR` |
   | Any other key | Never read: title, URL, type, journal title, display index, dates, names and contributors |

6. **The contract, then the bundle**: `OrcidWorkClaim.derive` per summary, and a Left is `SCHEMA_FAILURE` at that summary's path. Then the bundle is rendered within `maxBundleBytes`, or the record is `BUNDLE_TOO_LARGE`.

A redacted DOI (the reserved prefix `10.0000/scholarchain-redacted-v1.`) is a valid DOI and is kept in `doi`. `joinableDoi` excludes it, and it is counted `REDACTED_DOI`. A malformed-class token stays MALFORMED.

**The empty works list.** A `group` that is absent or `[]` gives an accepted record with 0 claims, counted `EMPTY_WORKS_LIST`. It is recorded as "empty works list, unresolved" (`phase-4k/12`): a genuinely empty public list and a deactivated record cannot be told apart. It is neither an error nor a reject. A non-empty `group` whose groups hold no summary also gives 0 claims, but is not counted `EMPTY_WORKS_LIST`.

**Rejects.** `source-reject-v1` is unchanged, with its 19 reasons. For ORCID, `source` is `ORCID`, and **`excerpt` is always `""`**, because a works body is a person's record. `key` is the envelope's `orcid` only when it is a bare checksum-valid iD other than the sentinel, and null otherwise. `byteLength`, `sha256`, `offset`, `reason` and `fieldPath` still identify the line. The `REFUSED_*` counters separate the ORCID refusal causes that have no reason of their own (an iD mismatch, a forbidden key, a non-public visibility, an error envelope). A refused record emits no claim, and the run continues: for a line, the source-run convention is to refuse the record, not the run.

**Counters (41, at most 64; `OrcidCounters`).** A counter is incremented only by a non-zero amount, so a counter whose total is 0 is absent from the job report. `ScholarChainIngest`: `INPUT` (records read), `ACCEPTED`, `REJECTED` (refused records), `DUPLICATE`, `CONFLICT`, `MISSING_KEY` and `SCHEMA_FAILURE`. `ScholarChainOrcid`:
- `REJECT_<reason>` for the 19 reasons, and `NO_FINAL_NEWLINE`, in lines (one line is one record);
- `CLAIMS` (claims of accepted records) and `EMPTY_WORKS_LIST` (records);
- `DOI_STATUS_NONE`, `DOI_STATUS_ONE`, `DOI_STATUS_CONFLICT`, `DOI_STATUS_MALFORMED` and `REDACTED_DOI` (claims);
- `REFUSED_ID_MISMATCH`, `REFUSED_FORBIDDEN_KEY`, `REFUSED_NON_PUBLIC_VISIBILITY` and `REFUSED_ERROR_ENVELOPE` (records, at most one per refused record);
- reducer: `PUBLISHED_RECORDS`, `PUBLISHED_CLAIMS` (the lines of `claims`) and `CONFLICT_BUNDLES`.

**Not acquisition accounting.** These counters say what J02 read and wrote. How many records a capture attempted, stopped or skipped, and why, belongs to the capture's batch record and the dataset manifest. No J02 counter, output or completion states it, and J02's `INPUT` is not a count of retrieved records.

**Driver invariants.** `INPUT = ACCEPTED + REJECTED = plan.recordCount`; `REJECTED = Σ REJECT_*`; `ACCEPTED = PUBLISHED_RECORDS + CONFLICT_BUNDLES + DUPLICATE`; `CLAIMS = Σ DOI_STATUS_*`; `EMPTY_WORKS_LIST ≤ ACCEPTED`; `REDACTED_DOI ≤ DOI_STATUS_ONE`; `PUBLISHED_CLAIMS ≤ CLAIMS`; `Σ REFUSED_* ≤ REJECTED`; and, when `DUPLICATE` and `CONFLICT` are both 0, `PUBLISHED_CLAIMS = CLAIMS`. A failure is FAILED before publication.

**Completion and gate.** As above. The `source-run-completion-v1` names `source` `ORCID`, and its `inputRecords`, `acceptedRecords` and `rejectedRecords` are records. Gate rule 7 counts the `rejects` lines.

**Determinism.** C1 to C3 hold for ORCID runs (`OrcidRunSpec`, and C1 on the registered projection in `OrcidTrackedProjectionSpec`). `putCodeOrdinal` identifies a summary within one J02 input only: a real body and its projection number their summaries differently, so the D-1 comparison does not compare it.

**Specs.** `OrcidFieldRulesSpec` (SYNTHETIC, without Hadoop), `OrcidRunSpec` (SYNTHETIC, through `SourcePipeline.run`) and `OrcidTrackedProjectionSpec` (the registered projection: 1 record read, the number of claims emitted, each decodable, and no expected field value encoded). Failure messages never repeat a holder iD.

**Limitations.**
- The input form `orcid-works-input-v1` and the bundle form `orcid-claim-bundle-v1` are local to `modules/hadoop`, like `source-bundle-v1`.
- The JSON key spellings are the documented ones (`phase-4i/06` Q5, `phase-4k/08` D1), observed on one real record only.
- The forbidden-key sets mirror the capture's classifier, so a change to one needs the same change to the other.
- Only a branch's `path` decides a kind. Its `uri` and `host` are checked only when the `path` is the holder, against `https://orcid.org/{holder}` and `orcid.org`; for another iD or the sentinel they are not read.

**Running locally.** As above, with `--source ORCID --snapshot <label>` on a file of `orcid-works-input-v1` lines.

## J03 ExactIdentifierIndexJob and J04 ExactIdentifierJoinJob (Phase 4D)

This section was added in Phase 4D. The sections above are unchanged apart from the 4F changes they record. J03 and J04 make one identifier run, with their own driver, `IdentifierPipeline`, over committed upstream runs: at most one DBLP run (role `DBLP_EXTRACT`), at most one source run (role `SOURCE_NORMALIZE`), OpenAlex or, since Phase 4H, Crossref, and since Phase 4K at most one ORCID run (role `ORCID_CLAIMS`, subsection "Phase 4K: ORCID claims"). The design is frozen in `docs/agent-runs/phase-04/phase-4d/04-hadoop-design-report.md`, then `05`, `08-frozen-design.md`, `10-frozen-design-addendum-1.md`, `11` (H1) and `16` (K1); the later record wins. The records are the C5 contracts of `modules/core` (`ExactIdentifiers.scala`): `exact-identifier-observation-v1`, `exact-identifier-group-v1` and `exact-identifier-conflict-v1`. Local mode only. Nothing here has run on EMR. Every bound is an unevaluated value for bounded local testing.

**What the output means.** An observation says that one source record carried one normalized identifier at one path. A group says that two or more distinct subjects carried the same normalized identifier in one namespace. A conflict states a structural inconsistency among observations. **This is identifier agreement only.** A DOI group of a DBLP work and an OpenAlex work does not say they are one work, and an ORCID or OpenAlex-author group stays provider-asserted: a checksum or a shape is lexical. No record here is an identity, a match, a match candidate or a match decision; none names a researcher; no winner is chosen; and no candidate pair is emitted (`EMITTED_PAIR` is always 0).

### Phase 4H: a Crossref source, raw-subset DBLP input, and the separation rules

Added in Phase 4H (human order `docs/agent-runs/phase-04/phase-4h/00-order.txt`, decisions H-1 to H-8; design `docs/agent-runs/phase-04/next-slice-4h/04-plan.md` §2 and §6, as amended by `06-addendum-1.md` A-1 and `07`). The labels `exact-identifier-v1`, `identifier-run-completion-v1`, `identifier-run-manifest-v1` and `identifier-run-outcome-v1` are unchanged (H-1); the J03 and J04 rules are unchanged; R5 (at most one upstream per role) is unchanged.

**Source and policy pairing.** The run parameter `sourceType` (`LocalIdentifierRunner --source-type`, default `OPENALEX`) names the SOURCE_NORMALIZE source. `IdentifierObservations.acceptedSources` gives {`DBLP`} for DBLP_EXTRACT and {`OPENALEX`, `CROSSREF`} for SOURCE_NORMALIZE; any other value, null included, is REFUSED `UPSTREAM_SET_INVALID` before any write. `IdentifierObservations.policiesFor` pairs each source with exactly its own label:

| Role | Source | Policy |
|---|---|---|
| `DBLP_EXTRACT` | `DBLP` | `dblp-slice-v1` or `dblp-slice-v2`, the one label the pre-scan observed |
| `SOURCE_NORMALIZE` | `OPENALEX` | `openalex-slice-v1` or, since 4C-HE-1, `openalex-slice-v2`: the one label the OpenAlex run's own `run-manifest.json` records, which must name that run and source; otherwise FAILED INTEGRITY `UNSUPPORTED_UPSTREAM_POLICY`, driver-level, before the manifest. Every J03 assertion line must then carry it |
| `SOURCE_NORMALIZE` | `CROSSREF` | `crossref-slice-v1` |

- The gate is `PublicationGate.openIdentifierUpstream(fs, role, source, …)`, used by the driver at U1 to U3, by the in-run check and so by `openIdentifier`. For SOURCE_NORMALIZE it is `openSource` as the bound source plus the outcome rule with that source (`openSourceEvidenceOf`). A run bound as OPENALEX over a Crossref run, or the reverse, is REFUSED `UPSTREAM_REFUSED` with `WRONG_SOURCE`.
- The bound source reaches every J03 task as the run-scoped job key `scholarchain.identifier.<ROLE>.source`; a task fails when it is missing or not accepted. Each record must carry the bound source and its paired policy: a mismatched source is FAILED INTEGRITY `UPSTREAM_SOURCE_MISMATCH`, a mismatched policy `UNSUPPORTED_UPSTREAM_POLICY`.
- `identifier-run-completion-v1` keeps its field set. Its `source` member must be one its role accepts, its `policyVersion` one paired with that source, and its `evidenceClass` one of `UpstreamRoles.identifierEvidenceClasses`. The manifest records the bound source in each upstream's `source`. The outcome's `upstreams` hold role, RunId and snapshot only, as before.
- Crossref assertions are observed exactly as OpenAlex ones: `doi` on the WORK and `orcid` on the MENTION are indexable; a `ror` assertion has no normalized value and counts `NOT_NORMALIZED_ROR`. As for OpenAlex, `MISSING_KEY` and `MENTIONS_WITHOUT_IDENTIFIER` are not measured for Crossref, and J02 `sourceAuthorIds` are always empty, so Crossref ORCIDs reach J03 only as assertions.
- An OPENALEX identifier run is unchanged: no record, completion, manifest, outcome or counter differs.

**Raw-subset DBLP input, identifier runs only (H-2, H-3).** `UpstreamRoles.identifierEvidenceClasses(DBLP_EXTRACT)` is {`REAL_RESERIALIZED`, `SYNTHETIC`, `REAL_RAW_EXTRACT`}. It is read only by `openIdentifierUpstream` (through `openDblpExtractEvidenceAccepting` and `RunOutcomeReader.dblpAccepting`) and by the identifier completion codec. Since 4J, `openDblpExtractEvidenceAccepting` and `RunOutcomeReader.dblpAccepting` have a second caller, J09's opener `openDblpRunForExport`, which passes its own explicit set `GraphExportUpstream.EvidenceClasses`, not this one (J09 section). `UpstreamRoles.evidenceClasses`, `RunOutcomeReader.dblp`, `openDblpExtractEvidence`, `openDblpExtract` and `openUpstream` keep the pinned {`REAL_RESERIALIZED`, `SYNTHETIC`}, so the public `openDblpExtract` and the candidate run still refuse a `REAL_RAW_EXTRACT` J01 run. An identifier run over one is `REAL_SAMPLE_DERIVED` by the unchanged derivation, and its completion and manifest record the upstream's own class.

**Supersedes, for J03 and J04 only:** the 4G barrier sentence in the CROSSREF subsection above ("`openSourceEvidence`, the only way J03 and the candidate run read J02, stays OPENALEX-only …") no longer holds for J03 and J04, which now read a Crossref run through `openIdentifierUpstream`. It still holds for the candidate run, which keeps calling the unchanged `openUpstream` and `openSourceEvidence`.

**J1 by construction.** The Crossref cohort's DOIs were drawn from the DBLP works it is joined with (`docs/agent-runs/phase-04/phase-4g/38-acceptance-verification-and-coverage.md` §3). A DOI group of a DBLP work and a Crossref work is therefore agreement by construction, not a match rate, coverage or linkage yield, and the cohort is not representative.

**Separation rules** (`04` §6; also in `modules/entity-resolution/policy/dblp-crossref-field-comparison-v1.md` §8):
- **S1.** DOI equality from J04 groups is the only pairing rule. No field comparison confirms, vetoes or ranks a pair, and a DOI join conflict is never resolved by field agreement.
- **S2.** The 4H measurement (`LocalEnrichmentReport`, test classpath) holds IDs, classes, non-text scalars and hashes only: no match-candidate records, `md1` IDs, scores, thresholds, confidences or clusters. Phase 5 does not read it without an entity-resolution-engineer consult.
- **S3.** J05 and J06 are unchanged and keep refusing before any write: a Crossref source run (`WRONG_SOURCE`), a Crossref-bound identifier run and a REAL_RAW_EXTRACT-derived identifier run (`UPSTREAM_SET_INCONSISTENT`), and a REAL_RAW_EXTRACT J01 run (`OUTCOME_NOT_SUCCEEDED` at the DBLP gate).
- **S4.** `blocking-key-v1` and `candidate-features-v1` are unchanged.
- **S5.** ORCID acquisition stays separate: 4H uses only ORCIDs already in J01 and J02 outputs, through J03, and its output is not an ORCID selection list.
- **S6.** The wording is "DOI-joined pair", "provider-asserted" and "agreement"; a shared identifier is never called the same author, the same work or a match.
- **S7.** Abstentions (`NOT_COMPARABLE`, DOI join conflicts, every part of the measurement's partition) stay visible.

### Inputs and their gates

| Role | Gate | Read by J03 | Counted only |
|---|---|---|---|
| `DBLP_EXTRACT` | `PublicationGate.openDblpExtractEvidenceAccepting`, through `openIdentifierUpstream` | J01 `works` (work-v1, mentions inside) | J01 `mentions` (line count) |
| `SOURCE_NORMALIZE` | `openSource` as the bound source (OPENALEX or CROSSREF) plus the outcome rule | J02 `assertions` (source-identifier-assertion-v1) | — |

`openDblpExtract(fs, runDir, runId, snapshot)` refuses unless: the final `run-completion.json` reads strictly and names this run and snapshot; its `jobs` name exactly J01, J07 and J08, and each digest is the hash of that job's `job-completion.json` text; every `openJob` rule holds for J01, and the J01 digest is the hash of the same text `openJob` read; and `run-outcome.json` reads strictly as `run-outcome-v1` for this run and snapshot, with `outcome = SUCCEEDED`, `exitCode = 0`, `runCompletion = COMMITTED`, `pairsPublished = true` and `evidenceClass` in {`REAL_RESERIALIZED`, `SYNTHETIC`} (`OUTCOME_NOT_SUCCEEDED` otherwise). A `REAL_RAW_EXTRACT` run is refused by `openDblpExtract`, with the detail "its evidence class REAL_RAW_EXTRACT is not accepted as a downstream input". Since 4H the identifier run opens DBLP through `openDblpExtractEvidenceAccepting`, the same rules with `REAL_RAW_EXTRACT` also accepted (H-2, above); since 4J J09's opener `openDblpRunForExport` is its second caller. It does **not** re-verify the J08 pair files, so it may accept a run whose pair files would fail `openPairs` (08 §2 L3). J09's opener closes that gap for J09 only: it runs `openJob` on J07 and J08 after it.

The **outcome rule** for a source run is the same, on `source-run-outcome-v1` with `sourceRunCompletion = COMMITTED`, `sourcePublished = true` and `source` equal to the bound source (`OPENALEX`, or since 4H `CROSSREF`). The outcome rule refuses a run whose revocation failed and a run stopped after its commit before its outcome was written, so neither exposure reaches J03.

**Retained exposure (05 RR, new).** `PublicationGate.open` still reads DBLP J01 output with no run-level rule, because J07 depends on that inside the DBLP driver, which changed in 4F only for F7 and the evidence class. **Review rule:** J03 reads J01 only through `openDblpExtractEvidenceAccepting` (by way of `openIdentifierUpstream`); no identifier code calls `open` for J01.

**Binding.** At U1 the driver opens every upstream, records the hashes of the exact run-completion, J01 or J02 job-completion and outcome texts its gate accepted, and pre-scans every consumed file (size, SHA-256, line count, longest line). It opens every upstream again after J03 (U2) and before staging (U3); any difference is FAILED `UPSTREAM_CHANGED`. The upstreams, sorted by role, are recorded in the manifest and in `identifier-run-completion-v1` with role, source, RunId, snapshot, run directory, the three hashes, the upstream policy (for DBLP, the one label the pre-scan observed, `dblp-slice-v1` or `dblp-slice-v2`, never a constant; for OpenAlex, the one label its run manifest records, `openalex-slice-v1` or, since 4C-HE-1, `openalex-slice-v2`; for Crossref, `crossref-slice-v1`) and the upstream outcome's evidence class. J03's job completion lists each consumed file as `<ROLE>/<job>/<path below the output>` with its size and hash, so it does not depend on where an upstream lies.

**DBLP label pre-scan (4F).** For a bound `DBLP_EXTRACT` upstream, the pre-scan decodes, inside its single hash-checked read, every J01 `works` line (`WorkRecord.read`) and every J01 `mentions` line (`AuthorMention.read`), strictly as UTF-8, and collects each `provenance.policyVersion`: the work's own, each embedded mention's and each mention line's. A line above `maxRecordBytes` is never decoded. The decision order, first match wins: (1) a file whose size or SHA-256 differs from its listing, FAILED `UPSTREAM_CHANGED`; (2) `RECORD_LIMIT_EXCEEDED`; (3) `UPSTREAM_LINE_TOO_LARGE`; (4) zero `works` lines, REFUSED `UPSTREAM_SET_INVALID` (no label can be observed); (5) a line that does not decode, FAILED INTEGRITY `UPSTREAM_DECODE_FAILED`; (6) a missing label, more than one distinct label, or a label outside {`dblp-slice-v1`, `dblp-slice-v2`}, FAILED INTEGRITY `UNSUPPORTED_UPSTREAM_POLICY`. Steps 4 to 6 are new in 4F and run before `run-manifest.json` is written; outcomes 4 to 6 write `run-outcome.json`, because the run directory already exists. Mention lines are checked here although no task reads them, so an undecodable or wrongly labelled `mentions` line now stops the run. The observed label reaches the tasks only as the run-scoped job key `scholarchain.identifier.DBLP_EXTRACT.policy`; the SOURCE_NORMALIZE key is the bound source's label (for OpenAlex, the `openalex-slice-v1` or `openalex-slice-v2` its run manifest records; for Crossref, `crossref-slice-v1`). An identifier run with only a SOURCE_NORMALIZE upstream has no DBLP pre-scan and stays legal. Each task still checks every record: a label in its role's accepted set AND equal to the observed label, otherwise INTEGRITY `UNSUPPORTED_UPSTREAM_POLICY`.

**Evidence class.** It is derived, never given: `SYNTHETIC` when any upstream outcome is `SYNTHETIC`, otherwise `REAL_SAMPLE_DERIVED`.

**Snapshot label.** The run's `snapshot=` path label is a required run parameter that must pass `isSafeLabel`; the recommended form is `<dblpSnapshot>__<sourceSnapshot>`. It labels only the run directory: every record keeps its upstream snapshot in its own `SourceRef`.

### J03 job contract

| Field | Value |
|---|---|
| Input format | `MultipleInputs`, with `PublishedLinesInputFormat` (`TextInputFormat`) per gated file: J01 `works` files go to `DblpObservationMapper`, J02 `assertions` files to `AssertionObservationMapper`. The driver's pre-scan refuses any line above `maxRecordBytes` before submission, so the reader never sees one |
| Input key, value | `LongWritable` line offset; one gated upstream line |
| Mapper | One outcome per line (`IdentifierObservations`): an accepted line emits each eligible observation twice: as `(O␀namespace␀normalizedValue␀observationId, observation line)` for the index, and as `(C␀observationId, observation line)` for collision detection (repair 4D-HADOOP-2); a record above `maxObservationsPerRecord` emits only `(R␀lineSha256, identifier-reject-v1 line)`; an upstream integrity failure writes an `INTEGRITY` signal and fails the task |
| Combiner | None. Repeats must reach a reducer to be counted |
| Partitioner | `IdentifierScopePartitioner`: the first 8 bytes of SHA-256 of the key's scope prefix (`O␀namespace␀value`, `C␀observationId` or `R␀lineSha256`), unsigned, modulo the reducer count. All observations of one key reach one reducer, and all records of one observation ID reach one reducer |
| Reducer input | `(key, values)` grouped by `Text` bytes, keys in byte order. U+0000 separates fields; no token holds it, and it is the smallest byte, so keys sort as their field tuples under UnsignedUtf8 and a scope is contiguous |
| Reducer | `ObservationIndexReducer`. `O`: the distinct values of one observation ID, bounded by `maxGroupValues` and `maxGroupBytes`; one distinct value is written to `observations`, byte-identical repeats count `IDENTICAL_REPEAT`, and a second distinct value is FAILED `OBSERVATION_ID_COLLISION`, checked before any bound. `C`: every record of one observation ID, whatever its value; the reducer holds the first record's bytes only, and a record with other bytes is FAILED `OBSERVATION_ID_COLLISION` before J03 is published. It writes and counts nothing, so on non-colliding input the outputs and user counters are those of `O` alone. `R`: every value goes to `rejects` |
| Outputs | `observations` (exact-identifier-observation-v1), `rejects` (identifier-reject-v1, `TOO_MANY_OBSERVATIONS` only), `stats` (`{"kind":"key","namespace","normalizedValue","observations"}`, one line per key, a pure function of it) |
| Expected reducers | 2 by default. A run parameter. Output lines do not depend on it |
| S3 input and output prefixes | Not yet set. Local paths only |
| Compression | Map output `org.apache.hadoop.io.compress.DefaultCodec`. Final output uncompressed JSONL |
| Speculation | Off |
| Run layout | `<runRoot>/snapshot=<label>/run=<runId>/ExactIdentifierIndexJob/output/...` |
| Idempotency | An occupied run directory is refused. A new attempt needs a new RunId. Nothing deletes anything |
| Test fixtures | Synthetic upstream runs built in the specs; the tracked DBLP fixture (no observation: its DOIs are `fixture.invalid` links and its iDs fail the checksum); the tracked real samples, structurally (`IdentifierRealSampleSpec`) |

**Observation rules.** Every contract rule is core's: J03 offers a value to `ExactIdentifierObservation.fromWorkField` or `fromAssertion` only when `ExactIdentifierRules.isEligible` holds, and counts everything else.
- DBLP, under (DBLP, the run's observed `dblp-slice-v1` or `dblp-slice-v2`): each `sourceUrls[j]` as `doi`, subject the work; each `authors[i].sourceAuthorIds[k]` as `orcid`, subject the mention (the J01 policy puts only the DBLP `orcid` attribute there). Paths are relative to the work-v1 record.
- OpenAlex, under (OPENALEX, the observed `openalex-slice-v1` or `openalex-slice-v2`), and since 4H Crossref, under (CROSSREF, `crossref-slice-v1`): each assertion whose namespace is indexable and whose `normalizedValue` exists, with its `sia1` as `sourceAssertionId`.
- Indexable namespaces: `doi` and `openalex-work` (subject WORK), `orcid` and `openalex-author` (subject MENTION). A value with no normalized form counts `NOT_NORMALIZED_<NS>`; a value that normalizes in another namespace (`openalex-institution`, `openalex-topic`) counts `NOT_INDEXED_<NS>`. Core has no fixture predicate: fixture IDs never normalize, so they are counted as not normalized.
- 10 N4, DBLP links: `lexicalDoi` Right with `hasDoiShape`, but `normalize(Doi)` None (for example a normalized value longer than 512 units), counts `NOT_NORMALIZED_DOI`; any other DBLP link with no DOI result counts `DBLP_LINKS_NOT_DOI`.
- R3 cross-check, one way only (08 §2 M1): `doi = Some(d)` implies the work's DOI keys are exactly `{d}`, and two or more DOI keys imply `doi = None`. A violation is FAILED `DBLP_DOI_INCONSISTENT`. A DBLP multi-DOI work therefore appears as a visible `MULTIPLE_VALUES_ON_SUBJECT` conflict.
- Provenance: `sources = [the origin record's SourceRef]`, producer `ExactIdentifierIndexJob`, the identifier RunId, policyVersion `exact-identifier-v1`; `originRunId` and `originPolicyVersion` are the upstream record's own run and policy.

**Failure model (08 §4, 10 N6).** Upstream records come from verified, committed runs, so an inconsistency is an upstream or contract defect, not bad input: the run FAILS, typed, before anything is published. A task writes a `TaskSignal` of kind `INTEGRITY` (a constant in `IdentifierCounters.scala`; `JobSupport.scala` is unchanged) whose detail starts with the reason, and the driver reports FAILED with `failureReason` set. A label or decode problem found by the DBLP label pre-scan is a driver-level FAILED INTEGRITY (`UPSTREAM_DECODE_FAILED` or `UNSUPPORTED_UPSTREAM_POLICY`) with `failureReason` set, before the manifest and before any job, not a task `TaskSignal`. **INTEGRITY takes precedence over a bound signal** of the same job; the DBLP driver's bound-first order is unchanged for DBLP. The closed catalog: `UPSTREAM_DECODE_FAILED` (a gated line that does not decode; decoding goes through `create`, so a stored `normalizedValue` that is not the normalizer's result lands here — there is no separate drift outcome), `UPSTREAM_SOURCE_MISMATCH` (another source, snapshot or run than the gated one), `UNSUPPORTED_UPSTREAM_POLICY` (any record, work, mention or assertion, under another policy), `DBLP_DOI_INCONSISTENT`, `OBSERVATION_ID_COLLISION`, and `SCHEMA_FAILURE` (a contract `create` refusal, including a subject-kind mismatch). The only per-record reject is `TOO_MANY_OBSERVATIONS`, a bound.

**`identifier-reject-v1`.** Exactly `schemaVersion`, `reason`, `job`, `role`, `sourceType`, `snapshot`, `recordId`, `originRunId`, `observations`, `maxObservationsPerRecord`, `lineBytes`, `lineSha256`. No path, offset, clock or host value, so it does not depend on the upstream layout. A rejected record emits no observation.

### J04 job contract

| Field | Value |
|---|---|
| Input format | `PublishedLinesInputFormat` over J03's `observations` files, from the `PublishedOutput` the driver has just verified (in-run `openJob`) |
| Input key, value | `LongWritable` line offset; one observation line |
| Mapper | `ObservationJoinMapper`. For each scope family that applies to the namespace, two keys: pass `A`, ordered by what the scope counts, with an empty value; and pass `B`, ordered by observationId, with the observation line |
| Combiner | None |
| Partitioner | `IdentifierScopePartitioner` on the family's scope prefix |
| Reducer | `ObservationJoinReducer`, below |
| Outputs | `groups` (exact-identifier-group-v1), `conflicts` (exact-identifier-conflict-v1), `stats` (`{"kind":"key",...}` for every key with two or more observations, and `{"kind":"conflict",...}` per conflict; each a pure function of its scope) |
| Expected reducers, prefixes, compression, speculation, idempotency | As J03. `.../ExactIdentifierJoinJob/output/...` |
| Test fixtures | As J03 |

| Family | Scope | Pass `A` order | Applies to | Gives |
|---|---|---|---|---|
| `G` | namespace, value | sourceType, subjectId | all four | one group when 2 or more distinct subjects; otherwise `SINGLE_SUBJECT_KEYS` |
| `K` | namespace, value, sourceType, snapshot | recordId, subjectId | `doi`, `openalex-work` | `KEY_ON_MULTIPLE_RECORDS_OF_ONE_SNAPSHOT` when 2 or more records |
| `M` | namespace, value, sourceType, snapshot, recordId | subjectId | `orcid`, `openalex-author` | `KEY_ON_MULTIPLE_SUBJECTS_OF_ONE_RECORD` when 2 or more subjects |
| `S` | namespace, sourceType, snapshot, recordId, subjectId | value | all four | `MULTIPLE_VALUES_ON_SUBJECT` when 2 or more values; `DUPLICATE` = observations − values |

**Bounded memory.** A scope is processed across consecutive reduce calls: its `A` keys first, counting distinct entities in constant memory because they are contiguous, then its `B` keys in observationId order. The reducer buffers at most `maxGroupObservations` observations (the `memberLimit` written into every group and conflict). Past that the record is **oversize**: the buffer is fed to `ExactMemberDigest.Builder`, which then streams every further ID; the record lists no member (`members = []`, or empty conflict lists), its scope scalars and counts stay, and `sourcesPointer` is `observations-by-group:<eig1>` or `observations-by-conflict:<exc1>`, which resolves to the matching J03 `observations` lines. Nothing is truncated: every observation stays published in J03. Inline records are built by `fromObservations`, oversize ones by `oversize`; a contract refusal is FAILED `SCHEMA_FAILURE`. A very common key reaches one reducer: its memory is constant and its time is linear, bounded only by the deadline.

**Conflict kinds: PROPOSALS.** The three kinds are proposals for the human to confirm (08 §1). Every conflict lies within one (sourceType, snapshot); a conflict never removes a group, and no winner is chosen.
- `MULTIPLE_VALUES_ON_SUBJECT`: one subject carries two or more distinct normalized values of one namespace (for example a DBLP work with two DOI links, or an OpenAlex mention with several ORCID candidates).
- `KEY_ON_MULTIPLE_RECORDS_OF_ONE_SNAPSHOT`: a work identifier appears on two or more records of one snapshot, where it is expected once.
- `KEY_ON_MULTIPLE_SUBJECTS_OF_ONE_RECORD`: one record carries one person-namespace key on two or more of its mentions.

None of them is evidence of duplicate records, of an identity or of a match. **An entity-resolution-engineer consult review is required before any Phase 5 consumer uses these records** (D1-adjacent). D1 was ruled in `docs/agent-runs/phase-04/next-slice-4e/19-human-decision.md` (line 34); J05 consumes J04 `groups` and `conflicts` under that ruling and the consult it names (candidate run, below), and Phase 5 use is governed by the separate consult `docs/agent-runs/phase-05/phase-5a/02-er-consumption-consult-report.md` (5A-ER-C1).

### Counters

At most 64 user counters per job, from code constants, at most 64 characters each. `IdentifierCounterBudgetSpec` measured 19 and 15 user counters (49 and 45 in all, framework counters included) on its broad run.

| Group | Counter | Job | Meaning |
|---|---|---|---|
| `ScholarChainIngest` | `INPUT` | J03, J04 | upstream lines read; observations read |
| | `ACCEPTED` | J03, J04 | lines with no reject; observations read |
| | `REJECTED` | J03 | records rejected `TOO_MANY_OBSERVATIONS` |
| | `DUPLICATE` | J04 | one per extra observation of one key on one subject: n observations count n − 1 |
| | `CONFLICT` | J04 | one per conflict record |
| | `MISSING_KEY` | J03 | **DBLP works with no eligible WORK-namespace observation (10 N3, 11 H1).** This is not J01's `MISSING_KEY`, which counts DBLP records with no `key` attribute |
| | `SCHEMA_FAILURE` | J03, J04 | expected 0: a contract refusal is a FAILED reason |
| | `EMITTED_PAIR` | J04 | always 0 |
| `ScholarChainIdentifier` | `INPUT_DBLP_WORKS`, `INPUT_SOURCE_ASSERTIONS`, `DBLP_MENTIONS_SEEN` | J03 | lines read per role; mentions inside the works read |
| | `MENTIONS_WITHOUT_IDENTIFIER` | J03 | DBLP mentions with no eligible MENTION observation (DBLP only) |
| | `DBLP_LINKS_INSPECTED`, `DBLP_LINKS_NOT_DOI` | J03 | DBLP links of accepted works; links with no DOI result (10 N4) |
| | `OBSERVATIONS_<NS>` (4) | J03 | observations emitted per indexable namespace |
| | `NOT_NORMALIZED_<NS>` (11), `NOT_INDEXED_<NS>` (7) | J03 | values excluded and counted |
| | `REJECT_TOO_MANY_OBSERVATIONS`, `PUBLISHED_OBSERVATIONS`, `IDENTICAL_REPEAT` | J03 (and J04 for the last) | |
| | `VALUE_KEYS`, `SINGLE_SUBJECT_KEYS`, `GROUPS`, `GROUPS_CROSS_SOURCE`, `OVERSIZE_EXACT_GROUP` | J04 | |
| | `SUBJECT_KEYS`, `CONFLICTS_<KIND>` (3), `OVERSIZE_EXACT_CONFLICT` | J04 | |

For OpenAlex and Crossref, `MISSING_KEY` and `MENTIONS_WITHOUT_IDENTIFIER` are not measured: J03 reads only assertions, so a work or mention with no assertion is invisible to it. Missing and null OpenAlex IDs are counted by J02's field tallies (`FIELD_NULL_AUTHOR_ID`, `FIELD_MISSING_IDS_*` and the like).

**Driver invariants**, each checked before its job is published, a failure FAILED:
- J03: `INPUT` = the pre-scan's line count of the read files = `ACCEPTED + REJECTED` = `INPUT_DBLP_WORKS + INPUT_SOURCE_ASSERTIONS`; `REJECTED = REJECT_TOO_MANY_OBSERVATIONS`; `DBLP_MENTIONS_SEEN` = the line count of the gated J01 mentions; Σ `OBSERVATIONS_<NS>` = `PUBLISHED_OBSERVATIONS + IDENTICAL_REPEAT`; `SCHEMA_FAILURE = 0`.
- J04: `INPUT` = J03's `PUBLISHED_OBSERVATIONS` = `ACCEPTED`; `EMITTED_PAIR = 0`; `GROUPS + SINGLE_SUBJECT_KEYS = VALUE_KEYS`; `CONFLICT` = Σ `CONFLICTS_<KIND>`; `SCHEMA_FAILURE = 0`.

### Bounds

| Bound | Default | Checked | Outcome |
|---|---|---|---|
| `maxInputBytes` | 64 MiB | Driver, from the gate listing of consumed files, before any read | REFUSED `INPUT_LIMIT_EXCEEDED` |
| `maxInputRecords` | 2,000,000 | Driver pre-scan of the read files | REFUSED `RECORD_LIMIT_EXCEEDED` |
| `maxRecordBytes` | 8 MiB | Driver pre-scan, longest line of any consumed file | REFUSED `UPSTREAM_LINE_TOO_LARGE` |
| `maxObservationsPerRecord` | 25000 | J03 mapper | Reject `TOO_MANY_OBSERVATIONS` |
| `maxGroupValues` / `maxGroupBytes` | 1024 / 64 MiB | J03 reducer, per observation ID | BOUND_EXCEEDED `MAX_GROUP_VALUES` / `MAX_GROUP_BYTES`. A second distinct value is a collision first, so `MAX_GROUP_VALUES` is defensive |
| `maxGroupObservations` (`memberLimit`) | 1024 | J04 reducer | Oversize record plus `OVERSIZE_EXACT_GROUP` / `OVERSIZE_EXACT_CONFLICT`; not a failure |
| Emitted pairs | 0, structural | J04 invariant | FAILED if nonzero |
| `maxWorkDirBytes` | 256 MiB | Polled watchdog of the identifier run directory, after each job, final sample plus outcome bytes, last sample | BOUND_EXCEEDED |
| `deadline` | 180 s per job | Driver | TIMED_OUT or TIMED_OUT_KILL_UNCONFIRMED |
| `killGrace`, harness process limit | 10 s, 600 s | Driver, `LocalRunSupervisor` through `LocalIdentifierRunner` | Harness exit 7 or 8 |

Parameters are refused before any write: an unsafe label, a missing base commit or tree statement, a non-positive split size or reducer count, `maxObservationsPerRecord < 1`, `maxGroupObservations < 2`, an empty or repeated upstream set, an upstream with an unsafe snapshot label, and upstream and run directories that contain each other (`UPSTREAM_SET_INVALID`), and an unsafe path (`UNSAFE_RUN_PATH`). An upstream its gate refuses is REFUSED `UPSTREAM_REFUSED`, with the gate's refusal in the detail. One `UPSTREAM_SET_INVALID` case is not before any write: a bound DBLP upstream with zero `works` lines (4F) is refused by the pre-scan after the run directory exists, and writes `run-outcome.json` only, like the other pre-scan refusals. The upstream gate checks and the pre-scan run on the driver thread, bounded by the harness process limit, not by a job deadline.

### Completion, gates and guarantees

**Names.** `identifier-run-completion.json`, staged as `_identifier-run-completion.json.tmp` and withdrawn to `_identifier-run-completion.json.revoked`; `run-manifest.json` (`identifier-run-manifest-v1`) and `run-outcome.json` (`identifier-run-outcome-v1`, with `identifierPublished`, `identifierRunCompletion`, `evidenceClass` and `failureReason`). The names differ from the DBLP and source ones, so no gate takes another protocol's run.

**`identifier-run-completion-v1`, read strictly.** Exactly `schemaVersion`, `runId`, `snapshot`, `jobs` (exactly J03 then J04, each with `completionSha256`), `upstreams` (one to three since Phase 4K, sorted by role, distinct roles, each with exactly `role`, `source`, `runId`, `snapshot`, `runDir`, `runCompletionSha256`, `jobCompletionSha256`, `runOutcomeSha256`, `policyVersion` and `evidenceClass`, a source its role accepts and a policy paired with that source (for DBLP, `dblp-slice-v1` or `dblp-slice-v2`, the label the pre-scan observed; 4H table above), one of its role's identifier evidence classes, and an absolute `runDir`), `inputRecords = acceptedRecords + rejectedRecords`, `observations`, `groups`, `conflicts`, and `emittedPairs = 0`. One invalid member refuses the record. Neither signed nor authenticated.

**Finalization.** The accepted protocol, re-implemented on the reused primitives: J04 published, then U3, stage, stop the watchdog and take the final sample (a breach is BOUND_EXCEEDED, `STAGED_NOT_COMMITTED`), render the success outcome until its length is stable and refuse a commit that the outcome bytes would push past `maxWorkDirBytes`, **commit point** (rename of the staged name to the final name), the in-run check, the driver's last sample, and the counted outcome text. Every unsuccessful path ends in `settle`: withdraw this run's commit and report `REVOKED` only when the final name is gone and the in-run check refuses (otherwise `REVOCATION_FAILED`, with `identifierPublished = true`), or, with no commit of this run, report a foreign final completion with the in-run check's answer.

**The in-run check** (private, `openIdentifierInRun`, used only by the driver before the outcome exists) refuses unless: the final completion exists and reads strictly; it names this run and snapshot; `openJob` passes for J03 and J04 and each digest is the hash of the same text; J04's inputs are exactly J03's published `observations`; each upstream, opened again through `openIdentifierUpstream` with the recorded role, source, directory, RunId and snapshot, is accepted (`UPSTREAM_REFUSED`) with the recorded completion, job-completion and outcome hashes and evidence class (`UPSTREAM_MISMATCH`); J03's inputs are exactly the consumed files those gates list (`UPSTREAM_MISMATCH`); and the LF counts of J03 `rejects` and `observations` and J04 `groups` and `conflicts`, from bytes whose hash equals the listed one, equal the completion's counts (`COMPLETION_MISMATCH`). An IOException is `READ_FAILED`.

**`openIdentifier(fs, runDir, runId, snapshot)`** is the one call a downstream reader may make. It applies every rule of the in-run check and also requires `run-outcome.json` to read strictly as `identifier-run-outcome-v1` for this run and snapshot with `outcome = SUCCEEDED`, `exitCode = 0`, `identifierRunCompletion = COMMITTED` and `identifierPublished = true`. Since 4C-HE-1 (4D L3) it also re-derives the evidence class from the recorded upstream classes, each verified against its upstream by the in-run check, with the driver's one rule (`IdentifierEvidenceClass.derive`): an outcome class that differs is refused `EVIDENCE_CLASS_MISMATCH`. So a `REVOCATION_FAILED` run, or a run stopped after its commit with no outcome, is refused. `open` refuses `ExactIdentifierIndexJob` and `ExactIdentifierJoinJob` as `IDENTIFIER_GATE_REQUIRED`.

**Fail closed on upstreams.** The public gate opens every upstream again at each read. An upstream that is later withdrawn, changed, moved or deleted (as the reboot did to `/tmp`) makes `openIdentifier` refuse for good. This is by design.

**Guarantees, re-proved, not inherited** (`IdentifierFinalizationSpec`, `IdentifierPostCommitWithdrawalSpec`, `IdentifierGateSpec`, `IdentifierUpstreamGateSpec`), with seams and no sleep: I-G1 success and exact accounting; I-G2 refusals leave no job and no completion; I-G3 a gate refusal, an outcome-write failure, an exception or a breach after the commit revokes; I-G4 a revocation that cannot happen is reported; I-G5 no commit means the gate refuses and the staged file stays; I-G6 a foreign final name is reported truthfully; I-G7 nothing is deleted or overwritten, upstream trees included; I-G8 no non-fatal exception escapes; I-G9 no protocol's gate takes another's run; I-G10 partial files of a failed run are refused; I-G12 an upstream withdrawn or changed during the run is FAILED `UPSTREAM_CHANGED` with no commit; I-G13 an upstream withdrawn after a success makes the public gate refuse; I-G14 an uncommitted or non-SUCCEEDED upstream is REFUSED before any job; I-G15 the J03 to J04 chain and the line counts are bound; I-G16 an upstream withdrawn right after the commit revokes (or REVOCATION_FAILED when the revoked name is occupied); I-G17 a REVOCATION_FAILED run, and a run stopped by a fatal error after its commit with no outcome, are refused by the public gate. I-G11 (a crash or fatal error after the commit leaves it committed, and the concurrent-reader window) is documented only; the public gate's outcome rule narrows it, because such a run has no SUCCEEDED outcome.

### Determinism

`IdentifierDeterminismSpec`: C1 the same upstreams and RunId give byte-identical part files, job completions and run completion; C2 any split size gives byte-identical part files; C3 reducer counts 1, 2 and 4 give the same multiset of lines in every output; C4 another RunId gives the same output once masked; C5 the upstreams given in either order give byte-identical output; C6 upstream runs laid out by other reducer counts give the same lines. No record output holds a path, clock or host value.

### Running locally

```text
./docs/agent-runs/phase-04/phase-4b1/tools/offline-sbt.sh "export hadoop/Test/fullClasspath"
java -cp <that class path> scholarchain.hadoop.LocalIdentifierRunner \
  --dblp-run-dir <committed DBLP run dir> --dblp-run-id <id> --dblp-snapshot <label> \
  --source-run-dir <committed source run dir> --source-run-id <id> --source-snapshot <label> \
  [--source-type OPENALEX|CROSSREF] --snapshot <dblpLabel__sourceLabel> --base-commit <sha> --tree-statement <text> \
  --run-root <dir under modules/hadoop/target> --log-dir <dir under modules/hadoop/target>
```

At least one upstream is required; the three arguments of an upstream come together. There is no evidence-class argument. `--source-type` defaults to `OPENALEX`, so a 4D to 4G command is unchanged; any value other than `OPENALEX` or `CROSSREF` is refused. `LocalIdentifierRunner` is on the Test classpath and reuses `LocalRunSupervisor` unchanged; `LocalSourceRunner` gained only the optional `--openalex-policy` (4C-HE-1), and `LocalPipelineRunner` changed only in its usage text in 4F.

### Losses and gaps

- **DBLP.** Only J01's published works are read: identifiers of rejected or conflicted J01 records are not observed. Whether a link came from `ee` or `url`, its XML position and exact repeats (counted at J01) are not in work-v1, so a DBLP path is a work-v1 path. A DOI in a URL form with no recognized wrapper (for example `dl.acm.org/doi/10…`) gives no DOI. The ORCID attribute's name is implied by `dblp-slice-v1` and `dblp-slice-v2` alike. ORCIDs on `person` and `www` records are not read (R1).
- **OpenAlex and Crossref.** Only J02 `assertions` are read; the assertions of conflicted bundles are never published, so they are not observed.
- **Not indexed.** `mag`, `pmid`, `pmcid`, `ror` and `openalex-ids-other` never normalize. `openalex-institution` and `openalex-topic` are excluded (a proposal): their subject ID is built from the value, so two subjects can never agree.
- **Assignment step 3 is partly open:** there is no arXiv or Semantic Scholar data or namespace, so those indexes are absent. **Step 2 stays partly open:** OpenAlex (4C) and Crossref (4G) are normalized; abstracts are not. Venue is normalized for Crossref (4G `venues`) and, since 4C-HE-1, for OpenAlex under `openalex-slice-v2`. Phase 4 remains open.
- **D1 and D4 are not resolved and do not block this slice:** no blocking key, feature, threshold, MatchCandidate or pair is introduced, and no `ConfigComponents` or C7 change is made. The `scholarchain.identifier.*` job-configuration keys carry run parameters to tasks and are not D4 keys (as RR9).
- **Real evidence.** The tracked samples show logic only. The OpenAlex DOIs were allowlisted from these same DBLP records, and the Crossref cohort DOIs were drawn from the same DBLP works (4H, "J1 by construction"), so any agreement between them is by construction and is **not** linkage yield, coverage, precision or identity. Every other case is synthetic.

### Residual risks

- **RR10.** `open` still reads an uncommitted DBLP J01 output; J03 uses only `openDblpExtractEvidenceAccepting` (review rule).
- **RR11.** `openDblpExtract` does not re-verify J08 pair files (L3).
- **RR12.** A final name placed by any local writer cannot be told from this run's commit, and the exists-then-rename race of commit and revoke is carried (as RR2). Neither manifest nor completion is signed.
- **RR13.** U1 to U3 re-hash the upstream files before and after the jobs, not the bytes the tasks read: a file changed and restored during a job passes (as F2). The upstream files are read about five times, acceptable under local bounds and to be revisited at corpus scale.
- **RR14.** One very common key reaches one reducer: memory is constant, time is linear and bounded only by the deadline.
- **RR15.** The binding of a MENTION subject to its record holds at rest only (as RR4). `fromWorkField` binds it at derivation.
- **RR16.** `eio1`, `eig1` and `exc1` are not reserved prefixes (as RR5). DOI keys depend on the JDK's Unicode tables (as RR8).
- **RR17.** The public gate's refusal of a deleted upstream is permanent: an identifier run cannot outlive its upstreams.
- **RR18.** `MAX_GROUP_VALUES` in J03 is defensive: a second distinct value under one observation ID is a collision first.
- **Carried.** G1, G2, G11 and RR1 to RR9. F7 and F8 were closed in 4F; F5, R1 and R3 in 4C-HE-1.

### Phase 4K: ORCID claims

Added in Phase 4K, work order 4K-J34-HE-1, under human order `docs/agent-runs/phase-04/phase-4k/20-order-retention-close-and-j03-j04.txt` item 2 and the orchestrator rulings `docs/agent-runs/phase-04/phase-4k/21-j03-j04-consults-and-rulings.md` (R-1 to R-10, R-1a, R-2a, R-8a). The policy is `modules/entity-resolution/policy/orcid-doi-listing-join-v1.md` (owner entity-resolution-engineer). It states what the records mean; their forms, the counters and the run topology are here. No `modules/core` contract changes. Everything above holds for a run without an ORCID upstream. Its output is checked against pre-4K behaviour by `IdentifierDemoAdversarialSpec` and `CrossrefEnrichmentAdversarialSpec` (test-engineer), which compare the actual output with the frozen oracle files written by `tests/adversarial/hadoop/tools/expected_identifier_demo.py` and `tests/adversarial/hadoop/tools/expected_crossref_enrichment.py` (each also has a `--check` mode), and by the unchanged C5 specs `IdentifierIndexJobSpec`, `IdentifierJoinJobSpec`, `IdentifierDeterminismSpec` and `IdentifierRealSampleSpec`. `OrcidIdentifierSeparationSpec` proves a different, narrower fact: under the new code, a run with the ORCID upstream and the same run without it have byte-identical C5 outputs.

**What the output means.** An ORCID claim is a **provider-stated listing**: one work summary appears in one holder's public ORCID works list, with its own DOI. Joining it to a DBLP, Crossref or OpenAlex work by normalized DOI is identifier agreement only. It is never an identity, authorship, match or corroboration statement, and no researcher ID is minted.

**Role and gate (R-2).**
- The new role `ORCID_CLAIMS` sits beside `DBLP_EXTRACT` and the one `SOURCE_NORMALIZE`. R5 holds: at most one run per role, so an identifier run has at most three upstreams. `acceptedSources(ORCID_CLAIMS)` is {`ORCID`}; ORCID is still refused under `SOURCE_NORMALIZE`.
- `policiesFor(ORCID_CLAIMS, ORCID)` is {`orcid-works-slice-v1`}. Evidence classes: `REAL_API_SAMPLE` or `SYNTHETIC`.
- The gate is `openIdentifierUpstream` with the role's branch to `openSourceEvidenceOf(…, ORCID)`: `openSource` as ORCID (strict completion, run ID, snapshot, `source = ORCID`, job, `openJob` hashes, one input, rejects count) and the outcome rule with `source = ORCID`. Every refusal maps as for the other roles: REFUSED `UPSTREAM_REFUSED` with the gate's refusal (`WRONG_SOURCE` for an OpenAlex or Crossref run bound as `ORCID_CLAIMS`, or an ORCID run bound as `SOURCE_NORMALIZE`); a repeated role is `UPSTREAM_SET_INVALID`; a change during the run is FAILED `UPSTREAM_CHANGED`; a later withdrawal makes `openIdentifier` refuse for good.
- The candidate run's `openUpstream` refuses the role (`WRONG_SOURCE`), and `acceptedPolicies(ORCID_CLAIMS)` is empty.
- J03 consumes and reads J02 `claims` only. `LocalIdentifierRunner` takes `--orcid-run-dir`, `--orcid-run-id` and `--orcid-snapshot`.

**J03 (`OrcidClaimMapper`, `OrcidClaimObservations.claim`).**
- Each `claims` line decodes as `orcid-work-claim-v1` (every contract rule re-applied) and passes the shared origin checks (ORCID SourceRef with the bound snapshot, the bound J02 RunId, `orcid-works-slice-v1`) plus producer `SourceNormalizeJob`. A failure is FAILED INTEGRITY: `UPSTREAM_DECODE_FAILED`, `UPSTREAM_SOURCE_MISMATCH` or `UNSUPPORTED_UPSTREAM_POLICY`. It is never an exclusion.
- A claim with status ONE and a defined `joinableDoi` (a normalized key; otherwise FAILED `SCHEMA_FAILURE`) is **indexed**: key `L␀doi␀<joinableDoi>␀<holder>␀<putCodeOrdinal, 10 digits>`, scope `(doi, value)`, and one `orcid-doi-index-v1` line in the named output `orcid-doi-index`. The holder only orders claims within the DOI scope and is provenance; it is never an index key and never an `orcid` observation (R-4).
- Every other claim is counted, never indexed and never rejected: NONE, MALFORMED, CONFLICT, and ONE with a redacted DOI.
- Two lines under one claim key are FAILED `ORCID_CLAIM_KEY_COLLISION`. `L` sorts before `O`, so the C5 `stats` lines are unchanged.

**`orcid-doi-index-v1`** (hadoop-local, `OrcidListingRecords.scala`). Exactly `schemaVersion`, `namespace` (`doi`), `normalizedValue`, `claim` (the `orcid-work-claim-v1` object), `claimLineSha256` (the J02 line), `originRunId`, `originPolicyVersion` and `provenance` (producer `ExactIdentifierIndexJob`, the claim's own ORCID SourceRef, the identifier RunId, policy `orcid-doi-listing-join-v1`). The strict reader re-checks all of it.

**J04.**
- Only with an ORCID upstream (job key `scholarchain.identifier.orcid.bound`): `ObservationJoinMapper` also emits each `doi` observation under `L` (pass A `0, sourceType, subjectId, observationId`; pass B `0, observationId`), and `OrcidListingJoinMapper` emits each index line (pass A `1, holder, ordinal`; pass B the same, with the line). The C5 families G, K, M and S are unchanged.
- `ObservationJoinReducer` writes one `orcid-doi-listing-v1` record per DOI key with at least one listing to `orcid-doi-listings`. Listings are attachments, never group members or conflict subjects (J-1). A key with no listing writes nothing.
- **The attachment (policy §5.1).** Two or more subjects: `exactGroupId` is the key's C5 `eig1` group ID, recomputed from the same observations (`StableIds.exactIdentifierGroupId`). Exactly one subject: `attachmentObservationId` is its least observation ID under UnsignedUtf8. No subject (J-4): neither.
- **Bounded memory.** Pass A counts. In pass B at most `maxGroupObservations` members are buffered; past it (observations plus listings) the record is oversize, lists no member, keeps every count, and points to J03 by `sourcesPointer` `orcid-doi-index-by-key:<digest>`.

**`orcid-doi-listing-v1`** (hadoop-local). Exactly `schemaVersion`, `namespace`, `normalizedValue`, `listingCount`, `holderCount`, `observationCount`, `subjectCount`, `sources` (per source type: subjects and observations), `exactGroupId`, `attachmentObservationId`, `memberLimit`, `oversize`, `memberDigest`, `observations` (each `observationId`, `sourceType`, `snapshot`, `recordId`, `subjectId`, `originRunId`, `originPolicyVersion`), `listings` (each holder, `putCodeOrdinal`, J02 snapshot and RunId, `orcid-works-slice-v1`, `sourceKind`, `assertionOriginKind`, `year`, `indexLineSha256`) and `provenance` (producer `ExactIdentifierJoinJob`, the identifier RunId, `orcid-doi-listing-join-v1`). Every count, the attachment and the oversize rule are re-checked by the strict reader. These records hold DOIs and holder iDs and stay in run trees under ignored `target/`.

**Counters** (only with an ORCID upstream; `IdentifierCounterBudgetSpec` measured 20 user counters per job, 50 in all, on its ORCID run; catalogs 45 and 29).

| Job | Counter | Unit |
|---|---|---|
| J03 | `INPUT_ORCID_CLAIMS` | claims read |
| J03 | `ORCID_CLAIMS_INDEXED`, `ORCID_CLAIMS_REDACTED_DOI`, `ORCID_CLAIMS_DOI_NONE`, `ORCID_CLAIMS_DOI_MALFORMED`, `ORCID_CLAIMS_DOI_CONFLICT` | claims, by outcome |
| J03 | `ORCID_CLAIMS_DOI_NONE_NON_SELF` (the N-R part of NONE), `ORCID_CLAIMS_WITH_NON_SELF_DOI` (any status) | claims |
| J03 | `PUBLISHED_ORCID_INDEX` | index lines |
| J04 | `ORCID_INDEX_READ`, `ORCID_LISTINGS_JOINED` | claims |
| J04 | `ORCID_DOI_KEYS`, `ORCID_DOI_KEYS_WITH_DBLP`, `_WITH_CROSSREF`, `_WITH_OPENALEX`, `ORCID_ONLY_DOI_KEYS` (J-4), `ORCID_DOI_KEYS_MULTI_HOLDER` (J-2), `OVERSIZE_ORCID_LISTING` | keys |
| J04 | `ORCID_REPEAT_LISTINGS` (J-3), `ORCID_CLAIMS_WITH_DBLP_WORK`, `ORCID_CLAIMS_ORCID_ONLY` | claims |

ORCID claims count in J03 `INPUT` and `ACCEPTED` (one each per claim). No other C5 counter, and not J04 `INPUT` or `ACCEPTED`, changes.

**Driver invariants**, before each job is published, a failure FAILED:
- J03: `INPUT = INPUT_DBLP_WORKS + INPUT_SOURCE_ASSERTIONS + INPUT_ORCID_CLAIMS`; `INPUT_ORCID_CLAIMS` = the sum of the five outcomes = the pre-scanned `claims` lines; `PUBLISHED_ORCID_INDEX = ORCID_CLAIMS_INDEXED`; `ORCID_CLAIMS_DOI_NONE_NON_SELF <= ORCID_CLAIMS_DOI_NONE`.
- J04: `ORCID_INDEX_READ` = J03 `PUBLISHED_ORCID_INDEX` = `ORCID_LISTINGS_JOINED`; every key count is at most `ORCID_DOI_KEYS`, which is at most `ORCID_LISTINGS_JOINED`; the J03/J04 C5 invariants are unchanged.

**Completion and gates (R-1a).** `identifier-run-completion-v1` keeps its field set and admits one to three upstreams, one per role. Its counts are unchanged in meaning: `inputRecords` and `acceptedRecords` include the claims read, `observations`, `groups` and `conflicts` remain C5 counts. J04's job-completion inputs are J03's `observations` and `orcid-doi-index` files, and the in-run check requires exactly those; the new outputs are bound by their `openJob` hashes.

**Candidate boundary (O-S3).** The candidate run refuses an identifier run with an ORCID upstream before any write: its recorded upstreams are not exactly the DBLP and OpenAlex runs, so it is `UPSTREAM_SET_INCONSISTENT` (`OrcidCandidateBoundarySpec`). No candidate code changed, and J05i never reads the ORCID outputs. **R-7:** `LocalEnrichmentReport` refuses an identifier run that has an ORCID upstream.

**The counting runs (R-2, R-2a).** The real runs are IR-S1-CR-O (DBLP S1 `2026-10-03-raw-s1`, Crossref `crossref-doi-cohort-2026-11-04`, ORCID `orcid-works-anchor-2026-11-07`), IR-S2-CR-O (DBLP S2 `2026-10-03`, Crossref, ORCID) and IR-S2-OA-O (DBLP S2, OpenAlex `api-pilot-2026-11-02`, ORCID), with run labels `<dblp>__<source>__<orcid>`. For an S1 anchor every source counts in IR-S1-CR-O, where OpenAlex is `SOURCE_NOT_IN_RUN`. For an S2 anchor DBLP and Crossref count in IR-S2-CR-O, OpenAlex in IR-S2-OA-O, and the key once in IR-S2-CR-O. Other runs report per run and are never summed.

**Coverage producer (test classpath).** `LocalOrcidCoverageReport` (`OrcidIdentifierTrackedSpec`) writes `coverage.json` with the policy §9.2 rows F-1 to F-26 (metric, unit, numerator, denominator, evidence: an exact counter with its run-outcome hash, a part file with its SHA-256 and its job-completion hash, a tracked file or tool with its SHA-256, or a manifest key), the §7 categories, the §9.1 pair states and the §9.3 identities. Its inputs, each read only through a gate or a pin:
- the three runs and the ORCID J02 run, through `openIdentifier` and `openIdentifierUpstream`;
- the projection and sidecar, by their pins;
- the policy, by its pinned SHA-256 (R-1);
- the anchor set, cohort order, pair set and the manifest entry's `execution.records` and `execution.accounting`, from the tracked tools run in a child `python3 -I -B` whose output stays in memory.

It refuses by rule number only (R-1 to R-8), and it refuses (R-7) if its own text would hold a cohort iD, an anchor DOI or a Crossref subject ID. Nothing under `datasets/cache/` is read.

The classifiers (pair states, year classes, `NEWLY_SUPPLIED`, `ORCID_INTERNAL_DIFFERS`, J-2 to J-4, the §7 categories and the §9.3 identities) are pure functions in `OrcidCoverageClassifiers` (work order 4K-J34-HE-2), which the producer calls on the gated REAL inputs and `LocalOrcidCoverageClassifiersSpec` drives on SYNTHETIC values. F-18 reports state 1 split by outcome, as `PAIR_NOT_RETRIEVED(<outcome>)`; F-10 is unchanged. Every row's `evidence` names an exact counter with its run-outcome hash, a part file with its SHA-256 and its job-completion hash, a tracked file or tool with its SHA-256, or a manifest key (4K-J34-HE-4). Each key in `keys[]` carries `j5`: the 4H J5 conditions (a) to (e) of `dblp-crossref-field-comparison-v1` §4.2 on its value, over IR-S1-CR-O and IR-S2-CR-O, as counts and a `j5Doi` flag, or `NOT_EVALUATED` with a reason when an oversize `doi` group or conflict lists no member (`OrcidCoverageClassifiers.j5`). A key's `reference` is the one ID: `eig1:…` for a group, `dblp:…` or `openalex:…` for a single DBLP or OpenAlex subject, and null otherwise (a single Crossref subject or none) (`OrcidCoverageClassifiers.keyReference`, 4K-J34-HE-3).

**Specs.** `OrcidIdentifierFieldRulesSpec`, `OrcidIdentifierRunSpec`, `OrcidIdentifierSeparationSpec`, `OrcidCandidateBoundarySpec` and `LocalOrcidCoverageClassifiersSpec` are SYNTHETIC; `OrcidIdentifierTrackedSpec` is OBSERVED, on the registered projection and the tracked inputs. Re-targeted in 4K: `IdentifierSourcePairingSpec` (ORCID under `ORCID_CLAIMS`), `IdentifierCounterBudgetSpec` (an ORCID run).

**Residuals.**
- With an ORCID upstream, every `doi` observation reaches J04 twice more (the `L` family), even for keys with no listing.
- The holder iD is in the run-tree records (J-6), as it is in J02's `claims`. Only `target/` holds them.
- The coverage producer's REAL entry point is exercised on the real data only; its classifiers are exercised on SYNTHETIC values.
- The producer refuses (R-3) a batch whose sidecar has more than one record, so the multi-line rule for §9.1 state 3 (no `stats` line, or `conflict` true) is reachable only through the pure classifier `OrcidCoverageClassifiers.pairState` and its SYNTHETIC cases, not through a REAL batch.
- The coverage producer depends on `python3` and the tracked dataset tools at run time, and runs them inside the sbt test JVM's process tree (not the dataset suite).

## J05i, J05s, J05-L0/L1/L2, J06a and J06b: the candidate run (Phase 4E)

This section was added in Phase 4E. The sections above are unchanged apart from the 4F changes they record. The seven jobs make one **candidate run**, with their own driver, `CandidatePipeline`, over three committed upstream runs: one DBLP run (role `DBLP_EXTRACT`), one OpenAlex source run (role `SOURCE_NORMALIZE`) and one identifier run (role `IDENTIFIER`) bound to exactly those two. The design is `docs/agent-runs/phase-04/next-slice-4e/12-proposed-design-r1.md` as amended by `14-design-addendum-1.md`, with the approved wording of `19-human-decision.md` taking precedence; the work order is `docs/agent-runs/phase-04/phase-4e/22-hadoop-order.txt`. Local mode only. Nothing here has run on EMR. Every run parameter is an unevaluated value for bounded local testing.

**What the output means. Candidate generation only; not identity, not a match.** A block, a shared key or a candidate pair says only that two records are worth comparing. No record here is an identity, a match decision, a score, a threshold, a confidence, a ranking or a cluster; none names a researcher. Every key and feature comes from `modules/core` (`scholarchain.blocking.BlockingPolicy`, `CandidateFeatures`), which implements the frozen policy documents `modules/entity-resolution/policy/blocking-key-v1.md` and `candidate-features-v1.md` (owner `entity-resolution-engineer`). This module runs those functions and bounds them; it changes no key or feature semantics. Records are the C1 contracts of `modules/core` (`MatchCandidates.scala`, `CandidateContracts`): `candidate-block-v1`, `candidate-coverage-v1`, `match-candidate-v1`, `candidate-block-link-v1` and `candidate-overflow-v1`, plus the internal `candidate-side-v1`.

**A separate `entity-resolution-engineer` consult is required before any Phase 5 use** of candidates, blocks, coverage, overflow records, J03 observations or J04 records.

### Approved decisions (19, verbatim)

- **P1:** "Candidate pairs are mention-mention and work-work only, and cross-source only: one DBLP and one OpenAlex member. Within-source pairs are counted, never emitted."
- **P2:** "For each mention, the cap counts its distinct cross-source partners after deduplication across blocks and before any withholding. Works have no cap. A mention whose count exceeds `blockingMaxCandidatesPerMention` gets one `candidate-overflow-v1` record. Every candidate with that mention on either side, and that candidate's links, is withheld from the published `candidates` and `links`. Withheld pairs remain only in the run's internal staged outputs, which no consumer gate exposes. There is no ranking and no top-k, and the run succeeds. The withheld pairs, the overflow subjects and the partners left without a candidate are counted. The cap reduces published coverage. It is not a resource bound: output growth is bounded by `blockingMaxBlockSize`, `maxPairsTotal`, the byte projection, `maxPairsPerTask` and the work-directory watchdog."
- **P3:** "J04 agreement never excludes a record. Every published record goes through every family. Exact identifiers enter only as the RX, RW and WX families, as cited group IDs and as features."
- **P4:** "The candidate run is REFUSED with `IDENTIFIER_REJECTS_PRESENT`, before any write, when the bound identifier run's completion has `rejectedRecords > 0`."

**Withheld candidates are NOT negative match decisions.** A withheld pair says nothing about whether two records refer to one entity. The cap reduces published coverage, for the overflowing mention and for its partners; it is not top-k and not a resource bound. P2 applies to candidate pairs only and does not alter J08 coauthor-pair generation or any DBLP job.

### Inputs, gates and binding

| Role | Gate | Read | Counted only |
|---|---|---|---|
| `DBLP_EXTRACT` | `PublicationGate.openDblpExtract` (with the outcome rule) | J01 `works` | J01 `mentions` (line count) |
| `SOURCE_NORMALIZE` | `openSource` plus the outcome rule | J02 `works`, under `openalex-slice-v1` only | J02 `mentions` (line count) |
| `IDENTIFIER` | `PublicationGate.openIdentifier` | J03 `observations`, J04 `groups` and `conflicts` | — |

**Refusals, all before any write** (a refused run creates no run directory and writes no file; the result carries the code): `INVALID_PARAMETER` (an unsafe label, a missing base commit or tree statement, a non-positive split size, reducer count or run parameter); `UNSUPPORTED_JVM` (below); `UPSTREAM_SET_INVALID` (not exactly one run per role, an unsafe upstream label, upstream and run directories that contain each other or repeat; and, from the pre-scan, a DBLP upstream with zero `works` lines, so no label can be observed); `UNSAFE_RUN_PATH`; `CONFIG_REFUSED` and `CONFIG_CHANGED` (below); `RUN_DIR_OCCUPIED`; `UPSTREAM_REFUSED` (an upstream its gate refuses, with the gate's refusal in the detail); `IDENTIFIER_REJECTS_PRESENT` (P4); `UPSTREAM_SET_INCONSISTENT` (the identifier run's two recorded upstreams are not exactly the given DBLP and source runs, field by field: role, source, RunId, snapshot, normalized run directory, the three hashes and evidence class, checked before the pre-scan, and the policy, checked again after it against this run's observed DBLP label; an identifier run with one upstream is therefore refused); `INPUT_LIMIT_EXCEEDED`, `RECORD_LIMIT_EXCEEDED` and `UPSTREAM_LINE_TOO_LARGE` from the pre-scan.

**Binding.** At U1 the driver opens every upstream, records the hashes of the exact texts its gate accepted (run completion, job completions, outcome) and pre-scans every consumed file. It opens every upstream again after each of the seven jobs and before staging; any difference is FAILED `UPSTREAM_CHANGED`, with no commit. The upstreams, sorted by role, are recorded in the manifest and in `candidate-run-completion-v1`. Each job completion lists its inputs as `<ROLE>/<job>/<path below the output>` for upstream files and `<job>/<path below the output>` for this run's own, so it does not depend on where an upstream lies.

**DBLP label pre-scan (4F).** The driver binds in this order, all before any write: (1) every upstream through its gate; (2) P4; (3) `UPSTREAM_SET_INCONSISTENT` on every field except the policy; (4) bind; (5) the pre-scan, which applies the J03 label rule to the DBLP J01 `works` and `mentions` files in the same decision order (size and hash, record limit, line size, zero works lines, decode, label); (6) `UPSTREAM_SET_INCONSISTENT` again, comparing the identifier run's recorded upstreams with the records built with this run's own observed label. A decode or label problem in (5) is REFUSED `UPSTREAM_REFUSED`, with `INTEGRITY UPSTREAM_DECODE_FAILED` or `INTEGRITY UNSUPPORTED_UPSTREAM_POLICY` and the offending file in the detail, and zero works lines are REFUSED `UPSTREAM_SET_INVALID`; none of them creates a run directory. This differs from J03 on purpose: J03 is FAILED with `run-outcome.json`, because its pre-scan runs after its run directory exists, and J05 is REFUSED with nothing written, because every J05 refusal is decided before the run directory exists. Mention lines are checked here although no task reads them. The observed label is recorded in the manifest and in `candidate-run-completion-v1`, and reaches J05s only as the run-scoped job key `scholarchain.candidate.DBLP_EXTRACT.policy`.

**Evidence class.** Derived, never given: `SYNTHETIC` when any upstream outcome is `SYNTHETIC`, otherwise `REAL_SAMPLE_DERIVED`.

**OpenAlex pin (4C-HE-1).** Under `blocking-key-v1` the candidate run accepts only `openalex-slice-v1` (`OpenAlexWorkAssembly.CandidatePolicyVersion`). `candidate-features-v1` WORK catalog entry 17, `venue.equal`, assumes an OpenAlex `venueId` of None, so a v1 chain built on an `openalex-slice-v2` run is refused at binding, before any write: the identifier run records `openalex-slice-v2` for its OpenAlex upstream, which is not the label this run expects, so the run is REFUSED `UPSTREAM_SET_INCONSISTENT` (`CandidateOpenAlexPinSpec`). Phase 5A (work order 5A-HE-1) makes the pin per blocking label, after the entity-resolution-engineer review this paragraph required (`blocking-key-v2.md` §10): see "`blocking-key-v2` (Phase 5A)" below.

**"Unmatched" records** means every published record (P3): nothing is matched before Phase 5.

### Configuration (D4) and the JVM guard

- Only this driver loads configuration: once, on the client, through `ConfigLoader.loadComponentFile(Component.Hadoop, path, env)` with an **injected** environment map (`CandidateRunParams.environment`; the harness injects only `SCHOLARCHAIN_*` variables). `Component.Hadoop` interprets exactly `application`, `storage.rawBucket`, `storage.curatedBucket`, `matching.blockingMaxBlockSize`, `matching.blockingMaxCandidatesPerMention` and `matching.blockingMaxContextKeysPerMention`. **No blocking field has a default in any layer**, code and test helpers included.
- The file's SHA-256 is taken before and after the load. Any load problem is REFUSED `CONFIG_REFUSED`, and a file that changed during the load is REFUSED `CONFIG_CHANGED`, both before the run directory exists. The report names configuration paths and variable names only (`ConfigProblem` never carries a value), never a value of a secret.
- The three values reach tasks as run-scoped job keys `scholarchain.candidate.blocking.max.block.size`, `.max.candidates.per.mention` and `.max.context.keys.per.mention`. The DBLP, J02 and J03/J04 drivers load no configuration. Since 4C-HE-1 J02's driver takes the OpenAlex label as a run parameter (`openAlexPolicy`); the DBLP driver changed in 4F for F7 and the evidence class, and the J03/J04 driver for the DBLP label pre-scan.
- **Recorded in BOTH the manifest (`recorded`) and the completion (`recorded`)**, and repeated in the outcome: `blockingMaxBlockSize`, `blockingMaxCandidatesPerMention`, `blockingMaxContextKeysPerMention`, `maxKeysPerSubject`, `maxKeyBytes`, `maxInlineBlockIds`, `configVersion`, `configSha256`, `baseCommit`, `javaVersion`, `javaSpecificationVersion` and `unicodeVersion`. `CandidateRecordingSpec` proves all eight required values and the JVM facts are in both files.
- **`maxKeysPerSubject` and `maxKeyBytes` can REDUCE COVERAGE.** They are run parameters, not policy: a (subject, family, level) above them gets the coverage outcome `TOO_MANY_KEYS` or `KEY_TOO_LONG` and joins no block of that family and level, and the run continues. That is why both values are recorded.
- **JVM guard.** `blocking-key-v1` is defined by Unicode 13.0, the data of the pinned JDK 17 (BK §2). The driver records `java.version`, `java.specification.version` and the Unicode version the specification version implies (17 → 13.0), and refuses the run before any write, `UNSUPPORTED_JVM`, when `java.specification.version` is not 17. **This is a guard, not policy:** a later JVM needs a new label or an `entity-resolution-engineer` consult, which is outside 4E.
- A tracked local profile fixture with placeholder bucket names is `modules/hadoop/src/test/resources/candidate/candidate-local-profile-v1.conf` (1000, 1000, 100).

### Common job settings

| Field | Value |
|---|---|
| Input format | `PublishedLinesInputFormat` (`TextInputFormat`) over gated, hash-listed files only, through `MultipleInputs` where one job reads several kinds of file. The pre-scan refuses any upstream line above `maxRecordBytes` before submission |
| Input key, value | `LongWritable` line offset; one JSON line |
| Combiner | None in any job. Repeats must reach a reducer to be counted |
| Partitioner | `CandidateScopePartitioner`: the first 8 bytes of SHA-256 of the key's scope prefix, unsigned, modulo the reducer count. U+0000 separates key fields; no key field may hold it (INTEGRITY `KEY_RULE_VIOLATED`), and it is the smallest byte, so keys sort as their field tuples under UnsignedUtf8 and a scope is contiguous |
| Reducer input | `(key, values)` grouped by `Text` bytes, keys in byte order. No decision depends on value order: each key has one value (a second is a typed INTEGRITY failure), except J06a, whose output is a function of the set of fragments |
| Output | `MultipleOutputs` with `LazyOutputFormat` over `TextOutputFormat[NullWritable, Text]`. A named output `x` lies in `<job>/output/x/part-r-NNNNN` |
| Expected reducers | 2 by default. A run parameter. Output lines do not depend on it (C3) |
| S3 input and output prefixes | Not yet set. Local paths only |
| Compression | Map output `org.apache.hadoop.io.compress.DefaultCodec`. Final output uncompressed JSONL |
| Speculation | Off for maps and reduces |
| Run layout | `<runRoot>/snapshot=<label>/run=<runId>/<job>/output/...` for the seven jobs, with `run-manifest.json` (`candidate-run-manifest-v1`), `run-outcome.json` (`candidate-run-outcome-v1`) and, after a full success, `candidate-run-completion.json` beside them. J06b's side input lies in `CandidateCapJob/side-input/overflow-set.jsonl`, outside its output |
| Idempotency | An occupied run directory is refused. A new attempt needs a new RunId. A partial run stays in place, and nothing deletes anything |
| Counters | The nine README counters of `ScholarChainIngest` in every job, plus a closed catalog in `ScholarChainCandidate`; every catalog counter is touched with 0 in reducer setup, so a report lists exactly its catalog |
| Reducer failure | `CandidateReducer.run` records a failure of the reduce loop before cleanup, and cleanup then finishes no half-built scope, so a typed failure is never followed by a second, misleading signal of the same task |
| Test fixtures | SYNTHETIC upstream runs built in the `Candidate*` specs (`CandidateTestSupport`); no tracked real sample is read by these specs |

### J05i IdentifierAttachJob

| Field | Value |
|---|---|
| Inputs | J03 `observations` (`AttachObservationMapper`), J04 `groups` (`AttachGroupMapper`), J04 `conflicts` (`AttachConflictMapper`) |
| Map keys | Scope `X␀ns␀value`. `…␀0` the G group; `…␀1␀st␀snap␀0` a K conflict; `…␀1␀st␀snap␀1␀recordId␀0` an M conflict; `…␀1␀st␀snap␀1␀recordId␀1␀observationId` an observation. Every record sorts before the observations it covers. S conflicts are J05s's: skipped and counted `SKIPPED_CONFLICTS_S` |
| Mapper checks | Each record decodes through its core codec (`UPSTREAM_DECODE_FAILED`), names the bound identifier run and a J03/J04 producer (`UPSTREAM_SOURCE_MISMATCH`), under `exact-identifier-v1` (`UNSUPPORTED_UPSTREAM_POLICY`) |
| Reducer | `AttachReducer`, O(1) memory: the current group, K and M records and the counts of each scope. Each observation goes to `attachments` with its group ID and the IDs of the K and M conflicts whose scope holds it (checked with core `CandidateFeatures.conflictContains`). A group or conflict with no observation after it is `ORPHAN_EXACT_RECORD`; an observation count that differs from the record's `memberCount` or `observationCount` is `EXACT_COUNT_MISMATCH`; a repeated record is `DUPLICATE_UPSTREAM_RECORD`. A hot value takes linear time (R-1) |
| Outputs | `attachments` (hadoop-local `identifier-attachment-v1`: exactly `schemaVersion`, `observation`, `groupId`, `conflictIdK`, `conflictIdM`; internal) |

### J05s SubjectSummaryJob

| Field | Value |
|---|---|
| Inputs | J01 `works` (`DblpWorkSubjectMapper`), J02 `works` (`SourceWorkSubjectMapper`), J05i `attachments` (`AttachmentSubjectMapper`), J04 `conflicts`, S only (`ConflictSubjectMapper`) |
| Map keys | Scope `R␀sourceType␀snapshot␀recordId`, from each input's own SourceRef (14 A-7): the work line `…␀0`, S conflicts `…␀1␀conflictId` (from the conflict's own scalars; an oversize S conflict keeps them), attached observations `…␀2␀observationId`. `workId` is never parsed |
| Mapper checks | A work line carries exactly one SourceRef equal to (its source, the upstream snapshot, its `sourceRecordId`), the upstream RunId (`UPSTREAM_SOURCE_MISMATCH`) and a policy its role accepts that equals the run's observed label from the job key (`UNSUPPORTED_UPSTREAM_POLICY`) |
| Reducer | `SubjectReducer`. It buffers one record, at most `maxGroupBytes` (BOUND_EXCEEDED `MAX_GROUP_BYTES`). An observation or S conflict whose subject is not the work or one of its mentions, or whose source is not the record's, is `OBSERVATION_SUBJECT_NOT_IN_RECORD`; one with no work line is `ORPHAN_OBSERVATION`; two work lines of one record are `SUBJECT_ID_COLLISION`. It writes the WORK side, then one MENTION side per author in position order, built **only** through `CandidateSide.forWork` and `CandidateSide.forMention`. A WORK side carries `WV` (its `doi` and `openalex-work` values) with their J04 groups, and `C(w)` = its S conflicts and the K conflicts of its observations. A MENTION side carries its own `orcid` and `openalex-author` values, its work's `WV`, and `C(m)` = its S conflicts and the M conflicts of its observations. Every side is checked against its work (`CandidateBinding.problem`: source, subject ID, title, year, author names, position); a side bound otherwise is `SIDE_BINDING_MISMATCH` (17 risk: core cannot bind a mention ID to its source without the work). A side above `maxSummaryBytes` is BOUND_EXCEEDED `MAX_SUMMARY_BYTES` |
| Outputs | `subjects` (`candidate-side-v1`, internal) |
| Driver check | After J05s, before it is published, the driver streams every `subjects` part with `CandidateBinding.StreamCheck`: each mention side follows its work side with the work's source and context, in position order (`SIDE_BINDING_MISMATCH` otherwise). The in-run check repeats it |

**A-16 confirmed against the code:** J01 writes one `mentions` line per inline author of each published work (`DblpJobs.scala:159-166`), and J02 likewise (`SourceNormalizeJob.scala:297-300`). So `SIDES_MENTION` = J01 `mentions` lines + J02 `mentions` lines is an unconditional INTEGRITY check.

### J05-L0, J05-L1 and J05-L2 BlockKeyJob

All three always run, so the completion's job list does not depend on the data.

| Field | Value |
|---|---|
| Inputs | Every J05s side. At level i ≥ 1 also the level-(i−1) `oversize-keys` files as a side input, listed by path and SHA-256 in the job configuration (C7: listing order does not matter), re-hashed at load (`SIDE_INPUT_CHANGED`) and held as SHA-256 key hashes (32 B each) |
| Mapper | `BlockKeyMapper`. At level 0 a side reaches every family of its kind; at level i ≥ 1 a (side, family) reaches the level only when its level-(i−1) key of that family is in the side input. `BlockingPolicy.evaluate` is called only at a level the (side, family) reaches (BK §12, 16 finding 4). Membership: `(B␀family␀level␀keyText␀subjectId, side line)`, one per key. A no-block outcome: `(N␀subjectId␀family␀level, candidate-coverage-v1 line)` built by `CandidateCoverage.noBlock`; a refusal by the coverage codec (for example NO_FALLBACK_KEY outside R1/2 and W3/1) is INTEGRITY `KEY_RULE_VIOLATED`, never filtered. Also INTEGRITY, as an in-run invariant (21 finding 4): TOO_MANY_KEYS at W1, W2 or W3, and KEY_TOO_LONG with keyCount ≥ 2 at a single-key level |
| Reducer | `BlockKeyReducer`, scope (family, level, keyText), members in ascending subject ID. It buffers at most `blockingMaxBlockSize` sides within `maxBlockBytes`; reaching `maxBlockBytes` first is BOUND_EXCEEDED `MAX_BLOCK_BYTES`, never an oversize switch. Past `blockingMaxBlockSize` members the block is oversize: its member digest is streamed with `CandidateDigest.Builder`, and a membership line is written for every member as it streams. At the end of a block it writes the members' coverage lines (unless streamed), the `blocks` record (`CandidateBlock.fromMembers`, or `CandidateBlock.oversize` with `members = []` and `coverage-by-block:<cbk1>`), `block-input` (EXPANDED with at least one DBLP and one OpenAlex member), `oversize-keys` (oversize blocks, full key text kept for audit) and one `stats` line. An RX, RW or WX block cites the J04 group its members carry for the key (`EXACT_GROUP_MISMATCH` if two differ). No oversize scope is ever compared pairwise (README 2245) |
| Outputs | `blocks` (`candidate-block-v1`, consumer), `coverage` (`candidate-coverage-v1`, consumer), `block-input` (hadoop-local `candidate-block-input-v1`, internal), `oversize-keys` (hadoop-local `candidate-oversize-key-v1`, internal), `stats` (one `{"kind":"block",...}` line per block, a pure function of it) |

Dispositions: SINGLETON (1 member), EXPANDED (2 to `blockingMaxBlockSize`), OVERSIZE_REKEYED (oversize below the family's last level; every member is evaluated at the next level), OVERSIZE_UNEXPANDED (oversize at the last level, or RX, RW, WX: no pairs, never truncated or sampled).

### J06a CandidateJoinJob

| Field | Value |
|---|---|
| Before submission | The exact Σ_b \|D_b\|·\|O_b\| over the `block-input` blocks (from `stats`, exact Long arithmetic) must not exceed `maxPairsTotal` (BOUND_EXCEEDED `MAX_PAIRS_TOTAL`), and the projection must fit the remaining `maxWorkDirBytes` (BOUND_EXCEEDED `WORK_DIR_PROJECTION`): 2 × Σ_b(\|O_b\|·bytes(D_b) + \|D_b\|·bytes(O_b) + \|D_b\|·\|O_b\|·256) + P × 4 × `maxCandidateLineBytes` + P × `maxLinkLineBytes` × 3, with P = Σ_b \|D_b\|·\|O_b\| (14 A-12). 256 B is the per-fragment overhead constant `CandidateBounds.FragmentOverheadBytes` |
| Mapper | `PairMapper`: for each `block-input` line it streams the D×O pairs (no list of pairs), counts the exclusions explicitly (`EXCLUDED_SELF_PAIR`, `EXCLUDED_SAME_WORK`, `EXCLUDED_SAME_RECORD`; P1 makes them impossible, and they stay explicit) and the within-source pairs arithmetically (`WITHIN_SOURCE_PAIRS_NOT_EMITTED`, never emitted, P1), and emits each kept pair twice, directed: `(P␀a␀b, fragment)` and `(P␀b␀a, fragment)`. More than `maxPairsPerTask` pairs in one task is BOUND_EXCEEDED `MAX_PAIRS_PER_TASK` |
| Reducer | `PairReducer`, partitioned on `a`. Per pair it keeps the first fragment's two parsed sides and compares every later fragment's two parsed sides with them by exact equality of the parsed JSON trees (`MEMBER_SUMMARY_MISMATCH` otherwise): the same keys in the same order, strings equal code unit by code unit, numbers equal as their exact written text, `null`, booleans and arrays element by element in order. Whitespace between tokens is not compared, and reordered keys or a number written differently (`1` against `1.0`) count as different sides. This fails closed. Every side is written once by J05s through `CandidateSide.write` and copied into `block-input` as parsed values, so honest fragments of one pair are equal; a difference means a changed internal file. This is not a streamed hash (a deviation from 12 §5.2): every later fragment is parsed in full, and only the first fragment's sides are held; it holds only block IDs, at most the derived bound max(1, context cap) + 3 × `maxKeysPerSubject` + 3 (more, or a repeated block, is `FRAGMENT_BOUND_EXCEEDED`). Where a < b under UnsignedUtf8 it builds the candidate once, through `MatchCandidate.fromSides` (features, `exactGroupIds`, `exactConflictIds`, `mc1` from core). Above `maxInlineBlockIds` blocks the candidate takes the pointer form (`blocks-by-candidate:<mc1>`) and its links go to `links-staged`, each carrying the candidate's `leftId` (14 A-1). A candidate line above `maxCandidateLineBytes` is BOUND_EXCEEDED `CANDIDATE_LINE_TOO_LARGE`, and a staged link line above `maxLinkLineBytes` is BOUND_EXCEEDED `LINK_LINE_TOO_LARGE`: never a shortened line. Each subject's distinct partners go to `fanout` (works too) |
| Outputs | `candidates-staged` (`match-candidate-v1`), `links-staged` (hadoop-local `candidate-staged-link-v1`), `fanout` (hadoop-local `candidate-fanout-v1`), `stats` (one `{"kind":"candidate",...}` line per staged candidate). All internal |

### J06b CandidateCapJob

| Field | Value |
|---|---|
| Before submission | The driver selects the overflow set from `fanout`: MENTION subjects with partners above `blockingMaxCandidatesPerMention`. More than `maxOverflowSubjects` is BOUND_EXCEEDED `MAX_OVERFLOW_SUBJECTS`. It writes the set, sorted by subject ID, as the side input `overflow-set.jsonl` (hadoop-local `candidate-overflow-subject-v1`), at most `maxSideInputBytes`, and lists its hash in the job configuration and the job completion |
| Mappers | `CapCandidateMapper`: the full staged line under its left subject, `(S␀left␀1␀candidateId␀0)`, and a marker under its right subject, `(S␀right␀2␀candidateId, leftId)`. `CapLinkMapper`: each staged link under its candidate's left subject, `(S␀left␀1␀candidateId␀1␀blockId)`, so a candidate's links arrive right after it. `CapSubjectMapper`: one marker per J05s side, `(S␀subjectId␀0, {subjectKind, source})` |
| Reducer | `CapReducer`, per subject, with the overflow set loaded (re-hashed, `SIDE_INPUT_CHANGED`). An overflowing mention gets one `candidate-overflow-v1` record (`CandidateOverflow.of`: `distinctCandidates` = its fanout = `withheldPairs`); its staged candidates must equal its fanout (`FANOUT_MISMATCH`). A candidate is decoded, checked with `MatchCandidate.formProblems` and the run's `maxInlineBlockIds` (`CANDIDATE_FORM_MISMATCH`), and **kept only when neither side overflows**; it is written from the left scope, byte for byte as staged. Its links are published exactly when it is kept, otherwise counted `WITHHELD_LINK`; every pointer-form candidate must have exactly `blockCount` links whose digest equals `blockDigest`, and a link with no pointer-form candidate before it is `LINK_MISMATCH`. **Each withheld candidate is counted once**, as `WITHHELD_PAIR`, from its left scope, so a pair whose two mentions both overflow is not counted twice. A candidate, link or marker of a subject with no J05s side is `ORPHAN_CANDIDATE`. Every subject counts once: `SUBJECTS_WITH_CANDIDATE`, or `RECORDS_WITHOUT_CANDIDATE_<REASON>_<KIND>` with reason `NO_CROSS_SOURCE_PARTNER`, `OVER_CAP` or `ALL_PARTNERS_WITHHELD`; `PARTNERS_WITH_WITHHELD` counts the subjects below the cap that lost at least one candidate. Memory is O(1) per subject beyond the overflow map |
| Outputs | `candidates` (`match-candidate-v1`, consumer), `links` (`candidate-block-link-v1`, consumer), `overflow` (`candidate-overflow-v1`, consumer), `stats` |

**P2 coverage report.** `run-outcome.json` carries `coverageReport`: staged, kept and withheld candidates, staged, published and withheld links, overflow subjects, partners with withheld candidates, subjects, subjects with a candidate, and `recordsWithoutCandidate` by reason and kind. The same counts are J06b counters.

### Failure model

INTEGRITY is typed and FAILED, before anything is published, and takes precedence over a bound signal of the same job (`CandidateFailureClassifier`). The closed catalog (`CandidateIntegrityReason`): reused from 4D, `UPSTREAM_DECODE_FAILED`, `UPSTREAM_SOURCE_MISMATCH`, `UNSUPPORTED_UPSTREAM_POLICY`, `SCHEMA_FAILURE`; from 12 §5.4, `SIDE_INPUT_CHANGED`, `ORPHAN_EXACT_RECORD`, `EXACT_COUNT_MISMATCH`, `ORPHAN_OBSERVATION`, `OBSERVATION_SUBJECT_NOT_IN_RECORD`, `MEMBER_SUMMARY_MISMATCH`, `SUBJECT_ID_COLLISION`, `CANDIDATE_ID_COLLISION`; hadoop-local, `DUPLICATE_UPSTREAM_RECORD`, `SIDE_BINDING_MISMATCH`, `EXACT_GROUP_MISMATCH`, `KEY_RULE_VIOLATED`, `FRAGMENT_BOUND_EXCEEDED`, `CANDIDATE_FORM_MISMATCH`, `LINK_MISMATCH`, `ORPHAN_CANDIDATE`, `FANOUT_MISMATCH` and `INVARIANT_MISMATCH` (a driver invariant); and, raised under `blocking-key-v2` only (Phase 5A), `VENUE_JOIN_FAILED`, `ASSOCIATION_NOT_IN_RECORD` and `DBLP_INSTITUTION_PRESENT`. `UPSTREAM_CHANGED` is the FAILED reason of an upstream that changed during the run. A decode or label problem found by the DBLP label pre-scan is not FAILED: it is REFUSED `UPSTREAM_REFUSED` before any write, with the INTEGRITY reason in the detail.

**Rejects.** There is no per-record reject in this run. Upstream records come from verified, committed runs, so a malformed one is an INTEGRITY failure, never a dropped line; the only per-record outcomes are the coverage outcomes. `candidate-run-completion-v1` records `rejects = 0` and the gate requires it. This is a deviation from the `candidate-reject-v1` named in 12 §5.4: no reject path exists that it could carry.

### Limits: explicit outcomes, never truncation

| Limit | Source | Design value | When exceeded |
|---|---|---|---|
| `blockingMaxBlockSize` | Configuration | none | The key is oversize: re-keyed at the next level, or OVERSIZE_UNEXPANDED. Recorded in the block, coverage and `OVERSIZE_BLOCK` |
| `blockingMaxContextKeysPerMention` | Configuration | none | No R1C keys; coverage `CONTEXT_KEY_OVERFLOW` |
| `blockingMaxCandidatesPerMention` | Configuration | none | P2: an overflow record, and every candidate touching the mention, with its links, is withheld |
| `maxKeysPerSubject`, `maxKeyBytes` | Run parameter | 64, 4,096 | Coverage `TOO_MANY_KEYS` or `KEY_TOO_LONG` for that (subject, family, level): **reduces coverage**, recorded |
| `maxInlineBlockIds` | Run parameter | 32 | The pointer form. Nothing is lost |
| `maxOversizeKeys`, `maxSideInputBytes` | Run parameter | 10,000 per level, 64 MiB | BOUND_EXCEEDED `MAX_OVERSIZE_KEYS` / `MAX_SIDE_INPUT_BYTES` before the next job |
| `maxOverflowSubjects` | Run parameter | 10,000 | BOUND_EXCEEDED `MAX_OVERFLOW_SUBJECTS` before J06b |
| `maxPairsTotal`, the projection | Run parameter | 5,000 | BOUND_EXCEEDED `MAX_PAIRS_TOTAL` / `WORK_DIR_PROJECTION` before J06a |
| `maxGroupBytes`, `maxSummaryBytes`, `maxBlockBytes` | Run parameter | 64 MiB, 256 KiB, 64 MiB | BOUND_EXCEEDED `MAX_GROUP_BYTES` / `MAX_SUMMARY_BYTES` / `MAX_BLOCK_BYTES`, nothing published |
| `maxCandidateLineBytes`, `maxLinkLineBytes` | Run parameter | 8,192, 1,024 | BOUND_EXCEEDED `CANDIDATE_LINE_TOO_LARGE` / `LINK_LINE_TOO_LARGE` (14 A-6, A-12, A-18), never a shortened line |
| `maxPairsPerTask` | Run parameter | 5,000 | BOUND_EXCEEDED `MAX_PAIRS_PER_TASK` |
| `maxInputBytes`, `maxInputRecords`, `maxRecordBytes` | Run parameter | 64 MiB, 2,000,000, 8 MiB | REFUSED before any write |
| `maxWorkDirBytes` | Run parameter | 256 MiB | BOUND_EXCEEDED (polled watchdog, a sample after each job, final sample plus outcome bytes, last sample) |
| `deadline`, `killGrace`, watchdog | Run parameter | 180 s per job, 10 s, 250 ms | TIMED_OUT or TIMED_OUT_KILL_UNCONFIRMED |
| Harness process limit | `LocalCandidateRunner` | 1,500 s | Harness exit 7 or 8. 7 × 180 s = 1,260 s exceeds the 600 s of the other harnesses |

**Measured (A-18).** The largest staged link line measured on the SYNTHETIC `Candidate*` fixtures is 668 bytes, under the 1,024 B design value. It grows with the snapshot labels, record IDs and RunId it carries; a line above the limit is the explicit BOUND_EXCEEDED above. The largest candidate line measured there is 2,554 bytes, under 8,192.

### Counters

At most 64 user counters per job, from code constants, at most 64 characters each. `CandidateCounterBudgetSpec` measured, on its broad run, exactly the catalog of each job: J05i 18, J05s 16, J05-L0/L1/L2 46 each, J06a 19, J06b 23.

| Job | Counters (group `ScholarChainCandidate`, plus the nine `ScholarChainIngest` README counters `INPUT`, `ACCEPTED`, `REJECTED`, `DUPLICATE`, `CONFLICT`, `OVERSIZE_BLOCK`, `EMITTED_PAIR`, `MISSING_KEY`, `SCHEMA_FAILURE`) |
|---|---|
| J05i | `INPUT_OBSERVATIONS`, `INPUT_GROUPS`, `INPUT_CONFLICTS_K`, `INPUT_CONFLICTS_M`, `SKIPPED_CONFLICTS_S`, `ATTACHED_GROUP`, `ATTACHED_CONFLICT_K`, `ATTACHED_CONFLICT_M`, `SINGLE_SUBJECT_VALUES`. `INPUT` = lines read; `ACCEPTED` = observations attached |
| J05s | `INPUT_DBLP_WORKS`, `INPUT_SOURCE_WORKS`, `INPUT_ATTACHED`, `INPUT_CONFLICTS_S`, `SIDES_WORK`, `SIDES_MENTION`, `ATTACHED_CONFLICT_S`. `INPUT` = lines read; `ACCEPTED` = records summarized |
| J05-Li | `KEYS_<F>` ×7; `NOBLOCK_<OUTCOME>_<F>` ×23 (`NO_KEY` ×7, `KEY_TOO_LONG` ×7, `TOO_MANY_KEYS` ×6 all but R1, `NO_FALLBACK_KEY` for R1 and W3, `CONTEXT_KEY_OVERFLOW` for R1; derived from the BK §11 table, 14 A-4 and A-15); `BLOCKS_<DISPOSITION>` ×4; `PARENT_MEMBERSHIPS_IN`, `PARENTS_WITH_KEYS`, `SUBJECTS_IN`. `INPUT` = `ACCEPTED` = sides read; `MISSING_KEY` = NO_KEY lines; `OVERSIZE_BLOCK` = oversize blocks |
| J06a | `PAIR_FRAGMENTS`, `WITHIN_SOURCE_PAIRS_NOT_EMITTED`, `EXCLUDED_SELF_PAIR`, `EXCLUDED_SAME_WORK`, `EXCLUDED_SAME_RECORD`, `CANDIDATES_MENTION`, `CANDIDATES_WORK`, `FANOUT_SUBJECTS`, `POINTER_FORM_CANDIDATES`, `STAGED_LINKS`. `INPUT` = `ACCEPTED` = `block-input` lines read: the mapper increments both once per line it parses, and a line that does not parse is an INTEGRITY failure, never a reject. The driver invariant "J06a `INPUT` = `block-input` lines" covers `INPUT`; no driver invariant names `ACCEPTED`. `EMITTED_PAIR` = staged candidates; `DUPLICATE` = extra fragments of one pair |
| J06b | `SUBJECTS_IN`, `KEPT`, `WITHHELD_PAIR`, `WITHHELD_LINK`, `PUBLISHED_LINKS`, `CANDIDATE_OVERFLOW`, `SUBJECTS_WITH_CANDIDATE`, `PARTNERS_WITH_WITHHELD`, `RECORDS_WITHOUT_CANDIDATE_<REASON>_<KIND>` ×6. `INPUT` = staged candidates + staged links + J05s sides read; `EMITTED_PAIR` = `KEPT`; **`ACCEPTED` is always 0**: J06b reads no record it could accept or reject (every input line is either used or an INTEGRITY failure), and what it keeps is counted as `KEPT` and `EMITTED_PAIR`, never as `ACCEPTED`. No driver invariant reads J06b `ACCEPTED`; its value 0 holds by construction, because no J06b code path increments it. Do not read it as `KEPT` |

In every job, a README counter that the rows above do not define is touched with 0 and never incremented, so it is always 0: J05i and J05s `REJECTED`, `DUPLICATE`, `CONFLICT`, `OVERSIZE_BLOCK`, `EMITTED_PAIR`, `MISSING_KEY`; J05-Li `REJECTED`, `DUPLICATE`, `CONFLICT`, `EMITTED_PAIR`; J06a `REJECTED`, `CONFLICT`, `OVERSIZE_BLOCK`, `MISSING_KEY`; J06b `ACCEPTED`, `REJECTED`, `DUPLICATE`, `CONFLICT`, `OVERSIZE_BLOCK`, `MISSING_KEY`. `SCHEMA_FAILURE` is 0 in every job, and the driver checks it for every job.

Membership counts per family and disposition, the largest block per level (README 1172) and the pair arithmetic come from `stats`, not from counters.

### Driver invariants

Each is checked before its job is published (`CandidateInvariants`), and a failure is FAILED `INVARIANT_MISMATCH`:
- **J05i:** `ACCEPTED` = the identifier completion's `observations` = `INPUT_OBSERVATIONS` = `attachments` lines; `INPUT_GROUPS` = its `groups`; `INPUT_CONFLICTS_K` + `INPUT_CONFLICTS_M` + `SKIPPED_CONFLICTS_S` = its `conflicts`; `INPUT` = observations + groups + conflicts; `SCHEMA_FAILURE` = 0; `EMITTED_PAIR` = 0.
- **J05s:** `INPUT_ATTACHED` = J05i `ACCEPTED`; `INPUT_CONFLICTS_S` = J05i `SKIPPED_CONFLICTS_S`; `INPUT_DBLP_WORKS` and `INPUT_SOURCE_WORKS` = the pre-scanned works lines; `SIDES_WORK` = the work lines = `ACCEPTED`; `SIDES_MENTION` = J01 `mentions` lines + J02 `mentions` lines (A-16); `subjects` lines = `SIDES_WORK` + `SIDES_MENTION`; `INPUT` = works + attached + conflicts; `SCHEMA_FAILURE` = 0; `EMITTED_PAIR` = 0; and the binding stream.
- **J05-Li:** `SUBJECTS_IN` = every side; Σ `KEYS_<F>` = Σ block members; `coverage` lines = memberships + Σ `NOBLOCK`; `blocks` lines = Σ `BLOCKS_<D>` = `stats` lines; `OVERSIZE_BLOCK` = `oversize-keys` lines = the oversize blocks; `MISSING_KEY` = Σ `NOBLOCK_NO_KEY`; no TOO_MANY_KEYS at W1, W2 or W3 (21 finding 4); `SCHEMA_FAILURE` = 0; `EMITTED_PAIR` = 0. At level 0: `PARENTS_WITH_KEYS` + Σ `NOBLOCK` = works × 4 + mentions × 3, and `PARENT_MEMBERSHIPS_IN` = 0. At level i ≥ 1: `PARENT_MEMBERSHIPS_IN` = the members of OVERSIZE_REKEYED blocks at level i−1 = `PARENTS_WITH_KEYS` + Σ `NOBLOCK`, and no NO_KEY.
- **J06a:** `INPUT` = `block-input` lines; `PAIR_FRAGMENTS` = 2 × (Σ \|D_b\|·\|O_b\| − EXCLUDED); `EMITTED_PAIR` + `DUPLICATE` = `PAIR_FRAGMENTS` / 2; staged lines = `EMITTED_PAIR` = `CANDIDATES_MENTION` + `CANDIDATES_WORK`; Σ fanout = 2 × `EMITTED_PAIR`; `fanout` lines = `FANOUT_SUBJECTS`; `links-staged` lines = `STAGED_LINKS`; `WITHIN_SOURCE_PAIRS_NOT_EMITTED` = Σ within-source pairs of the `block-input` blocks; `SCHEMA_FAILURE` = 0.
- **J06b:** `KEPT` + `WITHHELD_PAIR` = J06a `EMITTED_PAIR`; `KEPT` = `candidates` lines = `EMITTED_PAIR`; `PUBLISHED_LINKS` = `links` lines; `links` lines + `WITHHELD_LINK` = `links-staged` lines (A-1); `CANDIDATE_OVERFLOW` = the overflow set = `overflow` lines; `SUBJECTS_IN` = every side = `SUBJECTS_WITH_CANDIDATE` + Σ `RECORDS_WITHOUT_CANDIDATE`; `INPUT` = staged candidates + staged links + sides; `SCHEMA_FAILURE` = 0.

`run-outcome.json` also reports `withinSourcePairsNotEmitted`, over every EXPANDED block of every level, from `stats`.

### Completion, gates and guarantees

**Names.** `candidate-run-completion.json`, staged as `_candidate-run-completion.json.tmp` and withdrawn to `_candidate-run-completion.json.revoked`; `run-manifest.json` (`candidate-run-manifest-v1`) and `run-outcome.json` (`candidate-run-outcome-v1`, with `candidatePublished`, `candidateRunCompletion`, `evidenceClass`, `failureReason`, `boundKind`, both labels, `recorded`, `largestBlockPerLevel`, `maxCandidateLineBytes`, `maxStagedLinkLineBytes`, `withinSourcePairsNotEmitted` and `coverageReport`). The names differ from the other protocols', so no gate takes another protocol's run.

**`candidate-run-completion-v1`, read strictly.** Exactly `schemaVersion`, `runId`, `snapshot`, `jobs` (exactly the seven, in run order, each with `completionSha256`), `upstreams` (exactly the three roles sorted by role, each with exactly `role`, `runId`, `snapshot`, `runDir`, `runCompletionSha256`, `jobCompletionSha256s` (J01; J02; J03 then J04), `runOutcomeSha256`, `policyVersion` and `evidenceClass`), `recorded`, `blockingPolicyVersion`, `featureSetVersion`, `blocks`, `coverage`, `candidates`, `links`, `overflow`, `rejects = 0` and `identifierRejectedRecords = 0`. One invalid member refuses the record. Neither signed nor authenticated.

**Finalization.** The accepted protocol, re-implemented on the reused primitives: J06b published, the last upstream check, stage, stop the watchdog and take the final sample (a breach is BOUND_EXCEEDED, `STAGED_NOT_COMMITTED`), render the success outcome until its length is stable and refuse a commit the outcome bytes would push past `maxWorkDirBytes`, **commit point** (rename of the staged name to the final name), the in-run check, the driver's last sample, and the counted outcome text. Every unsuccessful path after the run directory exists ends in `settle`: withdraw this run's commit and report `REVOKED` only when the final name is gone and the in-run check refuses (otherwise `REVOCATION_FAILED`, with `candidatePublished = true`), or, with no commit of this run, report a foreign final completion with the in-run check's answer.

**Rules of both gates** (`CandidateGate`): the completion exists at its final name and reads strictly; it names this run and snapshot; `openJob` passes for each of the seven jobs and each digest is the hash of the same text; the chain: each job's inputs are exactly the files its predecessors list, J06b's side input included with the hash of the file at its name; each upstream, opened again through its own gate with the recorded directory, RunId and snapshot, is accepted (`UPSTREAM_REFUSED`) with the recorded hashes and evidence class (`UPSTREAM_MISMATCH`), the identifier run still has `rejectedRecords = 0` and names exactly the recorded DBLP and source runs, with the recorded policy labels; the LF counts of `blocks`, `coverage`, `candidates`, `links` and `overflow`, from bytes whose hash equals the listed one, equal the completion's counts (`COMPLETION_MISMATCH`); and **every published candidate decodes and meets `MatchCandidate.formProblems` with the run's recorded `maxInlineBlockIds`** (21 finding 3; `MatchCandidate.read` does not apply the form rule). An IOException is `READ_FAILED`.

**The in-run check** (private, `CandidateGate.openCandidateInRun`, used only by the driver before the outcome exists) adds the streaming merges of 14 A-5 and A-1, each with O(1) state per part file: per level part, every block's membership lines precede it in `coverage`, their count equals `memberCount`, their streamed digest equals `memberDigest` and, inline, they are the block's members; the `block-input` lines are exactly that part's EXPANDED mixed-source blocks, in order, with their members; only no-block lines follow the last block. Per J06b part, every link names the pointer-form candidate before it, every pointer-form candidate has exactly `blockCount` links whose digest equals `blockDigest`, an inline candidate has none; overflow records decode. The J05s binding stream is checked again.

**`CandidateGate.openCandidate(fs, runDir, runId, snapshot)`** is the one call a downstream reader may make (in the new file `CandidatePublication.scala`; `PublicationGate`'s private helpers stay untouched). It applies the rules of both gates and requires `run-outcome.json` to read strictly as `candidate-run-outcome-v1` for this run and snapshot with `outcome = SUCCEEDED`, `exitCode = 0`, `candidateRunCompletion = COMMITTED` and `candidatePublished = true`. It does not repeat the merges: it binds the published bytes to the content the in-run check verified. It exposes only the consumer outputs (`blocks` and `coverage` of J05-L0 to L2; `candidates`, `links` and `overflow` of J06b); the staged and internal outputs, where withheld candidates remain, are never exposed. `PublicationGate.open` refuses the seven job names as `CANDIDATE_GATE_REQUIRED`.

**Fail closed on upstreams.** The public gate opens every upstream again at each read: an upstream later withdrawn, changed, moved or deleted makes `openCandidate` refuse for good (by design).

**Guarantees, re-proved, not inherited** (`CandidateFinalizationSpec`, `CandidateUpstreamSpec`, `CandidateGateSpec`, `CandidateSeamSpec`): C-G1 success and exact accounting; C-G2 refusals write nothing; C-G3 an in-run check refusal after the commit revokes; C-G5 no commit means the gate refuses and the staged file stays; C-G12 an upstream withdrawn during the run is FAILED `UPSTREAM_CHANGED` with no commit; C-G13 an upstream withdrawn after a success makes the public gate refuse. The 4D guarantees I-G4, I-G6 to I-G10 and I-G14 to I-G17 rest on the same primitives and the same settle code shape; they are not separately re-proved for this run in step 5 (step 6 adversarial tests carry them). G11 and RR12 are carried: a crash or fatal error after the commit leaves it committed, and the concurrent-reader window exists; the public gate's outcome rule narrows it.

### Determinism

`CandidateDeterminismSpec`, on SYNTHETIC upstreams with the oversize ladder, an overflowing cap and the pointer form in play: C1 the same upstreams and RunId give byte-identical part files, job completions and completion; C2 any split size gives byte-identical part files; C3 reducer counts 1, 2 and 4 give the same multiset of lines in every output; C4 another RunId gives the same output once masked; C5 the upstreams given in any order give byte-identical output; C6 upstream runs laid out by other reducer counts (same upstream RunIds) give the same lines; C7 the listing order of a side input does not matter. No record output holds a path or clock value.

### Running locally

```text
./docs/agent-runs/phase-04/phase-4b1/tools/offline-sbt.sh "export hadoop/Test/fullClasspath"
java -cp <that class path> scholarchain.hadoop.LocalCandidateRunner \
  --dblp-run-dir <committed DBLP run dir> --dblp-run-id <id> --dblp-snapshot <label> \
  --source-run-dir <committed source run dir> --source-run-id <id> --source-snapshot <label> \
  --identifier-run-dir <committed identifier run dir> --identifier-run-id <id> --identifier-snapshot <label> \
  --snapshot <label> --config <Hadoop configuration file> --base-commit <sha> --tree-statement <text> \
  --run-root <dir under modules/hadoop/target> --log-dir <dir under modules/hadoop/target>
```

All three upstreams, `--snapshot`, `--config`, `--base-commit` and `--tree-statement` are required and have no default. `--process-limit-seconds` defaults to 1,500. There is no evidence-class argument and no blocking-value argument: the blocking values come only from the configuration file. The child injects only `SCHOLARCHAIN_*` variables into the one configuration load and prints none of them. `LocalCandidateRunner` is on the Test classpath and reuses `LocalRunSupervisor` unchanged; the other runners are unchanged.

### Losses and gaps

- **G-4E-1, partial requirement gap** (verbatim, 12 §7): "venue and affiliation are named blocking inputs, and blocking-key-v1 emits neither. No cross-source value exists today. Venue IDs are scoped by source (StableIds.scala:21-22), and OpenAlex venueId is None (JOBS.md:465). DBLP inproceedings carry no affiliation (assumed, not verified; G1). Source is the pair-scope filter (P1), not a key component. A later label, blocking-key-v2, adds these inputs once a cross-source venue or affiliation normalization exists."
- Only published upstream records are subjects: rejected or conflicted J01 records and conflicted J02 bundles are not visible, and an identifier run with any rejected record cannot feed a candidate run (P4).
- `maxKeysPerSubject` and `maxKeyBytes` reduce coverage (`TOO_MANY_KEYS`, `KEY_TOO_LONG`); `blockingMaxContextKeysPerMention` removes all R1C keys of a mention above it; OVERSIZE_UNEXPANDED blocks form no pairs; the cap withholds candidates (P2). Each is an explicit, counted outcome.
- Name order (R-6), homonym suffixes, citation context and arXiv/Semantic Scholar identifiers are not used. G1 and G2 stay open.
- **Real evidence.** The `Candidate*` specs are SYNTHETIC. Nothing here establishes scale, skew, blocking recall, reduction ratio or linkage quality.

### Risks (12 §7, 14 A-6, A-13)

- **R-1.** A hot value in J05i or a hot key in J05-L0 reaches one reducer: memory stays constant, time grows linearly (RR14).
- **R-2.** Directed fragments double the J06a shuffle.
- **R-3.** The candidate gate reopens three upstream protocols on every read; its refusal is permanent if an upstream disappears (RR17), and the re-hashing costs follow (RR13).
- **R-4.** No per-work cap: a work's fan-out is bounded by the families, `maxKeysPerSubject`, `blockingMaxBlockSize` and `maxPairsTotal`.
- **R-5.** Block membership depends on the input set; the `mc1` ID does not, but `blockIds` do.
- **R-6.** Ambiguous name order is not handled in v1.
- **R-7.** Folding depends on the JDK's Unicode tables; the JVM guard refuses any specification version but 17.
- **R-8.** `cbk1` and `mc1` are not reserved prefixes (RR5).
- **R-9.** `HadoopConfig` and `MatchingConfig` changed shape in core (D4); a v1 file without the new field no longer loads for Hadoop. `CANDIDATE_GATE_REQUIRED` is a new `PublicationRefusal` case; no existing test lists every case.
- **R-10.** An identifier run with any `TOO_MANY_OBSERVATIONS` reject cannot feed a candidate run (P4).
- **R-11.** One coverage line per subject × family × level reached and one SINGLETON block per singleton key: both grow linearly; the projection does not count them, the watchdog does.
- **R-12.** A team so large that a side passes `maxSummaryBytes` makes the run BOUND_EXCEEDED.
- **R-13.** A subject in more than about 38 exact groups and conflicts makes a candidate line pass `maxCandidateLineBytes` and fails the run BOUND_EXCEEDED `CANDIDATE_LINE_TOO_LARGE`; `exactGroupIds` and `exactConflictIds` stay inline (14 A-6).
- **R-14 = RR-4E-1, residual risk (14 A-13): construction instead of resolution.** Candidate `blockIds` and `exactGroupIds` are not re-resolved at rest against the full `blocks` and J04 sets. Their correctness rests on the hash-chained `block-input` lines and J05i attachments, the per-part merges of the in-run check, and tests. The same holds for a published link's `family` and `level`: they come from the J06a fragment and are not checked against the link's `blockId`, neither by the `candidate-block-link-v1` record nor by the in-run merge, which checks the link's `candidateId`, count, block digest and blocking label (5A-HE-3), but not its `family` and `level` against its `blockId`. A later bounded-memory join that resolves these IDs could retire it.
- **Carried.** G1, G2, G11, and RR1 to RR18; F7 and F8 were closed in 4F, and F5, R1 and R3 in 4C-HE-1. The `scholarchain.candidate.*` run-parameter keys are not D4 keys except the three `blocking.*` ones (as RR9).

### `blocking-key-v2` (Phase 5A, work order 5A-HE-1)

Work order `docs/agent-runs/phase-05/phase-5a/40-hadoop-blocking-key-v2-order.txt`, items H1 to H7 of `modules/entity-resolution/policy/blocking-key-v2.md` §16 (BK2), with `candidate-features-v2.md` (CF2). Both policies are **ACCEPTED by human order `phase-5a/68`** and frozen (SHA-256 `a742dfcbe525f81a…428a` and `38ff0bb993788d71…7fd8`; full hashes in record `phase-5a/72`): a `blocking-key-v2` run made before that acceptance or from an uncommitted tree is not accepted evidence (BK2 Status). Keys, features and the side codecs come from `modules/core` (`BlockingPolicy`, `CandidateFeatures`, `CandidateSides`, consumed from the `core` build only, never `core212`); this module changes no key or feature semantics. **Candidate generation only; not identity, not a match.** A shared `WV` or `RA` key, `venue.nameEqual = 1` or `affiliation.institutionInter > 0` is never identity evidence, and venue or affiliation disagreement or absence is never negative evidence (BK2 §13).

**H1, the label parameter.** `CandidateRunParams.blockingPolicyVersion` (runner flag `--blocking-policy`) is `blocking-key-v1` by default, so every committed reproduction command keeps its meaning, or `blocking-key-v2`. Anything else (another label, surrounding space, another case, empty, null) is REFUSED `INVALID_PARAMETER` before any write. `CandidateLabel` (`CandidateLabels.scala`) derives everything else from the one label: the feature label of its pair (`candidate-features-v1` or `-v2`), the OpenAlex pin (`openalex-slice-v1` for `blocking-key-v1`, explicitly; otherwise the `openalex-slice` entry of `BlockingPolicy.bindingFor`, and a label whose binding lacks it is refused), the side codec, and the families per kind from core `BlockingFamily.forKind(label, kind)`, whose None is a refusal and never "no families". The label reaches tasks as the job key `scholarchain.candidate.blocking.policy.version`; every mapper and reducer reads it from there. The label pair is recorded in the manifest (with `policyBindings` from `BlockingPolicy.bindingFor` and `CandidateFeatures.bindingFor`, and the side schema of the label in `internalSchemas`), the outcome and `candidate-run-completion-v1`; an outcome never records a feature label the run did not bind: a run refused for an unsupported label writes no outcome (the outcome writer's null `featureSetVersion` branch is defensive and unreachable, record `phase-5a/65`). The strict completion reading now requires the two labels to be one allowed pair (`CandidateFeatures.isLabelPair`), never a mixed pair, and every upstream's policy to be one its role accepts under that blocking label.

**H2, the per-label OpenAlex pin (BK2 §10, PC-23).** `blocking-key-v1` accepts `openalex-slice-v1` only, unchanged; `blocking-key-v2` accepts `openalex-slice-v2` only (`BlockingPolicy.bindingFor`, key `openalex-slice`). Any other combination is REFUSED `UPSTREAM_SET_INCONSISTENT` before any write, by the existing binding check of the identifier run's recorded upstream labels. `CandidateOpenAlexPinSpec` keeps its v1 cases and adds: a v2 chain on `openalex-slice-v2` succeeds; a v2 run on an `openalex-slice-v1` chain is refused with nothing written; a v1 run on an `openalex-slice-v2` chain is still refused.

**H3, what J05s reads under v2 (BK2 §§4, 5.1, 6.1).** Under `blocking-key-v1` nothing changes: the pre-scan, the job inputs and every job read exactly the Phase 4E files. Under `blocking-key-v2` the pre-scan also hashes and counts the J01 `venues`, the J02 `venues` and the J02 `associations` (through the same gates and hash binding; they count toward `maxInputBytes` and `maxInputRecords`), and J05s lists them in its job-completion inputs as `DBLP_EXTRACT/DblpExtractJob/venues/…`, `SOURCE_NORMALIZE/SourceNormalizeJob/venues/…` and `SOURCE_NORMALIZE/SourceNormalizeJob/associations/…`; the gates check that chain.

| J05s, `blocking-key-v2` only | Contract |
|---|---|
| Venue side input | Before J05s the driver checks that the listed venue files total at most `maxSideInputBytes` (BOUND_EXCEEDED `MAX_SIDE_INPUT_BYTES`). Each file is listed with its role, path and SHA-256 (`scholarchain.candidate.venue.input.*`). `SubjectReducer` re-hashes each at setup (`SIDE_INPUT_CHANGED`), decodes every line as `venue-v1` (`UPSTREAM_DECODE_FAILED`), checks its provenance names its own upstream run and producer (`UPSTREAM_SOURCE_MISMATCH`) under the role's label (`UNSUPPORTED_UPSTREAM_POLICY`), and holds one map `venueId → normalizedName` per role. A `venueId` with two distinct `normalizedName` values is INTEGRITY `VENUE_JOIN_FAILED`; repeats with one name (the counted `VENUE_NAME_VARIANT` and `VENUE_VARIANT` cases) are legal. Listed venue inputs in a v1 run are INTEGRITY `UNSUPPORTED_UPSTREAM_POLICY` |
| The venue join (`CandidateVenueJoin`) | `VN(w)` is the `normalizedName` of the venue of the work's **own** bound run whose `venueId` equals `w.venueId`, copied unchanged (consult 5A-ER-C2 condition), and None when `w.venueId` is None. A present `venueId` with no venue record of its own run is INTEGRITY `VENUE_JOIN_FAILED`. `venueId` is a join key inside one run only, never compared across sources and never a key component; the `S` ID, `venueType` and `recordType` are never read |
| `AssociationSubjectMapper` | Input: J02 `associations`. Each line decodes as `source-association-v1` (`UPSTREAM_DECODE_FAILED`), names the bound OpenAlex run and J02 as producer (`UPSTREAM_SOURCE_MISMATCH`) under the run's OpenAlex pin (`UNSUPPORTED_UPSTREAM_POLICY`), and carries exactly one SourceRef of the bound OpenAlex snapshot (`UPSTREAM_SOURCE_MISMATCH`). Output: a `MENTION_INSTITUTION` association as `(R␀OPENALEX␀snap␀recordId␀3␀associationId, line)`, after the record's work line, S conflicts and observations; any other kind is counted `SKIPPED_ASSOCIATIONS` and never emitted. Never wired under v1, and refuses to run under v1 |
| The institution join (`CandidateInstitutionJoin`) | `IA(m)`: every `MENTION_INSTITUTION` association of the record whose `fromId` is `m`, by `CandidateSideInstitution.fromAssociationToId`; a `toId` of any form other than `openalex:I<digits>` enters no key and is counted `UNKEYED_INSTITUTIONS`. An association whose `fromId` is no mention of the record its `provenance.sources[0]` names, or whose record has no published work line, is INTEGRITY `ASSOCIATION_NOT_IN_RECORD` (consult 5A-ER-C2 OQ-V2-3: this module fails the run). **DBLP-side rule (BK2 §6.1):** J01 writes no institution, so an association on a DBLP record, or a DBLP mention side with a non-empty `IA`, is INTEGRITY `DBLP_INSTITUTION_PRESENT` |
| Sides | Built only through core: `CandidateSide.forWork` / `forMention` under v1, `forWorkV2` (with `VN`) / `forMentionV2` (with `IA`) under v2, and written by `CandidateSides.write`, so a v1 side is `candidate-side-v1` byte for byte as before and a v2 side is `candidate-side-v2` (`CandidateSide.write` would drop `venueName` and `institutions`). A side whose label pair is not the run's is INTEGRITY `SCHEMA_FAILURE` |
| Counters, v2 only | `INPUT_ASSOCIATIONS` (lines read, also in `INPUT`), `SKIPPED_ASSOCIATIONS`, `INPUT_MENTION_INSTITUTIONS`, `UNKEYED_INSTITUTIONS`, `WORK_SIDES_WITH_VENUE_NAME`, `MENTION_SIDES_WITH_INSTITUTIONS`. Catalog 22 (v1 stays 16) |
| Driver invariants, v2 only | `INPUT = works + attached + identifier conflicts + associations`; `INPUT_ASSOCIATIONS` = the pre-scanned J02 `associations` lines; `INPUT_ASSOCIATIONS = SKIPPED_ASSOCIATIONS + INPUT_MENTION_INSTITUTIONS`. Every v1 check is unchanged |

**Every side read is label-directed.** Every reader of a side decodes it through `CandidateSides.read` / `decode` (the codec its schema version names) and requires the run's label pair (`CandidateTask.labelProblem`). In a task (J05-Li `BlockKeyMapper` and `BlockKeyReducer`; J06a `PairMapper` on `block-input` sides and `PairReducer` on fragment sides; J06b `CapSubjectMapper`) a side that does not decode is INTEGRITY `UPSTREAM_DECODE_FAILED` and a side of another pair is INTEGRITY `UNSUPPORTED_UPSTREAM_POLICY`; in the driver's J05s binding check either is INTEGRITY `SIDE_BINDING_MISMATCH`. A wire family name resolves through `BlockingFamily.AllLabels` and must then be a family of the run's label, or the task fails INTEGRITY: `SIDE_INPUT_CHANGED` for an oversize key, `KEY_RULE_VIOLATED` for a block key, `SCHEMA_FAILURE` for a `block-input` line or a fragment. Resolving a name is not acceptance (BK2 §8).

**The in-run check holds every record it streams to the completion's labels (5A-HE-2).** `CandidateGate.openCandidateInRun` refuses COMPLETION_MISMATCH unless: in the J05s binding stream, every side carries the run's label pair; in each level merge (`mergeLevel`), every block and every coverage line, membership and no-block, carries the completion's `blockingPolicyVersion`, every `block-input` line names a family of the run's label (`CandidateLabel.has`), and each of its sides carries the run's label pair; in the J06b merge (`mergeCap`), every candidate and every overflow record carries the completion's `blockingPolicyVersion` and `featureSetVersion`, and every link carries the completion's `blockingPolicyVersion` as its `provenance.policyVersion`, the link's blocking label, which core requires and against which it checks the link's `family` (5A-HE-3). Whether a link's `family` and `level` match its `blockId` stays unchecked (R-14). `openCandidate` does not repeat these merges: it binds the published bytes to the content the in-run check verified. `CandidateInRunLabelSpec` changes one label in a committed run of each label, rechains the hashes and expects the refusal; the link cases use a run with pointer-form candidates (`maxInlineBlockIds` 1).

**H4, label-scoped iteration and counters (BK2 §8).** Key evaluation in `BlockKeyMapper` iterates the run label's families of the side's kind; `WV` is a single-key family at every level for the TOO_MANY_KEYS and KEY_TOO_LONG in-run invariant. Blocks, coverage, provenance, `cbk1` and overflow records carry the run's label. The J05-Li catalog is `levelCatalog(label)`: 46 names under v1, exactly as before in names and order, and 54 under v2 (9 + `KEYS_<F>` × 9 with `KEYS_WV` and `KEYS_RA` + 29 `NOBLOCK_*` + 4 + 3). The J05-Li invariants (Σ `KEYS`, Σ `NOBLOCK`, `MISSING_KEY`, the level-0 invariant `PARENTS_WITH_KEYS + Σ NOBLOCK = works × |WORK families| + mentions × |MENTION families|`, i.e. × 4 and × 3 under v1 and × 5 and × 4 under v2, and "no NO_KEY above level 0") iterate the label's list; under v2 the no-TOO_MANY_KEYS check also covers `WV`. The J06a fragment bound adds `maxKeysPerSubject` (RA) and 1 (WV) under v2 only. `CandidateCounterBudgetSpec` measures both labels on a broad run.

**Not identity; RA's structural zero.** Under P1 every pair has one DBLP member, and every DBLP mention has an empty `IA`, so an `RA` block holds OpenAlex mentions only, forms within-source pairs (counted, never emitted) and no candidate: real cross-source `RA` pair yield is 0 by construction (BK2 §11). Whether a DBLP booktitle and an OpenAlex display name share a `VS` is data-dependent; abbreviations against full names often do not, and that is a recall limit, never negative evidence.

**Tests.** `CandidateBlockingV2Spec` (labels, the default, refusals, the strict completion pairs, J05s inputs and sides, WV and RA blocks, the WV-only added pair, catalogs, the fragment bound, v2 determinism, the venue and institution joins), `CandidateBlockingV2SeamSpec` (SIDE_INPUT_CHANGED, VENUE_JOIN_FAILED, UPSTREAM_SOURCE_MISMATCH, ASSOCIATION_NOT_IN_RECORD, DBLP_INSTITUTION_PRESENT, v1 with venue inputs; since 5A-HE-2 also `AssociationSubjectMapper` refusing under v1, a venue of another run (UPSTREAM_SOURCE_MISMATCH) or label (UNSUPPORTED_UPSTREAM_POLICY) at reducer setup, two distinct names for one `venueId` through the reducer, and an association of a record with no work line), `CandidateInRunLabelSpec` (5A-HE-2: the in-run label checks, for a run of each label), `CandidateOpenAlexPinSpec`, `CandidateCounterBudgetSpec`. All SYNTHETIC.

**Running a v2 chain locally.** J02 under `openalex-slice-v2` (`LocalSourceRunner --openalex-policy openalex-slice-v2`, the J02 default), an identifier run over it and a DBLP run, then `LocalCandidateRunner … --blocking-policy blocking-key-v2`. Frozen v1 evidence is reproduced with `--openalex-policy openalex-slice-v1` for J02 and no `--blocking-policy` flag (or `--blocking-policy blocking-key-v1`).

## J09 GraphCandidateExportJob: the mention-level graph export (Phase 4J, DBLP only)

**Authority:** `docs/agent-runs/phase-04/phase-4j/12` as amended by `14`, `16`, `17` §2 and `19` (corrected by `20`); human decisions H-A, H-B and H-C in `18`. The manifest contract `graph-export-manifest-v1` and its canonical masked digest are the 4J-B core contract (`modules/core/.../GraphExport.scala`), reused unchanged.

**Mention level only; not identity.** The export holds work nodes, mention nodes (one author slot each), one mention-to-work edge per mention, and mention-pair edges within one work. The mention-level coauthor graph is a disjoint union of per-work cliques (H-B): a team of n gives K_n, a solo work one isolated mention, a zero-author work no mention node. The same name, homonym suffix or DBLP-asserted ORCID on two works gives two distinct mention nodes with no edge, merge or shared derived key. A repeated name inside one work gives two mentions that J08 pairs; no flag is added. `researcherId`, `resolution` and `confidence` are null, meaning "not evaluated". `content.matchDecisions` is `NONE`. No `coauthor-edge-v1`, `graph-edge-v1`, `match-decision-v1` or `researcher-v1` line is written. The words researcher, author, coauthor and collaboration are never used for a count.

### Run shape and layout

J09 is a standalone run with its own driver, `GraphExportPipeline`, RunId, run directory, `run-manifest.json` (`graph-export-run-manifest-v1`), `run-outcome.json` (`graph-export-run-outcome-v1`, Hadoop-local) and commit. It reads exactly one committed DBLP pipeline run (J01, J07, J08); `run-completion-v1` is unchanged. `PublicationGate.open` refuses the J09 job name with `GRAPH_EXPORT_GATE_REQUIRED`.

```text
<runRoot>/snapshot=<label>/run=<runId>/
  run-manifest.json, run-outcome.json, hadoop-tmp/ (scratch)
  GraphCandidateExportJob/signals/
  GraphCandidateExportJob/output/                  <- the export root
    authorships|pairs|teams|works/year=<YYYY | __HIVE_DEFAULT_PARTITION__>/part-r-NNNNN
    graph-export-manifest.json   (the commit; staged as _graph-export-manifest.json.tmp)
    job-completion.json, _SUCCESS, .<name>.crc sidecars
```

Parameters: `GraphExportParams(upstream, snapshot, runId, runRoot, baseCommit, treeStatement, splitBytes, reducers, bounds)`. `upstream` is one `ExportUpstreamRun(runDir, runId)`; its snapshot is J09's own `snapshot`, passed to the gate, so it must equal the upstream's label. `runId` is injectable. There is no evidence-class parameter. `baseCommit` must be 40 lowercase hex: it is the manifest's `producingCommit`. Paths are absolutized first.

### Inputs and the J09 opener

| Upstream artifact | Use |
|---|---|
| J01 `works` (`work-v1`) | exported rows, table `works` |
| J07 `teams` (`publication-team-v1`) | exported rows, table `teams` |
| J07 `authorships` (`authorship-v1`) | exported rows, table `authorships` |
| J08 `pairs` (`coauthor-pair-candidate-v1`) | exported rows, table `pairs` |
| J01 `mentions` | line count only (L3); not exported |
| `run-completion.json`, the three `job-completion.json`, `run-outcome.json`, `run-manifest.json` | verified; their SHA-256 values recorded in `run.upstream` |

Not read: venues, conflicts, rejects, `stats`, `oversize-teams`.

**Evidence classes.** `GraphExportUpstream.EvidenceClasses` = {`REAL_RESERIALIZED`, `SYNTHETIC`, `REAL_RAW_EXTRACT`}, an explicit list read only by the opener (D-J2). `UpstreamRoles.evidenceClasses`, `identifierEvidenceClasses`, `RunOutcomeReader.dblp`, `openDblpExtract`, `openDblpExtractEvidence`, `openUpstream` and `CandidateUpstreams.evidenceClasses` are unchanged (`GraphExportEvidencePinSpec`).

**`PublicationGate.openDblpRunForExport(fs, runDir, runId, snapshot)`** (`private[hadoop]`), in order; the first failure is the only reason:
1. the unchanged `openDblpExtractEvidenceAccepting` with the J09 set: `MISSING_RUN_COMPLETION`, `MALFORMED_RUN_COMPLETION`, `WRONG_RUN_ID`, `WRONG_SNAPSHOT`, `COMPLETION_MISMATCH` (job list, J07 and J08 completion texts), the J01 `openJob` reasons, then `OUTCOME_NOT_SUCCEEDED` (outcome or class);
2. `run-completion.json` re-read: absent or another hash, `UPSTREAM_CHANGED_DURING_GATE`;
3. J07 `openJob` (its reasons), then its `completionSha256` against the completion's digest (`UPSTREAM_CHANGED_DURING_GATE`); then J08 the same way. This re-verifies the J07 and J08 files;
4. `CHAIN_MISMATCH`: J07's inputs are J01's `works` listing, J08's inputs J07's `teams` listing;
5. `run-outcome.json` re-read: absent or another hash, `UPSTREAM_CHANGED_DURING_GATE`;
6. `OUTCOME_NOT_SUCCEEDED`: `jobs[]` holds exactly J01, J07 and J08, each SUCCEEDED, with count-valued counters;
7. `MISSING_RUN_MANIFEST`; 8. `RUN_MANIFEST_MISMATCH` (not strict `run-manifest-v1`: the exact 28-field DBLP set of `DblpRunManifestReader.Fields`, schema, runId, snapshot); 9. `EVIDENCE_CLASS_MISMATCH` (manifest class is not the outcome's); 10. `UNSUPPORTED_UPSTREAM_POLICY` (manifest `policyVersion` not in {`dblp-slice-v1`, `dblp-slice-v2`}).

**Accepted run manifests (LOW-4).** Acceptance is by the exact 28-field set, whatever the policy label; there is no per-era field set. Every tracked DBLP `run-manifest-v1`, `dblp-slice-v1` (from 4B2 on) and `dblp-slice-v2` alike, has exactly that set. `GraphExportRefusalSpec` reads two tracked `dblp-slice-v1` manifests by explicit path, pinned by SHA-256 (`phase-4b2/raw/final-runs/fixture/.../run=run-d8870ad44cc98f2571b75bced50cd093/run-manifest.json`, SYNTHETIC; `phase-4f/raw/baseline/real-r1/.../run=run-4f000000000000000000000000000a01/run-manifest.json`, REAL_RESERIALIZED), and accepts both. A manifest of any era with another field set, one field more or one fewer, is refused `RUN_MANIFEST_MISMATCH`.

`UPSTREAM_CHANGED_DURING_GATE` is reachable only by a change between two reads of one gate call. `GraphExportRaceSpec` constructs that change deterministically, with a test-only `FilterFileSystem` that makes the file absent at, or serves other bytes from, the last read an honest pass measured: the `run-completion.json` re-read (gone; other bytes), the J07 and J08 completion hashes after `openJob` (another valid completion), and the `run-outcome.json` re-read (gone; other bytes). The strict re-parse of the re-read run completion is defensive: its text has the hash of the text step 1 parsed, so it cannot fail without a SHA-256 collision, and no test reaches it.

**Binding.** The upstream is opened at U1 (before the run directory exists), U2 (after the job) and U3 (before staging). At U2 and U3 any opener refusal, or any differing hash of the run completion, the J01, J07 and J08 job completions, the outcome or the run manifest, is FAILED `UPSTREAM_CHANGED` (the opener's reason in `innerReason`), with nothing committed.

### Job contract

| Item | Value |
|---|---|
| Input format | `MultipleInputs`, one `PublishedLinesInputFormat` path per listed part file of the four tables, each with its table's mapper (`WorksExportMapper`, `TeamsExportMapper`, `AuthorshipsExportMapper`, `PairsExportMapper`). Mentions are not job input. No listed file: no split |
| Map key | `workId NUL tag NUL subkey` as `Text`. Tags: `1` work, `2` team, `3` authorship (subkey: the position, 10 digits), `4` pair (subkey: `mentionIdA NUL mentionIdB`). A work's keys are contiguous and sorted: work, team, authorships by position, pairs by IDs |
| Map value | the upstream line, byte for byte. The mapper decodes it (strict UTF-8, the table's core codec, canonical re-encode) and checks every provenance's RunId, policy, source DBLP and source snapshot against the upstream; a failure is an INTEGRITY signal (`UPSTREAM_DECODE_FAILED`, `UPSTREAM_SOURCE_MISMATCH`), never a dropped line |
| Combiner | none |
| Partitioner | `WorkScopePartitioner`: the stable SHA-256 partition of `StableKeyPartitioner` over the bytes before the first NUL (the work ID), so a work's rows reach one reducer |
| Reducer contract | `GraphExportReducer`, streaming per work through `GraphExportWorkScope`: exactly one work; one team with the work's year and the work's mention IDs in author order (distinct, `teamSize` of them); exactly `teamSize` authorships at positions 0..n-1 matching the team, with null `researcherId`, `resolution`, `confidence`; exactly n(n-1)/2 pairs whose endpoints and positions match the team and whose `teamSize` is the team's; every row's year is the work's. A key with more than one value is `DUPLICATE_ROW` (all byte-equal) or `CONFLICTING_ROW`; any other inconsistency `EXPORT_ROW_MISMATCH`. Each value is written unchanged |
| Outputs | `<table>/year=<label>/part-r-NNNNN` through `MultipleOutputs` and `LazyOutputFormat`: only non-empty partitions, so a table with no rows has no directory. Null year: `year=__HIVE_DEFAULT_PARTITION__`. No `stats`, `rejects` or other directory under the export root |
| Reducer count | `reducers` parameter, default 2 in the runner. Speculation off. `LocalJobConfig.forRun`: scratch under the run directory |
| Compression | map output `DefaultCodec`; final output uncompressed JSONL, UTF-8, no BOM, one object per LF-terminated line (D-J3) |
| Counters | `ScholarChainIngest` `INPUT`; `ScholarChainExport` `INPUT_<T>`, `EXPORTED_<T>` (T = AUTHORSHIPS, PAIRS, TEAMS, WORKS), `MENTIONS_IN_TEAMS`, `TEAMS_ZERO_AUTHOR`, `TEAMS_SOLO`, `NULL_YEAR_WORKS`: 13, closed. Per-partition counts come from line counts of hash-verified files, never from counters |
| Rejects | none. Every inconsistency is a typed REFUSED or FAILED; exported rows equal upstream rows |
| S3 prefixes | not set. Local mode only; no S3, EMR or AWS path exists in this slice |
| Idempotency | an occupied run directory is refused; the leaf is created fail-if-exists; a new attempt needs a new RunId; nothing deletes anything |
| Test fixtures | the tracked seed fixture and in-memory documents (SYNTHETIC) in the module specs; S2, S1, the 4J-B synthetic XML and the seed in `GraphExportExpectedSpec` against the frozen `graph-export.expected.json`; the pinned S2 and S1 fixture runs of 4J-C under `modules/hadoop/target/4j/fixture-runs/` (copied into `modules/spark` by spark-engineer in 4J-D) |

### Tables, units and counts

| Table | Record | Graph role | Row unit | Key; multiplicity |
|---|---|---|---|---|
| `works` | `work-v1` | work nodes | one DBLP work | `workId`; unique |
| `authorships` | `authorship-v1` | mention nodes and each mention's one mention-to-work edge | one author slot | `mentionId`; unique |
| `teams` | `publication-team-v1` | per-work team, mention IDs in author order | one work | `workId`; unique |
| `pairs` | `coauthor-pair-candidate-v1` | mention-pair edges, undirected, `mentionIdA < mentionIdB` | one unordered pair of mentions on one work | `(mentionIdA, mentionIdB)`; multiplicity 1 |

Manifest counts: `workNodeCount` (works) = works lines = teams lines; `mentionNodeCount` = `authoredEdgeCount` = authorships lines = Σ `teamSize`; `mentionPairEdgeCount` = pairs lines = Σ n(n-1)/2 re-derived from teams; `isolatedMentionCount` = teams rows of size 1 (= J07 `TEAMS_SOLO`); `zeroAuthorWorkCount` = teams rows of size 0 (= J07 `TEAMS_ZERO_AUTHOR`). Rows keep their upstream provenance (source record, upstream RunId, upstream policy, producer); J09's own RunId and `exportPolicyVersion` `graph-export-v1` appear only in the manifest. `nonIdentityFields` is the pinned core list: names and their folding are DBLP source text, not an identity; `sourceAuthorIds` are DBLP-asserted ORCID tokens, never a researcherId; `homonymSuffix` is always null; the authorship identity fields are null, meaning "not evaluated"; a `mentionId` is one occurrence, never a person ID.

### Refusals, before the run directory exists

Every refusal is decided before the run directory is created, so a refused run creates no run directory and writes nothing under it, and the J09 driver writes no file (14 B-6, 16 C-2): the typed result is returned and no outcome is written. This does not cover the local runner's own logs: `LocalGraphExportRunner` writes them to `--log-dir` (default `<run-root>/supervisor-logs/<runId>`, outside the J09 run directory), refused run or not. In order; each step runs only if the previous passed (14 B-8, 16 C-3, C-4, C-9, 19 S-4, S-5, S-7). Within step 9, `UPSTREAM_CHANGED` (a file whose one read differs from its listed size or hash, after U1 read it) wins, then the rest in the order listed:

| Step | Code (`refusal`) | Typed detail |
|---|---|---|
| 1 | `INVALID_PARAMETER` | an upstream, RunId, run root, safe snapshot, 40-hex `baseCommit`, tree statement, positive split, reducers and bounds; `maxExportBytes` above 64 MiB |
| 2 | `UNSAFE_RUN_PATH` | the J09 run directory or the upstream run directory |
| 3 | `UPSTREAM_SET_INVALID` | the two directories contain each other |
| 4 | `RUN_DIRECTORY_OCCUPIED` | `Files.exists(runDir, NOFOLLOW_LINKS)`, no exemption |
| 5 | `UPSTREAM_REFUSED` | `innerReason` = the opener's reason (above); an I/O failure reading the upstream is `READ_FAILED` |
| 6 | `UPSTREAM_DUPLICATE_PAIRS` | the J08 `DUPLICATE` counter is not 0 (J01's own `DUPLICATE` is not refused) |
| 7 | `UPSTREAM_COUNT_MISMATCH` | `identity` in order: `C1_BUDGET_EMITTED` (completion `pairBudget` = `emittedPairs`), `C2_OUTCOME_BUDGET` (outcome `pairBudget` = completion's), `C3_EMITTED_PAIR` (J08 `EMITTED_PAIR` = `emittedPairs`), `C4_TEAMS_WORKS` (J07 `TEAMS` = J01 `PUBLISHED_WORKS`), `C5_OUTCOME_TEAMS` (outcome `teams` = J07 `TEAMS`), `C6_SOLO_ZERO` (`TEAMS_SOLO` + `TEAMS_ZERO_AUTHOR` ≤ `TEAMS`) |
| 8 | `INPUT_LIMIT_EXCEEDED` | the listed sizes of the consumed files above `maxInputBytes` |
| 9 | the pre-scan: `UPSTREAM_CHANGED`, `RECORD_LIMIT_EXCEEDED`, `UPSTREAM_LINE_TOO_LARGE`, `UPSTREAM_DECODE_FAILED`, `UPSTREAM_SOURCE_MISMATCH`, `PARTITION_LIMIT_EXCEEDED` | one read per consumed file against its listed size and hash; records are the four tables' lines; every table line is decoded strictly and canonically and its provenance checked; the partition limit counts distinct year labels |
| 10 | `UPSTREAM_COUNT_MISMATCH` | `identity` in order: `L1_WORKS`, `L2_TEAMS`, `L3_AUTHORSHIPS` (authorships = Σ `teamSize` = `PUBLISHED_MENTIONS` = mentions lines), `L4_PAIRS_LINES` (= `emittedPairs`), `L5_PAIRS_REDERIVED` (= Σ n(n-1)/2), `L6_SOLO`, `L7_ZERO` |
| any | `PRECONDITION_FAILED` | outside the order: an unexpected non-fatal exception before the run directory is created that no step maps (an upstream read failure is step 5's `READ_FAILED`); the detail names the exception class; nothing is written |

Absent job counters read as 0 (14 B-3). A null top-level `teams` or `pairBudget` fails C5 or C2; an absent one is refused by the outcome rule at step 5 (`OUTCOME_NOT_SUCCEEDED`). Duplicate layer 3 (a pairs line repeated, chain restored) reports `L4_PAIRS_LINES`; layer 4 (every count raised too) `L5_PAIRS_REDERIVED`.

**Creation (19 S-4).** `Files.createDirectories(parent)` and the leaf `Files.createDirectory(runDir)` run separately. Only a `FileAlreadyExistsException` from the leaf is REFUSED `RUN_DIRECTORY_OCCUPIED`; any other failure is FAILED `RUN_DIRECTORY_CREATE_FAILED`, with no outcome (no run directory exists). The local runner never creates the run directory.

### After the run directory exists: failures, bounds and publication

Order: run manifest; the job; counter invariants; seam `afterJob`; U2; export verification; masked digests; `job-completion.json`; seam `beforeStage`; U3; stage the manifest; seam `beforeFinalSample`; final watchdog sample; render the success outcome to a stable length and check `maxWorkDirBytes`; **the commit, the single atomic rename** `_graph-export-manifest.json.tmp` → `graph-export-manifest.json`; seam `afterCommit`; the in-run check (`openGraphExport` with G4 replaced by the staged manifest hash); write the counted outcome text.

| Outcome | `failureReason` / `boundKind` | When |
|---|---|---|
| FAILED | `UPSTREAM_DECODE_FAILED`, `UPSTREAM_SOURCE_MISMATCH`, `DUPLICATE_ROW`, `CONFLICTING_ROW`, `EXPORT_ROW_MISMATCH` | a task's INTEGRITY signal |
| FAILED | none | the job failed with no INTEGRITY signal, for example a reducer whose `MultipleOutputs` write threw. The reducer marks itself failed on any `Throwable` in `reduce`, so its cleanup does not finish the open work and never turns such a failure into `EXPORT_ROW_MISMATCH` |
| FAILED | `INVARIANT_MISMATCH` | a counter (`INPUT`, `INPUT_<T>`, `EXPORTED_<T>`, `MENTIONS_IN_TEAMS`, `TEAMS_SOLO`, `TEAMS_ZERO_AUTHOR`, `NULL_YEAR_WORKS`) differs from the pre-scan; an export file outside `<table>/year=<label>/part-r-NNNNN`; per-table or per-partition line counts not the pre-scan's; bytes after a last LF; the exported lines' multiset fingerprint not the upstream lines'; a manifest that does not validate |
| FAILED | `UPSTREAM_CHANGED` | U2 or U3 |
| FAILED | `EXPORT_CHECK_REFUSED` | the in-run check refused the committed export (`innerReason` = its code); the commit is withdrawn |
| BOUND_EXCEEDED (exit 4) | `MAX_EXPORT_BYTES` | the export files' bytes, summed with `Math.addExact` after the line-count invariants and before the masked digest, above `maxExportBytes` (exactly equal is accepted); nothing staged (19 S-5, 20 E3) |
| BOUND_EXCEEDED | `MAX_WORK_DIR_BYTES` | the watchdog, the final sample, or the outcome's own bytes |
| TIMED_OUT, TIMED_OUT_KILL_UNCONFIRMED | | the deadline |

Final states (`exportRunCompletion`): `NOT_STAGED`, `STAGED_NOT_COMMITTED`, `COMMITTED`, `REVOKED`, `REVOCATION_FAILED`. Every unsuccessful path settles: a committed manifest is renamed to `_graph-export-manifest.json.revoked` and the withdrawal verified (`REVOKED`), or reported `REVOCATION_FAILED`; a final manifest this run did not commit is reported, and the public gate refuses it. **`graph-export-run-outcome-v1`** fields: `schemaVersion`, `runId`, `snapshot`, `evidenceClass`, `outcome`, `exitCode`, `detail`, `failureReason`, `innerReason`, `boundKind`, `killStates`, `peakWorkDirBytes`, `maxWorkDirBytes`, `overshootBytes`, `exportBytes`, `maxExportBytes`, `exportPublished`, `exportRunCompletion`, `stagedExportManifest`, `exportManifestSha256`, `manifestWritten`, `upstream` (`runId`, `snapshot`), `jobs`, `startedAt`, `endedAt`.

**The manifest** is `graph-export-manifest-v1`, written compact with no trailing LF. J09 computes each table's masked digest on the driver from a second, hash-checked read of the export files, sorting masked lines in memory within `maxExportBytes` (R-4J-A-1). `run.files` is written in ascending unsigned UTF-8 path order (F4).

### Bounds

| Bound | Default | Exceeded |
|---|---|---|
| `maxInputBytes` | 64 MiB of listed consumed files | REFUSED `INPUT_LIMIT_EXCEEDED` |
| `maxInputRecords` | 2,000,000 table lines | REFUSED `RECORD_LIMIT_EXCEEDED` |
| `maxRecordBytes` | 8 MiB per line | REFUSED `UPSTREAM_LINE_TOO_LARGE` |
| `maxPartitions` | 1,024 distinct year labels | REFUSED `PARTITION_LIMIT_EXCEEDED` |
| `maxExportBytes` | 64 MiB = `GraphExportLimits.MaxListedExportBytes`; a larger value is REFUSED `INVALID_PARAMETER` | BOUND_EXCEEDED `MAX_EXPORT_BYTES` |
| `maxWorkDirBytes` | 256 MiB | BOUND_EXCEEDED `MAX_WORK_DIR_BYTES` |
| `deadline`, `killGrace`, `watchdogInterval` | 180 s, 10 s, 250 ms | TIMED_OUT outcomes |

None is evaluated for corpus scale. The 100k run needs a separate scalability decision.

### The public gate `PublicationGate.openGraphExport(fs, runDir, runId, snapshot)`

The one way a Hadoop-side consumer reads an export (19 S-1). Each step runs only if every earlier one passed; an unmapped I/O exception is `READ_FAILED`:

| Step | Code | Rule |
|---|---|---|
| G1 | `NOT_PUBLISHED` | no `graph-export-manifest.json` at the export root, whatever siblings exist, also when the root or `runDir` is absent |
| G2 | `AMBIGUOUS_COMPLETION` | `_graph-export-manifest.json.tmp` or `.revoked` beside the final manifest |
| G3 | `EXPORT_MANIFEST_MALFORMED` | the manifest bytes, read once, are not strict UTF-8 or do not parse, decode and validate |
| G4 | `EXPORT_NOT_COMMITTED` | `run-outcome.json` absent, not strict `graph-export-run-outcome-v1`, another run or snapshot, not SUCCEEDED, exit not 0, or `exportRunCompletion` not COMMITTED |
| G5 | `EXPORT_MANIFEST_MISMATCH` | the manifest SHA-256 is not the outcome's `exportManifestSha256`; or `run.exportRunId` / `content.snapshot` are not `runId` / `snapshot` |
| G6 | `EXPORT_LIMIT_EXCEEDED` | listed `files[].bytes` summed with `Math.addExact` above 67,108,864, or overflowing; exactly 67,108,864 accepted; nothing opened yet |
| G7 | `UNLISTED_FILE` | a name outside the allow-list: at the root, the table directories that hold a listed file, the manifest, `job-completion.json`, `_SUCCESS` and their `.crc`; inside a table, only `year=` directories holding a listed file; inside those, only listed part files and their `.crc` |
| G8 | `EXPORT_FILE_MISMATCH` | in manifest order: a listed file absent, of another size, or whose one read has another byte count or SHA-256. The read is in 64 KiB chunks and stops at the end of the file or after the first chunk that takes it past `bytes`, so it holds at most `bytes` + 65,536 bytes |
| G9 | `EXPORT_COUNT_MISMATCH` | tables in manifest order, partitions ascending: LF count not the listed `rowCount`, or bytes after a file's last LF |
| G10 | `EXPORT_DIGEST_MISMATCH` | `GraphExportCanonical` over a table's G8 lines is Left or not its `maskedDigest` |

Consumers before the commit see `NOT_PUBLISHED` at `afterJob`, `beforeStage` and `beforeFinalSample`, and `EXPORT_NOT_COMMITTED` at `afterCommit` and for `REVOCATION_FAILED`. The gate does not re-check the upstream after the export's success.

**Spark (4J-D) cannot read the Hadoop-local outcome**: it trusts the manifest at its final name with no staged or revoked sibling, the exact layout, the per-file SHA-256 values, the rows and the counts, using only `core212` contracts.

### Guarantees, re-proved with seams and no sleep

`GraphExportPublicationSpec`, `GraphExportRefusalSpec`, `GraphExportCountIdentitySpec`, `GraphExportGateSpec`, `GraphExportJobSpec`, `GraphExportBoundSpec`, `GraphExportRaceSpec` and `LocalGraphExportRunnerSpec` re-prove the J09 analogs of I-G1 (success and exact accounting), I-G2 (refusals write nothing: the runRoot listing is unchanged and the run directory absent), I-G3 (an in-run check failure after the commit revokes), I-G4 (a revocation that cannot happen is reported), I-G5 (no commit: the gate refuses and the staged file stays), I-G6 (a foreign final name is reported), I-G7 (nothing deleted or overwritten, the upstream included), I-G8 (no non-fatal exception escapes), I-G9 (no other gate takes a J09 run), I-G10 (partial files of a failed run are refused), I-G12 (an upstream changed or withdrawn during the run is FAILED `UPSTREAM_CHANGED`; with `GraphExportRaceSpec` and the `beforePrescan` seam, a change between two reads of one gate call is `UPSTREAM_CHANGED_DURING_GATE`, and a change between U1 and the pre-scan REFUSED `UPSTREAM_CHANGED`), I-G14 (an uncommitted or non-SUCCEEDED upstream is refused before any job), I-G15 (the chain and line counts are bound) and I-G17 (a `REVOCATION_FAILED` run, and a run stopped after its commit with no outcome, are refused). I-G11 (a crash after the commit; the concurrent-reader window) and the window between U3 and the commit stay documented only.

### Determinism

The masked comparison uses the core mask set (5 `provenance.runId` paths). `GraphExportDeterminismSpec` performs (b), the fixed-RunId reducer comparison, on the seed fixture: reducers 1 and 2 for both the upstream and J09 with pinned RunIds (equal unmasked line multisets per table and partition, byte-equal `content`, `run` by shape), and (c) a repeat with equal reducers (byte-identical part files, equal `files` and job-completion hash). Not compared byte for byte: `run.upstream.runOutcomeSha256` and `runManifestSha256` (clock values and paths), and in (b) `run.files`. Variant (a), the alternate-RunId masked comparison, is test-engineer's `GraphExportMaskedDeterminismAdversarialSpec` (4J-E, with the 4J-F F-2 checks): for S2, S1 and the synthetic input it runs two upstream RunIds, and two J09 RunIds, with one snapshot label and 2 reducers, and asserts equality after masking the 5 sites, with the unmasked rows differing only at those sites. A changed works title still changes the masked digest, and the two manifests are asserted to differ. Masked equality is not byte identity. `GraphExportExpectedSpec` performs no determinism variant: it runs each of four inputs once with the pinned RunIds of `22` and compares the output with the frozen oracle (counts, per-table and per-partition row counts, unmasked line multisets and digests, masked digests, and the predicted `content` text). Fixture parity is a separate claim: the repaired J09 reproduced the fixture part files and `files[]` byte for byte, which `GraphExportFixtureParitySpec` asserts; two manifest hash fields, `run.upstream.runOutcomeSha256` and `run.upstream.runManifestSha256`, differed, observed in measure lines and not asserted.

### Running locally

```text
./docs/agent-runs/phase-04/phase-4b1/tools/offline-sbt.sh "export hadoop/Test/fullClasspath"
java -cp <that class path> scholarchain.hadoop.LocalGraphExportRunner \
  --upstream-run-dir <committed DBLP run dir> --upstream-run-id <id> --snapshot <the upstream's label> \
  --base-commit <40-hex sha> --tree-statement <text> \
  --run-root <dir under modules/hadoop/target> [--run-id <id>] [--reducers <n>] \
  [--log-dir <dir under modules/hadoop/target, outside the run directory>] [--max-export-bytes <n>]
```

`LocalGraphExportRunner` is on the Test classpath and reuses `LocalRunSupervisor` unchanged. Unlike the other runners, its child's temporary and working directory is `<log-dir>/jvm-tmp`, and `--log-dir` must lie outside the J09 run directory (16 C-2, 17 M1), so a refused run leaves no path under the run directory. Exit codes are the child's, or 7 and 8 from the harness.

### Residuals (H-C, as accepted in `18`, and carried)

1. Spark cannot see `REVOCATION_FAILED` (the I-G11 class).
2. No post-success upstream re-check (the I-G13 analog); an upstream withdrawn right after the commit, and the U3-to-commit window, are not detected (the I-G16 analog).
3. The pre-existing `run-outcome.json` binding gap: the upstream outcome's class and counters rest on its text, recorded by hash and cross-checked against the run manifest, completion and line counts.
4. J09's driver and `openGraphExport` sort masked lines in memory, within a 64 MiB bound on listed export bytes; heap use is a multiple of that (R-4J-A-1, to change before the 100k run).
5. Upstream refusals leave no run-directory record.
6. Spark's trust anchor is the unsigned manifest; Spark does not verify `maskedDigest`, and a consistent rewrite of files plus manifest is undetectable by Spark.
7. The occupancy race is closed by fail-if-exists.

## Phase 4 closure repairs (4C-HE-1)

Work order 4C-HE-1, under the human order `docs/agent-runs/phase-04/phase-4-closure/00-order.txt`, items 1 and 2. No `modules/core` change: neither `core` nor `core212` is touched.

**OpenAlex venue (order item 2).** `openalex-slice-v2`, described in the J02 section: `venueId = StableIds.venueIdFromName(OPENALEX, folded primary_location.source.display_name)`, `venueType` None, and `externalIds = [ExternalId("openalex", "S<digits>")]` from `primary_location.source.id`. `ExternalId` accepts the token as opaque, so the source-specific ID is kept with no contract change. J03/J04 accept v1 and v2. The candidate run stays pinned to v1 (Candidate run, "OpenAlex pin"). Observed on the tracked five-record sample (`OpenAlexTrackedInputsSpec`): `VENUE_POPULATED` 5, `VENUE_ABSENT` 0, `PUBLISHED_VENUES` 2, `VENUE_VARIANT` 0, two `venues` lines, each with its one `openalex` external ID.

**R14 owner repairs (order item 1).**
- **4B2 R1.** A commit that throws after its target exists is decided by the target's existence and withdrawn (J01, "The commit point and the size policy", step 5).
- **4B2 R3.** The withdrawal after a breach seen after the commit is exercised end to end through the DBLP driver (`DblpPostCommitWithdrawalSpec`).
- **F5.** `PipelineSeams.deadlineAfterPlanning`, test only: the sub-second deadline tests of `PipelineBoundsSpec` restart J01's job deadline after planning, so they measure submission and waiting and not planning time. Production is unchanged: the J01 deadline covers planning, submission and the job.
- **4D L3.** `openIdentifier` re-derives the evidence class from the upstreams (J03/J04, "Completion, gates and guarantees").
- **4C L1.** The `topics[k].id` row now states `TOPIC_SCORE_DROPPED` for a missing, null or blank ID with a score, and the `is_xpac` row states that JSON null is tallied `XPAC_FLAG_UNREADABLE` (`OpenAlexWorkAssembly`, `visitTopic` and the `is_xpac` visit).
- **4C L3.** The stale "real final total" message in `SourceFinalizationSpec` G1 now states what the equality shows. The poll is inherent and stays.
- **4G.** `CrossrefTextRepairSpec`: the header and the test title now agree with the body (R-C6-1, `authenticated-orcid` is accepted and tallied).
- **Review rule.** J03 reads J01 through `openDblpExtractEvidenceAccepting`, corrected here and in `IdentifierCounters.scala`.
- **4K N-1, N-2.** The Phase 4K text names the comparing specs and the four evidence forms.
- **No shared mutable state (addendum, regression finding of test-engineer's `NoSharedMutableStateAdversarialSpec`, work order 4C-TE-1).** Eight `Array` fields held as `val`s in global objects, which compile to `static final` arrays that every task of the local JVM shares, are now immutable `scala.collection.immutable.ArraySeq.ofByte` and `ArraySeq.ofInt` values with unboxed `apply`: `EntityRewriter` `CommentOpen`, `CommentClose`, `CdataOpen`, `CdataClose`, `PiOpen`, `PiClose` (`EntityTable.scala`), and `FramingScanner` `CdataWord`, `DoctypeWord`. They were read-only before; the bytes and the behaviour are unchanged. The spec reports 0 hadoop production findings.

**Carried, not attempted here:** RR-4E-1, H-C (1) to (7), and the stack-trace retention for the breach spec. **New carried item:** widening the candidate run's OpenAlex pin past `openalex-slice-v1` needs an entity-resolution-engineer review first.
