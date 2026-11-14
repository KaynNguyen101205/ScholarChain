# Contract specification `match-decision-v3` (the `decidedAt` successor of `match-decision-v2`)

| Item | Value |
|---|---|
| Label | `match-decision-v3`, the schema version written in every record's `schemaVersion`. This file specifies the contract's semantics. It is not a scoring label, a resolution label or an evaluation label. |
| Owner | `entity-resolution-engineer` owns these semantics (`docs/agents.md`, path refinements: the `match-decision` contracts "in every version"). `domain-engineer` owns the code, serialization and stable IDs, in shared `modules/core` source for both build variants, `core` (Scala 3) and `core212` (Scala 2.12), with no version-specific source root, under an `entity-resolution-engineer` consult review before `code-reviewer`. `hadoop-engineer` owns any J10 or J11 adoption (§6). This file defines no Scala. |
| Status | **DRAFT, not effective.** No run writes, reads or binds this contract. Nothing here changes `match-decision-v1`, `match-decision-v2`, `provenance-v1`, `decision-run-completion-v1`, `decision-run-outcome-v1`, J10, J11, any accepted policy, freeze `er-evaluation-freeze-v1` (SHA-256 `2ccedbb59625e4fc593f74a651ead8c76520a0ba8659a0abcff8a827d24c2fad`) or the published held-out report. Acceptance would be a human edit of this Status row alone, and the acceptance record would cite the SHA-256 of the resulting bytes. Acceptance would make the contract available. It would not adopt it anywhere: §6 lists what adoption requires. |
| Authority | Work order 5A-ER-DECIDEDAT (record `772`) under human order record `768` item 3: "For `decidedAt`, respect the frozen contract and implement an additive successor if required." Requirement R-B10 (record `558`). Gap record `564`: "No timestamp in md2 (md1 had `decidedAt`)". Decision SD-5 (`scoring-decision-sheet.md`, record `609` §2): "the run-level timestamp ... Preserve frozen md2/RR contracts." |
| Written against (exact bytes) | `modules/core/src/main/scala/scholarchain/domain/MatchDecisionV2.scala` `78f57310d40aae7cf3fc6e040e63d5a5eb1212514784716848a96d9b7a32c849`, equal to its pin in freeze `2ccedbb5` (`code.scorerSources`). `ResolutionIds.scala` `0a1c6ef2faea78a3b7a5b4ce3666f81a975dc5fc01b2776a601e49657f9bb544`. `SourceRecords.scala` (`provenance-v1`) `933b633828c760324da2853ced993affea4aa6a19dddc3a77ea1fce79cc2c5be`. `researcher-resolution-v1.md` (RR, ACCEPTED) `d537eacdb6ce12a20fde78641c1ed4e344361cffc95a3cbdfa6168d78debfe53`. `match-scoring-v1.md` (MS, ACCEPTED) `447f264a731075634741b746cd26b10f26cd97710511db639cb043db08905594`. `er-evaluation-v1.md` (EV, ACCEPTED) `514c0e019028ec9aaa01edb2f83ac962ef8059a28cc1e86df989b4759d9038f4`. `scoring-decision-sheet.md` `7098422ce3344fb38519c2a418f56e6ccd4cb390c41e15bc014abdd583e77232`. `modules/hadoop/JOBS.md` `46f0640df488ea30b3793cae079b285877ef0efcdfa7561229246bd0e5f49a5b`. |
| Inputs not read | No gold-set file, return file, card, `pool/` file, private evaluation directory or real run output was opened to write this file. No label-derived number appears here. |
| Revision | **D4** (work order 5A-ER-876-B, record `887`): wording only, for review record `886` finding F8. It corrects the D3 change-log statement on adoption gates and points §6 item 4 to §9 (change log). Still DRAFT. D3 (work order 5A-ER-876, record `879`, item B) added §9, the human decisions of record `876` item 3 on O-1 to O-4, and pointed §1, §6, §7 and §8 to it; its SHA-256 was `e82a01bdfe58d3c802d131e808d3404771be80031663126768cf98a671c49982`. D2's SHA-256 was `8f32c6f8a440eedc7b49ee6a72993519d69d2664953e12a436e5c146a82931ae`. |

## 1. Ruling on R-B10

