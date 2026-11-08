# Record 60: Phase 5A first engineering checkpoint (orchestrator)

**Baseline.** Order received at `6a4182d9…` (parent `b0b05c77…`, both verified). During the session `main` advanced to the human's docs-only commit `234cc8ccafaa29a6a35791bcc91c0465b687d8df` ("docs: clarify Phase 4 report attribution", on `origin/main`); modules and tests unchanged. The 67 pre-existing untracked `docs/agent-runs/phase-04/**` entries are untouched. **Nothing is staged, committed or pushed.** No AWS, no acquisition, no deletion. Both new policy pairs are DRAFT.

Status words: **DELIVERED** = exists and passed its own gate and review, still uncommitted; **PROPOSED** = text exists, not approved for execution; **BLOCKED** = waits on a named decision; **OPEN** = obligation not discharged.

## 1. Obligation ledger (record 03 §5 numbering)

| # | Obligation | Status at this checkpoint | Evidence (records) | What still discharges it |
|---|---|---|---|---|
| 1 | J09 researcher-level export over match decisions | **PROPOSED, OPEN.** Producer/consumer contract proposal delivered: J09 `matchDecisions` binding, `graph-export-manifest-v2`, reader invariants, the 13 gaps of `match-decision-v1` | 04 §C.1–C.2; 08–42 (researcher policy) | Human E1/E5–E7/OC decisions → accepted researcher policy → domain contracts (both variants) → decision + resolution runs → J09 v2 → Spark 2.12 reader → reviews |
| 2 | J09 topic/institution enrichment | **PROPOSED, OPEN, BLOCKED** on human row-24 scope | 04 §C.3; closure 02 row 24 | Human scope → ER attachment labels (via accepted work/mention links; a J04 DOI group alone authorizes nothing) → manifest v2 (both variants) → J09 → reader |
| 3 | Venue and affiliation blocking | **Implementation DELIVERED locally, fully reviewed and gated; OPEN** pending human acceptance of the policy | Policy: 09, 14, 21, 25 (APPROVE). Vectors: 33, 44, 48, 50, 53. Core: 35, 36, 43, 46, 51. Hadoop: 54, 56 (CONSULT-APPROVE), 58 → 61 → 62 → 65 → **66 (APPROVE)**. Gates: 57, 64, **67 (gate of record, GREEN)** | Human acceptance of BK2/CF2 (PC-23..PC-35) → pre-freeze wording batch and re-pins → commit order → rerun H5(a) and the v2 chain from the committed tree as accepted evidence |
| 4 | Actual distinct-author counts | **PROPOSED, OPEN, BLOCKED** on human decisions | Policy `researcher-resolution-v1` code-reviewer APPROVE after 7 passes (42); table schema `researcher-count-v1` | Human E5, E6.1, E6.2, E7 (a1/a2), OC-1..OC-5, E1, E4 → accepted policy → decision run → resolution run → table. **No researcher table exists: there are no accepted identity decisions.** |
| 5 | Distributed performance at several sizes | OPEN, unchanged (Phase 15) | closure 02 row 7 | Experiments A/B on EMR, human cost approval |
| 6 | EMR smoke script; S3 prefixes | OPEN, unchanged (Phases 12–14) | closure 02 row 8 | infra/deploy work, approved apply |
| 7 | 100,000-work integrated run | OPEN, unchanged | closure 02 row 9 | R-4J-A-1, F-6, cache access |
| 8 | Representative max team / pair expansion / blocking group | OPEN, unchanged (with 7) | closure 02 row 10 | counters of the run in 7 |
| 9 | Parser real-shape residue | OPEN, unchanged (with 7) | closure 02 row 11 | tracked raw records or human acceptance |
| 10 | arXiv and Semantic Scholar identifiers | OPEN; human placed them outside the accepted Phase 4 scope | closure 04 | human decision for the final project |
| 11 | Abstracts | OPEN, unchanged | closure 03 §5 | permitted source or final-report disposition |
| 12 | Coverage on larger samples | OPEN; now also the binding limit of the gold set (§3) | 05 | human-ordered acquisition batches |
| 13 | 1,000,000-edge scale | OPEN, unchanged (Phase 15) | | |
| 14 | AWS < $25, alerts, shutdown | OPEN, unchanged (Phase 12+) | | |
| 15 | Final per-source description, small-sample limits | OPEN, unchanged (Phases 16–17) | | will cite 05 §3 and 54 H6 |

