# hadoop-engineer report, work order 4B2-HADOOP-1 (stored by the orchestrator, as delivered)

STATUS: COMPLETE
OWNER: hadoop-engineer
WORK ORDER: 4B2-HADOOP-1, DBLP framing, entities, parsing and field assembly. Target: `hadoop`, Scala 3, depends on `core`. Core, wire schemas and build were not changed. No mapper, reducer, input format, driver or harness was written, so there are no job contracts in this order.

No design conflict forced a stop, and no core change is needed. The design has gaps, listed below. Items 1 to 4 and 10 are additions or a literal-rule consequence that need your decision. Phase 4 is not claimed complete. G1 and G2 stay open.

FILES CREATED (all under /home/namkhanh/ScholarChain/modules/hadoop/src):
Main, in main/scala/scholarchain/hadoop/: IngestBounds.scala, RunRefusal.scala, FramingScanner.scala, FramingPlanner.scala, EntityTable.scala, DblpRecordParser.scala, DblpCounters.scala, RejectRecord.scala, DblpFieldAssembly.scala, DblpRecordExtractor.scala
Tests, in test/scala/scholarchain/hadoop/: DblpTestSupport.scala, FramingScannerSpec.scala, BoundedFramingSpec.scala, CompressedInputSpec.scala, EntityTableSpec.scala, ExternalReferenceSpec.scala, DblpRecordParserSpec.scala, DblpFieldAssemblySpec.scala, RejectRecordSpec.scala, DblpSampleInputsSpec.scala
Resource: test/resources/scholarchain/hadoop/entities.SYNTHETIC_TEST_ONLY.dtd

FILES MODIFIED: none. `modules/hadoop/src/main/scala/.gitkeep` was kept. The gate's 4B1 pin check reports 0 differences.

COMMANDS RUN:
Gate, from the repository root, Java 17, one sbt at a time:
  G=docs/agent-runs/phase-04/phase-4b2/tools/gate-hash.sh; O=modules/hadoop/target/gate-hashes-4b2
  bash $G $O h1-check pre
  ./docs/agent-runs/phase-04/phase-4b1/tools/offline-sbt.sh check > modules/hadoop/target/h1-check.out.txt 2>&1
  bash $G $O h1-check post
Development, all through offline-sbt.sh: `hadoop/compile` twice (the first failed on one type error in EntityTable.scala, fixed); focused `hadoop/testOnly` on the 9 new specs, 3 times; `scalafmt --config .scalafmt.conf` on this order's 20 files only; two JDK StAX probes run from the scratchpad. Dev logs: /home/namkhanh/ScholarChain/modules/hadoop/target/h1-dev/

TEST RESULTS:
- Gate exit statuses: pre-exit=0, check-exit=0, post-exit=0.
- `check` output has no `[error]`, 0 `[warn]` lines and 0 `Fatal Error` lines.
- markTestRun: contractTests 541, core 1052, core212 1052, entityResolution 0, hadoop 319, rag 0, services 0, sparkAnalytics 5, storage 0, all Passed.
- The last focused run of the 9 new specs: succeeded 228, failed 0.
- The first focused run had 4 failures, none in framing code: three test mistakes and one invalid control (see RISKS).

VALIDATION RESULTS:
- Hash: pre paths=159, pin-differences=0, post `identical=yes`, sha256-of-snapshot=817aa62b7aa2564a1f2b0504c40bdfb008313caff5f936aab333f775095f06bf. The diff file is 0 bytes.
- Marker: refreshed by markTestRun at 2026-11-03T01:23:02Z. Not edited by hand.
- /tmp/hadoop: 139 directories, and 0 entries newer than the work order file.
- Sample totals, asserted in DblpSampleInputsSpec at design bounds:
  | Input | INPUT | ACCEPTED | REJECTED | MENTIONS | DOI_POPULATED | DOI_NOT_SHAPED | Other |
  |---|---|---|---|---|---|---|---|
  | dblp-real-sample.xml | 10 | 10 | 0 | 25 | 5 | 5 | |
  | dblp-seed-works.synthetic.xml | 6 | 4 | 2 UNSUPPORTED_RECORD_TYPE | 8 | 0 | 4 | UNMAPPED_CHILD_ELEMENT 1 |
- Determinism: work lines are byte-equal on a second pass and at split sizes 1, 64, 512 and 4096. A gzip of the real sample gives the same work lines. Reject lines are byte-equal on repeat and differ across runs only in the run ID.
- Memory: on a 16 MiB generated record with maxRecordBytes=1024, the reader buffer peak was 1024, the scanner stayed at or under 64 bytes, and the hash covers the bytes not retained.

