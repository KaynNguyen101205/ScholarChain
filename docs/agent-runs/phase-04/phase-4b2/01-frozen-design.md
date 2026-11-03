# Phase 4B2 frozen design (orchestrator, before delegation)

Sources, in precedence order: the issuing order `00-work-order.txt`; the draft `../phase-4b1/25-proposed-4b2-work-order.txt`; `CLAUDE.md`; `docs/agents.md`. This design adds nothing to authority. A choice marked [ENG] is an engineering value of this design, unevaluated, for bounded local testing only.

## 0. Base, verified before any edit

`main`, HEAD `fcdd3cfd5c7707cbef32b6f2dc4324430a4d194d`. Inventory `08`: 19 of 19 OK, SHA-256 `4c424684e7a8364ffb0a23a3480727d9bf879bbc26d7cebd5580ed17078e729a`. No extra implementation path. `/tmp/hadoop` (139 directories) and the stray `.pyc` are present, as the human left them.

## 1. Contradictions in the draft, resolved

| Draft text | Problem | Resolution |
|---|---|---|
| Reader "reads past the split end" after syncing | A reader starting at an arbitrary byte cannot know whether it is inside a comment, CDATA, a PI, a quoted attribute or the DTD. Amendment 2 forbids guessing | One sequential planning scan, section 3. Physical splits start at proven record boundaries |
| `maxRecordBytes`: "reject, resynchronize" | Recovery is not always safe | Reject only if the close tag is proven within `maxResyncBytes`. Otherwise the run fails |
| "A record-level problem is a counted reject and the run continues" | Uncertain framing is not record-level | Framing failure is run-level, section 3 |
| "so no pair file exists" | False claim, forbidden by amendment 4 | Publication semantics, section 7 |
| "DOCTYPE and external entities handled by a local allowlist" in the parser | Vague, and leaves DTD processing on | Entity rewrite before parsing, with DTD support off, section 4 |
| "Outer process limit: Process ends" | `SBT_TIMEOUT` sends one SIGTERM through `timeout`, with no `--kill-after`. It proves nothing | Process boundary, section 8 |
| "killGrace ... if tasks are not confirmed stopped" | `job.isComplete` does not prove that threads stopped | Three kill states, section 8 |
| "lexicalDoi ... selects nothing" and journal handling | Superseded | R3 and R1 |

## 2. Record limits and run limits

**Record limits** end one record, and the run continues. Each gives a counted reject: `maxRecordBytes`, a parse failure, `maxEntityRefsPerRecord`, an unresolved entity, an unsupported type, contract validation failure.

**Run limits** end the run, typed as in section 8: `maxInputBytes`, `maxDecompressedBytes`, `maxPrologBytes`, `maxResyncBytes`, `maxXmlDepth`, the entity table limits, `maxPairsTotal`, `maxPairsPerTask`, `maxGroupValues`, `maxWorkDirBytes`, `deadline`.

| Bound | Value | Source | Enforced at | Kind |
|---|---|---|---|---|
| `maxInputBytes` | 32 MiB | R4 | Driver, before planning | Run |
| `maxDecompressedBytes` | 64 MiB | [ENG] | Planning scan | Run |
| `maxRecordBytes` | 1 MiB | R4 | Reader buffer | Record |
| `maxResyncBytes` | 4 MiB | [ENG] | Planning scan, past `maxRecordBytes` | Run |
| `maxPrologBytes` | 1 MiB | [ENG] | Planning scan | Run |
| `maxXmlDepth` | 32 | [ENG] | Scanner stack | Run |
| `maxEntityCount` | 4096 | [ENG] | Entity table load | Run |
| `maxEntityValueCodePoints` | 16 | [ENG] | Entity table load | Run |
| `maxEntityRefsPerRecord` | 10000 | [ENG] | Entity rewrite | Record |
| `maxGroupValues` | 1024 | [ENG] | J01 reducer | Run |
| `teamReportThreshold` | 100 | R4 | J07 | Report only |
| `maxPairsTotal` | 1,000,000 | R4 | Driver, from accepted teams, before J08 | Run |
| `maxPairsPerTask` | 1,000,000 | R4 | J08 mapper | Run |
| `maxWorkDirBytes` | 256 MiB | R4 | Polled watchdog | Run |
| `deadline` | 180 s per job | R4 | Clock starts before submission | Run |
| `killGrace` | 10 s | R4 | After a kill request | Run |
| Harness process limit | 600 s | R4 | Parent of the child JVM | Run |

