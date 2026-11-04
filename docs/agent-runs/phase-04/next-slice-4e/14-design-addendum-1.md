# 4E design addendum 1 (orchestrator)

**Status: PROPOSAL.** This addendum amends `12-proposed-design-r1.md` to answer the re-review in `13` (code-reviewer, REQUEST_CHANGES, eight findings: two MEDIUM, six LOW). The design is `12` as amended here, and where the two disagree this addendum wins. Nothing here is approved.

## A-1. Block links pass through J06b (finding 1)

- **J06a writes links to staging.** For a pointer-form candidate, J06a writes its links to the internal output `links-staged`, not to a consumer output. Each staged link line carries the candidate's `leftId`, so J06b can route it.
- **J06b routes candidates and their links together.** Under the left subject it emits the staged candidate with key `subject␀1␀candidateId␀0` and each of its links with key `subject␀1␀candidateId␀1␀blockId`. Each candidate's links therefore arrive right after the candidate.
- **J06b publishes links only for kept candidates.** The reducer writes `links` exactly for the candidates it keeps. Links of withheld candidates are counted as `WITHHELD_LINK` and never published.
- **New invariants:**
  - published `links` lines = Σ `blockCount` over the kept pointer-form candidates;
  - `links-staged` lines = published links + WITHHELD_LINK.
- **New in-run checks** (see A-5). For each J06b part file, the `candidates` and `links` files are read in step:
  - every link names a pointer-form candidate in the same part;
  - every pointer-form candidate has exactly `blockCount` links;
  - those links' digest equals `blockDigest`.

## A-2. Implementation ownership and order (finding 2)

| Step | Owner | Work | Gate before the next step |
|---|---|---|---|
| 0 | factory-engineer | The D1 path refinement in `docs/agents.md`, as text, after the human decides D1 | Human ratification, then a session restart. **No implementation step starts before this.** |
| 1 | entity-resolution-engineer | `modules/entity-resolution/policy/blocking-key-v1.md` and `candidate-features-v1.md`, frozen from `12` §3 as amended by `09`: token rule, stopwords, families, ladders, `rootKeyText`, outcomes, catalog, kinds, allowed statuses, missing rules, binding | code-reviewer read-only review of the policy documents |
| 2a | domain-engineer | Core: the C1 records, IDs, `scholarchain.blocking`, `CandidateSide` and its codec, C7/D4, descriptions, the six example configs (A-3), core specs, goldens and `modules/core/tools/gen_candidate_goldens.py` | Core and core212 tests only, recorded in a unique gate directory. The full `sbt check` waits for 2b |
| 2b | test-engineer | The paired config order: `ConfigFixtures`, `ConfigComponentContractSpec`, `ConfigContractSpec` and `ConfigEnvironmentContractSpec`. Also the independent expected-value script `tests/contracts/tools/candidate_expected.py` and contract vectors, written from the step 1 documents and not from step 2a code | The one `sbt check` after 2a and 2b |
| 3 | entity-resolution-engineer | Read-only consult review of 2a against the step 1 documents. The D1 refinement requires it before code-reviewer | Consult verdict |
| 4 | code-reviewer | Read-only review of 1, 2a, 2b and 3 | APPROVE |
| 5 | hadoop-engineer | The candidate run: seven jobs, `CandidatePipeline`, `LocalCandidateRunner`, `openCandidate`, the `PublicationGate` branch, the local profile fixture, module specs (gate, finalization, determinism, counter budget, seams) and the JOBS.md section | Focused hadoop tests, then `sbt check` |
| 6 | test-engineer | Adversarial tests under `tests/adversarial/**`, including the `HadoopTestWiringSpec` list entries, and the independent demonstration expectation, using the step 2b script against the committed upstream outputs | Exact pass and fail report |
| 7 | orchestrator | Gates in unique directories under `modules/hadoop/target/4e/<gate>/`; the P3 preservation runs and the demonstration runs (a) and (b); evidence under `docs/agent-runs/phase-04/phase-4e/` | Zero differences against the expectations |
| 8 | code-reviewer | Final read-only review of the whole delta | APPROVE |

These steps write nothing: 0 before ratification, 3, 4 and 8.

## A-3. Example configuration files (finding 3)

The new field goes into all six example files under `modules/core/src/test/resources/config/`:
- `complete-v1`
- `bad-types-v1`
- `blank-values-v1`
- `secret-looking-v1`
- `missing-version`
- `wrong-version`

Each gets a **valid** value, so every existing problem-set assertion stays exactly as it is. Two examples: `ConfigLoaderSpec.scala:184-187` still sees exactly thirteen bad values, and `:218-222` still sees its exact blank set. domain-engineer confirms each assertion when implementing. A new invalid or missing case for the field gets its own fixture and its own assertion.

## A-4. Counter total (finding 4)

