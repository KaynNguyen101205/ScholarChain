# Record 760: code-reviewer 5A-REVIEW-E1PRE (order 759): Part A APPROVE, Part B REQUEST_CHANGES (B-1 HIGH), Part C APPROVE

Stored by the orchestrator. It condenses the reviewer's report and keeps its findings, evidence and conclusions verbatim in substance. The orchestrator's checks follow at the end.

Reviewer limits: no Bash, so it computed no hashes and ran no tests. It opened no gold-root file, no input other than the authorization, no pool membership file and no run data. It copied no identifier value into the report.

## Part A: F-1/F-2 test repairs (record 758): APPROVE

**F-1: verified.**
- The allowance is bound by structure to the exact JSON path ("code", "toolSources", int, "path"), with a full-match form, a verbatim (unescaped) token and no duplicate keys.
- The parser must agree with `json.loads`. Only a conforming manifest gets the allowance.
- Every other rule still fails on the masked text. Masking keeps line alignment.
- No WO-EVALPKG match can straddle a token, because no WO-EVALPKG regex matches `"`.
- WO_RULES, EV_RULES, `is_excluded`, `scan_text`, `scan_name` and `iter_tree` are unchanged. A non-conforming freeze-directory file is scanned exactly as before.
- The negative controls are present. The freeze manifest pins no `tests/**` path.

**F-2: verified against EV §5 "The path checks" (the directory part) and "The attempt log" item 5.**
- The race code is accepted only as the exact three-line console. It also requires `private_dir_absent_at_start is True`, measured before the watch and both processes start; `None` or `False` raise. The directory-present variant fails on it.
- The loser-side assertions are kept or strengthened:
  - the log sequence;
  - exactly one `opened` and one `published`;
  - return opens equal a solo baseline;
  - the report location holds only the winner's files;
  - no staging leftover;
  - exactly one CREATE of the private directory.
- The rounds are repeatable through `ER_EVAL_CONCURRENT_ROUNDS`.

**A-1 (LOW).**
- The `lost` re-report branch in `scan_freeze_manifest` (test_l1_leakage_guard.py lines 272–279) is untested.
- A contrived tool-source name such as `…/evaluation/human_reviewed.scala` plus `x.csv` on the same line would be caught only by that branch. Deleting the branch would pass the suite.
- The code is correct today; only regression protection is missing. Owner: test-engineer. Non-blocking.

**INFO.**
- The form regex accepts any identifier and any schema-form `*.json` in the freeze directory. This is harmless, because the allowance covers only a data string of that path form.
- The JVM-free LoserClassification tests skip with the module when no JVM or jar is present.
- A pre-existing residual: a JSON-escaped `scholarchain\/evaluation` evades WO-EVALPKG.

## Part B: `build_e1_entries.py` (`09395dd5…`), its output, the authorization: REQUEST_CHANGES

**What holds.**
- The 4e own form follows `er-evaluation-package-entries-v1` exactly: keys, SourceRefs, integer positions, K equal to `PackageEntries.keys`, cards 1..24, distinct K, and the membership formula. It binds the freeze's 4e base run, completion and membership.
- The b2 file is the ZIP member byte for byte, parsed only from the bytes that were hashed. Only that member was read and no return file is reachable. Nothing is written in the repository.
- The authorization passes `parse`, `problems` and `evaluateProblems` and agrees with record 755. With repo-root set to the C4 worktree, `PathGuard.locations` should raise no refusal.

**B-1 (HIGH, blocks E1).**
- **Finding.** The issued manifest written by `build_blind_package_b2.py` (lines 544–560, serialized at 581) has 17 top-level members. Three of them, `toolSha256`, `membershipSha256` and `keyMembershipSha256`, are not in `IssuedPackageManifest.TopKeys` (Join.scala 227–242).
- **Path through the evaluator.** The member check (Join.scala 249–255, 341–342) reports "3 unknown member(s)". `entriesFor` then leads to `prepareSet`, which refuses at E3 with `PACKAGE_ENTRIES_INVALID`. This happens with labels read false and before any return file is opened, so it is safe, but it consumes and logs attempt 1.
- **Root cause.** Order 606 item 5's transcription of the member list omitted the three members. The E1 builder checks `schema` and the digests, not the reader's member set.
- **Remedies.**
  - (a) Present b2 in the own form, transcribed from the issued manifest's cards, and re-issue the authorization. The own form loses the issued form's (leftId, rightId) check, and EV §1.1 conformance may need the human or an ER consult.
  - (b) Escalate.
  - Either way, confirm label-free that the reader accepts the input's member set before running.

