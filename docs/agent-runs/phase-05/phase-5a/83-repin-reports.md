# Record 83: re-pin reports — hadoop-engineer 5A-HE-5 (order 79) and test-engineer 5A-TE-5 (order 75)

Stored by the orchestrator. All hashes below orchestrator-verified (prefixes).

## A. hadoop-engineer 5A-HE-5: residual DRAFT comments (comment-only, no sbt)

| File | Before → After | sha256 after |
|---|---|---|
| `modules/hadoop/.../CandidateLabels.scala:74` | "(DRAFT policy)" → "(ACCEPTED by human order phase-5a/68)" | `8043a7f05536498b` |
| `modules/hadoop/.../CandidateBlockingV2Spec.scala:28-30` | "(`blocking-key-v2` DRAFT, BK2 section 16 H1 to H4)" → "(`blocking-key-v2` ACCEPTED by human order phase-5a/68, BK2 section 16 H1 to H4)", rewrapped at 100 columns, still 3 lines | `e11b41146c1030af` |

Standalone `scalafmt 3.11.5 --check` passes. Orchestrator re-grep: `DRAFT` in `modules/hadoop/src` and `modules/core/src` → 0. Owner's note: `modules/hadoop/target/5a/tools/h5.sh:13` still says "(blocking-key-v2 DRAFT)" in a run-label string — gitignored run tooling, never in the commit; left as the record of how the pilot ran.

## B. test-engineer 5A-TE-5: independent re-pin and verification

| File | Old sha256 | New sha256 |
|---|---|---|
| `tests/contracts/tools/candidate_v2_expected.py` | `b00acde3…c4b2` | `9012179386f0b74a…0b71` |
| `…/candidate-v2-vectors.synthetic.independent.json` | `3d79b781…feddf` | `e6aeb31ba16b95d7…16a4` (930,935 B, 19,734 lines, unchanged size) |
| `…/CandidateV2VectorContractSpec.scala` | `05ea736d…5989` | `6896d9f8221421c7…ef56` |

- **Diff review:** reverse-applying `72-policy-prefreeze.diff` to copies of the current policies yields exactly the reviewed hashes (`e4a7a63e…`, `910ecd01…`), so the diff is the complete change. From the text: stoplist, ladders, layouts, tags, key texts, feature definitions, status rules, counter counts (23/29, 46/54), catalogs (22/21), PC texts (except PC-34's status note) and wire contracts unchanged.
- **Self-test before re-pin:** 644 checks, 641 passed, 3 failed — exactly the BK2 pin, the CF2 pin and vectors-equals-regeneration (the pins catch a policy change). **After:** 644/644 (worked 55/55, v1-regression 497/0, v1-frozen 13/0, policy-pin 4/0, vectors-file 9/0, constants 16/0, anchors 50/0). v2 `--check` identical; frozen v1 `--check` identical.
- **Structural comparison** (old vectors vs new): 39,262 leaf values compared; 2 differences, both `policySha256` (BK2 `e4a7a63e…` → `a742dfcb…`; CF2 `910ecd01…` → `38ff0bb9…`); any other path changed 0; negative control (editing `policyUnicodeVersion`) → 1, exit 1. Line diff: only line 9.
- **Anchors:** one anchor updated (`anchor-cf2-9.2 "cf1-s9-under-v2"` now requires the new MISSING_BOTH sentence; negative control confirms it is absent from the reviewed text). Scan of 1,249 tool literals and 379 spec literals against the 34 changed diff lines: no other anchor on a changed line.
- **v1 preservation:** `tests/adversarial/**`, `candidate_expected.py` (`3062f1b1…`), `candidate-vectors.independent.json` (`a6ea13be…`), `candidate-digest-vectors.independent.json` (`dedd6674…`), `CandidateVectorContractSpec.scala` (`314f6ba0…`, = HEAD) unchanged; v1 policy pins pass.
- **sbt (JDK 17.0.20.1, sbt 1.13.1):** exit 0; `contractTests/scalafmtCheckAll` success (incremental, 1 source); `contractTests/test` **932 run, 20 suites, 932 succeeded, 0 failed**.

**Findings (no production defect, no failing test):**
- **F1 (BK2 §6.1, edit 6):** provenance failure now explicitly covers every MENTION_INSTITUTION association from the mention whatever its `toId`; orphans handed to hadoop-engineer's integrity rule. Matches the reference's OQ-V2-3 reading; hadoop implementation not checked by test-engineer.
- **F2 (BK2 §10 pt 1, edits 8-9):** the stated input to the bundle bound changed in text (venue record not rendered; only a non-null `venueId` added); "never smaller in bytes" not verified by test-engineer.
- **F3 (BK2 §0, edit 2):** `maxKeysPerSubject = 0` now has "no key and no outcome", but vectors entry `wv-max-keys-zero` still records TOO_MANY_KEYS rows; the spec already expects core to refuse 0, so nothing fails.
- **F4 (BK2 §4, edit 5):** integrity checks may now read venue/association provenance and record IDs that the "not read" list named; key and feature inputs unchanged.
- **F5:** vectors metadata stale: `policyStatus` "DRAFT (…not accepted)", `openQuestions` OQ-V2-1..3 now answered, `workOrder` "5A-TE-1".

**Orchestrator disposition:** F1, F2, F4 are text aligned to implementation behaviour that code-reviewer and the ER consult already reviewed (records 56, 58→66: the integrity scope of §6.1 at CandidateSubjectJobs.scala:301; the bundle mechanism at OpenAlexWorkAssembly `SourceBundle.render`; the provenance reads of the accepted integrity checks); no code changed. Whether each is "wording-only" under human order 68 is put to code-reviewer explicitly in the final delta review (order `85`); any edit it rules a behaviour change is returned to the human separately. F3 and F5 are test-artifact metadata that would otherwise ship stale in the commit: routed to test-engineer (order `84`) before the final review.
