# Record 814: code-reviewer 5A-REVIEW-AUDIT (order 811): REQUEST_CHANGES on push-audit rev 1

Stored by the orchestrator. The report is condensed here, with the findings verbatim in substance. The reviewer read the tools, the outputs (paths and counts only), `.gitignore` and the final-claim documents. It opened no forbidden path.

## Findings

| ID | Severity | Finding |
|---|---|---|
| F1 | HIGH | Label and note detection keyed on candidate IDs only. A row such as `<mention>,<mention>,SAME`, or a JSON object with work IDs and a `label`, would be CLEAR. |
| F2 | MEDIUM | `pool/` paths were not blocking, and a bare list of protected candidate IDs was only informational. `pool/` is not ignored by `.gitignore`. |
| F3 | MEDIUM | The secret-assignment detector missed JSON-quoted keys, YAML or unquoted values and `.properties` forms. The placeholder test was applied to whole commit messages. |
| F4 | MEDIUM | The credential file-name check covered `.env*` only. It missed `*.env`, `*.tfstate`, `*.tfvars`, key and keystore files, SSH keys, credentials files, `.netrc`, `.git-credentials` and `.aws/`, and PGP blocks. |
| F5 | MEDIUM | Archives, compressed content and UTF-16 content were not inspected or listed. |
| F6 | MEDIUM | The controls covered one sub-detector per category and no scope case: add-then-remove, merge, type change. |
| F7 | MEDIUM | The review-count pattern missed phrasings that the final documents use, and its allowlist ignored context. |
| F8 | LOW | Label and note tokens were narrow. |
| F9 | LOW | Scope: `diff-tree` misses merge-resolution content and type changes; refs other than HEAD are out of scope. |
| F10 | LOW | Commit messages got a narrower check than blobs. |
| F11 | LOW | The output guard could miss protected values glued to word characters inside paths. |
| F12 | LOW | Git failures exited 1 with a traceback, not exit 3. |
| F13 | LOW | "716 values" is wrong: 200 + 242 + 237 + 64 + 173 = **916**. The same error is in records 751, 753 and 766. Units were mixed. |
| F14 | LOW | The controls claimed "nowhere else" but checked only non-planted paths. |

**Risk the reviewer stated:** run 1's CLEAR did not cover the F1, F2, F4 and F5 cases. The orchestrator's disposition is record 815.
