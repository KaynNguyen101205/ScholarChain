# Record 861: pre-push audit rev 6, answering review 857 (human order record 805 item 4)

This is an orchestrator tool under SD-14. Its tools and outputs live in `docs/agent-runs/phase-05/phase-5a/pool/`, which is never staged. This record gives paths, categories, counts and digests only. It holds no value and no line text.

| Item | SHA-256 |
|---|---|
| `pool/push_audit.py` rev 6 | `d1b628eef1ffb22bf0e2ab56703080ae3091955b6e1350f41485279a6c8c0073` |
| `pool/push_audit_controls.py` rev 6 | `c0882b365589535dbe31c2d852a08aa0de8eb10c0bfa6657f9ed0b7c1892871e` |
| `pool/push-audit-controls-10.out.json` | `93f617d5f58b290ab828ea93f6df4e47811343adb83b631ba8b4ef8741b31354` |
| `pool/push-audit-dispositions.json` (63 line dispositions; F-4 reasons corrected) | `6b0571d4bce9f8c61fc39f44db9558af6ebc1eb137f9ff68fc4784c4c5db07ef` |

Rev 5 is archived as `pool/superseded/push_audit.r5.py` (`2359e2f4…`) and `push_audit_controls.r5.py` (`bb46fb3f…`).

## Changes

| Finding | Rev 6 |
|---|---|
| F-1 | A value is flagged if either of two readings passes the letter, digit, placeholder and path tests: the full deny-list reading, or its rev-4 allow-list prefix `[A-Za-z0-9/+=_.-]{12,}`. Text after `&` can therefore no longer exempt a secret. |
| F-3 | Every NON_TEXT blob is now scanned. A BOM text is decoded. A gzip, bz2, xz or zlib stream is decompressed up to 64 MiB, and the raw bytes are scanned as well. Anything else is scanned raw. A blob disposition clears NON_TEXT only and never waives a content check. |
| F-7 | Assignments now match escaped-quote JSON names (`\"password\":\"…\"`), `:=`, and typed declarations (`name: Type = value`). A number after a word hyphen (`top-150`) is read. |
| F-2 | **New controls:** a `\r` escape; the two F-1 inputs; the three F-7 forms; a UTF-32LE blob with a planted label; a gzip blob with a planted label; a Latin-1 blob with a planted label under a blob disposition, which still blocks on PROTECTED_VALUE and PER_PAIR_LABEL; a final document whose name holds a value, shown withheld as a `reviewStatementLinesFinal` key; and a dispositioned line under a withheld path, shown withheld in `dispositionsApplied`. **Guard control:** it now blinds only the scanner pattern and leaves `ANY_ID` untouched. Its path holds an OpenAlex value. Result: exit 3, nothing written. |
| F-4 | The six disposition reasons are corrected: three now say OpenAlex source (venue) URLs, and the others correct `ResolutionRunSpec`, `CandidateBlockingV2Spec` and `docs/agents.md` (table context). |
| F-6 | The 63 dispositions are 51 CREDENTIAL lines, 10 REVIEW_COUNT_FINAL lines and 2 PROTECTED_VALUE lines. |

## F-5: the A-9 evidence, as a command transcript

```text
$ git show 234cc8c:datasets/schemas/openalex.md | sed -n '57p' | tr -d '\n' | sha256sum
9bee37cfdf15dd4a0b123f00b46e9e832d755680340b75a55e7126ca7856fcdf  -
$ git show 234cc8c:modules/core/src/main/scala/scholarchain/domain/OpenAlexEntityId.scala | sed -n '11p' | tr -d '\n' | sha256sum
cd11b9c24a13a88664f473fd372a297c39053c12f60df1de2fb8df7fa8b60ae6  -
```

Each output equals the `lineSha256` of the matching disposition. `234cc8c` is `origin/main`.

## Controls: `push_audit_controls.py audit-controls-10`

Exit 0, `allControlsHold: true`. 137 positive path checks and 15 negatives. The orchestrator checked that the output holds 0 protected values.

| Case | Result |
|---|---|
| Clean history | CLEAR, exit 0 |
| Planted history | BLOCK_PUSH, exit 4, all paths exact, dispositions exact |
| Malformed dispositions | exit 3, nothing written |
| Guard | exit 3, nothing written |
| `__main__` wrapper | exit 3 |
| Schema | v6 |

The audit itself is rerun on the final HEAD after this order's commits.
