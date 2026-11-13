# Record 873: code-reviewer 5A-REVIEW-805-N (order 872): APPROVE, pre-push audit rev 8

Stored by the orchestrator in condensed form. The reviewer had no shell and opened only the permitted pool/ files.

The orchestrator confirmed that the on-disk SHA-256 of the two rev 8 files equals the values that the controls-13 output reports and that record 871 records:

| File | SHA-256 |
|---|---|
| `pool/push_audit.py` | `210f7943…0ed5f` |
| `pool/push_audit_controls.py` | `32cd8845…890e5` |

## Diff checked

The rev 7 to rev 8 diff touches exactly:

- the docstrings;
- `NAME_TYPED`;
- `scannable()`;
- `secret_assignment()`, where the strip was removed;
- the schema label.

Every rev 7 control row and every negative is unchanged. Four control rows were added.

## Findings from record 870

| Finding | Status | Evidence |
|---|---|---|
| R-1 | Resolved | `cred/typed-arrow.scala` distinguishes rev 7 from rev 8, and the `=` form is still covered. |
| R-2 | Resolved | Removing an exemption only adds detections. `cred/continuation.sh` guards against reintroducing the strip. |
| W-1 | Resolved | Only reading 2 flags `cred/reading2.txt`. |
| I-1 | Resolved for a bad trailer or check | `bin/bad-crc.gz` is non-vacuous, because run 12 failed it. The chunks cover the blob without gaps. The behaviour at the cap is unchanged. |

No regression against rev 4 to rev 7 was found. No finding at CRITICAL, HIGH, MEDIUM or LOW.

## INFO notes

- **J-1 (residual, not a regression).** When a corrupt block sits more than 64 bytes before the end, CPython discards the output of the decompress call that raises. Content decoded earlier within that same 64 KiB chunk is therefore not scanned. NON_TEXT still blocks the blob, so such a blob reaches a push only through a blob disposition, which is the human's decision.
  - *Orchestrator disposition:* added to the residual list for the human. The tool is left unchanged, so the approved SHA stands.
  - The docstring phrase "keeping whatever was decompressed before an error" overstates this case. This record is the correction.
- **J-2 (risk note).** The `=>` typed form and the removed strip will raise new CREDENTIAL false positives on the real HEAD. They are handled by line dispositions in the final audit (record 874).

**Next gate:** the audit on the final HEAD (record 874).