**Remaining official Phase 5 deliverables (all OPEN, not started as code):** versioned scoring policy; accepted/rejected/unresolved/conflict outputs; bounded LLM adjudication with abstention, strict JSON and cache keys (owner of the call path is an ownership gap, E2); per-type and per-path metrics; threshold sensitivity; error analysis (≥10 FP and ≥10 FN). Smallest first slices are in record 04 §D. The offline evaluator `/home/namkhanh/phase5` passes its own 31 tests on synthetic fixtures only.

## 2. Obligation #3 in detail: implementation and real-data coverage, kept separate

**Implementation (all local, uncommitted):**
- `blocking-key-v2.md` (`e4a7a63e…929a`) and `candidate-features-v2.md` (`910ecd01…3606`): code-reviewer APPROVE (25). v1 policy files byte-identical (`3699513d…`, `6069a14b…`).
- Independent python reference + 930 KB SYNTHETIC vectors (`3d79b781…`): selftest 644/644; mutation check 12/12 caught; ER-confirmed (50).
- Core (shared, both variants): ER CONSULT-APPROVE (43), code-reviewer APPROVE (46), repair batch (51).
- Contract spec binding the vectors to core: 932/932; JDK 17 vs reference Unicode 120/120 code points agree.
- Hadoop H1–H7: ER CONSULT-APPROVE (56); **code-reviewer REQUEST_CHANGES (58): one MEDIUM — the v1 in-run gate no longer refuses a v2 side or WV family (defence-in-depth loss, JOBS.md:1390 inaccurate); repair order 59 running.**
- **v1 byte-identity:** candidate-a replay under the new code: 6/6 published parts and 7/7 job-completions byte-identical, completion differs only in `baseCommit` (orchestrator-verified, 54); ER: 35/38 files identical, 3 run-level files differ only in timestamps/`baseCommit`/framework counters (56).

**Real-data coverage (v2 chain `run-5a…b0a`, completion `b67210da…`, under DRAFT policies, not accepted evidence):** 24 candidates (5 WORK, 19 MENTION), 155 blocks, 0 rejects. **WV cross-source blocks 0; RA cross-source blocks 0; pairs added by v2 0.** WV: the DBLP abbreviation (`dac`, `igarss`) is the last token of each OpenAlex venue name, outside the 3-token VS prefix — a recall limit of PC-26/PC-27, not evidence. RA: structurally 0 because DBLP mentions carry no affiliations and P1 needs a DBLP side. ER advises **not** tuning v2 to this 15-work sample (56 Finding 2).

## 3. Human review lane (gold set)

| Unique eligible | Issued | Human-reviewed | Definitive | UNCERTAIN | Remaining to 200 |
|---|---|---|---|---|---|
| 24 (5 WORK, 19 MENTION) | 10 (packet 01) | 0 | 0 | 0 | 200 (176 have no eligible pair yet) |

Packet 01: `/home/namkhanh/scholarchain-er-gold/packets/blind-packet-01.md`, membership digest `e6ae6df5…8c11`, selection sha256(salt‖candidateId), profile DOI-per-side / ORCID withheld. Pool is DOI-selected by construction (05 §3). **Shortfall 176.** Smallest justified expansion (consult U4): a human-authorized bounded OpenAlex acquisition not selected through DBLP DOIs; DBLP×DBLP mention candidates additionally need an ER pair-scope label (P1).

## 4. Integrated gate (observed by the orchestrator, record 57)

`sbt -batch -java-home /usr/lib/jvm/java-17-openjdk-amd64 check` → **exit 0**; contractTests 932, core 1783, core212 1783, hadoop 2004, sparkAnalytics 97 (others 0), all Passed; `checkScalaBoundary` clean; marker written `2026-11-08T17:46:11Z`. It predates the hadoop repair (59) and must be re-run after it. **The machine's default JDK 21 fails two Unicode pins even at HEAD; every gate must pass `-java-home` JDK 17.**

Other commands observed by the orchestrator: candidate-pool verifier (05; exit 0, 360 rows → 24 unique, 0 problems); `phase5` evaluator unittest 31 OK; JDK 17 focused gate on the first domain diff (36: core 1782, core212 1782, contractTests 910/2 expected); v2 selftest and v1 tool `--check` (33); H5(a)/H5(b) hash comparisons (54).

## 5. Changed paths by owner (uncommitted)

