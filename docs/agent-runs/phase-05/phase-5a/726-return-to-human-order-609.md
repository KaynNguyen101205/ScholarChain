# Record 726: return to human order 609 (§6)

Assembled by the orchestrator on 2026-11-12. Every hash and count below was observed by the orchestrator unless marked "(owner-reported)". Nothing has been pushed. Nothing is accepted. No real return file has been opened. No AWS or external LLM call was made.

## 1. Commit SHAs (§5; record 611)

All are on `main`, which is 11 commits ahead of `origin/main`. Nothing was pushed.

| Package | Commit |
|---|---|
| b2 lane (earlier, order 556) | `4aec9756…` |
| dataset-b2 (76 paths; E1 whitespace recomputed at 66) | `13403b16e2ad49facbc82f4fa43c8b3a6ee078b9` |
| P3 evidence records 228–499 | `787ca35be35e4a3857b48924d12ad62a19bc8753` |
| P5 A17 implementation | `5b5441f163056c37688f2c751fb3c18bf351fffe` |
| P6 RR acceptance | `6b9f5c9e6573b95f1bfca65a21f56f8847495374` |

**Not committed.** Everything from order 609 §3 is uncommitted in the working tree: 7 modified and 316 untracked paths, mostly the records below. That covers the core matching code, the evaluation runner, J10, the queue run, the independent tests and records 610–726.

Under EV §8 and §11 E2, a freeze manifest needs a committed code commit equal to HEAD, with clean trees. **A commit of this implementation is therefore a prerequisite for evaluation.** The orchestrator will prepare an exact-allowlist proposal on request, and will stop before push.

## 2. Completed scoring, J10 implementation and independent tests (§3)

Each implementation line ends with `sbt check` green. The most recent check (record 724, 02:24:29) ran with the network isolated:

| Project | Tests passed |
|---|---|
| contractTests | 2218 |
| core | 2646 |
| core212 | 2646 |
| entityResolution | 135 |
| hadoop | 2341 |
| sparkAnalytics | 181 |

The Scala boundary is clean.

| Area | Owner | Records (implementation → consult → review) | State |
|---|---|---|---|
| Core scoring: MatchScoringV1, inputDigest, validator, offline stub, cache key, adjudication ref, queue item; core and core212 from shared source | domain | 664 → 683 → 690 → 703; consults 673, 685, 693; reviews 674, 695, 705 | Closed. Admit refuses catalog-invalid exact-ID flag pairs (685 F1). |
| J10 decision run: accepted-set gate (Production EMPTY under DRAFT; test-only set holds MS 2fd7c478); four outcomes; counters; config check; in-run check | hadoop | 698/699 → 706 → 717 → 724; consults 701, 709; reviews 711, 719, 725 | Real-run path refuses SCORING_POLICY_NOT_ACCEPTED (tested). |
| SD-13 guard, J10 (before the policy check) and J11 (step 8a, after X-9) | hadoop | 699; ER ruling 701 (RR semantics unchanged) | Synthetic runs only through the test-only set. |
| Pair review queue run (MS §8), strict reader | hadoop | 699, 706, 717, 724; review 727 APPROVE | Closed. |
| Evaluation runner (EV R7), jar `6b6b5df7…` | ER | 677 → 687; reviews 680, 689; black-box 682 (72/72 on that jar, owner run) | Approved. |
| Independent MS reference, LA validator, cache identity | test | 676, 697 (Python 66/66, rerun by orchestrator) | No disagreement with core vectors. |
| Independent Scala contract specs, hash-pinned fixtures | test | 713, 721; reviews 715, 723 | 2218 contract tests. |
| Prompt/schema alignment (prompt v3 `d83c7721…`) | rag | 632–655 | Approved earlier. |
| LocalRunSupervisor exit-code race (the record 699 flake) | test (diagnosis) → hadoop (fix) | 713 → 717 | Deterministic test passes. |

## 3. Final acceptance packages: LA first, then MS, then EV

The policy files are unchanged final DRAFT bytes:

- LA `8cb4affa…`
- MS `2fd7c478…`
- EV `eb29e689…`
- DS `7098422c…`

| Order | Policy | Edit | Accepted SHA-256 | Package / review |
|---|---|---|---|---|
| 1 | LA llm-adjudication-v1 | line 7 → template `3403cc62…` | **a7f31b037c5fe96e4798c7983b257147c08ab363cd08763604d8b57411e93662** | 640 / 648 APPROVE |
| 2 | MS match-scoring-v1 | line 7 → template `a01e8b2e…`; line 9 `PENDING-LA-ACCEPTANCE` → LA_accepted | **447f264a731075634741b746cd26b10f26cd97710511db639cb043db08905594** | 640 / 648 APPROVE |
| 3 | EV er-evaluation-v1 | line 7 → template `6da07a13…` | **514c0e019028ec9aaa01edb2f83ac962ef8059a28cc1e86df989b4759d9038f4** | 672 (supersedes 665) |

On each acceptance the orchestrator will:

1. apply exactly these edits and verify the hash;
2. write `acceptance-<policy>.md` at the fixed path cited in the Status line.

Then:

- hadoop adds MS_accepted to J10's Production set (that work order also adds record 701 A4's control);
- rag updates `prompt-pin.json` and the schema `$comment` hashes.

