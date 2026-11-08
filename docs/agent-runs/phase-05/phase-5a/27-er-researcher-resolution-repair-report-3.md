# Record 27: entity-resolution-engineer third repair report 5A-ER-P2-R3 (`researcher-resolution-v1`)

Stored by the orchestrator. Order `24`; review being repaired: record `23`.

**Orchestrator verification (`sha256sum`):** before `898da67a…201c` (410 lines); after `9927b7305ae9447ccea46da3239682a3e7c28a607126d799a7cee0d16a1c8fa8` (410 lines; edits within existing lines, so record 23 line cites still point to the same sites). Header still "DRAFT. Not effective."

## Owner's dispositions (summary of the verbatim report)

1. **(LOW) T-9 completeness — FIXED, §7.4 T-9 :264.** For rungs 1 and 2, Q = every bound-J03 observation whose subject is a member, whose namespace is the rung's and whose normalized value is the anchor value; Q non-empty; `anchorObservationIds` = Q sorted under `UnsignedUtf8`, no duplicate; `anchorGroupId` non-null exactly when the bound J04 has a family-`G` group for that namespace and value, and then equals its ID; rung 3: empty list, null group; every member row of one researcher carries the same three fields. Inputs A (X8 with null group though the group exists) and B (E5-B {d1, o1} both ORCID-X, only d1 listed) now fail T-9, so X-10 refuses.
2. **(INFO) §9 row 9 — FIXED, :319.** Lists `rulesFired`, `anchorObservationIds` and nullable `anchorGroupId` as separate `match-decision-v2` fields; `anchorGroupId` not folded into `exactGroupIds`.
3. **(INFO) `rulesFired` wire form — FIXED, §7.5 :271.** Exactly two tokens, rung first, basis second: rung 1 [`researcher-resolution-v1/S-4.1`, `EXTERNAL_IDENTIFIER`]; rung 2 [`researcher-resolution-v1/S-4.2`, `SOURCE_AUTHOR_KEY`]; rung 3 [`researcher-resolution-v1/S-4.3`, `RESOLVED_CLUSTER`]. Cites Validation.scala:141-143; tokens pass `Text.isToken` (`MaxTokenLength` 512, Validation.scala:31).
4. **(INFO) diagnostic column — FIXED (preferred option), §7.3 :246.** `openAlexAuthorIdsSplitAcrossResearchers` always emitted under E6.1-B (ALL row) as a fixed rule, 0 when none minted; omitted under E6.1-A (0 by construction). "optional" removed in X8 :368. No §12 item added.

Other edit disclosed: status line :7 records this repair. E5, E6, E7 remain options; OC-1 to OC-3 open; X-9 unchanged.

**Assumptions:** rung-token spelling `researcher-resolution-v1/S-4.<n>` is the owner's choice within this label. **Risks:** T-9 requires reading the J04 family-`G` lookup (already permitted by §2 as citation only).
**Commands (owner):** sha256sum, wc -l, git status --porcelain, grep/sed of Validation.scala and GraphRecords.scala, tail/od. No tests (policy text only). Metrics N/A.

STATUS: COMPLETE. NEXT GATE: code-reviewer confirmation 5A-CR-1d, then human acceptance.
