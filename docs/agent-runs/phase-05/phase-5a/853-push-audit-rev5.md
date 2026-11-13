# Record 853: pre-push audit rev 5, answering review 852 Part A (human order record 805 item 4)

This is an orchestrator tool under SD-14. Its tools and outputs are kept in `docs/agent-runs/phase-05/phase-5a/pool/`, which is never staged. This record gives paths, categories, counts and digests only, with no values and no line text.

## Tool, controls and outputs

| Item | SHA-256 |
|---|---|
| `pool/push_audit.py` rev 5 | `2359e2f4e1d259187270b147ba627c6d32ab2ca5fcfd4ced6e1e6052f610721e` |
| `pool/push_audit_controls.py` rev 5 | `bb46fb3f6d47f441b3810793c5330d43188ce14bcbcafce0138482ccd5bed558` |
| `pool/push-audit-controls-9.out.json` (controls run) | `25a4af63a710daef5cf5ec2ec5ed1c84f6d6c665fb9c4e99876450d12a72328d` |
| `pool/push-audit-dispositions.json` (63 line dispositions, 0 blob dispositions) | `fe0c5050442ec7def8c736b8e536081725f2561e0c11d8d96434524c5ddf5346` |
| `pool/push-audit-r5.json` (the audit on HEAD `37eb4e5` against `origin/main` `234cc8c`) | `3c245cae5d0b54618ff81eb5cba31403dd75835b4fbaef3299bbe34c82b64f73` |

Rev 4 is archived as `pool/superseded/push_audit.r4.py` (`cd088627…`), and its controls as `push_audit_controls.r4.py` (`38216c62…`).

## Changes in rev 5

| Finding | Rev 5 change |
|---|---|
| A-1 | A secret name now matches if it is any `[A-Za-z0-9._-]` name ending in password, passwd, pwd, secret, key or token. This covers camelCase and concatenated names such as `apiKey`, `apikey`, `clientSecret` and `_authToken`. |
| A-2 | The value class is a deny-list again, as in rev 3: `[^\s"'<>{}$,;` + backtick + `]{12,}`. It keeps `/` and `+`, and admits special characters. |
| A-3 | A protected value, or an `mc1:`/`mnt1:` shape, in a path name blocks as PROTECTED_VALUE. This covers both blob paths and names added by outgoing commits, and the hit is never clearable. Such a path is listed only as `<path withheld: … sha256:…>`, so the output never holds the value. |
| A-4 | Tokens are also matched directly after a `\n`, `\r` or `\t` escape. |
| A-5 | Text in UTF-16 or UTF-32 that starts with a byte-order mark is decoded and scanned. A blob disposition clears NON_TEXT only. Any other NON_TEXT blob is unscanned, so a blob disposition for it is the human's decision. |
| A-6 | Compound counts are read in any case (`150-Pair`), and both ends of a numeric range are read (`150-200`, `200-150`). |
| A-7 | A value starting with `/` or `~` is no longer exempt; only a value ending in a file extension is. New credential file names: `.envrc`, `.npmrc`, `.pypirc`, `.terraformrc` and `.docker/config.json`. |
| A-8 | New controls cover: the outer boundaries (an UPPER label beyond 400 bytes, a note beyond 400 bytes, a JSON `label` beyond 1000 bytes), a short row on its own, the EC, DSA, ENCRYPTED and plain private-key headers, the `gho`, `ghu`, `ghs`, `ghr`, `github_pat`, plain `sk-` and `xoxp` tokens, the `__main__` wrapper (a missing argument exits 3), and the output guard run with path withholding disabled (exit 3, nothing written). |

## Corrections to record 821 (review 852 A-8)

- CREDENTIAL_FILE had 18 planted names plus 2 scope names, not "19 names".
- The "89 positive" figure included 4 informational cases and 2 cases with an empty expected set (dispositions).

## Evidence for A-9

Both lines dispositioned as PROTECTED_VALUE "already upstream" are on `origin/main` (`234cc8c`):

- `datasets/schemas/openalex.md`: line 57 on `origin/main` hashes to `9bee37cf…` (the disposition SHA).
- `modules/core/src/main/scala/scholarchain/domain/OpenAlexEntityId.scala`: line 11 on `origin/main` hashes to `cd11b9c2…`.

The `docs/agents.md` disposition reason should also name the table context. The disposition itself stands.

## Controls: `push_audit_controls.py audit-controls-9`

The run exited 0 with `allControlsHold: true`. There are 125 positive path checks, which include the 3 withheld-name cases and the scope cases, and 15 negatives. The orchestrator checked that the output holds 0 protected values.

| Case | Decision | Exit |
|---|---|---|
| Clean history | CLEAR | 0 |
| Planted history | BLOCK_PUSH | 4 |

In the planted run:

- Every path received its exact expected category set.
- The withheld names carried PROTECTED_VALUE only, and no raw path appeared.
- The applied dispositions were exact. On a UTF-16 blob, a blob disposition cleared NON_TEXT but PROTECTED_VALUE still blocked.
- Commit messages produced PROTECTED_VALUE 1, PER_PAIR_LABEL at least 1, and CREDENTIAL 1.
- The malformed-dispositions case, the guard case and the `__main__` wrapper each exited 3 with nothing written.

## Audit: BLOCK_PUSH (exit 4), the same single blocker as rev 4

The audit scope was 24 commits, 1,415 blobs, 1,236 added names and 916 protected values.

The rev 5 detectors raised 40 more CREDENTIAL lines than rev 4 (63 hit lines in total). The orchestrator triaged them by name and by a redacted value shape:

| Count | False-positive kind |
|---|---|
| 4 | `stubCacheKey` and `liveCacheKey` synthetic SHA-256 digests in test vectors |
| 1 | synthetic golden `token` members holding rule-condition token names |
| 29 | rows of the synthetic contract vectors (`token` condition names; `fileKey` digests and paths) |
| 3 | test or diff variables named `key` holding synthetic OpenAlex work URLs, one line each in `test_openalex_venue_year.py`, `test_venue_year_batches_independent.py` and the stored diff of record 139 |
| 2 | Scala test expressions (`token`, `noKey`) |
| 1 | the `cacheKey` SHA-256 formula in the prompt text |

Each of these 40 lines got a CREDENTIAL disposition with its reason. The dispositions now total 63. They appear as 9,707 applied entries, because the same line occurs at many line numbers across the contract-vector versions, and every entry is listed.

| Category | Raw hits (paths) |
|---|---|
| CREDENTIAL | 16 |
| PROTECTED_VALUE | 3 |
| REVIEW_COUNT_FINAL | 3 |
| Each other category | 0 |

Commit messages had no findings. No path name holds a protected value.

**Blocking: one path.** `datasets/sampling-policy/openalex-venue-year-v1.json` blocks for PROTECTED_VALUE. It is the new file of local commit `c31f9bc`, holding held-out work references in exclusion entries. It is left uncleared, and the decision is the human's (record 821).

The audit is rerun on the final HEAD after this order's commits.
