# Record 16: code-reviewer confirmation re-review 5A-CR-2b on repaired `blocking-key-v2` and `candidate-features-v2`

Stored by the orchestrator. Reviewed: BK2 `c31ee4f6…34ab` (421 lines), CF2 `512e52d2…6f10` (216 lines); line counts confirmed by the reviewer, hashes verified by the orchestrator (record 14).

**Verdict: REQUEST_CHANGES.** All six first-pass findings and the code-point advisory are **closed and correct**. Three new LOW findings and one NIT, each a few lines of policy text, to fix before the label is frozen. Repair order `17`.

## Check 1: first-pass findings, closed (summary)

- F1 closed: BK2 :134-137, V5 :324, V6 :325, consult pt 5 :415, CF2 :47, F6 :183 agree. Recomputed: V5/F6 VN `proceedings` → empty token list, VS undefined, WV NO_KEY; features PRESENT nameEqual 1, Inter 0, Union 0. V6: L0 NO_KEY (no year), venue features PRESENT; only `year.distance` reads the year.
- F2 closed: BK2 :265-267 qualified; v2-only reject cites correct (JOBS.md :481, :482, :487, :508, :512); added pairs measured inside the v2 run (:287-291); H5, H6 (:399-400). One inaccuracy remains (new finding 3).
- F3 closed as PC-35: coherent with MatchCandidates.scala (fields unchanged; schema strings :386, :848, :1171, :1535, :1665 unchanged; allowlist-only validation :125-143; plain pattern matches implementable identically in both variants; link record label is `provenance.policyVersion` :1582-1587; older readers fail closed). Remaining gap: new finding 2.
- F4 closed: v1 9+7+23+4+3 = 46 (JOBS.md:1283); v2 9+9+29+4+3 = 54 ≤ 64 (:365); cited sites accurate; list incomplete (new finding 1).
- F5, F6 closed. Code-point advisory closed (BK2 :107, D6 :392, T2 :405, consult pt 4 :414); `bt` (BK1 :61) is NFD/Mn-delete/NFC with no NFKC, so U+1D7CE reaches the all-Nd and ordinal checks.

## Check 4: no regressions

No v1 rule changed (§3 :46); 18 tags distinct; §14 and §9 vectors unchanged and recompute; no banned word; PC-35 placement note :370 accurate.

## New findings

**1. LOW. Family-iteration sites under-cited; D1's "never one global list" conflicts with decoding.** BK2 :217, :220, :386 (D1). Not named: `BlockingFamily.forKind` filters global `values` (BlockingPolicy.scala:47, :52-53); the J05-Li mapper loops over it (CandidateBlockJobs.scala:243); the level-0 invariant uses its sizes (CandidatePipeline.scala:370-371). Decoding uses final `WireEnumCompanion.fromWire = values.find` (WireEnums.scala:29) at MatchCandidates.scala:778, :1039, :1623, CandidateBlockJobs.scala:86, :144, CandidateJoinJobs.scala:307, so a v2 record decodes only if `values` contains WV and RA, which D1 forbids; BlockingPolicySpec.scala:205-239 asserts `values` is the seven v1 families. Option A (append WV/RA, fix only §8 sites): a v1 run evaluates WV and RA at CandidateBlockJobs:243, writes NO_KEY coverage lines for every subject, changing v1 coverage bytes and the :370 check (caught only late by H5(a)). Option B (keep seven): every v2 block, coverage and link line is rejected. Fix: name key evaluation, `forKind` and the :370 invariant in §8 and D1; state decoding may resolve the union of all labels' families while every iteration and validation uses the label's list; in D6 require a test that the v1 list and `forKind` under v1 still equal the current seven (three MENTION, four WORK).

**2. LOW. The mixed-label rule has no implementation item or test.** CF2 :204 makes a record with labels from different pairs invalid (consult pt 2 :412), but PC-35 (:379), D1a (:387), D4 (:390), D6 (:392) only say "scoped by the record's own label". Each label is checked alone against a shared allowlist (MatchCandidates.scala:1374-1375, :1751-1752, :2069-2070); `fromSides` takes both labels from the left side only (:1246-1247, :1269-1270). Failure input: a `match-candidate-v1` WORK record with `blocking-key-v2` + `candidate-features-v1` and the 18 v1 features passes every check (features checked against the v1 catalog at :1309; §3 :58 rejects `venue.name*` only under blocking-key-v1); a `candidate-side-v1` with v2 labels passes too. Fix: in D1a and D4, overflow and match-candidate codecs reject any label pair outside CF2 §10; side-v1 accepts only the v1 pair and side-v2 only the v2 pair; `fromSides` requires both sides' labels equal; negative test for each in D6.

**3. LOW. BK2 :266 "the v2-only fields are visited after every v1 field (`:512`)" is inaccurate.** Per JOBS.md :512-513 those fields come before `abstract_inverted_index` and `is_xpac`; step 4 then runs `SCHEMA_FAILURE` then `BUNDLE_TOO_LARGE` (:514; `maxBundleBytes` 4 MiB at :423). A >4 MiB line with `"primary_location":"x"` is BUNDLE_TOO_LARGE under v1 and MALFORMED_FIELD under v2; a line just under the limit can become BUNDLE_TOO_LARGE under v2 only. Fix: correct the sentence; name BUNDLE_TOO_LARGE as a possible v2-only reject and as a reason that can change to MALFORMED_FIELD.

**4. NIT.** CF2 :16 says the §2 shared definitions "are v1's"; add "except §2.8" (§2 :39).

Commands: none (Read, Grep, Glob only). Files written: none. Assumptions: the v2 venue record counts toward the per-line bundle (:423); first-pass citations outside edited regions not re-checked.
