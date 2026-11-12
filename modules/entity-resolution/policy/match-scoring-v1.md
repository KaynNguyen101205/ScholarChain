# Policy `match-scoring-v1` (with threshold set `match-thresholds-v1`)

| Item | Value |
|---|---|
| Label | `match-scoring-v1`. It is written into `match-decision-v2` `decisionPolicyVersion`. The threshold set it defines is `match-thresholds-v1`, written into `thresholdSetVersion` (§6). |
| Owner | `entity-resolution-engineer` owns the policy, its semantics and the consult review of the code that implements it. `domain-engineer` owns the code: the scoring function, the input digest and the codecs, in shared `modules/core` source for both `core` (Scala 3) and `core212` (Scala 2.12), with no version-specific source root. `hadoop-engineer` owns the J10 job that calls the function (§12). This file defines no Scala. |
| Status | **ACCEPTED.** Accepted by human acceptance record `docs/agent-runs/phase-05/phase-5a/acceptance-match-scoring-v1.md`, which cites the SHA-256 of exactly these bytes (this row cannot state that value, because the row is part of the bytes it hashes). The human has decided SD-1 to SD-14 (`scoring-decision-sheet.md`, DECIDED, record `609` §2), and this file implements exactly those decisions. These bytes pin the accepted `llm-adjudication-v1.md` bytes in the LA clause of "Inputs, pinned" (row "Acceptance procedure"). This row adds no hash to J10's accepted scoring set: a work order that cites the acceptance record does that (`modules/hadoop/JOBS.md`, J10 "Buildable when"), and no rule reads this row. |
| Authority | Work order 5A-ER-SCORE (`docs/agent-runs/phase-05/phase-5a/565-er-scoring-llm-evaluation-policy-order.txt`) under human order `556` §3 and §4. Requirements are R-B1 to R-B11, R-G1, R-G6 and R-X1 to R-X3 of record `558`. Gaps are from record `564`. Revision R1: work order 5A-ER-SCORE-R1 (`572`), for review `571`. Revision R2: work order 5A-ER-SCORE-R2b (`610`, resuming `578`) under human order record `609` §1 and §2, for review `577` (N1 to N10). Revision R3: work order 5A-ER-SCORE-R3 (`619`), for review `618` and `domain-engineer`'s reconciliation (record `619`, B1 and notes). Revision R4: work order 5A-ER-SCORE-R4 (`628`), for review `627` (findings 1 to 3). Change logs at the end. |
| Inputs, pinned | `candidate-features-v1.md` SHA-256 `6069a14b01719c09ca5fcf83abf8c6420af2062f6a24033639a33e9f609200ca`. `blocking-key-v1.md` `3699513d86b59a78b605ae6eec165abfd163099119e92b8c90a3384355b524ad`. `researcher-resolution-v1.md` (RR) `d537eacdb6ce12a20fde78641c1ed4e344361cffc95a3cbdfa6168d78debfe53`, ACCEPTED. `llm-adjudication-v1.md` (LA): accepted SHA-256 `a7f31b037c5fe96e4798c7983b257147c08ab363cd08763604d8b57411e93662`, filled by this file's acceptance edit (row "Acceptance procedure" below); the DRAFT bytes this revision was written against hash `8cb4affa117658d4d4e13f49fb59ff3920f2b55e17b010c233933b69e4041c50`. Core contracts (review `577` N10), each pinned by the SHA-256 of its file under `modules/core/src/main/scala/scholarchain/domain/`, identical at commit `4aec975` and in the working tree it was checked against: `MatchDecisionV2.scala` (`match-decision-v2`) `78f57310d40aae7cf3fc6e040e63d5a5eb1212514784716848a96d9b7a32c849`; `MatchCandidates.scala` (`match-candidate-v1`) `ea71c15deb97607b14ee44ccc1263501336b0809b052cd1bb6477a83446edcf1`; `SourceRecords.scala` (`provenance-v1`, `SourceRef`, `WorkRecord`, `AuthorMention`) `933b633828c760324da2853ced993affea4aa6a19dddc3a77ea1fce79cc2c5be`; `Values.scala` `2f8191cce84585bec5fd2aae16fcd0509dfcd02e434012ed9e639e54b33fd80d`; `IdHash.scala` `ed6843d7fba3dc8244d94690e682afaddde641b5eb29863b43fd9d5f27ae5b0f`; `ResolutionIds.scala` (`DecisionSubjectKind` wire tokens) `0a1c6ef2faea78a3b7a5b4ce3666f81a975dc5fc01b2776a601e49657f9bb544`. |
| Acceptance procedure (exact final bytes; review `571` finding 1, review `577` N9) | LA's identities enter `inputDigest`, the `md2` ID and `provenance` (§5.3, §7, §7.1), so this label binds LA's exact bytes. **Chosen mechanism: the pin, not a joint-acceptance precondition.** A file cannot carry its own hash, so the two files are accepted in order, as RR's acceptance record did (a template edit of named lines, then a reproduced hash): (1) **LA is accepted first**, by an edit of LA's Status row alone, and the orchestrator reproduces LA's accepted SHA-256; (2) this file's acceptance edit then changes exactly two things: its Status row, and the placeholder token in the LA clause of the "Inputs, pinned" row, which it replaces with that 64-hex value. No other byte changes; the "written against" hash stays as history. (3) The human accepts the resulting bytes, and only this file's accepted SHA-256 enters J10's accepted scoring set; LA is bound through these bytes. **In the DRAFT bytes the placeholder token occurs exactly once**, in the "Inputs, pinned" row; the acceptance edit replaces that one occurrence, so the accepted bytes hold it nowhere. Every check of the LA clause (the acceptance edit, `er-evaluation-v1.md` §8 item 1, any J10 or core check) reads only that row. LA names this label only by name, never by hash, so there is no cycle. A J10 run, or a core adjudicator, that runs under policy version `llm-adjudication-v1` while this file pins another LA hash, or still holds the placeholder, is not under this label. This row is the same in the DRAFT and the accepted bytes: only the Status row, and the LA clause of "Inputs, pinned", show whether the acceptance edit has been made. |
| Core file pins (what they bind; domain note N3) | The seven core file pins of this label are the six in "Inputs, pinned" and `ConfigFields.scala` in §6. Each pins the **exact bytes** against which this file's citations of that file were checked: member names, wire tokens, types, codec behaviour, ID framing, configuration fields and line numbers. They are review evidence, not a run-time check: no J10, core or evaluation code compares a core file's hash with them (the scorer sources are frozen separately, `er-evaluation-v1.md` §8 item 4). **An edit of a pinned file does not by itself unbind this label.** It keeps the label bound only when it is additive: for every input, everything this file cites from that file behaves exactly as in the pinned bytes. A new file, a new type, a new member of a contract or configuration table that this file does not cite, and moved line numbers are additive. Any edit of a pinned file needs an `entity-resolution-engineer` consult review before `code-reviewer`, which records whether it is additive and the file's new SHA-256. A non-additive edit leaves this label unimplementable as written and needs a successor label. The pins in this file are never rewritten after acceptance; the consult records carry the later hashes. The policy pins (`candidate-features-v1.md`, `blocking-key-v1.md`, RR and LA) are exact-byte pins of frozen or accepted files, and no edit of them keeps this label. |
| Companions | `llm-adjudication-v1.md` (the adjudicator that this policy routes to) and `er-evaluation-v1.md` (how this policy is evaluated), each accepted by an edit of its own Status row (row "Acceptance procedure"); `scoring-decision-sheet.md` (the human's decisions SD-1 to SD-14, DECIDED in record `609` §2). |
| Change rule | Any change to a rule, weight, threshold, reason code, rule ID or digest field needs a new label (`match-scoring-v2`) or a new threshold-set label, plus an `entity-resolution-engineer` consult review before `code-reviewer`. After the freeze manifest of `er-evaluation-v1.md` §8 is recorded, a change is a tuning change (§9 there). |

**No human label was read or used to write this file.** Every weight and threshold below is set a priori, with its written reason. **The thresholds and weights were chosen before evaluation and are not empirically calibrated** (SD-2). None was derived from the 24 held-out pairs, the 176 pairs under review, any return file or any card. The calibration supply is zero labeled real pairs (records `552`, `556`). §10 states what this means.

## 0. Scope

- **Pairs.** One decision per published `match-candidate-v1` of one committed candidate run, for the subject kinds WORK (written `WORK_WORK` in `match-decision-v2`) and MENTION (written `MENTION_MENTION`). Under P1 each pair is cross-source (DBLP × OpenAlex).
- **Feature labels.** This label reads only candidates whose `blockingPolicyVersion` is `blocking-key-v1` and whose `featureSetVersion` is `candidate-features-v1`, the labels of the b2 evaluation base run. A candidate with any other label pair makes the scoring function return a Left (`UNSUPPORTED_FEATURE_SET`), which J10 reports as INTEGRITY `DECISION_NOT_PRODUCED`. **Where the labels come from (domain note N7).** The label pair is the one of Dc's `candidate` entry. The candidate record carries the same two labels, and when either differs from Dc's, the function returns a Left (`CANDIDATE_LABEL_MISMATCH`) before anything is computed, which J10 also reports as INTEGRITY `DECISION_NOT_PRODUCED` (§9, which also states the order of the Left checks). The `inputDigest` field 3 (§7.1) and the adjudication `inputHash` (`llm-adjudication-v1.md` §4 field 2) therefore always hold the one agreed pair. Consuming `candidate-features-v2` requires a successor label, and that label must state how it keeps `blocking-key-v2.md` §13 (venue and affiliation disagreement are never negative evidence).
- **Pair-local and deterministic.** The decision for a pair is a pure function of that pair's candidate record, the two snapshots from Dc, the decision run's RunId (provenance only), the constants of this file and, for band pairs only, the adjudicator output of `llm-adjudication-v1` and the two Dc upstream completion SHA-256s that its cache identity binds (`llm-adjudication-v1.md` §4). It reads no other pair, no block, no corpus statistic, no label, no clock, no randomness and no environment. All arithmetic in the decision is on 64-bit integers. The one floating-point step (the reported `score`, §5) never decides an outcome.
- **Not read.** The scoring function does not read `title.tokenCountLeft` or `title.tokenCountRight`, so the open PC-11 question of `candidate-features-v1.md` does not affect it. It also does not read `affiliation.institutionInter` or `venue.equal`, because both are always `NOT_APPLICABLE` in v1. The MENTION features `position.*` are read only in the same-work rule (§4.2), the WORK_CONTEXT group (§4.3) and the same-work position guard `P-SAME-WORK-POSITION-GUARD` (§5.1). `teamSize.*` is read only in §4.2.
- **Absence is not evidence.** A feature that is `MISSING_*` or `NOT_APPLICABLE` contributes 0 and is never imputed as agreement or disagreement. This applies the rule of `blocking-key-v2.md` §13 to v1 as well.

### 0.1 Notation

- `f.x` is the feature named `x`. "`f.x` = v" means the status is `PRESENT` and the value is v. "`f.x` present" means the status is `PRESENT`, and "`f.x` not present" means any other status.
- **Absent-status rule for comparisons (review 571 finding 3).** Every comparison of a feature with a constant (`=`, `≤`, `≥`, `<`, `>`) holds only when the feature is present and the comparison holds on its value. When the feature is not present (`MISSING_LEFT`, `MISSING_RIGHT`, `MISSING_BOTH` or `NOT_APPLICABLE`), the comparison is **false**, whatever the operator. A comparison of two features (such as `f.position.left` = `f.position.right`) holds only when both are present. "`f.x` is not = v" is the negation of "`f.x` = v", so it holds when `f.x` is not present or its value differs from v. Arithmetic (such as the team-size difference d of §3.3) is applied only to features whose catalog entry allows `PRESENT` alone. So, for example, a missing year fails `f.year.distance` ≤ 1 in tier 2 (§3.2), a missing `work.yearDistance` gives S = none (§4.3), and a `NOT_APPLICABLE` `name.familyEditDistance` fails the `FAMILY_EDIT_1` row (§4.3). No comparison ever reads an absent feature as agreement.
- **Features that are present by catalog (review `618` advisory).** `position.left`, `position.right`, `teamSize.left`, `teamSize.right`, `authors.countLeft`, `authors.countRight`, `exactId.conflictsLeft` and `exactId.conflictsRight` allow the status `PRESENT` alone (`candidate-features-v1.md` §3 entries 4, 5 and 15 to 18; §4 entries 1, 2, 7 and 8). Any other status on one of them makes the feature list invalid, and the function returns a Left (`INVALID_FEATURE_LIST`, §9), never a decision. So every same-work MENTION pair has both positions present: it cannot avoid `P-SAME-WORK-POSITION-GUARD` (§5.1) or reach `P-ACCEPT` through an absent position. Likewise "a side conflict" (§3.1, §4.1) is always decided on present counts, and the team-size difference of §3.3 is always defined.
- **Integer ratio tests.** "J(inter, union) ≥ a/b" means `union > 0` and `b·inter ≥ a·union`, computed in 64-bit integers. When `union = 0`, every J test is false.
- `Jt` is the WORK title test over `title.tokenInter` and `title.tokenUnion`. `Ja` is the test over `authors.keyInter` and `authors.keyUnion`. `Jw` is the MENTION work-title test over `work.titleTokenInter` and `work.titleTokenUnion`.
- `T_A = 38`, `T_L = 9`, `T_R = −9` are the thresholds of `match-thresholds-v1` (§6), stated on the integer evidence sum `W`. `G_S = 10` is this label's supporting-group minimum, which a supporting group must meet together with a named agreement row (§5.1).

## 1. The evidence hierarchy (R-B9)

Each pair passes through the tiers in this order. The first tier that decides the pair fixes its `outcome` and `matchPath`, and no later tier is consulted.

| Tier | `matchPath` | Decides when | Outcomes it can give |
|---|---|---|---|
| 1. Exact identifier | `EXACT_ID` | Both sides carry a value in the kind's authoritative namespace: DOI for WORK, ORCID for MENTION (§3.1, §4.1) | ACCEPTED, REJECTED, CONFLICT, UNRESOLVED (MENTION only) |
| 2. Deterministic bibliographic | `DETERMINISTIC_BIBLIOGRAPHIC` | Tier 1 did not decide, and every condition of one deterministic rule holds (§3.2, §4.2) | ACCEPTED only |
| 3. Blocked probabilistic | `PROBABILISTIC` | Tiers 1 and 2 did not decide (§5) | ACCEPTED, REJECTED, UNRESOLVED; the LLM band goes to tier 4 |
| 4. Bounded LLM | `LLM_ADJUDICATED` | Tier 3 put the pair in the LLM band (§5.3), and the adjudicator was invoked under `llm-adjudication-v1` | REJECTED, UNRESOLVED. Under this label it never gives ACCEPTED (§5.4) |
| 5. Human review | none: this is a queue, not a decision path | Every CONFLICT and every UNRESOLVED decision (§8) | Not a decision. A human resolution is never a gold label |

Every pair record carries exactly one of the four `matchPath` values (RR §3.1 requires one). The path records the tier that decided the pair, not whether the decision is positive. For example, an LLM abstention is `LLM_ADJUDICATED` with outcome `UNRESOLVED`, and a conflict caught in tier 1 is `EXACT_ID` with outcome `CONFLICT`.

**Identifiers this label cannot use (R-B1, partial).** v1 carries no arXiv, Semantic Scholar or repository-URL namespace, and no pair feature compares OpenAlex author IDs (DBLP carries none), so tier 1 cannot use them. OpenAlex work IDs exist on the OpenAlex side only, so for WORK tier 1 compares DOIs in effect. Record `564` R-B1 lists this gap.

## 2. Evidence sum W (computed for every pair)

The scoring function computes `W` and the group sums of §3.3 or §4.3 for every pair, whatever tier decides it. Tier 1 uses `W` for corroboration (§3.1, §4.1), tier 3 thresholds it, and `score` reports it (§5.2). `W` reads no feature of the kind's own authoritative namespace. For WORK that means no `exactId.doi*`, and for MENTION no `exactId.orcid*`. It is the bibliographic and name evidence alone, so tier 1 can compare it with the identifier evidence. A MENTION `W` does read the work-level `work.exactIdShared`, but only as same-work context (§4.3), not as identity of the person.

**Unit and a-priori reading.** Weights are integers in tenths of a bit, so a weight `w` states an assumed likelihood ratio of about `2^(w/10)` between "same entity" and "different entities". Each weight below is a **guess, written before any label was seen**. It is rounded toward caution: positive weights are kept low, and strong disagreements are given large negative weights. No weight is an estimate from data, because no labeled data is available (§10).

## 3. WORK pairs (`WORK_WORK`)

### 3.1 Tier 1: DOI

The decision follows these rules in order. A `side conflict` means `f.exactId.conflictsLeft` > 0 or `f.exactId.conflictsRight` > 0.

| Rule ID | Condition | Outcome | Reason codes added |
|---|---|---|---|
| `X-W-DOI-SHARED-SIDE-CONFLICT` | `f.exactId.doiShared` = 1 and a side conflict | CONFLICT | `DOI_SHARED`, `SIDE_ID_CONFLICT` |
| `X-W-DOI-SHARED-UNCORROBORATED` | `f.exactId.doiShared` = 1, no side conflict, and (the TITLE group is −40, or `W ≤ T_R`) | CONFLICT | `DOI_SHARED`, `ID_SAME_EVIDENCE_DIFFERENT` |
| `X-W-DOI-SHARED` | `f.exactId.doiShared` = 1, otherwise | ACCEPTED | `DOI_SHARED` |
| `X-W-DOI-DISJOINT-CONTRADICTED` | `f.exactId.doiDisjoint` = 1 and `W ≥ T_L` | CONFLICT | `DOI_DISJOINT`, `ID_DIFFERENT_EVIDENCE_SAME` |
| `X-W-DOI-DISJOINT` | `f.exactId.doiDisjoint` = 1, otherwise | REJECTED | `DOI_DISJOINT` |

When neither DOI flag is present (one or both sides have no DOI), tier 1 does not decide. Reason `DOI_ABSENT` is added, and the pair goes to tier 2. With a side conflict, the two `X-W-DOI-DISJOINT…` rows, and `DOI_ABSENT`, are followed by `SIDE_ID_CONFLICT` under the side-conflict code rule below.

**Why corroboration (SD-3, DECIDED: corroborated exact-ID acceptance with contradiction reading (i)).** A shared DOI is strong evidence, but a DOI can be wrong. DBLP sometimes links to a volume or a related version, and a poisoned record can carry a fabricated DOI (R-X3). So a shared DOI is accepted only when the bibliographic evidence does not contradict it. When it does, the pair is CONFLICT, so it is neither merged nor rejected (R-G1). The reverse holds too: two different DOIs with strong bibliographic agreement are CONFLICT, which is the preprint-versus-published case. Two different DOIs with neutral or negative bibliographic evidence are REJECTED with `DOI_DISJOINT`. Here the identifiers and the other evidence agree, so nothing is contradictory. The strict alternative, where every disagreement of identifiers is CONFLICT, was SD-3 option (ii), and the human did not select it.

**An identifier disagreement is never silently accepted (SD-3).** Every pair whose authoritative identifiers disagree (`f.exactId.doiDisjoint` = 1 here, `f.exactId.orcidDisjoint` = 1 in §4.1) is decided by tier 1, as CONFLICT or REJECTED, never ACCEPTED, and it carries the explicit rule ID and reason codes of its row (`DOI_DISJOINT`, and `ID_DIFFERENT_EVIDENCE_SAME` when it is CONFLICT). A J04 side conflict is never accepted by any tier: tier 1 makes a shared identifier with a side conflict CONFLICT; both tier-2 rules require no side conflict; and in tier 3 `P-ACCEPT` requires no side conflict, so such a pair is decided by the first of `P-REJECT`, `P-SINGLE-GROUP-GUARD`, `P-SIDE-CONFLICT-GUARD`, `P-LLM-BAND` and `P-UNRESOLVED-BAND` whose condition holds (§5.1, table order; `P-SAME-WORK-POSITION-GUARD` never decides it, because for `W ≥ T_A` one of the two earlier guards, `P-SINGLE-GROUP-GUARD` or `P-SIDE-CONFLICT-GUARD`, always holds). The one disagreement this label cannot see is a work-level conflict seen from a MENTION pair (§4.2, "Limit").

**Side-conflict code rule (SD-3; domain B1).** A side conflict is never silent. Every decision record of a pair with a side conflict carries the reason code `SIDE_ID_CONFLICT` **exactly once**, as the **last code of part (2)** of the `reasonCodes` order (§7), whatever tier and rule decide the pair. A pair without a side conflict never carries it. Concretely:
- tier 1, `X-W-DOI-SHARED-SIDE-CONFLICT` and `X-M-ORCID-SHARED-SIDE-CONFLICT`: the code is already the last of the rule's own codes, so nothing is added;
- tier 1, the four disjoint rows (§3.1, §4.1): the code follows the rule's codes, for example `DOI_DISJOINT`, `SIDE_ID_CONFLICT`;
- tier 1 did not decide: the code follows `DOI_ABSENT` or `ORCID_ABSENT`, whichever tier-3 rule then decides (`P-REJECT`, `P-SINGLE-GROUP-GUARD`, `P-SIDE-CONFLICT-GUARD`, `P-LLM-BAND` or `P-UNRESOLVED-BAND`); examples E15 and E16 (§11);
- tier 2 never decides such a pair.

`P-SIDE-CONFLICT-GUARD` therefore writes no code of its own in part (4): its `SIDE_ID_CONFLICT` is the part-(2) code, which for a pair decided in tier 3 stands immediately before part (4), so its records read exactly as before this rule. The rule changes reason codes only, never an outcome, a `matchPath`, `rulesFired`, `W` or `score`, so the accept set of §6 is unchanged.

### 3.2 Tier 2: deterministic bibliographic (WORK)

| Rule ID | Conditions (all required) | Outcome |
|---|---|---|
| `D-W-TITLE-YEAR-AUTHORS` | Tier 1 did not decide. `f.title.tokensEqual` = 1 and `f.title.tokenUnion` ≥ 4. `f.year.distance` ≤ 1. `f.authors.firstFamilyEqual` = 1. `f.authors.countLeft` = `f.authors.countRight`. No side conflict | ACCEPTED, reason `TITLE_YEAR_AUTHORS_EXACT` |

The minimum of 4 title tokens excludes generic titles such as "Preface" or "Keynote talk". A year distance of 1 allows for online-first and proceedings dates.

### 3.3 Groups and weights (WORK)

Each group takes the first row that applies, top to bottom.

**TITLE**
| Condition | Weight | Reason code |
|---|---|---|
| `f.title.tokenUnion` = 0 | 0 | `TITLE_NO_TOKENS` |
| `f.title.tokensEqual` = 1 and `f.title.tokenUnion` ≥ 3 | +40 | `TITLE_TOKENS_EQUAL` |
| `f.title.tokensEqual` = 1 (short title) | +10 | `TITLE_TOKENS_EQUAL_SHORT` |
| `Jt` ≥ 9/10 | +30 | `TITLE_J_GE_90` |
| `Jt` ≥ 7/10 | +15 | `TITLE_J_GE_70` |
| `Jt` ≥ 5/10 | 0 | `TITLE_J_GE_50` |
| `Jt` ≥ 3/10 | −20 | `TITLE_J_GE_30` |
| otherwise | −40 | `TITLE_J_LT_30` |

**YEAR**
| Condition | Weight | Reason code |
|---|---|---|
| `f.year.distance` not present | 0 | `YEAR_ABSENT` |
| = 0 | +10 | `YEAR_DIST_0` |
| = 1 | +3 | `YEAR_DIST_1` |
| = 2 | −5 | `YEAR_DIST_2` |
| ≥ 3 | −20 | `YEAR_DIST_GE_3` |

**AUTHORS**. This group is the sum of three parts.
| Part | Condition | Weight | Reason code |
|---|---|---|---|
| First author | `f.authors.firstFamilyEqual` = 1 / = 0 / not present | +10 / −10 / 0 | `FIRST_FAMILY_EQUAL` / `FIRST_FAMILY_DIFFERENT` / `FIRST_FAMILY_ABSENT` |
| Author keys | `f.authors.keyUnion` = 0 → 0 (`AUTHOR_KEYS_NONE`); `Ja` ≥ 8/10 → +15; `Ja` ≥ 5/10 → +5; `Ja` ≥ 2/10 → −5; otherwise −20 | as stated | `AUTHOR_J_GE_80`, `AUTHOR_J_GE_50`, `AUTHOR_J_GE_20`, `AUTHOR_J_LT_20` |
| Team size | either count is 0 → 0 (`TEAM_SIZE_UNKNOWN`); otherwise d = abs(`f.authors.countLeft` − `f.authors.countRight`): d = 0 → +5; 1 ≤ d ≤ 2 → 0; d ≥ 3 → −10 | as stated | `TEAM_SIZE_UNKNOWN`, `TEAM_SIZE_EQUAL`, `TEAM_SIZE_NEAR`, `TEAM_SIZE_FAR` |

A work with no listed author is a gap in the record, not a team size, so a count of 0 on either side gives no team-size evidence either way (the §0 rule "absence is not evidence", applied to a value that is `PRESENT` but empty). Before revision R1, two author-less works scored `TEAM_SIZE_EQUAL` (+5), which review 571 finding 4 used to pass the accept guard.

`W` = TITLE + YEAR + AUTHORS, in [−100, 80]. The reasons for these weights:
- A title with three or more equal tokens, across two independently curated sources, is the strongest bibliographic agreement v1 can see, at an assumed ratio of about 16.
- Year and first author support it but cannot carry a decision alone.
- A low title overlap is a strong disagreement. Venue is never used, because it is `NOT_APPLICABLE` in v1 and could never be negative evidence anyway.

## 4. MENTION pairs (`MENTION_MENTION`)

### 4.1 Tier 1: ORCID

A side conflict is defined as in §3.1, on the mention conflict counts. Under `candidate-features-v1` §2.7, a mention's conflict set does not include its work's conflicts. "NAME" is the group sum of §4.3.

| Rule ID | Condition | Outcome | Reason codes added |
|---|---|---|---|
| `X-M-ORCID-SHARED-SIDE-CONFLICT` | `f.exactId.orcidShared` = 1 and a side conflict | CONFLICT | `ORCID_SHARED`, `SIDE_ID_CONFLICT` |
| `X-M-ORCID-SHARED-NAME-INCOMPATIBLE` | `f.exactId.orcidShared` = 1, no side conflict, and (NAME ≤ −25, or `W ≤ T_R`) | CONFLICT | `ORCID_SHARED`, `ID_SAME_EVIDENCE_DIFFERENT` |
| `X-M-ORCID-SHARED-NAME-UNCOMPARABLE` | `f.exactId.orcidShared` = 1, no side conflict, and NAME = 0 | UNRESOLVED | `ORCID_SHARED`, `NAME_NOT_COMPARABLE` |
| `X-M-ORCID-SHARED` | `f.exactId.orcidShared` = 1, otherwise (so NAME > 0 and `W > T_R`) | ACCEPTED | `ORCID_SHARED` |
| `X-M-ORCID-DISJOINT-CONTRADICTED` | `f.exactId.orcidDisjoint` = 1 and `W ≥ T_L` | CONFLICT | `ORCID_DISJOINT`, `ID_DIFFERENT_EVIDENCE_SAME` |
| `X-M-ORCID-DISJOINT` | `f.exactId.orcidDisjoint` = 1, otherwise | REJECTED | `ORCID_DISJOINT` |

When neither ORCID flag is present, add `ORCID_ABSENT` and go to tier 2. With a side conflict, the two `X-M-ORCID-DISJOINT…` rows, and `ORCID_ABSENT`, are followed by `SIDE_ID_CONFLICT` (§3.1, side-conflict code rule). **A clause that adds no case (domain note N8).** Under these weights a MENTION pair has `W ≤ T_R` only when NAME ≤ −25, because the other two groups together are never below −5 (§4.3). So "or `W ≤ T_R`" in `X-M-ORCID-SHARED-NAME-INCOMPATIBLE`, and "`W > T_R`" in the `X-M-ORCID-SHARED` gloss, decide nothing on their own. They are kept so that the rule reads like its WORK counterpart, and a test cannot construct a pair that only they decide. DBLP ORCIDs are sparse (`candidate-features-v1.md` §5), so this tier rarely decides.

A shared ORCID decides a pair only with a corroborating name. That follows RR §4.1: an anchor value is never an edge by itself, and it enters only as evidence inside a decision, recorded in `rulesFired`. This pair-level use is separate from RR's E5-A rule, which applies at resolution time and stays unchanged: an asserted ORCID never anchors a researcher ID.

### 4.2 Tier 2: deterministic bibliographic (MENTION)

| Rule ID | Conditions (all required) | Outcome |
|---|---|---|
| `D-M-SAME-WORK-SLOT-NAME` | Tier 1 did not decide. `f.work.exactIdShared` = 1. No side conflict. `f.position.left` = `f.position.right`. `f.teamSize.left` = `f.teamSize.right`. `f.name.familyEqual` = 1. `f.name.firstGivenEqual` is not = 0. `f.name.initialsCompatible` is not = 0. And at least one of `f.name.foldedEqual` = 1, `f.name.firstGivenEqual` = 1, `f.name.initialsCompatible` = 1 | ACCEPTED, reason `SAME_WORK_SAME_SLOT_NAME` |

This rule matches the same author slot of the same paper, as shown by a shared work identifier, the same position, the same team size and a compatible name. A name is compatible only when neither the first given name nor the initials disagree: the rule refuses `f.name.initialsCompatible` = 0 as it refuses `f.name.firstGivenEqual` = 0, so an equal first given name with conflicting further initials is not accepted here (review 571 finding 8) and falls to tier 3, where the NAME group gives it −25. **Limit.** The mention features do not carry the work's own J04 conflicts. So this rule cannot see a DOI that is attached to several records of one snapshot. The evaluation reports the rule's errors separately (`er-evaluation-v1.md` §5).

### 4.3 Groups and weights (MENTION)

**NAME**. Take the first row that applies.
| Condition | Weight | Reason code |
|---|---|---|
| `f.name.familyEqual` not present | 0 | `FAMILY_ABSENT` |
| `f.name.familyEqual` = 1 and `f.name.firstGivenEqual` = 0 | −25 | `FAMILY_EQUAL_GIVEN_DIFFERENT` |
| `f.name.familyEqual` = 1 and `f.name.initialsCompatible` = 0 | −25 | `FAMILY_EQUAL_INITIALS_INCOMPATIBLE` |
| `f.name.foldedEqual` = 1 | +25 | `NAME_FOLDED_EQUAL` |
| `f.name.familyEqual` = 1 and `f.name.firstGivenEqual` = 1 | +25 | `FAMILY_AND_GIVEN_EQUAL` |
| `f.name.familyEqual` = 1 and `f.name.initialsCompatible` = 1 | +12 | `FAMILY_EQUAL_INITIALS_COMPATIBLE` |
| `f.name.familyEqual` = 1 (initials not comparable) | +5 | `FAMILY_EQUAL_ONLY` |
| `f.name.familyEqual` = 0, `f.name.familyEditDistance` ≤ 1 and `f.name.initialsCompatible` is not = 0 | +5 | `FAMILY_EDIT_1` |
| otherwise (`f.name.familyEqual` = 0) | −30 | `FAMILY_DIFFERENT` |

**WORK_CONTEXT**. First decide the same-work evidence S:
- S = DOI when `f.work.exactIdShared` = 1.
- Otherwise S = TITLE when `f.work.exactIdShared` is not = 0, `Jw` ≥ 9/10, `f.work.titleTokenUnion` ≥ 3 and `f.work.yearDistance` ≤ 1.
- Otherwise S = none.

| Condition | Weight | Reason code |
|---|---|---|
| S = DOI | +20 | `SAME_WORK_DOI` |
| S = TITLE | +15 | `SAME_WORK_TITLE` |
| S ≠ none and `f.position.left` = `f.position.right` | +10 more | `SAME_POSITION` |
| S ≠ none and the positions differ | −5 more | `DIFFERENT_POSITION` |
| S = none | 0 | `DIFFERENT_OR_UNKNOWN_WORK` |

**COAUTHOR**. This group applies only when S = none. With a shared work, coauthor overlap is implied and would count the same evidence twice.
| Condition | Weight | Reason code |
|---|---|---|
| S ≠ none | 0 | `COAUTHOR_SUBSUMED` |
| `f.coauthor.keyInter` not present | 0 | `COAUTHOR_ABSENT` |
| `f.coauthor.keyInter` ≥ 3 | +25 | `COAUTHOR_GE_3` |
| = 2 | +18 | `COAUTHOR_2` |
| = 1 | +10 | `COAUTHOR_1` |
| = 0 and `f.coauthor.keyUnion` ≥ 4 | −5 | `COAUTHOR_NONE_OF_MANY` |
| = 0 | 0 | `COAUTHOR_NONE` |

`W` = NAME + WORK_CONTEXT + COAUTHOR, in [−35, 55]. The reasons for these weights:
- A full name agreement is common for different people with frequent names, so it is kept below the accept threshold on its own (+25).
- Shared coauthor keys across different works are the main cross-work signal (R-B3), and they are capped at +25.
- An incompatible given name or initials with an equal family is strong evidence of different people (−25), and so is a different family (−30). A name change, such as on marriage, is thus usually not merged. That is the cautious side.
- Year distance and affiliation carry no weight. Career spans make year weak, and affiliation is `NOT_APPLICABLE` in v1.

## 5. Tiers 3 and 4: thresholds, score and LLM band

### 5.1 Tier 3 rules

Apply them in this order; the first rule whose condition holds decides.

**Supporting group (SD-1, DECIDED; review 571 finding 4; review 577 N1).** A group *supports* an accept when **both** of these hold:
1. **Named agreement.** The group fired at least one of its named agreement rows in the table below. A named agreement row is a single feature level that this file treats as an agreement in its own right.
2. **Minimum.** The group's sum is at least `G_S = 10`, a constant of this label. In the unit of §2, +10 is one bit, an assumed likelihood ratio of 2.

| Kind | Group | Named agreement rows (reason codes) |
|---|---|---|
| WORK | TITLE | `TITLE_TOKENS_EQUAL`, `TITLE_TOKENS_EQUAL_SHORT`, `TITLE_J_GE_90`, `TITLE_J_GE_70` |
| WORK | YEAR | `YEAR_DIST_0` |
| WORK | AUTHORS | `FIRST_FAMILY_EQUAL`, `AUTHOR_J_GE_80` |
| MENTION | NAME | `NAME_FOLDED_EQUAL`, `FAMILY_AND_GIVEN_EQUAL`, `FAMILY_EQUAL_INITIALS_COMPATIBLE` |
| MENTION | WORK_CONTEXT | `SAME_WORK_DOI`, `SAME_WORK_TITLE` |
| MENTION | COAUTHOR | `COAUTHOR_GE_3`, `COAUTHOR_2`, `COAUTHOR_1` |

No other row is a named agreement row. In particular `YEAR_DIST_1` (+3), `AUTHOR_J_GE_50` (+5), `TEAM_SIZE_EQUAL` (+5), `FAMILY_EQUAL_ONLY` (+5) and `FAMILY_EDIT_1` (+5) are weak hints: they add to `W` and to their group's sum, but they never make a group support an accept.

**What each condition does.** TITLE, YEAR, NAME and COAUTHOR take one row each, and every named row of them weighs at least +10, so for these groups "supports" is the same as "fired a named agreement row". WORK_CONTEXT supports exactly when S ≠ none (its smallest sum with S ≠ none is +10). **AUTHORS is the only group whose result the named-row condition changes.** It is a sum of three parts, and before revision R2 it could reach `G_S` from two weak hints with no author agreement: `AUTHOR_J_GE_50` (+5) plus `TEAM_SIZE_EQUAL` (+5), with `FIRST_FAMILY_ABSENT` (0). That is review 577 N1's case, and it no longer supports (example E13). `G_S` keeps a role for AUTHORS: a named row whose group is pulled below +10 by the other parts does not support (for example `FIRST_FAMILY_EQUAL` +10 with `AUTHOR_J_GE_20` −5 and `TEAM_SIZE_NEAR` 0 gives +5).

**A stated consequence.** `AUTHOR_J_GE_80` (+15) with `FIRST_FAMILY_DIFFERENT` (−10) and `TEAM_SIZE_EQUAL` (+5) gives AUTHORS = +10 and supports. This is intended: at least 80% of the author keys agree, which is a genuine author agreement, and a different first author with that overlap is usually an author-order difference between the sources. Example E14 shows it.

**Why this rule (SD-1 (b)).** The stated intent is "two independent agreements", meaning that each supporting group contains a genuine agreement, not a sum of weak hints. The 566 draft counted any group with a sum above 0, which let a 3-token equal title (+40) accept with no other real agreement, for example when two author-less works scored `TEAM_SIZE_EQUAL` (+5) and the year was missing (W = 45). Revision R1 required the sum to reach +10, which still let two weak AUTHORS hints count (review 577 N1). The named-row condition closes that, and `G_S` stops a named row from counting when its own group is net weak.

| Rule ID | Condition | Result |
|---|---|---|
| `P-ACCEPT` | `W ≥ T_A`, at least two supporting groups, no side conflict, and not the same-work position case of `P-SAME-WORK-POSITION-GUARD` | ACCEPTED, `PROBABILISTIC` |
| `P-REJECT` | `W ≤ T_R` | REJECTED, `PROBABILISTIC` |
| `P-SINGLE-GROUP-GUARD` | `W ≥ T_A` with fewer than two supporting groups | goes to the LLM band (§5.3), reason `SINGLE_GROUP_EVIDENCE` |
| `P-SIDE-CONFLICT-GUARD` | `W ≥ T_A` with a side conflict | goes to the LLM band (§5.3); its reason `SIDE_ID_CONFLICT` is the part-(2) code of the side-conflict code rule (§3.1), not repeated in part (4) |
| `P-SAME-WORK-POSITION-GUARD` | MENTION only: `W ≥ T_A`, S ≠ none (§4.3) and the positions differ (`f.position.left` ≠ `f.position.right`) | goes to the LLM band (§5.3), reason `SAME_WORK_POSITION_GUARD` |
| `P-LLM-BAND` | `T_L ≤ W < T_A` | goes to the LLM band (§5.3) |
| `P-UNRESOLVED-BAND` | `T_R < W < T_L` | UNRESOLVED, `PROBABILISTIC`, reason `EVIDENCE_NEAR_NEUTRAL` |

The guards make an ACCEPT rest on at least two supporting groups, each with a named agreement and a sum of at least one bit, with a total of at least 3.8 bits (`T_A`). Without them, the WORK TITLE group (+40) could accept alone. The side-conflict guard keeps an identifier conflict from being hidden by a score, and the side-conflict code rule (§3.1) names the conflict on the record whichever rule decides it. The same-work position guard (SD-11, DECIDED: hold) keeps two different slots of one paper from being accepted as one person on name evidence: two coauthors with one name (RR §10 X4) are distinct people, and a cross-source author-order difference cannot be told apart from them by a pair-local rule. Such a pair is held, not rejected. When several guards hold, the first in table order decides, so a pair records exactly one tier-3 rule.

### 5.2 `score` (the official "confidence")

`score` = round4(1 / (1 + 2^(−W/10))). The computation is `1.0 / (1.0 + StrictMath.pow(2.0, -W / 10.0))` in binary64, then `Math.floor(x * 10000.0 + 0.5) / 10000.0`. `StrictMath` is required, so that both build variants and every JVM give the same bits. The result is finite, lies in (0, 1) and is never `−0`, which satisfies the `match-decision-v2` type (RR §3.1).

- `score` is written on ACCEPTED and REJECTED pair records only. It is `null` on every **CONFLICT and UNRESOLVED** record, as RR §9 #5 states ("CONFLICT and UNRESOLVED must not carry invented numbers"; review 571 finding 10). The integer `W` is still recorded on every record as `POINTS=<W>` (§7), as evidence, not as a confidence.
- It reports the bibliographic and name evidence `W`, not the identifier evidence. So an `EXACT_ID` ACCEPTED record can carry a low score. That means the DOI said "same" while the other evidence was weak.
- **It is not a calibrated probability.** It is a monotone display of the a-priori `W` on a [0, 1] scale. Its numbers can be read against the README example thresholds (§6), and no frequency claim follows from it (§10).
- Outcomes are decided on the integer `W`, never on `score`. A `score` value never changes an outcome.
- The exact `W` is also written as the last reason code, `POINTS=<W>` (§7), because `score` rounds and saturates.

### 5.3 LLM band routing (summary; the rules are in `llm-adjudication-v1.md`)

A pair that reaches the LLM band is sent to the adjudicator exactly once. Under this label, the only authorized adjudicator is the offline stub (`llm-adjudication-v1.md` §5). The stub always abstains, so every band pair is UNRESOLVED with `matchPath` `LLM_ADJUDICATED`, a non-null `adjudicationRef`, `score` `null`, and the tier-4 reason codes of the stub row of §5.4, which are exactly `LLM_ROUTED`, `LLM_OFFLINE_STUB_ABSTAIN`, `SYNTHETIC_OFFLINE_ADJUDICATION`, in that order (review 571 finding 7).

### 5.4 How adjudicator verdicts map

Each row gives the exact ordered tier-4 reason codes and the rule IDs that follow the tier-3 rule in `rulesFired`. No other tier-4 code or rule ID is written.

| Adjudicator result | Outcome | `matchPath` | Tier-4 reason codes, in this order | `rulesFired` after the tier-3 rule |
|---|---|---|---|---|
| offline stub (always a valid `ABSTAIN`) | UNRESOLVED | `LLM_ADJUDICATED` | `LLM_ROUTED`, `LLM_OFFLINE_STUB_ABSTAIN`, `SYNTHETIC_OFFLINE_ADJUDICATION` | `L-ROUTED`, `L-STUB-ABSTAIN` |
| valid `ABSTAIN` (live) | UNRESOLVED | `LLM_ADJUDICATED` | `LLM_ROUTED`, `LLM_ABSTAIN` | `L-ROUTED`, `L-ABSTAIN` |
| valid `REJECT` (live) | REJECTED | `LLM_ADJUDICATED` | `LLM_ROUTED`, `LLM_REJECT` | `L-ROUTED`, `L-REJECT` |
| valid `ACCEPT` (live) | **UNRESOLVED** | `LLM_ADJUDICATED` | `LLM_ROUTED`, `LLM_ACCEPT_HELD` | `L-ROUTED`, `L-ACCEPT-HELD` |
| invalid output (any validation failure, live) | UNRESOLVED | `LLM_ADJUDICATED` | `LLM_ROUTED`, `LLM_OUTPUT_INVALID` | `L-ROUTED`, `L-OUTPUT-INVALID` |
| not adjudicated (no authorized adjudicator output for the pair) | UNRESOLVED | `PROBABILISTIC` | `LLM_NOT_ADJUDICATED` | `L-NOT-ADJUDICATED` |

`LLM_ABSTAIN` and `LLM_OFFLINE_STUB_ABSTAIN` never appear together: the stub writes only its own row.

**Why an ACCEPT verdict is held.** RR X-14 refuses a whole resolution run if any decision record is ACCEPTED with `LLM_ADJUDICATED` (record 04 E2-c). If this label wrote such records, every decision run that used a live LLM would become unusable for researcher resolution. So under this label, an LLM ACCEPT is UNRESOLVED and enters the review queue. To let an LLM accept, two successor labels are needed: one of this file, and one of RR that changes X-14 (decision sheet SD-4).

## 6. Threshold set `match-thresholds-v1` (R-B4, R-B11)

The thresholds are normative on the integer `W`. Each `score` boundary is the equivalent value, stated for comparison with the README configuration example of record `558` R-B11.

**SD-2 and SD-6 (DECIDED, record `609` §2).** The values are: accept `W ≥ 38`; reject `W ≤ −9`; LLM band `9 ≤ W ≤ 37`; unresolved without LLM `−8 ≤ W ≤ 8`. Every corroboration and acceptance guard of §3.1, §4.1 and §5.1 is kept. The thresholds and the weights were chosen before evaluation and are not empirically calibrated. The README's numerical example thresholds are used under this repository's label `match-scoring-v1` (threshold set `match-thresholds-v1`), not under the example's label. **The example is a configuration example, not a mandatory accuracy target**, and nothing in this file or in its evaluation treats it as one.

| Name | On `W` | Equivalent on `score` | README example |
|---|---|---|---|
| Accept, `T_A` | `W ≥ 38` | score ≥ 0.93 (W = 38 gives 0.9330; W = 37 gives 0.9286) | accept 0.93 |
| LLM band | `9 ≤ W ≤ 37` | 0.65 ≤ score < 0.93 (W = 9 gives 0.6511; W = 8 gives 0.6352) | band 0.65 to 0.93 |
| Unresolved without LLM | `−8 ≤ W ≤ 8` | 0.35 ≤ score < 0.65 | (the example leaves 0.35 to 0.65 implicit) |
| Reject, `T_R` | `W ≤ −9` | score < 0.35 (W = −9 gives 0.3489; W = −8 gives 0.3648) | reject 0.35 |

The `score` column gives the value of s(W) for comparison with the README example only. Under §5.2, no UNRESOLVED or CONFLICT record carries a `score`.

**A-priori justification.**
1. The boundaries are the README example values (0.93, 0.35 and 0.65 to 0.93), carried onto `W` through the score function of §5.2. They were not chosen to look good on any data, because no labeled data was available.
2. At `T_A = 38`, with the guards of §5.1, a tier-3 ACCEPT needs `W ≥ 38` and at least two supporting groups (a named agreement row and a sum of at least `G_S = 10` each). No single group can accept alone. **Accept set, re-enumerated for revision R2 by script** over every combination of group rows of §3.3 and §4.3 (the weight lattice: 2,400 WORK combinations of the TITLE row, the YEAR row and the three AUTHORS parts, and every MENTION combination). The lattice includes some combinations that real features cannot produce, so the reachable accept set is a subset of the one below. Write T, Y and A for the TITLE, YEAR and AUTHORS sums, and "A supports" for the §5.1 rule:
   - **WORK, exactly 198 of the 2,400 lattice cells.** A tier-3 ACCEPT holds exactly when one of these holds:

     | Title row | YEAR = `YEAR_DIST_0` (+10) | `YEAR_ABSENT` (0) | `YEAR_DIST_1` (+3) | `YEAR_DIST_2` (−5) | `YEAR_DIST_GE_3` (−20) |
     |---|---|---|---|---|---|
     | `TITLE_TOKENS_EQUAL` (+40) | A ≥ −12, supporting or not | A supports | A supports | A supports | A supports and A ≥ 18 |
     | `TITLE_J_GE_90` (+30) | A ≥ −2, supporting or not | A supports | A supports | A supports and A ≥ 13 | A supports and A ≥ 28 |
     | `TITLE_J_GE_70` (+15) | A ≥ 13 (then A always supports) | A supports and A ≥ 23 | A supports and A ≥ 20 | A supports and A ≥ 28 | never |
     | `TITLE_TOKENS_EQUAL_SHORT` (+10) | A ≥ 18 (then A always supports) | A supports and A ≥ 28 | A supports and A ≥ 25 | never | never |
     | `TITLE_NO_TOKENS` or `TITLE_J_GE_50` (0) | A = 30 only (`FIRST_FAMILY_EQUAL`, `AUTHOR_J_GE_80`, `TEAM_SIZE_EQUAL`), W = 40 | never | never | never | never |
     | `TITLE_J_GE_30` (−20) or `TITLE_J_LT_30` (−40) | never | never | never | never | never |

     A supporting A is always at least +10, and AUTHORS sums lie in {−40, −30, −25, −20, −15, −10, −5, 0, 5, 10, 15, 20, 25, 30}. A cell with "supporting or not" accepts through TITLE and YEAR, so AUTHORS there needs only enough points: for example `TITLE_TOKENS_EQUAL`, `YEAR_DIST_0` and `FIRST_FAMILY_DIFFERENT` with no author keys (A = −10) gives W = 40 and accepts. Against revision R1 (group sum ≥ 10 alone), exactly one AUTHORS combination stopped supporting: `FIRST_FAMILY_ABSENT`, `AUTHOR_J_GE_50`, `TEAM_SIZE_EQUAL` (A = +10). That removed exactly 5 lattice cells from the accept set, each with no equal year and a TITLE of +40 or +30 (W = 53, 50, 45 with `TITLE_TOKENS_EQUAL`; W = 43, 40 with `TITLE_J_GE_90`). Those pairs now go to the band through `P-SINGLE-GROUP-GUARD`. No cell was added.
   - **MENTION, cross-work (S = none):** `NAME_FOLDED_EQUAL` or `FAMILY_AND_GIVEN_EQUAL` (+25) with `COAUTHOR_2` (+18, W = 43) or `COAUTHOR_GE_3` (+25, W = 50). Nothing else: `FAMILY_EQUAL_INITIALS_COMPATIBLE` (+12) with `COAUTHOR_GE_3` gives 37.
   - **MENTION, same work (S ≠ none), same position:** `NAME_FOLDED_EQUAL` or `FAMILY_AND_GIVEN_EQUAL` (+25) with S = DOI (W = 55) or S = TITLE (W = 50); or `FAMILY_EQUAL_INITIALS_COMPATIBLE` (+12) with S = DOI (W = 42). With S = TITLE it gives 37.
   - **MENTION, same work, different position:** never; it is held by `P-SAME-WORK-POSITION-GUARD`.

   The MENTION accept set is unchanged by revision R2, because every named MENTION row weighs at least +10 (§5.1). An equal year is the weakest supporting agreement. In a one-venue-year population, most pairs share the year, so its support is small in practice. The human decided `G_S = 10` (SD-1); the `G_S = 15` option, under which the year never supports, is evaluated only as an ablation (`er-evaluation-v1.md` §6).
3. At `T_R = −9`, a REJECT needs at least one strong disagreement that the other evidence does not offset. Examples are a different family name, a title overlap below 0.3 or a year distance of 3 or more.
4. The LLM band (from +9 to +37) holds pairs with net positive but insufficient evidence. That is where extra reading of the records could help. The near-neutral band (from −8 to +8) is left UNRESOLVED without LLM routing, following the README example.
5. Pairs between the thresholds are left UNRESOLVED, not forced into a decision.

**Configuration.** The `matching.*` configuration fields (`ConfigFields.scala:445-489`, in `modules/core/src/main/scala/scholarchain/config/ConfigFields.scala` with file SHA-256 `aa425019307f19b8919b5d2b849e62b5b6a250655fa2d845a98c5683540b9c3a`, identical at `4aec975`) may only state these values. They cannot change them: `matching.policyVersion` = `match-scoring-v1`, `acceptThreshold` = 0.93, `rejectThreshold` = 0.35, `llmBandMin` = 0.65 and `llmBandMax` = 0.93. A decision run whose configuration states other values is refused before any write (`INVALID_PARAMETER`, hadoop-engineer). No flag, environment variable or configuration member selects another threshold set. A sensitivity analysis recomputes outcomes offline and never writes decision records (`er-evaluation-v1.md` §6).

## 7. Mapping onto `match-decision-v2` members (R-B10)

`match-decision-v2` is frozen by RR's acceptance (RR §9.1, "Freeze rule"). This label adopts its scoring-member types as they stand and **needs no change to `match-decision-v2`**.

| Member | Value under this label |
|---|---|
| `subjectKind` | `WORK_WORK` or `MENTION_MENTION`, from the candidate's kind |
| `leftId`, `rightId` | the candidate's, in `PairOrder` order. The producer refuses a reversed pair or a self-pair (RR §3) |
| `outcome`, `matchPath` | from the tier that decided (§1, §3 to §5) |
| `candidateId` | copied from the candidate |
| `decisionPolicyVersion` | `match-scoring-v1` |
| `dblpSnapshot`, `openalexSnapshot` | from Dc's `DBLP_EXTRACT` and `SOURCE_NORMALIZE` entries (RR §9 #3, J10) |
| `inputDigest` | §7.1 |
| `rulesFired` | the rule IDs that held, in evaluation order: one tier-1 rule when tier 1 decided; `D-…` when tier 2 decided; otherwise the tier-3 rule. When the pair reached the band, the tier-3 rule is followed by `L-ROUTED` and then one of `L-STUB-ABSTAIN`, `L-ABSTAIN`, `L-REJECT`, `L-ACCEPT-HELD` or `L-OUTPUT-INVALID`. A band pair that was not adjudicated is followed by `L-NOT-ADJUDICATED` alone, and its path is `PROBABILISTIC` (§5.4). All of these are `Text.isToken` values |
| `reasonCodes` | in this order: (1) the group reason codes in the fixed group order (WORK: TITLE, YEAR, AUTHORS first-author, author keys, team size; MENTION: NAME, WORK_CONTEXT S and position, COAUTHOR); (2) the tier-1 codes, which are those of the deciding tier-1 rule in its table's order, or `DOI_ABSENT` or `ORCID_ABSENT` when tier 1 did not decide, then `SIDE_ID_CONFLICT` when the pair has a side conflict and that code is not already the last tier-1 code (the side-conflict code rule, §3.1: it occurs exactly once on such a record, always here, and never on a record without a side conflict); (3) `TITLE_YEAR_AUTHORS_EXACT` or `SAME_WORK_SAME_SLOT_NAME` when tier 2 decided; (4) the code of the deciding tier-3 rule, when it names one in part (4): `SINGLE_GROUP_EVIDENCE`, `SAME_WORK_POSITION_GUARD` or `EVIDENCE_NEAR_NEUTRAL` (`P-ACCEPT`, `P-REJECT`, `P-LLM-BAND` and `P-SIDE-CONFLICT-GUARD` name none here); (5) the tier-4 codes of §5.4, in that table's order; (6) `POINTS=<W>`, with W in canonical decimal (no `+`, no leading zero, `-` for negatives). Each code is a token from the closed list of Appendix B, except `POINTS=<W>`. §11 gives complete lists (E4, E5, E13, E15, E16) |
| `features` | the candidate's features, copied unchanged and in catalog order |
| `score` | §5.2. `null` on CONFLICT and UNRESOLVED |
| `thresholdSetVersion` | `match-thresholds-v1` |
| `adjudicationRef` | `adj1:<32 hex>` (`llm-adjudication-v1.md` §4) when the adjudicator was invoked; otherwise `null`. A stub ref resolves by recomputation from the decision record and its Dc, and a live ref through a hash-bound cache file (`llm-adjudication-v1.md` §4, "Resolving a ref"), so no ref dangles |
| `exactGroupIds`, `exactConflictIds` | copied from the candidate (they are the structured conflict evidence of RR §9 #9) |
| `citedDecisionIds`, `anchorObservationIds`, `anchorGroupId` | `null` (pair kinds, RR §3.1) |
| `provenance` | `producer` `MatchDecisionJob`; `sources` = [the candidate's `left` SourceRef, its `right` SourceRef]; `sourcesPointer` `null`; `runId` the decision run's RunId; `policyVersion` `match-scoring-v1`; `modelVersion` and `promptVersion` are the adjudicator's when it was invoked (the stub's are in `llm-adjudication-v1.md` §5), otherwise `null`; `textHash` `null` |

### 7.1 `inputDigest` (RR §9.1 item 1)

`inputDigest` is the 64 lowercase hex characters of SHA-256 over `IdHash.preimage("scholarchain.match-scoring-input", "v1", fields)`. This is the framing of `IdHash.scala`, with the full digest kept, as for OC-5. The fields, in order:
1. `match-scoring-v1`
2. `match-thresholds-v1`
3. `blockingPolicyVersion`, then `featureSetVersion`, from Dc's `candidate` entry, which the candidate record must match (§0)
4. `candidateId`; the subject kind as the exact ASCII bytes `WORK_WORK` or `MENTION_MENTION`, which are the `match-decision-v2` wire tokens (`DecisionSubjectKind`, `ResolutionIds.scala:15-16`) and the same field RR §9 #3 puts in the `md2` preimage; then `leftId`, `rightId`. The candidate's own `SourceSubjectKind` tokens `WORK` and `MENTION` never enter: the candidate kind `WORK` is written `WORK_WORK`, and `MENTION` is written `MENTION_MENTION` (review 571 finding 2)
5. the decimal count of features, then for each feature in catalog order: `name`, the `status` wire token (exactly `PRESENT`, `MISSING_LEFT`, `MISSING_RIGHT`, `MISSING_BOTH` or `NOT_APPLICABLE`), and `value` in canonical decimal (ASCII digits, no sign, no leading zero; values are never negative), or the zero-length field when the status is not `PRESENT`
6. the decimal count of `exactGroupIds`, then each ID; then the same for `exactConflictIds`
7. the adjudication: `adjudicationRef`, or the zero-length field when there is none; then the validated verdict token (`ACCEPT`, `REJECT`, `ABSTAIN` or `INVALID`), or the zero-length field

Every count is canonical decimal. The framing is `<utf8ByteLength>:<utf8 bytes>,` per field (`IdHash.scala`), so for a WORK pair the preimage starts with the exact bytes `32:scholarchain.match-scoring-input,2:v1,16:match-scoring-v1,19:match-thresholds-v1,` and holds the field `9:WORK_WORK,` after the candidate ID field. For a MENTION pair that field is `15:MENTION_MENTION,`.

No RunId, snapshot, clock, `score`, candidate `provenance` or candidate line bytes enter the digest directly. For a pair that was not routed to the band, a replay of the same candidate content under the same label therefore gives the same `md2` ID (RR §9 #3). For a band pair, field 7 carries `adjudicationRef`, whose cache identity binds the Dc completion SHA-256s of the J01 and J02 runs (`llm-adjudication-v1.md` §4, review 571 finding 6). A J10 replay over the same candidate run gives the same ID. A candidate run rebuilt over new J01 or J02 runs gives band pairs new IDs, because the text the adjudicator would see may have changed. That is a change of decision input, as RR §9.1 item 1 requires. If the adjudicator returns another verdict for the same pair, the digest changes, so the decision gets a distinct ID and no `X-12` collision arises.

### 7.2 Timestamp (R-B10): no contract change

`match-decision-v2` has no timestamp member, and `provenance-v1` has none. Adding one per record would need `match-decision-v3` and a successor label of RR (RR §9.1). A wall-clock value inside each record would also make replays differ byte for byte. **Under this label, the decision timestamp is the decision run's time.** Each record names its run through `provenance.runId`. That run's `run-outcome.json` (`decision-run-outcome-v1`, Hadoop-local, `JOBS.md` J10) carries `startedAt` and `endedAt`, which RR's outcome read (o) checks with the completion. The evaluation report states this mapping (`er-evaluation-v1.md` §2). Decision sheet SD-5 lists the alternatives and what each would change.

### 7.3 Source traceability (R-G3)

Every decision traces back to its source records:
- The decision record carries `candidateId`. Its `provenance.sources` holds the two candidate `SourceRef`s (`sourceType`, `snapshot`, `recordId`). Its `provenance.runId` names the decision run.
- That run's Dc names the candidate run (`runId`, `completionSha256`, `runDir`) and the J01, J02 and J03 upstreams, each with a completion SHA-256 (`JOBS.md` J10, "Dc as J10 writes it").
- A reader can therefore go from any decision to the exact published candidate line, and from there to the J01 or J02 work line and the author slot. Every step is checked by hash. The evaluation join uses this path (`er-evaluation-v1.md` §2).

## 8. Pair-level human review queue (R-B8)

**Which decisions enter.** Every decision with outcome CONFLICT, and every decision with outcome UNRESOLVED (including LLM abstentions, held LLM accepts, invalid LLM outputs and `X-M-ORCID-SHARED-NAME-UNCOMPARABLE`). ACCEPTED and REJECTED decisions do not enter.

**A new contract is needed: `pair-review-queue-item-v1`.** `review-queue-item-v1` is frozen with its two resolution kinds by RR's acceptance, so it cannot take a pair kind. `domain-engineer` implements the new contract in shared `modules/core` source for both variants.
- ID: `prq1:` followed by 32 lowercase hex characters, computed as `IdHash.id("prq1", "scholarchain.pair-review-queue-item", "v1", [decisionId])`. It is a dedicated ID type, and `prq1` is not added to the reserved prefixes, following RR §9's convention.
- Members, all present, with null as JSON `null`, in this order: `schemaVersion` (`pair-review-queue-item-v1`), `reviewItemId`, `kind` (`PAIR_CONFLICT` or `PAIR_UNRESOLVED`, which is the decision's outcome), `queueReason`, `decisionId`, `candidateId`, `subjectKind`, `leftId`, `rightId`, `leftSource` and `rightSource` (`SourceRef`), `decisionPolicyVersion`, `thresholdSetVersion`, `features` (the decision's typed features, copied unchanged and in catalog order), `exactGroupIds`, `exactConflictIds`, `decisionRunId`, `provenance`.
- **`subjectKind` (domain note N10)** is the decision's `match-decision-v2` wire token, exactly `WORK_WORK` or `MENTION_MENTION` (§7.1 field 4). The candidate tokens `WORK` and `MENTION` never appear on an item.
- **The queue run (domain note N10).** Items are written by a queue run of `hadoop-engineer`'s queue job, which has its own RunId, distinct from the decision run's. `decisionRunId` is the decision run's RunId (the `provenance.runId` of the decision record), and `provenance.runId` is the queue run's RunId. `reviewItemId` depends on `decisionId` alone, so a second queue run over one decision run gives items with the same `reviewItemId` and a different `provenance.runId`.
- **`provenance` (review 577 N4)** is a `provenance-v1` record with exactly these members: `producer` `PairReviewQueueJob` (the queue job, not the decision job); `sources` the decision's two `SourceRef`s, left then right (equal to `leftSource` and `rightSource`); `sourcesPointer` `null`; `runId` the queue run's RunId (the decision run is named separately by `decisionRunId`); `policyVersion` `match-scoring-v1`; `modelVersion` `null`; `promptVersion` `null`; `textHash` `null`. It never copies the decision's `modelVersion` or `promptVersion`, because a stub or model version on a queue item would reveal that the pair was routed to the band, and so that `W ≥ T_L`.
- `queueReason` is one token from a closed list that says why the pair needs a human, never which answer the system leans to:
  - `IDENTIFIER_CONFLICT`: every CONFLICT outcome;
  - `IDENTIFIER_NAME_NOT_COMPARABLE`: `X-M-ORCID-SHARED-NAME-UNCOMPARABLE`;
  - `EVIDENCE_INSUFFICIENT`: every other UNRESOLVED outcome, whatever its tier, rule or adjudicator verdict.
- **It carries no `score`, no `POINTS` value, no `matchPath`, no `rulesFired`, no `reasonCodes`, no `adjudicationRef` and no suggested answer**, as RR §4.4 requires for its own items (review 571 finding 11). Those members reveal the system's lean. A `TITLE_J_GE_90` or `ID_DIFFERENT_EVIDENCE_SAME` code points one way, `LLM_ACCEPT_HELD` and `L-ACCEPT-HELD` state an LLM's ACCEPT, and the path `LLM_ADJUDICATED` shows that `W ≥ T_L`. The item keeps the facts: the typed features, the identifier evidence and the two sources. The decision record behind `decisionId` still holds every omitted member. A review tool that follows `decisionId` must not show those members to the reviewer before the reviewer answers. That is a requirement on the tool, whose owner is named when one is built; this label builds none.
- It is produced by a pure core function of one decision record and the queue run's RunId. The RunId enters only `provenance.runId`; every other member, `reviewItemId` included, depends on the decision record alone. So a queue run gives exactly one item per decision that enters the queue, and a second queue run gives its own item per such decision, with the same `reviewItemId` and its own `provenance.runId`. The producing step reads a decision run only through `DecisionRunGate.openDecisionRun`. It is not part of J10's output directory, because RR's gate allows nothing there except the decision files the completion lists (`JOBS.md` J10, layout). The queue run, its layout and its counters belong to `hadoop-engineer`.
- **A queue resolution is never a gold label.** It is never added to any gold or held-out file, and it is excluded from every metric (RR §4.4 and §13, applied to pairs). The queue is selected by the system's own outputs, while gold cards are drawn independently of the decisions.

## 9. Producer duties under this label (RR §9.1 item 4)

J10 writes exactly one record per published candidate, through the core function and encoder only (`JOBS.md` J10). This label adds these duties:
- The core function returns a Left for a candidate whose labels differ from Dc's `candidate` entry (§0), an unsupported label pair (§0), or an invalid feature list, including a status that the catalog does not allow (§0.1). That Left is INTEGRITY `DECISION_NOT_PRODUCED`, never a skipped candidate.
- **Precedence of the Left results (review `627` finding 2).** The function checks in this order, before any tier, group sum or adjudicator call, and returns the code of the first check that fails, so every Left carries exactly one code:
  1. `CANDIDATE_LABEL_MISMATCH`: the candidate's `blockingPolicyVersion` or `featureSetVersion` differs from Dc's `candidate` entry. It comes first because it is a disagreement between two inputs, whatever this label supports, and until it is settled there is no one label pair to judge.
  2. `UNSUPPORTED_FEATURE_SET`: the agreed pair is not `blocking-key-v1` with `candidate-features-v1`.
  3. `INVALID_FEATURE_LIST`: the feature list is not one that `candidate-features-v1.md` allows for the candidate's kind, including any feature with a status its catalog entry does not allow (§0.1). It comes last because validity is judged against the catalog that check 2 has established.

  For example, a candidate whose labels differ from Dc's and whose feature list is also invalid gives `CANDIDATE_LABEL_MISMATCH`; a supported, agreed pair with a `MISSING_LEFT` position gives `INVALID_FEATURE_LIST`.
- The adjudicator is called at most once per candidate, and only for band pairs.
- The function writes nothing else and reads nothing else.

### 9.1 Evidence-class guard under a Production acceptance set (SD-13, DECIDED)

The human adopted the symmetric guard (record `609` §2, SD-13). This is the policy text that `hadoop-engineer`'s change implements, routed through an `entity-resolution-engineer` consult review and then `code-reviewer`. Token names, code locations and tests are `hadoop-engineer`'s.

1. **J10.** When J10 runs under its **Production** accepted scoring set, it refuses when the evidence class it derives for the decision run from its bound inputs is `SYNTHETIC`: that is, when the bound candidate run, or any other upstream it binds, records the class `SYNTHETIC`. The refusal is a REFUSED stop before the decision run directory exists, so no decision record, Dc or outcome file is written. (A suggested token is `PRODUCTION_ACCEPTANCE_SYNTHETIC_INPUT`.)
2. **J11.** When J11 runs under its **Production** accepted set (`ResolutionAcceptance.Production`), it refuses when the evidence class it derives at its step 8a is `SYNTHETIC`, with the same kind of stop: REFUSED, before the resolution run directory exists. Step 8a's existing refusal of the reverse mix (real input under a non-Production acceptance, `SYNTHETIC_ACCEPTANCE_REAL_INPUT`) is unchanged.
3. **Synthetic execution stays available.** SYNTHETIC chains run under the test-only acceptance mechanism (RR F-17, human order `276` §1): a test-only accepted set, kept outside production code and real-run configuration, which may hold an accepted hash as a test copy. No flag, parameter, property, environment variable or configuration member lets a Production run accept SYNTHETIC input. `hadoop-engineer`'s existing Production smoke tests over the SYNTHETIC chain move to a test-only set, and the guard gets its own tests: the refusal with no run directory, in both jobs, and the controls (REAL input under Production; SYNTHETIC input under a test-only set).
4. **Why no RR listing changes.** RR stays frozen, and no RR successor label is needed:
   - The guard acts before a run directory exists, in the job's choice of acceptance set, which RR leaves to `hadoop-engineer` ("How the set is built … is that owner's", RR F-17). It evaluates no RR rule.
   - RR's listings (the refusal rules X-1 to X-15, the binding states, outcomes, memberships, counts, completions and the evidence-class rule of RR §7.1) describe a run that exists. For every run that still exists after the guard (REAL under Production, SYNTHETIC under a test-only set), each listing gives exactly what it gave before. The only combination removed, SYNTHETIC input under Production, produces no run, so it produces no listed record that could differ.
   - RR §7.1 still allows the class `SYNTHETIC`, and X-8 still refuses mixed classes.
   - `match-decision-v2`, `decision-run-completion-v1` and every RR contract keep their bytes and meaning.
5. **Consumers.** The evaluation tool refuses SYNTHETIC runs in evaluation mode whatever this guard does (`er-evaluation-v1.md` §1.3). SD-13 did not select the publication-boundary option, so no Spark or storage reader change is required by this label.

## 10. Limits on empirical calibration (stated plainly)

1. **No labeled calibration data exists.** All 200 selected pairs are an evaluation reserve (record `552`), and their labels must not shape this policy (record `556`). Every weight and threshold here is an a-priori guess. None was tuned.
2. **`score` is not a probability.** No claim such as "93% of pairs with score ≥ 0.93 are true matches" can be made from this file. Only the held-out evaluation can measure precision at these thresholds, and only for its sample.
3. **The held-out sample is small.** 44 + 5 WORK pairs and 132 + 19 MENTION pairs. Interval widths are reported (`er-evaluation-v1.md` §4).
4. **Recall is measured only among blocked candidates.** Blocking recall cannot be estimated (record `535` (6f)). A true match that blocking never paired is invisible to every metric.
5. **The population is narrow.** It is one DAC venue-year OpenAlex sample and a 100-record DBLP export. Pairs that overlap held-out records at record level were excluded. Results do not transfer to other venues or years without new evaluation.
6. **Feature gaps (R-B3, R-B1).** There is no affiliation, venue, citation-neighbourhood or source-reliability evidence in v1. There is no arXiv, Semantic Scholar or repository-URL identifier. DBLP ORCIDs are sparse, so the MENTION exact tier rarely fires. Mention features cannot see work-level identifier conflicts.
7. **The LLM path has no real coverage.** The stub always abstains (`llm-adjudication-v1.md` §5).
8. **Unlabeled development pairs (`er-evaluation-v1.md` §10) can show routing volumes and score distributions only.** They cannot measure accuracy. A change made after looking at them must be a new threshold-set or scoring label, recorded before the freeze.

## 11. Worked synthetic examples (SYNTHETIC; IDs are illustrative)

Each example is derived from the rules above, not from data.

| # | Kind | Features (only those read) | W, by group | Tier and rule | Outcome / path / score |
|---|---|---|---|---|---|
| E1 | WORK | `doiShared`=1, no conflicts, `tokensEqual`=1, `tokenUnion`=6, `year.distance`=0, `firstFamilyEqual`=1, `keyInter`=3, `keyUnion`=3, counts 3/3 | 40 + 10 + (10 + 15 + 5) = 80 | `X-W-DOI-SHARED` | ACCEPTED / `EXACT_ID` / 0.9961 |
| E2 | WORK | `doiShared`=1, `doiDisjoint`=0, `conflictsLeft`=0, `conflictsRight`=0, `tokensEqual`=0, `tokenInter`=1, `tokenUnion`=9 (Jt = 1/9 < 3/10), `year.distance`=4, `firstFamilyEqual`=1, `keyInter`=3, `keyUnion`=3 (Ja = 1), counts 3/3 | TITLE −40, YEAR −20, AUTHORS (10 + 15 + 5) = 30; W = −30 | `X-W-DOI-SHARED-UNCORROBORATED` (TITLE = −40, and W ≤ −9) | CONFLICT / `EXACT_ID` / null |
| E3 | WORK | `doiDisjoint`=1, no conflicts, `tokensEqual`=1, `tokenUnion`=7, `year.distance`=1, `firstFamilyEqual`=1, Ja = 1, counts equal | 40 + 3 + 30 = 73 | `X-W-DOI-DISJOINT-CONTRADICTED` | CONFLICT / `EXACT_ID` / null |
| E4 | WORK | DOI missing on the right side (`doiShared` and `doiDisjoint` `MISSING_RIGHT`), no conflicts, `tokensEqual`=1, `tokenUnion`=5, `year.distance`=0, `firstFamilyEqual`=1, `keyInter`=4, `keyUnion`=4 (Ja = 1), counts 4/4 | TITLE 40 (`TITLE_TOKENS_EQUAL`), YEAR 10 (`YEAR_DIST_0`), AUTHORS 10 + 15 + 5 = 30 (`FIRST_FAMILY_EQUAL`, `AUTHOR_J_GE_80`, `TEAM_SIZE_EQUAL`); W = 80 | tier 1 does not decide (`DOI_ABSENT`); `D-W-TITLE-YEAR-AUTHORS` | ACCEPTED / `DETERMINISTIC_BIBLIOGRAPHIC` / 0.9961 |
| E5 | WORK | DOI missing, no conflicts, `tokensEqual`=1, `tokenUnion`=5, `year.distance`=0, `firstFamilyEqual`=0, Ja < 0.2, counts 2/6 | 40 + 10 + (−10 − 20 − 10) = 10 | `P-LLM-BAND`, then stub | UNRESOLVED / `LLM_ADJUDICATED` / null (s(10) = 0.6667 is not written, §5.2) |
| E6 | MENTION | `orcidShared` and `orcidDisjoint` `MISSING_BOTH`, `conflictsLeft`=0, `conflictsRight`=0, `work.exactIdShared`=1, positions 2/2, team sizes 5/5, `familyEqual`=1, `foldedEqual`=0, `initialsCompatible`=1, `firstGivenEqual` `NOT_APPLICABLE` (one side has an initial only) | NAME 12 (`FAMILY_EQUAL_INITIALS_COMPATIBLE`; the `foldedEqual` row does not apply because it is 0), WORK_CONTEXT 20 + 10 = 30, COAUTHOR 0 (`COAUTHOR_SUBSUMED`); W = 42 | `D-M-SAME-WORK-SLOT-NAME` (`firstGivenEqual` and `initialsCompatible` are both "not = 0", and `initialsCompatible` = 1 supplies the "at least one") | ACCEPTED / `DETERMINISTIC_BIBLIOGRAPHIC` / 0.9484 |
| E7 | MENTION | ORCID missing, no conflicts, `work.exactIdShared` `MISSING_BOTH`, `work.titleTokenInter`=2, `work.titleTokenUnion`=11 (Jw = 2/11 < 9/10), `work.yearDistance`=2, so S = none, `familyEqual`=1, `firstGivenEqual`=1, `initialsCompatible`=1, `foldedEqual`=1, `coauthor.keyInter`=2 | NAME 25 (`NAME_FOLDED_EQUAL`), WORK_CONTEXT 0 (`DIFFERENT_OR_UNKNOWN_WORK`), COAUTHOR 18 (`COAUTHOR_2`); W = 43 | `P-ACCEPT` (2 supporting groups: 25 and 18) | ACCEPTED / `PROBABILISTIC` / 0.9517 |
| E8 | MENTION | ORCID missing, no conflicts, `work.exactIdShared`=0 (both works carry a DOI and they differ), so S = none whatever the work-title features are (S = TITLE needs `work.exactIdShared` not = 0), `familyEqual`=1, `firstGivenEqual`=1, `initialsCompatible`=1, `foldedEqual`=1, `coauthor.keyInter`=0, `keyUnion`=6 | NAME 25 (`NAME_FOLDED_EQUAL`), WORK_CONTEXT 0 (`DIFFERENT_OR_UNKNOWN_WORK`), COAUTHOR −5 (`COAUTHOR_NONE_OF_MANY`); W = 20 | `P-LLM-BAND`, then stub | UNRESOLVED / `LLM_ADJUDICATED` / null |
| E9 | MENTION | ORCID missing, no conflicts, `work.exactIdShared`=1, positions 0/3, `familyEqual`=0, `foldedEqual`=0, `familyEditDistance`=5 | NAME −30 (`FAMILY_DIFFERENT`; the `foldedEqual` row does not apply because it is 0, and `FAMILY_EDIT_1` needs a distance ≤ 1), WORK_CONTEXT 20 − 5 = 15 (S = DOI, positions differ), COAUTHOR 0 (`COAUTHOR_SUBSUMED`); W = −15 | `P-REJECT` | REJECTED / `PROBABILISTIC` / 0.2612 |
| E10 | MENTION | `orcidShared`=1, no conflicts, `familyEqual`=0, `foldedEqual`=0, `familyEditDistance`=4, `work.exactIdShared`=1, positions equal | NAME −30 (`FAMILY_DIFFERENT`; the `foldedEqual` row does not apply because it is 0, and `FAMILY_EDIT_1` needs a distance ≤ 1), WORK_CONTEXT 20 + 10 = 30 (S = DOI, same position), COAUTHOR 0 (`COAUTHOR_SUBSUMED`); W = 0 | `X-M-ORCID-SHARED-NAME-INCOMPATIBLE` (NAME ≤ −25) | CONFLICT / `EXACT_ID` / null |
| E11 | WORK | review 571 finding 4's case: DOI `MISSING_BOTH`, no conflicts, `tokensEqual`=1, `tokenUnion`=3, `year.distance` `MISSING_LEFT`, counts 0/0, `firstFamilyEqual` `MISSING_BOTH`, `keyInter`=0, `keyUnion`=0 | TITLE 40, YEAR 0 (`YEAR_ABSENT`), AUTHORS 0 + 0 + 0 (`FIRST_FAMILY_ABSENT`, `AUTHOR_KEYS_NONE`, `TEAM_SIZE_UNKNOWN`); W = 40. (The 566 draft gave AUTHORS +5 and W = 45, ACCEPTED.) | tier 2 fails (`tokenUnion` < 4, and the missing year fails ≤ 1); `P-SINGLE-GROUP-GUARD` (one supporting group), then stub | UNRESOLVED / `LLM_ADJUDICATED` / null |
| E12 | MENTION | ORCID missing, no conflicts, `work.exactIdShared`=1, positions 1/3, `familyEqual`=1, `foldedEqual`=1, `firstGivenEqual`=1, `initialsCompatible`=1 | NAME 25, WORK_CONTEXT 20 − 5 = 15, COAUTHOR 0; W = 40 | tier 2 fails (positions differ); `P-SAME-WORK-POSITION-GUARD`, then stub | UNRESOLVED / `LLM_ADJUDICATED` / null |
| E13 | WORK | review 577 N1's case: `doiShared` and `doiDisjoint` `MISSING_BOTH`, `conflictsLeft`=0, `conflictsRight`=0, `tokensEqual`=1, `tokenUnion`=5, `year.distance` `MISSING_BOTH`, `firstFamilyEqual` `MISSING_LEFT` (the left first author has no family), `keyInter`=2, `keyUnion`=3 (Ja = 2/3, so ≥ 5/10 and < 8/10), counts 3/3 | TITLE 40 (`TITLE_TOKENS_EQUAL`), YEAR 0 (`YEAR_ABSENT`), AUTHORS 0 + 5 + 5 = 10 (`FIRST_FAMILY_ABSENT`, `AUTHOR_J_GE_50`, `TEAM_SIZE_EQUAL`); W = 50. AUTHORS reaches `G_S` but fires no named agreement row, so it does not support. (Revision R1 counted it, and the pair was ACCEPTED `PROBABILISTIC` with score 0.9697.) | tier 1 does not decide (`DOI_ABSENT`); tier 2 fails (the missing year fails ≤ 1, and `firstFamilyEqual` is not = 1); `P-SINGLE-GROUP-GUARD` (one supporting group: TITLE), then stub | UNRESOLVED / `LLM_ADJUDICATED` / null (s(50) = 0.9697 is not written) |
| E14 | WORK | §5.1's stated consequence: DOI `MISSING_BOTH`, no conflicts, `tokensEqual`=0, `tokenInter`=9, `tokenUnion`=10 (Jt = 9/10), `year.distance`=1, `firstFamilyEqual`=0, `keyInter`=4, `keyUnion`=5 (Ja = 4/5), counts 5/5 | TITLE 30 (`TITLE_J_GE_90`), YEAR 3 (`YEAR_DIST_1`), AUTHORS −10 + 15 + 5 = 10 (`FIRST_FAMILY_DIFFERENT`, `AUTHOR_J_GE_80`, `TEAM_SIZE_EQUAL`); W = 43. AUTHORS fires `AUTHOR_J_GE_80` and meets `G_S`, so it supports | tier 2 fails (`tokensEqual` = 0); `P-ACCEPT` (2 supporting groups: TITLE and AUTHORS) | ACCEPTED / `PROBABILISTIC` / 0.9517 |
| E15 | WORK | the side-conflict code rule in the band: `doiShared` and `doiDisjoint` `MISSING_BOTH`, `conflictsLeft`=1, `conflictsRight`=0, `tokensEqual`=0, `tokenInter`=7, `tokenUnion`=10 (Jt = 7/10, so ≥ 7/10 and < 9/10), `year.distance`=0, `firstFamilyEqual`=1, `keyInter`=1, `keyUnion`=4 (Ja = 1/4, so ≥ 2/10 and < 5/10), counts 3/3 | TITLE 15 (`TITLE_J_GE_70`), YEAR 10 (`YEAR_DIST_0`), AUTHORS 10 − 5 + 5 = 10 (`FIRST_FAMILY_EQUAL`, `AUTHOR_J_GE_20`, `TEAM_SIZE_EQUAL`); W = 35 | tier 1 does not decide (`DOI_ABSENT`, then `SIDE_ID_CONFLICT`); tier 2 fails (`tokensEqual` = 0, and a side conflict); `P-LLM-BAND` (`W < T_A`, so no guard applies), then stub | UNRESOLVED / `LLM_ADJUDICATED` / null |
| E16 | MENTION | the side-conflict code rule on a rejection: `orcidShared` and `orcidDisjoint` `MISSING_BOTH`, `conflictsLeft`=0, `conflictsRight`=2, `work.exactIdShared`=0, `familyEqual`=0, `foldedEqual`=0, `familyEditDistance`=6, `initialsCompatible`=1, `coauthor.keyInter`=0, `coauthor.keyUnion`=5 | NAME −30 (`FAMILY_DIFFERENT`; the `foldedEqual` row does not apply because it is 0, and `FAMILY_EDIT_1` needs a distance ≤ 1), WORK_CONTEXT 0 (S = none, because `work.exactIdShared` = 0; `DIFFERENT_OR_UNKNOWN_WORK`), COAUTHOR −5 (`COAUTHOR_NONE_OF_MANY`); W = −35 | tier 1 does not decide (`ORCID_ABSENT`, then `SIDE_ID_CONFLICT`); tier 2 fails (`work.exactIdShared` is not 1, and a side conflict); `P-REJECT` | REJECTED / `PROBABILISTIC` / 0.0812 |

**E13 as a complete record, under the stub.** `rulesFired` = [`P-SINGLE-GROUP-GUARD`, `L-ROUTED`, `L-STUB-ABSTAIN`]. `reasonCodes` = [`TITLE_TOKENS_EQUAL`, `YEAR_ABSENT`, `FIRST_FAMILY_ABSENT`, `AUTHOR_J_GE_50`, `TEAM_SIZE_EQUAL`, `DOI_ABSENT`, `SINGLE_GROUP_EVIDENCE`, `LLM_ROUTED`, `LLM_OFFLINE_STUB_ABSTAIN`, `SYNTHETIC_OFFLINE_ADJUDICATION`, `POINTS=50`]. `score` = null.

**Re-check for revision R2.** Every example E1 to E12 was re-derived under the named-row rule. None changes: E1 to E4, E6, E9 and E10 are decided by tier 1, tier 2 or `P-REJECT`; E5 and E8 have `W < T_A`; in E7 both supporting groups fire named rows (`NAME_FOLDED_EQUAL`, `COAUTHOR_2`); E11's AUTHORS is 0; E12 is held by its guard. The score values were recomputed: s(80) = 0.9961, s(50) = 0.9697, s(43) = 0.9517, s(42) = 0.9484, s(10) = 0.6667, s(−15) = 0.2612.

**One complete record (E5, under the stub).** `rulesFired` = [`P-LLM-BAND`, `L-ROUTED`, `L-STUB-ABSTAIN`]. `reasonCodes` = [`TITLE_TOKENS_EQUAL`, `YEAR_DIST_0`, `FIRST_FAMILY_DIFFERENT`, `AUTHOR_J_LT_20`, `TEAM_SIZE_FAR`, `DOI_ABSENT`, `LLM_ROUTED`, `LLM_OFFLINE_STUB_ABSTAIN`, `SYNTHETIC_OFFLINE_ADJUDICATION`, `POINTS=10`]. `P-LLM-BAND` adds no code. `score` = null.

**E4 as a complete record (domain note N13).** `rulesFired` = [`D-W-TITLE-YEAR-AUTHORS`]. `reasonCodes` = [`TITLE_TOKENS_EQUAL`, `YEAR_DIST_0`, `FIRST_FAMILY_EQUAL`, `AUTHOR_J_GE_80`, `TEAM_SIZE_EQUAL`, `DOI_ABSENT`, `TITLE_YEAR_AUTHORS_EXACT`, `POINTS=80`]. `score` = 0.9961. `adjudicationRef`, `provenance.modelVersion` and `provenance.promptVersion` are null.

**E15 as a complete record, under the stub.** `rulesFired` = [`P-LLM-BAND`, `L-ROUTED`, `L-STUB-ABSTAIN`]. `reasonCodes` = [`TITLE_J_GE_70`, `YEAR_DIST_0`, `FIRST_FAMILY_EQUAL`, `AUTHOR_J_GE_20`, `TEAM_SIZE_EQUAL`, `DOI_ABSENT`, `SIDE_ID_CONFLICT`, `LLM_ROUTED`, `LLM_OFFLINE_STUB_ABSTAIN`, `SYNTHETIC_OFFLINE_ADJUDICATION`, `POINTS=35`]. `score` = null. Before revision R3 this record carried no `SIDE_ID_CONFLICT` (domain B1).

**E16 as a complete record.** `rulesFired` = [`P-REJECT`]. `reasonCodes` = [`FAMILY_DIFFERENT`, `DIFFERENT_OR_UNKNOWN_WORK`, `COAUTHOR_NONE_OF_MANY`, `ORCID_ABSENT`, `SIDE_ID_CONFLICT`, `POINTS=-35`]. `score` = 0.0812.

**Re-check for revision R3 (domain B1).** Every example E1 to E14 has no side conflict (E2, E6 and E13 state 0 and 0; the others state "no conflicts"), so none gains `SIDE_ID_CONFLICT`, and no outcome, path, rule, `W` or score changes. E4, E7 and E8 now list every feature they read. The side-conflict code rule changes reason codes only, so the accept sets of §6 item 2 are unchanged: WORK 198 of 2,400 lattice cells, and the MENTION sets as listed (every tier-3 accept already required no side conflict). `reasonCodes` is not a field of `inputDigest` (§7.1), so no `md2` ID changes. New score values: s(−35) = 0.0812; s(80) = 0.9961 as before.

**Re-check for revision R4 (review `627` finding 1).** With `familyEqual` = 0, the `NAME_FOLDED_EQUAL` row is the only NAME row that does not require `familyEqual` = 1, so `foldedEqual` decides between −30 and +25. E9, E10 and E16 now state `foldedEqual` = 0, and E7 and E8 now list the work features that give S = none. Every changed example was re-derived; none changes:
- E7: S = none (`work.exactIdShared` not present, and Jw = 2/11 fails ≥ 9/10), NAME 25, COAUTHOR 18, W = 43; tier 2 fails (`work.exactIdShared` is not 1); `P-ACCEPT` with two supporting groups (`NAME_FOLDED_EQUAL`, `COAUTHOR_2`); ACCEPTED / `PROBABILISTIC` / 0.9517.
- E8: S = none (`work.exactIdShared` = 0), NAME 25, COAUTHOR −5, W = 20; tier 2 fails; `P-LLM-BAND`, then stub; UNRESOLVED / `LLM_ADJUDICATED` / null.
- E9: W = −30 + 15 + 0 = −15; tier 2 fails (`familyEqual` is not 1); `P-REJECT`; REJECTED / `PROBABILISTIC` / 0.2612.
- E10: W = −30 + 30 + 0 = 0; NAME ≤ −25, so `X-M-ORCID-SHARED-NAME-INCOMPATIBLE`; CONFLICT / `EXACT_ID` / null.
- E16: W = −30 + 0 − 5 = −35; `P-REJECT`; REJECTED / `PROBABILISTIC` / 0.0812, with the complete record above unchanged.

Had `foldedEqual` been 1 in E16, NAME would be +25 and W = 20, so the pair would go to the band; in E10 NAME would be +25 and W = 55, so `X-M-ORCID-SHARED` would accept; in E9 W = 40 with S ≠ none and different positions, so `P-SAME-WORK-POSITION-GUARD` would hold it. That is why the value is stated. No rule, weight, threshold or accept set changes.

`test-engineer` derives the expected values independently, including the score text for every W in [−100, 80], in both build variants.

## 12. Later implementation steps and their owners

| Step | Owner | Gate |
|---|---|---|
| The pure scoring function `MatchScoring` (tiers, groups, W, thresholds, score, reason codes, rule IDs, the `inputDigest` of §7.1), the offline stub adjudicator, the `adjudicationRef` and cache key, and codecs for `pair-review-queue-item-v1`, `llm-adjudication-output-v1` and `llm-adjudication-record-v1`. All in shared `modules/core` source, one source set for `core` (Scala 3) and `core212` (Scala 2.12), with tests passing in both variants | `domain-engineer` | ER consult review, then `code-reviewer`; `sbt check` |
| J10 `DecisionPipeline` and `LocalDecisionRunner`, the configuration equality check of §6, the J10 accepted scoring set (only after a human acceptance record), adjudication counters, the pair review-queue run, the mapping of J10 output to the README layout `match-decisions/policy=…/run_id=…/` (R-B11), and the Production evidence-class guard of §9.1 in J10 and J11 (SD-13), with its tests and the move of the SYNTHETIC smoke tests to a test-only set | `hadoop-engineer` (the S3 copy belongs to `storage-engineer` in Phase 7) | Deterministic sample run; ER consult review of §9.1 before `code-reviewer`; ER consult on any semantic point |
| The JSON Schema documents for `llm-adjudication-request-v1` and `llm-adjudication-output-v1` under `prompts/schemas`, the prompt text aligned to `llm-adjudication-v1.md` §2.4 and §3 check 10, and the live adjudication client and cache fill (separately authorized) | `rag-engineer` | Groundedness evaluation; a contract test that the schema and the core validator agree |
| Evaluation tooling: return-file validator, join, metrics, researcher-level metrics, sensitivity grid, error extraction, freeze manifest, development-set disjointness check specification | `entity-resolution-engineer` (`modules/entity-resolution/**`) | Synthetic-label tests; `er-evaluation-v1.md` |
| Independent expected values, cross-variant agreement, the leakage guard (R-G6), and adversarial LLM outputs (R-X3) | `test-engineer` (`tests/**`) | Exact pass and fail report |
| Review of every change | `code-reviewer` | APPROVE or REQUEST_CHANGES |

## Appendix A. Rule IDs (closed)

Tier 1: `X-W-DOI-SHARED-SIDE-CONFLICT`, `X-W-DOI-SHARED-UNCORROBORATED`, `X-W-DOI-SHARED`, `X-W-DOI-DISJOINT-CONTRADICTED`, `X-W-DOI-DISJOINT`, `X-M-ORCID-SHARED-SIDE-CONFLICT`, `X-M-ORCID-SHARED-NAME-INCOMPATIBLE`, `X-M-ORCID-SHARED-NAME-UNCOMPARABLE`, `X-M-ORCID-SHARED`, `X-M-ORCID-DISJOINT-CONTRADICTED`, `X-M-ORCID-DISJOINT`.
Tier 2: `D-W-TITLE-YEAR-AUTHORS`, `D-M-SAME-WORK-SLOT-NAME`.
Tier 3: `P-ACCEPT`, `P-REJECT`, `P-SINGLE-GROUP-GUARD`, `P-SIDE-CONFLICT-GUARD`, `P-SAME-WORK-POSITION-GUARD`, `P-LLM-BAND`, `P-UNRESOLVED-BAND`.
Tier 4: `L-ROUTED`, `L-STUB-ABSTAIN`, `L-ABSTAIN`, `L-REJECT`, `L-ACCEPT-HELD`, `L-OUTPUT-INVALID`, `L-NOT-ADJUDICATED`.

## Appendix B. Reason codes (closed, plus `POINTS=<W>`)

Groups: every code named in §3.3 and §4.3.
Tiers: `DOI_SHARED`, `DOI_DISJOINT`, `DOI_ABSENT`, `ORCID_SHARED`, `ORCID_DISJOINT`, `ORCID_ABSENT`, `SIDE_ID_CONFLICT`, `ID_SAME_EVIDENCE_DIFFERENT`, `ID_DIFFERENT_EVIDENCE_SAME`, `NAME_NOT_COMPARABLE`, `TITLE_YEAR_AUTHORS_EXACT`, `SAME_WORK_SAME_SLOT_NAME`, `SINGLE_GROUP_EVIDENCE`, `SAME_WORK_POSITION_GUARD`, `EVIDENCE_NEAR_NEUTRAL`.
LLM: `LLM_ROUTED`, `LLM_ABSTAIN`, `LLM_OFFLINE_STUB_ABSTAIN`, `SYNTHETIC_OFFLINE_ADJUDICATION`, `LLM_REJECT`, `LLM_ACCEPT_HELD`, `LLM_OUTPUT_INVALID`, `LLM_NOT_ADJUDICATED`.
Score: `POINTS=<W>`.

Vocabulary check (the `candidate-features-v1.md` §8 rule applies to feature names, not to decision codes). Decision codes may use outcome words. No code embeds a source value, name, title or identifier.

## Change log

### R4: work order 5A-ER-SCORE-R4 (record `628`), for review `627` (REQUEST_CHANGES on the R3 bytes `6a280d3f…`, MS only)

This revision left the file DRAFT. Written against the R3 bytes `6a280d3f…`. No weight, threshold, rule condition, rule order, outcome, `matchPath`, `rulesFired` value, reason code placement, `inputDigest` field or score value changed. The LA pin, its "written against" hash `8cb4affa…1c50` and the single placeholder occurrence are unchanged.

| Item | Edit in this file |
|---|---|
| `627` finding 1 (LOW) examples omit features | §11: E9, E10 and E16 state `foldedEqual` = 0 and give W by group; E7 and E8 list the work features behind S = none (E7: `work.exactIdShared` `MISSING_BOTH`, Jw = 2/11, `work.yearDistance` = 2; E8: `work.exactIdShared` = 0); new R4 re-check: every changed example re-derived, none changes, and what `foldedEqual` = 1 would have given |
| `627` finding 2 (LOW) Left precedence | §9: the check order `CANDIDATE_LABEL_MISMATCH`, then `UNSUPPORTED_FEATURE_SET`, then `INVALID_FEATURE_LIST`, with reasons and an example; the invalid-list code named; §0 and §0.1 point to it |
| `627` finding 3 (LOW) queue item wording | §8: the item is a function of one decision record and the queue run's RunId, which enters only `provenance.runId`; one item per entering decision per queue run |
| `627` INFO-1 | No edit (EV and DS are final; the acceptance-time count of the placeholder is limited to this file) |

### R3: work order 5A-ER-SCORE-R3 (record `619`), for review `618` (REQUEST_CHANGES on the R2 bytes `960c9d5c…49ad`) and `domain-engineer`'s reconciliation (record `619`)

This revision left the file DRAFT. Written against the R2 bytes `960c9d5c…49ad`. No weight, threshold, rule condition, rule order, outcome, `matchPath`, `rulesFired` value, `inputDigest` field or score value changed. One reason-code placement rule was added (B1), which adds `SIDE_ID_CONFLICT` to records that lacked it and changes no other code.

| Item | Edit in this file |
|---|---|
| Domain B1 (BLOCKER) prose and table disagree on side conflicts | §3.1: the "never silently accepted" sentence names every tier-3 rule that can decide a side-conflict pair; new "Side-conflict code rule": `SIDE_ID_CONFLICT` exactly once on every record of a pair with a side conflict, as the last code of part (2), in every tier; §3.1 and §4.1 notes for the disjoint rows and `DOI_ABSENT`/`ORCID_ABSENT`; §5.1: the `P-SIDE-CONFLICT-GUARD` row writes its code through that rule; §7 `reasonCodes` parts (2) and (4) restated; §11: new E15 (band) and E16 (`P-REJECT`) with complete records, and the R3 re-check (every earlier example unchanged; accept sets unchanged; no `md2` ID changes) |
| `618` finding 1 | Header: the LA "written against" hash updated to the R3 LA bytes `8cb4affa…1c50` |
| `618` finding 2 (LOW) DRAFT-time statements | Header "Acceptance procedure": the placeholder sentence is stated for the DRAFT bytes (once) and the accepted bytes (nowhere); the sentence that no acceptance edit had been made is replaced by one that stays true; "Companions" no longer says "both DRAFT"; change-log wording "stays DRAFT" put in the past tense |
| `618` advisory (position) | §0.1: the eight features that the catalog makes `PRESENT`-only, confirmed from `candidate-features-v1.md` §3 and §4; any other status is an invalid feature list (a Left), so a same-work pair cannot avoid the position guard; §9 |
| Domain N3 | New header row "Core file pins": the seven core file pins bind the exact bytes the citations were checked against; an additive edit keeps the label; every edit of a pinned file needs an ER consult review; a non-additive edit needs a successor label |
| Domain N7 | §0: the labels come from Dc's `candidate` entry; a mismatch with the candidate is a Left (`CANDIDATE_LABEL_MISMATCH`); §7.1 field 3; §9 |
| Domain N8 (optional) | §4.1: the `W ≤ T_R` clause of the shared-ORCID rows adds no case under these weights, stated |
| Domain N10 | §8: `subjectKind` is the decision wire token; the queue run's RunId is `provenance.runId`, distinct from `decisionRunId`, and `reviewItemId` does not depend on it |
| Domain N13 | §11: E4 lists every feature it reads, with W = 80 and a complete record; E3, E5, E7, E8 and E9 state their conflict counts, and E7 and E8 their name features |
| `618` findings 3 to 5; domain N4, N11, N14 | No edit here (`er-evaluation-v1.md`, `scoring-decision-sheet.md`, `llm-adjudication-v1.md`) |

### R2: work order 5A-ER-SCORE-R2b (record `610`, resuming `578`), human order record `609` §1 and §2, for review `577` (REQUEST_CHANGES on the R1 bytes `80029ab8…`)

This revision left the file DRAFT. The human's decisions SD-1 to SD-14 are implemented exactly (`scoring-decision-sheet.md`). The thresholds, the weights and the W ranges [−100, 80] and [−35, 55] are unchanged, so every score value in §6 and every grid value of `er-evaluation-v1.md` §6 is unchanged (re-checked by script).

| Item | Edit in this file |
|---|---|
| N1 (MEDIUM) supporting group vs rationale | §5.1: a supporting group must fire a named agreement row **and** meet `G_S` = 10; the table of named rows per group; what changes (AUTHORS only) and the stated consequence (`AUTHOR_J_GE_80` with `FIRST_FAMILY_DIFFERENT`); §0.1; §6 item 2: accept set re-enumerated by script (WORK 198 of 2,400 lattice cells, 5 cells removed, none added; MENTION unchanged); §11: new E13 (the reviewer's W = 50 case, now UNRESOLVED) with its complete record, new E14, and the re-check of E1 to E12 |
| N2 (LOW) false "in practice" gloss | §6 item 2: the gloss deleted and replaced by the exact table |
| N4 (LOW) queue `provenance` undefined | §8: every `provenance-v1` member of `pair-review-queue-item-v1`, producer `PairReviewQueueJob`, null model and prompt, with the reason |
| N9 (LOW) placeholder literal three times | Header: the placeholder literal now occurs once, in "Inputs, pinned"; the "Acceptance procedure" row and this log refer to it without the literal and state that every check reads only that row |
| N10 (LOW) small corrections | §0: `position.*` is also read by §5.1's guard; header: six core contract files pinned by file SHA-256 (identical at `4aec975` and in the working tree), replacing "the working tree of base commit `4aec9756`"; §6: `ConfigFields.scala` pinned by SHA-256 |
| N3, N5, N6 (LOW) | No edit here (`er-evaluation-v1.md`) |
| N7, N8 (LOW) | No edit here (`llm-adjudication-v1.md` §4, §5, §6) |
| SD-1 | §5.1 as for N1 |
| SD-2 | Opening statement and §6: the values, the kept guards, and "chosen before evaluation, not empirically calibrated" |
| SD-3 | §3.1: decided reading (i); new paragraph "never silently accepted" naming every rule that handles an identifier disagreement or side conflict |
| SD-4, SD-5 | No change of substance: the stub (§5.3), the run-level timestamp (§7.2), null `score` on CONFLICT and UNRESOLVED and the `score`/`POINTS` distinction (§5.2), the three additive contracts (§8; `llm-adjudication-v1.md`), `md2` and RR unchanged |
| SD-6 | §6: the README example under this label; not a mandatory accuracy target |
| SD-11 | §5.1: the hold is the decided option |
| SD-13 | New §9.1: the symmetric Production guard for J10 and J11, synthetic execution through the test-only mechanism, and why no RR listing changes; §12 hadoop row |
| Header | Status, Authority, Companions; "LA pin" row renamed "Acceptance procedure (exact final bytes)"; LA "written against" hash updated to the R2 LA bytes |
| rag F1 to F11 | §12 rag row: both schema documents and the prompt alignment to `llm-adjudication-v1.md` §2.4 and §3 check 10 |

### R1: work order 5A-ER-SCORE-R1 (record `572`), for review `571` (REQUEST_CHANGES on the 566 bytes `303a7bf1…`)

This revision left the file DRAFT. Each row maps a finding of record 571 to the edits made in this file. Findings that need no edit here are listed with the file that carries them.

| Finding | Edit in this file |
|---|---|
| 1 (MEDIUM) LA not pinned | Header: LA added to "Inputs, pinned" with the placeholder token and the reviewed DRAFT hash; new "LA pin" row with the chosen mechanism (the pin, not joint acceptance) and the acceptance order that avoids a self-referential hash |
| 2 (MEDIUM) subjectKind bytes | §7.1 field 4: the exact ASCII tokens `WORK_WORK` and `MENTION_MENTION`, with the mapping from the candidate's `WORK` and `MENTION`; field 5: the status tokens and canonical decimal; the framed preimage prefix bytes |
| 3 (MEDIUM) absent-capable ordered comparisons | §0.1: the absent-status rule for every comparison operator, two-feature comparisons, "is not = v" and arithmetic, with the affected rows named |
| 4 (MEDIUM) accept guard vs rationale | §5.1: "positive group" replaced by "supporting group" (sum ≥ `G_S` = 10, one bit) with its reason; §3.3: `TEAM_SIZE_UNKNOWN` when either author count is 0; §6 item 2: the rationale restated as the enumerated accept set; §0.1: `G_S` named; §11: E11 is the finding's case (now held). Grid re-check: the thresholds, the W ranges [−100, 80] and [−35, 55], and every score value in §6 and in the sensitivity grid are unchanged, because no weight bound and no threshold moved |
| 5 (MEDIUM) disjointness | No edit here (`er-evaluation-v1.md` §10, §8) |
| 6 (MEDIUM) cache does not bind what the model sees | §0 "Pair-local": names the Dc upstream completion SHA-256s; §7.1: band-pair ID stability restated |
| 7 (LOW) stub code order | §5.3 and §5.4: one table with the exact ordered tier-4 codes and rule IDs per adjudicator result; §7 `reasonCodes`: the full six-part order; §11: one complete record (E5) |
| 8 (LOW) tier 2 allowed `initialsCompatible` = 0 | §4.2: `f.name.initialsCompatible` is not = 0 added, with its reason |
| 9 (LOW, advisory) homonymous coauthors | §5.1: `P-SAME-WORK-POSITION-GUARD` (decision sheet SD-11, recommended option); Appendix A and B; §11 E12 |
| 10 (LOW) score on UNRESOLVED | §5.2 and §7: `score` is null on CONFLICT and UNRESOLVED; E5 and E8 updated |
| 11 (LOW) queue items leak the system's lean | §8: `rulesFired`, `reasonCodes`, `matchPath`, `adjudicationRef` and `outcome` removed from `pair-review-queue-item-v1`; `queueReason` (closed, lean-free) and `features` added; requirement on a future review tool stated |
| 12 (LOW) dangling `adj1:` refs | §7 `adjudicationRef`: points to the resolution rule (`llm-adjudication-v1.md` §4) |
| 13 (LOW) leakage guard unspecified | No edit here (`er-evaluation-v1.md` §13); §12's `test-engineer` row is unchanged and now has a specification to test |
| 14 to 19 (LOW) | No edit here (`er-evaluation-v1.md`, `scoring-decision-sheet.md`) |
| 20 (LOW) selection-tool ownership | No edit here (`scoring-decision-sheet.md` SD-14, `er-evaluation-v1.md` §12) |
| 21 (LOW) E2 and E6 underspecified | §11: E2 and E6 list every feature they read, including `tokensEqual` = 0 (E2) and `foldedEqual` = 0 (E6), with the row that applies |