All are explicit run parameters and recorded in the run manifest. Tests may set smaller values. None is hardcoded as policy.

## 3. XML framing

**Ownership.** A record belongs to the nominal byte range holding the first byte of its start tag.

**Planning scan.** `getSplits` runs one sequential streaming scan of the whole input with constant memory, before job submission. Physical splits begin only at proven top-level element starts. A target position `t` from the split size moves forward to the first top-level start at or after `t`, so a record straddling `t` stays with the range holding its first byte. Each split carries `(start, length)`. No reader ever synchronizes. Any framing failure stops the run before a job exists.

Cost, stated: one extra full scan on the driver. Acceptable under `maxInputBytes`. It must be revisited for corpus scale, and that is not decided here.

**One scanner, two uses.** The planning scan and the reader use the same byte-level state machine. The planner never buffers record bytes. The reader buffers at most `maxRecordBytes`. Only the reader counts rejects, so nothing is counted twice.

**Scanner states:** prolog; DOCTYPE, tracking its internal subset, quoted literals, comments and PIs; root content; inside a tag, tracking `'` and `"`; comment; CDATA; PI; element content. A `<` inside any comment, CDATA, PI, quoted attribute or DOCTYPE is never a tag. Only ASCII-compatible encodings are read at byte level.

**Encoding.** The XML declaration is read in the prolog. Allowed: absent (UTF-8), UTF-8, ISO-8859-1, US-ASCII. A UTF-8 BOM is skipped. Anything else refuses the run with `UNSUPPORTED_ENCODING`. The real dump's encoding remains unverified.

**Structure.** The root is the first element, and its name is recorded. A record is a direct child of the root. Inside a record the scanner keeps a name stack up to `maxXmlDepth`.

- An end tag not matching the stack top marks the record `FRAME_MISMATCH`, for a `MALFORMED_XML` reject.
- An end tag equal to the record's own name closes the record, whatever the stack holds.
- Self-closing tags are handled.
- Between records only whitespace, comments and PIs may appear.

**Run-level framing failures** (`FRAMING_FAILED`, with offset and reason):

| Reason | Condition |
|---|---|
| `DOCUMENT_TRUNCATED` | EOF inside a record, comment, CDATA, PI, tag or the prolog, or with the root open. Unknown content may be missing |
| `TOP_LEVEL_TEXT` | Non-whitespace text directly in the root |
| `CONTENT_AFTER_ROOT` | An element or text after the root closes |
| `NO_ROOT` | No root element |
| `RESYNC_LIMIT_EXCEEDED` | No close tag within `maxRecordBytes + maxResyncBytes` |
| `DEPTH_LIMIT_EXCEEDED` | Stack above `maxXmlDepth` |
| `PROLOG_LIMIT_EXCEEDED` | Prolog above `maxPrologBytes` |
| `DECOMPRESSED_LIMIT_EXCEEDED` | Stream above `maxDecompressedBytes` |

**Oversize.** A record above `maxRecordBytes` with its close tag proven by the planner gives a `RECORD_TOO_LARGE` reject. It holds offset, full byte length, a streaming SHA-256 and a bounded excerpt. The bytes beyond the buffer are hashed, not retained.

**Compressed input.** `.gz` is one non-splittable split, whatever the split size. The key offset is the **decompressed stream offset**, recorded as `offsetBasis=DECOMPRESSED_STREAM`. Plain input uses `FILE_BYTE`. `maxInputBytes` applies to the compressed file, and `maxDecompressedBytes` applies during the scan. Any other codec refuses the run with `UNSUPPORTED_COMPRESSION`. A truncated gzip stream is `DOCUMENT_TRUNCATED`.

## 4. Entities