**LOW.** `build_e1_entries.py` imports `select_development_set.py` without checking its SHA-256 `66c1c4ce…`.

**INFO.**
- Base run B is bound through the config's expected completion, which equals the freeze's `8fed90fe…`.
- The output guard uses `abspath`.
- PathGuard's repository checks refer to the C4 worktree.

## Part C: the L3 limitation (record 755): APPROVE

All three conditions hold for the 930 hit paths (testResources 43, other 887; prompts, policy and fixtures 0; development membership 0).

**(1) No label-bearing file.**
- No hit is a CSV, a return-file name, or a decision, resolution, queue, packet, card or template path.
- A grep for the return columns, the header, the return name, the gold name, UNCERTAIN and return-template found no match in any non-raw hit file.
- The raw hits are Phase 3/4 ingestion and candidate-job outputs. Those slices precede every phase-05 commit.

**(2) No tuning input of the frozen configuration.**
- No hit is a policy, threshold, prompt or prompt pin, pinned scorer or tool source, the J10 decision configuration, or the development set.
- `datasets/sampling-policy/openalex-venue-year-v1.json` states that it never reads a label, and it is not pinned.
- `OpenAlexEntityId.scala` is **not** among the 18 `code.scorerSources`. It is an ID-grammar validator, and its hit is a doc-comment example citing the Phase 4 API-pilot sample.

**(3) No prohibited (development or synthetic) fixture.**
- The fixtures class is 0 under the rev-2 rules.
- The testResources hits are Phase 3/4 sample data and adversarial expected outputs.
- Caveat: phase attribution is by path and neighbouring files, without git.

**C-1 (INFO).** Record 747 line 106 says the OpenAlexEntityId comment "predates the selection (commit f4771b2)". f4771b2 is a phase-05 commit (2026-11-10). The comment's earlier origin is Phase 4C: `docs/agent-runs/phase-04/phase-4c/03-domain-design-report.md` and the Phase 4 gate hash lists. The correct wording is "last touched by f4771b2; content of Phase 4C origin".

## Orchestrator checks and actions

- **Hashes recomputed:** test files `c44c56f4…` and `4d85549e…`; builder `09395dd5…`; authorization `68dfbc59…`.
- **Orchestrator reruns at 2026-11-13T01:12:35Z, with the jar copy `72ed5638…`:**
  - `tests/evaluation`: 131 OK. L1 has 0 violations, 3 policy-document hits and 18 freeze-manifest tool-source hits.
  - `tests/matching`: 68 OK.
  - Concurrency test, 25 rounds with the directory absent: OK (lock 17, create race 8, E3 0; 1 return open per round).
  - The directory-present variant, 25 rounds: OK (lock 25).
  - Raw output is in `wo728-freeze/{pyeval,pymatching,concurrency}-759.out.txt`.
- **B-1 confirmed label-free by the orchestrator.** The top-level member names of `b2-manifest.json` are 17, and the three not accepted are exactly `keyMembershipSha256`, `membershipSha256` and `toolSha256`. No member is missing.
  - `evaluate` was **not** run with the authorization `68dfbc59…`.
  - Remedy (a) is taken under order 755: package entries are an orchestrator-supplied input, not a frozen byte. The evaluator, jar, freeze, thresholds, policies and decisions stay unchanged.
  - Mitigations: an ER policy-owner consult on EV §1.1 and a code-reviewer recheck, both before running. The lost (leftId, rightId) check is done by the orchestrator, label-free, against the decision records (record 761).
- **A-1** is left open for the human as a non-blocking test-hardening item.
- **C-1:** record 747 is committed in C5 and is not amended. The correct origin statement is the one above, and the return to the human uses it.
