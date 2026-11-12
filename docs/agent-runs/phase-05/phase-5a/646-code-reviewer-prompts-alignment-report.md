# Record 646: code-reviewer 5A-CR-PROMPTS: REQUEST_CHANGES (order 633)

Stored by the orchestrator. Read-only review; the reviewer has no Bash.

## Correct

- **Output schema plus echo `const`:** equivalent to LA checks 4–9 on parsed values.
- **Check 10:** documented as validator-only.
- **Request schema:** matches LA §2.1.
- **expected.json:** all 37 output codes and every check-10 case (a)–(d) were re-graded by hand and are correct; the raw cases follow LA, including the 4,096/4,097 boundary.
- **prompt.md:** schema-only output, abstention, no new identifiers, record text treated as data, no examples.
- **Rename to v2:** consistent with LA §4.
- **Checker:** not vacuous, apart from findings 5 and 6.
- **Content:** SYN content only.

## Findings (owner rag-engineer unless noted)

1. **MEDIUM.** prompt.md:9 embeds the DRAFT LA hash 8cb4affa…, and the checker requires it. LA's acceptance edit changes LA's hash, which would force new prompt bytes and a new label. Fix: name the policy by label only in the pinned bytes, and keep the hash and status in the unpinned `prompt-pin.json`.
2. **MEDIUM (security claim).** "Record text cannot forge the end-marker line" (prompt.md:20, 29; README R7) holds only for LF breaks. JCS and `json.dumps` leave U+2028, U+2029 and U+0085 raw, and the forgery test splits on `\n` only. Fix: make the claim accurate, or add a renderer rule, and add a SYN case. This is the same issue as ER consult A2 (record 639).
3. **LOW.** The TASK paragraph (prompt.md:26) omits "in the same version". Align it with LA §2.4 and include TASK in the ER consult.
4. **LOW.** The G3 equivalence claim (README:61) holds only for outputs that pass V1–V3. Qualify it.
5. **LOW.** The checker's `pattern` uses Python `re.search`, where `$` matches before a final `\n` and `\s` differs from ECMA; `additionalProperties` is enforced only when literally `false`. Use `fullmatch` / `\Z`, or reject unsupported forms.
6. **LOW.** G3 is checked only on the file fixtures, not on parseable raw cases. Extend it to those.
7. **LOW (evidence).** The unchanged-schema claim rests on the owner's annotation-stripped hashes. The checker's ANNOTATIONS set also strips `title`, `$id` and `$schema`, which LA's edit rule does not allow to change.
   - **Orchestrator response:** the record 585-era schema bytes (9cd782d5…, dc0ced5d…) were untracked and were overwritten in place. No copy was kept, so a byte diff is **not possible**. The limitation is recorded.
   - **Mitigation:** the rag revision (order 647) reports the current values of `title`, `$id` and `$schema` explicitly, and the review checks them against LA §2. The orchestrator now snapshots policy and prompt bytes before revisions.

## Orchestrator decision on finding 2 and A2

- No live adjudication is authorized, and LA is final.
- So: make the prompt's claim accurate (LF/CR-delimited lines only), add a SYN fixture that documents the U+2028/U+2029/U+0085 case, and record it as a **blocker for any future live authorization**.
- A successor LA label then fixes the rendering rule.
- This avoids reopening the final LA bytes.

**Next:** rag revision (order 647). Because the bytes change, the label becomes v3; the runner's prompt pin follows after that.