**Sources.** The table holds only entities declared in the document's internal subset, plus an optional local declarations file given as an explicit run parameter. The synthetic file is a test resource labelled `SYNTHETIC_TEST_ONLY`, never upstream evidence. No cache DTD is read. A DOCTYPE `SYSTEM` or `PUBLIC` identifier is recorded in the manifest and never opened.

**Accepted declaration.** `<!ENTITY name "value">`, where the value is literal characters and numeric character references only, with at most `maxEntityValueCodePoints` code points.

**Refused, run-level, `ENTITY_TABLE_REFUSED`:** external (`SYSTEM`, `PUBLIC`, `NDATA`), parameter entities, a value holding `&name;` or `<`, a redefinition with a different value, or exceeding a table bound. Nesting depth is therefore exactly 0, and expansion is linear.

**Reaching the per-record parser.** The planner produces the table. It travels in the job configuration, in canonical sorted form, with a size limit, and its digest goes into the manifest. Before parsing, a rewrite pass replaces each allowlisted `&name;` with numeric character references, outside comments and CDATA. It counts references against `maxEntityRefsPerRecord`. An unknown name gives an `UNRESOLVED_ENTITY` reject. The five XML predefined entities and numeric references pass through.

**Parser.** A new JDK StAX default factory per task, with `SUPPORT_DTD=false`, `IS_SUPPORTING_EXTERNAL_ENTITIES=false`, and `ACCESS_EXTERNAL_DTD=""`. The parser sees one record at a time with the declared encoding. It has no DTD, so the JDK entity limit is not involved.

**Record-level DOCTYPE.** Detected by the scanner, rejected as `FORBIDDEN_DOCTYPE`.

## 5. Record types and field assembly (Hadoop-owned)

R1: accept `inproceedings` only. `article`, `proceedings`, `book`, `incollection`, `phdthesis`, `mastersthesis`, `www` and `person`, `data`: `UNSUPPORTED_RECORD_TYPE`, counted by tag. Any other direct child: `UNKNOWN_TOP_LEVEL_ELEMENT`, counted, with the tag recorded in the reject. Evidence classes: `inproceedings` is OBSERVED, re-serialized; everything else has none.

| Field | Rule |
|---|---|
| `sourceRecordId` | `key` attribute. Missing or not a token: reject `MISSING_KEY` or `INVALID_KEY` |
| `workId` | `StableIds.workId(SourceType.Dblp, key)` |
| `title` | Concatenated character data of `title`, including nested elements. Missing or blank: reject `MISSING_TITLE` |
| `normalizedTitle` | `TextNormalization.folded(title)` |
| `year` | `year` text as four ASCII digits within contract bounds. Absent: `None`. Present and invalid: reject `INVALID_YEAR` |
| `recordType` | `Some("inproceedings")` |
| `sourceUrls` | Every `ee` and `url` value, exact text, in document order, exact duplicates removed and counted. A value that is not a contract token: reject `SOURCE_URL_NOT_TOKEN`. The reject keeps the evidence |
| `doi` | R3, below |
| `arxivId`, `abstractTextRef` | `None` |
| `authors` | Each `author`, document order, `position` = index. A record with no author is valid and counted |
| `rawName` | Exact character data. Blank: reject `BLANK_AUTHOR` |
| `normalizedName` | `TextNormalization.folded(rawName)`, including trailing digits. R2: no suffix logic |
| `homonymSuffix` | `None` |
| `sourceAuthorIds` | The `orcid` attribute value verbatim, when present. It is a source assertion, not validated and not identity. Not a token: reject `SOURCE_AUTHOR_ID_NOT_TOKEN` |
| `affiliationsRaw` | Empty |
| `venueId` | `StableIds.venueIdFromName(SourceType.Dblp, folded(booktitle))` when `booktitle` exists. Several distinct `booktitle` values: reject `MULTIPLE_VENUES` |
| Other children | Counted `UNMAPPED_CHILD_ELEMENT`, per element. Not preserved in the contract |

**Reported gap.** `work-v1` has no slot for unmapped children, and `sourceAuthorIds` cannot say which source field asserted a value. Both are existing Phase 4A contract gaps. No field is added.

