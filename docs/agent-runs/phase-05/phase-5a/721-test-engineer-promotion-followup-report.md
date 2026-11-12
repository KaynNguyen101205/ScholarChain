# Record 721: test-engineer 5A-TE-PROMOTE-2 (order 716): COMPLETE; build-wrapper deviation noted

Stored by the orchestrator.

## What the orchestrator checked

- **`tests/contracts/target/wo716/08-check.log`** (8d009823…):
  - "[success] Total time: 968 s … 1:54:08 AM", 0 `[error]` lines and 0 "FAILED ***" lines.
  - markTestRun, all Passed: contractTests 2218, core 2646, core212 2646, entityResolution 135, hadoop 2335, sparkAnalytics 181; rag, services and storage ran 0.
- **Marker:** 2026-11-12 01:54:08 -0600. No file under `modules/*/src`, `tests/contracts/src` or `tests/matching` is newer.
- **Hashes:**

  | File | sha256 |
  |---|---|
  | ScoringCandidates.scala (new) | 2877badb |
  | MatchScoringIndependentDecisionSpec.scala | c8b714b4 |
  | LlmOutputCrossCheckSpec.scala | 191f2292 |
  | ContractSupport.scala | b75e70c0 |
  | match-scoring copy (byte-identical to master) | 1eddc85d |
  | llm-output copy (byte-identical to master) | b5f8c7af |
  | write_crosscheck_fixtures.py | 567980d0 |
  | write_expected_decisions.py | 4fe02514 |

- **Python `--check`:** both print "same".

## Hadoop count 2335 versus 2333 in record 717

No hadoop source changed between the two runs. Record 717's log shows two hadoop tests "!!! CANCELED !!!", both mode-000 permission tests: "an unreadable directory is rethrown…" and "(p) real permissions (N-b)…". This run shows no cancellations.

The cause is a deviation in how sbt was run. test-engineer ran sbt directly, with `-Dsbt.offline=true` and JDK 17, instead of `docs/agent-runs/phase-04/phase-4b1/tools/offline-sbt.sh`. Without the wrapper's user-namespace mapping, mode 000 blocks, so both tests ran and passed.

The wrapper also isolates the network with `unshare --net`, so **this check ran without network isolation**. sbt was in offline mode and the order needed no network. No download or network use was observed, but none was technically prevented either.

Cause on the orchestrator's side: order 716 and its dispatch said "the offline wrapper" without the path. The agent reported that it could not find it. Later orders state the full path.

## Owner results

- **F1.**
  - `pinnedResourceText` checks that a resource resolves to exactly one location with the full SHA-256 pin. Both specs use it, each with a named pin test.
  - Uniqueness is asserted:
    - WORK and MENTION case keys: 19,500 and 810;
    - example names: 16;
    - refusal pair names: 20 per kind;
    - LLM case IDs: exactly 150.
  - The Python `--check` modes now compare the copies as well.
  - Bite test: a one-byte change in each copy failed all 8 tests and made `--check` print DIFFERENT. The copies were restored by cp, and the pins and "same" came back.
- **F2.** Literal assertions of INVALID_FEATURE_LIST and CANDIDATE_LABEL_MISMATCH.
- **F3.** A contracts-local `ScoringCandidates` builder (public `MatchCandidate.create` / `CandidateFeature.create`) replaces the use of MatchingFixtures. The comment is corrected.
- **F4 and F5.** Docstring fixed. Build-variant headers added.
- **Search deviation.** One `grep -rn --include=*.scala` ran over tests/contracts/src only, where the order allowed scoped Grep. No exposure.

## Next

- A narrow code-reviewer re-review of F1–F5 (order 722).
- hadoop order 720, which uses the wrapper path explicitly.
