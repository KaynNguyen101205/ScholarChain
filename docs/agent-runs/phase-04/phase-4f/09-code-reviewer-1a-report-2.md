# 4F step 1a gate: code-reviewer delta re-review (APPROVE) (recorded by the orchestrator)

**Verdict: APPROVE**, in the agent's hand-back report for order 4F-REVIEW-1A-2, which was sent inline and is summarized in the orchestrator's message.

**What the reviewer confirmed, citing the changed code and tests:**
- **Finding 1 fixed:** the `authored_article_with_journal` shape is at `scan:103`, its admission at `:657`, and the report counts at `report:155-182`. Tests: `test_dblp_raw_pass:549-560` (the exact failure scenario) and `:607-610` (lookalikes).
- **Finding 2 fixed:** a refusal before the open, with no marker (`scan:1040-1068`; tests `:369-409`).
- **Finding 4 fixed:** `performed = eof_reached and PASSED`, and a trailer failure is labelled MEMBER_CHECK_FAILED (`:960`, `:811-813`).
- **Finding 5 fixed:** `derive:491-492`.
- **Finding 7 fixed,** and `struct.calcsize("l")` is equivalent to `ctypes.c_long`: it is the type pyexpat casts `CurrentByteIndex` to (`:1071-1073`; tests `:411-419`).
- **The I8 marker** is create-exclusive with fsync, is listed in RESULT_NAMES, and is written after every pre-open refusal check and immediately before the open. Order: run_pass `:1183-1196`, then run_stream `:745-759`.
- **Nothing else changed:** the H1 limits are identical, I1 stays literal (`8 * share == 96 MiB`), and the stop semantics, fit rule, verbatim slicing and determinism are unchanged.

**INFO findings:**
1. The gate was agent-reported, so condition (a) applies.
2. A refusal after the marker leaves the marker. Procedure: the **existence of `dblp-raw-shape-pass-v1.attempt-started.json` means the execution is consumed**, whatever the exit code, and only a human ruling may clear it.
3. Finding 6 stays unrepaired, as ordered. It is still unreachable.

## Condition (a), observed by the orchestrator

| Command | Result |
|---|---|
| `python3 -B -m unittest discover -s datasets/tests -v` | **exit 0**, "Ran 1069 tests … OK" (`gates/d1a/dataset-suite.out.txt`) |
| `python3 -B datasets/scripts/validate_manifest.py` | **exit 3**, "STRUCTURAL VALIDITY: PASS", "EXIT CODE: 3", unchanged from baseline (`gates/d1a/validate-manifest.out.txt`) |
| `find datasets -name __pycache__` | 0 |

**Step 1b is cleared** under conditions (b) to (e) of `06`.
