# Record 167: obligation 4 — return to the human (human order 90): final DRAFT policy, synthetic count examples, decisions

Assembled by the orchestrator. **Obligation 4 is NOT complete. No real researcher count exists or is claimed.** No decision run, no resolution run, no AWS, no acquisition. Packets 01 and 02 held out; aggregate gold tracker unchanged (issued 10, reviewed 0).

## 1. The policy

`modules/entity-resolution/policy/researcher-resolution-v1.md`, sha256 `541988099851c878e49080aa63abb44be58cedffddb988ffcc81c87969617054`, 565 lines, untracked, **DRAFT. Not effective.** (X-9 refuses every run while DRAFT).

- **Code review:** APPROVE at this hash (record 164; 13th review round on this file since record 96: records 99, 105, 115, 121, 129, 133, 137, 145, 149, 155, 160, 164). Six non-blocking observations O1-O6 carried below.
- **Independent derivation:** test-engineer reference pinned to this hash (record 166), orchestrator-observed `selftest` `TOTAL 1793 checks: 1793 passed, 0 failed; 0 findings`, `--check` `vectors file matches`; 242 SYNTHETIC vectors (65 producing, 177 refusing), 7 negative controls each failing the gate; every behavioural RC has a biting mutation. Four findings F-1..F-4 below.
- **Not yet done:** code review of the two tests/** files; Scala binding (no implementation exists — `match-decision-v2`, the decision-run completion and `researcher-count-v1`/`researcher-membership-v1` contracts are domain-engineer proposals; the decision/resolution jobs are unowned until the factory diffs are ratified).
- Pass history: A1 (record 96) … A12 (record 162); diffs `96-…a1.diff` … `162-…a12.diff`.

## 2. Synthetic count examples (policy §10; each re-derived by code-reviewer and pinned by test-engineer)

| Example | Input (summary) | Result once accepted |
|---|---|---|
| X1 | (d11, o11) ACC; o11 carries OpenAlex author `A<p>` | 1 researcher `scr1:H(OPENALEX, A<p>)`, 2 MAPPED |
| X2 | chain d21–o21–d22–o22 ACC plus (d21, o22) REJ | not split, not minted: 4 CONFLICT(C-1), 1 review item |
| X3 | (d31, o31) ACC with two ORCIDs | 2 CONFLICT(C-4) |
| X4 | same work, repeated name, 3 decisions | 4 CONFLICT(C-3); d43/o43 UNCOVERED; without the third decision 2 UNRESOLVED(UNANCHORED) |
| X5 | duplicate decisions ACC + UNR on one pair | 2 CONFLICT(DUPLICATE_DISAGREES); refused variants [X-11], [X-12] |
| X6 | REJ, REJ, UNR | 3 COVERED_ALL_REJECTED, 2 UNRESOLVED(DECISION_UNRESOLVED), 0 researchers |
| X7 | d71 with no partner | UNCOVERED, counted at run level (`NO_CROSS_SOURCE_PARTNER` 1) |
| X8 | one OpenAlex author on two works, one decided | ALL: mentions 3, MAPPED 2, UNCOVERED 1, 1 researcher; contrast (both decided): 4 CONFLICT(C-7), 0 researchers (the E6.1-A cost) |
| X9 | two DBLP homonym suffixes | 3 CONFLICT(C-8); contrast 3 MAPPED, 1 researcher |
| X10 | one ORCID on two minted researchers (E5-A) | 2 researchers, MAPPED 4, `orcidsSplitAcrossResearchers` 1 |
| §10 combined | all of the above in one run | ALL row 12/11/2/4/2/3/1, 1 researcher, resolution coverage 6/11 (per policy §10 table) |

While DRAFT, every one of these runs is refused with exactly [X-9] and writes nothing.

## 3. Rule changes requiring your decision

Grouped; full text in the cited records.

**Refusal scope and listing (records 107/112/117/125):** RC-1 (S1: X-1 → only X-1, X-6, X-9), RC-2, RC-5 (per-record evaluation), RC-11 (evaluation-scope table S1-S4; **open sub-choice: X-2 not added to S1, as drafted; the alternative adds it**), RC-12, RC-21 (X-1 reads only listed files of a strictly read completion).
**Binding (records 117/125/131/135/158/162):** RC-9 (one definition of "bound", five slots, field by field), RC-22 (decision run bound only with strict completion naming its RunId/snapshot and all listed files present with listed SHA-256), RC-23/RC-33 (§2.1 field-sources table; no run manifest read), RC-24 + **RC-35** (J01/J02 own label = single label on their records; **an OpenAlex J02 with zero works lines is refused (X-2); alternative: take the Cc `SOURCE_NORMALIZE` label**), RC-36 (listed paths relative, no `.`/`..`, listed once), RC-41/RC-42 (no symbolic link below the run directory; no two listed paths naming one file), **RC-44 (revised)** (file checks by no-follow directory handles, read-before-open, equal non-null fileKey, fail closed; local file system only; run directory reached through a link is followed — **alternative: refuse such runs**; evidence: orchestrator JDK 17 probes `155-jdk-probe/`).
**Input integrity (records 112/117/125/135/141):** RC-3 (a mention's source is its run of origin), RC-4/RC-16/RC-29 (X-7 widened: provenance, undecodable lines, J03/J04 lines), RC-26/RC-27 (decision lines must be canonical encodings; else X-7), RC-40 (mention whose work has zero or several decoding works lines → X-7), RC-43 (X-5 counts only decoding works lines), RC-13, RC-14, RC-15 (X-6 is an allow-list), RC-17/RC-30 (X-8 evidence classes), RC-18 (X-9 configuration exact), RC-19, RC-20, RC-6, RC-7.
**Outputs:** **RC-39** (each `authorship-v1` line carries its work's `year`, null exactly when the work has none — matches J07 and J09; **alternative: a separate contract**), RC-31/RC-32/RC-37 (read sets narrowed and closed).
**Same-source pairs:** **R1 = X-13** (refuse any MENTION–MENTION decision record of any outcome linking two mentions of the same source; scope narrowed by RC-7, RC-8 (same-source WORK–WORK not refused), RC-19).
**Earlier confirmations:** R2-R6 (record 102: listing order, duplicate counters, histogram basis, breakdown order, inputDigest tag required).

## 4. Questions carried from earlier records

- Record 96 Q1-Q9 / record 99 H1-H6: C-8 dormant on current J01 output (Q1/H6); T-11 for wrong ORCID diagnostics (Q2); review item when `orcidsSplitAcrossResearchers` > 0 (Q3); `NOT_RECORDED` refuses only for invariant-read counters (Q4/H1); refuse an ACCEPTED `LLM_ADJUDICATED` decision (Q5/H5); OC-5 details for domain-engineer (Q6); **label kept as `researcher-resolution-v1` despite the change rule (Q7/H4)**; asserted ORCID only in the run tree under E5-A (Q8); "a changed value needs a new label" for 1024 (Q9/H2); §5.3 deletions (H3).
- **Factory diffs (record 95, UNRATIFIED):** 95a (`docs/agents.md` ownership refinement, E1-a) and 95b (hadoop-engineer role law; owner recommends ratifying both together); scope question "in every version" (puts existing `match-decision-v1` and `researcher-v1` under ER semantic ownership) vs "new versions only".
- **Guard vs scratchpad (record 139):** `guard-dangerous.sh` blocks subagent Write/Edit outside the project while work orders direct scratch files to the session scratchpad; subagents now use Bash there. Decide whether factory-engineer should change the guard or the orders should change.

## 5. Open non-blocking items (record 164 O1-O6, record 166 F-1..F-4)

- O1/F-2: a FIFO at a directory segment may hang the gate (unverified recollection of JDK internals; no silent loss).
- O2/F-1: Dc listing zero files in a run directory that does not open — two readings (S4 vs S2 [X-2]); contrived.
- O3: any failed open → absent vs failed first read → not strict (fd exhaustion can flip [X-1] vs [X-2]; refused either way).
- O4: run-directory link re-pointed after the completion is read — undocumented residual (SHA-256 bound).
- O5: wording at :84 (iii). O6: probe 2 does not show non-null fileKey (probe 1 does).
- F-3: hash "written forms" unstated (pinned as hex case only). F-4: JSON `1024.0` vs integer 1024 unpinned.
- Risk: no T-invariant recomputes the authorship year (only the test reference does).

**Recommendation:** order one final narrow wording pass for O1, O2/F-1, O3, F-3 and F-4 together with your rule decisions (each is a one-sentence fail-closed choice), then a confirmation review and a reference refresh against that diff only; then accept.

## 6. What acceptance does and does not do

Acceptance changes the Status row (lifting X-9) and nothing else. No run can produce a count until: domain-engineer contracts (`match-decision-v2` with canonical encoding and out-of-order decode, the decision-run completion, `researcher-count-v1`, `researcher-membership-v1`); the factory ratification naming the decision/resolution job owner; a decision run under an accepted match policy; a resolution run; and a separate human order for any real run. Obligation 4 stays open until a traceable resolution run exists.

## 7. Also pending your review

- Commit 62fb992 result (record 91); post-commit replay (needs separate authorization and a clean tracked tree — the tracked `datasets/**` changes from U4 A2 must be committed or set aside first).
- U4 A2 issuance (record 157; executable order text in record 153).

## 8. Repository gate (observed)

`sbt -batch -java-home /usr/lib/jvm/java-17-openjdk-amd64 check` on the working tree (HEAD 62fb992 plus the untracked policy and reference and the uncommitted U4 A2 `datasets/**` changes): exit 0, `[success] Total time: 573 s`, 0 `[error]` lines; contractTests 932, core 1783, core212 1783, hadoop 2030, sparkAnalytics 97, entityResolution/rag/services/storage 0 — all Passed; marker `2026-11-09T01:58:29.709526138Z`. Output stored as `gates/check-167/check.out.txt` (sha256 `3647c1cf36e077d0fb101af197bbeaa2acddd8374fdccccc5b49de97ae26ebc0`). The researcher-resolution reference has no Scala binding, so this gate does not exercise it; its own selftest is the evidence (§1).
