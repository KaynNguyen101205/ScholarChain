# 4E design consultation: hadoop-engineer (verbatim report) (stored verbatim by the orchestrator)

Extracted byte-exact from the agent's SubagentHandback report.

````text
STATUS: COMPLETE
OWNER: hadoop-engineer
WORK ORDER: Design consultation 4E (read-only), docs/agent-runs/phase-04/next-slice-4e/02-design-consultation-order.txt, "hadoop-engineer" section and shared constraints. Build variant: modules/hadoop, Scala 3, against `core`. I propose no core212 change. Any shared core change it implies has to compile in both variants (domain-engineer).
FILES CREATED: none
FILES MODIFIED: none
COMMANDS RUN: none. I used only Read. I did not have Grep or Glob, so I found files by their known paths. I read nothing under datasets/cache/**. The two tracked samples are in datasets/samples/**.
TEST RESULTS: none run (the order forbids it)
VALIDATION RESULTS: not applicable. The citations below are file:line from my own reading.
ASSUMPTIONS:
- A1. J02 `works` lines carry their mentions inline, because work-v1 has an `authors` field (SourceRecords.scala:257), and J01 works do the same (JOBS.md:656). I did not check the J02 assembler.
- A2. D1 is still open, so J04 output is not consumed until it is ruled (JOBS.md:731). Everything that depends on J04 is marked conditional.
- A3. Key families, ladders, features, exclusions and the missing-value rule belong to entity-resolution-engineer. This design treats them as plug-in pure functions.
- A4. MatchCandidate, the ID formulas and the feature representation belong to domain-engineer (C1).
RISKS:
- R1. A hot key in the count pass goes to one reducer: memory stays constant, time grows linearly (as RR14, JOBS.md:827).
- R2. Directed emission in J06 doubles the shuffle.
- R3. The candidate gate reopens three upstream protocols on every read, which costs more re-hashing (RR13, JOBS.md:826). The refusal is permanent if an upstream is deleted (RR17, JOBS.md:830).
- R4. Adding a `PublicationRefusal` case could break a test that lists every enum value.
- R5. A per-coauthor key family is quadratic on giant teams unless ER bounds it.
- R6. With D4-A, a local run has to supply placeholder bucket names.
MANUAL ACTION REQUIRED: The human rules on D1 and D4 and chooses the cap semantics (§3). No other action.
BLOCKED-ON OWNER: none for this consultation. Implementation depends on entity-resolution-engineer (families, ladders, scope, features, J04 use, cap semantics, D1) and domain-engineer (C1 records and IDs, D4/C7 fields, the field wording).
BLOCKED-ON EVIDENCE: JOBS.md:731; ConfigComponents.scala:51-53; 01-requirements-and-current-state.md:49-52.
NEXT GATE: The orchestrator merges the three consultations, then code-reviewer reviews the design.

DESIGN

0. Summary
I recommend a new run kind, the "candidate run", with three jobs: J05a BlockKeyCount, J05b BlockRoute and J06 CandidateJoin. A fourth job, J05s SubjectSummary, is added only once D1 lets J03/J04 output be consumed. Nothing is excluded from blocking as "matched". Oversize blocks are found by counting first and routing second, and nothing is silently truncated. Each part is explained below.

1. Run kind, inputs, gates, "unmatched"
- **New run kind.** The driver is `CandidatePipeline` and the runner is `LocalCandidateRunner`. I recommend against extending the identifier run, for three reasons:
  - `identifier-run-completion-v1` requires exactly J03 then J04 (JOBS.md:783). Extending the run would change accepted bytes and the `openIdentifier` gate.
  - `UpstreamRoles.consumed` and `.read` are specific to J03 (IdentifierPublication.scala:76-87).
  - A separate run lets blocking be re-run with new bounds or a new policy without re-running J03/J04.
- **Cost:** one more hop in the gate chain.
- **Upstream roles** (one run per role at most, sorted by role, as in IdentifierPipeline.scala:328-345):
  - DBLP_EXTRACT, through `openDblpExtract`. J05 reads J01 `works`, with mentions inline. J01 `mentions` are counted only.
  - SOURCE_NORMALIZE, through `openSource` plus the outcome rule (`openUpstream`, IdentifierPipeline.scala:364-371). J05 reads J02 `works`. It reads `associations` and `institutions` only if ER keeps an institution-ID affiliation family.
  - IDENTIFIER, through `openIdentifier` (JOBS.md:789). J05 reads J03 `observations` and J04 `conflicts`, conditional on D1.
  - The strict outcome rules are those of JOBS.md:659-661 and 789: SUCCEEDED, exit 0, COMMITTED, published=true.
- **Upstream binding:**
  - The identifier run's recorded upstreams (`UpstreamRecord`, IdentifierPublication.scala:34-45) must equal the DBLP and source runs given, field by field: role, runId, snapshot, normalized runDir, and the three hashes. Otherwise the run is REFUSED `UPSTREAM_SET_INCONSISTENT` before any write.
  - The pre-scan and the size bounds work as in IdentifierPipeline.scala:373-439.
  - The upstreams are opened again after each job and before staging, as U2 to U4 in IdentifierPipeline.scala:441ff. Any change is FAILED `UPSTREAM_CHANGED`.
  - The evidence class is derived, as in JOBS.md:667.
- **"Unmatched" (README 2227):**
  - Phase 4 matches nothing. J04 groups are identifier agreement, not identity (JOBS.md:650), and the human confirmed the conflicts as structural signals only (30-human-gate.md:30). So every published subject is eligible for blocking.
  - Not visible at all: rejected or conflicted J01 records and conflicted J02 bundles (JOBS.md:814-815). These are recorded as losses, not as "matched".
  - Excluding agreement-group members would be a hidden decision. On the tracked samples it would remove all 5 OpenAlex works, because all 5 are in cross-source DOI groups (27-dispositions-and-handoff.md:57). No cross-source work candidates would be left.
  - ER may choose an alternative: exclude non-conflicted agreement members from probabilistic families, and emit them through an EXACT_ID family instead. That would be a versioned ER policy, and it is a dependency on ER (Q4).

2. J05: subjects, keys, count then route
- **Subjects:**
  - MENTION, taken from the work-v1 `authors`. The coauthor context is in the same line, so no join is needed.
  - WORK.
  - Each subject has a summary: subjectId, kind, source, snapshot, workId, position, normalizedName (usable for blocking, SourceRecords.scala:128-130), title, year, venueId, raw affiliations, coauthor keys, identifier keys and conflict flags. It is bounded by `maxSummaryBytes`.
  - Venue is DBLP-only today, because OpenAlex `venueId` is None (JOBS.md:465).
- **J05s, conditional on D1.** OpenAlex author IDs exist only in assertions; `sourceAuthorIds` is `[]` (JOBS.md:467). So identifier keys need a reduce-side join by subjectId of three inputs: works, J03 observations, and the inline members of J04 conflicts.
  - An oversize conflict lists no members (JOBS.md:724). Its flag is UNKNOWN and counted, never false.
  - The shared-identifier feature is the intersection of the two subjects' identifier keys, so J04 groups are not read at all.
  - Until D1 is ruled, J05s is omitted and summaries are built in the mapper.
- **Key contract** (the key text belongs to ER):
  - Each family gives an ordered ladder of at most L levels. L is a code constant per policy version; I propose 3.
  - Each level must refine the one before: the members of key k(i+1) are a subset of the members of k(i).
  - A family may give several keys per subject.
  - A subject has at most `maxKeysPerSubject` distinct keys per family, each at most `maxKeyBytes`.
  - Fields are separated by U+0000, as in JOBS.md:680.
- **J05a BlockKeyCountJob:**
  - The mapper emits `(f␀i␀key␀subjectId, empty)` for every level of every family.
  - The partition scope is `f␀i␀key`, and the reducer counts distinct subjects in constant memory, as J04's pass A does (JOBS.md:724).
  - Outputs: `block-sizes`, one line per key; `oversize-keys`, the keys with a count above maxBlockSize, with their counts; `stats`; `rejects`.
  - Per (subject, family) outcomes are TOO_MANY_KEYS and KEY_TOO_LONG. Neither drops the subject's other families.
  - `OVERSIZE_BLOCK` = the number of `oversize-keys` lines. The driver takes the largest observed blocking group (README 1172) from `stats`.
- **Driver gate:** the `oversize-keys` line count must not exceed `maxOversizeKeys`. Otherwise the run is BOUND_EXCEEDED and J05b is not submitted.
- **J05b BlockRouteJob:**
  - Mapper setup loads J05a's published `oversize-keys`, using the paths and hashes in J05a's job completion. It re-hashes while loading, and a mismatch is INTEGRITY `SIDE_INPUT_CHANGED`.
  - Each (subject, family) is routed to the lowest level whose key is not oversize. The other outcomes are OVERSIZE_NO_FALLBACK (no value for the next level), OVERSIZE_LAST_LEVEL and NO_KEY.
  - The mapper emits `(B␀f␀i␀key␀subjectId, summary)` and `(V␀subjectId␀f, coverage)`.
  - Reducer, B keys: it buffers at most maxBlockSize distinct members. More is INTEGRITY `BLOCK_COUNT_MISMATCH`. It writes `blocks` (n ≥ 2, members inline) and one `stats` line per block, singletons included.
  - Reducer, V keys: `coverage`, one line per (subject, family).
  - Oversize keys are never emitted, so no oversize key ever forms a reducer group after the count pass. That is the strategy README 2245 asks for, not a bigger reducer.

3. J06 CandidateJoinJob
- **Before submission:**
  - The driver sums n(n-1)/2 over the J05b `stats` in exact Long arithmetic, as for J07 (JOBS.md:85). A total above `maxPairsTotal` is BOUND_EXCEEDED.
  - The projected bytes (pairs × `maxCandidateLineBytes`, plus the shuffle estimate) must fit the remaining `maxWorkDirBytes`. Otherwise BOUND_EXCEEDED, and J06 is not submitted.
- **Mapper:**
  - It reads one block line, at most `maxBlockBytes`, and streams a nested loop without building a list (the J08 style, JOBS.md:93).
  - It applies ER's exclusions (same record; same-work mentions; same source if ER says so) and counts each rule.
  - It emits each kept pair twice, directed: `(a␀b, frag)` and `(b␀a, frag)`. A fragment holds family, level, key, blockId and both summaries.
  - More than `maxPairsPerTask` is BOUND_EXCEEDED.
- **Reducer, scope = the first ID:**
  - Partners arrive in byte order, and equal partners are merged. More than families × maxKeysPerSubject fragments for one pair is INTEGRITY. Summaries that are not byte-identical are INTEGRITY `MEMBER_SUMMARY_MISMATCH`.
  - It writes the candidate only when a < b, in unsigned UTF-8 order (`PairOrder`, JOBS.md:93).
  - `blockKeys` is the sorted, distinct list of every (family, level, key, blockId) that produced the pair.
  - `DUPLICATE` = fragments − distinct pairs.
  - The fanout of a (its distinct partners) is exact and counted in constant memory.
- **Per-mention cap** (`blockingMaxCandidatesPerMention`). ER chooses between:
  - (i) **Fail closed (my recommendation):** a fanout above the cap writes a signal naming the subject and its count, and the run is BOUND_EXCEEDED with nothing published.
  - (ii) **Report only:** a `fanout-exceeded` record plus `OVERSIZE_MENTION_FANOUT`, with every candidate still published.
  - Top-k selection is not offered, because it needs a score, and scores belong to Phase 5.
  - The field text "Most candidates kept per author mention" (ConfigFields.scala:503) reads as truncation. I ask domain-engineer to reword it.
  - Works have no C7 field (domain or ER to decide).
- **Features:** computed once per pair by ER's pure functions, wherever D1 puts them, and stamped with the policy label.
- **Memory:** the mapper holds one block (`maxBlockBytes`). The reducer holds the fragments of one pair plus O(1) per scope.
- **Directed emission:** it doubles the shuffle, as J03's double emission does (27-dispositions-and-handoff.md:107). Without it, exact fanout would need another job.

4. Failure model and publication
- **Failure model:** as in 4D (JOBS.md:699). INTEGRITY is typed and FAILED, and it takes precedence over bound signals. The catalog is reused, plus `BLOCK_COUNT_MISMATCH`, `SIDE_INPUT_CHANGED`, `MEMBER_SUMMARY_MISMATCH` and `SUBJECT_ID_COLLISION` (a C-family check, as in JOBS.md:677 and 681).
- **Rejects:** only bound rejects, in a hadoop-local `candidate-reject-v1` with no paths, offsets or clocks.
- **Publication:** the accepted protocol, re-implemented on the reused primitives.
  - Names: `candidate-run-completion.json`, `_….tmp` and `_….revoked`, as in IdentifierPublication.scala:15-19.
  - Manifest `candidate-run-manifest-v1`. Outcome `candidate-run-outcome-v1`, with `candidatePublished`, `candidateRunCompletion`, `evidenceClass`, `failureReason`, the policy label, the resolved bounds and the configuration provenance.
- **The completion record:**
  - It lists exactly the run's jobs and the upstreams with their hashes.
  - Its counts are checked against LF counts of `blocks`, `coverage`, `oversize-keys`, `candidates` and `rejects`, from bytes whose hash equals the listed one.
- **Gates:** a private in-run check and a public `openCandidate`, which applies the outcome rule and reopens every upstream.
- **`open`:** it refuses the new job names as `CANDIDATE_GATE_REQUIRED`. This is one additive branch and enum case, as in 4D (PublicationGate.scala:46-49; 30-human-gate.md:35).
- **Guarantees:** re-proved as C-G1 to C-G17 by the slice's own specs, with seams (afterCount, afterRoute, beforeStage, beforeFinalSample, afterCommit). G11 and RR12 are carried.

5. Determinism and counters
- **Determinism:**
  - No combiner, and values sorted by unsigned bytes (JOBS.md:12-14).
  - Classes C1 to C6 as in JOBS.md:797, plus upstreams given in any order. The order of the side input does not matter.
  - blockId = H(policy, family, level, key) and candidateId = H(policy, kind, a, b). The exact formulas are domain's (C1).
  - No path or clock in any record.
  - Doubles are rendered canonically (domain).
- **Counters:** a closed catalog from code constants, at most 64 user counters per job (JOBS.md:735), with a budget spec.
  - J05a: INPUT, ACCEPTED, REJECTED, OVERSIZE_BLOCK, MISSING_KEY (subjects with no key in any family), SCHEMA_FAILURE, KEYS_<FAMILY>, OVERSIZE_KEYS_L<i>.
  - J05b: ROUTED_<FAMILY>, UNBLOCKED_<OUTCOME>, BLOCKS, SINGLETON_BLOCKS.
  - J06: PAIR_FRAGMENTS, DUPLICATE, EMITTED_PAIR (= candidates), CANDIDATES_<KIND>, CANDIDATES_CROSS_SOURCE, EXCLUDED_<RULE>, OVERSIZE_MENTION_FANOUT.
- **Driver invariants:**
  - For each family: subjects = ROUTED + UNBLOCKED.
  - Σ block members = Σ ROUTED.
  - PAIR_FRAGMENTS = 2 × (Σ n(n-1)/2 − EXCLUDED).
  - EMITTED_PAIR + DUPLICATE = PAIR_FRAGMENTS / 2.

6. Preservation
- **What changes:**
  - New files only.
  - One additive branch in `PublicationGate`.
  - A new JOBS.md section.
  - `UpstreamRoles` is untouched, and a new `CandidateUpstreams` is added beside it.
- **Proof:**
  - P1: byte-identity of every other accepted hadoop file.
  - P3: DBLP, J02 and identifier runs before and after, compared with zero differences (pattern of 27-dispositions-and-handoff.md:58).
  - All existing suites pass in `sbt check`.
- **D4-A:** under D4-A, core changes, but no accepted Hadoop pipeline loads `ConfigLoader` (01-requirements-and-current-state.md:50), so no accepted output changes.

7. How the bounds reach the job under each D4 option
- **D4-A (recommended): narrow.**
  - `Component.Hadoop` adds only the two blocking paths (ConfigComponents.scala:398-405 and 107-124; the README and test table at 57-69).
  - The runner takes a required `--config`, and the driver receives a typed `HadoopConfig`.
  - The driver records `configVersion` and `flatten` (ConfigComponents.scala:21-28) in the manifest and the completion, and passes the values to tasks as job-configuration keys.
  - The no-defaults rule stays enforced by the loader and the defaults test (scholarchain-defaults-v1.conf:8-12).
  - Cost: a local run needs placeholder bucket names.
- **D4-B: the whole `matching` section.**
  - A Phase 4 run would then need Phase 5 thresholds, which are unevaluated, and decision fields would appear in Hadoop's typed configuration. I recommend against it.
- **D4-C: run parameters.**
  - `CandidateBounds` has two required fields with no `design` value anywhere, unlike IdentifierBounds.scala:68-84. The CLI flags are mandatory, and specs pass explicit values.
  - The values are validated against the C7 ranges (ConfigFields.scala:490-507).
  - Cost: two sources of truth.
- **Under every option,** the resource bounds stay run parameters, as RR9 (JOBS.md:642): maxOversizeKeys, maxKeysPerSubject, maxKeyBytes, maxSummaryBytes, maxBlockBytes, maxPairsTotal, maxPairsPerTask, maxCandidateLineBytes, maxWorkDirBytes and the deadline.

8. What the samples can show, and what needs synthetic fixtures
- **Real samples:**
  - DBLP: 10 works and 25 mentions (dblp-real-sample.xml:3-87); 7 DAC and 3 IGARSS works; 10 distinct years; 4 numeric homonym suffixes; 1 ORCID.
  - OpenAlex: 5 works and 19 mentions. 18 of the 19 have raw affiliations; DBLP has none.
  - Each OpenAlex work is the same paper as a DBLP work (DOI-allowlisted, so by construction).
  - Real shape differences between the two sources:
    - 4 OpenAlex names are initials only (for example "N. Matsuda");
    - one year differs, 2002 against 2003;
    - one title is truncated ("CLIMBER");
    - DBLP titles end with a period;
    - one apostrophe is curly in OpenAlex and straight in DBLP.
  - At most C(44,2) = 946 mention pairs and C(15,2) = 105 work pairs exist.
  - Exact candidate counts depend on ER's keys. They must come from test-engineer's independent expected-value script.
  - With an artificially small maxBlockSize, the real data can show the oversize path: for example, the DAC venue key with 7 works.
  - The samples show logic only. They are not skew, scale or linkage quality.
- **Synthetic fixtures are needed for:**
  - hot and common-name keys at every ladder level;
  - ladder exhaustion, and missing fallback values;
  - the same pair produced by several families;
  - a fanout above the cap;
  - every budget refusal;
  - giant teams under a coauthor family;
  - side-input and upstream changes at U2 to U4;
  - an identifier run bound to other upstreams;
  - oversize conflicts;
  - Unicode and separator ordering;
  - empty input;
  - every determinism class.

Dependencies:
- **entity-resolution-engineer:**
  - the families, key text and ladders, and the bound on coauthor keys for giant teams;
  - the pair scope and exclusions;
  - the features and the missing-value rule;
  - how J04 evidence enters, and the EXACT_ID option;
  - the cap semantics, (i) or (ii);
  - D1.
- **domain-engineer:**
  - MatchCandidate, and whether `coverage` or blocks become core contracts that Phase 5 reads;
  - the blockId and candidateId formulas;
  - canonical feature rendering;
  - the D4 fields, and the wording of the field at ConfigFields.scala:503.
````