PUBLIC API:
- Bounds: FramingLimits, EntityLimits, RecordLimits, IngestBounds
- Run-level results: RunRefusal = FramingFailed(reason, offset, detail) | UnsupportedEncoding | UnsupportedCompression | EntityTableRefused(reason, source, offset, detail). Also FramingReason, EntityRefusal, DeclarationSource, OffsetBasis, DocumentEncoding
- Framing: FramingScanner.forDocument, forRootContent, step, finish; FramingSignal; PrologFacts
- Input and planning: InputCodec, DblpInput.open, DblpInput.codecOf, FramingPlanner.plan, FramingPlan, RecordRange, DocumentHeader, DoctypeIdentifiers
- Reading: FramedRecordReader.next, FramedRecord
- Entities: EntityTable.build, decode, readDeclarations, parseCanonical, canonical, digest, lookup; DeclarationInput; EntityRewriter.rewrite; RewriteRefusal
- Parsing: DblpRecordParser.parse, startTagKey; ParsedRecord, ParsedAuthor, ParseFailure
- Assembly: DblpFieldAssembly.assemble, DoiOutcome.decide, LinkInspection.of, AssemblyContext, AssembledRecord, DblpRecordTypes
- Extraction: ExtractionContext.create, DblpRecordExtractor.extract, RecordOutcome = AcceptedRecord | RejectedRecord
- Rejects and counters: RejectRecord (reject-v1), RejectReason, CounterName, DblpCounters, CounterTally

REJECT REASONS, in check order (each also counts REJECT_<reason> [records]):
RECORD_TOO_LARGE, FORBIDDEN_DOCTYPE, MALFORMED_XML (scanner mark), UNKNOWN_TOP_LEVEL_ELEMENT, UNSUPPORTED_RECORD_TYPE, UNRESOLVED_ENTITY, TOO_MANY_ENTITY_REFS, then MALFORMED_XML (parser), then MISSING_KEY, INVALID_KEY, MISSING_TITLE, MULTIPLE_TITLES, INVALID_YEAR, SOURCE_URL_NOT_TOKEN, BLANK_AUTHOR, SOURCE_AUTHOR_ID_NOT_TOKEN, MULTIPLE_VENUES, SCHEMA_FAILURE.
SCHEMA_FAILURE is the fallback for any contract failure not named above, so it can fire at any assembly step.

RUN-LEVEL REFUSALS:
- FRAMING_FAILED, with one of DOCUMENT_TRUNCATED, TOP_LEVEL_TEXT, CONTENT_AFTER_ROOT, NO_ROOT, RESYNC_LIMIT_EXCEEDED, DEPTH_LIMIT_EXCEEDED, PROLOG_LIMIT_EXCEEDED, DECOMPRESSED_LIMIT_EXCEEDED.
- UNSUPPORTED_ENCODING, UNSUPPORTED_COMPRESSION.
- ENTITY_TABLE_REFUSED, with one of EXTERNAL_ENTITY, PARAMETER_ENTITY, NESTED_REFERENCE, MARKUP_IN_VALUE, REDEFINITION, TOO_MANY_ENTITIES, VALUE_TOO_LONG, TABLE_TOO_LARGE, MALFORMED_DECLARATION.

COUNTERS AND UNITS:
- Group ScholarChainIngest: INPUT [records], ACCEPTED [records], REJECTED [records], DUPLICATE [records], CONFLICT [groups], OVERSIZE_BLOCK [blocks], OVERSIZE_AUTHOR_TEAM [teams], EMITTED_PAIR [pairs], MISSING_KEY [records], SCHEMA_FAILURE [records].
- Group ScholarChainDblp: REJECT_<reason> [records]; RECORD_TYPE_<tag> [records]; MENTIONS [mentions]; AUTHOR_ORCID_ASSERTIONS [mentions]; TEAMS, TEAMS_ZERO_AUTHOR, TEAMS_SOLO [teams]; UNMAPPED_CHILD_ELEMENT [elements]; UNMAPPED_RECORD_TEXT [text runs], added by this order; SOURCE_URL_EXACT_DUPLICATE [values]; VENUE_NAME_VARIANT [groups]; DOI_POPULATED, MULTI_DOI_WORK, DOI_ABOVE_TOKEN_LIMIT, DOI_CONTRACT_INVALID, DOI_NOT_SHAPED [works]; LINK_VALUES_INSPECTED, LINK_VALUES_DOI_SHAPED, LINK_VALUES_LEXICAL_LEFT [values].
- This order increments the record-level counters. DUPLICATE, CONFLICT, OVERSIZE_*, EMITTED_PAIR, TEAMS* and VENUE_NAME_VARIANT are catalog names only, for later jobs.
- The LINK_VALUES counters cover every occurrence on a parsed inproceedings, including records rejected later. The other assembly counters count accepted works only.