## 4. Evaluation command (ready; do not run until you authorize evaluation)

```
java -jar modules/entity-resolution/target/scala-3.3.9/entityResolution-assembly-0.1.0-SNAPSHOT.jar \
  evaluate --authorization <abs file> --freeze <abs file> --repo-root /home/namkhanh/ScholarChain --report-dir <abs report location>
```

The jar is sha256 `6b6b5df7…` (record 687). It is rebuilt from the committed tree before freezing.

Preconditions, in order:

1. You accept LA, MS and EV (§3).
2. The implementation is committed (§1).
3. Real J10 then J11 runs under the accepted MS. **This is a separate authorization you give.**
4. SD-14 is ratified (617a or 617b). The orchestrator then runs the development selection and the L3 scan, and code-reviewer reviews them.
5. The freeze manifest is written and committed. The tool checks it with `check-freeze --freeze <abs> --repo-root <abs>`.
6. At §11 E1 the orchestrator records your authorization. It contains:
   - the freeze SHA-256;
   - the return-file paths and the SHA-256s you name;
   - the gold root;
   - a new, empty private output directory (with a listing);
   - the report location;
   - `heldOutResultFreezeSha256: null`;
   - `labelsSeenDuringTuning: false`.
7. E2 HEAD and clean-tree check.

The console shows codes and counts only. The first report published under any freeze manifest is the held-out result (EV §9 item 1).

## 5. Remaining official requirements and practical limits

**Offline LLM.**
- Adjudication is the offline abstaining stub only (SD-4).
- Every pair in the LLM band (W 9..37) ends UNRESOLVED / LLM_ADJUDICATED with a null score. The coverage and unresolved rates in the held-out report will include these pairs.
- A live LLM needs all of the following:
  - a successor LA label;
  - a fix for the U+2028/U+2029/U+0085 delimiter gap (record 651; LA A2 in record 639);
  - a split of the stub counter (record 701 A3);
  - your authorization.

**Missing-source evidence.**
- Under MS "Absence is not evidence", a MISSING_* or NOT_APPLICABLE feature contributes 0 and is never imputed. Pairs whose sources lack a DOI, an ORCID, years or author lists fall to the band or UNRESOLVED, not to ACCEPTED.
- Coverage is therefore bounded by the source evidence the batches acquired. Only acquired DBLP and OpenAlex batches are used, and every new acquisition batch needs your separate authorization.

**Thresholds** are not empirically calibrated (SD-2). All 200 labeled pairs are evaluation-only.

**Not yet exercised:**
- a real J10 or J11 run;
- the Scala 2.12 Spark reader on a J10-derived J11 run;
- MapReduce J10 on non-ACCEPTED outcomes. These are covered at reducer-step level and in queue runs.

All bounds are unevaluated design values.

**Open owner items** (non-blocking):
- MS §12 R-B11: mapping J10 output to `match-decisions/policy=…/run_id=…/` belongs to the S3 export step, which is not built. Recorded as a J10 residual in JOBS.md.
- A comment-only fix in ContractSupport (723 N1).
- JOBS.md:1820 overstates queue-reader test coverage for step 1's strict-JSON and repeated-name checks (727). The fix is a test or a narrower text.
- Optional notes in 701, 705 and 709.

## 6. Decisions needed from you

1. Accept LA, then MS, then EV, by the exact bytes in §3. Or ask for changes.
2. Ratify SD-14: variant **617a** (decided scope) or **617b** (plus the development-diagnostics tool).
3. `IssuedPackageManifest.Schema = "phase5a-blind-package-manifest-v1"` (Join.scala). This value came only from a disclosed `pool/` grep (record 677), so confirm or replace it. A mismatch refuses before any label is read.
4. Cross-entry feature relations: implement a closed list of checks now, or narrow MS §9 item 3 in the successor revision. Covers the inter ≤ union advisory in record 685 and the queue-item flag pair in 695 R3.
5. Successor-revision items, all clarifications:
   - MS (a)–(e) from record 685;
   - LA A1 and A2 from record 639, when live use is first authorized.
6. Symlinked return files: currently accepted after resolution, per EV §5 (record 641). Keep this, or refuse symlinks outright.
7. Authorize a commit of the §3 implementation, using an exact allowlist proposal I will prepare. Stop before push.
8. Deferred cleanups:
   - the scratchpad `dp-head.scala` (record 698);
   - about 400 synthetic fixture directories under the git-ignored `tests/evaluation/target/`;
   - the empty `tests/matching/pending-contract/`;
   - hadoop probe outputs.

   No `sbt clean` and no `rm -r` have been used.

## 7. Disclosed breaches and deviations (none exposed held-out labels, pool membership or gold)

| Record | What happened |
|---|---|
| 677 | ER grep walked `pool/` and printed two schema identifiers |
| 683, 713, 721 | Recursive `.scala` greps over `modules`/`tests`; nothing sensitive in scope |
| 698 | hadoop wrote a draft-source scratch file outside the project via Bash; a later scratch Write was blocked by the guard and not rerouted |
| 721 | One `check` ran without the network-isolating wrapper, because my order omitted its path; sbt was in offline mode and no network use was observed |
