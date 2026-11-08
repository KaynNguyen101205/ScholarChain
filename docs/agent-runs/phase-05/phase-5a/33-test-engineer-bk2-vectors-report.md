# Record 33: test-engineer report 5A-TE-1 (independent reference and vectors for `blocking-key-v2` / `candidate-features-v2`)

Stored by the orchestrator. Order `18`. Owner wrote only under `tests/**`.

## Orchestrator replay (observed)

```text
sha256  244deea4375dc76db2c81455d2441af20a1a16955656e1ac85144a47ab8ca0d4  tests/contracts/tools/candidate_v2_expected.py
sha256  3cea3dcff2d10fc5b5a5beb4b1e55f3d5baac764af0d6feb261be23b4d9cffce  tests/contracts/src/test/resources/contracts/candidate-v2-vectors.synthetic.independent.json
python3 -I -B tests/contracts/tools/candidate_v2_expected.py selftest   -> WORKED EXAMPLES: 55 checks, 55 pass, 0 fail; TOTAL: 642 checks, 642 pass, 0 fail; exit 0
python3 -I -B tests/contracts/tools/candidate_v2_expected.py --check    -> exit 0
python3 -I -B tests/contracts/tools/candidate_expected.py --check       -> exit 0 (frozen v1 tool, unchanged)
(python 3.12.3; unidata 15.0.0)
```

Per-group selftest (pass/fail): anchor-cf2-9.1 11/0, anchor-cf2-9.2 7/0, bk2-14.1 17/0, bk2-14.2 5/0, bk2-14.3 11/0, cf2-9.1 12/0, cf2-9.2 10/0, constants 16/0, policy-pin 4/0, v1-frozen-artifacts 13/0, v1-regression 497/0, vectors-file 7/0 (plus anchor groups for BK2 not shown in the tail). `git status`: the two new files are the only `tests/**` changes.

## Owner's report (summary of the verbatim report)

- **Files created:** `tests/contracts/tools/candidate_v2_expected.py` (2122 lines; reference, generator, `--check`, `selftest`; stdlib only; one file because `-I` drops the script directory from `sys.path`); `tests/contracts/src/test/resources/contracts/candidate-v2-vectors.synthetic.independent.json` (19,734 lines, 930,763 bytes; labelled SYNTHETIC by name, top-level field and `"synthetic": true`). No existing file modified; no Scala spec added; nothing `sbt check` runs today changed (the JSON is on the contractTests classpath, no spec reads it).
- **Policy hashes:** first read BK2 `c31ee4f6…`, CF2 `512e52d2…`; re-checked at 15:46Z/15:51Z as BK2 `e4a7a63e…` and CF2 `910ecd01…` (the record-25 APPROVED texts). Owner compared the changed sections and found no key or feature rule change (only the §8 implementation bullets and CF2 :16); all 50 anchor checks match the new text; the script pins the approved hashes. Limit: section comparison, not a byte diff.
- **Coverage:** 55 worked-example checks (BK2 §14.1 17, §14.2 5, §14.3 11; CF2 §9.1 12, §9.2 10), 50 anchor checks, 16 constants, 4 policy pins, 13 v1 frozen artifacts, 497 v1-regression checks (116 keySets entries, 346 rootKeyText entries, 35 v1 candidates), 7 vectors-file checks. Vector counts: venueTokens 48; keySets 148 (1,330 level rows); blocks 13; features 31; rootKeyText 511; integrity 3; v1Regression 116; unicode 120 code points. Adversarial T2 cases all present (abbreviation vs full name, series vs book, 2,001-work venue through L2 OVERSIZE_UNEXPANDED, one-sided venue, institutions above maxKeysPerSubject, malformed institution IDs, family-less mentions, F10 collision, `|`/`_`/U+0000, supplementary Nd and ordinal edge cases, year-null, stopword/number-only names, KEY_TOO_LONG at and above the limit, cross-run venueId, integrity failures).
- **Mutation check:** 12 of 12 single-rule mutants make the selftest fail.
- **Open questions (to route to entity-resolution-engineer in the consult review):**
  - OQ-V2-1: CF2 §9.2 says the CF1 §9 example adds `venue.name*` "computed from the two works' VN", but CF1 §9 gives no venue; reference treats both as absent (MISSING_BOTH).
  - OQ-V2-2 (with hadoop-engineer): whether `maxKeysPerSubject = 0` is allowed is unstated; vector `wv-max-keys-zero` applies the comparison literally.
  - OQ-V2-3: provenance integrity applied to every MENTION_INSTITUTION association whose fromId is the mention, whatever its toId; orphan associations not exercised.
  - OQ-V2-4 (hadoop-engineer): `withinSourcePairCount` is informational; the real counter definition is hadoop-engineer's.
- **Risks:** the reference runs on unidata 15.0.0, not 13.0 (U+1D57 unassigned in UCD 3.2.0, informational); JDK Unicode equivalence unverified until the Scala harness exists (later order). The anchor checks bind to current wording, so the record-25 pre-freeze NITs may need small transcription updates. A read-only `find /` started by the owner may still be running; it writes nothing.
- **Stop hook:** the owner's stop was blocked by `verify-tests-ran.sh` naming domain-engineer's concurrent `modules/core` edits (order 26); it did not run sbt, as instructed.

STATUS: COMPLETE. NEXT GATE: entity-resolution-engineer consult review of the vectors (with the domain diff), then code-reviewer; a later test-engineer order adds the Scala contract spec binding these vectors for `core` (Scala 3) and `core212` (Scala 2.12) once domain-engineer delivers.
