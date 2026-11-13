# Record 857: code-reviewer 5A-REVIEW-805-I (order 856): REQUEST_CHANGES on pre-push audit rev 5

Stored by the orchestrator, condensed. The findings are kept in substance. The reviewer had no shell and opened only the permitted pool/ files. It copied no identifier.

## Verified

**Supplied outputs match record 853.**
- The controls output has `allControlsHold` true, 125 positives, 15 negatives, and every exit code as expected.
- The audit output shows the same tool SHA, 63 dispositions, 9,707 applied entries, and one blocking path.

**Rev 4 → rev 5 diff.**
- **A-1:** resolved. The name class is a superset of rev 4's.
- **A-2:** resolved for `! @ # % ^ & * ( ) ? ~`.
- **A-3:** resolved. PROTECTED_VALUE on a path name is never clearable. `shown()` is applied to every output field that carries a path, and the guard is unchanged.
- **A-4:** resolved. The new token rule is a superset of rev 4's.
- **A-5:** BOM-marked text is decoded and scanned.
- **A-6:** resolved. The exclusions are a subset of rev 4's.
- **A-7:** resolved.
- **A-8:** controls present.

**Dispositions.** The 40 added dispositions are justified; all were spot-checked, and none is a secret. The `origin/main` ref equals `234cc8c`.

## Findings

| ID | Severity | Finding |
|---|---|---|
| F-1 | MEDIUM | **New false negative versus rev 4.** The greedy deny-list value now runs past `&`, so text after the secret can trigger the placeholder or path exemption. Examples: `…?api_key=<secret>&mailto=you@example.org` and `token=<secret>&out=result.json`. Rev 4 flagged both; rev 5 misses both. Fix: flag a value if either the allow-list prefix or the full value passes. |
| F-2 | LOW | **Control gaps:** no `\r` escape, no UTF-32 planted content, no withheld path inside `dispositionsApplied` or `reviewStatementLinesFinal`, and no F-1 case. The guard control replaced `ANY_ID` globally, so it also disabled the guard's own identifier check. |
| F-3 | LOW | A NON_TEXT blob without a BOM (a NUL byte, Latin-1 text, a stream) skips every content check. A blob disposition would therefore silently waive them. Fix: scan the raw or decompressed bytes. |
| F-4 | INFO | Four disposition reasons misdescribe their line, though each is still not a secret. The `key` values are OpenAlex **source** URLs. `ResolutionRunSpec` is a label string mapped by `->`. `CandidateBlockingV2Spec` is a function call. The `docs/agents.md` reason should name the table context. |
| F-5 | LOW | The A-9 evidence is not reproducible as recorded. The exact command and its output should be recorded. |
| F-6 | INFO | Wording: "63 hit lines" is the disposition total across categories. There are 51 dispositioned CREDENTIAL lines. |
| F-7 | LOW | Pre-existing gaps, not regressions: typed declarations (`val apiKey: String = …`), escaped-quote JSON (`{\"password\":…}`), `:=`, and numbers after a word hyphen (`top-150`). |

The decision stays BLOCK_PUSH because of the venue-year blob, which is the human's to decide.
