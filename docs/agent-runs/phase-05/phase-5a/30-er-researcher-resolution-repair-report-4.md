# Record 30: entity-resolution-engineer fourth repair report 5A-ER-P2-R4 (`researcher-resolution-v1`)

Stored by the orchestrator. Order `29`; review being repaired: record `28`.

**Orchestrator verification (`sha256sum`):** before `9927b730…8fa8`; after `19c1d30f8f1d84b700f74c1664b07849158a8e386df145fe47f42bd8f5a4407a`; 410 lines (edits within existing §7.4 invariant lines only). Header still DRAFT; status line :7 not updated (order said change nothing else).

## Owner's dispositions (summary of the verbatim report)

**Finding 1 (T-9 :264) — FIXED.** T-9 recomputes the first applicable S-4 rung from the members' normalized J03 values and the options in force: rung 1 if E5-B and exactly one distinct normalized `orcid`; else rung 2 if E6.1-A and exactly one distinct normalized `openalex-author`; else rung 3 if E7-A; else rung 4 (no researcher may exist). `rulesFired` must equal that rung's §7.5 pair; the ID must be that rung's ID (`orcid:`, `scr1:` via `AnchorKey`, or `scc1:` under the E7-A variant); Q's namespace comes from the recomputed rung, never from `rulesFired` or the ID prefix. Reviewer inputs written in as failure inputs (C) rung-2 ID where rung 1 applies, (D) `scc1` where rung 2 applies, (E) `scr1` with rung-1 tokens — all fail T-9, X-10 refuses. X1 (:339), X8 (:366), X8 contrast and the §2 :52 example rechecked by hand and still pass.

**Same-kind sweep (owner's own, for reviewer confirmation):**
1. T-1 (:256): each mention's class must be the first §6.1 class it meets (recomputed from effective decisions, components, firing checks and the T-9 rung); `reasons` the full reason set; `blockingChecks` lists every firing check, sorted; each researcher's members are exactly one minted component (closes partial minting, §4.4).
2. T-7 (:262): `openAlexAuthorIdsMerged` value must equal the number of distinct normalized OpenAlex author IDs from members' J03 values (§4.5); every other membership row null.
3. T-9 cross-output: `rulesFired`, `anchorObservationIds`, `anchorGroupId` must match across membership rows, ACCEPTED AuthorMention→Researcher decisions and the `researcher-v2` row.
4. T-10 (:265): reverse direction added — every MAPPED mention carries its membership `researcherId` in its `authorship-v1` line and in exactly one ACCEPTED AuthorMention→Researcher decision.

Checked, unchanged: T-2 (follows from T-1), T-3 (counters give no per-mention reason, §8.3), T-4, T-5 (with X-3, X-4), T-6, T-8.

**Assumptions:** rung 1 needs exactly one distinct normalized ORCID (C-4 blocks two or more); under E6.2-B a component with ≥2 OpenAlex IDs does not get rung 2. **Risks:** T-1 now requires full per-mention recomputation post-run (heavier X-10); the sweep additions need reviewer confirmation of scope.
**Commands (owner):** sha256sum, wc -l, grep -n, git status --short -- modules/ tests/, git diff --stat. No tests (Markdown only). Metrics N/A.

STATUS: COMPLETE. NEXT GATE: code-reviewer confirmation 5A-CR-1e, then human acceptance.
