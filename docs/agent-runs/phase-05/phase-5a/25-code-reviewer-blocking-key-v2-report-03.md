# Record 25: code-reviewer confirmation re-review 5A-CR-2c on `blocking-key-v2` and `candidate-features-v2` — APPROVE

Stored by the orchestrator. Reviewed: BK2 sha256 `e4a7a63ef1d6d97bc1fb70eee883bd6c51868589f075aba672f16303b9f1929a` (430 lines), CF2 sha256 `910ecd01d855dc687230358c025d9d2fdc1f204840cbcb51ae6c10f4b9e63606` (216 lines); hashes orchestrator-verified (record 21), line counts reviewer-confirmed.

**Verdict: APPROVE.** Record-16 findings 1–4 closed and correct; every cited code line verified; both out-of-scope owner edits accepted; no key text, feature value, stoplist, ladder, layout, tag or worked-example value changed; no new contradiction; implementable identically in `core` (Scala 3) and `core212` (Scala 2.12). Three non-blocking NITs.

**Orchestrator disposition.** The approved texts are pinned at the hashes above for implementation. The three NITs are carried to the pre-freeze text fix (with the human's acceptance), not repaired now, so the approved bytes stay stable while domain-engineer, test-engineer and hadoop-engineer work against them. The drafts stay DRAFT until the human accepts them and PC-23 to PC-35.

## Verification summary

- Finding 1: BlockingPolicy.scala:47 (`values`, seven families), :52-53 (`forKind = values.filter`); CandidateBlockJobs.scala:243 loops `forKind`; CandidatePipeline.scala:369-372 invariant (counter sums :326, :353, :391); WireEnums.scala:29 final `fromWire = values.find`; decode sites CandidateBlockJobs.scala:86, :144, CandidateJoinJobs.scala:307 (`fromWire`), MatchCandidates.scala:778, :1039, :1623 (`enumValue` → Wire.scala:328-332 `parse` → `fromWire`); BlockingPolicySpec.scala:205-239. Sizes 3/4 (v1), 4/5 (v2) correct.
- Finding 2: D1a :396, D4 :399, D6 :401; MatchCandidates.scala:1374-1375, :1751-1752, :2069-2070 (single-label checks), :1246-1247, :1269-1270 (labels from `left` only).
- Finding 3: §10 pt 1 :271-275 matches JOBS.md:512-514; >4 MiB `"primary_location":"x"` → v1 `BUNDLE_TOO_LARGE`, v2 `MALFORMED_FIELD` correct; pre-count bounds (JOBS.md:420) have no `primary_location` path.
- Finding 4: CF2 :16 agrees with §2 :39-41.
- Out-of-scope edits: §11 :300 acceptable (reporting only); moved `UNMAPPED_TOP_LEVEL_FIELD` sentences agree with JOBS.md:481 (byte comparison impossible: no stored record-16 copy).
- No value changes: line-offset arithmetic (§8 +5, §10 pt 1 +4; §5 :74, §6 :152, §7 :190 unmoved; every later cite +9) and recomputation (14-entry stoplist sorted; 18 tags; 29/23 and 54/46 counter names; V1–V9 keys; CF2 F1–F10, A1–A6; §9 layouts and §14.3).
- Both variants: two designs work identically (union `values` plus a v1 list with label-taking `forKind`; or seven `values` plus a separate decode table, `fromWire` being final). Code-point iteration via `String.codePoints` / `codePointAt` with `Character.charCount` on JDK 17.

## NITs (non-blocking; owner entity-resolution-engineer; carried to pre-freeze)

1. BK2 :401 (D6): the clause about moving tests when `values` becomes the union omits the vocabulary test BlockingPolicySpec.scala:357-385 (name list from `values` :372-373, count assertion :380). Add :372-380 with v1 expected values kept.
2. BK2 :275: "the v2 bundle holds every record of the v1 bundle, plus the venue record" is literally inaccurate (work record differs; label string differs); conclusion holds; reword as "is never smaller in bytes".
3. BK2 :409 (H6): restate "every line whose reason changed between the labels" (required by §11 :300).

Commands: none (Read, Grep, Glob only). Files written: none.
