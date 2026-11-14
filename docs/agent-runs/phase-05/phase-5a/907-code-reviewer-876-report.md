# Record 907: code-reviewer 5A-REVIEW-876-E (order 906): REQUEST_CHANGES for parts A–D; APPROVE for part E

The orchestrator stored this report in condensed form. The reviewer had no shell. It opened no forbidden file and copied no identifier.

## What the reviewer confirmed

- **Keyed construction.** HMAC-SHA256 with a 32-byte key. The key is held only in a private input outside the repository, readable by its owner only. Git receives only the fingerprint and the hash of the private file.
- **Byte-exact substitution.** Each value appears exactly once as a JSON token. Only the pointers are edited. The round trip restores the original bytes.
- **Methods.** The equivalence and enumeration methods are sound for what they claim.
- **No leakage.** No raw value and no key reaches stdout, stderr or any tracked file.
- **History tools.** `history_substitution.py` rewrite and verify are correct for a linear history.
- **Commit map.** The map agrees with the README, D07 §13.1 and the test constants.
- **`.gitignore`.** The new rule is anchored and narrow.

## Findings

| ID | Severity | Finding | Owner |
|---|---|---|---|
| A-1 | MEDIUM | **The attestation vouches for itself.** Nothing pins the sanitized bytes. Edit the policy, for example its `exclusions.rule`, then set the attestation's `sanitizedSha256` to match: the validator gives only an INFO note, the capture gate passes, and ProductionUnchanged passes. Fix: accept only a pinned sanitized SHA-256 (`a2e0a470…`) or a pinned attestation SHA-256 (`0a26917c…`), and add a negative test. | dataset-engineer |
| A-2 | LOW | No decision is recorded that lifts order 877's ban on editing the pinned consumers. | orchestrator (record 909) |
| A-3 | LOW | The single unexplained failure in record 901 differs by 2 lines, the same as the two b1/b2 policy pins. It may depend on test order rather than being flaky. Investigate. | dataset-engineer |
| A-4 | INFO | Key custody is undocumented: a single private file, no backup record. Applying the rule downstream now needs the key or a re-derivation. | human decision; dataset-engineer to document |
| B-1 | MEDIUM | ProductionUnchanged inherits A-1. Fix: pin `SANITIZED_POLICY_SHA256 = a2e0a470…`. | test-engineer |
| B-2 | LOW | The b2-package header overstates what the validator diff check covers. Only removed lines are checked; added lines are bounded only by the SHA pin. | test-engineer |
| C-1 | MEDIUM | **README limitation 1 is false.** The original bytes are recoverable without the key. Apply the tracked `pairs_derived_from` rule to the tracked samples, try at most 5! = 120 pair orders, and confirm each candidate against the published `originalSha256` or `originalGitBlob`. The keyed digests give no confidentiality while the tracked inputs and the derivation text remain. | orchestrator |
| C-2 | MEDIUM | **Limitations are incomplete.** Intermediate sanitized commits carry tests that run `git show` on original commit IDs, and tracked records contain `git show <original-sha>` replay commands. Both fail in a clone that has only the sanitized branch. Order 876 item 2 requires stating this. | orchestrator |
| C-3 | LOW | The documented verify command uses the moving base `origin/main`. Use the fixed base `234cc8c…`. | orchestrator (README); documentation-engineer (D07) |
| C-4 | LOW | `verify` writes tree objects with `git mktree --missing`, and those trees reference an absent blob. Document this. | orchestrator |
| C-5 | INFO | `rewrite` does not check which blob it replaces. `verify` catches any difference. | — |
| D-1 | MEDIUM | D07:590 repeats the C-1 claim. D07:595 and threat-model:167 understate the exposure: the exact values and the original bytes are recoverable and confirmable. | documentation-engineer |
| D-2 | LOW | Final-report §8.8 omits the open re-derivability item. | documentation-engineer |

## Part D checks with no finding

- No push is claimed.
- No acceptance is claimed.
- PC-11 is stated as unconfirmed.
- The 176/24 counts are intact.
- Record 900 is described accurately.