**R3.** For each `ee` and `url` value, call `lexicalDoi`. Distinct values are compared on `normalized`.

| Works outcome | Condition | `doi` | Counter, unit works |
|---|---|---|---|
| Populated | Exactly one distinct shaped value, and `Text.isToken` | That value | `DOI_POPULATED` |
| Multiple | At least two distinct shaped values | Absent | `MULTI_DOI_WORK` |
| Above limit | Exactly one distinct shaped value, above `Limits.MaxTokenLength` | Absent | `DOI_ABOVE_TOKEN_LIMIT` |
| Contract invalid | Exactly one distinct shaped value, within the length, not a token | Absent | `DOI_CONTRACT_INVALID` |
| None | No shaped value | Absent | `DOI_NOT_SHAPED` |

The five counters partition accepted works. Value-level counters: `LINK_VALUES_INSPECTED`, `LINK_VALUES_DOI_SHAPED`, `LINK_VALUES_LEXICAL_LEFT`. A `lexicalDoi` Left on a value is counted and is not a DOI; the same value also fails the token rule and rejects the record. Nothing here verifies a DOI or an identity.

**Provenance.** Every record: `producer` is the job name; `sources` is one `SourceRef(Dblp, snapshot, key)`; `runId`; `policyVersion = dblp-slice-v1`. No path enters a record. The manifest holds `text-normalization-v1`.

## 6. Jobs

Common: stable partitioner on the first 8 bytes of SHA-256 of the partition key. All outputs pass through reducers, so a file set depends on reducers, not splits. Named outputs through `MultipleOutputs` with `LazyOutputFormat`. Uncompressed JSONL, each line from `WireCodec.write`. Map-output compression with `DefaultCodec`. Two reducers by default.

**Reducer ordering.** Values are sorted by unsigned UTF-8 bytes of the serialized value before any decision or write. `maxGroupValues` bounds the buffer, and a breach fails the job. A secondary sort is an acceptable alternative.

| Job | Input | Map output key | Partition by | Reducer | Outputs |
|---|---|---|---|---|---|
| J01 `DblpExtractJob` | Framed records | `W\|workId`, `V\|venueId`, `R\|offset\|reason` | Whole key | W: one distinct value goes to `works` and `mentions`; byte-equal repeats count; differing values all go to `conflicts`, none to `works`. V: each distinct `(venueId, name)` goes to `venues`. R: to `rejects` | `works`, `mentions`, `venues`, `conflicts`, `rejects`, `stats` |
| J07 `PublicationTeamJob` | Published `works` | `workId` | Key | Exactly one work per key, or fail. Emit team and authorships in position order | `teams`, `authorships`, `oversize-teams`, `stats` |
| J08 `CoauthorPairExpansionJob` | Published `teams` | `workId\|mentionIdA\|mentionIdB` | `workId` only | Byte-equal repeats count as duplicates. Differing values fail the job | `pairs`, `stats` |

No combiner in any job. Authorship: `researcherId`, `resolution`, `confidence` all null. Pairs: `PairOrder.canonicalizeIds`, with positions following their mentions. Teams of 0 and 1 give no pairs. J08 streams pairs and holds no list.

**Pair budget.** After J07 is published, the driver sums `n(n-1)/2` over accepted teams from `teams/` stats, in `Long`, with `Math.multiplyExact` and `Math.addExact`. Zero-author and solo teams are included as 0. Overflow or `> maxPairsTotal` is `BOUND_EXCEEDED`, and J08 is not submitted. J08 mappers count emitted pairs against `maxPairsPerTask` and throw on breach. Nothing is partly emitted as accepted: see section 7.

## 7. Publication semantics

A failed run may leave temporary or partial physical files. Nothing deletes them, and nothing claims they are absent.

**Published** means all of the following hold for a job's output:
1. `_SUCCESS` exists.
2. `job-completion.json` exists, written after the job, holding job name, run ID, snapshot, input digests, and each output file's path, size and SHA-256.
3. Every listed file matches, and no unlisted part file exists.
4. For pair output, `run-completion.json` is also finalized, by an atomic rename from a temporary name, after J08 is verified.

