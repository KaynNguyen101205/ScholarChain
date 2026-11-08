# Record 48: test-engineer report 5A-TE-3 (F-1 repair) and the first integrated `sbt check` observation

Stored by the orchestrator. Order `45`.

## F-1 repair (owner's report, verified hashes)

| File | Before | After |
|---|---|---|
| `tests/contracts/tools/candidate_v2_expected.py` | `244deea4…a0d4` | `b00acde38dc4545070e0e701e475edd4209eef9bbee27c0117a495e46b62c4b2` |
| `…/candidate-v2-vectors.synthetic.independent.json` | `3cea3dcf…cffce` (930,763 B) | `3d79b7814e6dddaa7c888715a9c3159a19b9f5f92d1502efcdf24b9c2bafeddf` (930,935 B, 19,734 lines) |
| `…/CandidateV2VectorContractSpec.scala` | `4f0c8b04…06b5` | `d2f68a51075146653800f8349c6c4d3e444b6392579e58c52b8b2a443f373ae8` (pin, message, header comment only) |

- Fix: `venue_features` analysed each present VN before returning MISSING_*; the same early-return pattern in `key_set` (R1 level 2 skipped coauthors when the mention had no family) also fixed, with no vector change. New selftest checks `feature-every-present-vn-recorded` (fails on exactly F7/F8 against the old file) and `sha256-pinned (5A-TE-3)`.
- **Structural comparison (owner's scratchpad `compare.py`):** 751 codePoints records old and new; exactly 2 paths differ — `cf2-9.1-F7` and `-F8`, each 0 → 11 code points (`bioinformatics`: U+0061 0062 0063 0066 0069 006D 006E 006F 0072 0073 0074), 0 removed; unicode table unchanged (120); any other path changed: 0. Negative control (one non-codepoint edit) → "any other path changed: 1", exit 1. With every `"codePoints"` array removed, old and new are byte-identical (`cmp`). Separate audit: old 743 audited / 2 short; new 743 / 0 short.
- **Owner's results:** selftest 644/644 (two new checks; worked 55/55; v1 regression 497/0); `--check` identical; frozen v1 tool `--check` exit 0; `contractTests/test` **932/932, 0 failed** (harness: 751 vector inputs, 97 distinct derived code points; JDK 17.0.20.1: 120 code points, 0 disagreements).
- **Assumption for ER ruling:** MENTION feature entries record no code points, because their inputs IA(L), IA(R) are (namespace, I<digits>) pairs never passed to `bt`/`tokens` (CF2 §2 limits recording to code points passed to them; BK2 §2's input list omits IA). If ER reads otherwise, the SHA changes again.
- **Risks:** spec header comment line 25 is 121 columns (scalafmt check passed); core212 not covered by this spec (module tests 1782/1782); a read-only grep the owner started may still be running.

## Integrated `sbt check` observation (run by test-engineer on JDK 17; orchestrator read the log)

Log: session scratchpad `check.out`. The orchestrator confirmed in the log (`grep`, lines 41384, 41515-41525):

```text
markTestRun: contractTests ran 932 tests: Passed
markTestRun: core ran 1782 tests: Passed
markTestRun: core212 ran 1782 tests: Passed
markTestRun: entityResolution ran 0 tests: Passed
markTestRun: hadoop ran 1980 tests: Failed
markTestRun: rag ran 0 tests: Passed
markTestRun: services ran 0 tests: Passed
markTestRun: sparkAnalytics ran 97 tests: Passed
markTestRun: storage ran 0 tests: Passed
[error] markTestRun failed, marker not written: hadoop: tests finished with result Failed
```

Exactly one `*** FAILED ***` (line 41384): `CandidateGateSpec` "the completion record is read strictly: one wrong member refuses the whole record" (`CandidateGateSpec.scala:95`) — the relabelled `blocking-key-v2` mutant now parses because D3 made v2 supported. This is hadoop-engineer's, already in order `40` (completion parse via `CandidateFeatures.isLabelPair`). All scalafmt steps succeeded; `checkScalaBoundary` clean (9 projects, 27 classpaths). `.claude/.last-test-run` is unchanged (still the pre-session marker).

**Integrated gate: RED, one known hadoop failure.** NEXT: domain repair (order `47`) → hadoop (order `40`) → integrated `sbt check`. In parallel, entity-resolution-engineer read-only confirmation of the regenerated vectors and the IA-code-point assumption (order `49`).
