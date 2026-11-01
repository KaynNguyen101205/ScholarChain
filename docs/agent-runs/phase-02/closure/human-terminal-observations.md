# Human-reported terminal observations

These two observations were reported by the human in the ratification order
(`00-human-ratification-order.txt`). They are **not part of the captured matrix
stdout**. No terminal log of them exists here, and the orchestrator did not observe
that terminal.

| Observation | As reported |
|---|---|
| `.gitignore` hash check | SHA-256 matched `858d60ac413f1f4a15cad5972618134f1194e8e8d4d8eca7930e2ecb97ede2fb` |
| Ignored-row count | Repository `.gitignore` matched 34/34 ignored rows, and the shell explicitly asserted that the count equals 34 |

## Captured separately

`matrix-stdout.txt` is the human's captured stdout, copied byte for byte from
`/tmp/ScholarChain-phase2-human-verification.txt` and confirmed with `cmp`. The
orchestrator did not rerun the matrix.

## What the orchestrator read

Read-only inspection of that captured file, not a rerun:

- 51 rows: 51 PASS, 0 FAIL.
- `RESULT pass=51 fail=0`.
- 34 expected-ignored rows, all with `actual=IGNORED`, and all with a rule column
  naming the repository `.gitignore`.
- 17 expected-trackable rows, all with `actual=TRACKABLE`.

The current `.gitignore` also matches the hash above through the 46-file manifest check
in `human-gate.md`. That check was made by the orchestrator, separately from the human's
own hash check.

The captured file has no line for the hash check or the shell assertion, so those
remain human-reported.