`PublicationGate` is the only way to read a predecessor. J07 reads J01, and J08 reads J07, only through it. A downstream consumer must call it. Test cases: missing `_SUCCESS`, missing manifest, truncated part, extra part, wrong hash, wrong run ID, failed run with physical pair files.

Spark cannot use a Hadoop-local gate. Report this as a gap for Phase 6. Do not add a core contract here.

Existing output is refused. A partial run stays in place. A new attempt needs a new `RunId`.

## 8. Execution enforcement

**Observed wrapper.** `timeout` execs `unshare`, then `sh`, then `sbt`, then `java`. It sends SIGTERM once, with no `--kill-after`. The wrapper is preserved and is not relied on as proof of termination.

**Inner, the driver (main code).**
- The deadline clock starts before submission.
- `job.submit()` runs on a dedicated thread, bounded by the remaining deadline.
- A watchdog thread walks the run directory every 250 ms [ENG] and records the peak.

The watchdog is polled, so overshoot is possible, up to the write rate times the interval plus one walk. It is not a disk quota. On breach it requests a kill.

**Outcome types and exit codes.**

| Outcome | Exit | Meaning |
|---|---|---|
| `SUCCEEDED` | 0 | Verified and published |
| `REFUSED` | 2 | Before any job: bound, framing, encoding, entity table, existing output |
| `FAILED` | 3 | Job failure |
| `BOUND_EXCEEDED` | 4 | A run bound was hit |
| `TIMED_OUT` | 5 | Deadline passed, with the kill acknowledged by the job |
| `TIMED_OUT_KILL_UNCONFIRMED` | 6 | Deadline passed, no acknowledgement within `killGrace` |

**Kill states, always reported separately.**
- `KILL_REQUESTED`: `killJob` was called.
- `KILL_ACKNOWLEDGED`: the job reports complete. Task threads may still run. The stubborn mapper proves that.
- `KILL_CONFIRMED`: the isolated process exit was observed by its parent. Only this claims that tasks stopped.
- `KILL_UNCONFIRMED`: none of that could be shown.

**Outer, the local harness (Test classpath).** `LocalRunSupervisor` starts the pipeline in a child JVM with `ProcessBuilder`, using existing dependencies. The parent enforces the process limit: SIGTERM through `destroy`, wait `killGrace`, then `destroyForcibly`. It confirms with `isAlive` and by checking the `ProcessHandle` descendants recorded before signalling. Its result separates clean exit, `TERMINATED_AFTER_TERM`, `TERMINATED_AFTER_KILL` and `TERMINATION_UNCONFIRMED`. The child's `java.io.tmpdir` and all Hadoop paths lie in the run directory.

If a child JVM needs a build change, return BLOCKED-ON `build-engineer` with the exact failure. Do not edit the wrapper or create an infrastructure script.

Scratch paths: `hadoop.tmp.dir`, `mapreduce.cluster.local.dir`, `mapreduce.jobtracker.staging.root.dir`, `mapreduce.cluster.temp.dir` all under the run directory.

Run layout: `modules/hadoop/target/local-runs/snapshot=<label>/run=<runId>/<job>/...`.

## 9. Determinism and run manifest

Records hold no path, clock or host value. `run-manifest.json` holds: run ID, snapshot label, evidence class (required, no default: `REAL_RESERIALIZED` or `SYNTHETIC`), input path, SHA-256, bytes, offset basis, encoding, root element, DOCTYPE identifiers, entity table digest, parameters, normalization version, policy version, base commit, and a statement that the tree is uncommitted. Physical paths and times live here only. `RunId` comes from `RunIdAllocator`, or from a parameter for repeatability tests.

## 10. Counters

Group `ScholarChainIngest`, the 10 required names, unit in brackets:

