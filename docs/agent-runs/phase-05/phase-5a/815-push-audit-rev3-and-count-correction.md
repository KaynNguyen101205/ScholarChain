# Record 815: push-audit revision 3, triage, and a count correction (human order 805 item 4; review 814)

## Correction of a count stated in records 751, 753, 766 and 808 (review 814 F13)

Those records say the protected-value substring checks covered "716" values. The checks iterated all five L3 types, so they covered **916 values**: 200 candidate IDs, 242 mention IDs, 237 work IDs, 64 DBLP keys and 173 OpenAlex work IDs. Only the stated number was wrong. The code of each check is in the record or in `pool/`, and each loop runs over `l3.TYPES`.

The committed records stay as historical snapshots. D07 repeats "716" in three places, and documentation-engineer corrects them in order 818.

## Tools (pool/, never staged)

| File | SHA-256 |
|---|---|
| `push_audit.py` rev 3 | `30131413b277e413e430576872c753fab5bbff48e841968a6a07e4ae3479241b` |
| `push_audit_controls.py` rev 3 | `a80a9cdfb322e51f00ef798d5c48bcb62671325fdd9f9dd54143e99c458ae8fe` |
| `push-audit-reviewed-lines.json` | `29f1923a5881f26a71bc768dc4011bb7f7d96ae813cc4c5f9a9151a9b895eda4` |

Rev 1 files are in `pool/superseded/`.

## Disposition of review 814

- **F1.** Label and note checks cover all five protected types plus any `mc1:` or `mnt1:` ID. They fire on:
  - a delimited row;
  - a short row of 8 or fewer whitespace-separated fields with a label field in any case;
  - an UPPER-case label token, or a labeling phrase ("labeled / judged / marked / verdict / rated … same"), within 400 bytes;
  - a JSON `label` member within 1,000 bytes.

  Note words: evidence note, note(s), comment, rationale, id_conflict.
- **F2.** A blocking PRIVATE_PATH covers pool/, the gold, private and inputs roots, and return-file names. Any of the 200 candidate IDs anywhere is a blocking PROTECTED_CANDIDATE.
- **F3.** Secret assignments are matched in quoted, unquoted, JSON, YAML and properties forms. The name must not be glued onto a longer identifier. The value must have 12 or more characters with a letter, a digit and a lower-case letter, must not be a path, and must not be a placeholder. The placeholder test is applied to the value only, in messages too.
- **F4.** A blocking CREDENTIAL_FILE covers `.env*` (except `*.example`), `*.env`, `*.tfstate*`, `*.tfvars` (except `*.example`), `*.pem`, `*.key`, `*.p12`, `*.pfx`, `*.jks`, `*.keystore`, SSH key names, credentials files, `.netrc`, `.git-credentials` and `.aws/`. PGP blocks are added.
- **F5.** A blocking ARCHIVE_OR_ENCODED category covers zip, gzip, bzip2, xz, 7z and parquet magic, UTF-16/32 BOMs, and content with more than 1% NUL bytes.
- **F6 and F14.** The controls assert the **exact** category set of each of 30 planted paths: one per sub-detector, plus the add-then-remove, merge-resolution and symlink-to-file scope cases. They also cover:
  - negatives: a placeholder password, a Secrets Manager reference, a clean record;
  - commit messages: a protected CSV row, and a real secret in a message that says "test";
  - dispositions: a correct entry clears that line only, and a wrong hash clears nothing.
- **F7.** Any final-document line with a review word and "pair", "card" or a table bar is listed as REVIEW_STATEMENT_FINAL with its line number. It is blocking when an integer in it falls outside {200, 176, 24, 44, 132, 5, 19}, after links, code spans, record, order and section references, rule IDs and dates are removed. A flagged line can be cleared only by an orchestrator disposition keyed to blob, line number and line SHA-256.
- **F8.** Covered by F1.
- **F9.** Scope is `git rev-list --objects HEAD --not <upstream>`: exactly what a push of HEAD sends, merges and type changes included. `refsInScope: ["HEAD"]` is stated in the output.
- **F10.** Commit messages run every text check.
- **F11.** The output guard is an unbounded substring check of all 916 values, raw and JSON-escaped, plus the `mc1:`/`mnt1:` shapes.
- **F12.** Every failure is exit 3 with nothing written, and `cat-file` checks the object ID and type.
- **F13.** Corrected above. Counts are reported as distinct paths and as (path, commit) pairs.

## Triage of rev 2's real-history findings (all false positives; fixed by the rev 3 rules above)

| Category | Paths | What matched |
|---|---|---|
| CREDENTIAL | 10 | Scala constants (`…Token = "<constant>"`); upper-case rule tokens in two synthetic JSON vector files; a `private_key` `Path` variable for a throwaway loopback TLS test certificate |
| PER_PAIR_LABEL | 1 | `datasets/schemas/openalex.md` line 57: a Phase-3 sample DBLP key near the English word "same". It is now informational PROTECTED_ID_SYSTEM. |
| REVIEW_COUNT_FINAL | 2 | Record numbers inside links; the word "unlabeled" in development-set lines |

## Disposition (`push-audit-reviewed-lines.json`)

D07 (HEAD blob `86df429a…`) line 107: "… a record-level held-out exclusion that removed 317 pairs (record 552). So no labeled real pair existed for calibration …". Disposition: not a review count. 317 is the record-552 exclusion count, and the statement is accurate.

## Runs

- **Controls rev 3:** all hold. Output in `pool/push-audit-controls-7.out.json`.
- **Audit rev 3 on HEAD `37eb4e5`:** **CLEAR.**
  - Scope: 24 commits, 1,415 blobs, 21,051 path–commit pairs, 916 protected values.
  - Every blocking category is 0, and the commit messages have 0 findings.
  - Informational: PROTECTED_ID_SYSTEM 3 paths, RETURN_HEADER_MENTION 6, REVIEW_COUNT_HISTORICAL 63, REVIEW_STATEMENT_FINAL 2. One reviewed line was cleared.
  - Output: `pool/push-audit-r3c.json`.

## Limits

- Evidence-note text copied without any protected value nearby cannot be matched without opening the return files.
- Number words are not parsed.
- Tags and other refs need their own run before they are pushed.
- The disposition file holds orchestrator judgments, which code-reviewer reviews (order 817).
- The audit must be rerun on the final HEAD of this order. New final-document lines will need dispositions or edits.
