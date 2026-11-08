# Record 87: code-reviewer 5A-CR-5 final delta review of the pre-freeze batch — APPROVE

Stored by the orchestrator. Order `85`. Read-only (Read, Grep, Glob; no hashing — hashes taken from records 72, 83, 86; the reviewer confirmed every changed policy line matches the "+" side of `72-policy-prefreeze.diff`, and that neither v2 policy contains "draft" or "for review"). Test counts quoted are the owners'.

**Verdict: APPROVE. All 18 policy edits are wording-only. Edits to return to the human as behaviour changes: none.**

## A. Per-edit ruling

| # | Location | Ruling | Basis |
|---|---|---|---|
| 1 | BK2 Status | wording (status) | restates order 68; the evidence rule keeps the old rule and record 56 F8; no runtime behaviour |
| 2 | BK2 §0 run parameters ≥ 1 | wording; matches reviewed behaviour | see below |
| 3 | BK2 §0 "Code citations" | wording | how to read line numbers; added cites (BlockingPolicySpec :205-239, :357-385) point to an unmodified file |
| 4 | BK2 §3 tense | wording | — |
| 5 | BK2 §4 scope paragraph | wording; matches reviewed behaviour | F4 below |
| 6 | BK2 §6.1 provenance scope | wording; matches reviewed behaviour | F1 below |
| 7 | BK2 §8 tense | wording | no count or list change |
| 8 | BK2 §10 pt 1 bundle mechanism | wording; fixes a wrong description of reviewed behaviour | F2 below |
| 9 | BK2 §10 pt 1 "never smaller in bytes" | wording; fixes a wrong description | F2 below |
| 10 | BK2 §16 preamble | wording (history) | matches orders 00 §4 and 68 |
| 11 | D1a tense | wording | — |
| 12 | D4 tense | wording | — |
| 13 | D6 implemented design | wording; records the reviewed choice | `values` and 1-arg `forKind` = seven v1 families (BlockingPolicy.scala:75, :98); separate `AllLabels` (:117); reviewed in record 46; BlockingPolicySpec :372-373, :380 match |
| 14 | H6 reason-changed lines | wording | §11 (:303) already required it; reporting item only |
| 15 | CF2 Status | wording (status) | as row 1 |
| 16 | CF2 §3 entry 1 IA literals | wording | follows from CF2 §2 (:39, :48); record 50 pt 2; no feature value changes |
| 17 | CF2 §9.2 MISSING_BOTH | wording | record 43 OQ-V2-1; computing from absent VN gives MISSING_BOTH; vectors always used it |
| 18 | CF2 PC-34 | wording | choice unchanged; moot option removed |

- **F1 (§6.1):** `CandidateInstitutionJoin.join` (CandidateSubjectJobs.scala:301-308) fails ASSOCIATION_NOT_IN_RECORD on `!mentions(a.fromId) || a.provenance.sources.headOption != Some(source)` before the `toId` parse (:310), so "whatever its toId"; other `toId` forms counted unkeyed (:311); orphans enter no IA and the implementation fails the run (:301; finish path :1242-1247). Matches reviewed behaviour (records 56, 58).
- **F2 (§10 pt 1):** `SourceBundle.render` (SourceBundle.scala:83-109) writes only work, assertions, associations; the venue goes out separately as a `V|` value (OpenAlexWorkAssembly.scala:1083). The work line carries `venue.map(_.venueId)` (:1000), encoded with `Enc.optional` (SourceRecords.scala:370) → `WNull` for None (Wire.scala:157-160): v1 writes `null` (4 bytes), v2 a quoted `scv1:` ID (StableIds.scala:339-343; Ids.scala:220-221), longer. `visitPrimaryLocation` (:863-886) adds no assertion or association. `openalex-slice-v1` and `-v2` are both 17 bytes; RunId fixed length 36 (Ids.scala:285-290). `BoundedUtf8Text` refuses exactly when the total exceeds `maxBytes`. Hence for the same line the v2 bundle is the same size or larger: "never smaller in bytes" holds; the old "plus the venue record" was wrong.
- **F4 (§4):** the reviewed implementation already reads `Venue.provenance` (CandidateSubjectJobs.scala:1103-1114), association provenance and `associationId` (:981-1006, :301); record 58 reviewed these lines; the old "not read" list contradicted the code; no key or feature input changes.
- **§0 edit 2:** `BlockingKeyBounds.create` refuses < 1 (BlockingPolicy.scala:167-175), shared by v1 and v2; J05-Li builds bounds only through it (CandidateBlockJobs.scala:184-188); driver positivity list (CandidatePipeline.scala:112-119); ruling exists (phase-4e/14-test-contracts-order-b.txt:30, OQ-2); core never produced TOO_MANY_KEYS for 0 and the spec already expected refusal; makes an inherited domain explicit.

## B. Core and hadoop comments/docs — pass

Comment or doc edits only; no code token changed in the regions read; text accurate (BlockingPolicy.scala:24-30, :201; CandidateFeatures.scala:26-31, :69; MatchCandidates.scala:23-27; BlockingPolicyV2Spec.scala:10-16; CandidateFeaturesV2Spec.scala:10-15; CandidateLabels.scala:74; CandidateBlockingV2Spec.scala:28-30); hash prefixes/suffixes match record 72; no DRAFT or old hash under `modules/`; JOBS.md:1372, :1374 accurate. Core edits are comments only, so `core`/`core212` compatibility is unaffected (the integrated gate covers both variants).

## C. tests/contracts — pass

Changes vs the pre-5A-TE-5 copies: pins (tool `V2_PINNED` :88-91, `VECTORS_SHA256` :130; vectors `policySha256` :9; spec :390, :413-415); anchors `anchor-cf2-9.2` (:2032-2035) and new `anchor-bk2-0` (:2075-2078), both verbatim in the current policy; metadata (`workOrder`, `policyStatus` :5, :8; OQ-V2-1..3 ANSWERED, tool :1589-1621); `wv-max-keys-zero` (vectors :3729-3756) null rows, `boundsRefused`, `codePoints` unchanged; tool and spec checks for it (tool :2141-2158; spec :396-408, :712-756). Matches BK2 §0 and record 43 OQ-V2-2. v1 artifacts untouched (`V1_ARTIFACTS` byte-identical; v1 tool, vectors, spec, `tests/adversarial/**`, v1 policies unmodified).

## Findings (none blocking; carried after the commit)

1. NIT (test-engineer): vectors :19359-19384, the four frozen v1Regression `max-keys-per-subject-zero-*` entries list `addedRowsUnderV2` verdicts undefined under accepted BK2 §0; no test reads them today.
2. NIT (test-engineer): `candidate_v2_expected.py:1123` `RUN_PARAMETERS` includes `blockingMaxContextKeysPerMention`, which BK2 §0 classes as configuration; labelling only (no entry triggers it; core refuses it).
3. NIT (domain-engineer): MatchCandidates.scala:21-23 still says key/feature semantics come "only" from the frozen v1 documents, next to the edited sentence on the accepted v2 labels; comment only.
4. INFO (ER, future label only): BK2 §4's scope paragraph names "provenance and record IDs"; binding checks also strictly decode every field of venue/association records and hash the venue file (CandidateSubjectJobs.scala:1083-1102, :980); the guarantee that nothing read there enters a key or feature holds; frozen text unchanged.

**Reviewer's risk:** the verdict depends on the integrated `sbt check` (JDK 17) on this tree (record 88).
