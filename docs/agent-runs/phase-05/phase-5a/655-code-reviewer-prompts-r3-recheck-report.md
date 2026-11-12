# Record 655: code-reviewer 5A-CR-PROMPTS-2: APPROVE (order 652)

Stored by the orchestrator.

## Review 646 findings 1–7: all CLOSED

1. **No LA hash in the pinned prompt bytes.** The only hex tokens left are the retired prompt pins. The checker enforces this and checks `policySha256` / `policyStatus` in `prompt-pin.json` against LA.
2. **End-marker claim** is limited to LF- and CR-delimited lines and is accurate. The gap is stated as a live-authorization BLOCKER in `prompt.md`, the README and `prompt-pin.json`. The checker cannot pass vacuously (it requires exactly U+0085, U+2028 and U+2029, render cases for all three, and one OPEN blocker).
3. **TASK** equals LA:82. Rules 1–8 match the bytes ER consulted on (record 639). Residual: the v3 TASK and SECURITY sentences had no separate ER consult; the text is now LA's own wording.
4. **G3** is scoped to outputs that pass V1–V3.
5. **Checker.** A closed pattern table with an exact ECMA reading; unsupported forms are refused. Probes cannot pass vacuously (4 of 11 differ from Python `re.search`).
6. **G3 on raw cases.** Applied to all 14 raw cases that pass checks 1–3; the hand-checked `boundSchema` values are correct.
7. **Schema identity.** Pinned exactly; equality with the record 585 bytes cannot be proven (the recorded limitation).

The v3 label and the retired v1/v2 entries are consistent with LA §4.

## N1, LOW (owner rag-engineer; not blocking)

- README:28 says LA's acceptance edit changes only `prompt-pin.json` and the README.
- In fact the checker also requires the current LA hash in both schemas' `$comment`, so acceptance needs those comments updated too (comment-only bytes; no new prompt label).
- `expected.json:4` also holds the DRAFT hash; the checker does not read it, so it will go stale silently.

**Orchestrator routing.** Fold this into the post-acceptance step. After LA is accepted, rag-engineer:
- updates `prompt-pin.json` (`policySha256` = LA_accepted, status ACCEPTED);
- updates both schema `$comment` hashes and `expected.json:4`;
- corrects README:28;
- re-runs the checker.

The prompt bytes (d83c7721…) are unaffected.

**Advisory:** fail when the G3 raw-case count is 0. Optional.
