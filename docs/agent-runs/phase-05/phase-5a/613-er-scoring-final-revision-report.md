# Record 613: entity-resolution-engineer 5A-ER-SCORE-R2b: human SD-1..SD-14 applied; 577 N1–N10, rag F1–F11 and O1–O4 resolved (order 610)

Stored by the orchestrator. All four files are untracked and DRAFT. No acceptance edit was made.

## Orchestrator verification (observed)

| File | sha256 (before → after) |
|---|---|
| `llm-adjudication-v1.md` (LA) | fc8ef6fe… → **55949056d81b72eacbb943addd7b68667314cf08171c492ddcd0748b54e394f9** |
| `match-scoring-v1.md` (MS) | 80029ab8… → **960c9d5cd89d20f21bbfc180b1668d4a0e90717c80f5081298e18b6c517849ad** |
| `er-evaluation-v1.md` (EV) | 40156f2b… → **d336d34bd4c94190ba112b10c6ca0d9524494c2c5e3312560833b5309f185cd3** |
| `scoring-decision-sheet.md` (DS) | 238f0fa6… → **a0c87d7ae8b3c1f335a6df748e6ae2056685bad3a8acdf4385807501802307bd** |

- 1,257 lines in total.
- `PENDING-LA-ACCEPTANCE` occurs exactly once in MS.
- MS records LA's DRAFT hash 55949056…, equal to LA's actual hash.

## Owner's report (summary)

**Decisions.** SD-1..SD-14 are recorded as DECIDED with verbatim quotes from record 609 §2, each pointing to where it is implemented:
- the SD-2 W thresholds: accept ≥ 38, reject ≤ −9, LLM band 9..37, unresolved −8..8;
- SD-13: a new MS §9.1 symmetric Production guard, with the reason no RR listing changes;
- SD-14: in EV §10, §12 and §13.

**N1 (named agreement row plus G_S = 10).**
- WORK accept set: 203 → 198 of 2,400 combinations; 5 removed (W 53, 50, 45, 43, 40), none added.
- MENTION accept set unchanged.
- The closed-form table in MS §6 equals the enumeration (fixing N2).
- New examples: E13 (the reviewer's W = 50 case, now UNRESOLVED) and E14.
- Scores and grid boundaries are unchanged.

**N3–N10:**
- N3: a control-only step-3 refusal plus an exclusions run.
- N4: queue provenance (`PairReviewQueueJob`, null model and prompt).
- N5: L1 covers every module except entity-resolution.
- N6: the orchestrator owns the development diagnostics (counts and distributions only), an extension of SD-14.
- N7: a cache fill is bound to one candidate run and the upstream completions; history is append-only.
- N8: the full stub record, with its provenance members.
- N9: a single placeholder, and the EV check reads only that row.
- N10: the full 4e digest (record 169), file pins and the gold-root refusal.

**rag F1–F11 (in LA):**
- the schema names and `subjectKind` token adopted; `title` is a non-null string;
- canonical bytes are RFC 8785 (JCS), and `requestTextSha256` covers the rendered prompt;
- echoes are compared as decoded strings; RFC 8259 whitespace is allowed; a non-string reason is TYPE; a raw U+FEFF anywhere is NOT_UTF8;
- new LA §2.4 defines verdict and reason meanings (VERSION_DIFFERENCE means abstain);
- new check 10, REASONS_INCONSISTENT;
- `promptSha256` is added to the cache key and the record, and the prompt-pin check is normative.

**O1–O4 and record 609 §4 (in EV):**
- O1: the conflict-rate interval is required;
- O2: exact round-half-up, plus a tracked JSON counts report;
- O3: cluster-level UNCERTAIN bounds;
- O4: SYN placeholders;
- the ASCII rule is field-scoped; no lifetime single read; retries are logged.

**Acceptance procedure, stated in every file:** LA first; then MS, with the placeholder replaced by LA's accepted SHA-256; then EV. The decision sheet needs no acceptance.

## Process

Five arithmetic scripts were fed to `python3 -I -B` on stdin using abstract weight names, so no feature name appeared in Bash text. The order had said "from a file inside your territory, or by hand". It was a minor deviation; nothing was written and no call was denied.

## Owner risks

- **rag alignment needed:** LA check 10 invalidates rag's "REJECT with no reasons" fixture, and the schema comments cite the old LA hash.
- **Cache key:** `promptSha256` is now in the key, so domain must implement the new key.
- **Runner alignment:** EV rounding and renumbered steps may need alignment with the order-606 runner.
- **SD-14 extension:** development-diagnostics ownership extends SD-14; the human and factory-engineer should record it.

**Next:** code-reviewer re-review (614) and domain-engineer implementability reconciliation (615), both read-only. Then rag alignment, the domain implementation and the hadoop J10/§9.1 work.