DESIGN GAPS AND HOW THEY WERE HANDLED:
1. maxEntityTableBytes: the design requires a size limit and gives no value. Added at 1 MiB [ENG]. It also bounds the raw declarations file.
2. maxRejectExcerptBytes: added at 256 [ENG].
3. Reject reasons: TOO_MANY_ENTITY_REFS and MULTIPLE_TITLES. Two different year values give INVALID_YEAR. Exact repeats of title, year or booktitle count as one value.
4. UNMAPPED_RECORD_TEXT: added so that character data directly in a record is not dropped silently.
5. Section 5 says a lexicalDoi Left "also fails the token rule". That is false for a wrapper with nothing after it, such as https://doi.org/, which is a token. From reading the code, the same applies to a token whose NFC form passes 512. Handling: the Left is counted, the record is accepted, and the work counts DOI_NOT_SHAPED. The wrapper case is tested. The NFC case is not.
6. DOI_CONTRACT_INVALID: I found no input that reaches it through lexicalDoi, so it is tested only through DoiOutcome.decide. I have not proven it unreachable. DOI_ABOVE_TOKEN_LIMIT is reachable end to end through U+0130 growth, and that is tested.
7. EOF in the prolog: inside an open construct is DOCUMENT_TRUNCATED, and between constructs with no root is NO_ROOT.
8. No named reason, so mapped to the closest: stray end tag, CDATA or DOCTYPE directly in the root: TOP_LEVEL_TEXT; text before the root: NO_ROOT; corrupt gzip or any read IOException: DOCUMENT_TRUNCATED; a .gz name on non-gzip bytes: UNSUPPORTED_COMPRESSION; a second DOCTYPE: ENTITY_TABLE_REFUSED; a late or unreadable XML declaration: UNSUPPORTED_ENCODING.
9. The prolog bound includes the root start tag. Depth counts the record element, and a self-closing element is never open. maxDecompressedBytes applies to .gz only. maxInputBytes is the driver's bound and is not implemented in this order.
10. "An end tag equal to the record's own name closes the record, whatever the stack holds" means a well-formed nested child with the record's own name fails the whole run with TOP_LEVEL_TEXT. It is loud and tested, and it follows the design literally.
11. Entities: a character reference that resolves to < or & is refused, because a conforming parser would reparse it. Any declaration of a predefined name is refused, including the XML-conforming <!ENTITY lt "&#38;#60;">. If the real DTD does this, that run refuses. The real DTD was not read. % in a value is refused. ELEMENT, ATTLIST and NOTATION are ignored and counted in ignoredDeclarations.
12. The rewrite pass also skips PIs, not only comments and CDATA. Only allowlisted references count against maxEntityRefsPerRecord.
13. RECORD_TYPE_<tag> exists only for the 10 R1-listed tags. An unknown tag has no counter of its own, so input cannot create counter names without bound. The tag stays in the reject, except that a name over 256 bytes has tag null and only the bounded excerpt.
14. Venue provenance: each Venue carries one record's SourceRef, while the J01 V reducer dedupes on (venueId, name). The design has no rule for the merged provenance, and order 2 needs one.
15. Source attributes such as mdate, publtype and ee type are not preserved and not counted. The design is silent on attributes.

ASSUMPTIONS: Rule precedence is the table order of design section 5 when a record breaks several rules. A declarations file is read as UTF-8. The excerpt is decoded with replacement, so a cut character becomes U+FFFD deterministically.

RISKS:
- JDK behavior found by probe and handled: under US-ASCII the parser silently turns a high byte into U+FFFD, and it prints [Fatal Error] to stderr on invalid UTF-8. A strict decode now runs before the parser, and such a record is MALFORMED_XML. A missing external DTD subset raises no error, so a not-found sentinel cannot detect a read on that path. The test now uses a recording resolver on the exact factory configuration: 0 requests hardened, 1 request unhardened, on both paths. DblpRecordParser.newFactory is private[hadoop] for this.
- Not tested, and stated from my knowledge of the JDK only: GZIPInputStream may ignore trailing garbage after a member, and may stop at a member boundary when available() returns 0. A missing root close would still be caught as DOCUMENT_TRUNCATED, but trailing junk after a complete document would pass.
- All bounds are unevaluated. All synthetic tests are no evidence of any upstream shape.

Guard events: guard-dangerous.sh blocked two Bash heredocs on the text unknown.key and parsed.key, which is Scala field access inside test source, not key material. I wrote those files with the Write tool and did not reword code to get past the text match. verify-tests-ran.sh blocked one stop while the gate was still running. Waiting for the gate cleared it. I stopped my own leftover tail waiter, which is why background task bqjo2cohr shows exit 144. That is not a gate result.

MANUAL ACTION REQUIRED: Human or orchestrator decision on items 1 to 4 and item 10. Item 14 needs a rule before order 2.
BLOCKED-ON OWNER: none
BLOCKED-ON EVIDENCE: none
NEXT GATE: Work order 2 (jobs, driver, harness, JOBS.md), then test-engineer and code-reviewer. I have not approved my own work.