| Owner | Paths |
|---|---|
| entity-resolution-engineer | `modules/entity-resolution/policy/{blocking-key-v2,candidate-features-v2,researcher-resolution-v1}.md` (new) |
| domain-engineer | `modules/core/src/main/scala/scholarchain/blocking/{BlockingPolicy,BlockingText,CandidateFeatures}.scala`, `…/domain/MatchCandidates.scala` (M); tests `CandidateFeaturesSpec`, `MatchCandidateSpec` (M), `BlockingPolicyV2Spec`, `CandidateFeaturesV2Spec`, `SideBuildersV2`, `CandidateLabelScopeSpec` (new) |
| hadoop-engineer | `modules/hadoop/JOBS.md`; `…/hadoop/{CandidateBlockJobs,CandidateCounters,CandidateJoinJobs,CandidatePipeline,CandidatePublication,CandidateSubjectJobs}.scala` (M); `CandidateLabels.scala` (new); tests `CandidateCounterBudgetSpec`, `CandidateOpenAlexPinSpec`, `CandidateTestSupport`, `LocalCandidateRunner` (M), `CandidateBlockingV2Spec`, `CandidateBlockingV2SeamSpec` (new); run trees under `modules/hadoop/target/5a/` (gitignored) |
| test-engineer | `tests/contracts/src/test/scala/scholarchain/contracts/CandidateRecordContractSpec.scala` (M); `CandidateV2VectorContractSpec.scala`, `tests/contracts/tools/candidate_v2_expected.py`, `…/resources/contracts/candidate-v2-vectors.synthetic.independent.json` (new) |
| orchestrator (human-owned evidence) | `docs/agent-runs/phase-05/phase-5a/00–60` |
| outside repository | `/home/namkhanh/scholarchain-er-gold/packets/` (packet 01 card bodies, blank return form) |

Totals: 18 tracked files modified (+2106/−256), 14 new files in modules/tests.

## 6. Reviews

| Artifact | ER consult | code-reviewer |
|---|---|---|
| BK2 + CF2 policy | — (owner) | APPROVE (25), 3 NITs to pre-freeze batch |
| researcher-resolution-v1 | — (owner) | APPROVE (42) after 7 passes, NITs to pre-freeze batch |
| core diff | CONSULT-APPROVE (43) | APPROVE (46) |
| independent vectors | CONFIRMED (50) | — |
| hadoop diff | CONSULT-APPROVE (56) | REQUEST_CHANGES (58) → repair 61 → REQUEST_CHANGES (62, link label) → repair 65 → **APPROVE (66)** |

**Update after the checkpoint was first written:** the hadoop repairs closed both MEDIUM in-run gate findings (v1 gate accepting a v2 side/WV family; link labels unchecked); every record type the in-run merges decode now has its label checked (the block-input line has no label field). The record-62 outcome NIT was ruled option (a): the null branch is defensive and unreachable (record 65; reviewer agreed, 66). Gate-3 (record 67): `sbt check` exit 0, contractTests 932, core 1783, core212 1783, hadoop 2030, sparkAnalytics 97, all Passed; marker `2026-11-08T18:59:57Z`. The he3 v1 replay remains byte-identical to candidate-a (35/38 files; run-level files only). Residual risk R-14 (link family/level not checked against blockId) stays documented.

## 7. Next human actions

1. **Label Blind packet 01** (10 cards); keep the return file outside the repository.
2. **Gold-set decisions (consult 02):** U1 card ID profile; U2 label location (ownership gap: approve `evaluation/er-gold/` with factory-engineer read-deny, or keep outside the repo); U3 hold packet 01 out of tuning (recommended); U4 authorize the smallest pool expansion or accept the shortfall; U7 confirm the three J04 conflict kinds.
3. **Accept or amend BK2/CF2** including PC-23..PC-35 (PC-35: published schemas stay `-v1`, label-scoped validation), knowing WV yields 0 real cross-source blocks on the only sample.
4. **researcher-resolution-v1 decisions:** E5 (may a source-asserted ORCID anchor identity), E6.1 (ORCID-then-OpenAlex precedence), E6.2 (two OpenAlex author IDs block or merge-with-report), E7 (anchorless `scc1` IDs; a1/a2), OC-1..OC-5; plus record 04 E1 (where decision/resolution runs execute), E2 (LLM adjudication call-path owner), E4 (count-output producer).
5. **Row 24 scope** for obligation #2.
6. **Authorize the pre-freeze text batch** (ER wording NITs from records 25, 42, 43, 50, 56, plus the JOBS.md H1 "null feature label" wording from record 65; changes policy hashes, so test-engineer re-pins).
7. Later, after the hadoop re-review and a green re-gate: a commit order (none requested here).
