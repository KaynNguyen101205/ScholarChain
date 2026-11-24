# Record 566: entity-resolution-engineer 5A-ER-SCORE: DRAFT scoring, LLM-adjudication and evaluation policies plus the decision sheet (order 565)

Stored by the orchestrator. Policy text only (878 lines); no code, no sbt.

**Orchestrator verification (observed):**

| File | sha256 |
|---|---|
| `modules/entity-resolution/policy/match-scoring-v1.md` | 303a7bf1b0fad2b87d76d7e611b8fcd515c1e44c2da227c6de3a05eea6a9555f |
| `llm-adjudication-v1.md` | 6b408a46502d69d7bdbc8b07484c494641f2343e98ec542fff505009b7e77665 |
| `er-evaluation-v1.md` | 75db436d8f0b1c623f0577b82c6e7f637cdf2a80e69067873cae0e5cd99b8fbd |
| `scoring-decision-sheet.md` | 65ff102e2eb0acedb59f42ccaaed6acc55a4188d4dd3fcb144a0948b98d05a62 |

All four are untracked, new and DRAFT. The accepted policies are unchanged; researcher-resolution-v1 is still d537eacd….

## Owner's summary

**Scoring.**
- Evidence order: exact ID (DOI for WORK, ORCID for MENTION) → deterministic bibliographic → probabilistic → LLM band → human review queue.
- The probabilistic step adds a priori integer weights by evidence group: TITLE/YEAR/AUTHORS for WORK, NAME/WORK_CONTEXT/COAUTHOR for MENTION.
- Accept guards: at least two positive groups and no identifier conflict.
- Thresholds equal the README example: accept ≥ 0.93, reject < 0.35, LLM band 0.65–0.93.
- `score` is a `StrictMath`-rounded display of the integer sum. It is null on CONFLICT and is not a probability.
- A shared ID is accepted only when the other evidence supports it; contradiction gives CONFLICT (SD-3 b(i)).
- The draft defines `inputDigest`, `rulesFired`, `reasonCodes`, the full md2 mapping and traceability.

**LLM.**
- Routing: band only, once per pair. J10 makes no network call.
- Output: strict six-member JSON with ACCEPT/REJECT/ABSTAIN, and only echoed IDs.
- Ten ordered validation checks; any failure means ABSTAIN, so the pair is UNRESOLVED.
- Cache key = SHA-256(input hash, prompt version, model version, policy version); `adjudicationRef` is `adj1:` + 32 hex.
- The offline stub always abstains and is marked SYNTHETIC/OFFLINE.

**Evaluation.**
- Return-CSV refusal rules, and the join with source and dedup checks.
- P/R/F1, confusion matrix, coverage, unresolved and conflict rates, each with Wilson intervals. These are reported separately for work and for researchers, at the pair level (J10) and the cluster level (J11).
- Per-path tables that reconcile with the kind tables.
- Salted FP/FN selection; a 5×5 sensitivity grid plus a sweep and an ablation, labeled post-hoc.
- UNCERTAIN is excluded, with bounds. `id_conflict` gets a cross-tab and an R-G1 check.
- The freeze manifest; findings kept separate from tuning; the development-set disjointness rule; the §11 label-arrival steps.

**Decision sheet.** SD-1 to SD-10, with a recommendation for each.

**Contracts.**
- No change to md2: it is frozen by RR acceptance.
- "Timestamp" = the decision run's `startedAt`/`endedAt` via `provenance.runId`; a per-record timestamp would need md3 and a new RR label.
- "Confidence" = `score`.
- New additive contracts: `pair-review-queue-item-v1` (`prq1:`), `llm-adjudication-output-v1` (validator in core) and `llm-adjudication-record-v1`.

**Risks (owner):**
- All weights and thresholds are a priori, with 0 calibration pairs.
- WORK has about 49 held-out pairs, so intervals will be wide.
- The development-pair supply may be near zero after record-level exclusion.
- SD-3 b(i) differs from a strict "CONFLICT whenever IDs disagree" reading; the human chooses.
- LLM coverage is 0 with the stub.
- The same-work MENTION rule cannot see work-level ID conflicts.

**Access:** reads only. Nothing under the gold directory or `pool/`; no ZIP, return CSV or phase5 fixture CSV opened.

**Next:** code-reviewer review of the drafts (order 567) while the human decision is pending.