| Counter | Unit | Meaning |
|---|---|---|
| `INPUT` | records | Framed direct children of the root, J01 map; input lines elsewhere |
| `ACCEPTED` | records | Passed all rules at that job |
| `REJECTED` | records | Written to `rejects` |
| `DUPLICATE` | records | Byte-equal repeats removed. J01 works, J08 pairs |
| `CONFLICT` | groups | Keys with differing values |
| `OVERSIZE_BLOCK` | blocks | Always 0 here. No blocking exists in this slice |
| `OVERSIZE_AUTHOR_TEAM` | teams | Teams above `teamReportThreshold` |
| `EMITTED_PAIR` | pairs | Pairs written by the J08 reducer |
| `MISSING_KEY` | records | Rejects for an absent `key` |
| `SCHEMA_FAILURE` | records | Contract validation failures not named by a more specific reason |

Group `ScholarChainDblp`: `REJECT_<reason>` [records]; `RECORD_TYPE_<tag>` [records]; `MENTIONS` [mentions]; `TEAMS`, `TEAMS_ZERO_AUTHOR`, `TEAMS_SOLO` [teams]; `AUTHOR_ORCID_ASSERTIONS` [mentions]; `UNMAPPED_CHILD_ELEMENT` [elements]; `SOURCE_URL_EXACT_DUPLICATE` [values]; the R3 counters; `VENUE_NAME_VARIANT` [groups].

**Invariants, tested.** J01: `INPUT = ACCEPTED + REJECTED`, using map-side counts. Accepted works = the five R3 outcomes. J07: `TEAMS` = published works. J08: `EMITTED_PAIR` = the budget sum, on success.

Maxima come from `stats` lines in the reducers, merged by the driver, since counters only add.

## 11. Gate hash protocol

Tool: `tools/gate-hash.sh <outdir> <gate> pre|post`.

**Tracked path set:** changed and untracked files from git, every tracked file under `modules/core`, `modules/hadoop`, `tests/contracts`, `tests/adversarial`, then `build.sbt`, `project/*.properties`, `project/*.sbt`, `project/*.scala`, `.scalafmt.conf` and the two input samples.

**Excluded explicitly:** `docs/agent-runs/phase-04/**`, `*/target/*`, `*/__pycache__/*`, `*.pyc`, `.variants/**`.

`pre` refuses an existing snapshot. `post` compares both path set and hashes and exits non-zero on a difference. Snapshots are never overwritten. Each run also compares the 19 pinned files with `08` and records every difference. Expected 4B2 differences in that pin: `HadoopTestWiringSpec.scala` (it lists its source tree) and `SpikeScratchContainmentSpec.scala` (L1).

## 12. Owners and scopes

| Owner | Scope in 4B2 |
|---|---|
| `hadoop-engineer` | `modules/hadoop/**`: framing, entities, parser, assembly, jobs, driver, gate, harness, module tests, `JOBS.md` |
| `test-engineer` | `tests/adversarial/hadoop/**`, `tests/contracts/**` if needed |
| `domain-engineer` | `modules/core/**`, only for a concrete defect. Then core and core212 both |
| `build-engineer` | `build.sbt`, `project/*`, only for a concrete failure. No project, dependency or ledger key |
| `code-reviewer` | Read-only, the complete 4B2 delta |
| Orchestrator | `docs/agent-runs/phase-04/phase-4b2/**` |

`text-normalization-v1`, the 4B1 wrapper, hooks and the marker do not change. No mutation run is planned.

## 13. Local runs and expected values

Expected values below were computed by a separate Python read of the tracked files, before any implementation.

| Input | Label | Records | Accepted | Rejected | Mentions | Pairs | DOI populated |
|---|---|---|---|---|---|---|---|
| `dblp-real-sample.xml` | `REAL_RESERIALIZED`, snapshot `2026-10-03` | 10 | 10 | 0 | 25 | 38 | 5 |
| `dblp-seed-works.synthetic.xml` | `SYNTHETIC`, snapshot `fixture-synthetic` | 6 | 4 | 2 `UNSUPPORTED_RECORD_TYPE` | 8 | 5 | 0 |

The fixture's `fixture.invalid` URLs hold no recognized wrapper, so they give no DOI.

## 14. Claim boundary

Local mode only. These runs may supply evidence for the "at least two real MapReduce jobs" gate item, and no more. G1 and G2 stay open. No claim about the full corpus, raw DBLP shapes, EMR, linkage yield or identity quality. All bounds are unevaluated.
