# 4E re-consultation: hadoop-engineer (verbatim report) (stored verbatim by the orchestrator)

Extracted byte-exact from the agent's SubagentHandback report.

````text
STATUS: COMPLETE
OWNER: hadoop-engineer
WORK ORDER: 4E re-consultation, hadoop-engineer section of docs/agent-runs/phase-04/next-slice-4e/08-reconsult-order.txt. Build variant: modules/hadoop, Scala 3 against `core`. Every core or contract change below belongs to domain-engineer and must suit both `core` and `core212`.
FILES CREATED: none
FILES MODIFIED: none
COMMANDS RUN: none. I used Read only (Grep and Glob were not available). I read nothing under datasets/cache/**.
TEST RESULTS: none run
VALIDATION RESULTS: Every code claim below cites the file and line I read.

ITEMS (ADOPT / AMEND / REJECT)

**A1, level-by-level blocking: ADOPT, with three amendments.**
1. **The side input is held as key hashes.** The level-(i−1) `oversize-keys` file keeps the full key text, for audit. The level-i mapper loads only the SHA-256 of each key, which is 32 B per entry: 10,000 keys take about 320 KiB of heap. Holding the text itself would be up to 10,000 × 4,096 B × 2 for UTF-16, about 80 MiB. The file is limited by `maxSideInputBytes` and hash-checked against the previous level's job completion. A mismatch is INTEGRITY `SIDE_INPUT_CHANGED`.
2. **Level input.** "Input for level i ≥ 1" means each (subject, oversize parent key) pair. A subject with several parent keys contributes once per oversize parent. The mapper reads every J05s side, recomputes the level-(i−1) keys, and passes on only those whose hash is in the set.
3. **Byte overflow is not oversize.** If the buffered sides go past `maxBlockBytes` before `maxBlockSize` is reached, the run is BOUND_EXCEEDED `MAX_BLOCK_BYTES`. It must not switch to the oversize path, because then a run parameter would change a policy outcome and break domain's rule that oversize means memberCount > maxBlockSize.

How it streams:
- The members of a scope arrive in ascending subjectId order, because subjectId is the last field of the key. So the oversize digest can be streamed as ExactMemberDigest.Builder does (ExactIdentifiers.scala:291-299).
- No-block outcomes are sent from the mapper under `N␀subjectId␀family␀level` and written by a reducer, so output does not depend on split size.
- All three levels always run. An empty level-0 `oversize-keys` writes no part file, and the next level then routes nothing. This keeps the completion's job list fixed.

**A2, every block published: ADOPT.** The output grows by one line per singleton key, linear in subjects × keys. EXPANDED and SINGLETON blocks list their members.

**A4, identifier attachment: AMEND.**

*J05i keys.* The partition scope is `ns␀value`, and the full key is one of:
- `ns␀value␀0`: the J04 G group;
- `ns␀value␀1␀st␀snap␀0`: the K conflict;
- `ns␀value␀1␀st␀snap␀1␀recordId␀0`: the M conflict;
- `ns␀value␀1␀st␀snap␀1␀recordId␀1␀observationId`: an observation.

U+0000 is the smallest byte, so every record sorts before the observations it scopes (as in JOBS.md:680). K conflicts have a null recordId and M conflicts carry one (ExactIdentifiers.scala:1165-1167), so each kind sits at its own scope level.

*Memory and checks.* The reducer holds only three IDs (the current group, K and M) and the counts of each scope, so memory is O(1). A hot value takes linear time (RR14). The checks are all INTEGRITY:
- a group or conflict with no following observation is `ORPHAN_EXACT_RECORD`;
- an observation count in a scope that differs from the record's `memberCount` or `observationCount` is `EXACT_COUNT_MISMATCH`.

Digests are not recomputed, because the scope is not in observationId order. They stay bound at rest through the file hashes.

*How a mention observation finds its work record.* This is the join key of J05s:
- The observation's `source` is the single SourceRef of the origin record (ExactIdentifiers.scala:395; JOBS.md:697). For a MENTION, that origin is the work: DBLP paths are relative to work-v1 (ExactIdentifiers.scala:367-370), and OpenAlex assertions carry (OPENALEX, snapshot, bare W) (JOBS.md:471).
- So J05s keys every input by (sourceType, snapshot, recordId) taken from that SourceRef. It never parses `workId`, because the `scw1:` fallback cannot be parsed back (SourceRecords.scala:239-241).
- The work line must carry exactly one SourceRef equal to (source, snapshot, `sourceRecordId`) (SourceRecords.scala:246-248). Otherwise INTEGRITY.
- A MENTION observation's subjectId must be one of the work's mentionIds, and a WORK observation's subjectId must equal its workId. Otherwise INTEGRITY `OBSERVATION_SUBJECT_NOT_IN_RECORD`. This check binds the mention to its record, which RR15 left to the file hashes at rest.
- An observation whose work line is missing is INTEGRITY `ORPHAN_OBSERVATION`.

*J05s order and memory.* Within one record the order is the work line, then S conflicts (which name their record and subject, ExactIdentifiers.scala:1165), then the attached observations. Memory is the work line plus its observations, bounded by `maxGroupBytes`. Past that the run is BOUND_EXCEEDED.

*Required amendment.* The claim that "no feature is INDETERMINATE" is false when J03 rejected a record. A `TOO_MANY_OBSERVATIONS` record emits no observation (JOBS.md:677, 701), so its subjects would wrongly read as MISSING. Replacement text: "The candidate run is REFUSED `IDENTIFIER_REJECTS_PRESENT` when the identifier completion's `rejectedRecords` > 0 (JOBS.md:783)." The alternative is that J05s reads J03 `rejects`, which carry the recordId (JOBS.md:701), and the affected features keep a status for it. That alternative would bring INDETERMINATE back, so it needs ER and domain.

**A7, fragment bound: AMEND.**
- The bound for a pair is: max(1, C) for R1, where C is `blockingMaxContextKeysPerMention`; plus `maxKeysPerSubject` for each multi-value identifier family (RX, RW, WX); plus 1 for each single-key family (W1, W2, W3). A pair lands in at most one routed level per parent key, so these are the true maxima. Fragments above the bound are INTEGRITY.
- Reducer memory must not scale as bound × the two sides. The reducer keeps the side bytes of the first fragment and compares later fragments by streamed hash. Per fragment it holds only the blockId, so memory is about bound × 80 B plus two `maxSummaryBytes`.
- Replace "BOUND_EXCEEDED, never shortened" with J04's oversize pattern (JOBS.md:724). Up to a run parameter `maxInlineBlockIds` (proposed 32), `blockIds` are inline. Above it the list is empty, `blockCount` and `blockDigest` stay, and `sourcesPointer = blocks-by-candidate:<mc1>` resolves to a published `candidate-block-links` output. This is a domain change to C1.
- Reason: a 30-author paper whose R1 key is oversize shares about 29 R1C blocks. 29 blockIds plus the feature catalog already pass 4,096 B, so with A7 as written, ordinary data would fail the run.
- If domain declines, keep A7 as written, and write in JOBS.md the number of blocks that makes a run fail.

**A8, run-parameter values: AMEND.**
- **Adopted as written:** maxOversizeKeys 10,000 per level; maxOverflowSubjects 10,000; maxSideInputBytes 64 MiB; maxWorkDirBytes 256 MiB; deadline 180 s per job (JOBS.md:774).
- **maxSummaryBytes → 256 KiB.** A work side lists every author's family name. At about 11 B a name, 64 KiB is reached near 6,000 authors, which is a plausible size for the largest CoRR teams. A side above the limit stays BOUND_EXCEEDED.
- **maxCandidateLineBytes → 8,192 and maxPairsTotal → 5,000.** The catalog of about 40 features takes roughly 2.4 KB, and identifiers and provenance about 0.6 KB. So 4,096 B leaves room for only about 14 blockIds.
- **Projection.** 5,000 pairs × 4 copies × 8 KiB is 156 MiB, which leaves about 100 MiB for fragments and the other outputs. The two checks then bind at similar sizes.
- **Fragment bytes** are exact: 2 × Σ_b (|O_b|·bytes(D_b) + |D_b|·bytes(O_b) + overhead), from the per-block, per-source side byte sums in `stats`.
- **Shuffle** is counted uncompressed, although the map output is DefaultCodec-compressed under the run directory (JOBS.md:16, 21). That is a conservative upper bound.
- **Harness process limit.** Seven jobs at 180 s each is 1,260 s, which exceeds the 600 s harness limit (JOBS.md:192). `LocalCandidateRunner` needs `--process-limit-seconds` at 1,500, which is a harness value. Otherwise a healthy run ends with exit 7.

**A9, J06b as a reduce job: AMEND.**
- **Emission.** Under the left subject the mapper emits the full staged line. Under the right subject it emits only a marker holding the candidateId. This halves the J06b shuffle, and the projection counts 1 full line plus 1 marker.
- **Reducer, per subject.** The order is the subject marker from J05s, then the overflow flag from the side input, then the candidates.
  - A candidate (l, r) is kept only when neither l nor r is in the overflow set. It is written from l's scope, and r's status is an O(1) lookup in the set.
  - It counts RECORDS_WITHOUT_CANDIDATE: NO_CROSS_SOURCE_PARTNER (no staged candidate), OVER_CAP, and ALL_PARTNERS_WITHHELD.
  - Memory is O(1) per scope.
- **Fanout.** J06a's `fanout` stays, because the overflow set has to exist before any candidate is written.

**A10, counters and compression: ADOPT.** Every job has the 9 README-1161 counters of `ScholarChainIngest`: INPUT, ACCEPTED, REJECTED, DUPLICATE, CONFLICT, OVERSIZE_BLOCK, EMITTED_PAIR, MISSING_KEY and SCHEMA_FAILURE. Map output uses DefaultCodec (JOBS.md:685).

**Simplifying the chain: REJECT, keep all seven jobs.**
- J05i and J05s group by different keys, (ns, value) and the record, so they cannot merge.
- A K conflict has no recordId, so an oversize K conflict can be resolved only by value scope.
- The group IDs that A5 requires come only from J04.
- Merging the three levels brings back the phantom counting that A1 removes.
- J06b needs the full overflow set before any candidate is written.
- The only safe reduction is to skip empty levels. I advise against it, because the completion's job list would then depend on the data.

**Counters per job.** The 9 Ingest counters are included in every job, and every name is under 64 characters.

| Job | Counters | Total |
|---|---|---|
| J05i | INPUT_OBSERVATIONS, INPUT_GROUPS, INPUT_CONFLICTS_K, INPUT_CONFLICTS_M, ATTACHED_GROUP, ATTACHED_CONFLICT_K, ATTACHED_CONFLICT_M, SINGLE_SUBJECT_VALUES | 17 |
| J05s | INPUT_DBLP_WORKS, INPUT_SOURCE_WORKS, INPUT_ATTACHED, INPUT_CONFLICTS_S, SIDES_WORK, SIDES_MENTION, ATTACHED_CONFLICT_S | 16 |
| J05-Li | KEYS_<F> ×7; NOBLOCK_<OUTCOME>_<F>, only where the outcome applies (26 names); BLOCKS_<DISPOSITION> ×4; PARENT_MEMBERSHIPS_IN; PARENTS_WITH_KEYS | 47 |
| J06a | PAIR_FRAGMENTS, WITHIN_SOURCE_PAIRS_NOT_EMITTED, EXCLUDED_<RULE> ×3, CANDIDATES_MENTION, CANDIDATES_WORK, FANOUT_SUBJECTS | 17 |
| J06b | KEPT, WITHHELD_PAIR, CANDIDATE_OVERFLOW, SUBJECTS_WITH_CANDIDATE, RECORDS_WITHOUT_CANDIDATE_<REASON>_<KIND> ×6 | 19 |

The J05-Li count includes `SUBJECTS_IN`. Membership counts per family and disposition come from the `stats` lines, which are pure functions of their scope, not from counters, because those would pass the 64 budget.

**Driver invariants each job can compute** (a failure is INTEGRITY):
- **J05i:**
  - ACCEPTED = the identifier completion's `observations`;
  - INPUT_GROUPS = its `groups`;
  - INPUT_CONFLICTS_K + M + the S lines = its `conflicts`.
- **J05s:**
  - SIDES_WORK = the work lines;
  - SIDES_MENTION = the J01 `mentions` lines + the J02 `mentions` lines;
  - INPUT_ATTACHED = J05i ACCEPTED.
- **J05-Li:**
  - Σ_f KEYS_f = Σ of block members in `stats`;
  - the `coverage` lines = memberships + Σ NOBLOCK;
  - OVERSIZE_BLOCK = the `oversize-keys` lines = the oversize blocks;
  - for i ≥ 1: PARENT_MEMBERSHIPS_IN(i) = the members of OVERSIZE_REKEYED blocks at level i−1, and that also equals PARENTS_WITH_KEYS + NOBLOCK_{NO_FALLBACK_KEY, CONTEXT_KEY_OVERFLOW, TOO_MANY_KEYS} at level i;
  - every EXPANDED or SINGLETON block has members ≤ maxBlockSize.
- **J06a:**
  - PAIR_FRAGMENTS = 2 × (Σ over EXPANDED blocks of |D_b|·|O_b| − EXCLUDED);
  - EMITTED_PAIR + DUPLICATE = PAIR_FRAGMENTS/2;
  - the staged lines = EMITTED_PAIR;
  - Σ of the fanout values = 2 × EMITTED_PAIR.
- **J06b:**
  - KEPT + WITHHELD_PAIR = EMITTED_PAIR;
  - KEPT = the `candidates` lines;
  - CANDIDATE_OVERFLOW = the overflow set = the overflow lines;
  - SUBJECTS_WITH_CANDIDATE + Σ RECORDS_WITHOUT_CANDIDATE = SIDES_WORK + SIDES_MENTION.

ASSUMPTIONS:
- J01 work lines carry exactly one SourceRef equal to (DBLP, snapshot, `sourceRecordId`). I read this for J02 (JOBS.md:471) but not in the J01 code.
- A J04 K conflict covers every observation in its scope (JOBS.md:720).
RISKS:
- J05i and J05-L0 take linear time on a hot value or key (RR14).
- A giant team can still exceed maxSummaryBytes, which ends the run BOUND_EXCEEDED, an explicit outcome.
- Without A7's oversize pattern, an ordinary large team fails the run.
MANUAL ACTION REQUIRED: none
BLOCKED-ON OWNER: none. Dependencies:
- domain-engineer: the A7 oversize `blockIds` pattern in C1, and the A4 refusal or status choice;
- entity-resolution-engineer: the meaning of the R1 levels behind the A7 bound.
BLOCKED-ON EVIDENCE: none
NEXT GATE: The orchestrator revises 06, and code-reviewer re-reviews it.
````
