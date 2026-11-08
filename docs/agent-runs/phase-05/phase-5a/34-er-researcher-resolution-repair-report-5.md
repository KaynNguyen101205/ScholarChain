# Record 34: entity-resolution-engineer fifth repair report 5A-ER-P2-R5 (`researcher-resolution-v1`)

Stored by the orchestrator, verbatim below (diff section moved to `34-researcher-resolution-r5.diff`). Order `32`; review being repaired: record `31`.

**Orchestrator verification:** before `19c1d30f…a4407a` (410 lines; the owner's scratchpad copy hashes to the same value); after `a5a0a490806e4e9494e98bdeb7b4b22ff4d9cd2d07eff508ab249fb4fb18eea9` (429 lines). The orchestrator recomputed `diff -u` from the pre-edit copy to the current file: sha256 `62d1b5017813bd2920a7ae3d6bbc538f87cb3611d77db63fc31adbe6aca72ac1`, identical to the owner's `r5.diff`. Header still DRAFT. Status line :7 omits R4 (carried as a pre-freeze NIT).

**New human items surfaced by the sweep:** OC-4 (`mappedWithWithheldPartners` not derivable from §2 inputs; options a/b/c, :422) and OC-5 (`md2` ID inputs for emitted AuthorMention→Researcher decisions; version field, `inputDigest`, endpoint order, :423). Both gated by X-9.

## Owner's report (verbatim, without the diff)

```text
STATUS: COMPLETE
OWNER: entity-resolution-engineer
WORK ORDER: 5A-ER-P2-R5 (/home/namkhanh/ScholarChain/docs/agent-runs/phase-05/phase-5a/32-er-researcher-resolution-repair-order-5.txt), fixing record 31 (/home/namkhanh/ScholarChain/docs/agent-runs/phase-05/phase-5a/31-code-reviewer-researcher-resolution-report-05.md). Baseline main 6a4182d. Build variants: this is policy text only. The proposed contracts stay shared modules/core source for core (Scala 3) and core212 (Scala 2.12), and no Scala was touched.

FILES CREATED: none in the repository. Scratchpad only, outside the repo:
- /tmp/claude-1000/-home-namkhanh-ScholarChain/d6ab4403-e83d-4c7d-9854-0dd4121e5fc7/scratchpad/researcher-resolution-v1.pre-r5.md (the exact pre-edit copy, sha256 19c1d30f…a4407a)
- /tmp/claude-1000/-home-namkhanh-ScholarChain/d6ab4403-e83d-4c7d-9854-0dd4121e5fc7/scratchpad/r5.diff (sha256 62d1b501…a72ac1)

FILES MODIFIED: /home/namkhanh/ScholarChain/modules/entity-resolution/policy/researcher-resolution-v1.md (still DRAFT)
- Before: sha256 19c1d30f8f1d84b700f74c1664b07849158a8e386df145fe47f42bd8f5a4407a, 410 lines. I checked this before editing and it matched the work order.
- After: sha256 a5a0a490806e4e9494e98bdeb7b4b22ff4d9cd2d07eff508ab249fb4fb18eea9, 429 lines. There are no CR bytes.

COMMANDS RUN: sha256sum and wc -l (before and after); cp to the scratchpad; git status --porcelain; grep and sed on the policy and on modules/hadoop/JOBS.md, IdHash.scala and the candidate-a run-outcome.json (read only); short python3 -I string replacements on the policy file only; diff -u old new.

TEST RESULTS:
- Gold-set evaluation: not run. No decision run and no gold labels exist (§13). Precision, recall, F1, resolution coverage and unresolved rate are N/A, and coverage is N/A. For context, candidate coverage on candidate-a is 38/44 (counters, §8.3), but that is not resolution coverage.
- sbt check: not run. This change is policy text and compiles into nothing. Running it would also write the .claude/.last-test-run marker and target/, which conflicts with "touch no other file". Its result would also mostly reflect other agents' uncommitted modules/core changes in the tree.

VALIDATION RESULTS:
- Gate: `git status --porcelain` shows no tracked file of mine modified. modules/entity-resolution/policy/researcher-resolution-v1.md is untracked (`??`), as it was before this run, and it is the only file I wrote. Other entries in the tree are not mine and I did not touch them: modules/core/** main and test changes, SideBuildersV2.scala, blocking-key-v2.md, candidate-features-v2.md, tests/contracts/** and docs/agent-runs/**.
- The diff has 15 hunks. Every changed line is in the diff below.

DISPOSITION PER ITEM (final file line numbers)
1. Finding 1, option (b): FIXED.
   - §6.1 :191: class 5 is now `UNCOVERED`. Its reasons are only the single run-level-only marker `UNCOVERED_REASON_RUN_LEVEL_ONLY`. The row says why no per-mention reason can be derived from §2.
   - §6.1 :193-200: new "Reason byte forms" paragraph.
   - §6.3 :216: UNCOVERED rows carry the marker and no per-mention reason.
   - §7.3 :250: `mentionsUncovered` is a total in every row. Only the ALL row gives the split by reason, copied from the J06 counters.
   - T-1 :271: reasons are recomputed for classes 1-4 only. Class 5 must be exactly [marker].
   - T-3 :273: ALL-row UNCOVERED equals the sum of the three counters, and the split equals the counters. This is the only check of UNCOVERED reasons.
   - Edits needed so the rest of the file agrees: §6.2 :205, X7 :378, X8 :382 and :383, combined-table T-3 text :394, §7.5 :284 (the split is not recomputable from membership).
   - Option (a) is recorded as a possible later label in §12 :424. It needs J06b `overflow` plus a new per-subject output from hadoop-engineer and domain-engineer. It does not gate X-9.
2. Finding 2: FIXED in §5.3 :163, the a2 sentence. a2 field order is: label; the bound decision-policy version string verbatim (exact recorded bytes, no normalization); decimal member count; sorted mention IDs. Under a1 the version field is absent, not empty.
3. NIT 1: FIXED.
   - Several checks firing: one token `COMPONENT_CONTRADICTION(C-<n>)` per firing check, never a combined token (§6.1 :188 cell, :196).
   - `blockingChecks` is null outside a blocked component (T-1 :271, §7.5 :286). Its values are the strings `C-1`..`C-7`.
4. NIT 2: FIXED at §4.5 :107, which now says "distinct normalized".
5. Status line :7: I appended R5 and changed "OC-1 to OC-3" to "OC-1 to OC-5" to match §12. I did not add R4 (order 29 / record 28), because the order permitted appending R5 only. Line 7 therefore lists R1-R3 and R5, and R4 is a pre-existing gap there.

SWEEP TABLE (every value the policy emits or hashes)
Rows marked "Pinned; fix none" were already pinned and needed no change. Where the value comes from a §2 input, the input is named.

| Value | Byte form pinned at | Derivable from §2 inputs | Fix |
|---|---|---|---|
| `orcid:<iD>` researcher ID | StableIds:101-103 (§5.1 S-4) | J03 normalized orcid value | Pinned; fix none |
| `scr1:` researcher ID | AnchorKey, StableIds:110-116 | J03 normalized openalex-author value | Pinned; fix none |
| `scc1:` researcher ID | §5.3 :159-163 | mention IDs; bound version under a2 | Pinned: scheme `v1`, IdHash.field framing, ASCII decimal count, `scc1:`+32 lowercase hex (:161); a2 order (:163) |
| `componentDigest` | §7.5 :288 | mention IDs | Was pinned; null for singleton added (:286) |
| class tokens | §6.1 | recomputed | Was pinned; `UNCOVERED(reason)` became `UNCOVERED` (:191) |
| `reasons` tokens and list | §6.1 :193-200 | effective decisions, components, checks | Pinned: sorted distinct, empty list cases, per-check token, PAIR_CONFLICT vs DUPLICATE_DISAGREES, UNCOVERED marker |
| `blockingChecks` | §7.5 :286, T-1 :271 | checks | Pinned: `C-<n>` strings, sorted; null outside blocked |
| `acceptedDecisionIds` | §7.5 :286 | decisions | Pinned: distinct record IDs, sorted; empty list for singleton |
| `researcherId` (null rule) | §7.5 :286 | — | Was implicit; now pinned null outside MAPPED |
| mentionId, workId, source, position | §7.5 :286 | J01/J02 mentions | Pinned verbatim copy |
| `openAlexAuthorIdsMerged` | §4.5 :107, §7.5 :286 | J03 | Pinned: decimal ≥2 or null; "normalized" |
| `rulesFired`, `anchorObservationIds`, `anchorGroupId` | §7.5 :287, T-9 :279 | J03/J04 | Pinned; null outside MAPPED made explicit (:286) |
| D-3 and D-4 cited record IDs | §3 :60-61 | decisions | Pinned: distinct (repeat cited once); D-4 now cites sorted IDs |
| AuthorMention→Researcher decision: cited IDs, score | §6.3 :220 | decisions | Pinned: distinct sorted, no score |
| AuthorMention→Researcher decision `md2` ID | — | — | GAP needing a human or domain choice: open item OC-5 :423 (version field, inputDigest, endpoint order); X-9 gates it |
| review-item kind, key and fields | §4.4 :99 | decisions, checks, J03 | Pinned: kinds `COMPONENT_BLOCKED` (new; it was unnamed) and `MINTED_WITH_MERGED_OPENALEX_AUTHOR_IDS`; key (kind, componentDigest); sorted lists; per-check facts. C-7 had no fact before; it now gets namespace plus other M0 digests. No anchor values and no names |
| table counts and ratios | §7.3 :267 | membership/counters | Pinned: ASCII decimal, `n/d` unreduced, `N/A (n/0)`, unstated value `N/A` |
| `mentionsSeen` | §7.3 :244 | J05s SIDES_MENTION | Pinned: ALL-only copy, source rows N/A. SIDES_MENTION added to the §2 read list (:45); B-3 and T-4 already relied on it |
| `mentionsConflict` and `mentionsUnresolved` breakdowns | §7.3 :247-248 | membership | Pinned semantics (multi-count vs sum) |
| `mentionsUncovered` split | §7.3 :250, T-3 :273 | J06 counters | Finding 1 |
| `mappedWithWithheldPartners` | — | NOT derivable (forbidden staged rows only) | GAP needing a new input or human choice: open item OC-4 :422; marked at :251; X-9 gates it |
| histogram, maxClusterSize | §7.3 :253 | membership | Pinned: ascending, no zero entries, N/A when empty |
| component, duplicate, merge and diagnostic columns | §7.3 :254-258 | decisions, components, J03 | Pinned row placement (ALL-only vs every row) and definitions; `componentsWithSingleAssertedOrcid` defined (:258) |
| §7.2 additivity | :237 | — | Adjusted for ALL-only values |
| header values | §7.1 :233 | bound completions and counters | Pinned: verbatim copies, option IDs, decimal, own SHA-256 as 64 lowercase hex |
| resolution run completion SHA in table header | §7.1 :227 | — | Circular hash (table ↔ completion) removed: header carries the run's own RunId, label and class only |
| resolution evidence class | §7.1 :231 | bound classes | `SYNTHETIC` case stated; `REAL_SAMPLE_DERIVED` stays proposed (record 04 C.2) |
| displayName, nameVariants | S-5 :127 | J01/J02 rawName | Pinned: verbatim bytes, exact-byte comparison (still OC-2) |
| §8.2 unresolvedRate cells | :312-313 | — | `N/A` changed to `N/A (0/0)` |
| record encoding and hashed file bytes for count, membership and review records | :267, :286, :99 | — | Boundary stated: this policy pins values; the wire encoding is domain-engineer's, and the hashes are over that encoding |
| own RunId | B-5 | supplied by the executing job | No fix; never hashed into an ID (S-2) |

ASSUMPTIONS:
- The marker token name `UNCOVERED_REASON_RUN_LEVEL_ONLY` and the review kind `COMPONENT_BLOCKED` are spellings I chose under ER authority, not human choices.
- The null-versus-empty-list conventions follow the file's existing "otherwise null" pattern.
- `SIDES_MENTION` is read from the candidate run's run-outcome.json jobs counters. I observed it there in the candidate-a run (SubjectSummaryJob, 44).

RISKS:
- §8.2 and §8.1 keep prose thousands separators ("21,387"). The new §7.3 pin says counts have no separator. §8.2 already states it is not a run output, and I left those cells alone.
- OC-4 and OC-5 add two X-9 gates.
- Line 7 omits R4, as explained above.
- The new §4.4 C-7 fact and the `componentsWithSingleAssertedOrcid` definition are new semantics text that the reviewer should check.

MANUAL ACTION REQUIRED: The human decides OC-4 and OC-5, along with the existing E5-E7 and OC-1 to OC-3. The orchestrator stores this report.
BLOCKED-ON OWNER: none
BLOCKED-ON EVIDENCE: none
NEXT GATE: code-reviewer confirmation re-review (5A-CR-1f), then the human decisions and acceptance.

UNIFIED DIFF (diff -u /tmp/claude-1000/-home-namkhanh-ScholarChain/d6ab4403-e83d-4c7d-9854-0dd4121e5fc7/scratchpad/researcher-resolution-v1.pre-r5.md modules/entity-resolution/policy/researcher-resolution-v1.md):
```
