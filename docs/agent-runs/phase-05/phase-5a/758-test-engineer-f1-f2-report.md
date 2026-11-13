# Record 758: test-engineer 5A-TE-F1F2 (order 756): COMPLETE

Stored by the orchestrator. It condenses the owner's report; the full diff is `758-f1-f2-tests.diff` (sha256 `e003469a…99cf`).

## Files (only the two permitted)

| File | Before | After |
|---|---|---|
| `tests/evaluation/test_l1_leakage_guard.py` | `8f2e9a4f…d000` | `c44c56f40e4c84c9759c10251a9a629cbb50320496ee7c8d5228a365d176970c` |
| `tests/evaluation/test_cli_blackbox.py` | `6a2c20a1…ad2f` | `4d85549e4211842623243c5732dd4cc6a63d10fc5a1a56bc85d7ec06b5a05509` |

Diffstat: 624 insertions and 35 deletions. No other repository path changed. The owner opened nothing under the gold root, no return CSV and no pool/ file, and ran no sbt and no commit.

## F-1 (L1)

**What is allowed.** A WO-EVALPKG hit is allowed, and listed, only when every condition below holds:
- the file is a freeze manifest: a `*.json` directly under `modules/entity-resolution/evaluation/freeze/`, whose top level is an object, with schemaVersion `er-evaluation-freeze-vN` and no duplicate keys;
- the hit is the string value at JSON path `code.toolSources[i].path`, found by a strict span parser whose result must equal `json.loads`;
- the value is written verbatim;
- the value fully matches `modules/entity-resolution/src/main/scala/scholarchain/evaluation/<Identifier>.scala`.

**Everything else still fails.** The rest of the file is scanned as before: WO-GOLD, WO-RETURN, WO-HEADER, other WO-EVALPKG forms, and EV-13 where in scope.

**New tests.**
- A TreeScan test shows that the allowed hits are exactly the committed manifest's 18 tool-source paths.
- 16 in-memory FreezeManifestBinding tests. Positive controls: the 18 paths are allowed in the freeze directory, the same bytes outside it give 18 violations, and the one-line form is allowed. Negative controls, each still detected:
  - import, use and `_root_` forms;
  - the path in 10 wrong JSON locations;
  - 15 near-miss path forms;
  - an escaped spelling;
  - an extra reference on an allowed line;
  - the gold name;
  - the return header, joined and split;
  - the return-file name;
  - a match spanning blanked tokens;
  - 11 files that do not conform;
  - a duplicate key;
  - EV-13 in scope.

**Mutation checks.** Removing the JSON-path binding, the exact-form or verbatim check, the conformance check, or the duplicate-key rejection makes a test fail. The "own hits WO-EVALPKG only" check is redundant and defensive.

## F-2 (L2 concurrency)

**Round count.** `ER_EVAL_CONCURRENT_ROUNDS` sets it (default 2). Each round first asserts that the private directory and the report location are absent.

**Accepted loser consoles, exact text:**
- `REFUSED / ATTEMPT_LOCK_NOT_GRANTED 1 / no attempt reserved`;
- `REFUSED / PRIVATE_DIR_NAME_EXISTS_AT_CREATE 1 / no attempt reserved`, accepted only when the private directory was absent at start;
- `REFUSED / REPORT_LOCATION_EXISTS 1 / attempt 2 REFUSED at E3; labels read: false`.

**Per-round checks:**
- The log holds exactly one `opened` event and one `published` event, for attempt 1.
- The private directory holds only `attempts.jsonl` and the reserved attempt directories.
- Return-file opens equal a solo-run baseline measured in the same test (observed 1).
- The report location holds exactly the winner's two files. Their digests equal the winner's console output, the published event and `attempt-001/report`.
- No staging directory is left.
- The private directory is created once if it was absent, and zero times if it was present.

**New tests.**
- A "private directory present" variant, where the race code fails the test.
- 5 JVM-free LoserClassification tests.

## Owner gate results (jar `72ed5638…`)

| Run | Result |
|---|---|
| `tests/evaluation`, whole suite | **131 tests OK** (was 108 with 2 failures) |
| `tests/matching` | **68 OK** |
| Concurrency test alone, 25 rounds | OK. Loser: lock 17, create race 8, E3 0. Return opens 1 per round, equal to the baseline. |
| Private-directory-present variant, 25 rounds | OK (lock 25) |

## Owner risks

- The E3 branch did not occur in 52 concurrent rounds. Its console form was seen in a sequential ad hoc pair only.
- In the create race, inotify cannot attribute actions inside the new directory to one process. The loser's "creates and opens nothing" is inferred from four checks: the log, the listing, exactly one CREATE, and return opens equal to the baseline.
- Pre-existing limit: a JSON-escaped spelling such as `scholarchain\/evaluation` evades the WO-EVALPKG text rule in any JSON file.
- The L1 allowance changes a leakage guard after the freeze. Human order 755 authorizes that. No frozen byte changed, since `tests/**` is not pinned.