R-B10 (record `558`): "Each decision preserves its source ID, candidate target, features, rules fired, versions, confidence, reason codes, timestamp and run ID."

**Ruling: R-B10 read at the record level requires an additive successor. The existing SD-5 mapping stays in force for every `match-decision-v2` run, including the frozen evaluation.**

1. A `match-decision-v2` record has no time member, and neither does its `provenance-v1` (MS §7.2). Its time is reachable only indirectly. The record names its run through `provenance.runId`. That run's Hadoop-local `run-outcome.json` (`decision-run-outcome-v1`) records `startedAt` and `endedAt`. That file is not a member of the decision contract, and `decision-run-completion-v1` does not list it among the files it hash-binds. A decision line copied away from its run directory, as R-B11's export and the Phase 7 loaders will do, then has no timestamp of its own. Record `564` therefore classified R-B10 as partial (P). This specification agrees with that classification.
2. SD-5 is a human decision, and it remains the correct reading for `match-decision-v2`. The frozen evaluation (freeze `2ccedbb5`, EV §2 "Timestamp in reports") and the published report use it, and nothing here reopens either. The run-level `startedAt` and `endedAt` measure when the run executed. They are not a per-record member.
3. `match-decision-v2` cannot gain a member. RR §9.1 ("Freeze rule") freezes its member set, member order, nullness, `md2` formula and canonical encoding, and freeze `2ccedbb5` pins `MatchDecisionV2.scala` by exact bytes. Closing R-B10 at the record level therefore needs a new schema version. This file specifies it as `match-decision-v3`. It is additive: every `match-decision-v2` member keeps its name, position, type, nullness, value rules and canonical text, and v3 adds exactly one member, `decidedAt`.
4. This ruling creates no obligation to adopt v3 in Phase 5. Adoption is the separate human decision of §6. **(D3)** The human has decided to keep the run-level reading for Phase 5, so R-B10 is recorded as Partial (§9, O-1).

## 2. The `match-decision-v3` record

### 2.1 Members

A `match-decision-v3` record has exactly 25 wire members, in this one canonical order:

`schemaVersion`, `decisionId`, `subjectKind`, `leftId`, `rightId`, `outcome`, `matchPath`, `candidateId`, `decisionPolicyVersion`, `dblpSnapshot`, `openalexSnapshot`, `inputDigest`, `rulesFired`, `reasonCodes`, `features`, `score`, `thresholdSetVersion`, `adjudicationRef`, `exactGroupIds`, `exactConflictIds`, `citedDecisionIds`, `anchorObservationIds`, `anchorGroupId`, **`decidedAt`**, `provenance`.

This is `MatchDecisionV2.Members` with `decidedAt` inserted immediately before `provenance`. `provenance` stays last, as in every other record contract and as in `match-decision-v1`, whose last three members are `decidedAt`, `runId` and `provenance`.

### 2.2 Unchanged members

For each of the 24 members shared with `match-decision-v2`, every rule of RR §3.1 and of `MatchDecisionV2.validate` and its codec at the pinned bytes applies unchanged and per kind. This covers presence, JSON type, nullness, value grammar, list order and distinctness, the per-kind structure for `MENTION_MENTION`, `WORK_WORK` and `MENTION_RESEARCHER`, the canonical `score` text from the same renderer, and `provenance-v1`. Two members need explicit statements:

