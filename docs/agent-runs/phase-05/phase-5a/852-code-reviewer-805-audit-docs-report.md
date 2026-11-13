# Record 852: code-reviewer 5A-REVIEW-805-H (order 851): Part A REQUEST_CHANGES (audit rev 4), Part B REQUEST_CHANGES (docs, all LOW)

The orchestrator stored this report and condensed it here; the findings keep their substance. The reviewer had no shell. It opened only the permitted pool/ files (`push_audit.py`, `push_audit_controls.py`, `push_audit_hitlines.py`, `push-audit-dispositions.json`, `push-audit-r4.json`, `superseded/push_audit.r3.py`). It did not open `l3_content_scan.py`, membership files, control repositories, the venue-year policy file, or any return or gold path. It copied no identifier.

## Part A: push audit rev 4

### Verified

- **A2, A4, A6 and A7 are resolved** in the code.
- **The disposition logic is sound.** A disposition clears only the categories it names, only for the same path and the same line SHA-256. Path categories cannot be cleared, and a malformed dispositions file stops the audit.
- **There are 23 dispositions, all justified.** The reviewer spot-checked the five false-positive source lines. It also checked the D07 and final-report count rows by arithmetic against the published counts. The remaining blocker is correctly left uncleared.

### Findings

| ID | Severity | Finding |
|---|---|---|
| A-1 | MEDIUM | **New false negative versus rev 3.** ASSIGN now needs a `._-` separator before the suffix, so camelCase and concatenated names no longer match. Examples: `apiKey`, `apikey`, `clientSecret`, and an `.npmrc` `_authToken`. Rev 3 listed these. |
| A-2 | MEDIUM | **New false negative versus rev 3.** The value class is now an allow-list, so a value with `! @ # % ^ & * ( ) ? ~` in its first 12 characters is missed. Example: a generated password. |
| A-3 | MEDIUM | **Gap in the fail-closed design.** Path names (blob paths and added names) are never checked against the 916 protected values. A file named after a protected ID, with clean content, gives CLEAR. The guard control passes only because its file also holds a token. |
| A-4 | LOW | The late lookbehind rejects a token that follows a `\n` or `\t` escape in JSON or a log. |
| A-5 | LOW | A NON_TEXT blob skips every content check, so a blob disposition (for example on a UTF-16 CSV) would also waive the protected-value and credential scans. There are no blob dispositions today. |
| A-6 | LOW | INT_TOKEN reads only lower-case compounds: `150-Pair` and `150-PAIR` are missed. A range such as `140-150` drops both numbers. |
| A-7 | LOW | PATHLIKE drops a secret value that starts with `/` (about 1 in 64 AWS secret keys). SECRET_FILE misses `.envrc`, `.npmrc`, `.pypirc`, `.terraformrc` and `.docker/config.json`. |
| A-8 | LOW | **Missing controls:** the outer boundaries at 400 and 1000 bytes; a short row on its own; the EC, DSA and ENCRYPTED key headers; `gho`, `ghu`, `ghs`, `ghr`, `github_pat`, plain `sk-` and `xoxp`; and the BaseException path to exit 3 under `__main__`. **Record 821 count errors:** CREDENTIAL_FILE is 18 planted plus 2 scope names, not "19 names". The "89 positive" includes 4 informational cases and 2 empty-set disposition cases. |
| A-9 | INFO | The trigger for the `docs/agents.md` disposition is the table context, not the word "human-issued"; the disposition is still justified. The reviewer asks for line-SHA evidence that the two lines dispositioned as "already upstream" are on `origin/main`. |

## Part B: documentation (records 839 and 848)

### Verified

- The claims trace to their cited records.
- "716" becomes 916 everywhere it should.
- The attribution sentence is exact at D07:137 and final-report:56.
- The 176/24 counts are consistent.
- No identifiers were found.

### Findings (all LOW or INFO)

| ID | Severity | Finding |
|---|---|---|
| B-1 | LOW | "Consult pending" is now wrong after record 846, at D07:57, D07:611, threat model:74 and final-report:123. |
| B-2 | LOW | "Threat tests await the check" is now wrong after record 843, at D07:293, D07:607, threat model:11 and final-report:118. |
| B-3 | LOW | Threat model:127 says every protected value blocks wherever it occurs. That is false for path names (A-3). |
| B-4 | LOW | Threat model:171 says dispositions are keyed by path, line and SHA. They are keyed by path and line SHA only. |
| B-5 | INFO | D07:560 omits record 808 among the records that stated "716". The D07 §1.1 repository-URL row omits the dblp-real and export-100 zeros. |

**Expected new audit hits** at D07:44 and D07:52: "Reviewed…" followed by record numbers in a list. The fix is to reword those lines or add dispositions.

## Dispositions

- **Orchestrator:** writes audit rev 5 for A-1 to A-8, records the A-9 evidence, reruns the controls and the audit, and stores record 853. Then the code-reviewer re-reviews.
- **documentation-engineer:** does the final refresh for B-1 to B-5 after the final full check.
- **Human:** still decides on the blocking venue-year blob.