- **J05-Li total.** `11` gives 26 `NOBLOCK_<OUTCOME>_<F>` names, which makes 49 J05-Li user counters, not the 47 that `12` states. Derived from the outcome rules in `12` §3 instead, there are **23** names:
  - `NO_KEY` for each of the 7 families;
  - `KEY_TOO_LONG` for each of the 7 families;
  - `TOO_MANY_KEYS` for the 6 families other than R1C;
  - `NO_FALLBACK_KEY` for R1 and W3;
  - `CONTEXT_KEY_OVERFLOW` for R1.

  With the 9 README counters, the 7 `KEYS_<F>`, the 4 `BLOCKS_<DISPOSITION>`, `PARENT_MEMBERSHIPS_IN`, `PARENTS_WITH_KEYS` and `SUBJECTS_IN`, the J05-Li total is **46**.
- **Who fixes the final list.** hadoop-engineer derives the final list from the policy table. The budget spec checks the measured total, which must be at most 64, not either figure.
- **J06b.** It gains `WITHHELD_LINK`, for a total of 20.

## A-5. Cross-record checks with bounded memory (finding 5)

- **Where the cross-record checks run.** They run in the **in-run check** before the commit, as streaming merges over files that are aligned by part and scope. Each merge holds O(1) state per part.
  - **Level jobs.** In each part, the reducer wrote the membership lines of `coverage` and the `blocks` records in the same scope order. So each block's membership lines precede it, their count equals `memberCount`, and their digest equals `memberDigest`. The `block-input` lines form a subsequence of that part's EXPANDED mixed-source blocks.
  - **J06b.** The links checks of A-1.
- **What is guaranteed by construction instead.** Each fragment's blockId comes from a hash-chained `block-input` line. Each `exactGroupId` comes from a hash-chained J05i attachment. These are covered by tests rather than re-resolved against the full block set, which would need memory that grows with subjects × keys.
- **The public gate `openCandidate`** applies the hash, LF-count and completion rules of 4D. It binds the published bytes to the content the in-run check verified, and it does not repeat the merges.

## A-6. Candidate line size (finding 6)

- `exactGroupIds` and `exactConflictIds` stay inline and are not bounded by `maxInlineBlockIds`.
- A candidate whose line would exceed `maxCandidateLineBytes` (8,192 B) is **BOUND_EXCEEDED `CANDIDATE_LINE_TOO_LARGE`**. This is an explicit run failure, never a shortened line.
- The arithmetic, at about 72 B per ID: features about 2.4 KB, plus IDs and provenance about 0.6 KB, plus 32 inline block IDs about 2.3 KB. That leaves about 2.8 KB, which is room for about 38 group and conflict IDs combined.
- New entries:
  - **R-13.** A subject in more than about 38 exact groups and conflicts fails the run. The fix would be a later inline or pointer form for these lists.
  - **§5.3** gains this row.
  - **§9** gains the adversarial case of a pair just below and just above the limit.

## A-7. J05s keys for S conflicts (finding 7)

J05s keys each input by (sourceType, snapshot, recordId), as follows:
- **Work lines and attached observations:** from their single SourceRef.
- **S conflicts:** from the conflict's own `sourceType`, `snapshot` and `recordId` scalars. An oversize S conflict has empty `provenance.sources` (ExactIdentifiers.scala:1174), but its scalars remain (:1165).

## A-8. Source-break wording (finding 8)

In `12`, the D4 text and R-9 read: "`MatchingConfig` (a public `final case class`) changes both positional construction and extraction. `HadoopConfig` cannot be constructed outside core (`make` is `private[config]`, ConfigComponents.scala:116-124), so its break is the case-class extractor's arity." The rest of the D4 text is unchanged.

## A-9. The SIDES_MENTION invariant (re-review assumption)

- **The checked invariant.** SIDES_MENTION is checked against the number of inline authors in the work lines J05s read.
- **The cross-check against the `mentions` line counts of J01 and J02.** hadoop-engineer first establishes, from the J01 and J02 code, that those counts equal the inline authors.
  - If they do, the cross-check is an INTEGRITY check.
  - If they do not, the counts are reported in the outcome and not checked.

## Addendum 1, part 2: answers to the delta check `16`

These sections, A-10 to A-16, answer `16` (code-reviewer, REQUEST_CHANGES: one MEDIUM finding and six LOW). Sections A-1 to A-9 above are unchanged, except that A-4's wording is corrected in A-15.

## A-10. The closed list of edits to existing files (16 finding 1)

This is the only exception set. It applies to the "do not change accepted behavior" constraint in `15` and to the P1 byte-identity proof in `12` §9. Every other tracked file must stay byte-identical. New files are additive, and they are listed in each step report.

**Hadoop (step 5)**
- `modules/hadoop/src/main/scala/scholarchain/hadoop/PublicationGate.scala`: one additive refusal branch in `open` for the seven candidate job names, and one enum case, `CandidateGateRequired`, with wire value `CANDIDATE_GATE_REQUIRED`, next to `IdentifierGateRequired` at line 49.
- `modules/hadoop/JOBS.md`: one new section appended at the end. Existing text is unchanged.

