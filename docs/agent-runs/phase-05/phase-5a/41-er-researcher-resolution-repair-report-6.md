# Record 41: entity-resolution-engineer sixth repair report 5A-ER-P2-R6 (`researcher-resolution-v1`)

Stored by the orchestrator. Order `37`; review being repaired: record `36` §2 (5A-CR-1f).

**Orchestrator verification:** pre-edit scratchpad copy sha256 `a5a0a490…eea9` (= reviewed version); after `b1199d4aa193a15abd95193f66522da0f2700bccd0f4023cebd31fbab758629d`, 429 lines. The orchestrator regenerated `diff -u` into `41-researcher-resolution-r6.diff` (sha256 `f0353dc1…de19`): 3 hunks, lines 7, 98, 99 and 233 only. DRAFT; options unchanged; X-9 unchanged.

## Owner's dispositions (summary of the verbatim report)

1. **Finding 1 (C-7 fact, :99) — FIXED as the reviewer proposed:** one entry per anchor namespace in force through which C-7 fires, sorted by namespace under `UnsignedUtf8`; each holds the namespace and the distinct `componentDigest` values of every other M0 component sharing a normalized value of it, sorted; never repeats a namespace or digest, never splits per value, never merges namespaces. "Failure inputs closed (C-7)" added: (A) K1 [(`openalex-author`, [K3]), (`orcid`, [K2])], K2 [(`orcid`, [K1])], K3 [(`openalex-author`, [K1])] (K3 made two members, since singletons are never in M0); (B) K1 (`openalex-author`, {K2, K3, K4}), K4 {K1, K2, K3}, K2 {K1, K4}, K3 {K1, K4}.
2. **NIT 1 — FIXED:** "respectively" for C-1/C-2; also applied to C-4/C-5 (same ambiguity; disclosed as slightly beyond the NIT).
3. **NIT 2 — FIXED:** :98 summary aligned with :99, including the C-7 per-namespace digests.
4. **NIT 3 — FIXED:** `E7-A`/`E7-B` one value; the variant a separate value `a1`/`a2` under E7-A and `N/A` under E7-B.
5. **NIT 4 — FIXED:** status line :7 lists R4 and R6.
6. **Review-item sweep:** `COMPONENT_BLOCKED` fired checks now "`C-1` to `C-7` (exactly those strings), distinct and sorted under `UnsignedUtf8`, which for these strings is numeric order"; C-3, C-4/C-5, C-6 already pinned; `MINTED_WITH_MERGED_OPENALEX_AUTHOR_IDS` covered by the general rule.

**Residual risks the owner left unchanged (outside the defect class):** the byte form of a single C-3 position value (e.g. decimal, no leading zero) is unstated; whether a `MINTED_WITH_MERGED_OPENALEX_AUTHOR_IDS` item carries an empty fired-checks list or no field.
**Commands (owner):** sha256sum, wc -l, cp, git status --short, ls/head/grep on records 28-29, four exact-string Edits, diff -u, grep -c. No sbt (policy text; test-engineer running in parallel; record 36 §1 gate not green). Metrics N/A.

STATUS: COMPLETE. NEXT GATE: code-reviewer 5A-CR-1g limited to the diff.