- **`schemaVersion`** is the string `match-decision-v3`. It is the only shared member whose value differs from v2.
- **`decisionId`** is still the `md2` ID, computed by `ResolutionIds.matchDecisionV2Id` over `subjectKind`, `leftId`, `rightId` (stored order), `dblpSnapshot`, `openalexSnapshot`, `decisionPolicyVersion` and `inputDigest`. It keeps the prefix `md2:` and the type `MatchDecisionV2Id`. `citedDecisionIds` keeps the element type `MatchDecisionV2Id`. **`decidedAt` enters neither the ID nor any digest.** `md2` already excludes the RunId (RR §9 #3, D-6), so a decision's identity is a function of its inputs and not of its run. The run's time is excluded for the same reason. One decision written as v2 and as v3 therefore has one ID.

### 2.3 `decidedAt`

**Meaning.** `decidedAt` is the **declared decision time of the run that wrote the record**, meaning the run named by `provenance.runId`. It is an instant that the run's operator declares as a run parameter before the run starts, and it is bound to that run. **Every record of one run carries the same value.** It is not a measurement of when a reducer computed a record. A producer never reads a wall clock to fill it, per record or per run. The run's measured execution interval remains `startedAt` and `endedAt` in that run's `run-outcome.json` (§2.4).

**Format.** A JSON string of exactly 20 ASCII bytes matching `[0-9]{4}-[0-9]{2}-[0-9]{2}T[0-9]{2}:[0-9]{2}:[0-9]{2}Z`. It is UTC with second precision, has no fractional part, uses an upper-case `T` and `Z`, and has no offset. In addition:
- `java.time.Instant.parse(v).toString` equals `v`. This rejects impossible dates such as `2026-02-30`, hour `24` and leap second `60` (which `Instant.parse` folds to `:59`, so the round trip differs). It also rejects any text that the JDK would print differently. Both build variants use the JDK's `java.time` on JDK 17, so they decide alike.
- The instant is at or after `1970-01-01T00:00:00Z`.

The value is never normalized. A producer refuses a non-conforming value. It never truncates, rounds or reformats one. A decoder refuses a line whose `decidedAt` does not conform, for example `2026-11-12T10:00:00.000Z`, `2026-11-12T10:00:00+00:00`, `2026-11-12t10:00:00z` or `null`. Such a line is not a decision record.

**Nullness and kinds.** `decidedAt` is required and non-null on every subject kind. On `MENTION_MENTION` and `WORK_WORK` it is the declared decision time of the decision run (J10). On `MENTION_RESEARCHER` (derived, RR §6.3) it is the declared decision time of the resolution run that derives the record (J11 under a successor of RR, §6 item 3). Structure fixes only the format. It fixes no ordering between records.

**Determinism.** A decision line is a function of the run's inputs and declared parameters, which now include the declared decision time. So:
- two runs over the same inputs with the same RunId and the same declared decision time write byte-identical lines (C1, R = 1 against R = 2, and "independently rebuilt chains" in `JOBS.md` J10);
- two such runs that differ only in the declared decision time write lines that differ only in the `decidedAt` member, and their v2 projections (§2.5) are byte-identical.

**Rejected sources.** Each of these was considered and rejected:
- A per-record wall clock. It breaks byte identity across replays, which the order forbids.
- The run's own `startedAt` copied into each line. It is a wall-clock reading, so a C1 replay with the same RunId would write different lines.
- A time derived from an upstream run, such as the candidate run's `endedAt`. A rebuilt chain has new upstream times, so its lines would differ, contrary to the rebuilt-chain identity in `JOBS.md` J10.
- A time derived from the RunId. RunIds carry no time.

### 2.4 Relation to Dc and to the run-outcome times

- **Dc (`decision-run-completion-v1`) is unchanged** and gains no member. It is frozen (RR Appendix A.3) and pinned by freeze `2ccedbb5`. Dc already hash-binds every listed decision file by SHA-256 and byte count, so `decidedAt`, which is inside those bytes, is bound to the run through Dc without a Dc change.
- **The run invariant, `decidedAt ≤ startedAt`.** In every committed run that writes v3, `decidedAt` is at or before that run's `startedAt`, which is recorded in `run-outcome.json` and in the run manifest, compared as instants. A run never declares a decision time in its own future. `endedAt` is not compared further, since `startedAt ≤ endedAt` already holds. **No lower bound is imposed.** A replay or a rebuilt chain must be able to reuse an earlier declared time, as §2.3 "Determinism" requires, so `decidedAt` may predate upstream runs and the run's own start by any amount. It is therefore a declared attestation bounded above by the measured start, and never evidence of when the computation happened. Reports must present it that way (§7).
- **The run manifest records the declared value** (§6 item 5). This gives an operator-visible record before any line exists. The lines, bound by Dc, remain the authoritative carrier.

### 2.5 The v2 projection and the lift

The codec provides two pure, total-on-valid-input functions. They are the only cross-version operations.

- **v2 projection.** For a valid v3 record `r`, `v2(r)` is the `match-decision-v2` record with the same 24 shared members, with `schemaVersion` set to `match-decision-v2` and `decidedAt` dropped. Its canonical bytes are exactly what the frozen v2 encoder writes for those members. The projection always succeeds, because every v2 rule is a v3 rule.
- **Lift.** For a valid v2 record `d` and a conforming instant `t`, `v3(d, t)` is the v3 record with `d`'s 24 members and `decidedAt = t`. It succeeds exactly when `t` conforms to §2.3. `v2(v3(d, t)) = d` holds byte for byte, and `v3(v2(r), r.decidedAt) = r`.
- **Same decision across versions.** A v2 record and a v3 record denote the same decision content exactly when the v3 record's v2 projection is byte-identical to the v2 record.
- These functions are for comparison and for producers. No tool publishes a projected or lifted record as a run of the other version. A v2 run is never relabeled as v3, and a v3 run is never relabeled as v2 (§3).

## 3. Reader rules

1. **v2 lines are still read, as before.** `MatchDecisionV2.readLine` and every gate that uses it (RR §2.1, J10's in-run check, J11, the pair review-queue run, the frozen evaluator) are unchanged. Under them a v3 line is not a decision record, because its `schemaVersion` differs and it has a 25th member. Under RR that is X-7, with X-4 where it was the candidate's only line. This is the frozen behaviour, and it is intended: no reader bound to v2 silently accepts v3.
2. **v3 lines are read by a v3 line reader only.** `MatchDecisionV3.readLine` returns Right exactly when the bytes, LF excluded, are strict UTF-8, decode under every rule of §2, and are the canonical encoding of the decoded record (decode, then encode, gives the same bytes), mirroring `MatchDecisionV2.readLine`. It does not accept a v2 line.
3. **A version-dispatching reader** may exist for consumers that must accept both, such as R-B11 export, the Phase 7 loaders, or a successor evaluator. It reads `schemaVersion` first, then applies exactly one of the two line readers, and it returns the version together with the record. It never fills `decidedAt` for a v2 record. A v2 record has no `decidedAt` (absent, not null), and a consumer that needs a time for it uses the SD-5 mapping and labels it as the run-level `startedAt`/`endedAt` interval.
4. **Mixed runs are refused.** One decision run (or resolution run) publishes lines of exactly one schema version. A run whose listed lines mix v2 and v3 is not a valid run. A v3 run whose lines carry more than one `decidedAt` value is also not a valid run. A reader that binds a run refuses either case before reading any rule-level value. Suggested codes, final names being the implementing owner's: `MIXED_DECISION_SCHEMA` and `MIXED_DECIDED_AT`. An empty run (no lines) carries no version evidence in its lines, so its version is the one its producer's configuration declares (§6 item 5).
5. **Across runs.** A consumer that reads several runs may hold v2 runs and v3 runs side by side, each uniform. It compares decisions across versions only through §2.5. Under RR D-6, two records with one `md2` ID and different bytes are a collision (X-12). A successor of RR that can meet one decision in two runs must compare v2 projections for D-6, so that a different `decidedAt` alone is never reported as a collision. Within one run, rule 4 already makes `decidedAt` uniform.

## 4. Code obligations for `domain-engineer` (after acceptance, under consult review)

This section is a requirement on the implementation. It is not an implementation, and nothing is implemented under order `772`.

- **New file(s) only**, in shared `modules/core/src/{main,test}/scala`, compiled and tested by both `core` (Scala 3) and `core212` (Scala 2.12), with no version-specific root. **No byte of any file pinned by freeze `2ccedbb5`** (`code.scorerSources`, including `MatchDecisionV2.scala`, `ResolutionIds.scala`, `SourceRecords.scala`, `DecisionRunCompletion.scala`, `PairReviewQueueItem.scala`, `IdHash.scala` and `Values.scala`) **and no file pinned by MS "Inputs, pinned" or §6 changes.** Any helper the v3 codec needs lives in the new file(s). Every work order for this code states the build variants it targets and the compatibility requirement (CLAUDE.md, "Scala compatibility").
- A record type `MatchDecisionV3` with `schemaVersion = "match-decision-v3"` and `Members` as in §2.1. Its validator equals the v2 validator on the shared members plus the §2.3 format rule. Its encoder and decoder use the v2 encodings for the shared members and give canonical bytes. It provides a `readLine` as in §3 rule 2, the projection and lift of §2.5, and a version-dispatching line reader as in §3 rule 3.
- **Producers** mirror the v2 producers, each taking a `decidedAt` and refusing a non-conforming one with a Left and never throwing. The intended J10 path is the lift `v3(d, t)` of a record `d` that a scoring function already produced and validated, so v3 adds no scoring semantics.
- **Feature tests, in both variants:** round trip and canonical bytes; member order; each rejected `decidedAt` form in §2.3 (fractional seconds, offset, lower-case `t` or `z`, leap second, impossible date, pre-epoch, null, absent, number); a v2 line refused by the v3 reader and a v3 line refused by `MatchDecisionV2.readLine`; `decisionId` equal to the `md2` formula and independent of `decidedAt`; projection and lift identities, including a v2 golden line equal to the projection of its lifted v3 line; the dispatching reader on both versions and on an unknown `schemaVersion`; and a check that every freeze-pinned file still hashes to its pin.

## 5. What this specification does not change

`match-decision-v1`, `match-decision-v2` and their codecs; RR and its Freeze rule; MS and its §7 and §7.2; LA; EV; `decision-run-completion-v1`; `decision-run-outcome-v1`; `pair-review-queue-item-v1`; J10 and J11 behaviour, their accepted sets and their Production configuration; freeze `2ccedbb5` and every pin in it; the committed real J10 and J11 runs; and the published held-out report. A J10 run under the accepted MS writes `match-decision-v2` today and keeps doing so.

## 6. What adopting v3 in J10 would require (not done now)

Each item is a separate gate. None is authorized by order `768` or `772`.

1. **Acceptance of this file** by a human acceptance record citing its exact SHA-256, after a `code-reviewer` review.
2. **The v3 codec** (§4) by `domain-engineer`, with an `entity-resolution-engineer` consult review and then `code-reviewer`, and `sbt check` passing.
3. **A successor of RR** (for example `researcher-resolution-v2`). RR §9.1 says that any change to which decision lines decode "needs `match-decision-v3` together with a successor label of this file". Under the accepted RR, J11 refuses every v3 line (§3 rule 1), so a v3 decision run cannot be resolved. The successor must: read v3 decision runs (and state whether it also reads v2 runs); write derived `MENTION_RESEARCHER` records as v3, with the resolution run's own declared decision time; carry §3 rules 4 and 5, including D-6 on v2 projections; and state whether a derived record's `decidedAt` must be at or after the `decidedAt` of every decision it cites. That last check is deterministic, because both values are in bound inputs. This file recommends it. **(D3) Required by the human (§9, O-3):** the successor RR must carry this chronology check.
4. **A successor scoring label** (for example `match-scoring-v2`). MS's accepted bytes map its output onto `match-decision-v2` (§7, "needs no change to `match-decision-v2`") and state that "under this label, the decision timestamp is the decision run's time" (§7.2). A J10 run writing v3 under `match-scoring-v1` would therefore not be "under this label". The successor may copy every rule, weight, threshold, reason code and rule ID unchanged and change only the output mapping. However, its label is field 1 of `inputDigest` (MS §7.1) and is written into `decisionPolicyVersion` and `provenance.policyVersion`, so **every decision under it gets a new `inputDigest` and a new `md2` ID**. Its decisions are new decisions, not re-encodings of the frozen ones. A label-free bridge is available: for every candidate of one candidate run, compare `outcome`, `matchPath`, `rulesFired`, `reasonCodes`, `features`, `score`, `thresholdSetVersion` and `adjudicationRef` between a `match-scoring-v1` run and a successor run. That check uses no label. Whether equality lets the published report describe the successor was put to the human as O-4 and is decided in §9: it does not (§9, O-4; §7 item 3).
   *Alternative, not recommended:* a human could rule that the output contract lies outside MS's label semantics and let `match-scoring-v1` write v3. That ruling would contradict the accepted text of MS §7 and §7.2, so this file does not propose it. **(D3) Not chosen:** the human requires a successor scoring label for any v3 adoption (§9, O-2).
5. **J10 (`hadoop-engineer`):**
   - A required run parameter for the declared decision time, with no default and no clock fallback.
   - The run is REFUSED (`INVALID_PARAMETER`, nothing written) when the value does not conform to §2.3, or when it is later than the `startedAt` value that the run will record. The comparison must use that very value, so §2.4's invariant holds in every committed run. How J10 orders its clock read is the owner's choice.
   - The value is recorded in the run manifest. A member change of the Hadoop-local `decision-run-manifest-v1` is the owner's to version.
   - The reducer lifts each scored record with the same value, and the configuration declares the output schema version.
   - The in-run check and `openDecisionRun` apply §3 rule 4.
   - The pair review-queue run builds its items from v2 projections (`PairReviewQueueItem.fromDecision` takes a `MatchDecisionV2`). Otherwise it needs its own successor.
   - Tests: C1 with one declared time is byte-identical; two declared times differ only in `decidedAt`; refusal cases; and mixed-run refusals.
6. **A new J10 Production configuration and accepted sets.** These are the successor scoring label's accepted SHA-256 in J10's Production set, a `matching.*` configuration whose `policyVersion` is that label (MS §6 requires `match-scoring-v1` in the current one), the successor RR's accepted SHA-256 in J11's Production set, and **human acceptance** of each. The SD-13 evidence-class guard carries over unchanged.
7. **Downstream readers** (R-B11 export, `storage-engineer` loaders, `spark-engineer` consumers) adopt the dispatching reader (§3 rule 3) under their own work orders. Lines are exported byte for byte, and an export never converts versions.

## 7. The evaluator's treatment

1. **The frozen evaluator is untouched.** This covers freeze `2ccedbb5`, the evaluator jar `72ed5638…`, the detached C4 worktree and the published report. It reads `match-decision-v2` only, through `MatchDecisionV2.readLine` (EV §1.3), and reports the decision time as the run's `startedAt` and `endedAt` (EV §2). It would refuse a v3 line, which is the correct abstention, and it is never pointed at a v3 run. Its result stays reproducible from the frozen bytes.
2. **The successor development evaluator (order `771`)** needs no v3 support until the v3 codec exists (§6 item 2). Until then a v3 line stays a non-decision line to it, and it refuses the run. When v3 support is added, under its own work order:
   - It reads decision files through the dispatching reader and refuses mixed runs (§3 rule 4).
   - For a v3 run, it reports the run's single `decidedAt` as "declared decision time (`match-decision-v3`)" next to `startedAt` and `endedAt`, with the §2.4 statement that it is a declared attestation bounded above by `startedAt`.
   - For a v2 run, it keeps EV §2's wording and states that `match-decision-v2` has no `decidedAt`. It never synthesizes one.
   - The join (`candidateId`, EV §2) and every metric stay as they are. `decidedAt` is not a feature, a join key or a metric input, so it raises no leakage concern (EV §13). The join keeps `decidedAt` beside the decision RunId as traceability only.
3. **Evaluating a v3 run is a new evaluation**, because it would be a run under the successor scoring label (§6 item 4). **(D3)** The published report stays scoped to `match-scoring-v1` (§9, O-4). It needs its own freeze manifest under EV §8 and its own human authorization under EV §11 E1. On the 200 held-out pairs it is a re-run on labels, and order `768` forbids that ("no rerun on the 200 labels under this order"). It would be labeled post-hoc under EV §9, never held-out. The label-free bridge of §6 item 4 does not need labels and may be proposed on its own.

## 8. Open items for the human

**(D3) All four are decided. §9 records the decisions.** The items are kept below as they were put to the human.

- **O-1.** Adopt v3 at all, or keep SD-5's run-level reading for every Phase 5 deliverable (§1 item 4). The record-level reading of R-B10 stays partial until v3 is adopted.
- **O-2.** If v3 is adopted, choose §6 item 4 (a successor scoring label, recommended) or its alternative.
- **O-3.** Whether the RR successor checks a derived record's `decidedAt` against its cited decisions (§6 item 3; recommended).
- **O-4.** If a successor scoring label is adopted (O-2), whether equality under the label-free bridge of §6 item 4 lets the published report describe that label's decisions (§6 item 4; §7 item 3). This file makes no recommendation.

## 9. Human decisions (record `876`)

**Source, quoted.** Human order record `876` item 3: "For `decidedAt`, adopt the four recommendations in record 875: keep run-level time for Phase 5, require a successor scoring label for any v3 adoption, require the successor chronology check, and keep the published report scoped to v1. Record R-B10 as Partial. I decline live LLM calls, new acquisition and another run on the 200 pairs for this order."

| Item | Decision | Effect on this specification |
|---|---|---|
| **O-1** | **Keep run-level time for Phase 5.** v3 is not adopted for any Phase 5 deliverable. | SD-5's run-level reading (the run's `startedAt` and `endedAt`) stays the timestamp of every `match-decision-v2` run, the frozen evaluation and the published report. **R-B10 stays Partial** (record `564`'s classification, §1 item 1): the record-level reading is not met until v3 is adopted under the gates of §6. This file stays DRAFT. |
| **O-2** | **Any v3 adoption requires a successor scoring label.** The alternative of §6 item 4, letting `match-scoring-v1` write v3, is not chosen. | §6 item 4 is a requirement, not a recommendation. A J10 run that writes v3 must run under a successor scoring label whose decisions get new `inputDigest` and `md2` IDs. `match-scoring-v1` keeps writing `match-decision-v2` only (§5). |
| **O-3** | **The successor RR must carry the chronology check** (§6 item 3). | A successor of `researcher-resolution-v1` that reads v3 decision runs must refuse a derived `MENTION_RESEARCHER` record whose `decidedAt` is earlier than the `decidedAt` of any decision it cites, compared as instants. The check is deterministic, because both values are in bound inputs. The refusal code is the successor's to name. |
| **O-4** | **The published report stays scoped to v1.** | The published held-out report describes `match-scoring-v1` decisions under `match-decision-v2` only. Equality under the label-free bridge of §6 item 4 does not let it describe a successor label's decisions. A successor needs its own evaluation (§7 item 3). |

None of these decisions authorizes code, a run, an acquisition, an LLM call or an evaluation, and none changes `match-decision-v1`, `match-decision-v2`, RR, MS, EV, freeze `2ccedbb5` or the published report (§5).

## Change log

### D4: work order 5A-ER-876-B (record `887`), for review `886` finding F8 (INFO)

Wording only. Written against the D3 bytes `e82a01bd…c49982`.

| Finding | Change |
|---|---|
| `886` F8 | **Correction to the D3 entry below.** That entry says that no adoption gate changed. That is inexact. The human decisions O-2 and O-3 (§9) made §6 items 3 and 4 requirements: §6 item 4 (a successor scoring label for any v3 adoption) is no longer a recommendation, and §6 item 3's chronology check is required of the successor RR, no longer only recommended. D3 made that change by recording the decisions; D4 changes no requirement. The D3 entry is kept as written. |
| `886` F8 | §6 item 4's last sentence pointed to "§8 O-4", the open item. It now points to §9, O-4, where the decision is recorded. |

No member, format, reader rule, code obligation, adoption gate or human decision changed in D4.

### D3: work order 5A-ER-876 (record `879`) item B, under human order record `876` item 3

Adds §9, "Human decisions (record `876`)", which records O-1 to O-4 as decided: run-level time for Phase 5 with R-B10 Partial; a successor scoring label for any v3 adoption; the chronology check required in the successor RR; the published report scoped to v1. §1 item 4, §6 items 3 and 4, §7 item 3 and §8 point to §9. No member, format, reader rule, code obligation or adoption gate changed. Still DRAFT.

### D2: work order 5A-ER-EVAL-R8B (record `783`), for review `780` (REQUEST_CHANGES, part 4)

Editorial only. Written against the D1 bytes `c9a6bac0…4c7a`. No member, format, reader rule, code obligation or semantics changed.

| Finding | Change |
|---|---|
| `780` P4-1 (LOW) | §8 gains O-4, the human decision that §6 item 4 defers. §6 item 4 now points to it. |
| `780` P4-2 (LOW) | §2.4 "The run manifest records the declared value" and §3 rule 4's last sentence now point to §6 item 5 (J10's run parameter, run manifest and configuration), not §6 item 4. |

### D1: work order 5A-ER-DECIDEDAT (record `772`), first DRAFT

New file. It changes no other byte.