**Adversarial tests (step 6)**
- `tests/adversarial/hadoop/src/test/scala/scholarchain/adversarial/hadoop/HadoopTestWiringSpec.scala`: list entries only.

**Core (step 2a)**
- `domain/Ids.scala` and `domain/StableIds.scala`: additive only.
- `config/ConfigFields.scala`: the new field, the reworded description, and `all`.
- `config/ConfigProblem.scala`: the `ConfigBounds.MaxContextKeysPerMention` constant (line 74 holds the `ConfigBounds` object).
- `config/ConfigModel.scala`: the new field in `MatchingConfig`, and the new `BlockingBounds`.
- `config/ConfigComponents.scala`: the matching builder, the Hadoop sections, `HadoopConfig`, and the Scaladoc row.
- Test resources under `src/test/resources/config/`:
  - `README.md`;
  - the six example configs listed in A-3.
- `src/test/resources/domain/README.md`: additive notes for the new vectors only.
- Specs: `ConfigTestSupport.scala`, `ConfigComponentSpec.scala` and `ConfigDefaultsSpec.scala`.
- Any further core spec that hard-codes a field count. domain-engineer finds these with the grep in `10` A12 step 7 and lists them in the step report. The reviewer at step 4 accepts or rejects each one.

**Contract tests (step 2b)**
- `tests/contracts/src/test/scala/scholarchain/contracts/ConfigFixtures.scala`
- `ConfigComponentContractSpec.scala`
- `ConfigContractSpec.scala`
- `ConfigEnvironmentContractSpec.scala`

**Deviations.** A step that has to change a file not on this list stops, returns BLOCKED-ON, and names the file. The orchestrator then extends the list in a new record, and that extension is reviewed. P2 still holds: no existing core golden or ID vector changes.

## A-11. Build variant per step (16 finding 2)

- **Step 2a** is the only shared `core` and `core212` source.
- **Steps 2b and 6** write `contractTests` and the `tests/adversarial` projects, which are Scala 3 test code against `core`, plus standard-library Python.
- **Step 5** is `modules/hadoop`, Scala 3 against `core`.

`15` is corrected to match.

## A-12. Link lines in the projection (16 finding 3)

The J06a pre-submission projection adds:

> L × `maxLinkLineBytes` × 3

The three copies are `links-staged`, the J06b shuffle, and the published `links`. L is at most Σ_b |D_b|·|O_b|, which the driver already computes.

There is one new run parameter, `maxLinkLineBytes`, set to **512 B**. That holds two IDs, the family, the level and provenance, with headroom. A link line above it is BOUND_EXCEEDED.

## A-13. Residual risk RR-4E-1: construction instead of resolution (16 finding 4)

Candidate `blockIds` and `exactGroupIds` are not re-resolved at rest against the full `blocks` and J04 sets. Their correctness rests on three things:
- the hash-chained `block-input` and attachment lines;
- the per-part merges in A-5;
- tests.

**This is a residual risk.** It goes into `12` §7 as R-14, and into the new JOBS.md section as an RR entry. A later bounded-memory join that resolves these IDs could retire it.

## A-14. Adversarial cases for links (16 finding 5)

Step 6 and `12` §9 gain these cases:
- a withheld pointer-form candidate, whose links must not be published;
- a link count injected through a seam that does not equal `blockCount`;
- a link digest injected through a seam that does not equal `blockDigest`;
- an orphan link, meaning a candidateId that is absent, or that names an inline-form candidate.

## A-15. Wording of A-4 (16 finding 6)

In the A-4 list, the `TOO_MANY_KEYS` line now reads:

> `TOO_MANY_KEYS` for every family except R1, whose multi-key level R1C is governed by `CONTEXT_KEY_OVERFLOW`. R1's L0 and L1 levels give one key each.

The count stays 6, and the totals do not change.

## A-16. SIDES_MENTION (16 finding 7)

This replaces A-9. JOBS.md:37 for J01 and JOBS.md:505 for J02 state that each published work's mentions are written to `mentions`. So the following is an unconditional INTEGRITY check:

> SIDES_MENTION = J01 `mentions` lines + J02 `mentions` lines = the inline authors of the work lines read

hadoop-engineer confirms this against the code at step 5.

## Addendum 1, part 3: the LOW findings of `17` (code-reviewer, APPROVE)

### A-17. ConfigLoaderSpec

A-10's core spec list also names `modules/core/src/test/scala/scholarchain/config/ConfigLoaderSpec.scala`. Three changes are allowed there:
- the new path in `requiredPaths` (:17);
- the field count, 46 becoming 47, at :48;
- one new row in the `bounds` table (:376-400) for the range of the new field.

### A-18. `maxLinkLineBytes`

The design value becomes **1,024 B**. At step 5, hadoop-engineer measures the largest staged link line and reports it.

The parameter belongs in two tables of `12`:
- the §6 run-parameter table;
- the §5.3 row "`maxBlockBytes`, … `maxCandidateLineBytes`", where exceeding it is BOUND_EXCEEDED.

The A-12 projection uses this value.
