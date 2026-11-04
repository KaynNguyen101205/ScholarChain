# Phase 4E human gate

**Decision.** The human accepted the implemented offline Phase 4E slice represented by the review archive with SHA-256 `de8ec9333fec0988ca70bda0d679367ffbf87a4040ac7444aef04d59e5a30a9a` (`37`). The orchestrator wrote this record on 2026-11-04 from the human's order `38`.

**What this acceptance does not do:**
- It does not complete Phase 4.
- It does not close G1, G2, G-4E-1 or any other unresolved limitation.
- It is a project decision, not instructor approval.
- It authorizes recording the acceptance and preparing a commit proposal, an exact allowlist and an inventory, and nothing more. It authorizes no staging, commit, push or cleanup.

**Earlier status lines.** "There is no human acceptance of 4E" in `36` and "HUMAN ACCEPTANCE OF 4E: NONE" in the archive's `STATE.txt` were true when written. This record supersedes them. Both are left unchanged, to preserve existing evidence.

## 1. Who decided what (kept separate)

| Source | Verdict | Record |
|---|---|---|
| **The human** | Accepts the slice. Confirms PC-1 to PC-22. Accepts the guard, the repairs, the clarification and the deviations listed in §2 | `38`, this file |
| code-reviewer, step 1 gate | REQUEST_CHANGES, then APPROVE | `04`, `07` |
| entity-resolution-engineer, step 3 consult | CONSISTENT | `16` |
| code-reviewer, step 4 | APPROVE | `21` |
| code-reviewer, step 8 final review and delta check | APPROVE, APPROVE | `30`, `35` |

Agent verdicts are not human acceptance. The orchestrator confirmed every gate result against the exit files and hash brackets. Neither the human nor this record claims that the human personally ran the tests.

## 2. Confirmations and acceptances

- **Policy choices PC-1 to PC-22 are confirmed** (`06`; `blocking-key-v1.md` §19; `candidate-features-v1.md` §11). This includes:
  - **PC-11:** `title.tokenCount*` counts distinct title tokens;
  - **PC-20:** title tokens are compared as distinct sets in every intersection and union;
  - **PC-21:** `name.familyEditDistance` is MISSING by side when a side has no family;
  - **PC-22:** the T and S token-list components are exempt from the single-token wording of `12`:96.
- **Accepted:**
  - **The Java 17 guard.** A candidate run is refused with `UNSUPPORTED_JVM` unless `java.specification.version` is 17. It was added by the orchestrator from the review risk in `07`, and it is a guard, not policy (`22`, `36` §5).
  - **The vector repairs D1 and D2** (`17`, `18`, `19`).
  - **The policy clarification 4E-ER-POLICY-3**, accepted by diff (`08`, `09`).
  - **The 11 hadoop-engineer deviations** in `23`, judged acceptable in `30`.

## 3. Limits recorded as the human worded them

1. **Run (b) on real data.** The real-sample demonstration (b) did not exercise oversize re-keying or P2. Those behaviors are covered by synthetic evidence only: hadoop's `CandidateBoundsSpec` and `CandidateCapSpec`, and test-engineer's ladder and p2-cap expectation runs (`25`).
2. **Reducer determinism** compares output multisets with the candidate run ID masked. It is not unconditional byte equality. This covers:
   - the real-sample comparison of (a) at R=2 against R=1 (`28`, `raw/demo/c3-compare.txt`), which compares the line multisets of 10 output directories with the candidate run ID replaced by a placeholder;
   - the synthetic C3 spec (`CandidateDeterminismSpec.scala:69-71`), which compares the per-output line multisets at 1, 2 and 4 reducers. C4 (`:75-77`) compares sorted lines with the run ID masked. Only C1 (same inputs and same RunId) is stated as byte-identical output, and that is on synthetic input only.
3. **LOW, owner test-engineer:** the whole-run expectation files (`tests/adversarial/hadoop/expected/candidate-*.expected.json`) have no maintained Unicode-table validation. The human reports that the current tables were separately checked against Java 17, with no General Category or NFD differences. That check was not performed or observed by the orchestrator in this session. It does not replace a maintained regression test.

## 4. Carried forward (all remain open)

- Phase 4 itself, G1, G2 and G-4E-1 (venue and affiliation keys).
- RR-4E-1 (R-14): candidate `blockIds`, `exactGroupIds`, and link `family` and `level` are not re-resolved at rest.
- R-1 to R-13 in the JOBS.md 4E section.
- **LOW, test-engineer:** the Unicode-table validation of the whole-run expectation files (§3, item 3).
- **LOW, entity-resolution-engineer:** the BK §2 wording mismatch between the reference and harness obligations for rootKeyText inputs (`21`, finding 2).
- **LOW, build-engineer, and the human at staging:** there is no `.gitignore` rule for `__pycache__`, and the stale `tests/contracts/tools/__pycache__/candidate_expected.cpython-312.pyc` remains (`30`, finding 4; `35`).
- **INFO:**
  - the five interpreted catalog counters are not value-asserted;
  - the SCHEMA_FAILURE invariants are trivially true;
  - core212 is checked against domain-engineer's second derivation only;
  - some core helpers are not total on null input.
- Indic spacing marks (Mc) split names, and RW `openalex-work` blocks never pair cross-source (PC-7).
- Every limitation carried from 4D and earlier, as listed in `36` §6.

## 5. Verification of the current tree (orchestrator, read-only, before writing this record)

| Check | Result |
|---|---|
| Branch, HEAD, index | `main`, `b3af39054eea619a438d4ba203d97ebb9cf3e14a`, 0 staged |
| Final reviewed snapshot `gates/a2/hashes/a2-check.post.sha256` (`9e79ef04…`) | 383 of 383 OK |
| 4E delta `raw-4e-delta.sha256` | 112 of 112 OK |
| Durable archive `ScholarChain-phase4e-review-20261104T100646Z-b3af3905.tar.gz` | SHA-256 `de8ec933…0a9a`, equal to the accepted value. All 1,173 repository members equal the live files |
| Changes outside `phase-4e/` and `next-slice-4e/` | Exactly the 112 delta paths, plus the stale `.pyc` |
| Evidence added after the archive | `37-archive-receipt.md` only, before this gate |

No drift was found, so no test was rerun.

## 6. Files outside the repository

The session scratchpad and the review archive copies are listed in `36` §7 and `37`. They are left untouched, and none is in the commit scope.
